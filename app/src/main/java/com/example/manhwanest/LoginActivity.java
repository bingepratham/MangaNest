package com.example.manhwanest;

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
 * Login with AniList (OAuth in the browser, token comes back through myapp://callback),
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
        String url = "https://anilist.co/api/v2/oauth/authorize" +
                "?client_id=" + clientId +
                "&response_type=token";
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "No browser found to log in", Toast.LENGTH_SHORT).show();
        }
    }

    private void handleIntent(Intent intent) {
        Uri uri = intent == null ? null : intent.getData();
        if (uri == null || !"myapp".equals(uri.getScheme())) return;

        // The AniList token arrives in the URL fragment (#access_token=...)
        String fragment = uri.getFragment();
        if (fragment != null && fragment.contains("access_token=")) {
            for (String part : fragment.split("&")) {
                if (part.startsWith("access_token=")) {
                    if (progressOverlay != null) progressOverlay.setVisibility(View.VISIBLE);
                    saveToken(part.replace("access_token=", ""));
                    startMainActivity();
                    return;
                }
            }
        } else if (fragment != null && fragment.contains("error")) {
            Toast.makeText(this, "Login was cancelled", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isLoggedIn() {
        return getSharedPreferences("user", MODE_PRIVATE).getString("token", null) != null;
    }

    private void saveToken(String token) {
        SharedPreferences.Editor editor = getSharedPreferences("user", MODE_PRIVATE).edit();
        editor.putString("token", token);
        editor.putBoolean("guest", false);
        editor.remove("user_id"); // a different account may be logging in
        editor.apply();
    }

    private void startMainActivity() {
        Intent intent = new Intent(this, MainActivity.class);
        // fresh stack: no leftover screens behind Main after login
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
