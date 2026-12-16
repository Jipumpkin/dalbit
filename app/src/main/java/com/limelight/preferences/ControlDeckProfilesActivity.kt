package com.limelight.preferences

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.limelight.BuildConfig
import com.limelight.R
import com.limelight.binding.input.advance_setting.CrownThumbnailView
import com.limelight.binding.input.advance_setting.config.PageConfigController
import com.limelight.binding.input.advance_setting.share.CrownProfileShareManager
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper
import com.limelight.profiles.ProfilesAdapter
import com.limelight.utils.UiHelper
import java.io.File

/**
 * Control Deck profiles outside a stream: pick the profile to use, edit layouts without a PC,
 * and import or export profiles as files (the Moonlight V+ Crown .crown.json format).
 */
class ControlDeckProfilesActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: android.content.Context) {
        // Smaller on phones, at the Control Deck scale
        super.attachBaseContext(com.limelight.ui.DeckScale.activityBase(newBase))
    }

    private data class Profile(
        val id: Long,
        val name: String,
        val elementCount: Int,
        val preview: CrownProfileShareManager.ProfilePreview?
    )

    private lateinit var database: SuperConfigDatabaseHelper
    private lateinit var adapter: Adapter
    private lateinit var touchHelper: ItemTouchHelper
    private var pendingExport: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.deck_profiles_title)
        setContentView(R.layout.activity_control_deck_profiles)
        com.limelight.utils.ScreenHeader.install(this, R.string.deck_profiles_title)
        database = SuperConfigDatabaseHelper(this)

        val list = findViewById<RecyclerView>(R.id.deckProfilesList)
        list.layoutManager = LinearLayoutManager(this)
        adapter = Adapter()
        list.adapter = adapter
        // Drag a profile by its handle (or after a long press) to change the order
        touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            private var moved = false
            override fun getMovementFlags(rv: RecyclerView, holder: RecyclerView.ViewHolder) =
                if (holder.bindingAdapterPosition >= ACTIONS) super.getMovementFlags(rv, holder) else 0

            override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
                val a = from.bindingAdapterPosition
                val b = to.bindingAdapterPosition
                if (a < ACTIONS || b < ACTIONS) return false
                adapter.move(a - ACTIONS, b - ACTIONS)
                moved = true
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    viewHolder.itemView.scaleX = 1.02f
                    viewHolder.itemView.scaleY = 1.02f
                }
            }

            override fun clearView(rv: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(rv, viewHolder)
                viewHolder.itemView.scaleX = 1f
                viewHolder.itemView.scaleY = 1f
                if (moved) {
                    moved = false
                    PageConfigController.saveUserOrder(this@ControlDeckProfilesActivity, adapter.ids())
                    // Rebind so the first and last rows get their rounded card corners again
                    @Suppress("NotifyDataSetChanged")
                    adapter.notifyDataSetChanged()
                }
            }
        }).also { it.attachToRecyclerView(list) }
        // Same cards as the settings and the settings profiles, in a centered column
        list.addItemDecoration(ProfilesAdapter.CardDecoration(this))
        list.addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(outRect: android.graphics.Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                // Gap between the actions card and the profiles card
                if (parent.getChildAdapterPosition(view) == ACTIONS) outRect.top = (20 * resources.displayMetrics.density).toInt()
            }
        })
        val density = resources.displayMetrics.density
        list.addOnLayoutChangeListener { v, left, _, right, _, _, _, _, _ ->
            val side = maxOf((12 * density).toInt(), (right - left - (900 * density).toInt()) / 2)
            if (v.paddingLeft != side || v.paddingRight != side) {
                v.post { v.setPadding(side, v.paddingTop, side, v.paddingBottom) }
            }
        }
        UiHelper.notifyNewRootView(this)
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

    private fun currentId(ids: List<Long>): Long =
        preferences.getLong(CURRENT_CONFIG_KEY, 0L).takeIf { it in ids } ?: 0L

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
        val current = currentId(ids)
        val profiles = PageConfigController.sortByUserOrder(this, ids).map { id ->
            Profile(
                id = id,
                name = nameOf(id),
                elementCount = database.queryAllElementIds(id).size,
                preview = runCatching { CrownProfileShareManager.parsePreview(database.exportConfig(id)) }.getOrNull()
            )
        }
        adapter.submit(profiles, current)
    }

    private fun nameOf(id: Long): String {
        val name = database.queryConfigAttribute(id, PageConfigController.COLUMN_STRING_CONFIG_NAME, "default") as? String
        return if (id == 0L && (name == null || name == "default")) getString(R.string.deck_profile_default_name)
        else name ?: "default"
    }

    // ---- actions ----

    private fun showProfileMenu(anchor: View, profile: Profile, isCurrent: Boolean) {
        val popup = PopupMenu(this, anchor)
        val menu = popup.menu
        if (!isCurrent) menu.add(0, 1, 0, R.string.deck_profile_use)
        menu.add(0, 2, 1, R.string.game_menu_edit_mode)
        menu.add(0, 3, 2, R.string.deck_profile_rename)
        menu.add(0, 4, 3, R.string.deck_profile_duplicate)
        menu.add(0, 5, 4, R.string.deck_profile_export)
        menu.add(0, 6, 5, R.string.deck_profile_share)
        if (profile.id != 0L) menu.add(0, 7, 6, com.limelight.utils.DangerStyle.menuTitle(this, R.string.deck_profile_delete))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> useProfile(profile)
                2 -> startActivity(ControlDeckEditorActivity.createIntent(this, profile.id))
                3 -> askName(R.string.deck_profile_rename, profile.name) { rename(profile, it) }
                4 -> duplicate(profile)
                5 -> exportToFile(profile)
                6 -> share(profile)
                7 -> confirmDelete(profile)
            }
            true
        }
        popup.show()
    }

    private fun useProfile(profile: Profile) {
        preferences.edit().putLong(CURRENT_CONFIG_KEY, profile.id).apply()
        Toast.makeText(this, getString(R.string.deck_profile_used, profile.name), Toast.LENGTH_SHORT).show()
        reload()
    }

    private fun createProfile(name: String) {
        val values = ContentValues().apply {
            put(PageConfigController.COLUMN_STRING_CONFIG_NAME, name)
            put(PageConfigController.COLUMN_BOOLEAN_TOUCH_ENABLE, true.toString())
            put(PageConfigController.COLUMN_BOOLEAN_TOUCH_MODE, true.toString())
            put(PageConfigController.COLUMN_INT_TOUCH_SENSE, 100)
        }
        if (!database.createConfig(values)) {
            Toast.makeText(this, R.string.deck_profile_failed, Toast.LENGTH_SHORT).show()
        }
        reload()
    }

    private fun rename(profile: Profile, name: String) {
        database.updateConfig(profile.id, ContentValues().apply {
            put(PageConfigController.COLUMN_STRING_CONFIG_NAME, name)
        })
        reload()
    }

    private fun duplicate(profile: Profile) {
        val result = runCatching {
            val imported = CrownProfileShareManager.parseImportText(database.exportConfig(profile.id))
                .copy(installName = getString(R.string.deck_profile_copy_name, profile.name))
            database.importConfig(CrownProfileShareManager.payloadForInstallAsNew(imported))
        }.getOrDefault(-1)
        if (result != 0) Toast.makeText(this, R.string.deck_profile_failed, Toast.LENGTH_SHORT).show()
        reload()
    }

    private fun confirmDelete(profile: Profile) {
        AlertDialog.Builder(this)
            .setTitle(R.string.deck_profile_delete)
            .setMessage(getString(R.string.deck_profile_delete_confirm, profile.name))
            .setPositiveButton(R.string.deck_profile_delete) { _, _ ->
                database.deleteConfig(profile.id)
                if (preferences.getLong(CURRENT_CONFIG_KEY, 0L) == profile.id) {
                    preferences.edit().putLong(CURRENT_CONFIG_KEY, 0L).apply()
                }
                reload()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .also { com.limelight.utils.DangerStyle.markPositive(it) }
    }

    private fun askName(titleRes: Int, initial: String, onName: (String) -> Unit) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setSingleLine()
            setText(initial)
            setSelection(text.length)
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        AlertDialog.Builder(this)
            .setTitle(titleRes)
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) onName(name)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .also { com.limelight.utils.DialogButtonStyle.restyle(it) }
    }

    // ---- files ----

    private fun bundleFor(profile: Profile): String {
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

    private fun exportToFile(profile: Profile) {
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
            Toast.makeText(this, R.string.deck_profile_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun share(profile: Profile) {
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
            Toast.makeText(this, R.string.deck_profile_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun startImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    private fun importFrom(uri: Uri) {
        val message = try {
            val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw IllegalStateException("empty")
            val profile = CrownProfileShareManager.parseImportText(text)
            when (database.importConfig(CrownProfileShareManager.payloadForInstallAsNew(profile))) {
                0 -> getString(R.string.deck_profile_imported, profile.name)
                -3 -> getString(R.string.deck_profile_import_newer)
                else -> getString(R.string.deck_profile_import_invalid)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Import failed", e)
            getString(R.string.deck_profile_import_invalid)
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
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
                Toast.makeText(this, if (ok) R.string.deck_profile_exported else R.string.deck_profile_failed,
                    Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ---- list ----

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var profiles: List<Profile> = emptyList()
        private var current = 0L

        fun ids() = profiles.map { it.id }

        fun move(from: Int, to: Int) {
            val list = profiles.toMutableList()
            list.add(to, list.removeAt(from))
            profiles = list
            notifyItemMoved(from + ACTIONS, to + ACTIONS)
        }

        fun submit(items: List<Profile>, currentId: Long) {
            profiles = items
            current = currentId
            @Suppress("NotifyDataSetChanged")
            notifyDataSetChanged()
        }

        // Card 0: the two actions. Card 1: the profiles.
        override fun getItemCount() = ACTIONS + profiles.size
        override fun getItemViewType(position: Int) = if (position < ACTIONS) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            val layout = if (viewType == 0) R.layout.row_control_deck_action else R.layout.row_control_deck_profile
            return object : RecyclerView.ViewHolder(inflater.inflate(layout, parent, false)) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val view = holder.itemView
            if (position < ACTIONS) {
                val title = view.findViewById<TextView>(R.id.deckActionTitle)
                if (position == 0) {
                    title.setText(R.string.deck_profile_new)
                    view.setOnClickListener { askName(R.string.deck_profile_new, "") { createProfile(it) } }
                } else {
                    title.setText(R.string.deck_profile_import)
                    view.setOnClickListener { startImport() }
                }
                // section, highlight colour, first row, last row (read by the card decoration)
                view.setTag(R.id.profile_row_info, intArrayOf(0, 0, if (position == 0) 1 else 0, if (position == ACTIONS - 1) 1 else 0))
                return
            }
            val index = position - ACTIONS
            val profile = profiles[index]
            val isCurrent = profile.id == current
            view.findViewById<CrownThumbnailView>(R.id.deckProfileThumbnail).bind(profile.preview)
            view.findViewById<TextView>(R.id.deckProfileName).text = profile.name
            // The default profile cannot be deleted: say so next to its name
            view.findViewById<TextView>(R.id.deckProfileBadge).visibility = if (profile.id == 0L) View.VISIBLE else View.GONE
            val count = resources.getQuantityString(R.plurals.deck_profile_button_count, profile.elementCount, profile.elementCount)
            view.findViewById<TextView>(R.id.deckProfileSummary).text =
                if (isCurrent) getString(R.string.deck_profile_summary_current, count) else count
            val menuButton = view.findViewById<ImageButton>(R.id.deckProfileMenu)
            menuButton.setOnClickListener { showProfileMenu(it, profile, isCurrent) }
            view.findViewById<View>(R.id.deckProfileDrag).setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) touchHelper.startDrag(holder)
                false
            }
            view.setOnClickListener { showProfileMenu(menuButton, profile, isCurrent) }
            val accent = if (isCurrent) ContextCompat.getColor(this@ControlDeckProfilesActivity, R.color.settingsAccent) else 0
            view.setTag(R.id.profile_row_info, intArrayOf(1, accent, if (index == 0) 1 else 0, if (index == profiles.size - 1) 1 else 0))
        }
    }

    private companion object {
        const val TAG = "ControlDeckProfiles"
        const val CURRENT_CONFIG_KEY = "current_config_id"
        const val REQUEST_IMPORT = 4101
        const val REQUEST_EXPORT = 4102
        const val ACTIONS = 2
    }
}
