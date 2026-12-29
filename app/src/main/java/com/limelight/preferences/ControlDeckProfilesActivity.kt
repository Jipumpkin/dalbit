package com.limelight.preferences

import android.content.ContentValues
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.preference.PreferenceManager
import com.limelight.ui.status.Notice
import com.limelight.BuildConfig
import com.limelight.R
import com.limelight.binding.input.advance_setting.config.PageConfigController
import com.limelight.binding.input.advance_setting.element.CrownTemplateBundles.BundleType
import com.limelight.binding.input.advance_setting.share.CrownProfileShareManager
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper
import com.limelight.ui.deck.DeckProfile
import com.limelight.ui.deck.DeckProfilesActions
import com.limelight.ui.deck.DeckProfilesModel
import com.limelight.ui.deck.ProfileStart
import com.limelight.ui.deck.showDeckProfilesScreen
import com.limelight.utils.UiHelper
import java.io.File

/**
 * Control Deck profiles outside a stream: pick the profile to use, edit layouts without a PC,
 * and import or export profiles as files (the Moonlight V+ Crown .crown.json format).
 * The screen itself is ui/deck/DeckProfilesScreen.kt.
 */
class ControlDeckProfilesActivity : AppCompatActivity(), DeckProfilesActions {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.limelight.ui.UiScale.wrap(this, newBase))
    }

    private val model = DeckProfilesModel()
    private lateinit var database: SuperConfigDatabaseHelper
    private var pendingExport: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UiHelper.setLocale(this)
        setTitle(R.string.deck_profiles_title)
        database = SuperConfigDatabaseHelper(this)
        showDeckProfilesScreen(this, model, this)
        UiHelper.notifyNewComposeRoot(this)
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onDestroy() {
        database.close()
        super.onDestroy()
    }

    private val preferences get() = PreferenceManager.getDefaultSharedPreferences(this)

    private fun reload() {
        var ids = database.queryAllConfigIds()
        if (!ids.contains(0L)) {
            // The default profile always exists (the stream creates it the same way)
            database.insertConfig(ContentValues().apply {
                put(PageConfigController.COLUMN_LONG_CONFIG_ID, 0L)
                put(PageConfigController.COLUMN_STRING_CONFIG_NAME, "default")
            })
            ids = database.queryAllConfigIds()
        }
        model.profiles = PageConfigController.sortByUserOrder(this, ids).map { id ->
            DeckProfile(
                id = id,
                name = PageConfigController.displayName(this, database.queryConfigAttribute(id, PageConfigController.COLUMN_STRING_CONFIG_NAME, "default") as? String),
                buttons = database.queryAllElementIds(id).size,
                preview = runCatching { CrownProfileShareManager.parsePreview(database.exportConfig(id)) }.getOrNull()
            )
        }
        model.current = preferences.getLong(CURRENT_CONFIG_KEY, 0L).takeIf { it in ids } ?: 0L
    }

    private fun failed() = Notice.failed(this, R.string.deck_profile_failed)

    // ---- actions ----

    override fun close() = finish()

    override fun use(profile: DeckProfile) {
        preferences.edit().putLong(CURRENT_CONFIG_KEY, profile.id).apply()
        Notice.done(this, getString(R.string.deck_profile_used, profile.name))
        model.current = profile.id
    }

    override fun edit(profile: DeckProfile) = startActivity(ControlDeckEditorActivity.createIntent(this, profile.id))

    override fun create(name: String, start: ProfileStart, set: BundleType?) {
        val id = PageConfigController.createProfile(database, name, if (start == ProfileStart.COPY) 0L else null) ?: return failed()
        // The set needs the editor's canvas, to lay its buttons out on
        startActivity(ControlDeckEditorActivity.createIntent(this, id, set?.takeIf { start == ProfileStart.SET }))
    }

    override fun rename(profile: DeckProfile, name: String) {
        database.updateConfig(profile.id, ContentValues().apply {
            put(PageConfigController.COLUMN_STRING_CONFIG_NAME, name)
        })
        reload()
    }

    override fun duplicate(profile: DeckProfile) {
        if (PageConfigController.createProfile(database, getString(R.string.deck_profile_copy_name, profile.name), profile.id) == null) failed()
        reload()
    }

    override fun move(from: Int, to: Int) {
        model.profiles = model.profiles.toMutableList().apply { add(to, removeAt(from)) }
        PageConfigController.saveUserOrder(this, model.profiles.map { it.id })
    }

    override fun delete(profile: DeckProfile) {
        database.deleteConfig(profile.id)
        if (preferences.getLong(CURRENT_CONFIG_KEY, 0L) == profile.id) {
            preferences.edit().putLong(CURRENT_CONFIG_KEY, 0L).apply()
        }
        reload()
    }

    // ---- files ----

    private fun bundleFor(profile: DeckProfile): String {
        val info = packageManager.getPackageInfo(packageName, 0)
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()
        val metrics = resources.displayMetrics
        val orientation = when (resources.configuration.orientation) {
            Configuration.ORIENTATION_LANDSCAPE -> "landscape"
            Configuration.ORIENTATION_PORTRAIT -> "portrait"
            else -> "unknown"
        }
        return CrownProfileShareManager.createBundle(
            profileName = profile.name,
            payload = database.exportConfig(profile.id),
            metadata = CrownProfileShareManager.ExportMetadata(
                packageName = packageName,
                appVersionCode = versionCode,
                appVersionName = info.versionName ?: "",
                layoutBasis = CrownProfileShareManager.LayoutBasis(
                    metrics.widthPixels, metrics.heightPixels, metrics.densityDpi, metrics.density, orientation
                )
            )
        )
    }

    override fun export(profile: DeckProfile) {
        try {
            pendingExport = bundleFor(profile)
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, CrownProfileShareManager.suggestedFileName(profile.name))
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_EXPORT)
        } catch (e: Exception) {
            Log.e(TAG, "Export failed", e)
            failed()
        }
    }

    override fun share(profile: DeckProfile) {
        try {
            val dir = File(cacheDir, "control_deck").apply { mkdirs() }
            val file = File(dir, CrownProfileShareManager.suggestedFileName(profile.name))
            file.writeText(bundleFor(profile))
            val uri = FileProvider.getUriForFile(this, BuildConfig.APPLICATION_ID + ".fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND)
                .setType("application/json")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, getString(R.string.deck_profile_share)))
        } catch (e: Exception) {
            Log.e(TAG, "Share failed", e)
            failed()
        }
    }

    override fun import() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    private fun importFrom(uri: Uri) {
        var done = false
        val message = try {
            val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw IllegalStateException("empty")
            val profile = CrownProfileShareManager.parseImportText(text)
            when (database.importConfig(CrownProfileShareManager.payloadForInstallAsNew(profile))) {
                0 -> { done = true; getString(R.string.deck_profile_imported, profile.name) }
                -3 -> getString(R.string.deck_profile_import_newer)
                else -> getString(R.string.deck_profile_import_invalid)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Import failed", e)
            getString(R.string.deck_profile_import_invalid)
        }
        Notice.say(this, message, done)
        reload()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            pendingExport = null
            return
        }
        when (requestCode) {
            REQUEST_IMPORT -> importFrom(uri)
            REQUEST_EXPORT -> {
                val text = pendingExport ?: return
                pendingExport = null
                val ok = runCatching {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                }.getOrDefault(false)
                Notice.say(this, getString(if (ok) R.string.deck_profile_exported else R.string.deck_profile_failed), ok)
            }
        }
    }

    private companion object {
        const val TAG = "ControlDeckProfiles"
        const val CURRENT_CONFIG_KEY = "current_config_id"
        const val REQUEST_IMPORT = 4101
        const val REQUEST_EXPORT = 4102
    }
}
