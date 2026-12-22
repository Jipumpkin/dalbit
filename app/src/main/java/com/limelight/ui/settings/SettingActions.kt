// 참고: 옛 preferences/StreamSettings.java의 항목별 동작과 부수 효과.
package com.limelight.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.content.FileProvider
import com.limelight.DebugInfoActivity
import com.limelight.GameMenu
import com.limelight.LimeLog
import com.limelight.PcView
import com.limelight.ProfilesActivity
import com.limelight.R
import com.limelight.preferences.ControlDeckProfilesActivity
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.profiles.SettingsProfile
import com.limelight.ui.ThemeMode
import com.limelight.utils.FileUriUtils
import com.limelight.utils.HelpLauncher
import com.limelight.utils.NetworkProfileDetector
import com.limelight.utils.PerformanceDataTracker
import java.io.File
import kotlin.system.exitProcess

/** Changes made on the screen, with what has to happen along with them, and the rows that open something. */
internal class SettingActions(
    private val activity: ComponentActivity,
    private val model: SettingsModel,
    private val pickSpecialKeys: () -> Unit,
    private val askForLocation: () -> Unit,
) {
    fun set(spec: SettingSpec, value: Any) = changing(spec) {
        model.set(spec, value)?.let(::tellBitrate)
    }

    /** The bitrate changed along with a resolution or frame rate. */
    fun tellBitrate(bitrate: Int) {
        val range = SettingsRegistry.find("seekbar_bitrate_kbps")!!.range!!
        toast(activity.getString(R.string.settings_bitrate_too, range.number(bitrate)))
    }

    fun reset(spec: SettingSpec) = changing(spec) { model.reset(spec) }

    private fun changing(spec: SettingSpec, change: () -> Unit) {
        val before = model.settings.value(spec)
        change()
        val now = model.settings.value(spec)
        if (now == before) return
        when (spec.key) {
            ThemeMode.KEY -> ThemeMode.set(now?.toString())
            LANGUAGE -> activity.recreate()
            "checkbox_enable_perf_logging" -> if (now != true) PerformanceDataTracker().clearLogs(activity)
        }
    }

    /** An action or link row that needs no dialog of this screen. */
    fun open(spec: SettingSpec) {
        when (spec.key) {
            "pref_profiles_overview" -> start(
                Intent(activity, ProfilesActivity::class.java).putExtra(ProfilesActivity.EXTRA_KIND, SettingsProfile.KIND_USAGE)
            )
            "control_deck_profiles" -> start(Intent(activity, ControlDeckProfilesActivity::class.java))
            "pref_debug_info" -> start(Intent(activity, DebugInfoActivity::class.java))
            "pref_add_current_wifi" ->
                if (activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) addCurrentWifi()
                else askForLocation()
            "import_special_button_file" -> pickSpecialKeys()
            "share_performance_logs" -> shareLogs()
            else -> {
                val url = spec.url ?: if (spec.urlRes != 0) activity.getString(spec.urlRes) else return
                HelpLauncher.launchUrl(activity, url)
            }
        }
    }

    fun onLocationAnswer(granted: Boolean) =
        if (granted) addCurrentWifi() else toast(activity.getString(R.string.home_wifi_permission_denied), long = true)

    private fun addCurrentWifi() {
        val ssid = NetworkProfileDetector.getCurrentSsid(activity)
            ?: return toast(activity.getString(R.string.home_wifi_unknown), long = true)
        val spec = SettingsRegistry.find("edit_home_wifi_ssids")!!
        val saved = model.settings.value(spec)?.toString().orEmpty()
        if (saved.split(',', '\n').any { it.trim() == ssid }) {
            return toast(activity.getString(R.string.home_wifi_already, ssid))
        }
        model.set(spec, if (saved.isBlank()) ssid else "${saved.trim()}, $ssid")
        toast(activity.getString(R.string.home_wifi_added, ssid))
    }

    fun importSpecialKeys(uri: Uri) = try {
        val text = FileUriUtils.openUriForRead(activity, uri)
        if (text.isNullOrEmpty()) {
            toast(activity.getString(R.string.pref_empty_file))
        } else {
            activity.getSharedPreferences(GameMenu.PREF_NAME, Context.MODE_PRIVATE).edit()
                .putString(GameMenu.KEY_NAME, text).apply()
            toast(activity.getString(R.string.pref_import_success))
        }
    } catch (e: Exception) {
        toast(activity.getString(R.string.pref_error_occurred) + e.message)
    }

    private fun shareLogs() {
        val logs = PerformanceDataTracker().getLog(activity)
        if (logs.isNullOrEmpty()) return toast(activity.getString(R.string.toast_no_logs))
        try {
            val file = File(activity.cacheDir, "artemistics_logs.txt")
            file.writeText(logs)
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".fileprovider", file)
            val mail = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(activity.getString(R.string.email_recipient)))
                .putExtra(Intent.EXTRA_SUBJECT, activity.getString(R.string.email_subject))
                .putExtra(Intent.EXTRA_TEXT, activity.getString(R.string.email_prefix_message))
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(Intent.createChooser(mail, activity.getString(R.string.email_chooser_title)))
        } catch (e: ActivityNotFoundException) {
            toast(activity.getString(R.string.toast_no_email_clients))
        } catch (e: java.io.IOException) {
            LimeLog.warning("Settings: could not write the log file: $e")
            toast(activity.getString(R.string.pref_error_occurred) + e.message)
        }
    }

    private fun start(intent: Intent) = activity.startActivity(intent)

    private fun toast(text: String, long: Boolean = false) =
        Toast.makeText(activity, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}

private const val LANGUAGE = "list_languages"

/** The language as this app has it stored now. */
internal fun storedLanguage(context: Context): String = PreferenceConfiguration.readPreferences(context).language

/** Closes the settings. The screens behind keep their old language, so a new one restarts the app's first screen. */
internal fun leaveSettings(activity: ComponentActivity, model: SettingsModel) {
    val language = storedLanguage(activity)
    if (language != model.languageAtStart) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            activity.startActivity(
                Intent(activity, PcView::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } else if (language == PreferenceConfiguration.DEFAULT_LANGUAGE) {
            Toast.makeText(activity, R.string.toast_language_reset_restart, Toast.LENGTH_LONG).show()
            exitProcess(0)
        }
    }
    activity.finish()
}

@Composable
internal fun rememberSettingActions(activity: ComponentActivity, model: SettingsModel): SettingActions {
    lateinit var actions: SettingActions
    val file = rememberLauncherForActivityResult(OpenJson) { uri -> if (uri != null) actions.importSpecialKeys(uri) }
    // Android 12 ignores a request for the exact location alone
    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        actions.onLocationAnswer(it[Manifest.permission.ACCESS_FINE_LOCATION] == true)
    }
    actions = remember(activity, model) {
        SettingActions(
            activity, model,
            pickSpecialKeys = {
                try {
                    file.launch(arrayOf("application/json"))
                } catch (e: ActivityNotFoundException) {
                    LimeLog.warning("Settings: no file picker: $e")
                }
            },
            askForLocation = {
                location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            },
        )
    }
    return actions
}

private object OpenJson : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).addCategory(Intent.CATEGORY_OPENABLE)
}
