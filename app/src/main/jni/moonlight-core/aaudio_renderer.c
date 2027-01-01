#include "aaudio_renderer.h"
#include "audio_ring_buffer.h"

#include <aaudio/AAudio.h>
#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <poll.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>
#include <sys/eventfd.h>
#include <sys/system_properties.h>
#include <unistd.h>

#define LOG_TAG "DalbitAAudio"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define TUNE_INTERVAL_PACKETS 20
#define MIN_BURSTS            2
#define MAX_BURSTS            6

typedef struct AAudioApi {
    void* lib;
    bool loaded;

    aaudio_result_t (*createStreamBuilder)(AAudioStreamBuilder**);
    aaudio_result_t (*builderDelete)(AAudioStreamBuilder*);
    void (*builderSetDirection)(AAudioStreamBuilder*, aaudio_direction_t);
    void (*builderSetFormat)(AAudioStreamBuilder*, aaudio_format_t);
    void (*builderSetChannelCount)(AAudioStreamBuilder*, int32_t);
    void (*builderSetSampleRate)(AAudioStreamBuilder*, int32_t);
    void (*builderSetSharingMode)(AAudioStreamBuilder*, aaudio_sharing_mode_t);
    void (*builderSetPerformanceMode)(AAudioStreamBuilder*, aaudio_performance_mode_t);
    void (*builderSetDataCallback)(AAudioStreamBuilder*, AAudioStream_dataCallback, void*);
    void (*builderSetErrorCallback)(AAudioStreamBuilder*, AAudioStream_errorCallback, void*);
    aaudio_result_t (*builderOpenStream)(AAudioStreamBuilder*, AAudioStream**);

    /* Optional (API 28+ / API 32+) */
    void (*builderSetUsage)(AAudioStreamBuilder*, aaudio_usage_t);
    void (*builderSetChannelMask)(AAudioStreamBuilder*, aaudio_channel_mask_t);

    aaudio_result_t (*streamClose)(AAudioStream*);
    aaudio_result_t (*streamRequestStart)(AAudioStream*);
    aaudio_result_t (*streamRequestStop)(AAudioStream*);
    int32_t (*streamGetSampleRate)(AAudioStream*);
    int32_t (*streamGetChannelCount)(AAudioStream*);
    aaudio_format_t (*streamGetFormat)(AAudioStream*);
    aaudio_sharing_mode_t (*streamGetSharingMode)(AAudioStream*);
    aaudio_performance_mode_t (*streamGetPerformanceMode)(AAudioStream*);
    int32_t (*streamGetDeviceId)(AAudioStream*);
    int32_t (*streamGetFramesPerBurst)(AAudioStream*);
    int32_t (*streamGetBufferCapacityInFrames)(AAudioStream*);
    int32_t (*streamGetBufferSizeInFrames)(AAudioStream*);
    aaudio_result_t (*streamSetBufferSizeInFrames)(AAudioStream*, int32_t);
    int32_t (*streamGetXRunCount)(AAudioStream*);
    const char* (*convertResultToText)(aaudio_result_t);
} AAudioApi;

typedef struct AAudioContext {
    AAudioStream* stream;
    AudioRingBuffer* ring;

    pthread_mutex_t streamMutex;
    pthread_t recoveryThread;
    bool recoveryThreadStarted;
    int wakeFd;

    atomic_bool stopping;
    atomic_bool reopening;
    atomic_bool reconnectPending;

    int32_t inputSampleRate;
    int32_t channelCount;
    int32_t samplesPerFrame;

    int32_t actualSampleRate;
    int32_t framesPerBurst;
    int32_t bufferCapacityFrames;
    int32_t currentBufferFrames;
    int32_t lastXRunCount;
    int32_t tuneCounter;
} AAudioContext;

static AAudioApi gApi;
static pthread_once_t gApiOnce = PTHREAD_ONCE_INIT;
static AAudioContext gCtx;
static bool gCtxMutexInit = false;

