package com.example.manhwanest;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.switchmaterial.SwitchMaterial;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Live AniList search for manga and anime: debounced typing, All/Manga/Anime tabs,
 * endless paging and a short "recent searches" list.
 */
public class SearchActivity extends AppCompatActivity {

    private static final int PAGE_SIZE = 21;
    private static final int MAX_RECENTS = 8;

    private EditText searchInput;
    private View btnClear, recentPanel;
    private ViewGroupHolder recentGroup;
    private RecyclerView recycler;
    private GridLayoutManager gridManager;
    private MangaAdapter adapter;
    private ProgressBar loading;
    private TextView emptyText, adultHelp;
    private SwitchMaterial adultToggle;
    private View adultFilterRow;
    private boolean adultAccountEnabled = false;
    private boolean includeAdult = false;
    private final TextView[] tabs = new TextView[3];

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;
    private boolean ignoreWatcher = false;

    private String type = null; // null = All, otherwise MANGA / ANIME
    private String query = "";
    private int page = 0;
    private boolean busy = false, hasNext = true;
    private int generation = 0;
    private boolean lastHadResults = false;

    /** Tiny wrapper so the chip container can stay a plain ViewGroup. */
    private static class ViewGroupHolder {
        final android.view.ViewGroup group;

        ViewGroupHolder(android.view.ViewGroup g) {
            group = g;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.searchRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(0, bars.top, 0, Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        searchInput = findViewById(R.id.searchInput);
        btnClear = findViewById(R.id.btnSearchClear);
        recentPanel = findViewById(R.id.recentPanel);
        recentGroup = new ViewGroupHolder(findViewById(R.id.recentGroup));
        recycler = findViewById(R.id.searchRecycler);
        loading = findViewById(R.id.loading);
        emptyText = findViewById(R.id.emptyText);
        adultFilterRow = findViewById(R.id.adultFilterRow);
        adultToggle = findViewById(R.id.adultSearchToggle);
        adultHelp = findViewById(R.id.adultSearchHelp);

        findViewById(R.id.btnSearchBack).setOnClickListener(v -> finish());

        // type tabs
        tabs[0] = findViewById(R.id.searchTabAll);
        tabs[1] = findViewById(R.id.searchTabManga);
        tabs[2] = findViewById(R.id.searchTabAnime);
        String startType = getIntent().getStringExtra("type");
        if (MediaParser.MANGA.equals(startType) || MediaParser.ANIME.equals(startType)) type = startType;
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i].setOnClickListener(v -> selectTab(index));
        }
        styleTabs();

