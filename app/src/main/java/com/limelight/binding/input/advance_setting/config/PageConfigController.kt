/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.config

import android.content.ContentValues
import android.content.Context
import android.os.SystemClock
import android.preference.PreferenceManager
import android.database.sqlite.SQLiteException
import android.util.Log
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import com.limelight.utils.AppDialogStyler
import com.limelight.utils.AppSwitchStyle

import com.limelight.Game // 确保导入 Game 类
import com.limelight.R
import com.limelight.binding.input.advance_setting.ControllerManager
import com.limelight.binding.input.advance_setting.CrownConfigChoiceFactory
import com.limelight.binding.input.advance_setting.CrownConfigChoice
import com.limelight.binding.input.advance_setting.CrownThumbnailView
import com.limelight.binding.input.advance_setting.share.CrownProfileSchema
import com.limelight.binding.input.advance_setting.share.CrownProfileShareManager
import com.limelight.binding.input.advance_setting.superpage.NumberSeekbar
import com.limelight.binding.input.advance_setting.superpage.SuperPageLayout

import java.util.ArrayList

class PageConfigController(private val controllerManager: ControllerManager, private val context: Context) {

    private var pageConfig: SuperPageLayout
    var currentConfigId: Long = 0L
    var sessionConfigId: Long? = null
        private set
    private val preferences = PreferenceManager.getDefaultSharedPreferences(context)
    private var selectedProfileName: TextView
    private var selectedProfileSummary: TextView
    private var selectedProfileThumbnail: CrownThumbnailView
    private var enhancedTouchLayout: LinearLayout

    private var configIds: MutableList<Long> = ArrayList()
    private var configNames: MutableList<String> = ArrayList()

    init {
        pageConfig = com.limelight.ui.DeckScale.inflater(context).inflate(R.layout.page_config, null) as SuperPageLayout
        pageConfig.wrapHeight = true
        enhancedTouchLayout = pageConfig.findViewById(R.id.enhanced_touch_layout)
        selectedProfileName = pageConfig.findViewById(R.id.config_selected_profile_name)
        selectedProfileSummary = pageConfig.findViewById(R.id.config_selected_profile_summary)
        selectedProfileThumbnail = pageConfig.findViewById(R.id.config_selected_profile_thumbnail)
        (pageConfig.findViewById<View>(R.id.crown_page_title_text) as TextView)
            .setText(R.string.layout_page_super_menu_text_899a4)

        pageConfig.findViewById<View>(R.id.config_profile_picker).setOnClickListener { openConfigPicker() }
        bindConfigSegments()

        buildInlineProfileRows()

        // 退出王冠配置按钮
        pageConfig.findViewById<View>(R.id.exit_crown_config_button).setOnClickListener(object : View.OnClickListener {
            override fun onClick(v: View) {
                // 一次性模式（NO_MENU_LOCKED）退出后回到游戏菜单，否则保持王冠模式
                if ((context as Game).getCurrentBackKeyMenuMode() === Game.BackKeyMenuMode.NO_MENU_LOCKED) {
                    (context as Game).setcurrentBackKeyMenu(Game.BackKeyMenuMode.GAME_MENU)
                } else {
                    (context as Game).setcurrentBackKeyMenu(Game.BackKeyMenuMode.CROWN_MODE)
                }

                // Done closes the panel, even when the page was opened from the main panel
                controllerManager.superPagesController!!.openNewPage(controllerManager.superPagesController!!.pageNull)
            }
        })
    }

    fun initConfig() {
        loadAllConfigToSpinner()
        loadCurrentConfig()
    }

    private fun loadAllConfigToSpinner() {
        configIds = controllerManager.superConfigDatabaseHelper!!.queryAllConfigIds()
        //判断是否有default布局
        if (!configIds.contains(0L)) {
            val contentValues = ContentValues()
            contentValues.put(COLUMN_LONG_CONFIG_ID, 0L)
            contentValues.put(COLUMN_STRING_CONFIG_NAME, "default")
            //保存到数据库中
            controllerManager.superConfigDatabaseHelper!!.insertConfig(contentValues)
            configIds = controllerManager.superConfigDatabaseHelper!!.queryAllConfigIds()
        }
        configIds = sortByUserOrder(context, configIds)
        configNames.clear()
        for (configId in configIds) {
            val name = controllerManager.superConfigDatabaseHelper!!.queryConfigAttribute(configId, COLUMN_STRING_CONFIG_NAME, "default") as String
            configNames.add(displayName(context, name))
        }
    }

    private fun bindConfigSegments() {
        pageConfig.findViewById<View>(R.id.crown_config_segment_layout)
            .setOnClickListener { showConfigSection(CONFIG_SECTION_LAYOUT) }
        pageConfig.findViewById<View>(R.id.crown_config_segment_touch)
            .setOnClickListener { showConfigSection(CONFIG_SECTION_TOUCH) }
        pageConfig.findViewById<View>(R.id.crown_config_segment_feedback)
            .setOnClickListener { showConfigSection(CONFIG_SECTION_FEEDBACK) }
    }

