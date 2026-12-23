// 참고: 모든 창의 View를 얻는 방법은 Espresso의 RootsOracle(WindowManagerGlobal.mViews). 나머지는 참고 없음: Kyant catalog, DELOS-STREAM, vplus-ref를 찾아봄.
package com.limelight.ui.check

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import com.limelight.Game
import com.limelight.utils.DebugStream
import com.limelight.utils.ExternalDisplayControlActivity
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Debug builds only: names the texts on screen that are cut off, and what can be tapped but is
 * smaller than 48dp. `adb shell am broadcast -n <package>/com.limelight.ui.check.LayoutCheck`
 * prints the answer. Compose and View screens, in every open window. With `--es find <label>` it prints the
 * middle of what carries that label instead, for `input tap`; `--ei nth 1` means the second one.
 * `--ez labels true` names everything that has a label, also while the screen moves, when uiautomator gives nothing.
 * `--ez focus true` names what has the keyboard's focus, and where it is.
 * `--ez external true` starts the fake stream on a second display (`settings put global overlay_display_devices
 * 1280x720/160` pretends one) with the controls on this one.
 * `--ez overlap true` also names texts that lie over each other: not for menus and dialogs, which lie over the screen.
 */
class LayoutCheck : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra("external", false)) {
            val second = context.getSystemService(DisplayManager::class.java).displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
            val game = DebugStream.startIntent(context, "Debug Game", 1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(Game.EXTRA_DISPLAY_ID, second?.displayId ?: Display.DEFAULT_DISPLAY)
            context.startActivity(Intent(context, ExternalDisplayControlActivity::class.java)
                .putExtra(ExternalDisplayControlActivity.EXTRA_LAUNCH_INTENT, game).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val roots = windows().filter { it.isShown && it.width > 0 }
        intent.getStringExtra("find")?.let { label ->
            val all = roots.reversed().flatMap { Reader(it).labels }
            val hits = all.filter { it.first == label }.ifEmpty { all.filter { label in it.first } }
            resultData = hits.getOrNull(intent.getIntExtra("nth", 0))?.second?.let { "${it.centerX()} ${it.centerY()}" } ?: "-"
            return
        }
        if (intent.getBooleanExtra("focus", false)) {
            resultData = roots.flatMap { Reader(it).focused }.joinToString(" | ").ifEmpty { "-" }
            return
        }
        if (intent.getBooleanExtra("labels", false)) {
            resultData = roots.flatMap { Reader(it).labels }.map { it.first }.distinct().joinToString(" | ")
            return
        }
        val found = roots.flatMap { Reader(it).check(intent.getBooleanExtra("overlap", false)) }
        resultData = if (found.isEmpty()) "OK" else found.joinToString("\n", prefix = "\n")
    }

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun windows(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }
            .get(global.getMethod("getInstance").invoke(null)) as List<*>
        return views.filterIsInstance<View>()
    }

    private class Item(val label: String, val at: Rect, val touch: Rect, val path: List<Any>, val view: Boolean, val seen: Rect = at)

    /** Everything one window shows. */
    private class Reader(private val root: View) {
        private val dp = root.resources.displayMetrics.density
        private val out = mutableListOf<String>()
        private val texts = mutableListOf<Item>()
        private val taps = mutableListOf<Item>()
        val labels = mutableListOf<Pair<String, Rect>>()
        val focused = mutableListOf<String>()
        private val place = IntArray(2)
        private val window: Rect

        init {
            root.getLocationOnScreen(place)
            window = Rect(place[0], place[1], place[0] + root.width, place[1] + root.height)
            view(root, emptyList(), false)
        }

        private fun text(label: String, whole: Rect, path: List<Any>, seen: Rect, scrolls: Boolean, wrong: String?) {
            if (seen.isEmpty) return
            if (wrong != null) out += "글자 $wrong \"$label\" ${whole.dp(dp)}"
            else if (!scrolls && (seen.width() < whole.width() - 2 || seen.height() < whole.height() - 2)) out += "글자 가려짐 \"$label\" ${whole.dp(dp)} 보이는 곳 ${seen.dp(dp)}"
            texts += Item(label, seen, seen, path, false)
        }

        private fun tap(item: Item) {
            // The scrim of a menu: what is under it does not count
            if (item.at.contains(window)) { texts.clear(); taps.clear(); out.clear() } else taps += item
        }

