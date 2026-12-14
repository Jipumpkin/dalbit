package com.limelight.utils;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.widget.Button;

import androidx.core.content.ContextCompat;

import com.limelight.R;

/** Red for actions that delete or end something, the same everywhere. */
public final class DangerStyle {
    private DangerStyle() {}

    /** Call after show(): restyles the buttons, the positive one filled red. */
    public static void markPositive(Dialog dialog) {
        DialogButtonStyle.restyle(dialog, true);
    }

    /** A menu item title in red. */
    public static CharSequence menuTitle(Context context, int titleRes) {
        SpannableString title = new SpannableString(context.getString(titleRes));
        title.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, R.color.deck_danger)),
                0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return title;
    }
}
