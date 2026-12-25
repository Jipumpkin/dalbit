// 참고: 모양은 docs/ui/애플-2차-분석.md의 E4와 "H3 설계" 2. 뜨는 방법은 NetworkTestWindow.kt, 문구와 부르는 법은 옛 utils/UiHelper.displayConfirmationDialog.
package com.limelight.ui.glass

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R

/** What is asked, and what there is to know before the answer. That one may have links. */
@Immutable
internal class Question(val title: String, val text: AnnotatedString) {
    companion object {
        private val Links = TextLinkStyles(SpanStyle(color = GlassColors.T1, textDecoration = TextDecoration.Underline))

        /** From a text that may have links in HTML. Without a [title] its first line is that. */
        fun of(html: String, title: String? = null): Question {
            val rest = if (title != null) html else html.substringAfter('\n', "")
            return Question(title ?: html.substringBefore('\n'), AnnotatedString.fromHtml(rest.trim().replace("\n", "<br>"), Links))
        }
    }
}

@Composable
internal fun question(html: String, title: String? = null) = remember(html, title) { Question.of(html, title) }

private val AskWidth = 320.dp
private val AskInset = 22.dp

/**
 * Asks before something is done that cannot be undone, or that needs a word first. In the glass it comes out of, or in a window of
 * its own. [yes] is on top, as Apple has it; the keyboard starts on [cancel].
 */
@Composable
internal fun GlassAsk(
    question: Question, yes: String, onYes: () -> Unit, onNo: () -> Unit, cancel: FocusRequester,
    tone: ButtonTone = ButtonTone.Danger, no: String = stringResource(R.string.cancel),
) {
    val body = @Composable {
        Column(Modifier.semantics { paneTitle = question.title }, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            val scroll = rememberScrollState()
            Column(
                Modifier.weight(1f, fill = false).scrollEdgeFade(scroll, 24.dp).verticalScroll(scroll).padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassText(question.title, GlassType.H2.copy(fontSize = 20.sp))
                if (question.text.isNotEmpty()) BasicText(question.text, style = GlassType.Body.copy(fontSize = 15.sp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassPill(yes, onYes, Modifier.fillMaxWidth(), tone = tone, large = true)
                GlassPill(no, onNo, Modifier.fillMaxWidth().focusRequester(cancel), large = true)
            }
        }
    }
    if (LocalOverButton.current) Column(Modifier.width(AskWidth).padding(AskInset)) { body() }
    else GlassDialogCard(Modifier.width(AskWidth), padding = PaddingValues(AskInset)) { body() }
}

/** A question in the middle of the screen: what asks it has no button there, or is asked late. */
class AskWindow private constructor(
    activity: Activity, private val question: Question, private val yes: String, private val no: String, private val danger: Boolean,
    private val onYes: Runnable?, private val onNo: Runnable?,
) : GlassWindow(activity) {
    private val cancel = FocusRequester()

    override val wary get() = danger

    override fun first(step: Any?) = cancel

    /** The buttons are there until the window has gone: only the first one hit counts. */
    private fun answer(then: Runnable?) {
        if (!open) return
        close()
        then?.run()
    }

    @Composable
    override fun Content(step: Any?) =
        GlassAsk(question, yes, { answer(onYes) }, { answer(onNo) }, cancel, if (danger) ButtonTone.Danger else ButtonTone.Accent, no)

    companion object {
        /** [message] may have links in HTML. False when there is no screen of glass to show it on. Main thread only. */
        @JvmStatic
        fun ask(
            activity: Activity, title: String?, message: String, yes: String, no: String, danger: Boolean, onYes: Runnable?, onNo: Runnable?,
        ): Boolean = AskWindow(activity, Question.of(message, title), yes, no, danger, onYes, onNo).show()
    }
}
