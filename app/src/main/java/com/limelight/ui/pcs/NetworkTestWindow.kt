// 참고: 시안 ui-prototype/build/src/NetTest.html (모양), ui/settings/PresetPickDialog.kt (Activity 위에 띄우기).
// 문구, 단추, 닫히는 때는 옛 utils/SpinnerDialog.java와 utils/Dialog.java.
package com.limelight.ui.pcs

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.glass.*
import com.limelight.ui.settings.Behind
import com.limelight.utils.HelpLauncher

/**
 * The network connection test over the running activity: it waits, then shows the result. Back, Esc and a tap
 * beside it do nothing; the result goes with its buttons. The test itself is in ServerHelper.doNetworkTest.
 */
class NetworkTestWindow private constructor(private val activity: Activity) {
    private class Result(val text: String, val good: Boolean)

    private var result by mutableStateOf<Result?>(null)
    private var view: ComposeView? = null
    private var behind = emptyList<Behind>()
    /** Had the focus before. */
    private var before: View? = null

    /** From any thread. Nothing is shown when the activity went away meanwhile. */
    fun finish(text: String, good: Boolean) = activity.runOnUiThread { result = Result(text, good) }

    private fun show() {
        if (activity.isFinishing || activity.isDestroyed) return
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        before = root.findFocus()
        // Keys and TalkBack must not reach the screen behind: it is a view of its own
        behind = (0 until root.childCount).map(root::getChildAt).map {
            Behind(it, it.importantForAccessibility, (it as? ViewGroup)?.descendantFocusability)
        }
        val view = ComposeView(activity)
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        view.setContent { Content() }
        root.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        behind.forEach(Behind::block)
        this.view = view
        open += this
    }

    private fun close() {
        open -= this
        val view = view ?: return
        this.view = null
        behind.forEach(Behind::restore)
        // First, or the window would give the focus to the first thing on the screen
        before?.requestFocus()
        (view.parent as? ViewGroup)?.removeView(view)
    }

    @Composable
    private fun Content() {
        BackHandler { }
        val ok = remember { FocusRequester() }
        val result = result
        GlassScreen(wallpaper = { NightWallpaper() }) {
            GlassDialogLayer({}, first = if (result != null) ok else null, step = result) {
                if (result == null) GlassNoticeCard(
                    R.drawable.gl_ic_wifi, stringResource(R.string.nettest_title_waiting), stringResource(R.string.nettest_text_waiting),
                    end = { GlassSpinner(22.dp, 2.5.dp) },
                ) else GlassNoticeCard(
                    if (result.good) R.drawable.gl_ic_check else R.drawable.gl_ic_warn,
                    stringResource(R.string.nettest_title_done), result.text,
                    tone = if (result.good) BadgeTone.Ok else BadgeTone.Warn,
                ) {
                    GlassPill(stringResource(R.string.help), { close(); HelpLauncher.launchTroubleshooting(activity) }, icon = R.drawable.gl_ic_help)
                    GlassPill(stringResource(android.R.string.ok), ::close, Modifier.focusRequester(ok), tone = ButtonTone.Accent)
                }
            }
        }
    }

    companion object {
        /** Main thread only. */
        private val open = ArrayList<NetworkTestWindow>()

        /** From any thread. */
        @JvmStatic
        fun open(activity: Activity) = NetworkTestWindow(activity).also { activity.runOnUiThread(it::show) }

        /** Closes the results left open; a test that is still running keeps its window. */
        @JvmStatic
        fun closeResults() = open.filter { it.result != null }.forEach { it.close() }

        /** Closes everything over [activity]. */
        @JvmStatic
        fun closeAll(activity: Activity) = open.filter { it.activity === activity }.forEach { it.close() }
    }
}
