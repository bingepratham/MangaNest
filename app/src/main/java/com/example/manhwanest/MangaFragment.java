package com.example.manhwanest;

import com.example.manhwanest.ui.sheets.Sheets;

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
import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.example.manhwanest.ui.nav.PullToRefresh;
import com.example.manhwanest.ui.skeleton.SkeletonKind;
import com.example.manhwanest.ui.state.ErrorMessages;
import com.example.manhwanest.ui.state.LoadStateHost;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MangaFragment extends Fragment {

    // chip order: All, Manhwa, Manga, Manhua  ->  AniList countryOfOrigin
    private static final String[] ORIGINS = {null, "KR", "JP", "CN"};

    private HeroCarousel hero;
    private LoadStateHost heroState, genreState;
    private ExploreSection explore;
    private GenreAdapter genreAdapter;
    private final TextView[] typeChips = new TextView[4];
    private List<String> allGenres = new ArrayList<>();

    private String origin = null;
    private boolean loaded = false;
    private int heroGeneration = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_manga, container, false);
        return PullToRefresh.wrap(requireContext(), root, this::pullRefresh);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);

        v.findViewById(R.id.btnMangaSearch).setOnClickListener(x ->
                startActivity(new Intent(requireContext(), SearchActivity.class)
                        .putExtra("type", MediaParser.MANGA)));

        // type chips
        typeChips[0] = v.findViewById(R.id.typeAll);
        typeChips[1] = v.findViewById(R.id.typeManhwa);
        typeChips[2] = v.findViewById(R.id.typeManga);
        typeChips[3] = v.findViewById(R.id.typeManhua);
        for (int i = 0; i < typeChips.length; i++) {
            final int index = i;
            typeChips[i].setOnClickListener(x -> selectOrigin(index));
        }
        styleTypeChips(0);

        // hero
        hero = new HeroCarousel((ViewPager2) v.findViewById(R.id.mangaHeroPager),
                (LinearLayout) v.findViewById(R.id.mangaHeroDots));
        heroState = LoadStateHost.attach(v.findViewById(R.id.mangaHeroPager), SkeletonKind.HERO);

        // genres
        View genreHeader = v.findViewById(R.id.headerGenres);
        ((TextView) genreHeader.findViewById(R.id.sectionTitle)).setText("Browse by Genre");
        genreHeader.findViewById(R.id.sectionAction).setOnClickListener(x -> showAllGenres());

        RecyclerView genreGrid = v.findViewById(R.id.genreGrid);
        genreGrid.setLayoutManager(new GridLayoutManager(requireContext(), 3));
        genreGrid.setNestedScrollingEnabled(false);
        genreAdapter = new GenreAdapter(this::openGenre);
        genreGrid.setAdapter(genreAdapter);
        genreState = LoadStateHost.attach(genreGrid, SkeletonKind.GENRE_GRID);

        // explore grid
        View exploreHeader = v.findViewById(R.id.headerExplore);
        ((TextView) exploreHeader.findViewById(R.id.sectionTitle)).setText("Explore Manga");
        exploreHeader.findViewById(R.id.sectionAction).setVisibility(View.GONE);

        explore = new ExploreSection(v.findViewById(R.id.exploreRoot),
                (NestedScrollView) v.findViewById(R.id.mangaScroll),
                MediaParser.MANGA, ExploreSection.LATEST, null, null);
    }

    // ================= LAZY LOADING =================
    // Tabs are created at startup but hidden; only fetch once the tab is actually shown.

    /** Pull-to-refresh: forget cached AniList data and reload hero + grid. */
    private void pullRefresh() {
        AniListApi.invalidateCache(requireContext());
        loadHero();
        explore.reload();
    }

    private void loadAllOnce() {
        if (loaded) return;
        loaded = true;
        loadHero();
        loadGenres();
        explore.reload();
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

    // ================= TYPE CHIPS =================

    private void selectOrigin(int index) {
        if (ORIGINS[index] == null ? origin == null : ORIGINS[index].equals(origin)) return;
        origin = ORIGINS[index];
        styleTypeChips(index);
        loadHero();
        explore.setOrigin(origin);
    }

    private void styleTypeChips(int selected) {
        for (int i = 0; i < typeChips.length; i++) UiChips.style(typeChips[i], i == selected);
    }

    // ================= DATA =================

    private void loadHero() {
        final int gen = ++heroGeneration;
        heroState.showLoading();
        Context ctx = requireContext().getApplicationContext();
        AniListApi.fetchBrowse(ctx, MediaParser.MANGA, "TRENDING_DESC", 1, 6, null, origin, null,
                AniListApi.CachePolicy.REPLACE,
                new AniListApi.ApiCallback() {
                    @Override
                    public void onSuccess(JSONObject response) {
                        if (!isAdded() || gen != heroGeneration) return;
                        heroState.showContent();
                        hero.setData(MediaParser.parsePage(response, MediaParser.MANGA));
                    }

                    @Override
                    public void onError(String error) {
                        if (!isAdded() || gen != heroGeneration) return;
                        heroState.showError(ErrorMessages.friendly(error), MangaFragment.this::loadHero);
                    }
                });
    }

    private void loadGenres() {
        genreState.showLoading();
        GenreRepo.get(requireContext(), genres -> {
            if (!isAdded()) return;
            if (genres.isEmpty()) {
                genreState.showError(ErrorMessages.friendly(null), this::loadGenres);
                return;
            }
            allGenres = genres;
            genreState.showContent();
            genreAdapter.setData(GenreRepo.featured(genres, 6));
        });
    }

    // ================= GENRE NAVIGATION =================

    private void openGenre(String genre) {
        Intent i = new Intent(requireContext(), BrowseActivity.class);
        i.putExtra("type", MediaParser.MANGA);
        i.putExtra("genre", genre);
        i.putExtra("origin", origin);
        i.putExtra("title", genre);
        startActivity(i);
    }

    private void showAllGenres() {
        if (allGenres.isEmpty()) return;
        Sheets.pickChips(requireContext(), "All genres", allGenres, -1,
                which -> openGenre(allGenres.get(which)));
    }
}
