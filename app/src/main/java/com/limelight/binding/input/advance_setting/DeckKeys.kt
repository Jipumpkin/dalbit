package com.limelight.binding.input.advance_setting

import com.limelight.R

/** Everything a button of the layout can send, and where the picker shows it. */
internal object DeckKeys {
    const val NONE = "null"
    /** Leads to a choice of profile; what is saved is a [DirectConfigAction]. */
    const val TO_PROFILE = "DCS"

    /**
     * [label] or [labelId] is what is written on the button. The picker has room for more: [longId], what it is,
     * and [shifted], what the key types with Shift.
     */
    class Key(val value: String, val label: String = "", val labelId: Int = 0, val shifted: String? = null, val longId: Int = 0)

    /** [key] with its left edge at [x], as [wide] as so many letter keys, in row [y]. */
    class At(val key: Key, val x: Float, val y: Float, val wide: Float = 1f, val high: Float = 1f)

    fun isKeyboard(value: String) = KEYBOARD_KEY.matches(value)
    fun isMouse(value: String) = MOUSE_KEY.matches(value)
    fun isGamepad(value: String) = GAMEPAD_KEY.matches(value)
    fun isNumpad(value: String) = value in NUMPAD_CODES

    private val KEYBOARD_KEY = Regex("k\\d+")
    private val MOUSE_KEY = Regex("m\\d|SU|SD")
    private val GAMEPAD_KEY = Regex("g\\d+|lt|rt|LS|RS")
    private val NUMPAD_CODES = (143..158).map { "k$it" }.toSet()

    private fun k(code: Int, label: String, shifted: String? = null) = Key("k$code", label, shifted = shifted)
    private fun letters(labels: String, vararg codes: Int) = codes.mapIndexed { i, code -> k(code, labels[i].toString()) }

    private val esc = k(111, "Esc")
    private val functions = (1..12).map { k(130 + it, "F$it") }
    private val digits = "1!2@3#4$5%6^7&8*9(0)".chunked(2).mapIndexed { i, s -> k(if (i == 9) 7 else 8 + i, s.take(1), s.drop(1)) }
    private val grave = k(68, "`", "~")
    private val minus = k(69, "-", "_")
    private val equals = k(70, "=", "+")
    private val backspace = k(67, "⌫")
    private val tab = k(61, "Tab")
    private val top = letters("QWERTYUIOP", 45, 51, 33, 46, 48, 53, 49, 37, 43, 44)
    private val brackets = listOf(k(71, "[", "{"), k(72, "]", "}"))
    private val backslash = k(73, "\\", "|")
    private val caps = k(115, "Caps")
    private val home = letters("ASDFGHJKL", 29, 47, 32, 34, 35, 36, 38, 39, 40)
    private val quotes = listOf(k(74, ";", ":"), k(75, "'", "\""))
    private val enter = k(66, "Enter")
    private val shift = k(59, "Shift")
    private val bottom = letters("ZXCVBNM", 54, 52, 31, 50, 30, 42, 41)
    private val marks = listOf(k(55, ",", "<"), k(56, ".", ">"), k(76, "/", "?"))
    private val rightShift = k(60, "Shift")
    private val ctrl = k(113, "Ctrl")
    private val win = k(117, "Win")
    private val alt = k(57, "Alt")
    private val space = k(62, "Space")
    private val rightAlt = k(58, "Alt")
    private val rightWin = Key("k118", labelId = R.string.keyboard_key_right_win)
    private val menu = Key("k82", labelId = R.string.keyboard_key_menu)
    private val rightCtrl = k(114, "Ctrl")
    private val system = listOf(k(120, "PrtSc"), k(116, "ScrLk"), k(121, "Pause"))
    private val editing = listOf(k(124, "Ins"), k(122, "Home"), k(92, "PgUp"), k(112, "Del"), k(123, "End"), k(93, "PgDn"))
    private val up = k(19, "↑")
    private val arrows = listOf(k(21, "←"), k(20, "↓"), k(22, "→"))
    private val numLock = k(143, "Num")
    private val signs = listOf(k(154, "/"), k(155, "*"), k(156, "-"))
    private val numbers = (0..9).map { k(144 + it, "$it") }
    private val plus = k(157, "+")
    private val point = k(158, ".")

