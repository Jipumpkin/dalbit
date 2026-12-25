// 참고: ui/pcs/NetworkTestWindow.kt (모양과 뜨는 방법). 단추, 닫히는 때, 바깥을 눌러도 남는 것은 옛 utils/Dialog.java.
package com.limelight.ui.glass

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.limelight.R
import com.limelight.utils.HelpLauncher

/** Says what went wrong. It stays until one of its buttons is hit. The next message takes the place of one that is still there. */
class MessageWindow private constructor(activity: Activity, message: Message) : GlassWindow(activity) {
    private class Message(val title: String, val text: String, val onDone: Runnable)

    private var message by mutableStateOf(message)
    private val ok = FocusRequester()

    override val step: Any? get() = message

    override fun first(step: Any?) = ok

    override fun dismiss() {}

    private fun done(message: Message, help: Boolean) {
        if (!open || message !== this.message) return
        close()
        message.onDone.run()
        if (help) HelpLauncher.launchTroubleshooting(activity)
    }

    @Composable
    override fun Content(step: Any?) {
        val message = step as Message
        GlassNoticeCard(R.drawable.gl_ic_warn, message.title, message.text, tone = BadgeTone.Warn) {
            GlassPill(stringResource(R.string.help), { done(message, true) }, icon = R.drawable.gl_ic_help)
            GlassPill(stringResource(android.R.string.ok), { done(message, false) }, Modifier.focusRequester(ok), tone = ButtonTone.Accent)
        }
    }

    companion object {
        /** False when there is no screen of glass to show it on. Main thread only. */
        @JvmStatic
        fun show(activity: Activity, title: String, text: String, onDone: Runnable): Boolean {
            val message = Message(title, text, onDone)
            val there = over(activity).firstOrNull { it is MessageWindow && it.open } as MessageWindow? ?: return MessageWindow(activity, message).show()
            there.message = message
            return true
        }

        /** Takes them all away, over whatever screen they are. */
        @JvmStatic
        fun closeAll() = everywhere().filterIsInstance<MessageWindow>().forEach { it.drop() }
    }
}
