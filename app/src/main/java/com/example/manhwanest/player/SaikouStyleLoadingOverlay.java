package com.example.manhwanest.player;

import com.example.manhwanest.R;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;

/** Saikou-style cinematic loading backdrop, kept separate from the Media3 player. */
public final class SaikouStyleLoadingOverlay extends FrameLayout {
    private final ImageView artwork;
    private final ImageView logo;
    private final TextView fallbackLogo;
    private final TextView status;
    private final ProgressBar spinner;
    private ObjectAnimator backdropZoom;
    private ObjectAnimator backdropZoomY;
    private ObjectAnimator logoPulse;

    public SaikouStyleLoadingOverlay(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setBackgroundColor(Color.BLACK);

        artwork = new ImageView(context);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(artwork, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        View shade = new View(context);
        shade.setBackgroundColor(0x99000000); // Saikou loading backdrop: approximately 60% black.
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        FrameLayout center = new FrameLayout(context);
        addView(center, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        FrameLayout logoFrame = new FrameLayout(context);
        LayoutParams logoFrameParams = new LayoutParams(dp(420), dp(180), Gravity.CENTER);
        center.addView(logoFrame, logoFrameParams);

        logo = new ImageView(context);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logoFrame.addView(logo, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        fallbackLogo = new TextView(context);
        fallbackLogo.setText("Loading");
        fallbackLogo.setTextColor(Color.WHITE);
        fallbackLogo.setTextSize(42);
        fallbackLogo.setTypeface(com.example.manhwanest.ui.theme.AppFonts.bold);
        fallbackLogo.setGravity(Gravity.CENTER);
        logoFrame.addView(fallbackLogo, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayoutCompat bottom = new LinearLayoutCompat(context);
        bottom.setOrientationVertical();
        bottom.setGravityCenter();
        LayoutParams bottomParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
        bottomParams.topMargin = dp(170);
        center.addView(bottom, bottomParams);

        spinner = new ProgressBar(context);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(com.example.manhwanest.ui.theme.AppArgb.ORANGE));
        spinner.setVisibility(GONE); // Saikou's non-torrent loading screen uses text, not a spinner.
        bottom.addView(spinner, new LayoutParams(dp(30), dp(30)));

        status = new TextView(context);
        status.setText(getContext().getString(R.string.p5_loading_stream));
        status.setTextColor(0xD9FFFFFF);
        status.setTextSize(16);
        status.setTypeface(com.example.manhwanest.ui.theme.AppFonts.medium);
        status.setGravity(Gravity.CENTER);
        bottom.addView(status, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        backdropZoom = ObjectAnimator.ofFloat(artwork, View.SCALE_X, 1.0f, 1.03f);
        backdropZoom.setDuration(15000L);
        backdropZoom.setRepeatMode(ValueAnimator.REVERSE);
        backdropZoom.setRepeatCount(ValueAnimator.INFINITE);
        backdropZoom.setInterpolator(new LinearInterpolator());

        backdropZoomY = ObjectAnimator.ofFloat(artwork, View.SCALE_Y, 1.0f, 1.03f);
        backdropZoomY.setDuration(15000L);
        backdropZoomY.setRepeatMode(ValueAnimator.REVERSE);
        backdropZoomY.setRepeatCount(ValueAnimator.INFINITE);
        backdropZoomY.setInterpolator(new LinearInterpolator());
        backdropZoom.start();
        backdropZoomY.start();

        logoPulse = ObjectAnimator.ofFloat(logoFrame, View.SCALE_X, 0.99f, 1.01f);
        logoPulse.setDuration(1500L);
        logoPulse.setRepeatMode(ValueAnimator.REVERSE);
        logoPulse.setRepeatCount(ValueAnimator.INFINITE);
        logoPulse.start();
    }

    public void show(String animeTitle, @Nullable String artworkUrl, @Nullable String logoUrl) {
        setAlpha(1f);
        setVisibility(View.VISIBLE);
        status.setText(getContext().getString(R.string.p5_loading_stream));
        setBusy(true);
        if (artworkUrl != null && !artworkUrl.trim().isEmpty()) {
            Glide.with(getContext()).load(artworkUrl).centerCrop().into(artwork);
        } else {
            artwork.setImageDrawable(null);
        }
        if (logoUrl != null && !logoUrl.trim().isEmpty()) {
            fallbackLogo.setVisibility(GONE);
            logo.setVisibility(VISIBLE);
            Glide.with(getContext()).load(logoUrl).fitCenter().into(logo);
        } else {
            Glide.with(getContext()).clear(logo);
            logo.setVisibility(GONE);
            fallbackLogo.setText(animeTitle == null || animeTitle.trim().isEmpty() ? "Loading" : animeTitle.trim());
            fallbackLogo.setTextSize(34);
            fallbackLogo.setVisibility(VISIBLE);
        }
        if (backdropZoom != null && !backdropZoom.isStarted()) backdropZoom.start();
        if (backdropZoomY != null && !backdropZoomY.isStarted()) backdropZoomY.start();
        if (logoPulse != null && !logoPulse.isStarted()) logoPulse.start();
    }

    public void setBusy(boolean busy) {
        spinner.setVisibility(View.GONE);
        status.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    public void setStatus(String message) {
        if (message != null && !message.trim().isEmpty()) status.setText(message);
    }

    public void hideImmediately() {
        if (getVisibility() != View.VISIBLE) return;
        animate().cancel();
        animate().alpha(0f).setDuration(200L).withEndAction(() -> {
            setVisibility(View.GONE);
            setAlpha(1f);
            Glide.with(getContext()).clear(artwork);
            Glide.with(getContext()).clear(logo);
            if (backdropZoom != null) backdropZoom.cancel();
            if (backdropZoomY != null) backdropZoomY.cancel();
            if (logoPulse != null) logoPulse.cancel();
        }).start();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static final class LinearLayoutCompat extends android.widget.LinearLayout {
        LinearLayoutCompat(Context context) { super(context); }
        void setOrientationVertical() { setOrientation(VERTICAL); }
        void setGravityCenter() { setGravity(Gravity.CENTER); }
    }
}

