// 참고: PcView.java (화면 준비 순서).
package com.limelight.ui.settings

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import com.limelight.profiles.ProfilesManager
import com.limelight.utils.UiHelper

/** The settings, for everything, one PC or one app of it. Opened through [SettingsEntry]. */
class SettingsActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.limelight.ui.UiScale.wrap(this, newBase))
    }

    /** Keeps the scope and category when the window is recreated. */
    class Holder(app: Application) : AndroidViewModel(app) {
        val model = SettingsModel(app)
        var opened = false
    }

    private lateinit var model: SettingsModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UiHelper.setLocale(this)
        ProfilesManager.getInstance().load(this)
        val holder = ViewModelProvider(this)[Holder::class.java]
        model = holder.model
        // Only the first time: a recreated window keeps the scope the user moved to. After the system ended the app there is
        // nothing to keep, and the settings must not silently become those for everything
        if (!holder.opened) SettingsEntry.apply(intent, model)
        holder.opened = true
        showSettingsScreen(this, model)
        UiHelper.notifyNewComposeRoot(this)
    }

    override fun onResume() {
        super.onResume()
        // A screen opened from here (Control Deck profiles) or a stream may have changed something
        model.refresh()
    }
}