        private fun compose(node: SemanticsNode, x: Int, y: Int, path: List<Any>, scrolling: Boolean) {
            if (!node.layoutInfo.isPlaced) return
            val here = path + node.id
            val config = node.config
            val scrolls = scrolling || SemanticsProperties.VerticalScrollAxisRange in config || SemanticsProperties.HorizontalScrollAxisRange in config
            val label = (config.getOrNull(SemanticsProperties.Text)?.joinToString(" ")
                ?: config.getOrNull(SemanticsProperties.EditableText)?.text
                ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")).orEmpty().take(60)
            val b = node.boundsInRoot
            val seen = Rect(b.left.roundToInt() + x, b.top.roundToInt() + y, b.right.roundToInt() + x, b.bottom.roundToInt() + y)
            val at = node.positionInRoot
            val whole = Rect(at.x.roundToInt() + x, at.y.roundToInt() + y, at.x.roundToInt() + x + node.size.width, at.y.roundToInt() + y + node.size.height)
            if (label.isNotEmpty() && !seen.isEmpty) labels += label to seen
            if (config.getOrNull(SemanticsProperties.Focused) == true) focused += "${label.ifEmpty { node.firstLabel() }} ${seen.dp(dp)}"
            config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.let { ask ->
                val results = mutableListOf<TextLayoutResult>()
                ask(results)
                results.firstOrNull()?.takeIf { it.layoutInput.text.isNotEmpty() }?.let { r ->
                    val dots = (0 until r.lineCount).any(r::isLineEllipsized)
                    // Not hasVisualOverflow: this answer is laid out in the widest place there was, so it always says yes
                    val cut = r.multiParagraph.didExceedMaxLines || r.multiParagraph.height > node.size.height + 1 ||
                        (0 until r.lineCount).any { r.getLineRight(it) - r.getLineLeft(it) > node.size.width + 1 }
                    text(label, whole, here, seen, scrolls, if (dots) "줄임" else if (cut) "잘림" else null)
                }
            }
            if (SemanticsActions.OnClick in config && SemanticsProperties.Disabled !in config && !seen.isEmpty) {
                val t = node.touchBoundsInRoot
                val touch = Rect(t.left.roundToInt() + x, t.top.roundToInt() + y, t.right.roundToInt() + x, t.bottom.roundToInt() + y)
                if (!touch.intersect(window)) touch.setEmpty()
                tap(Item(label.ifEmpty { node.firstLabel() }, if (scrolls) whole else seen, touch, here, false, seen))
            }
            node.children.forEach { compose(it, x, y, here, scrolls) }
        }

        private fun view(v: View, path: List<Any>, scrolling: Boolean) {
            if (v.visibility != View.VISIBLE || v.alpha == 0f) return
            val here = path + v
            v.getLocationOnScreen(place)
            val (x, y) = place[0] to place[1]
            val whole = Rect(x, y, x + v.width, y + v.height)
            (v as? RootForTest)?.let { compose(it.semanticsOwner.unmergedRootSemanticsNode, x, y, here, scrolling) }
            val scrolls = scrolling || v.canScrollVertically(1) || v.canScrollVertically(-1) || v.canScrollHorizontally(1) || v.canScrollHorizontally(-1)
            val seen = Rect()
            if (!v.getGlobalVisibleRect(seen)) seen.setEmpty()
            seen.offset(window.left, window.top)
            val name = (v.contentDescription ?: (v as? TextView)?.text)?.toString().orEmpty().take(60)
            if (name.isNotEmpty() && !seen.isEmpty) labels += name to seen
            if (v is TextView && v.text.isNotEmpty() && v.layout != null) {
                val l = v.layout
                val dots = (0 until l.lineCount).any { l.getEllipsisCount(it) > 0 }
                val tall = l.height > v.height - v.compoundPaddingTop - v.compoundPaddingBottom + 1
                val wide = (0 until l.lineCount).any { l.getLineMax(it) > v.width - v.compoundPaddingLeft - v.compoundPaddingRight + 1 }
                text(v.text.toString().take(60), whole, here, seen, scrolls, if (dots) "줄임" else if (tall || wide) "잘림" else null)
            }
            if (v.isClickable && v.isEnabled && v.hasOnClickListeners() && !seen.isEmpty) {
                tap(Item(name.ifEmpty { v.firstText().orEmpty().take(60) }, if (scrolls) whole else seen, whole, here, true))
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) view(v.getChildAt(i), here, scrolls)
        }

        fun check(overlap: Boolean): List<String> {
            // A pixel less than 48dp is rounding
            val least = 48 * dp - 1.5f
            for (t in taps) {
                if (t.at.width() >= least && t.at.height() >= least) continue
                // Compose stretches a small target to 48dp, up to its neighbours: only what is left counts
                val room = Rect(if (t.view) t.at else t.touch)
                val by = mutableSetOf<String>()
                if (!t.view) for (o in taps) {
                    if (o === t || o.path.startsWith(t.path) || t.path.startsWith(o.path) || !Rect.intersects(room, o.seen)) continue
                    by += o.label
                    if (o.at.top >= t.at.bottom) room.bottom = min(room.bottom, (o.at.top + t.at.bottom) / 2)
                    else if (o.at.bottom <= t.at.top) room.top = max(room.top, (o.at.bottom + t.at.top) / 2)
                    else if (o.at.left >= t.at.right) room.right = min(room.right, (o.at.left + t.at.right) / 2)
                    else if (o.at.right <= t.at.left) room.left = max(room.left, (o.at.right + t.at.left) / 2)
                }
                if (room.width() < least || room.height() < least) out += "작음 ${(room.width() / dp).roundToInt()}×${(room.height() / dp).roundToInt()} \"${t.label}\" ${t.at.dp(dp)}" + if (by.isEmpty()) "" else " 옆 $by"
            }
            if (overlap) for (i in texts.indices) for (j in i + 1 until texts.size) {
                val both = Rect()
                // The capsule bar has an invisible copy of its items for the lens
                if (texts[i].label != texts[j].label && both.setIntersect(texts[i].at, texts[j].at) && both.width() > 2 * dp && both.height() > 2 * dp) {
                    out += "겹침 \"${texts[i].label}\" \"${texts[j].label}\" ${both.dp(dp)}"
                }
            }
            return out.distinct()
        }
    }

    private companion object {
        fun List<Any>.startsWith(other: List<Any>) = size >= other.size && subList(0, other.size) == other

        fun Rect.dp(dp: Float) = "[${(left / dp).roundToInt()},${(top / dp).roundToInt()} ${(width() / dp).roundToInt()}×${(height() / dp).roundToInt()}]"

        fun SemanticsNode.firstLabel(): String = children.firstNotNullOfOrNull { c ->
            c.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") ?: c.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
                ?: c.firstLabel().ifEmpty { null }
        }.orEmpty().take(40)

        fun View.firstText(): String? =
            if (this is TextView) text.toString() else (this as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { g.getChildAt(it).firstText() } }
    }
}
