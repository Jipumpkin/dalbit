package com.limelight.preferences

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.limelight.ArtemisApplication
import com.limelight.R
import com.limelight.binding.input.advance_setting.ControllerManager
import com.limelight.binding.input.advance_setting.element.CrownTemplateBundles.BundleType
import com.limelight.utils.UiHelper

/**
 * Standalone Control Deck (Crown) layout editor, ported from Moonlight V+. Hosts the same overlay hierarchy as the in-stream
 * editor so a saved profile can be rearranged without connecting to a host.
 */
class ControlDeckEditorActivity : Activity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.limelight.ui.UiScale.wrap(this, newBase))
    }

    companion object {
        const val EXTRA_CONFIG_ID = "crown_editor_config_id"

        private const val EXTRA_SET = "crown_editor_set"

        /** [set] is what a profile that was just made begins with. */
        fun createIntent(context: Context, configId: Long, set: BundleType? = null): Intent =
            Intent(context, ControlDeckEditorActivity::class.java).putExtra(EXTRA_CONFIG_ID, configId).putExtra(EXTRA_SET, set?.name)
    }

    private var controllerManager: ControllerManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientation()
        UiHelper.setLocale(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Match the stream window so the canvas keeps the same anchor basis with cutouts.
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContentView(R.layout.activity_crown_editor)

        val configId = intent.getLongExtra(EXTRA_CONFIG_ID, 0L)
        val manager = ControllerManager(findViewById(R.id.crown_editor_root), this)
        val database = manager.superConfigDatabaseHelper
        if (database == null || !database.configExists(configId)) {
            database?.close()
            finish()
            return
        }
        controllerManager = manager
        manager.pageConfigController!!.currentConfigId = configId
        val elementController = manager.elementController!!
        elementController.loadAllElement(configId)
        elementController.enterEditMode { finish() }
        // Not again when the system brings the editor back
        if (savedInstanceState == null) intent.getStringExtra(EXTRA_SET)?.let { elementController.beginWithBundle(BundleType.valueOf(it)) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientation()
    }

    private fun applyOrientation() {
        requestedOrientation = if (ArtemisApplication.isPhone(this)) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // As in the stream: what is open closes first, then the editor
        val editor = controllerManager?.elementController
        if (editor != null && editor.isEditing()) editor.editBack() else super.onBackPressed()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        controllerManager?.elementController?.handleEditKey(event) == true || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        controllerManager?.elementController?.handleEditKey(event) == true || super.onKeyUp(keyCode, event)

    override fun onStop() {
        controllerManager?.elementController?.flushSettings()
        super.onStop()
    }

    override fun onDestroy() {
        controllerManager?.elementController?.dispose()
        controllerManager?.superConfigDatabaseHelper?.close()
        controllerManager = null
        super.onDestroy()
    }
}
