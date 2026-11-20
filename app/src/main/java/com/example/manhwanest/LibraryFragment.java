package com.example.manhwanest;

import com.example.manhwanest.ui.feedback.Feedback;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Your AniList lists: counts, Continue Reading/Watching, Want to Read/Watch. */
public class LibraryFragment extends Fragment {

    private static final int TAB_ALL = 0, TAB_MANGA = 1, TAB_ANIME = 2;
    private static final int MAX_CONTINUE_CARDS = 5;

    private static final String[] SORT_LABELS = {"Recently updated", "Title A-Z", "Highest score"};
    private static final String[] SORT_VALUES = {"UPDATED_TIME_DESC", "MEDIA_TITLE_ROMAJI", "SCORE_DESC"};

    private final TextView[] tabs = new TextView[3];
    private TextView statManga, statAnime;
    private View statsRow, loginPrompt, emptyText;
    private View secReading, secWatching, secWantRead, secWantWatch;

    private LibraryCardAdapter readingAdapter, watchingAdapter;
    private MangaAdapter wantReadAdapter, wantWatchAdapter;

    private int tab = TAB_ALL;
    private int sortIndex = 0;
    private boolean loggedIn = false;

    private List<Manga> reading = new ArrayList<>(), watching = new ArrayList<>();
    private List<Manga> wantRead = new ArrayList<>(), wantWatch = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_library, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);

        v.findViewById(R.id.btnLibSearch).setOnClickListener(x ->
                startActivity(new Intent(requireContext(), SearchActivity.class)));
        v.findViewById(R.id.btnLibSort).setOnClickListener(x -> showSortDialog());
        v.findViewById(R.id.libLoginButton).setOnClickListener(x ->
                startActivity(new Intent(requireContext(), LoginActivity.class)));

        tabs[TAB_ALL] = v.findViewById(R.id.libTabAll);
        tabs[TAB_MANGA] = v.findViewById(R.id.libTabManga);
        tabs[TAB_ANIME] = v.findViewById(R.id.libTabAnime);
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i].setOnClickListener(x -> selectTab(index));
        }
        styleTabs();

        statManga = v.findViewById(R.id.statManga);
        statAnime = v.findViewById(R.id.statAnime);
        statsRow = v.findViewById(R.id.libStatsRow);
        loginPrompt = v.findViewById(R.id.libLoginPrompt);
        emptyText = v.findViewById(R.id.libEmpty);

        secReading = v.findViewById(R.id.secReading);
        secWatching = v.findViewById(R.id.secWatching);
        secWantRead = v.findViewById(R.id.secWantRead);
        secWantWatch = v.findViewById(R.id.secWantWatch);

        LibraryCardAdapter.Listener cardListener = new LibraryCardAdapter.Listener() {
            @Override
            public void onOpen(Manga manga) { openDetails(manga); }

            @Override
            public void onMenu(View anchor, Manga manga) { showCardMenu(anchor, manga); }
        };
        readingAdapter = new LibraryCardAdapter(false, cardListener);
        watchingAdapter = new LibraryCardAdapter(true, cardListener);
        wantReadAdapter = new MangaAdapter(MangaAdapter.TYPE_HOME);
        wantWatchAdapter = new MangaAdapter(MangaAdapter.TYPE_HOME);

        setupVertical(v, R.id.headerReading, R.id.rvReading, "Continue Reading", readingAdapter,
                () -> UserListActivity.open(requireContext(), MediaParser.MANGA, "CURRENT"));
        setupVertical(v, R.id.headerWatching, R.id.rvWatching, "Continue Watching", watchingAdapter,
                () -> UserListActivity.open(requireContext(), MediaParser.ANIME, "CURRENT"));
        setupHorizontal(v, R.id.headerWantRead, R.id.rvWantRead, "Want to Read", wantReadAdapter,
                () -> UserListActivity.open(requireContext(), MediaParser.MANGA, "PLANNING"));
        setupHorizontal(v, R.id.headerWantWatch, R.id.rvWantWatch, "Want to Watch", wantWatchAdapter,
                () -> UserListActivity.open(requireContext(), MediaParser.ANIME, "PLANNING"));
    }

    private void setupHeader(View root, int headerId, String title, Runnable onSeeAll) {
        View header = root.findViewById(headerId);
        ((TextView) header.findViewById(R.id.sectionTitle)).setText(title);
        header.findViewById(R.id.sectionAction).setOnClickListener(x -> onSeeAll.run());
    }

    private void setupVertical(View root, int headerId, int rvId, String title, RecyclerView.Adapter<?> adapter, Runnable onSeeAll) {
        setupHeader(root, headerId, title, onSeeAll);
        RecyclerView rv = root.findViewById(rvId);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);
    }

    private void setupHorizontal(View root, int headerId, int rvId, String title, RecyclerView.Adapter<?> adapter, Runnable onSeeAll) {
        setupHeader(root, headerId, title, onSeeAll);
        RecyclerView rv = root.findViewById(rvId);
        rv.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        rv.setAdapter(adapter);
    }

    // ================= LIFECYCLE (refresh whenever the tab is shown) =================

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) refresh();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && statManga != null) refresh();
    }

    // ================= DATA =================

    private void refresh() {
        Context ctx = requireContext().getApplicationContext();
        String token = ctx.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null);
        loggedIn = token != null;
        if (!loggedIn) {
            applyVisibility();
            return;
        }

        loadCount(ctx, MediaParser.MANGA, statManga);
        loadCount(ctx, MediaParser.ANIME, statAnime);

        String sort = SORT_VALUES[sortIndex];
        loadList(ctx, MediaParser.MANGA, "CURRENT", sort, true, list -> {
            reading = list.size() > MAX_CONTINUE_CARDS ? new ArrayList<>(list.subList(0, MAX_CONTINUE_CARDS)) : list;
            readingAdapter.setData(reading);
        });
        loadList(ctx, MediaParser.ANIME, "CURRENT", sort, true, list -> {
            watching = list.size() > MAX_CONTINUE_CARDS ? new ArrayList<>(list.subList(0, MAX_CONTINUE_CARDS)) : list;
            watchingAdapter.setData(watching);
        });
        loadList(ctx, MediaParser.MANGA, "PLANNING", sort, false, list -> {
            wantRead = list;
            wantReadAdapter.setData(wantRead);
        });
        loadList(ctx, MediaParser.ANIME, "PLANNING", sort, false, list -> {
            wantWatch = list;
            wantWatchAdapter.setData(wantWatch);
        });
        applyVisibility();
    }

    private interface ListReady {
        void onList(List<Manga> list);
    }

    private void loadList(Context ctx, String type, String status, String sort, boolean withProgress, ListReady done) {
        AniListApi.fetchUserList(ctx, type, status, sort, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                if (!isAdded()) return;
                done.onList(MediaParser.parseListCollection(response, type, withProgress));
                applyVisibility();
            }

            @Override
            public void onError(String error) { }
        });
    }

    private void loadCount(Context ctx, String type, TextView target) {
        AniListApi.fetchListCount(ctx, type, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                if (!isAdded()) return;
                try {
                    JSONArray lists = response.getJSONObject("data")
                            .getJSONObject("MediaListCollection").getJSONArray("lists");
                    int total = 0;
                    for (int i = 0; i < lists.length(); i++) {
                        JSONObject l = lists.getJSONObject(i);
                        // custom lists repeat entries already in the status lists
                        if (!l.optBoolean("isCustomList", false)) {
                            total += l.getJSONArray("entries").length();
                        }
                    }
                    target.setText(String.valueOf(total));
                } catch (Exception ignored) { }
            }

            @Override
            public void onError(String error) { }
        });
    }

    // ================= TABS / VISIBILITY =================

    private void selectTab(int index) {
        tab = index;
        styleTabs();
        applyVisibility();
    }

    private void styleTabs() {
        for (int i = 0; i < tabs.length; i++) UiChips.style(tabs[i], i == tab);
    }

    private void applyVisibility() {
        if (secReading == null) return;
        boolean showManga = tab == TAB_ALL || tab == TAB_MANGA;
        boolean showAnime = tab == TAB_ALL || tab == TAB_ANIME;

        loginPrompt.setVisibility(loggedIn ? View.GONE : View.VISIBLE);
        statsRow.setVisibility(loggedIn ? View.VISIBLE : View.GONE);

        boolean r = loggedIn && showManga && !reading.isEmpty();
        boolean w = loggedIn && showAnime && !watching.isEmpty();
        boolean wr = loggedIn && showManga && !wantRead.isEmpty();
        boolean ww = loggedIn && showAnime && !wantWatch.isEmpty();

        secReading.setVisibility(r ? View.VISIBLE : View.GONE);
        secWatching.setVisibility(w ? View.VISIBLE : View.GONE);
        secWantRead.setVisibility(wr ? View.VISIBLE : View.GONE);
        secWantWatch.setVisibility(ww ? View.VISIBLE : View.GONE);
        emptyText.setVisibility(loggedIn && !(r || w || wr || ww) ? View.VISIBLE : View.GONE);
    }

    // ================= SORT =================

    private void showSortDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Sort lists by")
                .setSingleChoiceItems(SORT_LABELS, sortIndex, (d, which) -> {
                    sortIndex = which;
                    d.dismiss();
                    refresh();
                })
                .show();
    }

    // ================= CARD ACTIONS =================

    private void openDetails(Manga m) {
        Intent i = new Intent(requireContext(), DetailActivity.class);
        i.putExtra("id", m.getId());
        i.putExtra("type", m.getType());
        startActivity(i);
    }

    private void showCardMenu(View anchor, Manga m) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, "Edit entry");
        menu.getMenu().add(0, 2, 1, "View details");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) editEntry(m);
            else openDetails(m);
            return true;
        });
        menu.show();
    }

    /** Same list editor sheet as the Detail screen, in Reading/Watching wording. */
    private void editEntry(Manga m) {
        final boolean anime = MediaParser.ANIME.equals(m.getType());

        ListEditorBottomSheet sheet = new ListEditorBottomSheet();
        Bundle args = new Bundle();
        args.putString("status", ListStatus.toUi("CURRENT", anime));
        args.putInt("progress", Math.max(0, m.getProgress()));
        args.putInt("score", 0);
        args.putString("type", m.getType());
        sheet.setArguments(args);

        sheet.setOnSaveListener((status, progress, score) -> {
            int p;
            try { p = Integer.parseInt(progress); } catch (Exception e) { p = 0; }
            if (m.getTotal() > 0 && p > m.getTotal()) p = m.getTotal();

            Context ctx = requireContext().getApplicationContext();
            String token = ctx.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null);
            if (token == null) return;

            saveListEntry(ctx, token, m.getId(), p, ListStatus.toApi(status));
        });

        sheet.show(getChildFragmentManager(), "ListEditor");
    }

    /** Saves one list entry to AniList; failure offers a Retry that repeats the same save. */
    private void saveListEntry(Context ctx, String token, int mediaId, int progress, String apiStatus) {
        AniListApi.saveToList(ctx, token, mediaId, progress, apiStatus,
                new AniListApi.ApiCallback() {
                    @Override
                    public void onSuccess(JSONObject response) {
                        Feedback.success(isAdded() ? requireActivity() : ctx, "Saved");
                        if (isAdded()) refresh();
                    }

                    @Override
                    public void onError(String error) {
                        Feedback.error(isAdded() ? requireActivity() : ctx, "Couldn't save your changes",
                                "Retry", () -> {
                                    if (isAdded()) saveListEntry(ctx, token, mediaId, progress, apiStatus);
                                });
                    }
                });
    }
}
