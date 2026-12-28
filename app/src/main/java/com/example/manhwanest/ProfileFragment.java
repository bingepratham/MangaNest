package com.example.manhwanest;

import com.example.manhwanest.ui.sheets.Sheets;

import com.example.manhwanest.data.Freshness;
import com.example.manhwanest.ui.feedback.Feedback;
import com.example.manhwanest.ui.nav.PullToRefresh;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;

import org.json.JSONObject;

public class ProfileFragment extends Fragment {

    private ImageView avatar;
    private TextView nameText, statManga, statAnime, statTotal, signOut;
    private TextView languageSub, sourceSub;

    private String userName = null;
    private int mangaCount = -1, animeCount = -1;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_profile, container, false);
        return PullToRefresh.wrap(requireContext(), root, this::refresh);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);

        avatar = v.findViewById(R.id.profileAvatar);
        nameText = v.findViewById(R.id.profileName);
        statManga = v.findViewById(R.id.profStatManga);
        statAnime = v.findViewById(R.id.profStatAnime);
        statTotal = v.findViewById(R.id.profStatTotal);
        signOut = v.findViewById(R.id.btnSignOut);

        v.findViewById(R.id.btnProfileSettings).setOnClickListener(x -> Links.open(requireContext(), Links.ANILIST_SETTINGS));
        v.findViewById(R.id.btnEditAvatar).setOnClickListener(x -> Links.open(requireContext(), Links.ANILIST_SETTINGS));

        buildRows(v);
        signOut.setOnClickListener(x -> onSignOutClicked());
    }

    // ================= ROWS =================

    private void buildRows(View v) {
        Context c = requireContext();
        ViewGroup account = v.findViewById(R.id.cardAccount);
        ViewGroup prefs = v.findViewById(R.id.cardPrefs);
        ViewGroup about = v.findViewById(R.id.cardAbout);

        addRow(account, R.drawable.ic_profile, "Personal Information", "Name, email, and profile details",
                () -> Links.open(c, userName != null ? Links.anilistProfile(userName) : Links.ANILIST_SETTINGS));
        addRow(account, R.drawable.ic_shield, "Account & Security", "Password, linked accounts, security",
                () -> Links.open(c, Links.ANILIST_ACCOUNT));

        addRow(prefs, R.drawable.ic_download, "Downloads", "Manage offline manga chapters and anime episodes",
                () -> startActivity(new Intent(c, DownloadLibraryActivity.class)));
        addRow(prefs, R.drawable.ic_dl_retry, "History", "Continue watching and reading",
                () -> startActivity(new Intent(c, com.example.manhwanest.history.HistoryActivity.class)));
        addRow(prefs, R.drawable.ic_bell, "Notifications", "Updates and alerts",
                () -> Links.open(c, Links.ANILIST_NOTIFICATIONS));
        addRow(prefs, R.drawable.ic_palette, "Appearance", "Dark theme with orange accent",
                () -> Feedback.info(c, "MangaNest uses its dark orange theme"));
        sourceSub = addRow(prefs, R.drawable.ic_tune, "Content Preferences",
                "Default source: " + Settings.getDefaultSource(c), this::showSourceDialog);
        addRow(prefs, R.drawable.ic_shield, "Private DNS", "Helps when your network blocks a source",
                this::showDnsDialog);
        languageSub = addRow(prefs, R.drawable.ic_language, "Language",
                languageLabel(), this::showLanguageDialog);

        addRow(about, R.drawable.ic_info, "About MangaNest", "Version " + appVersion(), this::showAbout);
        addRow(about, R.drawable.ic_lock, "Privacy Policy", null, () -> Links.open(c, Links.PRIVACY_URL));
        addRow(about, R.drawable.ic_doc, "Terms of Service", null, () -> Links.open(c, Links.TERMS_URL));
        addRow(about, R.drawable.ic_chat, "Feedback & Support", null, () -> Links.email(c, Links.SUPPORT_EMAIL));
    }

    /** Adds a row (with a divider above it if it isn't the first). Returns the subtitle view. */
    private TextView addRow(ViewGroup card, int icon, String title, @Nullable String sub, Runnable action) {
        if (card.getChildCount() > 0) {
            View divider = new View(requireContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMarginStart(Math.round(52 * getResources().getDisplayMetrics().density));
            divider.setLayoutParams(lp);
            divider.setBackgroundColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.surface_alt));
            card.addView(divider);
        }
        View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_profile_row, card, false);
        ((ImageView) row.findViewById(R.id.rowIcon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.rowTitle)).setText(title);
        TextView subView = row.findViewById(R.id.rowSub);
        if (sub == null) subView.setVisibility(View.GONE);
        else subView.setText(sub);
        row.setOnClickListener(x -> action.run());
        card.addView(row);
        return subView;
    }

    // ================= SETTINGS DIALOGS =================

    private String languageLabel() {
        return "Titles: " + (Settings.isRomaji(requireContext()) ? "Romaji" : "English");
    }

    private void showLanguageDialog() {
        final Context c = requireContext();
        String[] options = {"English", "Romaji"};
        Sheets.pick(c, "Title language", Sheets.labels(options), Settings.isRomaji(c) ? 1 : 0, which -> {
            if (Settings.isRomaji(c) == (which == 1)) return;   // nothing changed
            Settings.setRomaji(c, which == 1);
            Freshness.bump();
            languageSub.setText(languageLabel());
            // Rebuild the tabs so every title is redrawn now. Posted so the sheet closes first.
            android.app.Activity activity = requireActivity();
            activity.getWindow().getDecorView().postDelayed(activity::recreate, 250);
        });
    }

    private void showSourceDialog() {
        final Context c = requireContext();
        String current = Settings.getDefaultSource(c);
        int checked = 0;
        for (int i = 0; i < Settings.SOURCES.length; i++) {
            if (Settings.SOURCES[i].equals(current)) checked = i;
        }
        Sheets.pick(c, "Default reading source", Sheets.labels(Settings.SOURCES), checked, which -> {
            Settings.setDefaultSource(c, Settings.SOURCES[which]);
            sourceSub.setText("Default source: " + Settings.SOURCES[which]);
        });
    }

    private void showAbout() {
        Sheets.alert(requireContext(), "MangaNest " + appVersion(),
                "Titles, covers and your lists come from AniList.\nChapters come from the reading sources.",
                "OK", null, null, null, true);
    }

    private String appVersion() {
        try {
            Context c = requireContext();
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "2.0.0";
        }
    }

    // ================= DATA =================

    private long lastRefreshAt = 0;
    private int seenVersion = -1;
    private static final long STALE_MS = 60_000L;

    private boolean needsRefresh() {
        return lastRefreshAt == 0
                || Freshness.version() != seenVersion
                || System.currentTimeMillis() - lastRefreshAt > STALE_MS;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden() && needsRefresh()) refresh();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && nameText != null && needsRefresh()) refresh();
    }

    private void refresh() {
        lastRefreshAt = System.currentTimeMillis();
        seenVersion = Freshness.version();
        Context ctx = requireContext().getApplicationContext();
        boolean loggedIn = ctx.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null) != null;

        if (!loggedIn) {
            userName = null;
            nameText.setText("Guest");
            avatar.setImageResource(R.drawable.ic_profile_filled);
            statManga.setText("--");
            statAnime.setText("--");
            statTotal.setText("--");
            signOut.setText("Log in with AniList");
            return;
        }
        signOut.setText("Sign Out");

        AniListApi.fetchViewer(ctx, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                if (!isAdded()) return;
                try {
                    JSONObject viewer = response.getJSONObject("data").getJSONObject("Viewer");
                    userName = viewer.getString("name");
                    nameText.setText(userName);
                    JSONObject av = viewer.optJSONObject("avatar");
                    if (av != null && !av.isNull("large")) {
                        Glide.with(ProfileFragment.this).load(av.getString("large"))
                                .circleCrop().into(avatar);
                    }
                } catch (Exception ignored) { }
            }

            @Override
            public void onError(String error) { }
        });

        AniListApi.fetchListCount(ctx, MediaParser.MANGA, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                if (!isAdded()) return;
                mangaCount = MediaParser.countListEntries(response);
                updateStats();
            }

            @Override
            public void onError(String error) { }
        });

        AniListApi.fetchListCount(ctx, MediaParser.ANIME, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                if (!isAdded()) return;
                animeCount = MediaParser.countListEntries(response);
                updateStats();
            }

            @Override
            public void onError(String error) { }
        });
    }

    private void updateStats() {
        if (mangaCount >= 0) statManga.setText(String.valueOf(mangaCount));
        if (animeCount >= 0) statAnime.setText(String.valueOf(animeCount));
        if (mangaCount >= 0 && animeCount >= 0) statTotal.setText(String.valueOf(mangaCount + animeCount));
    }

    // ================= SIGN OUT =================

    private void onSignOutClicked() {
        Context c = requireContext();
        boolean loggedIn = c.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null) != null;

        if (!loggedIn) {
            startActivity(new Intent(c, LoginActivity.class));
            return;
        }
        Sheets.confirm(c, "Sign out?", "You'll need to log in with AniList again.", "Sign Out", true, () -> {
            c.getSharedPreferences("user", Context.MODE_PRIVATE).edit().clear().apply();
            Intent i = new Intent(c, LoginActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
        });
    }

    private void showDnsDialog() {
        Context c = requireContext();
        new android.app.AlertDialog.Builder(c)
                .setTitle("Private DNS")
                .setSingleChoiceItems(com.example.manhwanest.scrapers.PrivateDns.OPTIONS,
                        com.example.manhwanest.scrapers.PrivateDns.selected(c), (dialog, which) -> {
                            com.example.manhwanest.scrapers.PrivateDns.select(c, which);
                            dialog.dismiss();
                            Feedback.info(c, "Restart MangaNest to apply");
                        })
                .show();
    }
}
