package com.limelight.utils;

import android.app.Activity;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.limelight.R;

/**
 * The title row (back arrow and title) of the app's full screens: settings, network profiles,
 * Control Deck profiles. Call after setContentView.
 */
public final class ScreenHeader {
    private ScreenHeader() {}

    @SuppressWarnings("deprecation")
    public static void install(Activity activity, int titleRes) {
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null || content.getChildCount() == 0) return;
        View page = content.getChildAt(0);
        content.removeView(page);

        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.setPadding(Math.round(8 * density), Math.round(4 * density), Math.round(16 * density), 0);

        ImageButton back = new ImageButton(activity);
        back.setImageResource(R.drawable.phc_action_back);
        back.setColorFilter(ContextCompat.getColor(activity, R.color.crown_text_primary));
        TypedValue ripple = new TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        back.setBackgroundResource(ripple.resourceId);
        back.setContentDescription(activity.getString(R.string.crown_back).replace("\u2039", "").trim());
        back.setOnClickListener(v -> activity.onBackPressed());
        int size = Math.round(48 * density);
        bar.addView(back, new LinearLayout.LayoutParams(size, size));

        TextView title = new TextView(activity);
        title.setText(titleRes);
        title.setTextColor(ContextCompat.getColor(activity, R.color.crown_text_primary));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(Math.round(8 * density));
        bar.addView(title, titleParams);
        activity.setTitle(titleRes);

        column.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.round(56 * density)));
        column.addView(page, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        content.addView(column, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }
}
