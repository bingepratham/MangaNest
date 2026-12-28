package com.example.manhwanest;

import com.example.manhwanest.ui.feedback.Feedback;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Login with AniList (OAuth in the browser, token comes back through com.example.manhwanest://callback),
 * or continue as a guest. The launcher is SplashActivity; this screen is only reached when
 * nobody is logged in yet, from the Library/Profile prompts, or from the OAuth redirect.
 */
public class LoginActivity extends AppCompatActivity {

    private AppCompatButton loginBtn, guestBtn;
    private View progressOverlay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        // already logged in: nothing to do here
        if (isLoggedIn() && getIntent().getData() == null) {
            startMainActivity();
            return;
        }

        setContentView(R.layout.activity_login);

        View content = findViewById(R.id.loginContent);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.loginRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) content.getLayoutParams();
            lp.topMargin = bars.top;
            lp.bottomMargin = bars.bottom;
            content.setLayoutParams(lp);
            return insets;
        });

        loginBtn = findViewById(R.id.loginBtn);
        guestBtn = findViewById(R.id.guestBtn);
        progressOverlay = findViewById(R.id.loginProgress);

        // gentle entrance
        content.setAlpha(0f);
        content.setTranslationY(24 * getResources().getDisplayMetrics().density);
        content.animate().alpha(1f).translationY(0f).setDuration(450).start();

        loginBtn.setOnClickListener(v -> openAniListLogin());
        guestBtn.setOnClickListener(v -> {
            getSharedPreferences("user", MODE_PRIVATE).edit().putBoolean("guest", true).apply();
            startMainActivity();
        });

        // we may have arrived through the OAuth redirect
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void openAniListLogin() {
        String clientId = "37872";
        // only a callback that follows this tap will be accepted
        getSharedPreferences("user", MODE_PRIVATE).edit()
                .putLong("login_started", System.currentTimeMillis()).apply();
        String url = "https://anilist.co/api/v2/oauth/authorize" +
                "?client_id=" + clientId +
                "&response_type=token";
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Feedback.error(this, "No browser found to log in");
        }
    }

    private void handleIntent(Intent intent) {
        Uri uri = intent == null ? null : intent.getData();
        if (uri == null || !"com.example.manhwanest".equals(uri.getScheme())) return;

        SharedPreferences prefs = getSharedPreferences("user", MODE_PRIVATE);
        long started = prefs.getLong("login_started", 0);
        prefs.edit().remove("login_started").apply();   // one use only
        long age = System.currentTimeMillis() - started;
        if (started == 0 || age < 0 || age > 10 * 60 * 1000L) {
            Feedback.info(this, "Tap Log in to sign in");
            if (isLoggedIn()) startMainActivity();
            return;
        }

        // The AniList token arrives in the URL fragment (#access_token=...)
        String fragment = uri.getFragment();
        if (fragment != null && fragment.contains("access_token=")) {
            for (String part : fragment.split("&")) {
                if (part.startsWith("access_token=")) {
                    if (progressOverlay != null) progressOverlay.setVisibility(View.VISIBLE);
                    if (saveToken(part.replace("access_token=", ""))) {
                        startMainActivity();
                    } else {
                        if (progressOverlay != null) progressOverlay.setVisibility(View.GONE);
                        Feedback.error(this, "Couldn't store your login securely");
                    }
                    return;
                }
            }
        } else if (fragment != null && fragment.contains("error")) {
            Feedback.info(this, "Login was cancelled");
        }
    }

    private boolean isLoggedIn() {
        return com.example.manhwanest.TokenStore.get(LoginActivity.this) != null;
    }

    private boolean saveToken(String token) {
        if (!TokenStore.save(this, token)) return false;
        SharedPreferences.Editor editor = getSharedPreferences("user", MODE_PRIVATE).edit();
        editor.putBoolean("guest", false);
        editor.remove("user_id"); // a different account may be logging in
        editor.apply();
        return true;
    }

    private void startMainActivity() {
        Intent intent = new Intent(this, MainActivity.class);
        // fresh stack: no leftover screens behind Main after login
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
