package com.example.manhwanest;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.example.manhwanest.data.Freshness;
import com.example.manhwanest.notify.InboxStore;
import com.example.manhwanest.ui.inbox.BellBadge;
import com.example.manhwanest.ui.nav.PullToRefresh;
import com.example.manhwanest.ui.skeleton.SkeletonKind;
import com.example.manhwanest.ui.state.ErrorMessages;
import com.example.manhwanest.ui.state.LoadStateHost;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HomeFragment extends Fragment {

    private static final long HERO_INTERVAL_MS = 5000;

    private ViewPager2 heroPager;
    private LinearLayout heroDots;
    private HeroAdapter heroAdapter;
    private LoadStateHost heroState, recommendedState, watchingState, readingState;
    // first load of each section shows a skeleton; later refreshes (onResume) stay silent
    private boolean watchingLoaded, readingLoaded, recommendedLoaded;
    private String heroError;
    private BellBadge bellBadge;

    private MangaAdapter watchingAdapter, readingAdapter, recommendedAdapter;
    private View sectionWatching, sectionReading, sectionRecommended;

    private boolean resumedOnce = false;
    private long lastContinueAt = 0;
    private int seenVersion = -1;
    private String lastHeroIds = "";
    private static final long CONTINUE_STALE_MS = 45_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoScroll = new Runnable() {
        @Override
        public void run() {
            if (heroAdapter != null && heroAdapter.getItemCount() > 1) {
                int next = (heroPager.getCurrentItem() + 1) % heroAdapter.getItemCount();
                heroPager.setCurrentItem(next, true);
                handler.postDelayed(this, HERO_INTERVAL_MS);
            }
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_home, container, false);
        return PullToRefresh.wrap(requireContext(), root, this::pullRefresh);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);

        v.findViewById(R.id.btnSearch).setOnClickListener(x ->
                startActivity(new Intent(requireContext(), SearchActivity.class)));
        v.findViewById(R.id.btnCalendar).setOnClickListener(x ->
                startActivity(new Intent(requireContext(),
                        com.example.manhwanest.ui.calendar.CalendarActivity.class)));
        View bell = v.findViewById(R.id.btnBell);
        bellBadge = BellBadge.attach(bell);
        bell.setOnClickListener(x ->
                startActivity(new Intent(requireContext(), NotificationsActivity.class)));

        setupHero(v);
        heroState = LoadStateHost.attach(heroPager, SkeletonKind.HERO);

        sectionWatching = v.findViewById(R.id.sectionWatching);
        sectionReading = v.findViewById(R.id.sectionReading);
        sectionRecommended = v.findViewById(R.id.sectionRecommended);

        watchingAdapter = setupRow(v, R.id.headerWatching, R.id.rvWatching, "Continue Watching", true,
                () -> UserListActivity.open(requireContext(), MediaParser.ANIME, "CURRENT"));
        readingAdapter = setupRow(v, R.id.headerReading, R.id.rvReading, "Continue Reading", false,
                () -> UserListActivity.open(requireContext(), MediaParser.MANGA, "CURRENT"));
        watchingState = LoadStateHost.attach(v.findViewById(R.id.rvWatching), SkeletonKind.POSTER_ROW);
        readingState = LoadStateHost.attach(v.findViewById(R.id.rvReading), SkeletonKind.POSTER_ROW);
        recommendedAdapter = setupRow(v, R.id.headerRecommended, R.id.rvRecommended, "Recommended for You", false,
                this::openRecommended);
        recommendedState = LoadStateHost.attach(v.findViewById(R.id.rvRecommended), SkeletonKind.POSTER_ROW);

        loadHero();
        loadContinueAndRecommended();
    }

    // ================= SETUP =================

    private void setupHero(View v) {
        heroPager = v.findViewById(R.id.heroPager);
        heroDots = v.findViewById(R.id.heroDots);

        heroAdapter = new HeroAdapter();
        heroPager.setAdapter(heroAdapter);
        heroPager.setOffscreenPageLimit(1);
        HeroCarousel.addParallax(heroPager);
        heroPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                selectDot(position);
                // restart the timer so a manual swipe isn't immediately overridden
                handler.removeCallbacks(autoScroll);
                handler.postDelayed(autoScroll, HERO_INTERVAL_MS);
            }
        });
    }

    private String recommendedGenre = null;

    /** Same genre the Recommended row was built from (or plain popular manga). */
    private void openRecommended() {
        Intent i = new Intent(requireContext(), BrowseActivity.class);
        i.putExtra("type", MediaParser.MANGA);
        i.putExtra("title", recommendedGenre != null ? "Recommended: " + recommendedGenre : "Recommended for You");
        i.putExtra("sort", ExploreSection.POPULAR);
        i.putExtra("genre", recommendedGenre);
        startActivity(i);
    }

    private MangaAdapter setupRow(View root, int headerId, int rvId, String title, boolean playBadge, Runnable onSeeAll) {
        View header = root.findViewById(headerId);
        ((TextView) header.findViewById(R.id.sectionTitle)).setText(title);
        header.findViewById(R.id.sectionAction).setOnClickListener(x -> onSeeAll.run());

        RecyclerView rv = root.findViewById(rvId);
        rv.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));

        MangaAdapter adapter = new MangaAdapter(MangaAdapter.TYPE_HOME);
        adapter.setShowPlayBadge(playBadge);
        rv.setAdapter(adapter);
        return adapter;
    }

    // ================= DATA =================

    // Hero = trending manga + trending anime, interleaved
    private List<Manga> heroManga = new ArrayList<>();
    private List<Manga> heroAnime = new ArrayList<>();
    private int heroPending = 0;

    /** Pull-to-refresh: forget cached AniList data and reload every section. */
    private void pullRefresh() {
        AniListApi.invalidateCache(requireContext());
        loadHero();
        lastContinueAt = 0;
        loadContinueAndRecommended();
    }

    private void loadHero() {
        Context ctx = requireContext().getApplicationContext();
        heroManga = new ArrayList<>();
        heroAnime = new ArrayList<>();
        heroPending = 2;
        heroError = null;
        if (heroAdapter.getItemCount() == 0) heroState.showLoading();

        AniListApi.fetchHero(ctx, MediaParser.MANGA, 4, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                heroManga = MediaParser.parsePage(response, MediaParser.MANGA);
                heroPartDone();
            }

            @Override
            public void onError(String error) { heroError = error; heroPartDone(); }
        });

        AniListApi.fetchHero(ctx, MediaParser.ANIME, 4, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                heroAnime = MediaParser.parsePage(response, MediaParser.ANIME);
                heroPartDone();
            }

            @Override
            public void onError(String error) { heroError = error; heroPartDone(); }
        });
    }

    private void heroPartDone() {
        heroPending--;
        if (heroPending > 0 || !isAdded()) return;

        List<Manga> merged = new ArrayList<>();
        int n = Math.max(heroManga.size(), heroAnime.size());
        for (int i = 0; i < n; i++) {
            if (i < heroManga.size()) merged.add(heroManga.get(i));
            if (i < heroAnime.size()) merged.add(heroAnime.get(i));
        }

        if (merged.isEmpty()) {
            if (heroAdapter.getItemCount() == 0) {
                // nothing to show and nothing cached: offer a retry for the hero only
                heroState.showError(ErrorMessages.friendly(heroError), this::loadHero);
            } else {
                heroState.showContent();   // a refresh failed: keep what is already on screen
            }
            return;
        }
        heroState.showContent();
        StringBuilder ids = new StringBuilder();
        for (Manga m : merged) ids.append(m.getId()).append(',');
        String signature = ids.toString();
        if (signature.equals(lastHeroIds) && heroAdapter.getItemCount() > 0) return;   // same slides: keep the carousel where it is
        lastHeroIds = signature;
        heroAdapter.setData(merged);
        buildDots(merged.size());
        handler.removeCallbacks(autoScroll);
        handler.postDelayed(autoScroll, HERO_INTERVAL_MS);
    }

    private void loadContinueAndRecommended() {
        Context ctx = requireContext().getApplicationContext();
        lastContinueAt = System.currentTimeMillis();
        seenVersion = Freshness.version();
        String token = ctx.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null);

        if (token == null) {
            showRow(sectionWatching, watchingAdapter, new ArrayList<>());
            showRow(sectionReading, readingAdapter, new ArrayList<>());
            loadRecommended(new ArrayList<>());
            return;
        }

        // show all three skeletons immediately instead of waiting for the first request
        if (!watchingLoaded) {
            sectionWatching.setVisibility(View.VISIBLE);
            watchingState.showLoading();
        }
        if (!readingLoaded) {
            sectionReading.setVisibility(View.VISIBLE);
            readingState.showLoading();
        }
        if (!recommendedLoaded) {
            sectionRecommended.setVisibility(View.VISIBLE);
            recommendedState.showLoading();
        }

        AniListApi.fetchContinue(ctx, MediaParser.ANIME, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                if (!isAdded()) return;
                watchingLoaded = true;
                watchingState.showContent();
                showRow(sectionWatching, watchingAdapter,
                        MediaParser.parseListCollection(response, MediaParser.ANIME));
            }

            @Override
            public void onError(String error) {
                if (!isAdded()) return;
                // personal row, not critical: drop the skeleton and hide the section
                watchingState.showContent();
                if (watchingAdapter.getItemCount() == 0) sectionWatching.setVisibility(View.GONE);
            }
        });

        AniListApi.fetchContinue(ctx, MediaParser.MANGA, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                if (!isAdded()) return;
                List<Manga> list = MediaParser.parseListCollection(response, MediaParser.MANGA);
                readingLoaded = true;
                readingState.showContent();
                showRow(sectionReading, readingAdapter, list);
                loadRecommended(topGenres(list, 1));
            }

            @Override
            public void onError(String error) {
                if (!isAdded()) return;
                readingState.showContent();
                if (readingAdapter.getItemCount() == 0) sectionReading.setVisibility(View.GONE);
                loadRecommended(new ArrayList<>());
            }
        });
    }

    private void loadRecommended(List<String> genres) {
        recommendedGenre = genres.isEmpty() ? null : genres.get(0);
        Context ctx = requireContext().getApplicationContext();
        if (!recommendedLoaded && recommendedAdapter.getItemCount() == 0) {
            sectionRecommended.setVisibility(View.VISIBLE);
            recommendedState.showLoading();
        }
        AniListApi.fetchRecommended(ctx, MediaParser.MANGA, genres, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                if (!isAdded()) return;
                recommendedLoaded = true;
                recommendedState.showContent();
                showRow(sectionRecommended, recommendedAdapter,
                        MediaParser.parsePage(response, MediaParser.MANGA));
            }

            @Override
            public void onError(String error) {
                if (!isAdded()) return;
                if (recommendedAdapter.getItemCount() == 0) {
                    sectionRecommended.setVisibility(View.VISIBLE);
                    recommendedState.showError(ErrorMessages.friendly(error),
                            () -> loadRecommended(genres));
                }
            }
        });
    }

    /** Most common genres across the user's current list. */
    private List<String> topGenres(List<Manga> list, int count) {
        Map<String, Integer> freq = new HashMap<>();
        for (Manga m : list) {
            for (String g : m.getGenres()) {
                Integer c = freq.get(g);
                freq.put(g, c == null ? 1 : c + 1);
            }
        }
        List<String> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String best = null;
            int bestCount = 0;
            for (Map.Entry<String, Integer> e : freq.entrySet()) {
                if (e.getValue() > bestCount && !result.contains(e.getKey())) {
                    best = e.getKey();
                    bestCount = e.getValue();
                }
            }
            if (best == null) break;
            result.add(best);
        }
        return result;
    }

    /** Sets the row's data and hides the whole section when there is nothing to show. */
    private void showRow(View section, MangaAdapter adapter, List<Manga> list) {
        adapter.setData(list);
        section.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ================= HERO DOTS =================

    private void buildDots(int count) {
        heroDots.removeAllViews();
        heroDots.setVisibility(count > 1 ? View.VISIBLE : View.GONE);

        for (int i = 0; i < count; i++) {
            View dot = new View(requireContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(6), dp(6));
            lp.setMargins(dp(3), 0, dp(3), 0);
            dot.setLayoutParams(lp);
            heroDots.addView(dot);
        }
        selectDot(heroPager.getCurrentItem());
    }

    private void selectDot(int position) {
        android.transition.TransitionManager.beginDelayedTransition(heroDots);
        for (int i = 0; i < heroDots.getChildCount(); i++) {
            View dot = heroDots.getChildAt(i);
            boolean on = i == position;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) dot.getLayoutParams();
            lp.width = dp(on ? 16 : 6);
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(on ? R.drawable.bg_dot_active : R.drawable.bg_dot_inactive);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // ================= LIFECYCLE =================

    @Override
    public void onResume() {
        super.onResume();
        if (bellBadge != null) bellBadge.set(InboxStore.unreadCount(requireContext()));
        if (resumedOnce && (Freshness.version() != seenVersion
                || System.currentTimeMillis() - lastContinueAt > CONTINUE_STALE_MS)) {
            // something that changes your lists happened, or the rows are a while old
            loadContinueAndRecommended();
        }
        resumedOnce = true;
        handler.removeCallbacks(autoScroll);
        handler.postDelayed(autoScroll, HERO_INTERVAL_MS);
    }

    @Override
    public void onPause() {
        super.onPause();
        handler.removeCallbacks(autoScroll);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        handler.removeCallbacks(autoScroll);
    }
}
