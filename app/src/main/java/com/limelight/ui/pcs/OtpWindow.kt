// 참고: AddPcScreen.kt (칸과 키보드), 문구와 조건은 옛 PcView.doOTPPair의 AlertDialog.
package com.limelight.ui.pcs

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassWindow

/** Asks for the one-time PIN and the passphrase that the PC's page made, to pair with them. */
class OtpWindow private constructor(activity: Activity, private val onDone: Done) : GlassWindow(activity) {
    fun interface Done {
        fun pair(pin: String, passphrase: String)
    }

    private var pin by mutableStateOf("")
    private var phrase by mutableStateOf("")
    /** What is wrong with what was typed, until that changes. */
    private var wrong by mutableStateOf<Int?>(null)
    private val pinFocus = FocusRequester()
    private val phraseFocus = FocusRequester()

    override fun first(step: Any?) = pinFocus

    private fun submit() {
        if (!open) return
        if (pin.length != 4) {
            wrong = R.string.pair_pin_length_msg
            pinFocus.requestFocus()
        } else if (phrase.length < 4) {
            wrong = R.string.pair_passphrase_length_msg
            phraseFocus.requestFocus()
        } else {
            close()
            onDone.pair(pin, phrase)
        }
    }

    @Composable
    override fun Content(step: Any?) {
        LaunchedEffect(Unit) { pinFocus.requestFocus() }
        EntryCard(R.drawable.gl_ic_key, stringResource(R.string.pcview_menu_pair_pc_otp), stringResource(R.string.pcs_otp_body), buttons = {
            GlassPill(stringResource(R.string.cancel), ::close, tone = ButtonTone.Ghost)
            GlassPill(stringResource(R.string.pcs_btn_pair), ::submit, tone = ButtonTone.Accent)
        }) { label, named ->
            val phraseName = stringResource(R.string.pair_passphrase_hint)
            // The two names differ in height, the fields do not
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.width(128.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    label("PIN")
                    EntryField(
                        pin, { new -> pin = new.filter(Char::isDigit).take(4); wrong = null }, if (named) "" else "PIN", pinFocus,
                        label = "PIN", wrong = wrong == R.string.pair_pin_length_msg,
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        actions = KeyboardActions(onNext = { phraseFocus.requestFocus() }),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    label(phraseName)
                    EntryField(
                        phrase, { phrase = it; wrong = null }, if (named) "" else phraseName, phraseFocus,
                        label = phraseName, wrong = wrong == R.string.pair_passphrase_length_msg,
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        actions = KeyboardActions(onDone = { submit() }), transformation = PasswordVisualTransformation(),
                    )
                }
            }
            EntryError(wrong?.let { stringResource(it) })
        }
    }

    companion object {
        /** Main thread only. */
        @JvmStatic
        fun open(activity: Activity, onDone: Done) {
            if (!isOpen<OtpWindow>(activity)) OtpWindow(activity, onDone).show()
        }
    }
}
