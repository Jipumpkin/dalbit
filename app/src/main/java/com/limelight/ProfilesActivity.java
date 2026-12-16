package com.limelight;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.widget.ImageButton;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.limelight.profiles.ProfilesAdapter;
import com.limelight.profiles.ProfilesManager;
import com.limelight.utils.UiHelper;

public class ProfilesActivity extends AppCompatActivity implements ProfilesManager.ProfileChangeListener {

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        // Smaller on phones, at the Control Deck scale
        super.attachBaseContext(com.limelight.ui.DeckScale.activityBase(newBase));
    }
    private ProfilesAdapter adapter;
    private RecyclerView recyclerView;
    private View emptyState;
    // Network profiles or settings presets
    private int kind = com.limelight.profiles.SettingsProfile.KIND_NETWORK;
    private static final String KIND_STATE = "profileKind";
    /** Intent extra: open on this kind (SettingsProfile.KIND_*). */
    public static final String EXTRA_KIND = "profileKind";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profiles);
        // One page per kind: network profiles from the lists' header, settings presets from the settings
        kind = savedInstanceState != null ? savedInstanceState.getInt(KIND_STATE, kind)
                : getIntent().getIntExtra(EXTRA_KIND, kind);
        com.limelight.utils.ScreenHeader.install(this,
                kind == com.limelight.profiles.SettingsProfile.KIND_USAGE
                        ? R.string.presets_screen_title : R.string.network_profiles_screen_title);

        // Setup RecyclerView
        recyclerView = findViewById(R.id.profilesRecyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        adapter = new ProfilesAdapter(this);
        recyclerView.setAdapter(adapter);

        // Like the settings: cards per group, in a centered column of readable width
        recyclerView.addItemDecoration(new ProfilesAdapter.CardDecoration(this));
        recyclerView.setClipToPadding(false);
        final float density = getResources().getDisplayMetrics().density;
        recyclerView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int side = Math.max(Math.round(12 * density), (right - left - Math.round(900 * density)) / 2);
            int end = Math.round(96 * density); // room for the add button
            if (v.getPaddingLeft() != side || v.getPaddingRight() != side || v.getPaddingBottom() != end) {
                v.post(() -> v.setPadding(side, v.getPaddingTop(), side, end));
            }

        });

        // Drag a row (by its handle, or after a long press) to change the order of the profiles
        ItemTouchHelper touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            private boolean moved;

            @Override
            public int getMovementFlags(@androidx.annotation.NonNull RecyclerView rv,
                                        @androidx.annotation.NonNull RecyclerView.ViewHolder holder) {
                // Only profile rows move (not the group titles)
                return adapter.isProfile(holder.getBindingAdapterPosition())
                        ? super.getMovementFlags(rv, holder) : 0;
            }

            @Override
            public boolean onMove(@androidx.annotation.NonNull RecyclerView rv,
                                  @androidx.annotation.NonNull RecyclerView.ViewHolder from,
                                  @androidx.annotation.NonNull RecyclerView.ViewHolder to) {
                int fromPos = from.getBindingAdapterPosition();
                int toPos = to.getBindingAdapterPosition();
                if (!adapter.canMove(fromPos, toPos)) {
                    return false;
                }
                adapter.moveItem(fromPos, toPos);
                moved = true;
                return true;
            }

            @Override
            public void onSwiped(@androidx.annotation.NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }

            @Override
            public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
                super.onSelectedChanged(viewHolder, actionState);
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    // Lift the dragged card
                    viewHolder.itemView.setScaleX(1.02f);
                    viewHolder.itemView.setScaleY(1.02f);
                }
            }

            @Override
            public void clearView(@androidx.annotation.NonNull RecyclerView rv,
                                  @androidx.annotation.NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(rv, viewHolder);
                viewHolder.itemView.setScaleX(1f);
                viewHolder.itemView.setScaleY(1f);
                if (moved) {
                    moved = false;
                    ProfilesManager.getInstance().saveOrder(ProfilesActivity.this);
                }
            }
        });
        touchHelper.attachToRecyclerView(recyclerView);
        adapter.setDragStarter(touchHelper::startDrag);

        // The switch above the list sits in the same column as the cards (also while the
        // list is hidden for being empty)
        View kindSwitch = findViewById(R.id.profileKindSwitch);
        kindSwitch.setVisibility(View.GONE);
        ((View) kindSwitch.getParent()).addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int side = Math.max(Math.round(12 * density), (right - left - Math.round(900 * density)) / 2);
            android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) kindSwitch.getLayoutParams();
            if (lp.leftMargin != side || lp.rightMargin != side) {
                lp.leftMargin = side;
                lp.rightMargin = side;
                kindSwitch.post(() -> kindSwitch.setLayoutParams(lp));
            }
        });

        // Setup empty state
        emptyState = findViewById(R.id.emptyState);

        // Setup FloatingActionButton
        FloatingActionButton fab = findViewById(R.id.addProfileFab);
        // Edge to edge: keep the button above the navigation bar
        final int fabBottom = ((android.view.ViewGroup.MarginLayoutParams) fab.getLayoutParams()).bottomMargin;
        final int fabEnd = ((android.view.ViewGroup.MarginLayoutParams) fab.getLayoutParams()).getMarginEnd();
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(fab, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars()
                            | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams();
            lp.bottomMargin = fabBottom + bars.bottom;
            lp.setMarginEnd(fabEnd + bars.right);
            v.setLayoutParams(lp);
            return insets;
        });
        fab.setOnClickListener(v -> {
            Intent intent = new Intent(this, EditProfileActivity.class);
            intent.putExtra(EditProfileActivity.EXTRA_KIND, kind);
            startActivity(intent);
        });

        findViewById(R.id.profileKindNetwork).setOnClickListener(v -> setKind(com.limelight.profiles.SettingsProfile.KIND_NETWORK));
        findViewById(R.id.profileKindPreset).setOnClickListener(v -> setKind(com.limelight.profiles.SettingsProfile.KIND_USAGE));
        findViewById(R.id.samplePresetsButton).setOnClickListener(v -> {
            ProfilesManager.getInstance().addSamplePresets(this);
            android.widget.Toast.makeText(this, R.string.presets_samples_made, android.widget.Toast.LENGTH_SHORT).show();
        });
        adapter.setKind(kind);

        // Register for profile changes
        ProfilesManager.getInstance().addListener(this);

        updateUI();
        if (kind == com.limelight.profiles.SettingsProfile.KIND_NETWORK) {
            showSplitNote();
        }

        UiHelper.notifyNewRootView(this);
    }

    /**
     * Once, after profiles were split into network and usage settings: what happened to the
     * settings that left the network profiles.
     */
    private void showSplitNote() {
        android.content.SharedPreferences prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
        int moved = prefs.getInt(ProfilesManager.SPLIT_MOVED_PREF, 0);
        int dropped = prefs.getInt(ProfilesManager.SPLIT_DROPPED_PREF, 0);
        if (moved == 0 && dropped == 0) {
            return;
        }
        prefs.edit().remove(ProfilesManager.SPLIT_MOVED_PREF).remove(ProfilesManager.SPLIT_DROPPED_PREF).apply();
        StringBuilder message = new StringBuilder(getString(R.string.profile_split_note));
        if (moved > 0) message.append("\n\n").append(getString(R.string.profile_split_moved, moved));
        if (dropped > 0) message.append("\n\n").append(getString(R.string.profile_split_dropped, dropped));
        com.limelight.ui.DeckDialog.confirm(this, getString(R.string.profile_split_title), message.toString(),
                java.util.Collections.singletonList(
                        new com.limelight.ui.DeckDialog.Button(getString(android.R.string.ok), true, null)),
                null).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ProfilesManager.getInstance().removeListener(this);
    }

    @Override
    public void onProfilesChanged() {
        runOnUiThread(this::updateUI);
    }

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KIND_STATE, kind);
    }

    private void setKind(int kind) {
        if (this.kind == kind) return;
        this.kind = kind;
        adapter.setKind(kind);
        updateUI();
        recyclerView.scrollToPosition(0);
    }

    private void updateKindSwitch() {
        boolean presets = kind == com.limelight.profiles.SettingsProfile.KIND_USAGE;
        android.widget.TextView network = findViewById(R.id.profileKindNetwork);
        android.widget.TextView preset = findViewById(R.id.profileKindPreset);
        network.setBackgroundResource(presets ? R.drawable.crown_segment_unselected_bg : R.drawable.crown_segment_selected_bg);
        preset.setBackgroundResource(presets ? R.drawable.crown_segment_selected_bg : R.drawable.crown_segment_unselected_bg);
        network.setTextColor(getColor(presets ? R.color.crown_text_secondary : R.color.crown_text_primary));
        preset.setTextColor(getColor(presets ? R.color.crown_text_primary : R.color.crown_text_secondary));
        network.setSelected(!presets);
        preset.setSelected(presets);
    }

    private void updateUI() {
        updateKindSwitch();
        boolean presets = kind == com.limelight.profiles.SettingsProfile.KIND_USAGE;
        int profileCount = ProfilesManager.getInstance().ofKind(kind).size();
        if (profileCount == 0) {
            recyclerView.setVisibility(View.GONE);
            emptyState.setVisibility(View.VISIBLE);
        } else {
            recyclerView.setVisibility(View.VISIBLE);
            emptyState.setVisibility(View.GONE);
        }
        ((android.widget.TextView) findViewById(R.id.emptyStateTitle)).setText(
                presets ? R.string.presets_none_yet : R.string.profile_manager_no_profiles_yet);
        ((android.widget.TextView) findViewById(R.id.emptyStateHint)).setText(
                presets ? R.string.presets_none_hint : R.string.profile_manager_tap_create_profile);
        findViewById(R.id.samplePresetsButton).setVisibility(presets ? View.VISIBLE : View.GONE);
        if (presets) {
            com.limelight.profiles.SettingsProfile def = ProfilesManager.getInstance().getDefaultPreset();
            adapter.setStatus(def != null ? getString(R.string.presets_status_default, def.getName())
                            : getString(R.string.presets_status_none),
                    androidx.core.content.ContextCompat.getColor(this, R.color.settingsAccent));
            adapter.rebuild();
            return;
        }
        // What applies right now: an override, or network groups that are off
        com.limelight.profiles.SettingsProfile forced = ProfilesManager.getInstance().getForced();
        boolean presetsOn = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(com.limelight.preferences.PreferenceConfiguration.NETWORK_PRESETS_PREF_STRING, false);
        if (forced != null) {
            adapter.setStatus(getString(R.string.profiles_status_override, forced.getName()),
                    androidx.core.content.ContextCompat.getColor(this, R.color.profileGroupOverride));
        }
        else if (!presetsOn) {
            adapter.setStatus(getString(R.string.profiles_status_presets_off),
                    androidx.core.content.ContextCompat.getColor(this, R.color.settingsAccent));
        }
        else {
            adapter.setStatus(null, 0);
        }
        adapter.rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The network presets setting may have changed meanwhile
        adapter.rebuild();
        updateUI();
    }
}