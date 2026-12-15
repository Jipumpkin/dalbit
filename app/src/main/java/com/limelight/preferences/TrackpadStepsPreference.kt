package com.limelight.preferences

import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.util.AttributeSet
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.preference.Preference
import com.limelight.R
import com.limelight.ui.DeckDialog

/**
 * The five trackpad cursor speeds the in-stream "Trackpad speed" slider steps through.
 * Slowest on the left; every value 10-300 and larger than the one before it.
 */
class TrackpadStepsPreference @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    Preference(context, attrs) {

    init {
        key = PreferenceConfiguration.TRACKPAD_SPEED_STEPS_KEY
        isPersistent = true
    }

    override fun onAttached() {
        super.onAttached()
        refreshSummary()
    }

    private fun current(): IntArray =
        PreferenceConfiguration.parseTrackpadSpeedSteps(
            getPersistedString(PreferenceConfiguration.DEFAULT_TRACKPAD_SPEED_STEPS))
            ?: PreferenceConfiguration.parseTrackpadSpeedSteps(PreferenceConfiguration.DEFAULT_TRACKPAD_SPEED_STEPS)!!

    private fun refreshSummary() {
        summary = context.getString(R.string.summary_trackpad_speed_steps, current().joinToString(" · "))
    }

    override fun onClick() {
        val ctx = context
        val d = ctx.resources.displayMetrics.density
        val values = current()
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(TextView(ctx).apply {
            text = ctx.getString(R.string.trackpad_steps_hint)
            textSize = 13f
            setTextColor(ContextCompat.getColor(ctx, R.color.crown_text_secondary))
        })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val fields = values.map { v ->
            EditText(ctx).apply {
                setText(v.toString())
                inputType = InputType.TYPE_CLASS_NUMBER
                // Landscape phones: keep the dialog in view instead of a full-screen text box
                imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                    android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                gravity = Gravity.CENTER
                textSize = 16f
                setSelectAllOnFocus(true)
                setTextColor(ContextCompat.getColor(ctx, R.color.crown_text_primary))
            }.also {
                row.addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (3 * d).toInt(); marginEnd = (3 * d).toInt()
                })
            }
        }
        root.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * d).toInt() })
        val labels = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(R.string.trackpad_speed_slow, R.string.trackpad_speed_fast).forEachIndexed { i, res ->
            labels.addView(TextView(ctx).apply {
                text = ctx.getString(res)
                textSize = 12f
                gravity = if (i == 0) Gravity.START else Gravity.END
                setTextColor(ContextCompat.getColor(ctx, R.color.crown_text_secondary))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(labels)
        val error = TextView(ctx).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#FF6B6B"))
            visibility = android.view.View.GONE
        }
        root.addView(error, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * d).toInt() })

        val holder = arrayOfNulls<android.app.Dialog>(1)
        val buttons = listOf(
            DeckDialog.Button(ctx.getString(R.string.trackpad_steps_reset), false, {
                val defaults = PreferenceConfiguration.parseTrackpadSpeedSteps(
                    PreferenceConfiguration.DEFAULT_TRACKPAD_SPEED_STEPS)!!
                fields.forEachIndexed { i, f -> f.setText(defaults[i].toString()) }
                error.visibility = android.view.View.GONE
            }, keepOpen = true),
            DeckDialog.Button(ctx.getString(R.string.cancel), false, null),
            DeckDialog.Button(ctx.getString(R.string.save), true, {
                val text = fields.joinToString(",") { it.text.toString().trim() }
                val problem = PreferenceConfiguration.trackpadSpeedStepsProblem(text)
                if (problem != 0) {
                    error.text = ctx.getString(problem)
                    error.visibility = android.view.View.VISIBLE
                } else {
                    persistString(PreferenceConfiguration.parseTrackpadSpeedSteps(text)!!.joinToString(","))
                    refreshSummary()
                    holder[0]?.dismiss()
                }
            }, keepOpen = true),
        )
        holder[0] = DeckDialog.custom(ctx, title.toString(), root, buttons, null)
        holder[0]!!.show()
    }
}
