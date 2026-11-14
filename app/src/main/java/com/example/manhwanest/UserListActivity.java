package com.example.manhwanest;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Your AniList list for one type, with a chip per status.
 * "See All" on Home and Library opens this on the matching status.
 */
public class UserListActivity extends AppCompatActivity {

    private static final String[] STATUSES = {"CURRENT", "PLANNING", "COMPLETED", "PAUSED", "DROPPED"};
    private static final String[] SORT_LABELS = {"Recently updated", "Title A-Z", "Highest score"};
    private static final String[] SORT_VALUES = {"UPDATED_TIME_DESC", "MEDIA_TITLE_ROMAJI", "SCORE_DESC"};

    public static void open(Context c, String type, String status) {
        Intent i = new Intent(c, UserListActivity.class);
        i.putExtra("type", type);
        i.putExtra("status", status);
        c.startActivity(i);
    }

    private String type;
    private String status;
    private boolean anime;
    private int sortIndex = 0;
    private int generation = 0;

    private MangaAdapter adapter;
    private ProgressBar loading;
    private TextView empty;
    private final TextView[] chips = new TextView[STATUSES.length];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_user_list);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.userListRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, bars.top, 0, bars.bottom);
            return insets;
        });

        type = MediaParser.ANIME.equals(getIntent().getStringExtra("type")) ? MediaParser.ANIME : MediaParser.MANGA;
        anime = MediaParser.ANIME.equals(type);
        String st = getIntent().getStringExtra("status");
        status = st != null ? st : "CURRENT";

        ((TextView) findViewById(R.id.userListTitle)).setText(anime ? "My Anime" : "My Manga");
        findViewById(R.id.btnUserListBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnUserListSort).setOnClickListener(v -> showSortDialog());

        loading = findViewById(R.id.userListLoading);
        empty = findViewById(R.id.userListEmpty);

        RecyclerView grid = findViewById(R.id.userListGrid);
        grid.setLayoutManager(new GridLayoutManager(this, 3));
        adapter = new MangaAdapter(MangaAdapter.TYPE_GRID);
        grid.setAdapter(adapter);

        buildChips();
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // progress may have changed in the Reader / Detail since this screen was last shown
        if (adapter != null && adapter.getItemCount() > 0) load();
    }

    private String statusLabel(String s) {
        switch (s) {
            case "CURRENT": return anime ? "Watching" : "Reading";
            case "PLANNING": return "Planning";
            case "COMPLETED": return "Completed";
            case "PAUSED": return "Paused";
            default: return "Dropped";
        }
    }

    private void buildChips() {
        LinearLayout row = findViewById(R.id.userListChips);
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < STATUSES.length; i++) {
            final String s = STATUSES[i];
            TextView chip = UiChips.make(this, statusLabel(s), s.equals(status));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * d));
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                if (s.equals(status)) return;
                status = s;
                for (int j = 0; j < STATUSES.length; j++) UiChips.style(chips[j], STATUSES[j].equals(status));
                load();
            });
            row.addView(chip);
            chips[i] = chip;
        }
    }

    private void load() {
        final String token = getSharedPreferences("user", MODE_PRIVATE).getString("token", null);
        if (token == null) {
            empty.setText("Log in with AniList to see your lists.");
            empty.setVisibility(View.VISIBLE);
            return;
        }

        final int gen = ++generation;
        loading.setVisibility(View.VISIBLE);
        empty.setVisibility(View.GONE);

        final boolean withProgress = !"PLANNING".equals(status);
        final String shown = status;
        AniListApi.fetchUserList(getApplicationContext(), type, status, SORT_VALUES[sortIndex],
                new AniListApi.ApiCallback() {
                    @Override
                    public void onSuccess(JSONObject response) {
                        if (gen != generation) return;
                        loading.setVisibility(View.GONE);
                        List<Manga> list = MediaParser.parseListCollection(response, type, withProgress);
                        adapter.setData(list);
                        if (list.isEmpty()) {
                            empty.setText("Nothing in " + statusLabel(shown) + " yet.");
                            empty.setVisibility(View.VISIBLE);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        if (gen != generation) return;
                        loading.setVisibility(View.GONE);
                        adapter.setData(new ArrayList<>());
                        empty.setText("Couldn't load your list. Check your connection.");
                        empty.setVisibility(View.VISIBLE);
                    }
                });
    }

    private void showSortDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Sort by")
                .setSingleChoiceItems(SORT_LABELS, sortIndex, (d, which) -> {
                    sortIndex = which;
                    d.dismiss();
                    load();
                })
                .show();
    }
}
