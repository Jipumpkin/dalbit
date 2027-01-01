#include "audio_ring_buffer.h"

#include <math.h>
#include <string.h>

#define FADE_IN_FRAMES       16
#define CROSSFADE_FRAMES     32
#define CLEAN_CALLBACK_LIMIT 750
#define MAX_DRIFT_RATIO      0.004
#define EMA_ALPHA            0.02

static inline int32_t clamp_i32(int32_t v, int32_t lo, int32_t hi) {
    if (v < lo) return lo;
    if (v > hi) return hi;
    return v;
}

static inline double clamp_d(double v, double lo, double hi) {
    if (v < lo) return lo;
    if (v > hi) return hi;
    return v;
}

static inline int16_t clamp_pcm16(float v) {
    if (v > 32767.0f) return 32767;
    if (v < -32768.0f) return -32768;
    return (int16_t)lrintf(v);
}

void audio_ring_init(AudioRingBuffer* rb,
                     int32_t inputRate,
                     int32_t outputRate,
                     int32_t channelCount,
                     int32_t samplesPerFrame,
                     int32_t framesPerBurst) {
    if (!rb) return;
    if (inputRate <= 0) inputRate = 48000;
    if (outputRate <= 0) outputRate = inputRate;
    if (channelCount <= 0) channelCount = 2;
    if (channelCount > AUDIO_RING_MAX_CHANNELS) channelCount = AUDIO_RING_MAX_CHANNELS;
    if (samplesPerFrame <= 0) samplesPerFrame = (inputRate * 5) / 1000;
    if (framesPerBurst <= 0) framesPerBurst = (outputRate * 4) / 1000;

    rb->inputRate = inputRate;
    rb->outputRate = outputRate;
    rb->channelCount = channelCount;
    rb->samplesPerFrame = samplesPerFrame;
    rb->framesPerBurst = framesPerBurst;

    int32_t burstInInputFrames = (int32_t)(((int64_t)framesPerBurst * inputRate) / outputRate);
    if (burstInInputFrames < 1) burstInInputFrames = 1;

    int32_t baseBase = (samplesPerFrame > burstInInputFrames) ? samplesPerFrame : burstInInputFrames;
    rb->baseTargetFillFrames = baseBase + (samplesPerFrame / 2);
    rb->maxTargetFillFrames = (samplesPerFrame * 4 > burstInInputFrames * 4)
            ? (samplesPerFrame * 4)
            : (burstInInputFrames * 4);
    if (rb->baseTargetFillFrames > rb->maxTargetFillFrames) {
        rb->baseTargetFillFrames = rb->maxTargetFillFrames;
    }
    rb->targetFillFrames = rb->baseTargetFillFrames;

    rb->catchupThresholdFrames = rb->maxTargetFillFrames + ((inputRate * 25) / 1000);
    int32_t hardCap = AUDIO_RING_CAPACITY_FRAMES - samplesPerFrame;
    int32_t desiredHard = rb->maxTargetFillFrames + ((inputRate * 35) / 1000);
    rb->hardMaxFillFrames = (desiredHard < hardCap) ? desiredHard : hardCap;
    if (rb->hardMaxFillFrames < rb->catchupThresholdFrames) {
        rb->catchupThresholdFrames = rb->hardMaxFillFrames;
    }

    rb->baseStep = (double)inputRate / (double)outputRate;

    atomic_init(&rb->droppedPackets, 0);
    atomic_init(&rb->underrunCount, 0);
    atomic_init(&rb->catchupCount, 0);

    audio_ring_reset(rb);
}

void audio_ring_reset(AudioRingBuffer* rb) {
    if (!rb) return;
    atomic_store_explicit(&rb->writeFrame, 0, memory_order_relaxed);
    atomic_store_explicit(&rb->readFrame, 0, memory_order_relaxed);
    rb->primed = false;
    rb->fracPos = 0.0;
    rb->smoothedFill = (double)rb->targetFillFrames;
    rb->fadeInFramesRemaining = 0;
    rb->crossfadeFramesRemaining = 0;
    rb->cleanCallbacks = 0;
    memset(rb->lastOut, 0, sizeof(rb->lastOut));
}