static int get_device_api_level(void) {
    char sdkStr[PROP_VALUE_MAX] = {0};
    if (__system_property_get("ro.build.version.sdk", sdkStr) <= 0) {
        return 0;
    }
    return atoi(sdkStr);
}

static const char* result_text(aaudio_result_t res) {
    if (gApi.convertResultToText) {
        return gApi.convertResultToText(res);
    }
    return "aaudio";
}

#define LOAD_REQ(field, sym)                                         \
    do {                                                             \
        gApi.field = dlsym(gApi.lib, sym);                           \
        if (!gApi.field) {                                           \
            LOGW("Missing required AAudio symbol: %s", sym);         \
            dlclose(gApi.lib);                                       \
            gApi.lib = NULL;                                         \
            return;                                                  \
        }                                                            \
    } while (0)

static void load_aaudio_api_once(void) {
    memset(&gApi, 0, sizeof(gApi));
    int apiLevel = get_device_api_level();
    if (apiLevel < 27) {
        LOGI("AAudio disabled: API level %d < 27", apiLevel);
        return;
    }

    gApi.lib = dlopen("libaaudio.so", RTLD_NOW | RTLD_LOCAL);
    if (!gApi.lib) {
        LOGW("dlopen(libaaudio.so) failed: %s", dlerror());
        return;
    }

    LOAD_REQ(createStreamBuilder, "AAudio_createStreamBuilder");
    LOAD_REQ(builderDelete, "AAudioStreamBuilder_delete");
    LOAD_REQ(builderSetDirection, "AAudioStreamBuilder_setDirection");
    LOAD_REQ(builderSetFormat, "AAudioStreamBuilder_setFormat");
    LOAD_REQ(builderSetChannelCount, "AAudioStreamBuilder_setChannelCount");
    LOAD_REQ(builderSetSampleRate, "AAudioStreamBuilder_setSampleRate");
    LOAD_REQ(builderSetSharingMode, "AAudioStreamBuilder_setSharingMode");
    LOAD_REQ(builderSetPerformanceMode, "AAudioStreamBuilder_setPerformanceMode");
    LOAD_REQ(builderSetDataCallback, "AAudioStreamBuilder_setDataCallback");
    LOAD_REQ(builderSetErrorCallback, "AAudioStreamBuilder_setErrorCallback");
    LOAD_REQ(builderOpenStream, "AAudioStreamBuilder_openStream");

    LOAD_REQ(streamClose, "AAudioStream_close");
    LOAD_REQ(streamRequestStart, "AAudioStream_requestStart");
    LOAD_REQ(streamRequestStop, "AAudioStream_requestStop");
    LOAD_REQ(streamGetSampleRate, "AAudioStream_getSampleRate");
    LOAD_REQ(streamGetChannelCount, "AAudioStream_getChannelCount");
    LOAD_REQ(streamGetFormat, "AAudioStream_getFormat");
    LOAD_REQ(streamGetSharingMode, "AAudioStream_getSharingMode");
    LOAD_REQ(streamGetPerformanceMode, "AAudioStream_getPerformanceMode");
    LOAD_REQ(streamGetDeviceId, "AAudioStream_getDeviceId");
    LOAD_REQ(streamGetFramesPerBurst, "AAudioStream_getFramesPerBurst");
    LOAD_REQ(streamGetBufferCapacityInFrames, "AAudioStream_getBufferCapacityInFrames");
    LOAD_REQ(streamGetBufferSizeInFrames, "AAudioStream_getBufferSizeInFrames");
    LOAD_REQ(streamSetBufferSizeInFrames, "AAudioStream_setBufferSizeInFrames");
    LOAD_REQ(streamGetXRunCount, "AAudioStream_getXRunCount");

    /* Optional newer-API symbols */
    if (apiLevel >= 28) {
        gApi.builderSetUsage = dlsym(gApi.lib, "AAudioStreamBuilder_setUsage");
    }
    if (apiLevel >= 32) {
        gApi.builderSetChannelMask = dlsym(gApi.lib, "AAudioStreamBuilder_setChannelMask");
    }
    gApi.convertResultToText = dlsym(gApi.lib, "AAudio_convertResultToText");

    gApi.loaded = true;
    LOGI("AAudio API loaded (device API %d, setUsage=%d, setChannelMask=%d)",
         apiLevel, gApi.builderSetUsage != NULL, gApi.builderSetChannelMask != NULL);
}

