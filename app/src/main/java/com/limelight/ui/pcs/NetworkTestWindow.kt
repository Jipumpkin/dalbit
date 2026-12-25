// 참고: 시안 ui-prototype/build/src/NetTest.html (모양), ui/settings/PresetPickDialog.kt (Activity 위에 띄우기).
// 문구, 단추, 닫히는 때는 옛 utils/SpinnerDialog.java와 utils/Dialog.java. "다시 테스트"는 시안에서.
package com.limelight.ui.pcs

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.glass.*
import com.limelight.utils.HelpLauncher

/**
 * The network connection test over the running activity: it waits, then shows the result. It can be closed at any time. The test
 * itself (ServerHelper.doNetworkTest) cannot be stopped: nobody hears of the result of one that was given up.
 */
class NetworkTestWindow private constructor(activity: Activity, private val test: Test) : GlassWindow(activity) {
    class Result(val text: String, val good: Boolean)

    /** Takes seconds: it runs on a thread of its own. */
    fun interface Test {
        fun run(): Result
    }

    /** null while the test runs. */
    private var result by mutableStateOf<Result?>(null)
    private val ok = FocusRequester()

    private fun start() = Thread {
        val result = test.run()
        activity.runOnUiThread { if (open) this.result = result }
    }.start()

    /** For the buttons of the result, which are there until the window has gone: only the first one hit counts, so no two tests run at once. */
    private fun press(action: () -> Unit) {
        if (result != null && open) action()
    }

    private fun again() {
        result = null
        start()
    }

    override val step: Any? get() = result

    override fun first(step: Any?) = if (step != null) ok else null

    @Composable
    override fun Content(step: Any?) {
        val result = step as Result?
        if (result == null) GlassNoticeCard(
            R.drawable.gl_ic_wifi, stringResource(R.string.nettest_title_waiting), stringResource(R.string.nettest_text_waiting),
            end = { GlassSpinner(22.dp, 2.5.dp) },
        ) { GlassPill(stringResource(R.string.cancel), ::close, tone = ButtonTone.Ghost) } else GlassNoticeCard(
            if (result.good) R.drawable.gl_ic_check else R.drawable.gl_ic_warn,
            stringResource(R.string.nettest_title_done), result.text,
            tone = if (result.good) BadgeTone.Ok else BadgeTone.Warn,
        ) {
            GlassPill(
                stringResource(R.string.help), { press { close(); HelpLauncher.launchTroubleshooting(activity) } }, icon = R.drawable.gl_ic_help,
            )
            GlassPill(stringResource(R.string.nettest_again), { press(::again) }, icon = R.drawable.gl_ic_refresh)
            GlassPill(stringResource(android.R.string.ok), { press(::close) }, Modifier.focusRequester(ok), tone = ButtonTone.Accent)
        }
    }

    companion object {
        /** Shows the window and starts [test]. From any thread; nothing is shown when the activity is going away. */
        @JvmStatic
        fun open(activity: Activity, test: Test) {
            val window = NetworkTestWindow(activity, test)
            activity.runOnUiThread { window.show() }
            window.start()
        }

        /** Takes the result left open over [activity], which is out of sight; a test that is still running keeps its window. */
        @JvmStatic
        fun closeResult(activity: Activity) =
            over(activity).filterIsInstance<NetworkTestWindow>().filter { it.result != null }.forEach { it.drop() }
    }
}
