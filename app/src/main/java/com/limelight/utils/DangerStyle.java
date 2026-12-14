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

    /** Call after show(): fills the dialog's positive button red. */
    public static void markPositive(Dialog dialog) {
        Button button = null;
        if (dialog instanceof android.app.AlertDialog) {
            button = ((android.app.AlertDialog) dialog).getButton(DialogInterface.BUTTON_POSITIVE);
        } else if (dialog instanceof androidx.appcompat.app.AlertDialog) {
            button = ((androidx.appcompat.app.AlertDialog) dialog).getButton(DialogInterface.BUTTON_POSITIVE);
        }
        if (button == null) return;
        // Keep all four paddings: setting a background resets them to the drawable's
        int paddingStart = button.getPaddingStart();
        int paddingEnd = button.getPaddingEnd();
        int paddingTop = button.getPaddingTop();
        int paddingBottom = button.getPaddingBottom();
        button.setBackgroundResource(R.drawable.deck_dialog_danger_button_bg);
        // Under the app theme it is a MaterialButton: its tint would cover the red
        button.setBackgroundTintList(null);
        button.setPaddingRelative(paddingStart, paddingTop, paddingEnd, paddingBottom);
        button.setTextColor(ContextCompat.getColor(dialog.getContext(), R.color.crown_on_accent));
    }

    /** A menu item title in red. */
    public static CharSequence menuTitle(Context context, int titleRes) {
        SpannableString title = new SpannableString(context.getString(titleRes));
        title.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, R.color.deck_danger)),
                0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return title;
    }
}
