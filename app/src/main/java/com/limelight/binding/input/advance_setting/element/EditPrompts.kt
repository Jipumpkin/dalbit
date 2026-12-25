package com.limelight.binding.input.advance_setting.element

import android.app.Activity
import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import androidx.annotation.StringRes
import androidx.core.widget.doAfterTextChanged
import com.limelight.R
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintAction
import com.limelight.ui.tint.TintGround
import com.limelight.ui.tint.TintPage
import com.limelight.ui.tint.TintUi
import com.limelight.ui.tint.TintWindow

/** Questions of the layout editor and the Control Deck panel that are answered before anything else goes on, in a window over all of it. */
class EditPrompts(private val context: Context) {
    private var window: TintWindow? = null

    private fun window(): TintWindow = window ?: TintWindow(context).also { window = it }

    /** At once, for when the screen under it goes away. */
    fun dismiss() {
        window?.dismiss()
    }

    /** A number to type, for what is hard to hit on a slider. */
    fun number(title: CharSequence, range: IntRange, value: Int, onDone: (Int) -> Unit) = ask(title, "${range.first} – ${range.last}", R.string.deck_apply, { ui ->
        ui.field().apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(value.toString())
        }
    }) { typed ->
        val number = typed.trim().toIntOrNull()
        if (number == null || number !in range) return@ask context.getString(R.string.deck_in_number_range, range.first, range.last)
        window?.close { if (number != value) onDone(number) }
        null
    }

    /** Words to type, where there is no room to do it in their place. */
    fun words(title: CharSequence, text: String, lines: Int, onDone: (String) -> Unit) = ask(title, null, R.string.deck_apply, { ui ->
        ui.field(lines).apply { setText(text) }
    }) { typed ->
        window?.close { if (typed != text) onDone(typed) }
        null
    }

    /** A name of up to [limit] characters. [onDone] says what is wrong with it, or takes it and returns null. */
    fun name(title: CharSequence, text: String, limit: Int, onDone: (String) -> CharSequence?) =
        ask(title, context.getString(R.string.crown_profile_name_error), R.string.save, { ui ->
            ui.field().apply {
                filters = arrayOf(InputFilter.LengthFilter(limit))
                setText(text)
            }
        }) { typed ->
            onDone(typed.trim()) ?: run {
                window?.close()
                null
            }
        }

    /** A group goes alone, or with the [count] buttons in it; the latter has to be typed, for it can be a lot. */
    fun deleteGroup(count: Int, onAlone: () -> Unit, onAll: () -> Unit) {
        if ((context as? Activity)?.isFinishing == true) return
        var typed = ""
        window().present(TintPage(TintGround.DEEP) { ui ->
            val wide = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
            val share = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            val input = ui.field()
            input.hint = WORD
            input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            input.imeOptions = input.imeOptions or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_FORCE_ASCII
            // Without this the keyboard would open at once, though the other button needs none
            val alone = ui.button(TintAction(context.getString(R.string.deck_group_delete_alone)) { window?.close(onAlone) })
            ui.firstFocus = alone
            val all = ui.button(TintAction(context.getString(R.string.deck_group_delete_all), TintAction.Style.DANGER) { window?.close(onAll) })
            fun check() = ui.usable(all, typed.trim().equals(WORD, ignoreCase = true))
            input.setText(typed)
            input.setSelection(typed.length)
            check()
            input.doAfterTextChanged {
                typed = it.toString()
                check()
            }
            val title = context.getString(R.string.deck_group_delete)
            val hint = ui.text(context.getString(R.string.deck_group_delete_hint, count), 14f, Tint.TEXT2)
            val last = ui.line(10).apply {
                addView(input, share())
                addView(all)
            }
            if (ui.heightDp >= 600f) return@TintPage ui.page(title, 420, null, null, ui.column(12).apply {
                for (row in listOf(alone, hint, last)) addView(row, wide())
            })
            val rest = listOf(ui.header(title, null, null), alone, hint)
            ui.panel(420, ui.column(8).apply {
                for (row in rest + last) addView(row, wide())
                ui.clearForTyping(this, rest)
            })
        })
    }

    /** [button] is what its button says. [onDone] returns what is wrong with what was typed, if anything is. */
    private fun ask(
        title: CharSequence, hint: CharSequence?, @StringRes button: Int, field: (TintUi) -> EditText, onDone: (String) -> CharSequence?,
    ) {
        if ((context as? Activity)?.isFinishing == true) return
        window().present(TintPage(TintGround.DEEP) { ui ->
            val input = field(ui)
            // The page has what it needs to say above the keyboard, on a phone too
            input.imeOptions = input.imeOptions or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            input.selectAll()
            val limits = ui.text(hint ?: "", 13f, Tint.TEXT3)
            limits.visibility = if (hint == null) View.GONE else View.VISIBLE
            fun done() {
                val wrong = onDone(input.text.toString()) ?: return
                limits.setTextColor(Tint.DANGER_TEXT)
                limits.text = wrong
                input.selectAll()
            }
            input.setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) done()
                action == EditorInfo.IME_ACTION_DONE
            }
            ui.typeInto(input)
            val wide = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
            val share = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            val ok = ui.button(TintAction(context.getString(button), TintAction.Style.ACCENT) { done() })
            // As low as can be where the keyboard takes most of the screen; the × stands for Cancel
            if (ui.heightDp < 600f) ui.panel(520, ui.column(6).apply {
                addView(ui.line(10).apply {
                    addView(ui.text(title, 16f, bold = true))
                    addView(input, share())
                    addView(ok)
                    addView(ui.roundButton(R.drawable.gl_ic_x, context.getString(R.string.cancel)) { window?.close() })
                }, wide())
                addView(limits)
            }) else ui.page(title, 380, null, null, ui.column(12).apply {
                addView(input, wide())
                addView(limits)
                addView(ui.line(10).apply {
                    addView(ui.button(TintAction(context.getString(R.string.cancel)) { window?.close() }), share())
                    addView(ok, share())
                }, wide())
            })
        })
    }

    private companion object {
        const val WORD = "DELETE"
    }
}
