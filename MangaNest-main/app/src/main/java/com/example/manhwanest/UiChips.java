package com.example.manhwanest;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

/** Pill chips: orange when selected, dark outline when not. */
public final class UiChips {

    private UiChips() {}

    public static void style(TextView t, boolean selected) {
        int padH = t.getPaddingLeft(), padV = t.getPaddingTop();
        t.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
        t.setTextColor(ContextCompat.getColor(t.getContext(),
                selected ? R.color.white : R.color.text_secondary));
        t.setPadding(padH, padV, padH, padV);
    }

    /** A new chip for building groups in code (filter sheet). */
    public static TextView make(Context c, String text, boolean selected) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(13);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        float d = c.getResources().getDisplayMetrics().density;
        t.setPadding(Math.round(16 * d), Math.round(8 * d), Math.round(16 * d), Math.round(8 * d));
        style(t, selected);
        return t;
    }
}
