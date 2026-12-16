package com.limelight.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.limelight.R

/**
 * Pop-ups of the game menu in the Control Deck panel style: a white rounded panel with
 * the deck header, rows in a card, violet accent and a footer of buttons.
 */
object DeckDialog {
    /** Phones and short screens (an 8-inch tablet in landscape) lay menus out wide and short. */
    private fun wideMenu(context: Context): Boolean =
        com.limelight.ArtemisApplication.isPhone(context) ||
            context.resources.configuration.screenHeightDp < 800

    /** A row. A label starting with "✓ " shows as the selected choice. */
    class Item @JvmOverloads constructor(val label: String, val action: Runnable?, val section: String? = null,
                                         val highlight: Boolean = false, val tone: Int = TONE_NORMAL,
                                         val icon: Int = 0) {
        /** With [onToggle]: an on/off switch beside a highlighted button. */
        var toggleOn: Boolean? = null
        var onToggle: ToggleListener? = null
        /** The line under the label, for the on or off state. */
        var toggleStatus: StatusText? = null
        /** False: drawn dimmed and does nothing (not available in the current mode). */
        var enabled = true
        /** The choice in use: the row is filled in the light ink. */
        var selected = false
        /** Shown by an ⓘ at the row's end. */
        var info: CharSequence? = null
        /** Removes something: an ordinary row with red text (iOS destructive action). */
        var destructive = false
        /** With [onSwitch]: an ordinary row with an on/off switch at its end; a tap flips it in place. */
        var switchOn: Boolean? = null
        var onSwitch: ToggleListener? = null
        /** The setting's current value, in grey at the row's end (iOS style), instead of "Label: value". */
        var value: CharSequence? = null
    }

    fun interface ToggleListener { fun onToggle(on: Boolean) }
    fun interface StatusText { fun text(on: Boolean): String }

    const val TONE_NORMAL = 0
    /** Orange: leaves the stream but keeps the session. */
    const val TONE_WARNING = 1
    /** Red: ends the session on the host. */
    const val TONE_DANGER = 2
    /** Indigo: ends the session and puts the PC to sleep. */
    const val TONE_SLEEP = 3

    class Button @JvmOverloads constructor(val label: String, val primary: Boolean, val action: Runnable?,
                                           val alignStart: Boolean = false, val danger: Boolean = false,
                                           /** Leaves the dialog open: the action dismisses it itself, e.g. after validation. */
                                           val keepOpen: Boolean = false)

    private const val CHECK_PREFIX = "✓ "

    @JvmStatic
    fun list(context: Context, title: String, items: List<Item>, onCancel: Runnable?): Dialog =
        list(context, title, items, onCancel, null, null)

    /** With [backLabel]/[onBack], a "‹ back" button at the footer's start returns to the parent menu. */
    @JvmStatic
    fun list(context: Context, title: String, items: List<Item>, onCancel: Runnable?,
             backLabel: String?, onBack: Runnable?): Dialog {
        // At the Control Deck scale (smaller on phones)
        @Suppress("NAME_SHADOWING") val context = DeckScale.context(context)
        val closeItem = items.lastOrNull { it.action == null }
        val rows = items.filter { it.action != null }
        val footer = ArrayList<Button>()
        if (backLabel != null && onBack != null) footer.add(Button(backLabel, false, onBack, true))
        if (closeItem != null) footer.add(Button(closeItem.label, false, null))
        val owner = arrayOfNulls<Dialog>(1)
        val dialog = build(context, title, null, rowsView(context, rows, owner), footer, onCancel)
        owner[0] = dialog
        return dialog
    }

    @JvmStatic
    fun confirm(context: Context, title: String, message: String?, buttons: List<Button>, onCancel: Runnable?): Dialog =
        build(DeckScale.context(context), title, message, null, buttons, onCancel)

    @JvmStatic
    fun custom(context: Context, title: String, content: View, buttons: List<Button>, onCancel: Runnable?): Dialog =
        build(DeckScale.context(context), title, null, content, buttons, onCancel)

