package com.example.manhwanest;

import com.example.manhwanest.ui.sheets.Sheets;
import com.example.manhwanest.ui.sheets.SheetOption;
import com.example.manhwanest.ui.sheets.SheetOptionState;

import com.example.manhwanest.ui.feedback.Feedback;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.example.manhwanest.sources.Chapter;
import com.example.manhwanest.sources.MangaKatanaSource;
import com.example.manhwanest.sources.MangaPillSource;
import com.example.manhwanest.sources.Source;
import com.example.manhwanest.download.MangaDownloadService;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reader with two modes (webtoon RecyclerView / paged ViewPager2), continuous chapters
 * (finished card -> next chapter), tap zones, long-press save/share and live settings.
 *
 * AniList progress is saved ONLY when the last page of a chapter is reached.
 */
public class ReaderActivity extends AppCompatActivity {

    private static final int PRELOAD_AHEAD = 4;

    /**
     * mediaId -> highest chapter the Reader saved this session. Detail reads it on resume so the
     * Continue button updates immediately, even before AniList's own response is back.
     */
    public static final Map<Integer, Integer> PENDING_PROGRESS = new HashMap<>();

    // ---- views ----
    private View rootLayout, topBar, bottomBar;
    private RecyclerView rvReader;
    private ViewPager2 pager;
    private SeekBar pageSlider;
    private TextView chapterTitle, pageIndicator, prevBtn, nextBtn;
    private ProgressBar loadingView;
    private LinearLayoutManager layoutManager;
    private ReaderAdapter adapter;
    private RecyclerView.ItemDecoration gapDecoration;

    // ---- intent data ----
    private ArrayList<Chapter> chapterList;
    private int startIndex;
    private int mediaId = -1;
    private int totalChapters = 0;
    private String sourceName = "MangaPill";
    private String mediaTitle = "";
    private int knownProgress = 0;
    private Source source;

    // ---- reader state ----
    private final List<ReaderItem> items = new ArrayList<>();
    private final Map<Integer, Integer> chapterStart = new HashMap<>();
    private final Map<Integer, Integer> chapterPages = new HashMap<>();
    private final Map<Integer, List<String>> imageCache = new HashMap<>();
    private final Set<Integer> loadingChapters = new HashSet<>();
    private final Set<Integer> finishedChapters = new HashSet<>();
    private final Set<Integer> savingChapters = new HashSet<>();
    private long lastSaveFailMs = 0;
    private long programmaticUntil = 0;   // scrolls caused by buttons/slider must not count as "read"
    private int lastLoadedChapter = -1;
    private int currentChapter = -1;
    private int lastPos = 0;

    private boolean paged = false;
    private boolean rtl = false;
    private boolean fitWidth = false;
    private boolean uiVisible = true;
    private boolean sliderTouching = false;
    private boolean suppressUpdates = false;

    private GestureDetector gestureDetector;

    // thin chapter progress line, visible only while the bars are hidden
    private android.widget.FrameLayout thinTrack;
    private View thinFill;

    // ================= LIFECYCLE =================

