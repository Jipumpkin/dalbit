// 참고 없음
package com.limelight.binding.input

/**
 * Whether a trigger holds gyro aiming on: while it is pulled, or, with [toggles], from one pull to
 * the next.
 */
internal class AimTrigger {
    var toggles = false
        set(value) {
            field = value
            isOn = false
        }

    var isOn = false
        private set

    private var pulled = false

    /** [value] is how far the trigger is pulled, 0 to 1. */
    fun update(value: Float) {
        // Let go a little below where it takes, or a finger resting there would flip it back and forth
        val now = value >= if (pulled && toggles) RELEASE else TAKE
        if (toggles) {
            if (now && !pulled) isOn = !isOn
        } else {
            isOn = now
        }
        pulled = now
    }

    fun reset() {
        if (toggles) isOn = false
    }

    private companion object {
        const val TAKE = 0.2f
        const val RELEASE = 0.1f
    }
}