    private fun showConfigSection(section: Int) {
        val layoutTab = pageConfig.findViewById<TextView>(R.id.crown_config_segment_layout)
        val touchTab = pageConfig.findViewById<TextView>(R.id.crown_config_segment_touch)
        val feedbackTab = pageConfig.findViewById<TextView>(R.id.crown_config_segment_feedback)
        val primaryText = androidx.core.content.ContextCompat.getColor(context, R.color.crown_text_primary)
        val secondaryText = androidx.core.content.ContextCompat.getColor(context, R.color.crown_text_secondary)
        layoutTab.setBackgroundResource(if (section == CONFIG_SECTION_LAYOUT)
            R.drawable.crown_segment_selected_bg else R.drawable.crown_segment_unselected_bg)
        layoutTab.setTextColor(if (section == CONFIG_SECTION_LAYOUT) primaryText else secondaryText)
        touchTab.setBackgroundResource(if (section == CONFIG_SECTION_TOUCH)
            R.drawable.crown_segment_selected_bg else R.drawable.crown_segment_unselected_bg)
        touchTab.setTextColor(if (section == CONFIG_SECTION_TOUCH) primaryText else secondaryText)
        feedbackTab.setBackgroundResource(if (section == CONFIG_SECTION_FEEDBACK)
            R.drawable.crown_segment_selected_bg else R.drawable.crown_segment_unselected_bg)
        feedbackTab.setTextColor(if (section == CONFIG_SECTION_FEEDBACK) primaryText else secondaryText)

        val showTouch = section == CONFIG_SECTION_TOUCH
        val showFeedback = section == CONFIG_SECTION_FEEDBACK
        pageConfig.findViewById<View>(R.id.crown_config_touch_title)
            .setVisibility(if (showTouch) View.VISIBLE else View.GONE)
        pageConfig.findViewById<View>(R.id.crown_config_touch_section)
            .setVisibility(if (showTouch) View.VISIBLE else View.GONE)
        pageConfig.findViewById<View>(R.id.crown_config_layout_section)
            .setVisibility(if (section == CONFIG_SECTION_LAYOUT) View.VISIBLE else View.GONE)
        pageConfig.findViewById<View>(R.id.crown_config_feedback_title)
            .setVisibility(if (showFeedback) View.VISIBLE else View.GONE)
        pageConfig.findViewById<View>(R.id.crown_config_feedback_section)
            .setVisibility(if (showFeedback) View.VISIBLE else View.GONE)
    }

    private fun openConfigPicker() {
        if (configIds.isEmpty()) return
        if (context !is Game) return

        // Keep the currently active profile at the top, show its real layout
        // thumbnail, and let the shared Crown picker handle touch and controller
        // focus consistently with the in-stream direct-switch action.
        val choices = CrownConfigChoiceFactory.create(
            controllerManager.superConfigDatabaseHelper!!, configIds, currentConfigId)
        (context as Game).showCrownConfigPicker(choices, { choice ->
            if (!choice.isSelectable || choice.configId == currentConfigId) {
                return@showCrownConfigPicker
            }
            switchDirectlyToConfig(choice.configId)
        }, { })
    }

    fun switchDirectlyToConfig(targetId: Long) {
        // A deleted binding disables only this action. Never select by name or fall back.
        if (currentConfigId == targetId || !controllerManager.superConfigDatabaseHelper!!.configExists(targetId)) {
            return
        }
        sessionConfigId = null
        preferences.edit().putLong(CURRENT_CONFIG_KEY, targetId).apply()
        initConfig()
    }

    /** Select for this Game only. A manual profile switch still changes the user's default. */
    fun switchToSessionConfig(targetId: Long): Boolean {
        loadAllConfigToSpinner()
        if (targetId !in configIds) return false
        sessionConfigId = targetId
        if (currentConfigId != targetId) loadCurrentConfig()
        return currentConfigId == targetId
    }

    /** Returns the effective touch state of the currently selected Crown profile. */
    fun isTouchEnabled(): Boolean {
        return java.lang.Boolean.parseBoolean(controllerManager.superConfigDatabaseHelper!!
            .queryConfigAttribute(currentConfigId, COLUMN_BOOLEAN_TOUCH_ENABLE, true.toString()) as String?)
    }