    @Override
    @SuppressWarnings("unchecked")
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reader);

        chapterList = (ArrayList<Chapter>) getIntent().getSerializableExtra("chapter_list");
        startIndex = getIntent().getIntExtra("chapter_index", 0);
        mediaId = getIntent().getIntExtra("media_id", -1);
        totalChapters = getIntent().getIntExtra("total_chapters", 0);
        knownProgress = getIntent().getIntExtra("saved_progress", 0);
        String src = getIntent().getStringExtra("source_name");
        if (src != null) sourceName = src;
        mediaTitle = getIntent().getStringExtra("media_title");
        if (mediaTitle == null) mediaTitle = "";

        Integer pending = PENDING_PROGRESS.get(mediaId);
        if (pending != null && pending > knownProgress) knownProgress = pending;

        if (chapterList == null || chapterList.isEmpty()
                || startIndex < 0 || startIndex >= chapterList.size()) {
            Toast.makeText(this, "No chapters to read", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if ("MangaKatana".equals(sourceName)) {
            source = new MangaKatanaSource();
        } else if ("WeebCentral".equals(sourceName) || "MangaRead".equals(sourceName)
                || "Manhwa18".equals(sourceName) || "MangaK".equals(sourceName)) {
            source = new KotlinMangaSourceAdapter(this, sourceName);
        } else {
            source = new MangaPillSource();
        }

        bindViews();
        setupInsets();
        setupGestures();
        setupListeners();

        ReaderPrefs.setActiveSeries(mediaId);     // mode / direction / fit are remembered per series
        paged = ReaderPrefs.isPaged(this);
        rtl = ReaderPrefs.isRtl(this);
        fitWidth = ReaderPrefs.isFitWidth(this);
        rebuildAdapter(-1);
        applyLiveSettings();

        openChapter(startIndex);
    }

    private void bindViews() {
        rootLayout = findViewById(R.id.rootLayout);
        topBar = findViewById(R.id.topBar);
        bottomBar = findViewById(R.id.bottomBar);
        rvReader = findViewById(R.id.readerRecyclerView);
        pager = findViewById(R.id.readerPager);
        pageSlider = findViewById(R.id.pageSlider);
        chapterTitle = findViewById(R.id.chapterTitle);
        pageIndicator = findViewById(R.id.pageIndicator);
        prevBtn = findViewById(R.id.prevChapterBtn);
        nextBtn = findViewById(R.id.nextChapterBtn);
        loadingView = findViewById(R.id.loading);

        layoutManager = new LinearLayoutManager(this);
        rvReader.setLayoutManager(layoutManager);
        rvReader.setItemAnimator(null);
        rvReader.setItemViewCacheSize(4);

        pager.setOffscreenPageLimit(2);
        buildThinProgress();
    }

    // ================= THIN PROGRESS LINE =================

    private void buildThinProgress() {
        thinTrack = new android.widget.FrameLayout(this);
        thinTrack.setBackgroundColor(0x33FFFFFF);
        thinFill = new View(this);
        thinFill.setBackgroundColor(com.example.manhwanest.ui.theme.AppArgb.ORANGE);
        thinFill.setPivotX(0f);
        thinFill.setScaleX(0f);
        thinTrack.addView(thinFill, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ((ViewGroup) rootLayout).addView(thinTrack, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3), android.view.Gravity.BOTTOM));
        thinTrack.setAlpha(0f);
        thinTrack.setVisibility(View.GONE);
    }

    /** @param fraction 0..1 position inside the current chapter */
    private void updateThinProgress(float fraction) {
        if (thinFill == null) return;
        // right-to-left paged reading fills from the right edge
        thinFill.setPivotX(paged && rtl ? thinTrack.getWidth() : 0f);
        thinFill.animate().cancel();
        thinFill.animate().scaleX(Math.max(0.01f, Math.min(1f, fraction))).setDuration(140).start();
    }

    private void showThinProgress(boolean show) {
        if (thinTrack == null) return;
        thinTrack.animate().cancel();
        if (show) {
            thinTrack.setVisibility(View.VISIBLE);
            thinTrack.animate().alpha(1f).setDuration(180);
        } else {
            thinTrack.animate().alpha(0f).setDuration(180)
                    .withEndAction(() -> thinTrack.setVisibility(View.GONE));
        }
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout, (v, insets) -> {
            Insets bars = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars());
            topBar.setPadding(dp(12), bars.top + dp(8), dp(12), dp(24));
            bottomBar.setPadding(dp(16), dp(28), dp(16), bars.bottom + dp(12));
            if (thinTrack != null) {
                // sit on the screen edge when the nav bar is hidden, above it when it is showing
                int navNow = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
                android.widget.FrameLayout.LayoutParams lp =
                        (android.widget.FrameLayout.LayoutParams) thinTrack.getLayoutParams();
                if (lp.bottomMargin != navNow) {
                    lp.bottomMargin = navNow;
                    thinTrack.setLayoutParams(lp);
                }
            }
            return insets;
        });
    }

    private void setupListeners() {
        findViewById(R.id.backBtn).setOnClickListener(v -> finish());
        findViewById(R.id.menuBtn).setOnClickListener(v ->
                ReaderSettingsSheet.show(this, this::onSettingsChanged));
        findViewById(R.id.chapterListBtn).setOnClickListener(v -> showChapterList());
        chapterTitle.setOnClickListener(v -> showChapterList());

        prevBtn.setOnClickListener(v -> goToChapter(currentChapter - 1));
        nextBtn.setOnClickListener(v -> goToChapter(currentChapter + 1));

        pageSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                Integer start = chapterStart.get(currentChapter);
                if (start != null) scrollTo(start + progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) { sliderTouching = true; }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) { sliderTouching = false; }
        });

        // webtoon: position follows scrolling
        rvReader.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@androidx.annotation.NonNull RecyclerView recyclerView, int dx, int dy) {
                if (paged || suppressUpdates) return;
                updateFromPosition(middlePosition());
                checkFinishedWebtoon();
            }
        });

        // paged: position follows the page
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                if (!paged || suppressUpdates) return;
                updateFromPosition(position);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        applySystemBars();
    }

    @Override
    protected void onDestroy() {
        ReaderPrefs.clearActiveSeries(mediaId);
        com.example.manhwanest.data.Freshness.bump();      // reading progress changed
        super.onDestroy();
    }

    // ================= LOADING CHAPTERS =================

    private interface UrlsReady {
        void onUrls(List<String> urls);
    }

    private interface Failed {
        void onFail();
    }

    /** Fresh start at one chapter (initial open, or jumping to a chapter that isn't loaded). */
    private void openChapter(int index) {
        if (index < 0 || index >= chapterList.size()) return;

        items.clear();
        chapterStart.clear();
        chapterPages.clear();
        lastLoadedChapter = -1;
        currentChapter = -1;
        adapter.notifyDataSetChanged();

        loadingView.setVisibility(View.VISIBLE);
        fetchImages(index, urls -> {
            loadingView.setVisibility(View.GONE);
            appendChapter(index, urls);
            int target = chapterStart.get(index) + restoredPage(index, urls.size());
            scrollToWithoutNoise(target);
        }, () -> {
            loadingView.setVisibility(View.GONE);
            Feedback.error(this, "Couldn't load this chapter", "Retry", () -> openChapter(index));
        });
    }

    private void fetchImages(int index, UrlsReady ok, Failed fail) {
        List<String> cached = imageCache.get(index);
        if (cached != null) {
            ok.onUrls(cached);
            return;
        }
        Chapter chapter = chapterList.get(index);
        List<String> offlinePages = MangaDownloadService.localPageUris(
                this, mediaTitle, chapter.getNumber());
        if (!offlinePages.isEmpty()) {
            imageCache.put(index, offlinePages);
            ok.onUrls(offlinePages);
            return;
        }
        source.getImages(chapter.getId(), new Source.ImageCallback() {
            @Override
            public void onSuccess(List<String> images) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (images == null || images.isEmpty()) {
                        fail.onFail();
                        return;
                    }
                    imageCache.put(index, images);
                    ok.onUrls(images);
                });
            }

            @Override
            public void onError(String error) {
                runOnUiThread(fail::onFail);
            }
        });
    }

    /** Adds a chapter's pages and a "finished / continue" card after them. */
    private void appendChapter(int index, List<String> urls) {
        if (chapterStart.containsKey(index)) return;

        int start = items.size();
        chapterStart.put(index, start);
        chapterPages.put(index, urls.size());

        for (int p = 0; p < urls.size(); p++) items.add(ReaderItem.page(index, p, urls.get(p)));

        String finished = "Chapter " + chapterList.get(index).getNumber() + " finished";
        String next = index + 1 < chapterList.size()
                ? "Continue : Chapter " + chapterList.get(index + 1).getNumber()
                : null;
        items.add(ReaderItem.transition(index, finished, next));

        lastLoadedChapter = index;
        if (start == 0) adapter.notifyDataSetChanged();
        else adapter.notifyItemRangeInserted(start, urls.size() + 1);
    }

    /** Called when the reader enters a chapter: get the next one ready. */
    private void ensureNextChapter(int next) {
        if (next >= chapterList.size()) return;
        if (chapterStart.containsKey(next)) return;
        if (loadingChapters.contains(next)) return;

        loadingChapters.add(next);
        fetchImages(next, urls -> {
            loadingChapters.remove(next);
            preloadUrls(urls, 5); // first pages are cached before the reader gets there
            if (ReaderPrefs.autoContinue(this) && lastLoadedChapter == next - 1) {
                appendChapter(next, urls);
            }
        }, () -> loadingChapters.remove(next));
    }

    /** "Continue : Chapter N" card tapped. */
    private void onContinueClicked(ReaderItem transition) {
        int next = transition.chapterIndex + 1;
        if (next >= chapterList.size()) return;

        Integer start = chapterStart.get(next);
        if (start != null) {
            scrollTo(start);
            return;
        }
        loadingView.setVisibility(View.VISIBLE);
        fetchImages(next, urls -> {
            loadingView.setVisibility(View.GONE);
            if (lastLoadedChapter == next - 1) appendChapter(next, urls);
            Integer s = chapterStart.get(next);
            if (s != null) scrollTo(s);
        }, () -> {
            loadingView.setVisibility(View.GONE);
            Feedback.error(this, "Couldn't load the next chapter", "Retry", () -> onContinueClicked(transition));
        });
    }

    // ================= NAVIGATION =================

    private void goToChapter(int index) {
        if (index < 0) {
            Feedback.info(this, "This is the first chapter");
            return;
        }
        if (index >= chapterList.size()) {
            Feedback.info(this, "No more chapters");
            return;
        }
        Integer start = chapterStart.get(index);
        if (start != null) {
            scrollTo(start);
        } else {
            openChapter(index);
        }
    }

    private void showChapterList() {
        java.util.List<SheetOption> options = new java.util.ArrayList<>();
        for (int i = 0; i < chapterList.size(); i++) {
            String number = chapterList.get(i).getNumber();
            int n = parseNumber(number, -1);
            SheetOptionState state = SheetOptionState.NORMAL;
            String badge = null;
            if (i == currentChapter) {
                state = SheetOptionState.CURRENT;
                badge = "Reading";
            } else if (knownProgress > 0 && n > 0 && n <= knownProgress) {
                state = SheetOptionState.DIM;      // already read
            }
            options.add(new SheetOption("Chapter " + number, null, state, badge));
        }
        Sheets.pick(this, "Chapters", options, Math.max(0, currentChapter), this::goToChapter);
    }

    private void scrollTo(int position) {
        if (position < 0 || position >= items.size()) return;
        programmaticUntil = SystemClock.uptimeMillis() + 800;
        if (paged) {
            pager.setCurrentItem(position, false);
        } else {
            layoutManager.scrollToPositionWithOffset(position, 0);
        }
        rootLayout.post(() -> updateFromPosition(position));
    }

    /** Restoring a position must not be overwritten by the intermediate callbacks. */
    private void scrollToWithoutNoise(int position) {
        programmaticUntil = SystemClock.uptimeMillis() + 800;
        suppressUpdates = true;
        if (paged) {
            pager.post(() -> {
                pager.setCurrentItem(position, false);
                pager.post(() -> {
                    suppressUpdates = false;
                    updateFromPosition(position);
                });
            });
        } else {
            layoutManager.scrollToPositionWithOffset(position, 0);
            rvReader.post(() -> {
                suppressUpdates = false;
                updateFromPosition(position);
            });
        }
    }

    // ================= POSITION / PROGRESS =================

    private int middlePosition() {
        View child = rvReader.findChildViewUnder(rvReader.getWidth() / 2f, rvReader.getHeight() / 2f);
        if (child != null) {
            int p = rvReader.getChildAdapterPosition(child);
            if (p != RecyclerView.NO_POSITION) return p;
        }
        return layoutManager.findFirstVisibleItemPosition();
    }

    private void updateFromPosition(int pos) {
        if (pos < 0 || pos >= items.size()) return;
        lastPos = pos;

        ReaderItem it = items.get(pos);
        int ch = it.chapterIndex;
        Integer total = chapterPages.get(ch);
        if (total == null) return;

        if (ch != currentChapter) {
            int previous = currentChapter;
            currentChapter = ch;
            chapterTitle.setText("Chapter " + chapterList.get(ch).getNumber());

            // scrolled/swiped on into the next chapter -> the previous one was finished
            if (previous >= 0 && ch == previous + 1 && SystemClock.uptimeMillis() > programmaticUntil) {
                markChapterFinished(previous);
            }
            if (ch == lastLoadedChapter) ensureNextChapter(ch + 1);
        }

        int pageNum = it.type == ReaderItem.PAGE ? it.page : total - 1;
        pageIndicator.setText((pageNum + 1) + " / " + total);
        updateThinProgress(total > 1 ? pageNum / (float) (total - 1) : 1f);
        if (!sliderTouching) {
            pageSlider.setMax(Math.max(0, total - 1));
            pageSlider.setProgress(pageNum);
        }

        if (it.type == ReaderItem.PAGE) saveReadingPage(ch, pageNum);

        // paged: seeing the last page (or the finished card) = chapter finished
        if (paged && (it.type == ReaderItem.TRANSITION || it.page == total - 1)) {
            markChapterFinished(ch);
        }

        preloadAhead(pos);
    }

    /** Webtoon: the chapter counts as finished once its last page is scrolled into full view. */
    private void checkFinishedWebtoon() {
        int last = layoutManager.findLastVisibleItemPosition();
        if (last < 0 || last >= items.size()) return;

        ReaderItem it = items.get(last);
        if (it.type == ReaderItem.TRANSITION) {
            markChapterFinished(it.chapterIndex);
            return;
        }
        Integer total = chapterPages.get(it.chapterIndex);
        if (total != null && it.page == total - 1) {
            View v = layoutManager.findViewByPosition(last);
            if (v != null && v.getBottom() <= rvReader.getHeight() + dp(32)) {
                markChapterFinished(it.chapterIndex);
            }
        }
    }

    private void saveReadingPage(int chapterIdx, int page) {
        String id = chapterList.get(chapterIdx).getId();
        getSharedPreferences("reader_progress", MODE_PRIVATE).edit().putInt(id, page).apply();
    }

    /** Saved page of a chapter; a chapter that was already finished restarts from page 1. */
    private int restoredPage(int chapterIdx, int pageCount) {
        int saved = getSharedPreferences("reader_progress", MODE_PRIVATE)
                .getInt(chapterList.get(chapterIdx).getId(), 0);
        return (saved >= pageCount - 1) ? 0 : Math.max(0, saved);
    }

    /**
     * The ONLY place AniList progress is written: the last page of a chapter was reached
     * (or the reader scrolled on into the next chapter).
     */
    private void markChapterFinished(final int chapterIdx) {
        if (finishedChapters.contains(chapterIdx)) return;
        if (mediaId == -1) return;

        final String token = com.example.manhwanest.TokenStore.get(ReaderActivity.this);
        if (token == null) return; // not logged in: nothing to sync

        int n = parseNumber(chapterList.get(chapterIdx).getNumber(), chapterIdx + 1);
        if (totalChapters > 0 && n > totalChapters) n = totalChapters;
        final int number = n;

        // already at or past this chapter (e.g. re-reading): nothing to update, never go backwards
        if (number <= knownProgress) {
            finishedChapters.add(chapterIdx);
            return;
        }
        if (savingChapters.contains(chapterIdx)) return; // request already in flight
        if (SystemClock.uptimeMillis() - lastSaveFailMs < 4000) return; // brief pause after a failure

        savingChapters.add(chapterIdx);
        final int previousKnown = knownProgress;

        // show the new progress in the app right away; undone below if AniList rejects it
        knownProgress = number;
        PENDING_PROGRESS.put(mediaId, number);

        final Context app = getApplicationContext();
        // AniList only has a total for finished series, so reaching it completes the title
        final String status = totalChapters > 0 && number >= totalChapters ? "COMPLETED" : "CURRENT";
        AniListApi.saveToList(app, token, mediaId, number, status, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                savingChapters.remove(chapterIdx);
                finishedChapters.add(chapterIdx);
                Feedback.success(ReaderActivity.this, "Progress saved \u00B7 Chapter " + number);
            }

            @Override
            public void onError(String error) {
                savingChapters.remove(chapterIdx);
                lastSaveFailMs = SystemClock.uptimeMillis();
                knownProgress = previousKnown;
                Integer shown = PENDING_PROGRESS.get(mediaId);
                if (shown != null && shown == number) PENDING_PROGRESS.remove(mediaId);
                Feedback.error(ReaderActivity.this, "Couldn't save progress. Will retry.");
            }
        });
    }

    private int parseNumber(String val, int fallback) {
        try {
            String cleaned = com.example.manhwanest.ChapterNumber.clean(val);
            if (cleaned.isEmpty()) return fallback;
            return (int) Float.parseFloat(cleaned);
        } catch (Exception e) {
            return fallback;
        }
    }

    // ================= PRELOADING =================

    private void preloadAhead(int pos) {
        for (int i = 1; i <= PRELOAD_AHEAD; i++) {
            int idx = pos + i;
            if (idx >= items.size()) return;
            ReaderItem it = items.get(idx);
            if (it.type == ReaderItem.PAGE) {
                Glide.with(this).load(ReaderAdapter.glideUrl(it.url, sourceName)).preload();
            }
        }
    }

    private void preloadUrls(List<String> urls, int count) {
        for (int i = 0; i < Math.min(count, urls.size()); i++) {
            Glide.with(this).load(ReaderAdapter.glideUrl(urls.get(i), sourceName)).preload();
        }
    }

    // ================= SETTINGS =================

    private void onSettingsChanged() {
        boolean newPaged = ReaderPrefs.isPaged(this);
        boolean newRtl = ReaderPrefs.isRtl(this);
        boolean newFit = ReaderPrefs.isFitWidth(this);

        boolean rebuild = newPaged != paged || newRtl != rtl || newFit != fitWidth;
        if (newPaged != paged && mediaId > 0) {
            Feedback.info(this, (newPaged ? "Paged" : "Webtoon") + " mode \u00B7 remembered for this series");
        }
        int keep = lastPos;
        paged = newPaged;
        rtl = newRtl;
        fitWidth = newFit;

        if (rebuild) {
            rebuildAdapter(items.isEmpty() ? -1 : keep);
        }
        applyLiveSettings();
    }

    /** Builds the adapter for the current mode and shows the matching view. */
    private void rebuildAdapter(int keepPosition) {
        adapter = new ReaderAdapter(items, paged, fitWidth, sourceName, this::onContinueClicked);

        if (paged) {
            rvReader.setAdapter(null);
            rvReader.setVisibility(View.GONE);
            pager.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            pager.setAdapter(adapter);
            pager.setVisibility(View.VISIBLE);
            pageSlider.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        } else {
            pager.setAdapter(null);
            pager.setVisibility(View.GONE);
            rvReader.setAdapter(adapter);
            rvReader.setVisibility(View.VISIBLE);
            pageSlider.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        }

        if (keepPosition >= 0 && keepPosition < items.size()) scrollToWithoutNoise(keepPosition);
    }

    /** Settings that don't need a new adapter. */
    private void applyLiveSettings() {
        // keep screen on
        if (ReaderPrefs.keepScreenOn(this)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        // brightness
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = ReaderPrefs.customBrightness(this)
                ? Math.max(0.05f, ReaderPrefs.brightness(this))
                : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);

        // gap between pages (webtoon)
        if (gapDecoration != null) rvReader.removeItemDecoration(gapDecoration);
        final int gap = dp(ReaderPrefs.gapDp(this));
        gapDecoration = new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@androidx.annotation.NonNull Rect outRect,
                                       @androidx.annotation.NonNull View view,
                                       @androidx.annotation.NonNull RecyclerView parent,
                                       @androidx.annotation.NonNull RecyclerView.State state) {
                outRect.bottom = gap;
            }
        };
        rvReader.addItemDecoration(gapDecoration);

        applySystemBars();
    }

    // ================= UI VISIBILITY =================

    private void applySystemBars() {
        WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (ReaderPrefs.fullscreen(this) && !uiVisible) {
            controller.hide(WindowInsetsCompat.Type.systemBars());
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars());
        }
    }

    private void setUiVisible(boolean visible) {
        uiVisible = visible;
        animateBar(topBar, visible, -topBar.getHeight());
        animateBar(bottomBar, visible, bottomBar.getHeight());
        showThinProgress(!visible);
        applySystemBars();
    }

    private void animateBar(View v, boolean show, float hiddenTranslation) {
        v.animate().cancel();
        if (show) {
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).translationY(0f).setDuration(180);
        } else {
            v.animate().alpha(0f).translationY(hiddenTranslation).setDuration(180)
                    .withEndAction(() -> v.setVisibility(View.GONE));
        }
    }

    // ================= TOUCH: TAP ZONES + LONG PRESS =================

    private void setupGestures() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                handleTap(e.getX(), e.getY());
                return false;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                handleLongPress(e.getX(), e.getY());
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        gestureDetector.onTouchEvent(ev); // observe only; the pages still get every event
        return super.dispatchTouchEvent(ev);
    }

    private boolean overBars(float x, float y) {
        if (!uiVisible) return false;
        return y <= topBar.getBottom() || y >= bottomBar.getTop();
    }

    private void handleTap(float x, float y) {
        if (overBars(x, y)) return;

        if (!ReaderPrefs.tapZones(this)) {
            setUiVisible(!uiVisible);
            return;
        }

        float w = rootLayout.getWidth();
        float h = rootLayout.getHeight();

        if (paged) {
            boolean left = x < w * 0.3f;
            boolean right = x > w * 0.7f;
            if (left) stepPage(rtl ? +1 : -1);
            else if (right) stepPage(rtl ? -1 : +1);
            else setUiVisible(!uiVisible);
        } else {
            if (y < h * 0.28f) stepPage(-1);
            else if (y > h * 0.72f) stepPage(+1);
            else setUiVisible(!uiVisible);
        }
    }

    /** direction: +1 = forward, -1 = back. Pages in paged mode, a screenful in webtoon mode. */
    private void stepPage(int direction) {
        if (paged) {
            int target = pager.getCurrentItem() + direction;
            if (target >= 0 && target < items.size()) pager.setCurrentItem(target, true);
        } else {
            rvReader.smoothScrollBy(0, Math.round(direction * rvReader.getHeight() * 0.85f));
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (ReaderPrefs.volumeKeys(this)
                && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            stepPage(keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? +1 : -1);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (ReaderPrefs.volumeKeys(this)
                && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    // ================= LONG PRESS: SAVE / SHARE =================

    private void handleLongPress(float x, float y) {
        if (overBars(x, y)) return;

        ReaderItem target = null;
        if (paged) {
            int p = pager.getCurrentItem();
            if (p >= 0 && p < items.size()) target = items.get(p);
        } else {
            View child = rvReader.findChildViewUnder(x, y);
            if (child != null) {
                int p = rvReader.getChildAdapterPosition(child);
                if (p != RecyclerView.NO_POSITION && p < items.size()) target = items.get(p);
            }
        }
        if (target == null || target.type != ReaderItem.PAGE) return;

        final ReaderItem page = target;
        Sheets.pick(this, "Page " + (page.page + 1),
                Sheets.labels(new String[]{"Save to gallery", "Share"}), -1,
                which -> exportPage(page, which == 1));
    }

    private void exportPage(ReaderItem page, boolean share) {
        Feedback.info(this, share ? "Preparing..." : "Saving...");
        final Context app = getApplicationContext();
        final String url = page.url;
        final String src = sourceName;

        new Thread(() -> {
            try {
                File cached = Glide.with(app).asFile().load(ReaderAdapter.glideUrl(url, src)).submit().get();

                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(cached.getAbsolutePath(), o);
                final String mime = o.outMimeType != null ? o.outMimeType : "image/jpeg";
                String ext = mime.contains("png") ? "png" : mime.contains("webp") ? "webp" : "jpg";
                final String name = "MangaNest_" + System.currentTimeMillis() + "." + ext;

                if (share) {
                    File dir = new File(app.getCacheDir(), "shared");
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                    File out = new File(dir, name);
                    copy(cached, out);
                    final Uri uri = FileProvider.getUriForFile(app, getPackageName() + ".fileprovider", out);
                    runOnUiThread(() -> {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType(mime);
                        i.putExtra(Intent.EXTRA_STREAM, uri);
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(i, "Share page"));
                    });
                } else {
                    saveToGallery(app, cached, name, mime);
                }
            } catch (Exception e) {
                runOnUiThread(() -> Feedback.error(ReaderActivity.this, "Couldn't " + (share ? "share" : "save") + " this page"));
            }
        }).start();
    }

    private void saveToGallery(Context app, File src, String name, String mime) throws IOException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            runOnUiThread(() -> Feedback.info(ReaderActivity.this, "Saving needs Android 10 or newer. Use Share instead."));
            return;
        }

        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Images.Media.MIME_TYPE, mime);
        values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MangaNest");
        values.put(MediaStore.Images.Media.IS_PENDING, 1);

        ContentResolver resolver = app.getContentResolver();
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Could not create the file");

        try (OutputStream out = resolver.openOutputStream(uri); InputStream in = new FileInputStream(src)) {
            if (out == null) throw new IOException("Could not open the file");
            copy(in, out);
        }

        values.clear();
        values.put(MediaStore.Images.Media.IS_PENDING, 0);
        resolver.update(uri, values, null, null);

        runOnUiThread(() -> Feedback.success(ReaderActivity.this, "Saved to Pictures/MangaNest"));
    }

    private void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            copy(in, out);
        }
    }

    private void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    // ================= HELPERS =================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onPause() {
        super.onPause();
        com.example.manhwanest.history.HistoryStore.recordManga(this, mediaId, mediaTitle, sourceName,
                chapterList, currentChapter, totalChapters, knownProgress);
    }
}
