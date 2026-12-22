package com.limelight.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The card style of the old lists: one rounded card per group with dividers between the rows, and
 * a full width bar behind the row in use. A row says where it belongs with the tag
 * R.id.profile_row_info: {group, bar colour or 0, first row, last row}.
 */
public class CardDecoration extends RecyclerView.ItemDecoration {
    private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint();
    private final Paint barPaint = new Paint();
    private final float radius;
    private final int dividerInset;
    private final RectF rect = new RectF();
    private final Path path = new Path();

    public CardDecoration(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        cardPaint.setColor(context.getColor(R.color.ui_card_fill));
        dividerPaint.setColor(context.getColor(R.color.ui_card_divider));
        dividerPaint.setStrokeWidth(Math.max(1, Math.round(density) / 2f));
        radius = 16 * density;
        dividerInset = Math.round(16 * density);
    }

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        float left = parent.getPaddingLeft();
        float right = parent.getWidth() - parent.getPaddingRight();
        Map<Integer, float[]> cards = new LinkedHashMap<>();
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            int[] info = (int[]) child.getTag(R.id.profile_row_info);
            if (info == null) continue;
            float top = child.getTop() + child.getTranslationY();
            float bottom = child.getBottom() + child.getTranslationY();
            float[] b = cards.get(info[0]);
            if (b == null) {
                // top, bottom, first row seen, last row seen, alpha of the rows
                b = new float[] {top, bottom, 0, 0, child.getAlpha()};
                cards.put(info[0], b);
            }
            b[0] = Math.min(b[0], top);
            b[1] = Math.max(b[1], bottom);
            if (info[2] == 1) b[2] = 1;
            if (info[3] == 1) b[3] = 1;
        }
        for (Map.Entry<Integer, float[]> card : cards.entrySet()) {
            float[] b = card.getValue();
            // A card continuing off screen keeps going past the edge
            float top = b[2] == 1 ? b[0] : Math.min(b[0], 0) - radius;
            float bottom = b[3] == 1 ? b[1] : Math.max(b[1], parent.getHeight()) + radius;
            rect.set(left, top, right, bottom);
            path.reset();
            path.addRoundRect(rect, radius, radius, Path.Direction.CW);
            // Faded rows get a card as faded as they are
            int cardAlpha = cardPaint.getAlpha();
            int dividerAlpha = dividerPaint.getAlpha();
            cardPaint.setAlpha(Math.round(cardAlpha * b[4]));
            dividerPaint.setAlpha(Math.round(dividerAlpha * b[4]));
            c.drawPath(path, cardPaint);

            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                int[] info = (int[]) child.getTag(R.id.profile_row_info);
                if (info == null || info[0] != card.getKey()) continue;
                float rowTop = child.getTop() + child.getTranslationY();
                float rowBottom = child.getBottom() + child.getTranslationY();
                if (info[1] != 0) {
                    barPaint.setColor(Color.argb(Math.round(46 * child.getAlpha()),
                            Color.red(info[1]), Color.green(info[1]),
                            Color.blue(info[1])));
                    c.save();
                    c.clipPath(path);
                    c.drawRect(left, rowTop, right, rowBottom, barPaint);
                    c.restore();
                }
                if (info[3] == 0) {
                    c.drawLine(left + dividerInset, rowBottom, right - dividerInset, rowBottom, dividerPaint);
                }
            }
            cardPaint.setAlpha(cardAlpha);
            dividerPaint.setAlpha(dividerAlpha);
        }
    }
}