        // results grid with endless paging
        adapter = new MangaAdapter(MangaAdapter.TYPE_GRID);
        gridManager = new GridLayoutManager(this, 3);
        recycler.setLayoutManager(gridManager);
        recycler.setAdapter(adapter);
        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                if (dy <= 0) return;
                if (gridManager.findLastVisibleItemPosition() >= adapter.getItemCount() - 6) loadMore();
            }
        });

        setupInput();
        configureAdultSearch();

        findViewById(R.id.recentClear).setOnClickListener(v -> {
            prefs().edit().remove("recents").apply();
            showIdle();
        });
        btnClear.setOnClickListener(v -> searchInput.setText(""));

        showIdle();

        // open the keyboard right away
        searchInput.requestFocus();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }

    // ================= INPUT =================

    private void setupInput() {
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                if (ignoreWatcher) return;
                if (pendingSearch != null) handler.removeCallbacks(pendingSearch);

                final String text = s.toString().trim();
                btnClear.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);

                if (text.isEmpty()) {
                    generation++; // drop any answer still on its way
                    query = "";
                    showIdle();
                    return;
                }
                if (text.length() < 2) return;

                pendingSearch = () -> startSearch(text);
                handler.postDelayed(pendingSearch, 400);
            }

            @Override public void afterTextChanged(Editable s) { }
        });

        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean enter = event != null && event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (actionId == EditorInfo.IME_ACTION_SEARCH || enter) {
                String text = searchInput.getText().toString().trim();
                if (!text.isEmpty()) {
                    if (pendingSearch != null) handler.removeCallbacks(pendingSearch);
                    addRecent(text);
                    startSearch(text);
                    hideKeyboard(v);
                }
                return true;
            }
            return false;
        });
    }

    private void selectTab(int index) {
        type = index == 0 ? null : index == 1 ? MediaParser.MANGA : MediaParser.ANIME;
        styleTabs();
        if (!query.isEmpty()) startSearch(query);
    }

    private void styleTabs() {
        int selected = type == null ? 0 : MediaParser.MANGA.equals(type) ? 1 : 2;
        for (int i = 0; i < tabs.length; i++) UiChips.style(tabs[i], i == selected);
    }

    // ================= ADULT SEARCH (AniList account preference) =================

    /**
     * Saikou only exposes its Adult search filter when the signed-in AniList account
     * has enabled Viewer.options.displayAdultContent. Mirror that behavior here.
     */
    private void configureAdultSearch() {
        adultFilterRow.setVisibility(View.VISIBLE);
        adultToggle.setVisibility(View.GONE);
        adultHelp.setVisibility(View.VISIBLE);

        SharedPreferences userPrefs = getSharedPreferences("user", MODE_PRIVATE);
        String token = userPrefs.getString("token", null);
        if (token == null || token.isEmpty()) {
            adultHelp.setText("Log in to AniList and enable 18+ content to search adult titles.");
            adultHelp.setOnClickListener(v -> startActivity(new Intent(this, LoginActivity.class)));
            return;
        }

        adultHelp.setText("Checking AniList 18+ permission…");
        AniListApi.fetchAdultContentPreference(getApplicationContext(), new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                boolean enabled = false;
                try {
                    enabled = response.getJSONObject("data")
                            .getJSONObject("Viewer")
                            .getJSONObject("options")
                            .optBoolean("displayAdultContent", false);
                } catch (Exception ignored) { }

                adultAccountEnabled = enabled;
                if (enabled) {
                    adultToggle.setVisibility(View.VISIBLE);
                    adultHelp.setVisibility(View.GONE);
                    includeAdult = getSharedPreferences("search_prefs", MODE_PRIVATE)
                            .getBoolean("include_adult_search", false);
                    adultToggle.setOnCheckedChangeListener(null);
                    adultToggle.setChecked(includeAdult);
                    adultToggle.setOnCheckedChangeListener((button, checked) -> {
                        includeAdult = checked;
                        getSharedPreferences("search_prefs", MODE_PRIVATE).edit()
                                .putBoolean("include_adult_search", checked).apply();
                        if (!query.isEmpty()) startSearch(query);
                    });
                } else {
                    includeAdult = false;
                    adultToggle.setVisibility(View.GONE);
                    adultHelp.setVisibility(View.VISIBLE);
                    adultHelp.setText("Enable “Display Adult Content” in your AniList settings to use 18+ search.");
                    adultHelp.setOnClickListener(v -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/settings/media")));
                        } catch (Exception ignored) { }
                    });
                }
            }

            @Override
            public void onError(String error) {
                adultAccountEnabled = false;
                includeAdult = false;
                adultToggle.setVisibility(View.GONE);
                adultHelp.setVisibility(View.VISIBLE);
                adultHelp.setText("Could not verify AniList 18+ permission. Tap to open AniList settings.");
                adultHelp.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://anilist.co/settings/media")));
                    } catch (Exception ignored) { }
                });
            }
        });
    }

    // ================= SEARCH =================

    private void startSearch(String q) {
        query = q;
        generation++;
        page = 0;
        hasNext = true;
        busy = false;
        lastHadResults = false;

        adapter.setData(new ArrayList<>());
        recentPanel.setVisibility(View.GONE);
        emptyText.setVisibility(View.GONE);
        loadMore();
    }

    private void loadMore() {
        if (busy || !hasNext || query.isEmpty()) return;
        busy = true;
        loading.setVisibility(View.VISIBLE);
        final int gen = generation;
        final String q = query;
        final boolean mixed = type == null;
        page++;

        AniListApi.fetchSearch(getApplicationContext(), type, q, page, PAGE_SIZE,
                adultAccountEnabled && includeAdult, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                if (gen != generation) return; // newer search started meanwhile
                busy = false;
                loading.setVisibility(View.GONE);

                List<Manga> results = MediaParser.parsePage(response, type == null ? MediaParser.MANGA : type);
                if (mixed) {
                    for (Manga m : results) m.setSubtitle(labelWithScore(m));
                }
                adapter.appendData(results);
                hasNext = hasNextPage(response);

                if (adapter.getItemCount() == 0) {
                    emptyText.setText("No results for \"" + q + "\"");
                    emptyText.setVisibility(View.VISIBLE);
                } else {
                    lastHadResults = true;
                }
            }

            @Override
            public void onError(String error) {
                if (gen != generation) return;
                busy = false;
                page--;
                loading.setVisibility(View.GONE);
                if (adapter.getItemCount() == 0) {
                    emptyText.setText("Couldn't load results. Check your connection.");
                    emptyText.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    /** In the mixed "All" tab, say what each result is: "Anime · ★ 8.4". */
    private String labelWithScore(Manga m) {
        String label = m.getTypeLabel();
        if (m.getScore() > 0) label += String.format(Locale.US, " \u00B7 \u2605 %.1f", m.getScore() / 10f);
        return label;
    }

    private boolean hasNextPage(JSONObject response) {
        try {
            return response.getJSONObject("data").getJSONObject("Page")
                    .getJSONObject("pageInfo").optBoolean("hasNextPage", false);
        } catch (Exception e) {
            return false;
        }
    }

    // ================= IDLE STATE + RECENTS =================

    /** Nothing typed: recent searches, or a hint. */
    private void showIdle() {
        adapter.setData(new ArrayList<>());
        loading.setVisibility(View.GONE);
        emptyText.setVisibility(View.GONE);
        recentPanel.setVisibility(View.GONE);

        List<String> recents = loadRecents();
        if (recents.isEmpty()) {
            emptyText.setText("Search manga and anime by title.");
            emptyText.setVisibility(View.VISIBLE);
            return;
        }

        recentGroup.group.removeAllViews();
        for (String r : recents) {
            TextView chip = UiChips.make(this, r, false);
            chip.setTextColor(getResources().getColor(R.color.white));
            chip.setOnClickListener(v -> {
                ignoreWatcher = true;
                searchInput.setText(r);
                searchInput.setSelection(r.length());
                ignoreWatcher = false;
                btnClear.setVisibility(View.VISIBLE);
                if (pendingSearch != null) handler.removeCallbacks(pendingSearch);
                hideKeyboard(searchInput);
                startSearch(r);
            });
            recentGroup.group.addView(chip);
        }
        recentPanel.setVisibility(View.VISIBLE);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("search_prefs", MODE_PRIVATE);
    }

    private List<String> loadRecents() {
        List<String> out = new ArrayList<>();
        String raw = prefs().getString("recents", "");
        if (raw == null || raw.isEmpty()) return out;
        for (String s : raw.split("\n")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    private void addRecent(String q) {
        List<String> list = loadRecents();
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).equalsIgnoreCase(q)) list.remove(i);
        list.add(0, q);
        while (list.size() > MAX_RECENTS) list.remove(list.size() - 1);
        prefs().edit().putString("recents", TextUtils.join("\n", list)).apply();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // remember a search that actually found something (e.g. user opened a result)
        if (lastHadResults && query.length() >= 3) addRecent(query);
    }

    private void hideKeyboard(View view) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }
}
