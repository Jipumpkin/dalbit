package com.limelight.binding.input.advance_setting.element

/**
 * Hysteresis state for holding a stick's click input (L3/R3) when pushed to the outer edge.
 * Engages at or above [ENGAGE_RATIO] and releases below [RELEASE_RATIO] (or when the finger lifts).
 */
class StickEdgeClick {
    var isActive: Boolean = false
        private set

    /**
     * Updates the active state from the normalized deflection [ratio] (0.0 .. 1.0).
     * Returns true when [isActive] changed.
     */
    fun update(enabled: Boolean, ratio: Double): Boolean {
        if (!enabled) return release()
        val next = when {
            !isActive && ratio >= ENGAGE_RATIO -> true
            isActive && ratio < RELEASE_RATIO -> false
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
        const val ENGAGE_RATIO = 0.95
        const val RELEASE_RATIO = 0.85

        /** Reads the per-stick edge-click flag from raw `extra_attributes` JSON with safe false default. */
        fun readEnabled(raw: Any?): Boolean = when (raw) {
            is Boolean -> raw
            is String -> raw.toBooleanStrictOrNull() ?: false
            is Number -> raw.toInt() != 0
            else -> false
        }
    }
}
