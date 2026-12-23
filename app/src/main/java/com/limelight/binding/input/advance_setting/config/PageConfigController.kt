/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.config

import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.SystemClock
import android.preference.PreferenceManager
import android.util.Log
import android.view.MotionEvent
import android.view.View

import com.limelight.Game // 确保导入 Game 类
import com.limelight.R
import com.limelight.binding.input.advance_setting.ControllerManager
import com.limelight.binding.input.advance_setting.CrownConfigChoice
import com.limelight.binding.input.advance_setting.CrownConfigChoiceFactory
import com.limelight.binding.input.advance_setting.share.CrownProfileSchema
import com.limelight.binding.input.advance_setting.share.CrownProfileShareManager

import java.util.ArrayList

/** The profiles and the settings each one carries; DeckPanel shows them. */
class PageConfigController(private val controllerManager: ControllerManager, private val context: Context) {

    var currentConfigId: Long = 0L
    var sessionConfigId: Long? = null
        private set
    private val preferences = PreferenceManager.getDefaultSharedPreferences(context)
    private var configIds: MutableList<Long> = ArrayList()

    fun initConfig() {
        loadConfigIds()
        loadCurrentConfig()
    }

    private fun loadConfigIds() {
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
        loadConfigIds()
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

    fun setTouchEnabled(enabled: Boolean) {
        save(COLUMN_BOOLEAN_TOUCH_ENABLE, enabled)
        controllerManager.touchController!!.enableTouch(enabled)
    }

    /** Toggles the current profile and applies the result immediately. */
    fun toggleTouchEnabled(): Boolean {
        val enabled = !isTouchEnabled()
        setTouchEnabled(enabled)
        return enabled
    }

    // Artemis KR: the app's own mouse mode is the source of truth; a profile shows it instead of overriding it.
    fun isTrackpad(): Boolean = (context as? Game)?.isCrownTouchTrackpad() ?: false

    fun setTrackpad(enabled: Boolean) {
        save(COLUMN_BOOLEAN_TOUCH_MODE, enabled)
        controllerManager.touchController!!.setTouchMode(enabled)
    }

    /** Only means something while the trackpad is off. */
    fun isMultiTouch(): Boolean = (context as? Game)?.isCrownMultiTouch() ?: isBooleanConfigEnabled(COLUMN_BOOLEAN_ENHANCED_TOUCH)

    fun setMultiTouch(enabled: Boolean) {
        save(COLUMN_BOOLEAN_ENHANCED_TOUCH, enabled)
        controllerManager.touchController!!.setEnhancedTouch(enabled)
    }

    fun isGameVibrationEnabled(): Boolean = isBooleanConfigEnabled(COLUMN_BOOLEAN_GAME_VIBRATOR)

    fun setGameVibrationEnabled(enabled: Boolean) {
        save(COLUMN_BOOLEAN_GAME_VIBRATOR, enabled)
        controllerManager.elementController!!.setGameVibrator(enabled)
    }

    fun isButtonVibrationEnabled(): Boolean = isBooleanConfigEnabled(COLUMN_BOOLEAN_BUTTON_VIBRATOR)

    fun setButtonVibrationEnabled(enabled: Boolean) {
        save(COLUMN_BOOLEAN_BUTTON_VIBRATOR, enabled)
        controllerManager.elementController!!.setButtonVibrator(enabled)
    }

    fun isVibrationEnabled(): Boolean = isGameVibrationEnabled() || isButtonVibrationEnabled()

    fun setVibrationEnabled(enabled: Boolean) {
        setGameVibrationEnabled(enabled)
        setButtonVibrationEnabled(enabled)
    }

    private fun save(column: String, value: Boolean) {
        val values = ContentValues()
        values.put(column, value.toString())
        controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, values)
    }

    /** A number of the profile that takes the place of the app's own only while [applies]. */
    inner class Parameter(private val column: String, private val flag: String, private val default: Int,
                          val max: Int, private val apply: (Int) -> Unit) {
        var value: Int
            get() = (controllerManager.superConfigDatabaseHelper!!
                .queryConfigAttribute(currentConfigId, column, default.toLong()) as Long).toInt().coerceIn(1, max)
            set(value) {
                val values = ContentValues()
                values.put(column, value.coerceIn(1, max))
                controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, values)
                load()
            }

