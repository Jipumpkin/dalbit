// 참고 없음: Kyant 예제, DELOS-STREAM, vplus-ref에는 그림 메모리의 한도를 다루는 곳이 없다. 안드로이드의 HardwareRenderer와 ImageReader 문서대로 쓴다.
package com.limelight.ui.glass

import android.app.ActivityManager
import android.content.Context
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import com.limelight.LimeLog

/** HWUI keeps 12 screens of 4 bytes for each pixel of the largest surface it has drawn to. */
private const val PerPixel = 48L
/**
 * What the pictures of the glass may take on the GPU for each pixel of the screen. On a TB390FU (767 MB) 280 MB are in use with the
 * settings waiting and up to 520 with the presets on their way; the rest are pictures that the next menu can take over.
 */
private const val Wanted = 100L

private val RoomLock = Any()
@Volatile
private var made = 0L

/**
 * Makes room for the pictures of the glass on the GPU. HWUI lets an app have so many times the area of its largest surface, 368 MB on
 * a 3504 x 2190 screen. A menu or a window over a screen of glass needs more: then each frame threw away what the next one had to
 * make again, 2 to 10 ms for each large picture (TB390FU, 2026-12-29). It only ever goes by the size, so one frame to a surface that is
 * larger than the screen, and goes at once, is enough. What is not used any more HWUI still lets go of by itself.
 *
 * Safe off the main thread, and still call it when nothing moves: it takes the RenderThread for some milliseconds.
 */
internal fun roomForGlass(context: Context) {
    if (Build.VERSION.SDK_INT < 29 || !GlassSupport.blur) return
    val manager = context.getSystemService(ActivityManager::class.java) ?: return
    val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
    val screen = context.resources.displayMetrics.let { it.widthPixels.toLong() * it.heightPixels }
    val room = minOf(screen * Wanted, memory.totalMem / 10)
    if (manager.isLowRamDevice || room <= made || room <= screen * PerPixel) return
    synchronized(RoomLock) {
        if (room <= made) return
        made = room
        val wide = 4096
        val high = (room / PerPixel / wide).toInt()
        val drawer = HardwareRenderer()
        var reader: ImageReader? = null
        try {
            reader = ImageReader.newInstance(wide, high, PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
            drawer.setContentRoot(RenderNode("room").apply { setPosition(0, 0, wide, high) })
            drawer.setSurface(reader.surface)
            drawer.createRenderRequest().setWaitForPresent(false).syncAndDraw()
        } catch (e: RuntimeException) {
            // The device has no such buffer: then the room stays as it is
            LimeLog.warning("No room for the glass: $e")
        } finally {
            drawer.destroy()
            reader?.close()
        }
    }
}
