package com.limelight.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** What "copy all" on the debug info screen puts on the clipboard. */
class DebugInfoTextTest {
    private val device = listOf(InfoRow("Android 버전:", "15"), InfoRow("API Version: ", "35"))

    @Test
    fun beforeTheGamepadsAreRead() = assertEquals("Android 버전: 15\nAPI Version: 35", debugInfoText(device, "게임패드 수:", null))

    @Test
    fun withoutGamepads() =
        assertEquals("Android 버전: 15\nAPI Version: 35\n\n게임패드 수: 0", debugInfoText(device, "게임패드 수:", emptyList()))

    @Test
    fun withAGamepad() = assertEquals(
        "Android 버전: 15\nAPI Version: 35\n\n게임패드 수: 1\n\n이름: Pad\n진동: 지원됨\n세부 정보:\nInput Device 5: Pad\n  Descriptor: 1f",
        debugInfoText(
            device, "게임패드 수:",
            listOf(GamepadInfo("Pad", listOf(InfoRow("이름:", "Pad"), InfoRow("진동:", "지원됨")), "세부 정보", "Input Device 5: Pad\n  Descriptor: 1f")),
        ),
    )
}
