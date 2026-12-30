package com.limelight.binding.input.advance_setting.element

/**
 * Hysteresis state for holding a key when a stick is pushed to the outer edge.
 * Engages at or above the enter threshold and releases below the exit threshold (or when the finger lifts).
 */
class StickEdgeClick {
    var isActive: Boolean = false
        private set

    /**
     * Updates the active state from the normalized deflection [ratio] (0.0 .. 1.0).
     * Returns true when [isActive] changed.
     */
    fun update(
        enabled: Boolean,
        ratio: Double,
        engagePercent: Int = DEFAULT_IN_PERCENT,
        releasePercent: Int = DEFAULT_OUT_PERCENT,
    ): Boolean {
        if (!enabled) return release()
        val (inPct, outPct) = normalizeThresholds(engagePercent, releasePercent)
        val next = when {
            !isActive && ratio >= inPct / 100.0 -> true
            isActive && ratio < outPct / 100.0 -> false
            else -> isActive
        }
        if (next == isActive) return false
        isActive = next
        return true
    }

    /** Clears active state on touch release/cancel or mode exit. Returns true if it was active. */
    fun release(): Boolean {
        if (!isActive) return false
        isActive = false
        return true
    }

    companion object {
        const val DEFAULT_IN_PERCENT = 95
        const val DEFAULT_OUT_PERCENT = 85
        const val MIN_IN_PERCENT = 50
        const val MIN_OUT_PERCENT = 30
        const val MAX_PERCENT = 100
        const val ENGAGE_RATIO = DEFAULT_IN_PERCENT / 100.0
        const val RELEASE_RATIO = DEFAULT_OUT_PERCENT / 100.0

        /** Default click key for a stick side ("g128" R3 for RS, "g64" L3 otherwise). */
        fun defaultKey(stickValue: String?): String = if (stickValue == "RS") "g128" else "g64"

        /** Resolves the effective key tag, falling back to L3/R3 when unset or blank. */
        fun resolveKey(customKey: String?, stickValue: String?): String =
            customKey?.takeIf { it.isNotBlank() && it != "null" } ?: defaultKey(stickValue)

        /** Clamps thresholds to supported bounds and guarantees `out <= in`. */
        fun normalizeThresholds(inPercent: Int, outPercent: Int): Pair<Int, Int> {
            val safeIn = inPercent.coerceIn(MIN_IN_PERCENT, MAX_PERCENT)
            val safeOut = outPercent.coerceIn(MIN_OUT_PERCENT, safeIn)
            return safeIn to safeOut
        }

        /** Reads the per-stick edge-click flag from raw `extra_attributes` JSON with safe false default. */
        fun readEnabled(raw: Any?): Boolean = when (raw) {
            is Boolean -> raw
            is String -> raw.toBooleanStrictOrNull() ?: false
            is Number -> raw.toInt() != 0
            else -> false
        }

        /** Reads a threshold percent from raw `extra_attributes` JSON with safe default and range clamp. */
        fun readPercent(raw: Any?, defaultValue: Int, min: Int, max: Int = MAX_PERCENT): Int {
            val parsed = when (raw) {
                is Number -> raw.toInt()
                is String -> raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
                else -> null
            } ?: return defaultValue
            return parsed.coerceIn(min, max)
        }

        /** Reads the optional custom edge-click key from raw `extra_attributes` JSON. */
        fun readCustomKey(raw: Any?): String? =
            raw?.toString()?.takeIf { it.isNotBlank() && it != "null" }
    }
}