        var applies: Boolean
            get() = controllerManager.superConfigDatabaseHelper!!.queryConfigAttribute(currentConfigId, flag, 0L) == 1L
            set(on) {
                val values = ContentValues()
                values.put(flag, if (on) 1 else 0)
                controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, values)
                load()
            }

        fun load() { if (applies) apply(value) }
    }

    val pointerSpeed = Parameter(COLUMN_INT_TOUCH_SENSE, COLUMN_APPLY_TOUCHPAD_SENSITIVITY, 100, 1000) {
        controllerManager.touchController!!.adjustTouchSense(it)
    }
    val wheelSpeed = Parameter(COLUMN_INT_MOUSE_WHEEL_SPEED, COLUMN_APPLY_MOUSE_WHEEL_SPEED, 20, 100) {
        (context as Game).updateCrownWheelSpeed(it)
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
        controllerManager.touchController!!.enableTouch(isTouchEnabled())
        if ((context as Game).shouldApplyCrownInputProfile(currentConfigId)) {
            pointerSpeed.load()
            wheelSpeed.load()
        }
        controllerManager.elementController!!.setGameVibrator(isGameVibrationEnabled())
        controllerManager.elementController!!.setButtonVibrator(isButtonVibrationEnabled())
        controllerManager.elementController!!.loadAllElement(currentConfigId)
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

    /** The layout in use, small; null for a profile without layout data. */
    fun currentPreview(): CrownProfileShareManager.ProfilePreview? = runCatching {
        CrownProfileShareManager.parsePreview(controllerManager.superConfigDatabaseHelper!!.exportConfig(currentConfigId), null)
    }.getOrNull()

    /** Every profile, in the order the user gave them. */
    fun profiles(): List<CrownConfigChoice> {
        val choices = CrownConfigChoiceFactory.create(controllerManager.superConfigDatabaseHelper!!, configIds, currentConfigId)
            .associateBy { it.configId }
        return configIds.mapNotNull { choices[it] }
    }

    fun isValidName(name: String): Boolean = name.matches(PROFILE_NAME_PATTERN)

    fun deleteProfile(id: Long) {
        controllerManager.superConfigDatabaseHelper!!.deleteConfig(id)
        if (preferences.getLong(CURRENT_CONFIG_KEY, 0L) == id) {
            preferences.edit().putLong(CURRENT_CONFIG_KEY, 0L).apply()
        }
        if (sessionConfigId == id) sessionConfigId = null
        loadConfigIds()
        if (id == currentConfigId) loadCurrentConfig()
    }

    /** Makes a profile and changes to it; see the other [createProfile]. */
    fun createProfile(name: String, copyOf: Long?): Boolean {
        val id = createProfile(controllerManager.superConfigDatabaseHelper!!, name, copyOf) ?: return false
        switchDirectlyToConfig(id)
        return true
    }

    /** Another name for a profile; initConfig() then takes it in. */
    fun renameProfile(id: Long, name: String): Boolean {
        val values = ContentValues().apply { put(COLUMN_STRING_CONFIG_NAME, name) }
        return try {
            controllerManager.superConfigDatabaseHelper!!.updateConfig(id, values)
        } catch (error: SQLiteException) {
            Log.e("CrownConfig", "Failed to rename Crown profile", error)
            false
        }
    }

    companion object {
        /** The built-in profile is stored as "default"; show it as "Default" in every language. */
        @JvmStatic
        fun displayName(context: Context, name: String?): String =
            if (name == null || name == "default") context.getString(R.string.deck_profile_default_name) else name

        /** Makes an empty profile, or one with the layout and settings of [copyOf]; its id, or null when that failed. */
        fun createProfile(db: SuperConfigDatabaseHelper, name: String, copyOf: Long?): Long? {
            val before = db.queryAllConfigIds().toSet()
            val made = if (copyOf == null) db.createConfig(ContentValues().apply {
                put(COLUMN_STRING_CONFIG_NAME, name)
                put(COLUMN_BOOLEAN_TOUCH_ENABLE, true.toString())
                put(COLUMN_BOOLEAN_TOUCH_MODE, true.toString())
                put(COLUMN_INT_TOUCH_SENSE, 100)
            }) else runCatching {
                val copy = CrownProfileShareManager.parseImportText(db.exportConfig(copyOf)).copy(installName = name)
                db.importConfig(CrownProfileShareManager.payloadForInstallAsNew(copy)) == 0
            }.getOrDefault(false)
            return if (made) db.queryAllConfigIds().firstOrNull { it !in before } else null
        }

        /** What a new profile is called when nobody names it: "Profile" and the first free number. */
        fun freeName(context: Context, taken: Collection<String>): String =
            generateSequence(taken.size.coerceAtLeast(1)) { it + 1 }.map { context.getString(R.string.deck_profile_numbered, it) }.first { it !in taken }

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

        /** How long a name can be where there is little room for it, in the stream. */
        const val NAME_LIMIT = 10
        private val PROFILE_NAME_PATTERN = Regex("^.{1,$NAME_LIMIT}$")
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
    }
}