bool audio_ring_write(AudioRingBuffer* rb, const int16_t* pcm, int32_t frameCount) {
    if (!rb || !pcm || frameCount <= 0) return false;

    const uint64_t w = atomic_load_explicit(&rb->writeFrame, memory_order_relaxed);
    const uint64_t r = atomic_load_explicit(&rb->readFrame, memory_order_acquire);
    const uint64_t buffered = (w >= r) ? (w - r) : 0;

    if (buffered + (uint64_t)frameCount > (uint64_t)rb->hardMaxFillFrames ||
        buffered + (uint64_t)frameCount > (uint64_t)AUDIO_RING_CAPACITY_FRAMES) {
        atomic_fetch_add_explicit(&rb->droppedPackets, 1, memory_order_relaxed);
        return false;
    }

    const int32_t ch = rb->channelCount;
    const uint32_t writeIdx = (uint32_t)(w & AUDIO_RING_CAPACITY_MASK);
    const int32_t firstPart = AUDIO_RING_CAPACITY_FRAMES - (int32_t)writeIdx;

    if (frameCount <= firstPart) {
        memcpy(&rb->data[writeIdx * ch], pcm, (size_t)frameCount * (size_t)ch * sizeof(int16_t));
    } else {
        const int32_t secondPart = frameCount - firstPart;
        memcpy(&rb->data[writeIdx * ch], pcm, (size_t)firstPart * (size_t)ch * sizeof(int16_t));
        memcpy(&rb->data[0], pcm + (firstPart * ch), (size_t)secondPart * (size_t)ch * sizeof(int16_t));
    }

    atomic_store_explicit(&rb->writeFrame, w + (uint64_t)frameCount, memory_order_release);
    return true;
}

