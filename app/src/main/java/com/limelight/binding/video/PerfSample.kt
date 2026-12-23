package com.limelight.binding.video

/** How the stream did over the last two seconds or so. A number that is not known is negative. */
class PerfSample(
    @JvmField val decoder: String,
    @JvmField val size: String,
    @JvmField val fps: Float,
    @JvmField val receivedFps: Float,
    @JvmField val renderedFps: Float,
    @JvmField val lossPercent: Float,
    @JvmField val networkMs: Int,
    @JvmField val networkVarianceMs: Int,
    @JvmField val decodeMs: Float,
    /** Least, most and average. */
    @JvmField val hostMs: FloatArray?,
    @JvmField val mbps: Float,
    /** What the AI 3D renderer says of itself, while it runs. */
    @JvmField val extra: String?,
)
