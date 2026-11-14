package com.example.manhwanest.player;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;

/** Full-screen, non-blocking cinematic artwork overlay shown until the first video frame renders. */
public final class SaikouStyleLoadingOverlay extends FrameLayout {
    private final ImageView artwork;
    private final View shade;
    private final TextView wordmark;
    private final TextView status;
    private final ProgressBar spinner;

    public SaikouStyleLoadingOverlay(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setBackgroundColor(Color.BLACK);

        artwork = new ImageView(context);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(artwork, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        shade = new View(context);
        GradientDrawable gradient = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0x99000000, 0x55000000, 0x99000000 });
        shade.setBackground(gradient);
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        FrameLayout center = new FrameLayout(context);
        LayoutParams centerParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        addView(center, centerParams);

        wordmark = new TextView(context);
        wordmark.setTextColor(Color.WHITE);
        wordmark.setTextSize(34);
        wordmark.setTypeface(Typeface.create("serif", Typeface.BOLD));
        wordmark.setGravity(Gravity.CENTER);
        wordmark.setMaxLines(2);
        wordmark.setShadowLayer(12f, 0f, 2f, Color.BLACK);
        wordmark.setLetterSpacing(0.035f);
        LayoutParams logoParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        logoParams.leftMargin = dp(24);
        logoParams.rightMargin = dp(24);
        logoParams.bottomMargin = dp(30);
        center.addView(wordmark, logoParams);

        LinearLayoutCompat bottom = new LinearLayoutCompat(context);
        bottom.setOrientationVertical();
        bottom.setGravityCenter();
        LayoutParams bottomParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        bottomParams.bottomMargin = dp(48);
        center.addView(bottom, bottomParams);

        spinner = new ProgressBar(context);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFFFF6A00));
        bottom.addView(spinner, new LayoutParams(dp(30), dp(30)));

        status = new TextView(context);
        status.setText("Loading stream...");
        status.setTextColor(0xFFF2F2F2);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setShadowLayer(6f, 0f, 1f, Color.BLACK);
        LayoutParams statusParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(12);
        bottom.addView(status, statusParams);
    }

    public void show(String animeTitle, @Nullable String artworkUrl) {
        wordmark.setText(animeTitle == null || animeTitle.trim().isEmpty() ? "MangaNest" : animeTitle.trim());
        status.setText("Loading stream...");
        setBusy(true);
        setVisibility(View.VISIBLE);
        if (artworkUrl != null && !artworkUrl.trim().isEmpty()) {
            Glide.with(getContext()).load(artworkUrl).centerCrop().into(artwork);
        } else {
            artwork.setImageDrawable(null);
        }
    }

    /** False hides the spinner and status (used while an error panel is shown over the artwork). */
    public void setBusy(boolean busy) {
        spinner.setVisibility(busy ? View.VISIBLE : View.GONE);
        status.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    public void setStatus(String message) {
        if (message != null && !message.trim().isEmpty()) status.setText(message);
    }

    /** Hide immediately on the first rendered frame: no artificial delay or minimum display time. */
    public void hideImmediately() {
        setVisibility(View.GONE);
        Glide.with(getContext()).clear(artwork);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    /** Tiny vertical layout helper to avoid adding another dependency. */
    private static final class LinearLayoutCompat extends android.widget.LinearLayout {
        LinearLayoutCompat(Context context) { super(context); }
        void setOrientationVertical() { setOrientation(VERTICAL); }
        void setGravityCenter() { setGravity(Gravity.CENTER); }
    }
}