bool aaudio_renderer_is_supported(void) {
    pthread_once(&gApiOnce, load_aaudio_api_once);
    return gApi.loaded;
}

static aaudio_channel_mask_t channel_mask_for_count(int32_t channelCount) {
    switch (channelCount) {
        case 4: return AAUDIO_CHANNEL_QUAD;
        case 6: return AAUDIO_CHANNEL_5POINT1;
        case 8: return AAUDIO_CHANNEL_7POINT1;
        default: return AAUDIO_UNSPECIFIED;
    }
}

static aaudio_data_callback_result_t aaudio_data_cb(AAudioStream* stream,
                                                    void* userData,
                                                    void* audioData,
                                                    int32_t numFrames) {
    (void)stream;
    AAudioContext* ctx = (AAudioContext*)userData;
    if (!ctx || !ctx->ring || atomic_load_explicit(&ctx->stopping, memory_order_relaxed)) {
        return AAUDIO_CALLBACK_RESULT_STOP;
    }
    audio_ring_read(ctx->ring, (int16_t*)audioData, numFrames);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

static void aaudio_error_cb(AAudioStream* stream, void* userData, aaudio_result_t error) {
    (void)stream;
    AAudioContext* ctx = (AAudioContext*)userData;
    if (!ctx || atomic_load_explicit(&ctx->stopping, memory_order_relaxed)) {
        return;
    }
    LOGW("AAudio error callback: %d (%s)", error, result_text(error));
    if (error == AAUDIO_ERROR_DISCONNECTED) {
        atomic_store_explicit(&ctx->reconnectPending, true, memory_order_release);
        if (ctx->wakeFd >= 0) {
            uint64_t one = 1;
            ssize_t ignored = write(ctx->wakeFd, &one, sizeof(one));
            (void)ignored;
        }
    }
}

static int try_open_stream(AAudioContext* ctx, aaudio_sharing_mode_t sharingMode, AAudioStream** outStream) {
    AAudioStreamBuilder* builder = NULL;
    aaudio_result_t res = gApi.createStreamBuilder(&builder);
    if (res != AAUDIO_OK || !builder) {
        LOGW("AAudio_createStreamBuilder failed: %d (%s)", res, result_text(res));
        return -1;
    }

    gApi.builderSetDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    gApi.builderSetFormat(builder, AAUDIO_FORMAT_PCM_I16);
    gApi.builderSetChannelCount(builder, ctx->channelCount);
    if (gApi.builderSetChannelMask) {
        aaudio_channel_mask_t mask = channel_mask_for_count(ctx->channelCount);
        if (mask != AAUDIO_UNSPECIFIED) {
            gApi.builderSetChannelMask(builder, mask);
        }
    }
    /* Request native hardware sample rate so MMAP Exclusive works on 44.1/96 kHz devices too. */
    gApi.builderSetSampleRate(builder, AAUDIO_UNSPECIFIED);
    gApi.builderSetSharingMode(builder, sharingMode);
    gApi.builderSetPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    if (gApi.builderSetUsage) {
        gApi.builderSetUsage(builder, AAUDIO_USAGE_GAME);
    }
    gApi.builderSetDataCallback(builder, aaudio_data_cb, ctx);
    gApi.builderSetErrorCallback(builder, aaudio_error_cb, ctx);

    AAudioStream* stream = NULL;
    res = gApi.builderOpenStream(builder, &stream);
    gApi.builderDelete(builder);

    if (res != AAUDIO_OK || !stream) {
        LOGW("AAudio openStream failed (sharing=%d): %d (%s)", sharingMode, res, result_text(res));
        return -1;
    }

    int32_t actualChannels = gApi.streamGetChannelCount(stream);
    aaudio_format_t actualFormat = gApi.streamGetFormat(stream);
    int32_t actualRate = gApi.streamGetSampleRate(stream);

    if (actualChannels != ctx->channelCount ||
        actualFormat != AAUDIO_FORMAT_PCM_I16 ||
        actualRate < 8000 || actualRate > 192000) {
        LOGW("AAudio stream mismatch (sharing=%d): ch=%d (want %d), fmt=%d, rate=%d",
             sharingMode, actualChannels, ctx->channelCount, actualFormat, actualRate);
        gApi.streamClose(stream);
        return -1;
    }

    *outStream = stream;
    return 0;
}

static int open_and_configure_stream(AAudioContext* ctx) {
    AAudioStream* stream = NULL;

    /* 1. Preferred: EXCLUSIVE + LOW_LATENCY (MMAP direct path when available). */
    if (try_open_stream(ctx, AAUDIO_SHARING_MODE_EXCLUSIVE, &stream) != 0) {
        /* 2. Fallback: SHARED + LOW_LATENCY. */
        if (try_open_stream(ctx, AAUDIO_SHARING_MODE_SHARED, &stream) != 0) {
            return -1;
        }
    }

    int32_t burst = gApi.streamGetFramesPerBurst(stream);
    int32_t capacity = gApi.streamGetBufferCapacityInFrames(stream);
    int32_t actualRate = gApi.streamGetSampleRate(stream);
    if (burst <= 0) burst = 192;
    if (capacity < burst) capacity = burst * MIN_BURSTS;

    int32_t targetBuf = burst * MIN_BURSTS;
    if (targetBuf > capacity) targetBuf = capacity;
    aaudio_result_t bufRes = gApi.streamSetBufferSizeInFrames(stream, targetBuf);
    int32_t actualBuf = (bufRes > 0) ? (int32_t)bufRes : gApi.streamGetBufferSizeInFrames(stream);

    ctx->stream = stream;
    ctx->actualSampleRate = actualRate;
    ctx->framesPerBurst = burst;
    ctx->bufferCapacityFrames = capacity;
    ctx->currentBufferFrames = actualBuf;
    ctx->lastXRunCount = gApi.streamGetXRunCount(stream);
    ctx->tuneCounter = 0;

    audio_ring_init(ctx->ring,
                    ctx->inputSampleRate,
                    ctx->actualSampleRate,
                    ctx->channelCount,
                    ctx->samplesPerFrame,
                    ctx->framesPerBurst);

    aaudio_sharing_mode_t actualSharing = gApi.streamGetSharingMode(stream);
    aaudio_performance_mode_t actualPerf = gApi.streamGetPerformanceMode(stream);
    int32_t deviceId = gApi.streamGetDeviceId(stream);
    float hwBufMs = (actualRate > 0) ? (actualBuf * 1000.0f / actualRate) : 0.0f;

    LOGI("AAudio opened: sharing=%s perf=%s rate=%d->%d ch=%d burst=%d buf=%d/%d (~%.1f ms) device=%d",
         actualSharing == AAUDIO_SHARING_MODE_EXCLUSIVE ? "EXCLUSIVE" : "SHARED",
         actualPerf == AAUDIO_PERFORMANCE_MODE_LOW_LATENCY ? "LOW_LATENCY" :
             (actualPerf == AAUDIO_PERFORMANCE_MODE_POWER_SAVING ? "POWER_SAVING" : "NONE"),
         ctx->inputSampleRate, ctx->actualSampleRate, ctx->channelCount,
         burst, actualBuf, capacity, hwBufMs, deviceId);

    return 0;
}

static void close_stream_locked(AAudioContext* ctx) {
    if (ctx->stream) {
        gApi.streamRequestStop(ctx->stream);
        gApi.streamClose(ctx->stream);
        ctx->stream = NULL;
    }
}

static void* recovery_thread_proc(void* arg) {
    AAudioContext* ctx = (AAudioContext*)arg;
    struct pollfd pfd;
    pfd.fd = ctx->wakeFd;
    pfd.events = POLLIN;

    while (!atomic_load_explicit(&ctx->stopping, memory_order_acquire)) {
        pfd.revents = 0;
        int pr = poll(&pfd, 1, -1);
        if (pr <= 0) {
            if (pr < 0 && errno == EINTR) continue;
            break;
        }
        uint64_t val = 0;
        while (read(ctx->wakeFd, &val, sizeof(val)) > 0) {
            /* drain eventfd */
        }
        if (atomic_load_explicit(&ctx->stopping, memory_order_acquire)) {
            break;
        }
        if (!atomic_exchange_explicit(&ctx->reconnectPending, false, memory_order_acq_rel)) {
            continue;
        }

        LOGI("AAudio reconnecting after device disconnect...");
        atomic_store_explicit(&ctx->reopening, true, memory_order_release);
        pthread_mutex_lock(&ctx->streamMutex);
        if (!atomic_load_explicit(&ctx->stopping, memory_order_acquire)) {
            close_stream_locked(ctx);
            if (open_and_configure_stream(ctx) == 0) {
                aaudio_result_t startRes = gApi.streamRequestStart(ctx->stream);
                if (startRes != AAUDIO_OK) {
                    LOGW("AAudio requestStart after reconnect failed: %d (%s)", startRes, result_text(startRes));
                }
            } else {
                LOGE("AAudio reconnect failed to reopen stream");
            }
        }
        pthread_mutex_unlock(&ctx->streamMutex);
        atomic_store_explicit(&ctx->reopening, false, memory_order_release);
    }

    return NULL;
}

int aaudio_renderer_init(int32_t sampleRate, int32_t channelCount, int32_t samplesPerFrame) {
    if (!aaudio_renderer_is_supported()) {
        return -1;
    }
    if (channelCount <= 0 || channelCount > AUDIO_RING_MAX_CHANNELS) {
        LOGW("AAudio unsupported channel count: %d", channelCount);
        return -1;
    }

    if (!gCtxMutexInit) {
        if (pthread_mutex_init(&gCtx.streamMutex, NULL) != 0) {
            return -1;
        }
        gCtxMutexInit = true;
    }

    gCtx.stream = NULL;
    gCtx.recoveryThreadStarted = false;
    gCtx.wakeFd = -1;
    atomic_init(&gCtx.stopping, false);
    atomic_init(&gCtx.reopening, false);
    atomic_init(&gCtx.reconnectPending, false);
    gCtx.inputSampleRate = sampleRate;
    gCtx.channelCount = channelCount;
    gCtx.samplesPerFrame = samplesPerFrame;

    gCtx.ring = (AudioRingBuffer*)calloc(1, sizeof(AudioRingBuffer));
    if (!gCtx.ring) {
        return -1;
    }

    gCtx.wakeFd = eventfd(0, EFD_NONBLOCK | EFD_CLOEXEC);
    if (gCtx.wakeFd < 0) {
        LOGW("eventfd failed: %d", errno);
        free(gCtx.ring);
        gCtx.ring = NULL;
        return -1;
    }

    pthread_mutex_lock(&gCtx.streamMutex);
    int err = open_and_configure_stream(&gCtx);
    pthread_mutex_unlock(&gCtx.streamMutex);

    if (err != 0) {
        close(gCtx.wakeFd);
        gCtx.wakeFd = -1;
        free(gCtx.ring);
        gCtx.ring = NULL;
        return -1;
    }

    return 0;
}

int aaudio_renderer_start(void) {
    pthread_mutex_lock(&gCtx.streamMutex);
    if (!gCtx.stream) {
        pthread_mutex_unlock(&gCtx.streamMutex);
        return -1;
    }
    aaudio_result_t res = gApi.streamRequestStart(gCtx.stream);
    pthread_mutex_unlock(&gCtx.streamMutex);

    if (res != AAUDIO_OK) {
        LOGE("AAudio requestStart failed: %d (%s)", res, result_text(res));
        return -1;
    }

    if (pthread_create(&gCtx.recoveryThread, NULL, recovery_thread_proc, &gCtx) == 0) {
        gCtx.recoveryThreadStarted = true;
    } else {
        LOGW("Failed to start AAudio recovery thread");
    }

    return 0;
}

void aaudio_renderer_stop(void) {
    atomic_store_explicit(&gCtx.stopping, true, memory_order_release);

    if (gCtx.wakeFd >= 0) {
        uint64_t one = 1;
        ssize_t ignored = write(gCtx.wakeFd, &one, sizeof(one));
        (void)ignored;
    }
    if (gCtx.recoveryThreadStarted) {
        pthread_join(gCtx.recoveryThread, NULL);
        gCtx.recoveryThreadStarted = false;
    }

    if (gCtxMutexInit) {
        pthread_mutex_lock(&gCtx.streamMutex);
        close_stream_locked(&gCtx);
        pthread_mutex_unlock(&gCtx.streamMutex);
    }
}

void aaudio_renderer_cleanup(void) {
    if (gCtx.ring) {
        uint64_t dropped = atomic_load_explicit(&gCtx.ring->droppedPackets, memory_order_relaxed);
        uint64_t underruns = atomic_load_explicit(&gCtx.ring->underrunCount, memory_order_relaxed);
        uint64_t catchups = atomic_load_explicit(&gCtx.ring->catchupCount, memory_order_relaxed);
        LOGI("AAudio stats: dropped=%llu underruns=%llu catchups=%llu finalBuf=%d/%d",
             (unsigned long long)dropped,
             (unsigned long long)underruns,
             (unsigned long long)catchups,
             gCtx.currentBufferFrames,
             gCtx.bufferCapacityFrames);
        free(gCtx.ring);
        gCtx.ring = NULL;
    }

    if (gCtx.wakeFd >= 0) {
        close(gCtx.wakeFd);
        gCtx.wakeFd = -1;
    }
}

void aaudio_renderer_write(const int16_t* pcm, int32_t frameCount) {
    if (atomic_load_explicit(&gCtx.stopping, memory_order_relaxed) ||
        atomic_load_explicit(&gCtx.reopening, memory_order_acquire) ||
        !gCtx.ring) {
        return;
    }
    audio_ring_write(gCtx.ring, pcm, frameCount);
}

void aaudio_renderer_tune_if_needed(void) {
    if (atomic_load_explicit(&gCtx.stopping, memory_order_relaxed) ||
        atomic_load_explicit(&gCtx.reopening, memory_order_relaxed)) {
        return;
    }
    gCtx.tuneCounter++;
    if (gCtx.tuneCounter < TUNE_INTERVAL_PACKETS) {
        return;
    }
    gCtx.tuneCounter = 0;

    if (pthread_mutex_trylock(&gCtx.streamMutex) != 0) {
        return;
    }
    if (gCtx.stream && !atomic_load_explicit(&gCtx.stopping, memory_order_relaxed)) {
        int32_t xruns = gApi.streamGetXRunCount(gCtx.stream);
        if (xruns > gCtx.lastXRunCount) {
            int32_t maxFrames = gCtx.framesPerBurst * MAX_BURSTS;
            if (maxFrames > gCtx.bufferCapacityFrames) {
                maxFrames = gCtx.bufferCapacityFrames;
            }
            int32_t nextFrames = gCtx.currentBufferFrames + gCtx.framesPerBurst;
            if (nextFrames > maxFrames) {
                nextFrames = maxFrames;
            }
            if (nextFrames > gCtx.currentBufferFrames) {
                aaudio_result_t res = gApi.streamSetBufferSizeInFrames(gCtx.stream, nextFrames);
                if (res > 0) {
                    LOGI("AAudio XRun %d->%d: grew buffer %d -> %d frames",
                         gCtx.lastXRunCount, xruns, gCtx.currentBufferFrames, (int32_t)res);
                    gCtx.currentBufferFrames = (int32_t)res;
                }
            }
            gCtx.lastXRunCount = xruns;
        }
    }
    pthread_mutex_unlock(&gCtx.streamMutex);
}