    /** One after the other from [x] on; each as wide as [wide] says, in turn, and the last ones as wide as a letter. */
    private fun row(y: Float, x: Float, keys: List<Key>, vararg wide: Pair<Key, Float>): List<At> {
        var at = x
        return keys.map { key -> At(key, at, y, wide.firstOrNull { it.first === key }?.second ?: 1f).also { at += it.wide } }
    }

    private val main: List<At> =
        At(esc, 0f, 0f).let(::listOf) +
        functions.mapIndexed { i, key -> At(key, 2f + i + i / 4 * 0.5f, 0f) } +
        row(1f, 0f, listOf(grave) + digits + minus + equals + backspace, backspace to 2f) +
        row(2f, 0f, listOf(tab) + top + brackets + backslash, tab to 1.5f, backslash to 1.5f) +
        row(3f, 0f, listOf(caps) + home + quotes + enter, caps to 1.75f, enter to 2.25f) +
        row(4f, 0f, listOf(shift) + bottom + marks + rightShift, shift to 2.25f, rightShift to 2.75f) +
        row(5f, 0f, listOf(ctrl, win, alt, space, rightAlt, rightWin, menu, rightCtrl),
            ctrl to 1.5f, win to 1.25f, alt to 1.25f, space to 5f, rightAlt to 1.25f, rightWin to 1.75f, menu to 1.5f, rightCtrl to 1.5f)

    private fun navigation(x: Float, y: Float, rows: List<Float>): List<At> =
        row(y + rows[0], x, system) + row(y + rows[1], x, editing.take(3)) + row(y + rows[2], x, editing.drop(3)) +
        At(up, x + 1, y + rows[3]) + row(y + rows[4], x, arrows)

    private fun numpad(x: Float, y: Float): List<At> =
        row(y, x, listOf(numLock) + signs) + row(y + 1, x, numbers.subList(7, 10)) + row(y + 2, x, numbers.subList(4, 7)) +
        row(y + 3, x, numbers.subList(1, 4)) + At(numbers[0], x, y + 4, 2f) + At(point, x + 2, y + 4) +
        At(plus, x + 3, y + 1, high = 2f) + At(enter, x + 3, y + 3, high = 2f)

    const val UNITS = 15f
    /** Under it, what is beside it on a real one. */
    val keyboard = main + navigation(3.5f, 6.4f, listOf(0f, 1f, 2f, 3f, 4f)) + numpad(7.5f, 6.4f)

    const val WIDE_UNITS = 23f
    val wideKeyboard = main + navigation(15.5f, 0f, listOf(0f, 1f, 2f, 4f, 5f)) + numpad(19f, 1f)

    val keyboardGroups: List<Pair<Int, List<Key>>> = listOf(
        R.string.deck_keys_letters to top + home + bottom,
        R.string.deck_keys_numbers to digits + grave + minus + equals + brackets + backslash + quotes + marks,
        R.string.deck_keys_control to listOf(space, enter, backspace, esc, tab, caps, shift, ctrl, alt, win, menu, rightShift, rightCtrl, rightAlt, rightWin),
        R.string.deck_keys_move to listOf(up) + arrows + editing + system,
        R.string.deck_keys_function to functions,
        R.string.deck_keys_numpad to numbers.drop(1) + numbers[0] + point + signs + plus + numLock,
    )

    private val mouseKeys = listOf(
        Key("m1", labelId = R.string.crown_key_mouse_left_short, longId = R.string.deck_mouse_left),
        Key("m2", labelId = R.string.crown_key_mouse_middle_short, longId = R.string.deck_mouse_middle),
        Key("m3", labelId = R.string.crown_key_mouse_right_short, longId = R.string.deck_mouse_right),
        Key("SU", labelId = R.string.crown_key_scroll_up_short, longId = R.string.deck_mouse_up),
        Key("SD", labelId = R.string.crown_key_scroll_down_short, longId = R.string.deck_mouse_down),
        Key("m4", "X1", longId = R.string.deck_mouse_x1),
        Key("m5", "X2", longId = R.string.deck_mouse_x2),
    )

    const val MOUSE_UNITS = 9f
    /** Seen from above, with the buttons at the thumb on the left. */
    val mouse = mouseKeys.let { (left, middle, right, up, down) ->
        listOf(At(left, 2.3f, 0f, 2.3f, 3f), At(up, 4.6f, 0f, 1.8f), At(middle, 4.6f, 1f, 1.8f), At(down, 4.6f, 2f, 1.8f),
            At(right, 6.4f, 0f, 2.3f, 3f), At(mouseKeys[6], 0f, 1f, 2f), At(mouseKeys[5], 0f, 2f, 2f))
    }
    val mouseGroups = listOf(0 to mouseKeys)

