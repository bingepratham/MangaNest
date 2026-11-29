package com.example.manhwanest;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.example.manhwanest.ui.nav.PullToRefresh;
import com.example.manhwanest.ui.skeleton.SkeletonKind;
import com.example.manhwanest.ui.state.ErrorMessages;
import com.example.manhwanest.ui.state.LoadStateHost;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class AnimeFragment extends Fragment {

    private static final String[] PREFERRED_GENRES =
            {"Action", "Adventure", "Comedy", "Drama", "Fantasy", "Romance", "Sci-Fi", "Thriller"};

    private HeroCarousel hero;
    private LoadStateHost heroState, popularState, airingState;
    private ExploreSection explore;
    private MangaAdapter popularAdapter, airingAdapter;
    private ViewGroup genreGroup;
    private final List<TextView> genreChips = new ArrayList<>();
    private String selectedGenre = null;
    private boolean loaded = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_anime, container, false);
        return PullToRefresh.wrap(requireContext(), root, this::pullRefresh);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);

        v.findViewById(R.id.btnAnimeSearch).setOnClickListener(x ->
                startActivity(new Intent(requireContext(), SearchActivity.class)
                        .putExtra("type", MediaParser.ANIME)));

        hero = new HeroCarousel((ViewPager2) v.findViewById(R.id.animeHeroPager),
                (LinearLayout) v.findViewById(R.id.animeHeroDots));
        heroState = LoadStateHost.attach(v.findViewById(R.id.animeHeroPager), SkeletonKind.HERO);

        popularAdapter = setupRow(v, R.id.headerPopular, R.id.rvPopular, "Popular Anime",
                () -> openBrowse("Popular Anime", ExploreSection.POPULAR, null));
        airingAdapter = setupRow(v, R.id.headerAiring, R.id.rvAiring, "Currently Airing",
                () -> openBrowse("Currently Airing", ExploreSection.POPULAR, "RELEASING"));
        popularState = LoadStateHost.attach(v.findViewById(R.id.rvPopular), SkeletonKind.POSTER_ROW);
        airingState = LoadStateHost.attach(v.findViewById(R.id.rvAiring), SkeletonKind.POSTER_ROW);

        View genreHeader = v.findViewById(R.id.headerAnimeGenres);
        ((TextView) genreHeader.findViewById(R.id.sectionTitle)).setText("Explore by Genre");
        genreHeader.findViewById(R.id.sectionAction).setVisibility(View.GONE);
        genreGroup = v.findViewById(R.id.animeGenreGroup);

        View exploreHeader = v.findViewById(R.id.headerAnimeExplore);
        ((TextView) exploreHeader.findViewById(R.id.sectionTitle)).setText("Explore All");
        exploreHeader.findViewById(R.id.sectionAction).setOnClickListener(x ->
                openBrowse("All Anime", ExploreSection.POPULAR, null));

        explore = new ExploreSection(v.findViewById(R.id.exploreRoot),
                (NestedScrollView) v.findViewById(R.id.animeScroll),
                MediaParser.ANIME, ExploreSection.LATEST, null, null);
    }

    private MangaAdapter setupRow(View root, int headerId, int rvId, String title, Runnable onSeeAll) {
        View header = root.findViewById(headerId);
        ((TextView) header.findViewById(R.id.sectionTitle)).setText(title);
        header.findViewById(R.id.sectionAction).setOnClickListener(x -> onSeeAll.run());

        RecyclerView rv = root.findViewById(rvId);
        rv.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        MangaAdapter adapter = new MangaAdapter(MangaAdapter.TYPE_HOME);
        rv.setAdapter(adapter);
        return adapter;
    }

    // ================= LAZY LOADING =================

    private void loadAllOnce() {
        if (loaded) return;
        loaded = true;

        loadHero();
        loadRow(popularState, popularAdapter, null);
        loadRow(airingState, airingAdapter, "RELEASING");

        GenreRepo.get(requireContext(), genres -> {
            if (!isAdded()) return;
            buildGenreChips(GenreRepo.featured(genres, PREFERRED_GENRES, 8));
        });

        explore.reload();
    }

    /** Pull-to-refresh: forget cached AniList data and reload hero, rows and grid. */
    private void pullRefresh() {
        AniListApi.invalidateCache(requireContext());
        loadHero();
        loadRow(popularState, popularAdapter, null);
        loadRow(airingState, airingAdapter, "RELEASING");
        explore.reload();
    }

    private void loadHero() {
        heroState.showLoading();
        Context ctx = requireContext().getApplicationContext();
        AniListApi.fetchBrowse(ctx, MediaParser.ANIME, "TRENDING_DESC", 1, 6, null, null, null,
                AniListApi.CachePolicy.REPLACE,
                new AniListApi.ApiCallback() {
                    @Override
                    public void onSuccess(JSONObject response) {
                        if (!isAdded()) return;
                        heroState.showContent();
                        hero.setData(MediaParser.parsePage(response, MediaParser.ANIME));
                    }

                    @Override
                    public void onError(String error) {
                        if (!isAdded()) return;
                        heroState.showError(ErrorMessages.friendly(error), AnimeFragment.this::loadHero);
                    }
                });
    }

    /** One horizontal poster row (Popular / Currently Airing) with its own skeleton and retry. */
    private void loadRow(LoadStateHost state, MangaAdapter adapter, String status) {
        state.showLoading();
        Context ctx = requireContext().getApplicationContext();
        AniListApi.fetchBrowse(ctx, MediaParser.ANIME, "POPULARITY_DESC", 1, 20, null, null, status,
                AniListApi.CachePolicy.REPLACE,
                new AniListApi.ApiCallback() {
                    @Override
                    public void onSuccess(JSONObject response) {
                        if (!isAdded()) return;
                        state.showContent();
                        adapter.setData(MediaParser.parsePage(response, MediaParser.ANIME));
                    }

                    @Override
                    public void onError(String error) {
                        if (!isAdded()) return;
                        state.showError(ErrorMessages.friendly(error),
                                () -> loadRow(state, adapter, status));
                    }
                });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) {
            loadAllOnce();
            hero.start();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hero == null || explore == null) return; // views not created yet (startup)
        if (hidden) {
            hero.stop();
        } else {
            loadAllOnce();
            hero.start();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (hero != null) hero.stop();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (hero != null) hero.stop();
    }

    // ================= GENRE CHIPS =================

    private void buildGenreChips(List<String> genres) {
        genreGroup.removeAllViews();
        genreChips.clear();
        for (String g : genres) {
            TextView chip = UiChips.make(requireContext(), g, g.equals(selectedGenre));
            chip.setOnClickListener(x -> toggleGenre(g));
            genreGroup.addView(chip);
            genreChips.add(chip);
        }
    }

    /** Tap to filter the Explore All grid; tap again to clear. */
    private void toggleGenre(String genre) {
        selectedGenre = genre.equals(selectedGenre) ? null : genre;
        for (TextView chip : genreChips) {
            UiChips.style(chip, chip.getText().toString().equals(selectedGenre));
        }
        explore.setGenre(selectedGenre);
    }

    // ================= SEE ALL =================

    private void openBrowse(String title, String sort, String status) {
        Intent i = new Intent(requireContext(), BrowseActivity.class);
        i.putExtra("type", MediaParser.ANIME);
        i.putExtra("title", title);
        i.putExtra("sort", sort);
        i.putExtra("status", status);
        startActivity(i);
    }
}