    /** Like [custom], with [fixed] kept under the scrolling content, always in view. */
    @JvmStatic
    fun custom(context: Context, title: String, content: View, fixed: View, buttons: List<Button>,
               onCancel: Runnable?): Dialog =
        build(DeckScale.context(context), title, null, content, buttons, onCancel, fixed)

    private fun dp(context: Context, v: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics).toInt()

    private const val ROWS_TAG = "deck_rows"

    private fun rowsView(context: Context, rows: List<Item>, owner: Array<Dialog?>): View {
        val container = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; tag = ROWS_TAG }
        // Phones (landscape, little height): rows go two to a line and the end/leave
        // buttons share one line, so the menu is wide and short instead of tall
        val wide = wideMenu(context)
        var card: LinearLayout? = null
        var pairLine: LinearLayout? = null
        var tonedLine: LinearLayout? = null
        val pairLines = ArrayList<LinearLayout>()
        var currentSection: String? = null
        fun ensureCard(): LinearLayout {
            card?.let { return it }
            pairLine = null
            val c = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.crown_config_section_bg)
                setPadding(dp(context, 4f), dp(context, 4f), dp(context, 4f), dp(context, 4f))
            }
            container.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (container.childCount > 0) topMargin = dp(context,
                    if (container.getChildAt(container.childCount - 1) is TextView) 6f else 10f)
            })
            card = c
            return c
        }
        rows.forEach { item ->
            if (item.highlight) {
                container.addView(highlightButton(context, item, owner))
                card = null
                tonedLine = null
                return@forEach
            }
            if (item.tone != TONE_NORMAL) {
                card = null
                // All on one line; in the narrower tablet menu the icon sits above a smaller
                // label, so long labels ("종료 후 PC 절전") stay on one line
                // One white card like the other rows; only icon and label take the colour
                val line = tonedLine ?: LinearLayout(context).apply {
                    setTag(R.id.deck_toned_tone, item.tone)
                    orientation = LinearLayout.HORIZONTAL
                    setBackgroundResource(R.drawable.crown_config_section_bg)
                    setPadding(dp(context, 4f), dp(context, 4f), dp(context, 4f), dp(context, 4f))
                    container.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        if (container.childCount > 0) topMargin = dp(context, 10f)
                    })
                    tonedLine = this
                }
                if (line.childCount > 0) {
                    line.addView(View(context).apply {
                        setBackgroundColor(ContextCompat.getColor(context, R.color.ui_shell_outline))
                    }, LinearLayout.LayoutParams(1, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                        topMargin = dp(context, 10f); bottomMargin = dp(context, 10f)
                    })
                }
                line.addView(tonedRow(context, item, owner, !wide), LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f))
                return@forEach
            }
            tonedLine = null
            if (item.section != currentSection) {
                currentSection = item.section
                card = null
                if (item.section != null) {
                    container.addView(TextView(context).apply {
                        text = item.section
                        textSize = 12f
                        typeface = Typeface.DEFAULT_BOLD
                        letterSpacing = 0.04f
                        setTextColor(ContextCompat.getColor(context, R.color.crown_section_label))
                        // Phones: less space above headings so a sectioned menu fits without scrolling
                        setPadding(dp(context, 6f), dp(context, if (wide) 4f else 14f), dp(context, 6f), 0)
                    })
                }
            }
            val card0 = ensureCard()
            val target: LinearLayout
            if (wide) {
                val line = pairLine
                if (line != null && line.childCount < 2) {
                    target = line
                } else {
                    target = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                    if (card0.childCount > 0) {
                        card0.addView(View(context).apply {
                            setBackgroundColor(ContextCompat.getColor(context, R.color.ui_shell_outline))
                        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                            marginStart = dp(context, 12f); marginEnd = dp(context, 12f)
                        })
                    }
                    card0.addView(target, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT))
                    pairLine = target
                    pairLines.add(target)
                }
            } else {
                target = card0
            }
            if (!wide && target.childCount > 0) {
                target.addView(View(context).apply {
                    setBackgroundColor(ContextCompat.getColor(context, R.color.ui_shell_outline))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                    marginStart = dp(context, 12f); marginEnd = dp(context, 12f)
                })
            }
            val checked = item.label.startsWith(CHECK_PREFIX)
            val text = item.label.removePrefix(CHECK_PREFIX).trimStart()
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(context, 46f)
                setPadding(dp(context, 14f), 0, dp(context, 14f), 0)
                setBackgroundResource(R.drawable.deck_menu_row_bg)
                isFocusable = true
                isClickable = true
            }
            val ink = ContextCompat.getColor(context,
                if (item.destructive) R.color.deck_danger else R.color.crown_text_primary)
            // The choice in use looks like the picked Control Deck profile: soft accent, outline, round check
            if (item.selected) row.setBackgroundResource(R.drawable.crown_picker_row_selected_bg)
            if (item.icon != 0) row.addView(iconView(context, item.icon,
                if (item.selected) ContextCompat.getColor(context, R.color.ui_shell_accent)
                else if (item.destructive) ink else ContextCompat.getColor(context, R.color.crown_text_secondary)))
            row.addView(TextView(context).apply {
                this.text = text
                textSize = 15f
                setTextColor(if (checked) ContextCompat.getColor(context, R.color.crown_section_label) else ink)
                if (checked || item.selected) typeface = Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            item.value?.let { v ->
                row.addView(TextView(context).apply {
                    this.text = v
                    textSize = 14f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(ContextCompat.getColor(context, R.color.crown_text_secondary))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(context, 8f) })
            }
            if (item.selected) row.addView(checkBadge(context), LinearLayout.LayoutParams(dp(context, 18f), dp(context, 18f)).apply {
                marginStart = dp(context, 8f)
                if (item.info == null) marginEnd = dp(context, 0f)
            })
            item.info?.let { info ->
                row.setPadding(row.paddingLeft, 0, dp(context, 4f), 0)
                row.addView(android.widget.ImageView(context).apply {
                    setImageResource(R.drawable.phc_info)
                    setColorFilter(ContextCompat.getColor(context, R.color.crown_text_secondary))
                    val pad = dp(context, 10f)
                    setPadding(pad, pad, pad, pad)
                    contentDescription = info
                    background = null
                    isClickable = true
                    setOnClickListener { DeckInfoCollapser.showPopup(this, info) }
                }, LinearLayout.LayoutParams(dp(context, 40f), dp(context, 40f)))
            }
            val onSwitch = item.onSwitch
            val switch = if (onSwitch != null) DeckMiniSwitch(context).apply {
                trackOn = ContextCompat.getColor(context, R.color.ui_switch_on)
                trackOff = ContextCompat.getColor(context, R.color.ui_switch_off)
                thumbOn = Color.WHITE
                thumbOff = Color.WHITE
                setChecked(item.switchOn == true, false)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            } else null
            if (switch != null) {
                row.setPadding(row.paddingLeft, 0, dp(context, 14f), 0)
                row.addView(switch, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(context, 8f) })
            }
            if (checked) {
                row.addView(TextView(context).apply {
                    this.text = "\u2713"
                    textSize = 16f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(ContextCompat.getColor(context, R.color.ui_shell_accent))
                })
            }
            if (item.enabled && switch != null && onSwitch != null) {
                row.setOnClickListener {
                    val on = !switch.isChecked
                    switch.setChecked(on, true)
                    onSwitch.onToggle(on)
                }
            } else if (item.enabled) {
                row.setOnClickListener {
                    owner[0]?.let { d -> d.setOnCancelListener(null); d.dismiss() }
                    item.action?.run()
                }
            } else {
                row.alpha = 0.38f
                row.isClickable = false
                row.isFocusable = false
            }
            if (wide) {
                target.addView(row, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            } else {
                target.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
        // A lone last row keeps half the width, in line with the rows above
        pairLines.filter { it.childCount == 1 }.forEach {
            it.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        }
        return container
    }

    private fun iconView(context: Context, icon: Int, color: Int): View =
        android.widget.ImageView(context).apply {
            setImageResource(icon)
            imageTintList = android.content.res.ColorStateList.valueOf(color)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(context, 20f), dp(context, 20f)).apply {
                marginEnd = dp(context, 14f)
            }
        }

    /** A button in the end/leave card: plain row, icon and label in the tone's colour. */
    private fun tonedRow(context: Context, item: Item, owner: Array<Dialog?>, stacked: Boolean = false): View {
        val ink = context.getColor(when (item.tone) {
            TONE_WARNING -> R.color.deck_tone_warning_ink
            TONE_SLEEP -> R.color.deck_tone_sleep_ink
            else -> R.color.deck_tone_danger_ink
        })
        val row = LinearLayout(context).apply {
            orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(context, if (stacked) 64f else 46f)
            if (stacked) setPadding(dp(context, 6f), dp(context, 10f), dp(context, 6f), dp(context, 10f))
            else setPadding(dp(context, 10f), 0, dp(context, 10f), 0)
            setBackgroundResource(R.drawable.deck_menu_row_bg)
            isFocusable = true
            isClickable = true
            setOnClickListener {
                owner[0]?.let { d -> d.setOnCancelListener(null); d.dismiss() }
                item.action?.run()
            }
        }
        if (item.icon != 0) {
            val icon = iconView(context, item.icon, ink)
            row.addView(icon)
            if (stacked) (icon.layoutParams as? LinearLayout.LayoutParams)?.let {
                it.marginEnd = 0; it.bottomMargin = dp(context, 4f); it.gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        row.addView(TextView(context).apply {
            text = item.label
            textSize = if (stacked) 13f else 15f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            if (stacked) gravity = Gravity.CENTER
            setTextColor(ink)
        })
        return row
    }

    /** The round accent check of the picked Control Deck profile. */
    @JvmStatic
    fun checkBadge(context: Context): View = TextView(context).apply {
        text = "\u2713"
        gravity = Gravity.CENTER
        textSize = 10f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(ContextCompat.getColor(context, R.color.crown_on_accent))
        setBackgroundResource(R.drawable.crown_picker_check_on_bg)
    }

    /** A stand-alone navy button with the Control Deck mark, centred text. */
    private fun highlightButton(context: Context, item: Item, owner: Array<Dialog?>): View {
        val button = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(context, 52f)
            setBackgroundResource(R.drawable.deck_entry_button_bg)
            elevation = dp(context, 3f).toFloat()
            isFocusable = true
            isClickable = true
            setOnClickListener {
                owner[0]?.let { d -> d.setOnCancelListener(null); d.dismiss() }
                item.action?.run()
            }
        }
        button.addView(ImageView(context).apply {
            setImageResource(R.drawable.phc_control_deck)
            setColorFilter(ContextCompat.getColor(context, R.color.crown_on_accent))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(context, 22f), dp(context, 22f)).apply { marginEnd = dp(context, 10f) })
        button.addView(TextView(context).apply {
            text = item.label
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.03f
            setTextColor(ContextCompat.getColor(context, R.color.crown_on_accent))
        })
        val wrap = FrameLayout(context).apply {
            setPadding(dp(context, 2f), dp(context, 14f), dp(context, 2f), dp(context, 4f))
            clipToPadding = false
        }
        val onToggle = item.onToggle
        if (onToggle == null) {
            wrap.addView(button, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return wrap
        }
        wrap.addView(splitDeckButton(context, item, owner, onToggle),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return wrap
    }

    /**
     * The Control Deck split button: the left part opens the panel, the switch at the right
     * turns it on or off, split by a line. Navy in both themes: bright when on (deck_entry_fill),
     * a darker navy with dimmer text when off (deck_entry_fill_off).
     */
    private fun splitDeckButton(context: Context, item: Item, owner: Array<Dialog?>,
                                onToggle: ToggleListener): View {
        val fill = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(context, 16f).toFloat()
        }
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = fill
            clipToOutline = true
            minimumHeight = dp(context, 60f)
        }
        val main = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(context, 16f), dp(context, 8f), dp(context, 12f), dp(context, 8f))
            isClickable = true
            isFocusable = true
            contentDescription = item.label
            setOnClickListener {
                owner[0]?.let { d -> d.setOnCancelListener(null); d.dismiss() }
                item.action?.run()
            }
        }
        val icon = ImageView(context).apply {
            setImageResource(R.drawable.phc_control_deck)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        main.addView(icon, LinearLayout.LayoutParams(dp(context, 24f), dp(context, 24f)).apply {
            marginEnd = dp(context, 12f)
        })
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(context).apply {
            text = item.label
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }
        val status = TextView(context).apply {
            textSize = 11f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        texts.addView(title)
        texts.addView(status)
        main.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val divider = View(context)
        // The Control Deck entry has its own colour: a navy pill with white content in both
        // themes; on and off show only in the switch
        val deckFill = context.getColor(R.color.deck_entry_fill)
        val deckFillOff = context.getColor(R.color.deck_entry_fill_off)
        val onDeck = Color.WHITE
        val switch = DeckMiniSwitch(context).apply {
            trackOn = onDeck
            thumbOn = deckFill
            trackOff = androidx.core.graphics.ColorUtils.setAlphaComponent(onDeck, 64)
            thumbOff = androidx.core.graphics.ColorUtils.setAlphaComponent(onDeck, 210)
            setChecked(item.toggleOn == true, false)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val side = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            // The same 14dp from the line and from the edge; 64dp wide to tap
            setPadding(dp(context, 14f), 0, dp(context, 14f), 0)
            addView(switch, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }

        fun ripple(on: Boolean) = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33FFFFFF), null,
            ColorDrawable(Color.WHITE))
        val alpha = androidx.core.graphics.ColorUtils::setAlphaComponent
        // Colours for a point between off (0) and on (1), so a toggle can fade across
        fun tint(p: Float) {
            // Off is a darker navy with dimmer text, so on and off differ in brightness
            fill.setColor(androidx.core.graphics.ColorUtils.blendARGB(deckFillOff, deckFill, p))
            title.setTextColor(alpha(onDeck, (190 + 65 * p).toInt()))
            status.setTextColor(alpha(onDeck, (130 + 70 * p).toInt()))
            icon.setColorFilter(alpha(onDeck, (170 + 85 * p).toInt()))
            divider.setBackgroundColor(alpha(onDeck, 90))
        }
        var fade: android.animation.ValueAnimator? = null
        var shown = if (switch.isChecked) 1f else 0f
        fun paint(on: Boolean, animate: Boolean) {
            val line = item.toggleStatus?.text(on).orEmpty()
            status.text = line
            status.visibility = if (line.isEmpty()) View.GONE else View.VISIBLE
            main.foreground = ripple(on)
            side.foreground = ripple(on)
            side.contentDescription = item.label + ", " + line
            fade?.cancel()
            val target = if (on) 1f else 0f
            if (!animate) {
                shown = target
                tint(target)
                return
            }
            fade = android.animation.ValueAnimator.ofFloat(shown, target).apply {
                duration = 280
                interpolator = android.view.animation.DecelerateInterpolator()
                addUpdateListener { shown = it.animatedValue as Float; tint(shown) }
                start()
            }
        }
        side.setOnClickListener {
            val on = !switch.isChecked
            switch.setChecked(on, true)
            onToggle.onToggle(on)
            paint(on, true)
        }
        paint(switch.isChecked, false)

        pill.addView(main, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        pill.addView(divider, LinearLayout.LayoutParams(maxOf(1, (1.5f * context.resources.displayMetrics.density).toInt()),
            ViewGroup.LayoutParams.MATCH_PARENT).apply {
            topMargin = dp(context, 12f)
            bottomMargin = dp(context, 12f)
        })
        pill.addView(side, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return pill
    }

    private fun build(context: Context, title: String, message: String?, content: View?,
                      buttons: List<Button>, onCancel: Runnable?, fixed: View? = null): Dialog {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.crown_config_panel_bg)
            // Footer buttons sit 20dp from the bottom and side edges, as in the other dialogs
            setPadding(dp(context, 14f), dp(context, 14f), dp(context, 14f),
                dp(context, if (buttons.isNotEmpty()) 20f else 14f))
        }

        // Header: the deck title row with the menu mark
        val header = LayoutInflater.from(context).inflate(R.layout.crown_page_title, panel, false)
        header.findViewById<TextView>(R.id.crown_page_title_text).text = title
        // The mark sits as far from the left edge as from the top (the panel's 14dp)
        header.setPaddingRelative(0, 0, 0, 0)
        (header as? ViewGroup)?.let { h ->
            val mark = h.getChildAt(0) as? FrameLayout
            (mark?.getChildAt(0) as? ImageView)?.setImageResource(R.drawable.ic_floating_menu)
        }
        panel.addView(header)

        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (message != null) {
            body.addView(TextView(context).apply {
                text = message
                textSize = 14f
                setLineSpacing(0f, 1.3f)
                setTextColor(ContextCompat.getColor(context, R.color.crown_text_secondary))
                // Starts in line with the title mark; Korean breaks between words, not inside them
                setPadding(0, 0, 0, dp(context, 4f))
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    lineBreakWordStyle = android.graphics.text.LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE
                }
            })
        }
        if (content != null) body.addView(content)
        val scroll = ScrollView(context).apply {
            isFillViewport = false
            addView(body)
        }
        // Natural height, shrunk (by the weight) only when the window is capped below
        panel.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (fixed != null) panel.addView(fixed)

        if (buttons.isNotEmpty()) {
            val bar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                // 6dp more at the sides: 20dp from the edge in all
                setPaddingRelative(dp(context, 6f), dp(context, 16f), dp(context, 6f), 0)
            }
            val startButtons = buttons.filter { it.alignStart }
            val endButtons = buttons.filter { !it.alignStart }
            for (b in startButtons + endButtons) {
                if (b === endButtons.firstOrNull() && startButtons.isNotEmpty()) {
                    bar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                }
                bar.addView(TextView(context).apply {
                    text = b.label
                    when {
                        b.primary && b.danger -> com.limelight.utils.DialogButtonStyle.danger(this)
                        b.primary -> com.limelight.utils.DialogButtonStyle.primary(this)
                        else -> com.limelight.utils.DialogButtonStyle.secondary(this)
                    }
                    if (b.alignStart) {
                        // The back button: an arrow in front of the parent menu's name
                        val arrow = ContextCompat.getDrawable(context, R.drawable.phc_action_back)!!.mutate()
                        arrow.setTint(ContextCompat.getColor(context, R.color.crown_text_primary))
                        arrow.setBounds(0, 0, dp(context, 18f), dp(context, 18f))
                        setCompoundDrawablesRelative(arrow, null, null, null)
                        compoundDrawablePadding = dp(context, 6f)
                        setPaddingRelative(dp(context, 12f), 0, dp(context, 20f), 0)
                    }
                    isFocusable = true
                    isClickable = true
                    setOnClickListener {
                        if (b.keepOpen) {
                            b.action?.run()
                        } else {
                            dialog.setOnCancelListener(null)
                            dialog.dismiss()
                            b.action?.run()
                        }
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (!b.alignStart) marginStart = dp(context, 8f)
                })
            }
            panel.addView(bar)
        }

        dialog.setContentView(panel)
        dialog.setOnCancelListener { onCancel?.run() }
        dialog.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val dm = context.resources.displayMetrics
            val wideMenu = content?.tag == ROWS_TAG && wideMenu(context)
            val width = minOf(dp(context, if (wideMenu) 620f else 380f), (dm.widthPixels * 0.92f).toInt())
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setDimAmount(0.45f)
        }
        // Keep tall menus inside the screen
        panel.post {
            val maxHeight = (context.resources.displayMetrics.heightPixels * 0.88f).toInt()
            if (panel.height > maxHeight) {
                dialog.window?.setLayout(dialog.window!!.attributes.width, maxHeight)
            }
        }
        return dialog
    }
}
