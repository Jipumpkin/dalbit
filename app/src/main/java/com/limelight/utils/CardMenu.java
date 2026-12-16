package com.limelight.utils;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.ActionProvider;
import android.view.ContextMenu;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.preferences.SettingsStyler;

import java.util.ArrayList;
import java.util.List;

/**
 * Long press menu of the PC and app lists, drawn like the settings screen: the title in the
 * accent color above a rounded card of rows. The activity builds and handles it with its usual
 * onCreateContextMenu / onContextItemSelected / onContextMenuClosed.
 */
public final class CardMenu {
    private CardMenu() {}

    /**
     * Opens the menu of the list item at this position on a long press.
     */
    public static void attach(Activity activity, AbsListView list) {
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            open(activity, view, position, id);
            return true;
        });
    }

    /**
     * Marks an item that removes or stops something, drawn in red.
     */
    public static void setDanger(MenuItem item) {
        if (item instanceof Item) {
            ((Item) item).danger = true;
        }
    }

    /**
     * The setting's current value, shown in grey at the row's end ("설정 프리셋 … 전역 설정").
     */
    public static void setValue(MenuItem item, String value) {
        if (item instanceof Item) {
            ((Item) item).value = value;
        }
    }

    public static void open(Activity activity, View itemView, int position, long id) {
        Menu menu = new Menu();
        menu.context = activity;
        AdapterView.AdapterContextMenuInfo info = new AdapterView.AdapterContextMenuInfo(itemView, position, id);
        menu.info = info;
        activity.onCreateContextMenu(menu, itemView, info);
        List<Item> items = new ArrayList<>();
        for (Item item : menu.items) {
            if (item.visible) items.add(item);
        }
        if (items.isEmpty()) {
            activity.onContextMenuClosed(menu);
            return;
        }
        // Same order as the system menu: by order, then as added
        java.util.Collections.sort(items, (a, b) -> Integer.compare(a.order, b.order));

        // Things that remove something go last, in red text
        List<Item> ordered = new ArrayList<>();
        for (Item item : items) if (!item.danger) ordered.add(item);
        for (Item item : items) if (item.danger) ordered.add(item);

        // Same look as the in-stream menus (DeckDialog)
        List<com.limelight.ui.DeckDialog.Item> rows = new ArrayList<>();
        for (Item item : ordered) {
            if (!item.enabled) continue;
            String label = (item.checkable && item.checked ? "\u2713 " : "") + item.title;
            com.limelight.ui.DeckDialog.Item row = new com.limelight.ui.DeckDialog.Item(label, () -> {
                if (item.clickListener == null || !item.clickListener.onMenuItemClick(item)) {
                    activity.onContextItemSelected(item);
                }
                activity.onContextMenuClosed(menu);
            }, null, false, com.limelight.ui.DeckDialog.TONE_NORMAL);
            row.setDestructive(item.danger);
            row.setValue(item.value);
            rows.add(row);
        }
        rows.add(new com.limelight.ui.DeckDialog.Item(activity.getString(R.string.game_menu_close), null));
        String title = menu.headerTitle != null ? menu.headerTitle.toString() : "";
        com.limelight.ui.DeckDialog.list(activity, title, rows, () -> activity.onContextMenuClosed(menu)).show();
    }

    private static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    private static final class Menu implements ContextMenu {
        final List<Item> items = new ArrayList<>();
        CharSequence headerTitle;
        Drawable headerIcon;
        ContextMenuInfo info;
        Context context;

        private Item addItem(int groupId, int itemId, int order, CharSequence title) {
            Item item = new Item(this, groupId, itemId, order, title);
            items.add(item);
            return item;
        }

        @Override public MenuItem add(CharSequence title) { return addItem(0, 0, 0, title); }
        @Override public MenuItem add(int titleRes) { return addItem(0, 0, 0, string(titleRes)); }
        @Override public MenuItem add(int groupId, int itemId, int order, CharSequence title) { return addItem(groupId, itemId, order, title); }
        @Override public MenuItem add(int groupId, int itemId, int order, int titleRes) { return addItem(groupId, itemId, order, string(titleRes)); }
        @Override public SubMenu addSubMenu(CharSequence title) { throw new UnsupportedOperationException(); }
        @Override public SubMenu addSubMenu(int titleRes) { throw new UnsupportedOperationException(); }
        @Override public SubMenu addSubMenu(int groupId, int itemId, int order, CharSequence title) { throw new UnsupportedOperationException(); }
        @Override public SubMenu addSubMenu(int groupId, int itemId, int order, int titleRes) { throw new UnsupportedOperationException(); }
        @Override public int addIntentOptions(int groupId, int itemId, int order, ComponentName caller, Intent[] specifics, Intent intent, int flags, MenuItem[] outSpecificItems) { return 0; }
        @Override public void removeItem(int id) { for (java.util.Iterator<Item> it = items.iterator(); it.hasNext(); ) if (it.next().id == id) it.remove(); }
        @Override public void removeGroup(int groupId) { for (java.util.Iterator<Item> it = items.iterator(); it.hasNext(); ) if (it.next().groupId == groupId) it.remove(); }
        @Override public void clear() { items.clear(); }
        @Override public void setGroupCheckable(int group, boolean checkable, boolean exclusive) { for (Item i : items) if (i.groupId == group) i.checkable = checkable; }
        @Override public void setGroupVisible(int group, boolean visible) { for (Item i : items) if (i.groupId == group) i.visible = visible; }
        @Override public void setGroupEnabled(int group, boolean enabled) { for (Item i : items) if (i.groupId == group) i.enabled = enabled; }
        @Override public boolean hasVisibleItems() { for (Item i : items) if (i.visible) return true; return false; }
        @Override public MenuItem findItem(int id) { for (Item i : items) if (i.id == id) return i; return null; }
        @Override public int size() { return items.size(); }
        @Override public MenuItem getItem(int index) { return items.get(index); }
        @Override public void close() {}
        @Override public boolean performShortcut(int keyCode, KeyEvent event, int flags) { return false; }
        @Override public boolean isShortcutKey(int keyCode, KeyEvent event) { return false; }
        @Override public boolean performIdentifierAction(int id, int flags) { return false; }
        @Override public void setQwertyMode(boolean isQwerty) {}

        @Override public ContextMenu setHeaderTitle(int titleRes) { headerTitle = string(titleRes); return this; }
        @Override public ContextMenu setHeaderTitle(CharSequence title) { headerTitle = title; return this; }
        @Override public ContextMenu setHeaderIcon(int iconRes) { headerIcon = context != null ? androidx.core.content.ContextCompat.getDrawable(context, iconRes) : null; return this; }
        @Override public ContextMenu setHeaderIcon(Drawable icon) { headerIcon = icon; return this; }
        @Override public ContextMenu setHeaderView(View view) { return this; }
        @Override public void clearHeader() { headerTitle = null; headerIcon = null; }

        private CharSequence string(int res) {
            return context != null ? context.getString(res) : null;
        }
    }

    private static final class Item implements MenuItem {
        final Menu menu;
        final int groupId;
        final int id;
        final int order;
        CharSequence title;
        boolean checkable, checked, visible = true, enabled = true, danger;
        String value;
        Drawable icon;
        Intent intent;
        OnMenuItemClickListener clickListener;

        Item(Menu menu, int groupId, int id, int order, CharSequence title) {
            this.menu = menu;
            this.groupId = groupId;
            this.id = id;
            this.order = order;
            this.title = title;
        }

        @Override public int getItemId() { return id; }
        @Override public int getGroupId() { return groupId; }
        @Override public int getOrder() { return order; }
        @Override public MenuItem setTitle(CharSequence title) { this.title = title; return this; }
        @Override public MenuItem setTitle(int title) { this.title = menu.string(title); return this; }
        @Override public CharSequence getTitle() { return title; }
        @Override public MenuItem setTitleCondensed(CharSequence title) { return this; }
        @Override public CharSequence getTitleCondensed() { return title; }
        @Override public MenuItem setIcon(Drawable icon) { this.icon = icon; return this; }
        @Override public MenuItem setIcon(int iconRes) { return this; }
        @Override public Drawable getIcon() { return icon; }
        @Override public MenuItem setIntent(Intent intent) { this.intent = intent; return this; }
        @Override public Intent getIntent() { return intent; }
        @Override public MenuItem setShortcut(char numericChar, char alphaChar) { return this; }
        @Override public MenuItem setNumericShortcut(char numericChar) { return this; }
        @Override public char getNumericShortcut() { return 0; }
        @Override public MenuItem setAlphabeticShortcut(char alphaChar) { return this; }
        @Override public char getAlphabeticShortcut() { return 0; }
        @Override public MenuItem setCheckable(boolean checkable) { this.checkable = checkable; return this; }
        @Override public boolean isCheckable() { return checkable; }
        @Override public MenuItem setChecked(boolean checked) { this.checked = checked; return this; }
        @Override public boolean isChecked() { return checked; }
        @Override public MenuItem setVisible(boolean visible) { this.visible = visible; return this; }
        @Override public boolean isVisible() { return visible; }
        @Override public MenuItem setEnabled(boolean enabled) { this.enabled = enabled; return this; }
        @Override public boolean isEnabled() { return enabled; }
        @Override public boolean hasSubMenu() { return false; }
        @Override public SubMenu getSubMenu() { return null; }
        @Override public MenuItem setOnMenuItemClickListener(OnMenuItemClickListener listener) { clickListener = listener; return this; }
        @Override public ContextMenu.ContextMenuInfo getMenuInfo() { return menu.info; }
        @Override public void setShowAsAction(int actionEnum) {}
        @Override public MenuItem setShowAsActionFlags(int actionEnum) { return this; }
        @Override public MenuItem setActionView(View view) { return this; }
        @Override public MenuItem setActionView(int resId) { return this; }
        @Override public View getActionView() { return null; }
        @Override public MenuItem setActionProvider(ActionProvider actionProvider) { return this; }
        @Override public ActionProvider getActionProvider() { return null; }
        @Override public boolean expandActionView() { return false; }
        @Override public boolean collapseActionView() { return false; }
        @Override public boolean isActionViewExpanded() { return false; }
        @Override public MenuItem setOnActionExpandListener(OnActionExpandListener listener) { return this; }
    }
}
