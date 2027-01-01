#ifndef AAUDIO_RENDERER_H
#define AAUDIO_RENDERER_H

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Returns true if runtime API level >= 27 and libaaudio.so loaded with all required symbols. */
bool aaudio_renderer_is_supported(void);

/*
 * Open a low-latency AAudio output stream (Exclusive preferred, Shared fallback)
 * and initialize the internal lock-free SPSC ring buffer.
 * Returns 0 on success, negative on failure (caller should fall back to AudioTrack).
 */
int aaudio_renderer_init(int32_t sampleRate, int32_t channelCount, int32_t samplesPerFrame);

/* Start playback and the disconnect-recovery thread. Returns 0 on success, negative on failure. */
int aaudio_renderer_start(void);

/*
 * Stop playback, join the recovery thread, and close the active AAudio stream.
 * Guarantees no data/error callbacks remain executing on return.
 */
void aaudio_renderer_stop(void);

/* Release ring buffer and OS resources. Call only after producer thread has stopped. */
void aaudio_renderer_cleanup(void);

/* Producer thread: enqueue decoded PCM16 frames into the lock-free ring buffer. */
void aaudio_renderer_write(const int16_t* pcm, int32_t frameCount);

/* Producer thread: periodically check XRun count and grow AAudio buffer if needed. */
void aaudio_renderer_tune_if_needed(void);

#ifdef __cplusplus
}
#endif

#endif /* AAUDIO_RENDERER_H */