    /** Toggles the current profile and applies the result immediately. */
    fun toggleTouchEnabled(): Boolean {
        val enabled = !isTouchEnabled()
        val contentValues = ContentValues()
        contentValues.put(COLUMN_BOOLEAN_TOUCH_ENABLE, enabled.toString())
        controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, contentValues)
        // Refresh both the settings switch and the runtime state from the saved profile value.
        loadMouseEnable()
        return enabled
    }

    fun isVibrationEnabled(): Boolean {
        return isBooleanConfigEnabled(COLUMN_BOOLEAN_GAME_VIBRATOR)
            || isBooleanConfigEnabled(COLUMN_BOOLEAN_BUTTON_VIBRATOR)
    }

    fun setVibrationEnabled(enabled: Boolean) {
        val values = ContentValues()
        values.put(COLUMN_BOOLEAN_GAME_VIBRATOR, enabled.toString())
        values.put(COLUMN_BOOLEAN_BUTTON_VIBRATOR, enabled.toString())
        controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, values)
        controllerManager.elementController!!.setGameVibrator(enabled)
        controllerManager.elementController!!.setButtonVibrator(enabled)
    }

    private fun isBooleanConfigEnabled(column: String): Boolean {
        return java.lang.Boolean.parseBoolean(controllerManager.superConfigDatabaseHelper!!
            .queryConfigAttribute(currentConfigId, column, false.toString()) as String?)
    }

    val directSwitchTargetIds: List<Long>
        get() {
            val targets = ArrayList<Long>()
            for (id in controllerManager.superConfigDatabaseHelper!!.queryAllConfigIds()) {
                if (id >= 0L && id != currentConfigId) targets.add(id)
            }
            return targets
        }

    // Whether the Control Deck profile of the app's (or PC's) own settings was applied (once per
    // stream, so a manual switch afterwards still sticks)
    private var presetConfigApplied = false

    private fun loadCurrentConfig() {
        if (!presetConfigApplied) {
            presetConfigApplied = true
            val target = com.limelight.profiles.ProfilesManager.getInstance().sessionTarget
            if (target != null) {
                val layers = com.limelight.profiles.SettingsLayers.of(context)
                val own = target.appLayer?.let { layers.values(it)[CURRENT_CONFIG_KEY] }
                    ?: layers.values(target.pcLayer)[CURRENT_CONFIG_KEY]
                val id = (own as? Number)?.toLong()
                if (id != null && id in configIds) sessionConfigId = id
            }
        }
        sessionConfigId = sessionConfigId?.takeIf { it in configIds }
        val nextId = sessionConfigId ?: preferences.getLong(CURRENT_CONFIG_KEY, 0L).takeIf { it in configIds } ?: 0L
        if (currentConfigId != nextId) {
            // Cancel the old touch targets before a new touch mode or keyboard handler is installed.
            // Momentary keys and sticks release on CANCEL. Toggled keys release when the elements are removed.
            val layer = (context as Game).findViewById<View>(R.id.layer_2_element)
            val now = SystemClock.uptimeMillis()
            val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            try {
                layer?.dispatchTouchEvent(cancel)
            } finally {
                cancel.recycle()
            }
        }
        currentConfigId = nextId
        loadMouseEnable()
        loadMouseMode()
        val applyInputSettings = (context as Game).shouldApplyCrownInputProfile(currentConfigId)
        loadMouseSense(applyInputSettings)
        loadMouseWheelSpeed(applyInputSettings)
        loadGameVibrator()
        loadButtonVibrator()
        loadEnhancedTouch()
        controllerManager.elementController!!.loadAllElement(currentConfigId)
        val headerSubtitle = pageConfig.findViewById<TextView>(R.id.crown_page_subtitle)
        val currentName = getCurrentConfigName()
        headerSubtitle.text = currentName
        headerSubtitle.visibility = View.VISIBLE
        selectedProfileName.text = currentName
        selectedProfileSummary.text = context.getString(
            R.string.crown_menu_profile_summary,
            currentName,
            getCurrentElementCount())
        if (selectedProfileThumbnail != null) {
            var preview: CrownProfileShareManager.ProfilePreview? = null
            try {
                preview = CrownProfileShareManager.parsePreview(
                    controllerManager.superConfigDatabaseHelper!!.exportConfig(currentConfigId), null)
            } catch (ignored: RuntimeException) {
                // Keep the empty preview state for legacy profiles without layout data.
            }
            selectedProfileThumbnail.bind(preview)
        }
        if (currentConfigId == 0L) {
            pageConfig.findViewById<View>(R.id.rename_config_button).setVisibility(View.GONE)
            pageConfig.findViewById<View>(R.id.delete_config_button).setVisibility(View.GONE)
        } else {
            pageConfig.findViewById<View>(R.id.rename_config_button).setVisibility(View.VISIBLE)
            pageConfig.findViewById<View>(R.id.delete_config_button).setVisibility(View.VISIBLE)
        }
        renderProfileList()
        // Keep the main panel's profile card in step with the switch
        controllerManager.pageSuperMenuController?.refresh()
    }

    private fun loadMouseEnable() {
        //mouse enable
        val mouseEnableSwitch = pageConfig.findViewById<SwitchCompat>(R.id.mouse_enable_switch)
        AppSwitchStyle.apply(mouseEnableSwitch)
        val mouseEnable = isTouchEnabled()
        //设置switch
        mouseEnableSwitch.setOnCheckedChangeListener(null)
        mouseEnableSwitch.isChecked = mouseEnable
        //做实际的设置
        controllerManager.touchController!!.enableTouch(mouseEnable)
        //设置listener
        mouseEnableSwitch.setOnCheckedChangeListener(object : CompoundButton.OnCheckedChangeListener {
            override fun onCheckedChanged(buttonView: CompoundButton, isChecked: Boolean) {
                val contentValues = ContentValues()
                contentValues.put(COLUMN_BOOLEAN_TOUCH_ENABLE, isChecked.toString())
                //保存到数据库中
                controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, contentValues)
                //做实际的设置
                controllerManager.touchController!!.enableTouch(isChecked)
            }
        })
    }

    private fun loadMouseMode() {
        //mouse mode
        val mouseModeSwitch = pageConfig.findViewById<SwitchCompat>(R.id.trackpad_enable_switch)
        AppSwitchStyle.apply(mouseModeSwitch)
        // Artemis KR: the app's own mouse mode is the source of truth; loading a
        // profile shows it instead of overriding it.
        val mouseMode = (context as? Game)?.isCrownTouchTrackpad() ?: false
        if (mouseMode) {
            enhancedTouchLayout.setVisibility(View.GONE) // 如果是触控板模式，隐藏
        } else {
            enhancedTouchLayout.setVisibility(View.VISIBLE) // 否则，显示
        }
        mouseModeSwitch.setOnCheckedChangeListener(null)
        mouseModeSwitch.isChecked = mouseMode
        mouseModeSwitch.setOnCheckedChangeListener(object : CompoundButton.OnCheckedChangeListener {
            override fun onCheckedChanged(buttonView: CompoundButton, isChecked: Boolean) {
                if (isChecked) {
                    // 如果开启了触控板模式，隐藏“多点触控模式”布局
                    enhancedTouchLayout.setVisibility(View.GONE)
                } else {
                    // 如果关闭了触控板模式，显示“多点触控模式”布局
                    enhancedTouchLayout.setVisibility(View.VISIBLE)
                }
                val contentValues = ContentValues()
                contentValues.put(COLUMN_BOOLEAN_TOUCH_MODE, isChecked.toString())
                //保存到数据库中
                controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, contentValues)
                //做实际的设置
                controllerManager.touchController!!.setTouchMode(isChecked)
            }
        })
    }

    private fun loadMouseSense(applyInputSettings: Boolean) {
        bindProfileParameter(R.id.mouse_sense_number_seekbar, R.id.apply_touchpad_sensitivity_switch,
            COLUMN_INT_TOUCH_SENSE, COLUMN_APPLY_TOUCHPAD_SENSITIVITY, 100, 1000,
            applyInputSettings) { value -> controllerManager.touchController!!.adjustTouchSense(value) }
    }

    private fun loadMouseWheelSpeed(applyInputSettings: Boolean) {
        bindProfileParameter(R.id.mouse_wheel_speed_number_seekbar, R.id.apply_mouse_wheel_speed_switch,
            COLUMN_INT_MOUSE_WHEEL_SPEED, COLUMN_APPLY_MOUSE_WHEEL_SPEED, 20, 100,
            applyInputSettings) { value -> (context as Game).updateCrownWheelSpeed(value) }
    }

    private fun interface ParameterApplier {
        fun apply(value: Int)
    }

    private fun bindProfileParameter(sliderId: Int, switchId: Int, valueColumn: String, flagColumn: String,
                                     defaultValue: Int, maximum: Int, applyInputSettings: Boolean,
                                     applier: ParameterApplier) {
        val slider = pageConfig.findViewById<NumberSeekbar>(sliderId)
        val value = Math.max(1, Math.min(maximum, (controllerManager.superConfigDatabaseHelper!!
            .queryConfigAttribute(currentConfigId, valueColumn, defaultValue.toLong()) as Long).toInt()))
        slider.setValueWithNoCallBack(value)
        bindApplySwitch(switchId, flagColumn, slider)
        if (applyInputSettings && shouldApply(flagColumn)) applier.apply(value)
        slider.setOnNumberSeekbarChangeListener(object : NumberSeekbar.OnNumberSeekbarChangeListener {
            private var trackingTouch = false

            fun saveAndApply(progress: Int) {
                val bounded = Math.max(1, Math.min(maximum, progress))
                val values = ContentValues()
                values.put(valueColumn, bounded)
                controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, values)
                if (shouldApply(flagColumn)) applier.apply(bounded)
            }

            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser && !trackingTouch) saveAndApply(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                trackingTouch = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                trackingTouch = false
                saveAndApply(slider.value)
            }
        })
    }

    private fun shouldApply(column: String): Boolean {
        val value = controllerManager.superConfigDatabaseHelper!!
            .queryConfigAttribute(currentConfigId, column, 0L)
        return java.lang.Long.valueOf(1L) == value
    }

    private fun bindApplySwitch(viewId: Int, column: String, seekbar: NumberSeekbar) {
        val toggle = pageConfig.findViewById<SwitchCompat>(viewId)
        AppSwitchStyle.apply(toggle)
        toggle.setOnCheckedChangeListener(null)
        toggle.isChecked = shouldApply(column)
        seekbar.setControlsEnabled(toggle.isChecked)
        toggle.setOnCheckedChangeListener { button, checked ->
            val values = ContentValues()
            values.put(column, if (checked) 1 else 0)
            controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, values)
            seekbar.setControlsEnabled(checked)
        }
    }

    private fun loadGameVibrator() {
        //mouse mode
        val gameVibratorSwitch = pageConfig.findViewById<SwitchCompat>(R.id.game_vibrator_enable_switch)
        AppSwitchStyle.apply(gameVibratorSwitch)
        val gameVibrator = java.lang.Boolean.parseBoolean(controllerManager.superConfigDatabaseHelper!!
            .queryConfigAttribute(currentConfigId, COLUMN_BOOLEAN_GAME_VIBRATOR, false.toString()) as String?)
        gameVibratorSwitch.setOnCheckedChangeListener(null)
        gameVibratorSwitch.isChecked = gameVibrator
        controllerManager.elementController!!.setGameVibrator(gameVibrator)
        gameVibratorSwitch.setOnCheckedChangeListener(object : CompoundButton.OnCheckedChangeListener {
            override fun onCheckedChanged(buttonView: CompoundButton, isChecked: Boolean) {
                val contentValues = ContentValues()
                contentValues.put(COLUMN_BOOLEAN_GAME_VIBRATOR, isChecked.toString())
                //保存到数据库中
                controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, contentValues)
                //做实际的设置
                controllerManager.elementController!!.setGameVibrator(isChecked)
            }
        })
    }

    private fun loadButtonVibrator() {
        //mouse mode
        val buttonVibratorSwitch = pageConfig.findViewById<SwitchCompat>(R.id.button_vibrator_enable_switch)
        AppSwitchStyle.apply(buttonVibratorSwitch)
        val buttonVibrator = java.lang.Boolean.parseBoolean(controllerManager.superConfigDatabaseHelper!!
            .queryConfigAttribute(currentConfigId, COLUMN_BOOLEAN_BUTTON_VIBRATOR, false.toString()) as String?)
        buttonVibratorSwitch.setOnCheckedChangeListener(null)
        buttonVibratorSwitch.isChecked = buttonVibrator
        controllerManager.elementController!!.setButtonVibrator(buttonVibrator)
        buttonVibratorSwitch.setOnCheckedChangeListener(object : CompoundButton.OnCheckedChangeListener {
            override fun onCheckedChanged(buttonView: CompoundButton, isChecked: Boolean) {
                val contentValues = ContentValues()
                contentValues.put(COLUMN_BOOLEAN_BUTTON_VIBRATOR, isChecked.toString())
                //保存到数据库中
                controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, contentValues)
                //做实际的设置
                controllerManager.elementController!!.setButtonVibrator(isChecked)
            }
        })
    }

    private fun loadEnhancedTouch() {
        val enhancedTouchSwitch = pageConfig.findViewById<SwitchCompat>(R.id.enhanced_touch_switch)
        AppSwitchStyle.apply(enhancedTouchSwitch)

        // 从数据库读取值，提供一个默认值 'false'
        val dbValue = controllerManager.superConfigDatabaseHelper!!.queryConfigAttribute(
            currentConfigId,
            COLUMN_BOOLEAN_ENHANCED_TOUCH,
            false.toString()
        ) as String?
        // Artemis KR: reflect the app's multi-touch mode rather than the profile value
        val isEnabled = (context as? Game)?.isCrownMultiTouch() ?: java.lang.Boolean.parseBoolean(dbValue)
        // 更新 UI，但不触发监听器
        enhancedTouchSwitch.setOnCheckedChangeListener(null)
        enhancedTouchSwitch.isChecked = isEnabled
        // 重新设置监听器，用于用户手动操作
        enhancedTouchSwitch.setOnCheckedChangeListener { buttonView, isChecked ->
            val contentValues = ContentValues()
            // 使用我们新定义的常量来保存新的状态
            contentValues.put(PageConfigController.COLUMN_BOOLEAN_ENHANCED_TOUCH, isChecked.toString())
            // 更新到数据库
            controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, contentValues)
            controllerManager.touchController!!.setEnhancedTouch(isChecked)
        }
    }

    /** Returns the profile name used by the Crown panel header. */
    fun getCurrentConfigName(): String {
        return displayName(context, controllerManager.superConfigDatabaseHelper!!
            .queryConfigAttribute(currentConfigId, COLUMN_STRING_CONFIG_NAME, "default") as String)
    }

    /** Returns the number of controls in the profile used by the Crown panel header. */
    fun getCurrentElementCount(): Int {
        return controllerManager.superConfigDatabaseHelper!!
            .queryAllElementIds(currentConfigId).size
    }

    // The profile section lists every profile. A tap switches at once; the ⋮ of a row opens a
    // menu with rename / delete for that row; "New profile" sits under the list. Names and
    // deletions are asked in a centred pop-up.
    private lateinit var profileList: LinearLayout
    /** A profile just created: its row grows in, then fades in, on the next render. */
    private var appearingId: Long? = null

    private fun dp(value: Int) = com.limelight.ui.DeckScale.dp(context, value.toFloat())

    /** Panel views at the Control Deck scale (smaller on phones). */
    private fun ui(): Context = com.limelight.ui.DeckScale.context(context)

    private fun buildInlineProfileRows() {
        val section = pageConfig.findViewById<LinearLayout>(R.id.crown_config_profile_section)
        // The old "current profile" card and its icon row give way to the list
        pageConfig.findViewById<View>(R.id.config_profile_picker).visibility = View.GONE
        pageConfig.findViewById<View>(R.id.config_profile_actions).visibility = View.GONE
        pageConfig.findViewById<TextView>(R.id.config_profile_hint).setText(R.string.crown_profile_list_hint)
        profileList = LinearLayout(ui()).apply { orientation = LinearLayout.VERTICAL }
        section.addView(profileList, section.indexOfChild(pageConfig.findViewById(R.id.config_profile_picker)))
    }

    /** Rebuilds the profile list from configIds. */
    private fun renderProfileList() {
        if (!::profileList.isInitialized) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        pageConfig.findViewById<TextView>(R.id.config_profile_title).text =
            context.getString(R.string.crown_profile_count, configIds.size)
        profileList.removeAllViews()
        val choices = CrownConfigChoiceFactory.create(db, configIds, currentConfigId).associateBy { it.configId }
        for (id in configIds) {
            val choice = choices[id] ?: continue
            val row = profileRow(choice).apply { tag = id }
            profileList.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
            if (id == appearingId) growIn(row)
        }
        appearingId = null
        profileList.addView(newProfileRow(), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply { topMargin = dp(16) })
    }

    private fun profileRow(choice: CrownConfigChoice): View = LinearLayout(ui()).apply {
        val current = choice.configId == currentConfigId
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        minimumHeight = dp(52)
        setPaddingRelative(dp(8), dp(6), dp(4), dp(6))
        // Each row its own drawable: a shared one shows the wrong row's state
        background = androidx.core.content.ContextCompat.getDrawable(context,
            if (current) R.drawable.crown_picker_row_selected_bg else R.drawable.crown_picker_row_normal_bg)
        isFocusable = true
        isClickable = true
        contentDescription = choice.name
        setOnClickListener { if (!current) switchDirectlyToConfig(choice.configId) }
        addView(CrownThumbnailView(context).apply { bind(choice.preview) },
            LinearLayout.LayoutParams(dp(32), dp(32)))
        addView(LinearLayout(ui()).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(dp(10), 0, dp(6), 0)
            addView(TextView(ui()).apply {
                text = choice.name
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(context.getColor(R.color.crown_text_primary))
                textSize = 13f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            addView(TextView(ui()).apply {
                val count = context.getString(R.string.crown_store_detail_element_count, choice.elementCount)
                text = if (current) "$count · ${context.getString(R.string.crown_direct_config_current)}" else count
                maxLines = 1
                setTextColor(context.getColor(R.color.crown_text_secondary))
                textSize = 10f
            })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (current) {
            addView(TextView(ui()).apply {
                text = "✓"
                gravity = android.view.Gravity.CENTER
                textSize = 10f
                setTextColor(context.getColor(R.color.crown_on_accent))
                background = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.crown_picker_check_on_bg)
            }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(4) })
        }
        if (choice.configId != 0L) {
            addView(android.widget.ImageButton(ui()).apply {
                setImageResource(R.drawable.ic_more_vert)
                imageTintList = android.content.res.ColorStateList.valueOf(context.getColor(R.color.crown_text_secondary))
                setBackgroundResource(R.drawable.crown_action_icon_button_bg)
                contentDescription = context.getString(R.string.crown_profile_more, choice.name)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                setOnClickListener { showRowMenu(this, choice) }
            }, LinearLayout.LayoutParams(dp(40), dp(40)))
        }
    }

    // Rows grow and shrink by their height and top gap; the card around them follows,
    // since it wraps its content.
    private fun animateRowSize(row: View, from: Float, to: Float, end: () -> Unit) {
        val params = row.layoutParams as LinearLayout.LayoutParams
        val fullHeight = params.height
        val fullMargin = dp(6)
        android.animation.ValueAnimator.ofFloat(from, to).apply {
            duration = 220
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                params.height = (fullHeight * f).toInt()
                params.topMargin = (fullMargin * f).toInt()
                row.layoutParams = params
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) = end()
            })
            start()
        }
    }

    private fun growIn(row: View) {
        row.alpha = 0f
        row.isEnabled = false
        row.layoutParams.height = 0
        profileList.post {
            row.measure(View.MeasureSpec.makeMeasureSpec(profileList.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            row.layoutParams.height = row.measuredHeight
            animateRowSize(row, 0f, 1f) {
                row.layoutParams.height = LinearLayout.LayoutParams.WRAP_CONTENT
                row.requestLayout()
                row.isEnabled = true
                row.animate().alpha(1f).setDuration(200).start()
            }
        }
    }

    /** Fades the row out, then closes the gap it leaves, then runs [end]. */
    private fun fadeOutRow(row: View, end: () -> Unit) {
        row.isEnabled = false
        row.animate().alpha(0f).setDuration(180).withEndAction {
            row.layoutParams.height = row.height
            animateRowSize(row, 1f, 0f, end)
        }.start()
    }

    private fun showRowMenu(anchor: View, choice: CrownConfigChoice) {
        val popup = androidx.appcompat.widget.PopupMenu(context, anchor)
        popup.menu.add(0, 1, 0, R.string.deck_profile_rename)
        popup.menu.add(0, 2, 1, com.limelight.utils.DangerStyle.menuTitle(context, R.string.deck_profile_delete))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> openNameDialog(choice.configId, choice.name)
                2 -> confirmDelete(choice.configId, choice.name)
            }
            true
        }
        popup.show()
    }

    private fun newProfileRow(): View = TextView(ui()).apply {
        text = "+  " + context.getString(R.string.crown_profile_new)
        gravity = android.view.Gravity.CENTER
        textSize = 13f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setTextColor(context.getColor(R.color.crown_section_label))
        background = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.deck_secondary_button_bg)
        isFocusable = true
        isClickable = true
        setOnClickListener { openNameDialog(null, "") }
    }

    /** Name pop-up for a new profile ([renameId] null) or a rename; the same centred style as delete. */
    private fun openNameDialog(renameId: Long?, currentName: String) {
        val input = EditText(context).apply {
            setBackgroundResource(R.drawable.crown_config_input_bg)
            setTextColor(context.getColor(R.color.crown_text_primary))
            setHintTextColor(context.getColor(R.color.crown_text_secondary))
            setHint(R.string.crown_profile_name_title)
            textSize = 15f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(android.text.InputFilter.LengthFilter(10))
            setPadding(dp(12), 0, dp(12), 0)
            setText(currentName)
            selectAll()
        }
        val error = TextView(ui()).apply {
            setTextColor(context.getColor(R.color.deck_danger))
            textSize = 12f
            visibility = View.GONE
            setPadding(0, dp(6), 0, 0)
        }
        val content = LinearLayout(ui()).apply {
            orientation = LinearLayout.VERTICAL
            addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
            addView(error)
        }
        val holder = arrayOfNulls<android.app.Dialog>(1)
        val save = Runnable {
            val name = input.text.toString().trim()
            when {
                name.isEmpty() || !name.matches(PROFILE_NAME_PATTERN) -> {
                    error.setText(R.string.crown_profile_name_error); error.visibility = View.VISIBLE
                }
                !saveProfileName(name, renameId) -> {
                    error.setText(R.string.config_save_failed); error.visibility = View.VISIBLE
                }
                else -> {
                    if (renameId == null) {
                        Toast.makeText(context, context.getString(R.string.crown_profile_created, name), Toast.LENGTH_SHORT).show()
                    }
                    holder[0]?.dismiss()
                    val before = configIds.toSet()
                    loadAllConfigToSpinner()
                    if (renameId == null) appearingId = configIds.firstOrNull { it !in before }
                    loadCurrentConfig()
                }
            }
        }
        input.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) { save.run(); true } else false
        }
        val dialog = com.limelight.ui.DeckDialog.custom(context,
            context.getString(if (renameId == null) R.string.crown_profile_new_name else R.string.crown_profile_rename),
            content,
            listOf(
                com.limelight.ui.DeckDialog.Button(context.getString(R.string.cancel), false, null),
                com.limelight.ui.DeckDialog.Button(context.getString(R.string.crown_profile_save), true, save,
                    false, false, true)),
            null)
        holder[0] = dialog
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
        input.requestFocus()
    }

    private fun confirmDelete(id: Long, name: String) {
        com.limelight.ui.DeckDialog.confirm(context,
            context.getString(R.string.deck_profile_delete_title),
            context.getString(R.string.deck_profile_delete_message, name),
            listOf(
                com.limelight.ui.DeckDialog.Button(context.getString(R.string.cancel), false, null),
                com.limelight.ui.DeckDialog.Button(context.getString(R.string.action_delete), true, Runnable {
                    val row = if (::profileList.isInitialized) profileList.findViewWithTag<View>(id) else null
                    if (row != null) fadeOutRow(row) { deleteProfile(id) } else deleteProfile(id)
                }, false, true)),
            null).show()
    }

    private fun deleteProfile(id: Long) {
        controllerManager.superConfigDatabaseHelper!!.deleteConfig(id)
        if (preferences.getLong(CURRENT_CONFIG_KEY, 0L) == id) {
            preferences.edit().putLong(CURRENT_CONFIG_KEY, 0L).apply()
        }
        if (sessionConfigId == id) sessionConfigId = null
        loadAllConfigToSpinner()
        if (id == currentConfigId) loadCurrentConfig() else renderProfileList()
    }

    private fun saveProfileName(name: String, renameId: Long?): Boolean {
        val db = controllerManager.superConfigDatabaseHelper!!
        val values = ContentValues().apply { put(COLUMN_STRING_CONFIG_NAME, name) }
        if (renameId == null) {
            values.put(COLUMN_BOOLEAN_TOUCH_ENABLE, true.toString())
            values.put(COLUMN_BOOLEAN_TOUCH_MODE, true.toString())
            values.put(COLUMN_INT_TOUCH_SENSE, 100)
            return db.createConfig(values)
        }
        return try {
            db.updateConfig(renameId, values)
        } catch (error: SQLiteException) {
            Log.e("CrownConfig", "Failed to rename Crown profile", error)
            false
        }
    }

    fun open() {
        // Reopening the panel starts from the icon row, not a half-finished name or delete
        val pages = controllerManager.superPagesController!!
        // Opened from the main panel: Back and "‹ Panel" return to it
        val parent = pages.pageNow.takeIf { it !== pages.pageNull && it !== pageConfig }
        val backButton = pageConfig.findViewById<View>(R.id.config_back_to_panel_button)
        backButton.setOnClickListener {
            if (parent != null) pages.returnOperation()
            else controllerManager.pageSuperMenuController?.showPanel()
        }
        showConfigSection(CONFIG_SECTION_LAYOUT)
        controllerManager.superPagesController!!.openNewPage(pageConfig, fitToViewport = true)
        pageConfig.post {
            if (controllerManager.superPagesController!!.pageNow !== pageConfig) return@post
            // Give the first direction key to the panel without making a touch on
            // the profile picker spend its first tap acquiring focus.
            if (!(::profileList.isInitialized && profileList.childCount > 0 && profileList.getChildAt(0).requestFocus())) {
                pageConfig.requestFocus()
            }
            val scrollView = pageConfig.findViewById<View>(R.id.crown_config_scroll)
            if (scrollView != null) {
                scrollView.scrollTo(0, 0)
            }
        }
        pageConfig.setPageReturnListener(object : SuperPageLayout.ReturnListener {
            override fun returnCallBack() {
                pages.openNewPage(parent ?: pages.pageNull)
            }
        })
    }

    fun hasNavigationFocus(): Boolean = pageConfig.hasFocus() && pageConfig.isShown

    companion object {
        /** The built-in profile is stored as "default"; show it as "Default" in every language. */
        @JvmStatic
        fun displayName(context: Context, name: String?): String =
            if (name == null || name == "default") context.getString(R.string.deck_profile_default_name) else name

        private const val PROFILE_ORDER_KEY = "deck_profile_order"

        /** Profile ids in the order the user arranged them; ids not arranged yet follow, oldest first. */
        @JvmStatic
        fun sortByUserOrder(context: Context, ids: List<Long>): MutableList<Long> {
            val saved = PreferenceManager.getDefaultSharedPreferences(context)
                .getString(PROFILE_ORDER_KEY, "").orEmpty()
                .split(',').mapNotNull { it.trim().toLongOrNull() }
            val rank = saved.withIndex().associate { it.value to it.index }
            return ids.sortedWith(compareBy<Long> { rank[it] ?: Int.MAX_VALUE }.thenBy { it }).toMutableList()
        }

        @JvmStatic
        fun saveUserOrder(context: Context, ids: List<Long>) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString(PROFILE_ORDER_KEY, ids.joinToString(",")).apply()
        }

        private val PROFILE_NAME_PATTERN = Regex("^.{1,10}$")
        private const val CURRENT_CONFIG_KEY = "current_config_id"
        const val COLUMN_STRING_CONFIG_NAME = CrownProfileSchema.CONFIG_NAME_KEY
        const val COLUMN_BOOLEAN_TOUCH_ENABLE = "touch_enable"
        const val COLUMN_BOOLEAN_TOUCH_MODE = "touch_mode"
        internal const val COLUMN_INT_TOUCH_SENSE = "touch_sense"
        const val COLUMN_BOOLEAN_GAME_VIBRATOR = "game_vibrator"
        const val COLUMN_BOOLEAN_BUTTON_VIBRATOR = "button_vibrator"
        const val COLUMN_LONG_CONFIG_ID = "config_id"
        private const val COLUMN_INT_MOUSE_WHEEL_SPEED = "mouse_wheel_speed"
        const val COLUMN_APPLY_TOUCHPAD_SENSITIVITY = "apply_touchpad_sensitivity"
        const val COLUMN_APPLY_MOUSE_WHEEL_SPEED = "apply_mouse_wheel_speed"
        const val COLUMN_BOOLEAN_ENHANCED_TOUCH = "enhanced_touch"
        const val COLUMN_STRING_QUICK_ACTION_IDS = "quick_action_ids"

        private const val CONFIG_SECTION_LAYOUT = 0
        private const val CONFIG_SECTION_TOUCH = 1
        private const val CONFIG_SECTION_FEEDBACK = 2
    }
}
