package com.example.manhwanest.player;

import com.example.manhwanest.R;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;

/** Saikou-style paused information overlay. The paused video remains visible beneath it. */
public final class SaikouStylePausedOverlay extends FrameLayout {
    private final ImageView logo;
    private final TextView watching;
    private final TextView title;
    private final TextView description;
    private final View gradient;

    public SaikouStylePausedOverlay(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setVisibility(GONE);
        setAlpha(0f);

        gradient = new View(context);
        GradientDrawable shade = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { 0xFA0A0B0E, 0xE60A0B0E, 0x800A0B0E, 0x000A0B0E });
        gradient.setBackground(shade);
        addView(gradient, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(dp(64), 0, dp(24), 0);
        LayoutParams contentParams = new LayoutParams(dp(720), LayoutParams.MATCH_PARENT, Gravity.START);
        contentParams.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.60f);
        addView(content, contentParams);

        watching = new TextView(context);
        watching.setText(getContext().getString(R.string.p5_you_re_watching));
        watching.setTextColor(0x99FFFFFF);
        watching.setTextSize(12);
        watching.setTypeface(com.example.manhwanest.ui.theme.AppFonts.bold);
        watching.setLetterSpacing(0.16f);
        watching.setMaxLines(1);
        content.addView(watching, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        View spacer1 = new View(context);
        content.addView(spacer1, new LinearLayout.LayoutParams(1, dp(10)));

        logo = new ImageView(context);
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams((int) (getResources().getDisplayMetrics().widthPixels * 0.42f), dp(90));
        content.addView(logo, logoParams);

        View spacer2 = new View(context);
        content.addView(spacer2, new LinearLayout.LayoutParams(1, dp(12)));

        title = new TextView(context);
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(com.example.manhwanest.ui.theme.AppFonts.bold);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        content.addView(title, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        View spacer3 = new View(context);
        content.addView(spacer3, new LinearLayout.LayoutParams(1, dp(8)));

        description = new TextView(context);
        description.setTextColor(0xD9FFFFFF);
        description.setTextSize(14);
        description.setLineSpacing(dp(2), 1f);
        description.setMaxLines(4);
        description.setEllipsize(android.text.TextUtils.TruncateAt.END);
        content.addView(description, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    public void show(@Nullable String logoUrl, @Nullable String episodeTitle, @Nullable String synopsis) {
        if (logoUrl == null || logoUrl.trim().isEmpty()) {
            logo.setVisibility(GONE);
        } else {
            logo.setVisibility(VISIBLE);
            Glide.with(getContext()).load(logoUrl).fitCenter().into(logo);
        }
        title.setText(episodeTitle == null || episodeTitle.trim().isEmpty() ? getContext().getString(R.string.p5_now_playing) : episodeTitle.trim());
        if (synopsis == null || synopsis.trim().isEmpty()) {
            description.setVisibility(GONE);
        } else {
            description.setVisibility(VISIBLE);
            description.setText(synopsis.trim());
        }
        animate().cancel();
        setVisibility(VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(400L).start();
    }

    public void hide() {
        if (getVisibility() != VISIBLE) return;
        animate().cancel();
        animate().alpha(0f).setDuration(300L).withEndAction(() -> {
            setVisibility(GONE);
            Glide.with(getContext()).clear(logo);
        }).start();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
