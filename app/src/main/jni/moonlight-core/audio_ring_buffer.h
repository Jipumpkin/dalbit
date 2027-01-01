#ifndef AUDIO_RING_BUFFER_H
#define AUDIO_RING_BUFFER_H

#include <stdbool.h>
#include <stdint.h>
#include <stdatomic.h>

#ifdef __cplusplus
extern "C" {
#endif

#define AUDIO_RING_CAPACITY_FRAMES 4096
#define AUDIO_RING_CAPACITY_MASK   (AUDIO_RING_CAPACITY_FRAMES - 1)
#define AUDIO_RING_MAX_CHANNELS    8

typedef struct AudioRingBuffer {
    int16_t data[AUDIO_RING_CAPACITY_FRAMES * AUDIO_RING_MAX_CHANNELS];

    /* Strict SPSC counters: producer writes writeFrame, consumer writes readFrame. */
    atomic_uint_fast64_t writeFrame;
    atomic_uint_fast64_t readFrame;

    /* Configuration (written only while consumer is stopped). */
    int32_t inputRate;
    int32_t outputRate;
    int32_t channelCount;
    int32_t samplesPerFrame;
    int32_t framesPerBurst;

    int32_t baseTargetFillFrames;
    int32_t targetFillFrames;
    int32_t maxTargetFillFrames;
    int32_t catchupThresholdFrames;
    int32_t hardMaxFillFrames;

    double baseStep;

    /* Consumer-only state (never touched by producer while running). */
    bool primed;
    double fracPos;
    double smoothedFill;
    float lastOut[AUDIO_RING_MAX_CHANNELS];
    int32_t fadeInFramesRemaining;
    int32_t crossfadeFramesRemaining;
    int32_t cleanCallbacks;

    /* Diagnostic counters. */
    atomic_uint_fast64_t droppedPackets;
    atomic_uint_fast64_t underrunCount;
    atomic_uint_fast64_t catchupCount;
} AudioRingBuffer;

void audio_ring_init(AudioRingBuffer* rb,
                     int32_t inputRate,
                     int32_t outputRate,
                     int32_t channelCount,
                     int32_t samplesPerFrame,
                     int32_t framesPerBurst);

/* Must only be called when the consumer is stopped / not executing. */
void audio_ring_reset(AudioRingBuffer* rb);

/* Producer thread only. Returns true if written, false if dropped due to overflow. */
bool audio_ring_write(AudioRingBuffer* rb, const int16_t* pcm, int32_t frameCount);

/* Real-time consumer thread only. Zero locks, zero allocations. */
void audio_ring_read(AudioRingBuffer* rb, int16_t* outPcm, int32_t outFrames);

#ifdef __cplusplus
}
#endif

#endif /* AUDIO_RING_BUFFER_H */
