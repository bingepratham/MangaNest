package com.example.manhwanest;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import com.example.manhwanest.ui.skeleton.SkeletonKind;
import com.example.manhwanest.ui.state.ErrorMessages;
import com.example.manhwanest.ui.state.LoadStateHost;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The "Latest / Popular / A-Z + filter + endless grid" block.
 * Bind it to a view_explore include. Used by the Manga screen, Browse screen, and later Anime.
 */
public class ExploreSection {

    public static final String LATEST = "START_DATE_DESC";
    public static final String POPULAR = "POPULARITY_DESC";
    public static final String AZ = "TITLE_ROMAJI";

    private static final int PAGE_SIZE = 21;

    private final Context ctx;
    private final String type;
    private final MangaAdapter adapter;
    private final TextView tabLatest, tabPopular, tabAz, empty;
    private final ImageView btnFilter;
    private final View loader;
    private final LoadStateHost gridState;
    private boolean failed = false;   // first page failed: wait for Retry instead of re-trying on scroll

    private String sort, genre, origin, status;
    private int page = 0;
    private boolean busy = false, hasNext = true;
    private int generation = 0;

    public ExploreSection(View root, NestedScrollView scroller, String type,
                          String initialSort, String genre, String origin) {
        this.ctx = root.getContext();
        this.type = type;
        this.sort = initialSort;
        this.genre = genre;
        this.origin = origin;

        RecyclerView grid = root.findViewById(R.id.exploreGrid);
        grid.setLayoutManager(new GridLayoutManager(ctx, 3));
        grid.setNestedScrollingEnabled(false);
        adapter = new MangaAdapter(MangaAdapter.TYPE_GRID);
        grid.setAdapter(adapter);
        gridState = LoadStateHost.attach(grid, SkeletonKind.EXPLORE_GRID);

        loader = root.findViewById(R.id.exploreLoading);
        empty = root.findViewById(R.id.exploreEmpty);
        tabLatest = root.findViewById(R.id.tabLatest);
        tabPopular = root.findViewById(R.id.tabPopular);
        tabAz = root.findViewById(R.id.tabAz);
        btnFilter = root.findViewById(R.id.btnFilter);

        tabLatest.setOnClickListener(v -> setSort(LATEST));
        tabPopular.setOnClickListener(v -> setSort(POPULAR));
        tabAz.setOnClickListener(v -> setSort(AZ));
        btnFilter.setOnClickListener(v -> showFilterSheet());
        updateTabs();
        updateFilterButton();

        // endless scroll: near the bottom -> next page
        scroller.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                (v, scrollX, scrollY, oldX, oldY) -> {
                    View child = v.getChildAt(0);
                    if (child != null && child.getBottom() - (v.getHeight() + scrollY) < dp(500)) {
                        loadMore();
                    }
                });
    }

    // ================= PUBLIC =================

    public void reload() {
        generation++;
        page = 0;
        hasNext = true;
        busy = false;
        failed = false;
        adapter.setData(new ArrayList<>());
        empty.setVisibility(View.GONE);
        loadMore();
    }

    public void setGenre(String genre) {
        this.genre = genre;
        updateFilterButton();
        reload();
    }

    /** Set before the first reload() (e.g. "Currently Airing" page). */
    public void setStatus(String status) {
        this.status = status;
        updateFilterButton();
    }

    public void setOrigin(String origin) {
        this.origin = origin;
        reload();
    }

    // ================= LOADING =================

    private void loadMore() {
        if (busy || !hasNext || failed) return;
        busy = true;
        final boolean firstPage = adapter.getItemCount() == 0;
        if (firstPage) {
            // empty grid: show the skeleton instead of a lone spinner
            empty.setVisibility(View.GONE);
            gridState.showLoading();
        } else {
            loader.setVisibility(View.VISIBLE);
        }
        final int gen = generation;
        page++;

        AniListApi.fetchBrowse(ctx.getApplicationContext(), type, sort, page, PAGE_SIZE,
                genre, origin, status, new AniListApi.ApiCallback() {
                    @Override
                    public void onSuccess(JSONObject response) {
                        if (gen != generation) return; // stale (filters changed meanwhile)
                        busy = false;
                        loader.setVisibility(View.GONE);
                        gridState.showContent();
                        adapter.appendData(MediaParser.parsePage(response, type));
                        hasNext = hasNextPage(response);
                        if (adapter.getItemCount() == 0) {
                            empty.setText("Nothing found for these filters.");
                            empty.setVisibility(View.VISIBLE);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        if (gen != generation) return;
                        busy = false;
                        page--;
                        loader.setVisibility(View.GONE);
                        if (adapter.getItemCount() == 0) {
                            failed = true;
                            empty.setVisibility(View.GONE);
                            gridState.showError(ErrorMessages.friendly(error), ExploreSection.this::reload);
                        }
                    }
                });
    }

    private boolean hasNextPage(JSONObject response) {
        try {
            return response.getJSONObject("data").getJSONObject("Page")
                    .getJSONObject("pageInfo").optBoolean("hasNextPage", false);
        } catch (Exception e) {
            return false;
        }
    }

    // ================= SORT TABS =================

    private void setSort(String newSort) {
        if (newSort.equals(sort)) return;
        sort = newSort;
        updateTabs();
        reload();
    }

    private void updateTabs() {
        UiChips.style(tabLatest, LATEST.equals(sort));
        UiChips.style(tabPopular, POPULAR.equals(sort));
        UiChips.style(tabAz, AZ.equals(sort));
    }

    private void updateFilterButton() {
        boolean active = status != null || genre != null;
        btnFilter.setBackgroundResource(active ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
    }

    // ================= FILTER SHEET =================

    private void showFilterSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(ctx);
        View v = LayoutInflater.from(ctx).inflate(R.layout.sheet_filter, null);
        dialog.setContentView(v);
        ((View) v.getParent()).setBackgroundColor(Color.TRANSPARENT);

        final String[] selStatus = {status};
        final String[] selGenre = {genre};

        buildGroup((ViewGroup) v.findViewById(R.id.filterStatusGroup),
                Arrays.asList("Any", "Ongoing", "Completed", "Upcoming", "Hiatus", "Cancelled"),
                Arrays.asList(null, "RELEASING", "FINISHED", "NOT_YET_RELEASED", "HIATUS", "CANCELLED"),
                selStatus);

        ViewGroup genreGroup = v.findViewById(R.id.filterGenreGroup);
        GenreRepo.get(ctx, genres -> {
            List<String> labels = new ArrayList<>();
            List<String> values = new ArrayList<>();
            labels.add("Any");
            values.add(null);
            for (String g : genres) {
                labels.add(g);
                values.add(g);
            }
            buildGroup(genreGroup, labels, values, selGenre);
        });

        v.findViewById(R.id.filterApply).setOnClickListener(x -> {
            status = selStatus[0];
            genre = selGenre[0];
            updateFilterButton();
            dialog.dismiss();
            reload();
        });
        v.findViewById(R.id.filterReset).setOnClickListener(x -> {
            status = null;
            genre = null;
            updateFilterButton();
            dialog.dismiss();
            reload();
        });

        dialog.show();
    }

    /** Single-select chip group; sel[0] holds the chosen value (null = Any). */
    private void buildGroup(ViewGroup group, List<String> labels, List<String> values, String[] sel) {
        group.removeAllViews();
        List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) {
            final String value = values.get(i);
            TextView chip = UiChips.make(ctx, labels.get(i), Objects.equals(value, sel[0]));
            chip.setOnClickListener(x -> {
                sel[0] = value;
                for (int j = 0; j < chips.size(); j++) {
                    UiChips.style(chips.get(j), Objects.equals(values.get(j), sel[0]));
                }
            });
            group.addView(chip);
            chips.add(chip);
        }
    }

    private int dp(int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