    private val lt = Key("lt", "LT")
    private val rt = Key("rt", "RT")
    private val lb = Key("g256", "LB")
    private val rb = Key("g512", "RB")
    private val padUp = Key("g1", labelId = R.string.crown_key_dpad_up_short)
    private val padDown = Key("g2", labelId = R.string.crown_key_dpad_down_short)
    private val padLeft = Key("g4", labelId = R.string.crown_key_dpad_left_short)
    private val padRight = Key("g8", labelId = R.string.crown_key_dpad_right_short)
    private val back = Key("g32", labelId = R.string.crown_key_back_short)
    private val guide = Key("g1024", labelId = R.string.crown_key_guide_short)
    private val start = Key("g16", labelId = R.string.crown_key_start_short)
    private val a = Key("g4096", "A")
    private val b = Key("g8192", "B")
    private val x = Key("g16384", "X")
    private val y = Key("g32768", "Y")
    private val ls = Key("LS", "LS", longId = R.string.deck_pad_left_stick)
    private val rs = Key("RS", "RS", longId = R.string.deck_pad_right_stick)
    private val l3 = Key("g64", "L3", longId = R.string.deck_pad_l3)
    private val r3 = Key("g128", "R3", longId = R.string.deck_pad_r3)

    const val PAD_UNITS = 12f
    /** Where they are on a gamepad. */
    val gamepad = listOf(
        At(lt, 0f, 0f, 3f), At(rt, 9f, 0f, 3f),
        At(lb, 0f, 1f, 3f), At(rb, 9f, 1f, 3f),
        At(padUp, 1f, 2.3f), At(padLeft, 0f, 3.3f), At(padRight, 2f, 3.3f), At(padDown, 1f, 4.3f),
        At(back, 4.5f, 3.3f), At(guide, 5.5f, 3.3f), At(start, 6.5f, 3.3f),
        At(y, 10f, 2.3f), At(x, 9f, 3.3f), At(b, 11f, 3.3f), At(a, 10f, 4.3f),
        At(ls, 3.2f, 4.6f, 1.4f), At(l3, 4.6f, 4.6f, 1.4f), At(r3, 6f, 4.6f, 1.4f), At(rs, 7.4f, 4.6f, 1.4f),
    )

    val gamepadGroups: List<Pair<Int, List<Key>>> = listOf(
        R.string.deck_pad_buttons to listOf(a, b, x, y, lb, rb, lt, rt, back, guide, start),
        R.string.deck_pad_dpad to listOf(padUp, padDown, padLeft, padRight),
        R.string.deck_pad_sticks to listOf(ls, rs, l3, r3),
    )

    val actionGroups: List<Pair<Int, List<Key>>> = listOf(
        R.string.deck_act_touch to listOf(
            Key("MMS", labelId = R.string.layout_page_device_text_01e77),
            Key("CMS", labelId = R.string.layout_page_device_text_03cbf),
            Key("TPM", labelId = R.string.layout_page_device_text_dd502),
            Key("MTM", labelId = R.string.layout_page_device_text_d4ab3),
            Key("MES", labelId = R.string.layout_page_device_text_1a70f),
            Key("MMO", labelId = R.string.layout_page_device_text_mmo),
            Key("DSC", labelId = R.string.layout_page_device_text_dsc),
        ),
        R.string.deck_act_screen to listOf(
            Key("PKS", labelId = R.string.layout_page_device_text_1e243),
            Key("AKS", labelId = R.string.layout_page_device_text_42968),
            Key("PZM", labelId = R.string.layout_page_device_text_6c15c),
            Key("OGM", labelId = R.string.layout_page_device_text_104a1),
        ),
        R.string.category_control_deck to listOf(
            Key("CSW", labelId = R.string.layout_page_device_text_34842, longId = R.string.deck_act_list_hint),
            Key(TO_PROFILE, labelId = R.string.crown_direct_config_action, longId = R.string.deck_act_to_hint),
            Key("EMS", labelId = R.string.layout_item_page_super_menu_text_ce0e8),
        ),
    )

    val all: Map<String, Key> =
        ((keyboardGroups + gamepadGroups + actionGroups).flatMap { it.second } + mouseKeys).associateBy { it.value }
}
