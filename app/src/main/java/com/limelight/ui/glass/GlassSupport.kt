// Kyant's isRenderEffectSupported and isRuntimeShaderSupported, with a way to see an older Android's look on a new one.
package com.limelight.ui.glass

import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.isRuntimeShaderSupported

/** What this device can draw. Blur needs Android 12, the lens and the light on a pressed button Android 13. */
object GlassSupport {
    /** 2: whatever the device can, 1: as Android 12, 0: as older ones. Set by DebugStream's adb switch, before a screen is up. */
    var most = 2

    val blur: Boolean get() = most >= 1 && isRenderEffectSupported()
    val shader: Boolean get() = most >= 2 && isRuntimeShaderSupported()
}