void audio_ring_read(AudioRingBuffer* rb, int16_t* outPcm, int32_t outFrames) {
    if (!rb || !outPcm || outFrames <= 0) return;

    const int32_t ch = rb->channelCount;
    const uint64_t w = atomic_load_explicit(&rb->writeFrame, memory_order_acquire);
    uint64_t r = atomic_load_explicit(&rb->readFrame, memory_order_relaxed);
    uint64_t avail = (w >= r) ? (w - r) : 0;

    if (!rb->primed) {
        if ((int64_t)avail < rb->targetFillFrames) {
            memset(outPcm, 0, (size_t)outFrames * (size_t)ch * sizeof(int16_t));
            return;
        }
        rb->primed = true;
        rb->smoothedFill = (double)avail;
        rb->fadeInFramesRemaining = FADE_IN_FRAMES;
        rb->fracPos = 0.0;
    }

    /* Hard catch-up if buffer grew far above target (e.g., network burst / thread stall). */
    if ((int64_t)avail > rb->catchupThresholdFrames) {
        uint64_t skip = avail - (uint64_t)rb->targetFillFrames;
        r += skip;
        avail = (uint64_t)rb->targetFillFrames;
        rb->fracPos = 0.0;
        rb->smoothedFill = (double)rb->targetFillFrames;
        rb->crossfadeFramesRemaining = CROSSFADE_FRAMES;
        atomic_fetch_add_explicit(&rb->catchupCount, 1, memory_order_relaxed);
    }

    rb->smoothedFill += EMA_ALPHA * ((double)avail - rb->smoothedFill);

    const double error = rb->smoothedFill - (double)rb->targetFillFrames;
    const double deadzone = (double)rb->samplesPerFrame * 0.35;
    double step;
    if (rb->inputRate == rb->outputRate && fabs(error) <= deadzone && rb->fracPos < 1e-6) {
        step = 1.0;
        rb->fracPos = 0.0;
    } else {
        const double drift = clamp_d(error / ((double)rb->inputRate * 0.25), -MAX_DRIFT_RATIO, MAX_DRIFT_RATIO);
        step = rb->baseStep * (1.0 + drift);
    }

    /* Fast path: exact 1:1 copy with no active fade/crossfade. */
    if (step == 1.0 &&
        rb->fracPos == 0.0 &&
        rb->fadeInFramesRemaining == 0 &&
        rb->crossfadeFramesRemaining == 0 &&
        avail >= (uint64_t)outFrames) {
        const uint32_t readIdx = (uint32_t)(r & AUDIO_RING_CAPACITY_MASK);
        const int32_t firstPart = AUDIO_RING_CAPACITY_FRAMES - (int32_t)readIdx;
        if (outFrames <= firstPart) {
            memcpy(outPcm, &rb->data[readIdx * ch], (size_t)outFrames * (size_t)ch * sizeof(int16_t));
        } else {
            const int32_t secondPart = outFrames - firstPart;
            memcpy(outPcm, &rb->data[readIdx * ch], (size_t)firstPart * (size_t)ch * sizeof(int16_t));
            memcpy(outPcm + (firstPart * ch), &rb->data[0], (size_t)secondPart * (size_t)ch * sizeof(int16_t));
        }
        const int16_t* lastFramePtr = outPcm + ((outFrames - 1) * ch);
        for (int32_t c = 0; c < ch; c++) {
            rb->lastOut[c] = (float)lastFramePtr[c];
        }
        atomic_store_explicit(&rb->readFrame, r + (uint64_t)outFrames, memory_order_release);

        rb->cleanCallbacks++;
        if (rb->cleanCallbacks >= CLEAN_CALLBACK_LIMIT) {
            rb->cleanCallbacks = 0;
            if (rb->targetFillFrames > rb->baseTargetFillFrames) {
                int32_t relax = rb->samplesPerFrame / 4;
                if (relax < 1) relax = 1;
                rb->targetFillFrames = clamp_i32(rb->targetFillFrames - relax,
                                                 rb->baseTargetFillFrames,
                                                 rb->maxTargetFillFrames);
            }
        }
        return;
    }

    /* General path: linear interpolation, fade-in, crossfade, and clickless underrun decay. */
    double pos = rb->fracPos;
    int32_t produced = 0;
    bool underrun = false;

    for (int32_t i = 0; i < outFrames; i++) {
        uint64_t idx0 = (uint64_t)floor(pos);
        double frac = pos - (double)idx0;

        uint64_t needed = idx0 + ((frac > 0.0) ? 2ULL : 1ULL);
        if (needed > avail) {
            underrun = true;
            break;
        }

        const uint32_t slot0 = (uint32_t)((r + idx0) & AUDIO_RING_CAPACITY_MASK);
        const uint32_t slot1 = (uint32_t)((r + idx0 + 1ULL) & AUDIO_RING_CAPACITY_MASK);
        const int16_t* p0 = &rb->data[slot0 * ch];
        const int16_t* p1 = &rb->data[slot1 * ch];

        float fadeGain = 1.0f;
        if (rb->fadeInFramesRemaining > 0) {
            int32_t done = FADE_IN_FRAMES - rb->fadeInFramesRemaining;
            fadeGain = (float)(done + 1) / (float)FADE_IN_FRAMES;
            rb->fadeInFramesRemaining--;
        }

        float crossMix = 1.0f;
        bool inCrossfade = false;
        if (rb->crossfadeFramesRemaining > 0) {
            int32_t done = CROSSFADE_FRAMES - rb->crossfadeFramesRemaining;
            crossMix = (float)(done + 1) / (float)CROSSFADE_FRAMES;
            rb->crossfadeFramesRemaining--;
            inCrossfade = true;
        }

        int16_t* dst = outPcm + (i * ch);
        const float fFrac = (float)frac;
        for (int32_t c = 0; c < ch; c++) {
            float sample = (float)p0[c] + ((float)p1[c] - (float)p0[c]) * fFrac;
            if (inCrossfade) {
                sample = rb->lastOut[c] * (1.0f - crossMix) + sample * crossMix;
            }
            if (fadeGain < 1.0f) {
                sample *= fadeGain;
            }
            dst[c] = clamp_pcm16(sample);
            rb->lastOut[c] = (float)dst[c];
        }

        pos += step;
        produced++;
    }

    uint64_t consumed = (uint64_t)floor(pos);
    if (consumed > avail) {
        consumed = avail;
        rb->fracPos = 0.0;
    } else {
        rb->fracPos = pos - (double)consumed;
    }
    atomic_store_explicit(&rb->readFrame, r + consumed, memory_order_release);

    if (underrun) {
        for (int32_t i = produced; i < outFrames; i++) {
            int16_t* dst = outPcm + (i * ch);
            for (int32_t c = 0; c < ch; c++) {
                rb->lastOut[c] *= 0.85f;
                dst[c] = clamp_pcm16(rb->lastOut[c]);
            }
        }
        rb->primed = false;
        rb->fracPos = 0.0;
        rb->cleanCallbacks = 0;
        int32_t bump = rb->samplesPerFrame / 2;
        if (bump < 1) bump = 1;
        rb->targetFillFrames = clamp_i32(rb->targetFillFrames + bump,
                                         rb->baseTargetFillFrames,
                                         rb->maxTargetFillFrames);
        atomic_fetch_add_explicit(&rb->underrunCount, 1, memory_order_relaxed);
    } else {
        rb->cleanCallbacks++;
        if (rb->cleanCallbacks >= CLEAN_CALLBACK_LIMIT) {
            rb->cleanCallbacks = 0;
            if (rb->targetFillFrames > rb->baseTargetFillFrames) {
                int32_t relax = rb->samplesPerFrame / 4;
                if (relax < 1) relax = 1;
                rb->targetFillFrames = clamp_i32(rb->targetFillFrames - relax,
                                                 rb->baseTargetFillFrames,
                                                 rb->maxTargetFillFrames);
            }
        }
    }
}
