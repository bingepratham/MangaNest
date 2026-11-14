package com.example.manhwanest;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.BounceInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;

/**
 * Launcher screen. The system splash is just the black background (see splash_icon.xml),
 * then the logo draws in: the M pops, the nest slides up, the "egg" drops into place and
 * the wordmark fades in. Afterwards it routes to Main (logged in / guest) or Login.
 */
public class SplashActivity extends AppCompatActivity {

    private static final long TOTAL_MS = 2100;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean animationDone = false;
    private boolean resumed = false;
    private boolean routed = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this); // must come before super.onCreate()
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        playIntro();

        handler.postDelayed(() -> {
            animationDone = true;
            tryRoute();
        }, TOTAL_MS);
    }

    private void playIntro() {
        final float d = getResources().getDisplayMetrics().density;

        View glow = findViewById(R.id.splashGlow);
        View logoM = findViewById(R.id.logoM);
        View logoArc = findViewById(R.id.logoArc);
        View logoDot = findViewById(R.id.logoDot);
        View wordmark = findViewById(R.id.splashWordmark);
        View line = findViewById(R.id.splashLine);
        View tagline = findViewById(R.id.splashTagline);

        // warm glow behind the logo
        glow.setScaleX(0.5f);
        glow.setScaleY(0.5f);
        glow.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(900)
                .setInterpolator(new DecelerateInterpolator()).start();

        // the M pops in
        logoM.setScaleX(0.5f);
        logoM.setScaleY(0.5f);
        logoM.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(520)
                .setInterpolator(new OvershootInterpolator(1.3f)).start();

        // the nest slides up under it
        logoArc.setTranslationY(18 * d);
        logoArc.setScaleX(0.7f);
        logoArc.animate().alpha(1f).translationY(0f).scaleX(1f).setStartDelay(220).setDuration(480)
                .setInterpolator(new DecelerateInterpolator()).start();

        // the egg drops into the valley and bounces
        logoDot.setTranslationY(-70 * d);
        logoDot.animate().alpha(1f).translationY(0f).setStartDelay(480).setDuration(700)
                .setInterpolator(new BounceInterpolator()).start();

        // wordmark, accent line, tagline
        wordmark.setTranslationY(20 * d);
        wordmark.animate().alpha(1f).translationY(0f).setStartDelay(700).setDuration(480)
                .setInterpolator(new DecelerateInterpolator()).start();

        line.setScaleX(0f);
        line.animate().alpha(1f).scaleX(1f).setStartDelay(900).setDuration(420)
                .setInterpolator(new DecelerateInterpolator()).start();

        tagline.animate().alpha(1f).setStartDelay(1000).setDuration(480).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        tryRoute(); // covers the case where the app was in the background when the intro ended
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
    }

    private void tryRoute() {
        if (!animationDone || !resumed || routed || isFinishing()) return;
        routed = true;

        boolean loggedIn = getSharedPreferences("user", MODE_PRIVATE).getString("token", null) != null;
        boolean guest = getSharedPreferences("user", MODE_PRIVATE).getBoolean("guest", false);

        Class<?> target = (loggedIn || guest) ? MainActivity.class : LoginActivity.class;
        startActivity(new Intent(this, target));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}
