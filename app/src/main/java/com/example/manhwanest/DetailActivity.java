package com.example.manhwanest;

import com.example.manhwanest.ui.sheets.Sheets;

import com.example.manhwanest.ui.feedback.Feedback;
import com.example.manhwanest.ui.state.ErrorMessages;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Build;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.example.manhwanest.sources.Chapter;
import com.example.manhwanest.download.DownloadStorage;
import com.example.manhwanest.data.Freshness;
import com.example.manhwanest.ui.editor.ListEntryEditor;
import com.example.manhwanest.ui.sources.SourceHealth;
import com.example.manhwanest.ui.detail.DetailChrome;
import com.example.manhwanest.download.DownloadTracker;
import com.example.manhwanest.download.MangaDownloadService;
import com.example.manhwanest.ui.chapters.ChapterListCallbacks;
import com.example.manhwanest.ui.chapters.ChapterListHost;
import com.example.manhwanest.sources.MangaKatanaSource;
import com.example.manhwanest.sources.MangaPillSource;
import com.example.manhwanest.sources.Source;
import com.example.manhwanest.scrapers.ParserNetwork;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class DetailActivity extends AppCompatActivity {

    // header
    ImageView bannerImage, coverImage;
    private String downloadCoverUrl = "";
    TextView titleText, statusText, progressText;
    Button listEditorButton;
    ProgressBar detailProgress;

    // bottom tab bar
    View infoTab, readTab, infoIndicator, readIndicator;
    ImageView infoIcon, readIcon;
    TextView infoLabel, readLabel;

    // tab contents
    LinearLayout infoLayout, readLayout;
    DetailInfoBinder info;
    private AnimeEpisodeController animeEpisodeController;
    private static final int REQUEST_POST_NOTIFICATIONS = 8402;
    private Chapter pendingNotificationChapter;
    private TextView pendingNotificationButton;
    private java.util.List<Chapter> pendingBulk;
    private ChapterListHost chapterHost;
    private OnBackPressedCallback selectionBack;
    private boolean downloadsReceiverRegistered = false;

    private final BroadcastReceiver downloadsChangedReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            refreshDownloadViews();
        }
    };

    // read tab
    LinearLayout chapterTools, rangeContainer, chaptersList;
    GridLayout chaptersGrid;
    View continueButton, sourceSelector, wrongTitleLink, btnSourceSettings;
    private DetailChrome detailChrome;
    TextView selectedText, sourceName, continueText, chaptersHeaderText, noSourceText;
    ImageView continueImage, btnViewGrid, btnViewList;
    ProgressBar continueProgress, chapterLoader;
    View loaderOverlay;

    int mediaId = -1;
    String selectedSource = "MangaPill";
    int totalChapters = 0;
    String currentTitle = "";   // AniList title (also shown in the header)
    String searchTitle = "";    // what the scrapers search for ("Wrong Title?" can change it)
    String currentStatus = "Add to List";

    String mediaType = "MANGA";   // "MANGA" or "ANIME" (from the intent)
    boolean anime = false;

    int currentStart = 1;         // first chapter index (1-based) of the visible range
    int rangeSize = 50;
    List<Chapter> cachedChapters = null;

    int savedProgress = 0;
    int savedScore = 0;
    String savedStatus = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);

        // banner draws under the status bar; keep the back button and bottom bar clear of system bars
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.detailRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            View back = findViewById(R.id.btnDetailBack);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) back.getLayoutParams();
            lp.topMargin = bars.top + Math.round(8 * getResources().getDisplayMetrics().density);
            back.setLayoutParams(lp);
            findViewById(R.id.detailBottomBar).setPadding(0, 0, 0, bars.bottom);
            return insets;
        });

        mediaType = "ANIME".equals(getIntent().getStringExtra("type")) ? "ANIME" : "MANGA";
        anime = "ANIME".equals(mediaType);
        selectedSource = Settings.getDefaultSource(this);

        bindViews();
        startPosterTransition();
        // banner parallax; an observer leaves existing scroll listeners alone
        bannerImage.getViewTreeObserver().addOnScrollChangedListener(() -> {
            android.view.ViewParent v = bannerImage.getParent();
            while (v != null && !(v instanceof androidx.core.widget.NestedScrollView)) v = v.getParent();
            if (v == null) return;
            int y = ((android.view.View) v).getScrollY();
            bannerImage.setTranslationY(y * 0.4f);
            dockTitle();
        });
        applyMediaTypeLabels();
        setupClickListeners();
        updateViewToggle();
        if (!anime) setupChapterHost();

        // parallax banner and collapsing title bar
        detailChrome = new DetailChrome(this,
                (androidx.core.widget.NestedScrollView) findViewById(R.id.detailScroll),
                bannerImage, titleText);

        mediaId = getIntent().getIntExtra("id", -1);

        // Shared scraper HTTP client; initialization is idempotent.
        ParserNetwork.INSTANCE.initialize(getApplicationContext());
        if (anime) {
            animeEpisodeController = new AnimeEpisodeController(
                    this, chaptersList, rangeContainer, sourceName, selectedText, chaptersHeaderText,
                    continueText, continueButton, chapterLoader, loaderOverlay, wrongTitleLink,
                    btnSourceSettings
            );
            animeEpisodeController.setProgressSync(new AnimeEpisodeController.ProgressSync() {
                @Override public boolean canSync() {
                    String t = com.example.manhwanest.TokenStore.get(DetailActivity.this);
                    return t != null && !t.trim().isEmpty() && mediaId > 0;
                }

                @Override public String apiStatus() {
                    return savedStatus.isEmpty() ? "" : mapStatusToApi(savedStatus);
                }

                @Override public int totalEpisodes() { return totalChapters; }

                @Override public void write(int progress, String apiStatus, AnimeEpisodeController.SyncDone done) {
                    String token = com.example.manhwanest.TokenStore.get(DetailActivity.this);
                    if (token == null) {
                        done.onDone(false);
                        return;
                    }
                    final int beforeProgress = savedProgress;
                    final String beforeStatus = savedStatus;
                    savedProgress = progress;                       // show it straight away
                    savedStatus = mapStatusToUi(apiStatus);
                    updateTrackingUI();
                    updateAnimeMessage();
                    AniListApi.saveToList(DetailActivity.this, token, mediaId, progress, apiStatus,
                            new AniListApi.ApiCallback() {
                                @Override public void onSuccess(JSONObject response) { done.onDone(true); }

                                @Override public void onError(String error) {
                                    savedProgress = beforeProgress;       // put the screen back
                                    savedStatus = beforeStatus;
                                    updateTrackingUI();
                                    updateAnimeMessage();
                                    done.onDone(false);
                                }
                            });
                }
            });
        }

        if (mediaId != -1) {
            fetchDetails(mediaId);
        } else {
            Toast.makeText(this, getString(R.string.invalid_id), Toast.LENGTH_SHORT).show();
        }

        switchTab(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (info != null) info.start();
        if (animeEpisodeController != null) animeEpisodeController.refreshEpisodeProgress();
        // The download service may have completed while this screen was paused.
        refreshDownloadViews();
        if (mediaId != -1) {
            // show progress the Reader just saved straight away (no waiting for the network)
            int fromReader = pendingFromReader();
            if (fromReader > savedProgress) {
                savedProgress = fromReader;
                if (savedStatus.isEmpty()) savedStatus = mapStatusToUi("CURRENT");
                updateTrackingUI();
                if (cachedChapters != null) showFilteredChapters(cachedChapters);
            }
            fetchTrackingData();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(MangaDownloadService.ACTION_DOWNLOADS_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(downloadsChangedReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(downloadsChangedReceiver, filter);
        }
        downloadsReceiverRegistered = true;
    }

    @Override
    protected void onStop() {
        if (downloadsReceiverRegistered) {
            unregisterReceiver(downloadsChangedReceiver);
            downloadsReceiverRegistered = false;
        }
        Freshness.bump();      // you may have changed status / progress here
        super.onStop();
    }

    private void refreshDownloadViews() {
        if (anime || searchTitle == null || searchTitle.trim().isEmpty()) return;
        if (readLayout == null || readLayout.getVisibility() != View.VISIBLE) return;

        if ("Downloads".equals(selectedSource)) {
            // Never reuse the scraper chapter cache for the local Downloads source.
            cachedChapters = DownloadStorage.chaptersForTitle(this, searchTitle);
            currentStart = 1;
            hideLoader();
            renderChapters(cachedChapters);
        } else if (cachedChapters != null) {
            // Refresh the downloaded/checkmark state on normal source rows too.
            showFilteredChapters(cachedChapters);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (info != null) info.stop();
    }

    @Override
    protected void onDestroy() {
        if (animeEpisodeController != null) animeEpisodeController.dispose();
        super.onDestroy();
    }

    /** Shows the tapped poster at once and holds the transition until it is drawn. */
    private void startPosterTransition() {
        String url = getIntent().getStringExtra(Motion.EXTRA_COVER);
        if (url == null) return;
        coverImage.setTransitionName(Motion.POSTER);
        supportPostponeEnterTransition();
        // never leave the screen waiting on a slow image
        coverImage.postDelayed(this::supportStartPostponedEnterTransition, 300);
        Glide.with(this).load(url).dontAnimate()
                .listener(new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
                    @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model,
                            com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target, boolean first) {
                        supportStartPostponedEnterTransition();
                        return false;
                    }
                    @Override public boolean onResourceReady(android.graphics.drawable.Drawable resource, Object model,
                            com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target,
                            com.bumptech.glide.load.DataSource source, boolean first) {
                        coverImage.post(DetailActivity.this::supportStartPostponedEnterTransition);
                        return false;
                    }
                })
                .into(coverImage);
    }

    private void bindViews() {
        bannerImage = findViewById(R.id.bannerImage);
        coverImage = findViewById(R.id.coverImage);
        titleText = findViewById(R.id.titleText);
        statusText = findViewById(R.id.statusText);
        progressText = findViewById(R.id.progressText);
        detailProgress = findViewById(R.id.detailProgress);
        listEditorButton = findViewById(R.id.listEditorButton);

        infoTab = findViewById(R.id.infoTab);
        readTab = findViewById(R.id.readTab);
        infoIndicator = findViewById(R.id.infoIndicator);
        readIndicator = findViewById(R.id.readIndicator);
        infoIcon = findViewById(R.id.infoIcon);
        readIcon = findViewById(R.id.readIcon);
        infoLabel = findViewById(R.id.infoLabel);
        readLabel = findViewById(R.id.readLabel);

        infoLayout = findViewById(R.id.infoLayout);
        readLayout = findViewById(R.id.readLayout);

        chapterTools = findViewById(R.id.chapterTools);
        rangeContainer = findViewById(R.id.rangeContainer);
        chaptersList = findViewById(R.id.chaptersList);
        chaptersGrid = findViewById(R.id.chaptersGrid);
        continueButton = findViewById(R.id.continueButton);
        continueText = findViewById(R.id.continueText);
        continueImage = findViewById(R.id.continueImage);
        continueProgress = findViewById(R.id.continueProgress);
        sourceSelector = findViewById(R.id.sourceSelector);
        sourceName = findViewById(R.id.sourceName);
        btnSourceSettings = findViewById(R.id.btnSourceSettings);
        wrongTitleLink = findViewById(R.id.wrongTitleLink);
        selectedText = findViewById(R.id.selectedText);
        chaptersHeaderText = findViewById(R.id.chaptersHeaderText);
        btnViewGrid = findViewById(R.id.btnViewGrid);
        btnViewList = findViewById(R.id.btnViewList);
        noSourceText = findViewById(R.id.noSourceText);

        chapterLoader = findViewById(R.id.chapterLoader);
        loaderOverlay = findViewById(R.id.loaderOverlay);

        info = new DetailInfoBinder(this, infoLayout, mediaType);
        findViewById(R.id.btnDetailBack).setOnClickListener(v -> supportFinishAfterTransition());

        ((TextView) wrongTitleLink).setPaintFlags(
                ((TextView) wrongTitleLink).getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);

        listEditorButton.setText(currentStatus);
        sourceName.setText(selectedSource);
    }

    private void setupClickListeners() {
        infoTab.setOnClickListener(v -> switchTab(true));
        readTab.setOnClickListener(v -> switchTab(false));
        listEditorButton.setOnClickListener(v -> showListEditor());

        sourceSelector.setOnClickListener(v -> showSourceDialog());
        btnSourceSettings.setOnClickListener(v -> confirmDefaultSource());
        wrongTitleLink.setOnClickListener(v -> showWrongTitleDialog());
        continueButton.setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(
                this, R.animator.press_scale));
        continueButton.setOnClickListener(v -> handleContinueReading());

        btnViewGrid.setOnClickListener(v -> setChapterGrid(true));
        btnViewList.setOnClickListener(v -> setChapterGrid(false));
    }

    // ================= BOTTOM TABS =================

    private TextView movingTitle;
    private View topBar;

    /** The header title rides up with the scroll and docks beside the back button. */
    private void dockTitle() {
        View back = findViewById(R.id.btnDetailBack);
        android.view.ViewGroup parent = (android.view.ViewGroup) back.getParent();
        float d = getResources().getDisplayMetrics().density;
        if (titleText.getWidth() == 0 || back.getHeight() == 0) return;

        if (movingTitle == null) {
            topBar = new View(this);
            topBar.setBackgroundColor(getColor(R.color.bg));
            parent.addView(topBar, parent.indexOfChild(back),
                    new android.widget.FrameLayout.LayoutParams(-1, 0));
            movingTitle = new TextView(this);
            movingTitle.setTextColor(titleText.getTextColors());
            movingTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, titleText.getTextSize());
            movingTitle.setTypeface(titleText.getTypeface());
            movingTitle.setLetterSpacing(titleText.getLetterSpacing());
            movingTitle.setIncludeFontPadding(titleText.getIncludeFontPadding());
            movingTitle.setSingleLine(true);
            movingTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            parent.addView(movingTitle, new android.widget.FrameLayout.LayoutParams(titleText.getWidth(), -2));
        }

        int barHeight = back.getBottom() + Math.round(12 * d);
        if (topBar.getLayoutParams().height != barHeight) {
            topBar.getLayoutParams().height = barHeight;
            topBar.requestLayout();
        }

        int[] title = new int[2];
        int[] root = new int[2];
        titleText.getLocationInWindow(title);
        parent.getLocationInWindow(root);
        float x = title[0] - root[0];
        float y = title[1] - root[1];

        float line = movingTitle.getHeight() > 0 ? movingTitle.getHeight() : titleText.getLineHeight();
        float scale = 16f / 22f;
        float dockY = back.getTop() + (back.getHeight() - line * scale) / 2f;
        float dockX = back.getRight() + 12 * d;
        // Up first: the bar turns solid while the title is still in its own column.
        float barIn = ease((dockY + 100 * d - y) / (60 * d));
        // Then across: starts as the title enters the bar and overlaps the end of the rise.
        float t = ease((dockY + 28 * d - y) / (100 * d));

        topBar.setAlpha(barIn);
        boolean moving = y < dockY + 100 * d;
        titleText.setAlpha(moving ? 0f : 1f);
        movingTitle.setVisibility(moving ? View.VISIBLE : View.INVISIBLE);

        if (!android.text.TextUtils.equals(movingTitle.getText(), titleText.getText())) {
            movingTitle.setText(titleText.getText());
        }
        float size = 1f + (scale - 1f) * t;
        float left = x + (dockX - x) * t;
        int width = Math.round((parent.getWidth() - left - 16 * d) / size);
        width = Math.min(width, Math.round(titleText.getWidth() + (parent.getWidth() / size - titleText.getWidth()) * t));
        if (movingTitle.getLayoutParams().width != width) {
            movingTitle.getLayoutParams().width = width;
            movingTitle.requestLayout();
        }
        movingTitle.setPivotX(0f);
        movingTitle.setPivotY(0f);
        movingTitle.setScaleX(size);
        movingTitle.setScaleY(size);
        movingTitle.setTranslationX(left);
        movingTitle.setTranslationY(settle(y, dockY, 40 * d));
    }

    /** Smoothstep: starts and ends gently. */
    private static float ease(float v) {
        float c = Math.max(0f, Math.min(1f, v));
        return c * c * (3f - 2f * c);
    }

    /** Follows y, then curves to rest at floor instead of stopping dead. */
    private static float settle(float y, float floor, float soft) {
        if (y >= floor + soft) return y;
        if (y <= floor - soft) return floor;
        float over = y - floor + soft;
        return floor + over * over / (4f * soft);
    }

    private void fadeIn(View view) {
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(200).start();
    }

    private void switchTab(boolean isInfoTab) {
        infoLayout.setVisibility(isInfoTab ? View.VISIBLE : View.GONE);
        readLayout.setVisibility(isInfoTab ? View.GONE : View.VISIBLE);

        styleTab(infoIndicator, infoIcon, infoLabel, isInfoTab);
        styleTab(readIndicator, readIcon, readLabel, !isInfoTab);

        fadeIn(isInfoTab ? infoLayout : readLayout);
        View indicator = isInfoTab ? infoIndicator : readIndicator;
        indicator.setScaleX(0.3f);
        indicator.animate().scaleX(1f).setDuration(220).start();

        if (!isInfoTab) {
            if (anime) {
                if (animeEpisodeController != null) animeEpisodeController.load();
                updateAnimeMessage();
            } else if (cachedChapters == null) {
                currentStart = 1;
                loadChaptersFromSource();
            } else {
                renderChapters(cachedChapters);
            }
        }
        if (detailChrome != null) detailChrome.refresh();
    }

    /** Selected tab: orange label + top indicator. Unselected: just the icon. */
    private void styleTab(View indicator, ImageView icon, TextView label, boolean selected) {
        indicator.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        icon.setVisibility(selected ? View.GONE : View.VISIBLE);
        label.setVisibility(selected ? View.VISIBLE : View.GONE);
    }

    // ================= DETAILS =================

    private void fetchDetails(int id) {
        AniListApi.fetchDetail(getApplicationContext(), id, mediaType, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                try {
                    parseMediaResponse(response.getJSONObject("data").getJSONObject("Media"));
                    fetchTrackingData();
                } catch (Exception e) {
                    e.printStackTrace();
                    showLoadError();
                }
            }

            @Override
            public void onError(String error) {
                showLoadError();
            }
        });
    }

    private void parseMediaResponse(JSONObject media) throws Exception {
        JSONObject titleObj = media.getJSONObject("title");

        // currentTitle feeds the chapter scrapers, so it stays English-first
        // no matter what the title-language setting is.
        currentTitle = titleObj.isNull("english") ? "" : titleObj.optString("english");
        if (TextUtils.isEmpty(currentTitle)) {
            currentTitle = titleObj.isNull("userPreferred") ? "" : titleObj.optString("userPreferred");
        }
        if (TextUtils.isEmpty(currentTitle)) currentTitle = titleObj.optString("romaji");
        titleText.setText(currentTitle);
        if (detailChrome != null) detailChrome.refresh();

        searchTitle = currentTitle;
        selectedText.setText(getString(R.string.selected_title, searchTitle));
        if (animeEpisodeController != null) {
            animeEpisodeController.setTitle(searchTitle);
            if (anime) {
                List<String> animeTitles = new ArrayList<>();
                addTitleIfPresent(animeTitles, titleObj.optString("english", ""));
                addTitleIfPresent(animeTitles, titleObj.optString("romaji", ""));
                addTitleIfPresent(animeTitles, titleObj.optString("userPreferred", ""));
                addTitleIfPresent(animeTitles, titleObj.optString("native", ""));
                org.json.JSONArray synonyms = media.optJSONArray("synonyms");
                if (synonyms != null) {
                    for (int i = 0; i < synonyms.length(); i++) {
                        addTitleIfPresent(animeTitles, synonyms.optString(i, ""));
                    }
                }
                // Saikou's autoSearch inputs: preferred title, Romaji title, synonyms.
                String romaji = titleObj.isNull("romaji") ? "" : titleObj.optString("romaji", "");
                List<String> synonymList = new ArrayList<>();
                if (synonyms != null) {
                    for (int i = 0; i < synonyms.length(); i++) {
                        if (!synonyms.isNull(i)) synonymList.add(synonyms.optString(i, ""));
                    }
                }
                animeEpisodeController.setAnimeMetadata(currentTitle, romaji, synonymList);
                animeEpisodeController.setPlayerTitles(animeTitles);
                animeEpisodeController.setMalId(media.optInt("idMal", -1));
                animeEpisodeController.setAniListMediaId(mediaId);
                animeEpisodeController.setAniListEpisodeCount(media.optInt("episodes", 0));
            }
            if (readLayout.getVisibility() == View.VISIBLE) animeEpisodeController.load();
        }

        JSONObject cover = media.optJSONObject("coverImage");
        if (cover != null) {
            downloadCoverUrl = cover.optString("large");
            Glide.with(this).load(cover.optString("large"))
                    .placeholder(coverImage.getDrawable())
                    .dontAnimate()
                    .into(coverImage);
            com.example.manhwanest.history.HistoryStore.rememberCover(this,
                    getIntent().getIntExtra("id", -1), cover.optString("large"));
        }
        String wide = null;
        if (!media.isNull("bannerImage")) {
            wide = media.optString("bannerImage");
        } else if (cover != null) {
            wide = cover.isNull("extraLarge") ? cover.optString("large") : cover.optString("extraLarge");
        }
        if (wide != null) {
            Glide.with(this).load(wide)
                    .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(250))
                    .into(bannerImage);
            Glide.with(this).load(wide).into(continueImage);
        }

        statusText.setText(Fmt.status(media.optString("status", "")));
        totalChapters = media.optInt(anime ? "episodes" : "chapters", 0);

        info.bind(media);
        updateTrackingUI();
    }

    private static void addTitleIfPresent(List<String> titles, String value) {
        if (value != null && !value.trim().isEmpty() && !titles.contains(value.trim())) {
            titles.add(value.trim());
        }
    }

    /** Details couldn't be loaded: offer a retry instead of leaving a blank page. */
    private void showLoadError() {
        if (isFinishing() || isDestroyed()) return;
        Sheets.alert(this, getString(R.string.couldnt_load_details), getString(R.string.check_connection),
                getString(R.string.retry), () -> fetchDetails(mediaId), getString(R.string.back), this::finish, false);
    }

    // ================= TRACKING =================

    private void fetchTrackingData() {
        ListEntryEditor.prefetch(this, mediaId);      // so the list editor opens instantly
        AniListApi.fetchMediaListEntry(this, mediaId, new AniListApi.AniListCallback() {
            @Override
            public void onSuccess(String status, int progress, int score) {
                runOnUiThread(() -> updateTrackingState(status, progress, score));
            }
            @Override public void onEmpty() {}
            @Override public void onFailure(String error) {}
        });
    }

    private void updateTrackingState(String apiStatus, int progress, int score) {
        savedStatus = mapStatusToUi(apiStatus);
        // AniList may still be answering with the old value right after the Reader saved
        savedProgress = Math.max(progress, pendingFromReader());
        savedScore = score;
        currentStatus = savedStatus;
        updateTrackingUI();

        // refresh the read/unread marks if the chapter list is showing
        if (cachedChapters != null && readLayout.getVisibility() == View.VISIBLE) {
            showFilteredChapters(cachedChapters);
        }
    }

    private void updateTrackingUI() {
        boolean hasEntry = !savedStatus.isEmpty();
        String total = totalChapters == 0 ? "?" : String.valueOf(totalChapters);

        listEditorButton.setText(hasEntry ? savedStatus : getString(R.string.add_to_list));
        progressText.setVisibility(hasEntry ? View.VISIBLE : View.GONE);
        progressText.setText(getString(anime ? R.string.watched_progress : R.string.read_progress, savedProgress, total));

        if (hasEntry && totalChapters > 0) {
            detailProgress.setMax(totalChapters);
            detailProgress.setProgress(Math.min(savedProgress, totalChapters));
            detailProgress.setVisibility(View.VISIBLE);
        } else {
            detailProgress.setVisibility(View.GONE);
        }

        continueText.setText(continueLabel());
        if (totalChapters > 0 && savedProgress > 0) {
            continueProgress.setMax(totalChapters);
            continueProgress.setProgress(Math.min(savedProgress, totalChapters));
            continueProgress.setVisibility(View.VISIBLE);
        } else {
            continueProgress.setVisibility(View.GONE);
        }
        updateAnimeMessage();
        if (detailChrome != null) detailChrome.refresh();
    }

    // ================= CHAPTERS =================

    private void loadChaptersFromSource() {
        if (anime) {
            if (animeEpisodeController != null) animeEpisodeController.load();
            return;
        }
        if (TextUtils.isEmpty(searchTitle)) {
            Feedback.info(this, getString(R.string.title_not_loaded));
            return;
        }

        if ("Downloads".equals(selectedSource)) {
            cachedChapters = DownloadStorage.chaptersForTitle(this, searchTitle);
            currentStart = 1;
            hideLoader();
            renderChapters(cachedChapters);
            if (cachedChapters.isEmpty()) Feedback.info(this, getString(R.string.no_downloaded_chapters));
            return;
        }

        if (cachedChapters != null) {
            hideLoader();
            renderChapters(cachedChapters);
            return;
        }

        showLoader();

        Source source = null;
        if (selectedSource.equals("MangaPill")) {
            source = new MangaPillSource();
        } else if (selectedSource.equals("MangaKatana")) {
            source = new MangaKatanaSource();
        } else if ("WeebCentral".equals(selectedSource) || "MangaRead".equals(selectedSource)
                || "Manhwa18".equals(selectedSource) || "MangaK".equals(selectedSource)) {
            source = new KotlinMangaSourceAdapter(this, selectedSource);
        }

        if (source == null) {
            Feedback.info(this, getString(R.string.source_not_implemented));
            hideLoader();
            return;
        }

        source.getChapters(searchTitle, new Source.ChapterCallback() {
            @Override
            public void onSuccess(List<Chapter> chapters) {
                if (chapters.isEmpty()) {
                    tryFallbackSource(selectedSource, 0, getString(R.string.no_chapters_anywhere));
                    return;
                }
                cachedChapters = chapters;
                com.example.manhwanest.notify.MangaAlerts.remember(DetailActivity.this, mediaId, selectedSource, searchTitle);
                positionRangeOnProgress(chapters);
                updateTrackingUI(); // Continue label can now name the real next chapter
                hideLoader();
                renderChapters(chapters);
            }

            @Override
            public void onError(String error) {
                tryFallbackSource(selectedSource, 0, ErrorMessages.friendlyOrSelf(error));
            }
        });
    }

    /** Sources safe to try unprompted; they all report the matched title. */
    private static final String[] FALLBACKS = {"WeebCentral", "MangaRead", "MangaK"};

    private void tryFallbackSource(String failed, int index, String firstError) {
        // the person switched source or left while we were waiting
        if (isFinishing() || isDestroyed() || !failed.equals(selectedSource)) return;
        while (index < FALLBACKS.length && FALLBACKS[index].equals(failed)) index++;
        if (index >= FALLBACKS.length) {
            hideLoader();
            Feedback.error(this, firstError, getString(R.string.retry), this::loadChaptersFromSource);
            return;
        }
        final String candidate = FALLBACKS[index];
        final int next = index + 1;
        new KotlinMangaSourceAdapter(this, candidate).requireExactTitle()
                .getChapters(searchTitle, new Source.ChapterCallback() {
                    @Override
                    public void onSuccess(List<Chapter> chapters) {
                        if (isFinishing() || isDestroyed() || !failed.equals(selectedSource)) return;
                        selectedSource = candidate;   // this visit only; the default is unchanged
                        sourceName.setText(candidate);
                        cachedChapters = chapters;
                        com.example.manhwanest.notify.MangaAlerts.remember(DetailActivity.this, mediaId, selectedSource, searchTitle);
                        positionRangeOnProgress(chapters);
                        updateTrackingUI();
                        hideLoader();
                        renderChapters(chapters);
                        Feedback.info(DetailActivity.this,
                                getString(R.string.switched_source, failed, candidate));
                    }

                    @Override
                    public void onError(String error) {
                        tryFallbackSource(failed, next, firstError);
                    }
                });
    }

    /** Open on the 50-chapter range that contains where the user is up to. */
    private void positionRangeOnProgress(List<Chapter> chapters) {
        currentStart = 1;
        if (savedProgress <= 0) return;
        for (int i = 0; i < chapters.size(); i++) {
            if (safeParseInt(chapters.get(i).getNumber(), i + 1) == savedProgress) {
                currentStart = (i / rangeSize) * rangeSize + 1;
                return;
            }
        }
    }

    private void renderChapters(List<Chapter> chapters) {
        chaptersHeaderText.setText(getString(R.string.chapters_count, chapters.size()));
        showFilteredChapters(chapters);
    }

    /** Sends the current state to the Compose chapter list (ranges, sort, list/grid are drawn there). */
    private void showFilteredChapters(List<Chapter> chapters) {
        if (chapterHost == null) return;
        boolean canDownload = !"Downloads".equals(selectedSource);
        java.util.Set<String> downloaded = new java.util.HashSet<>();
        if (canDownload) {
            for (Chapter saved : DownloadStorage.chaptersForTitle(this, searchTitle)) {
                downloaded.add(saved.getNumber());
            }
        }
        int next = nextChapterIndex();
        int continueIndex = -1;
        if (next >= 0 && next < chapters.size()
                && (savedProgress <= 0 || chapterNumber(chapters.get(next), next + 1) > savedProgress)) {
            continueIndex = next;
        }
        chapterHost.update(chapters, savedProgress, continueIndex, currentStart, rangeSize,
                Settings.isChapterGrid(this), downloaded, canDownload, searchTitle);
    }

    private void setupChapterHost() {
        View rangeScroll = (View) rangeContainer.getParent();      // the old range-chip scroller
        ViewGroup content = (ViewGroup) rangeScroll.getParent();
        int at = content.indexOfChild(rangeScroll);
        rangeScroll.setVisibility(View.GONE);
        chaptersList.setVisibility(View.GONE);
        chaptersGrid.setVisibility(View.GONE);

        chapterHost = new ChapterListHost(this, content, at, new ChapterListCallbacks() {
            @Override public void onOpen(int index) {
                if (cachedChapters != null && index >= 0 && index < cachedChapters.size()) {
                    openReader(cachedChapters.get(index), index);
                }
            }

            @Override public void onDownload(java.util.List<Integer> indices) {
                if (cachedChapters == null) return;
                java.util.List<Chapter> list = new ArrayList<>();
                for (int i : indices) {
                    if (i >= 0 && i < cachedChapters.size()) list.add(cachedChapters.get(i));
                }
                if (list.size() == 1) downloadChapter(list.get(0), null);
                else downloadChapters(list);
            }

            @Override public void onMarkRead(int chapterNumber) {
                markReadUpTo(chapterNumber);
            }

            @Override public void onRangeSelected(int start) {
                currentStart = start;
                if (cachedChapters != null) showFilteredChapters(cachedChapters);
            }

            @Override public void onSelectionChanged(boolean active) {
                selectionBack.setEnabled(active);
            }
        });

        // Back closes multi-select first, then leaves the screen.
        selectionBack = new OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() {
                chapterHost.clearSelection();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, selectionBack);
    }

    // ---- mark chapters read (multi-select) ----

    private void markReadUpTo(int number) {
        String token = com.example.manhwanest.TokenStore.get(DetailActivity.this);
        if (token == null) {
            Feedback.info(this, getString(R.string.log_in_to_track));
            return;
        }
        final int before = savedProgress;
        final String beforeStatus = savedStatus;
        String status = savedStatus.isEmpty() ? mapStatusToUi("CURRENT") : savedStatus;
        int target = number;
        // same rule as the reader: a manual read never auto-completes a series
        if (isCurrentStatus(status) && totalChapters > 0 && target >= totalChapters) target = totalChapters - 1;
        if (target <= before) {
            Feedback.info(this, getString(R.string.already_read_up_to, before));
            return;
        }

        ReaderActivity.PENDING_PROGRESS.remove(mediaId);   // the manual edit wins
        savedProgress = target;
        savedStatus = status;
        updateTrackingUI();
        if (cachedChapters != null) showFilteredChapters(cachedChapters);

        final int shown = target;
        AniListApi.saveToList(this, token, mediaId, target, mapStatusToApi(status), new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                Feedback.success(DetailActivity.this, getString(R.string.marked_read_up_to, shown), getString(R.string.undo),
                        () -> undoMarkRead(before, beforeStatus));
            }

            @Override
            public void onError(String error) {
                savedProgress = before;
                savedStatus = beforeStatus;
                updateTrackingUI();
                if (cachedChapters != null) showFilteredChapters(cachedChapters);
                Feedback.error(DetailActivity.this, getString(R.string.couldnt_save_progress), getString(R.string.retry),
                        () -> markReadUpTo(number));
            }
        });
    }

    private void undoMarkRead(int before, String beforeStatus) {
        savedProgress = before;
        savedStatus = beforeStatus;
        updateTrackingUI();
        if (cachedChapters != null) showFilteredChapters(cachedChapters);
        saveListProgressToApi();
    }

    private boolean needsNotificationPermission() {
        return Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
    }

    private void downloadChapter(Chapter chapter, TextView button) {
        if (needsNotificationPermission()) {
            pendingNotificationChapter = chapter;
            pendingNotificationButton = button;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_POST_NOTIFICATIONS);
            return;
        }
        beginDownloadChapter(chapter, button);
    }

    /** Multi-select download. Pages are resolved one chapter at a time to stay polite to the source. */
    private void downloadChapters(java.util.List<Chapter> chapters) {
        if (chapters.isEmpty()) return;
        if (needsNotificationPermission()) {
            pendingBulk = chapters;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_POST_NOTIFICATIONS);
            return;
        }
        runBulkDownload(chapters);
    }

    private void runBulkDownload(java.util.List<Chapter> chapters) {
        final int[] queued = {0};
        final int total = chapters.size();
        final java.util.Iterator<Chapter> it = chapters.iterator();
        final Runnable[] next = new Runnable[1];
        next[0] = () -> {
            if (isFinishing() || isDestroyed()) return;
            if (!it.hasNext()) {
                finishBulkDownload(queued[0], total);
                return;
            }
            startDownload(it.next(), null, true, ok -> {
                if (ok) queued[0]++;
                next[0].run();
            });
        };
        next[0].run();
    }

    private void finishBulkDownload(int queued, int total) {
        if (queued == 0) {
            Feedback.info(this, getString(R.string.nothing_new_to_download));
            return;
        }
        
        String msg = queued == total ? getString(queued == 1 ? R.string.queued_one : R.string.queued_many, queued)
                : getString(R.string.queued_of, queued, total);
        Feedback.success(this, msg, getString(R.string.view),
                () -> startActivity(new Intent(this, DownloadLibraryActivity.class)));
    }

    private void beginDownloadChapter(Chapter chapter, TextView button) {
        startDownload(chapter, button, false, null);
    }

    /**
     * @param button optional legacy button to update (null for the Compose chapter list)
     * @param quiet  true for bulk runs: no per-chapter messages
     * @param done   called once with true when the chapter was queued
     */
    private void startDownload(Chapter chapter, TextView button, boolean quiet,
                               java.util.function.Consumer<Boolean> done) {
        if ("Downloads".equals(selectedSource)) {
            if (done != null) done.accept(false);
            return;
        }
        if (DownloadStorage.chaptersForTitle(this, searchTitle).stream()
                .anyMatch(saved -> saved.getNumber().equals(chapter.getNumber()))) {
            if (!quiet) Feedback.info(this, getString(R.string.already_downloaded));
            if (done != null) done.accept(false);
            return;
        }
        if (DownloadTracker.isActive(searchTitle, chapter.getNumber())) {
            if (!quiet) Feedback.info(this, getString(R.string.already_queued));
            if (done != null) done.accept(false);
            return;
        }
        Source downloadSource;
        if ("MangaPill".equals(selectedSource)) downloadSource = new MangaPillSource();
        else if ("MangaKatana".equals(selectedSource)) downloadSource = new MangaKatanaSource();
        else downloadSource = new KotlinMangaSourceAdapter(this, selectedSource);

        DownloadTracker.queued(searchTitle, chapter.getNumber());   // the row shows it right away
        if (button != null) {
            button.setEnabled(false);
            button.setText("\u2026");
        }
        downloadSource.getImagesForDownload(chapter.getId(), new Source.DownloadImagesCallback() {
            @Override public void onSuccess(List<com.example.manhwanest.download.DownloadPage> pages) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        DownloadTracker.clear(searchTitle, chapter.getNumber());
                        return;
                    }
                    try {
                        com.example.manhwanest.download.DownloadCache.saveCover(DetailActivity.this,
                                com.example.manhwanest.download.DownloadCache.MANGA,
                                searchTitle, downloadCoverUrl);
                        MangaDownloadService.enqueue(DetailActivity.this, searchTitle,
                                chapter.getNumber(), selectedSource, pages);
                        if (button != null) {
                            button.setText("\u2026");
                            button.setContentDescription(getString(R.string.queued_waiting));
                        }
                        if (!quiet) {
                            Feedback.success(DetailActivity.this, getString(R.string.added_to_queue), getString(R.string.view),
                                    () -> startActivity(new android.content.Intent(
                                            DetailActivity.this, DownloadLibraryActivity.class)));
                        }
                        if (done != null) done.accept(true);
                    } catch (Exception error) {
                        DownloadTracker.clear(searchTitle, chapter.getNumber());
                        if (button != null) { button.setText("\u2193"); button.setEnabled(true); }
                        if (!quiet) {
                            Feedback.error(DetailActivity.this, getString(R.string.download_failed, error.getMessage()),
                                    getString(R.string.retry), () -> beginDownloadChapter(chapter, button));
                        }
                        if (done != null) done.accept(false);
                    }
                });
            }
            @Override public void onError(String error) {
                runOnUiThread(() -> {
                    DownloadTracker.clear(searchTitle, chapter.getNumber());
                    if (isFinishing() || isDestroyed()) return;
                    if (button != null) { button.setText("\u2193"); button.setEnabled(true); }
                    if (!quiet) {
                        Feedback.error(DetailActivity.this, ErrorMessages.friendlyOrSelf(error),
                                getString(R.string.retry), () -> beginDownloadChapter(chapter, button));
                    }
                    if (done != null) done.accept(false);
                });
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_POST_NOTIFICATIONS) return;
        Chapter chapter = pendingNotificationChapter;
        TextView button = pendingNotificationButton;
        java.util.List<Chapter> bulk = pendingBulk;
        pendingNotificationChapter = null;
        pendingNotificationButton = null;
        pendingBulk = null;
        if (chapter == null && bulk == null) return;

        if (grantResults.length == 0 || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
            Feedback.info(this, getString(R.string.notifications_disabled));
        }
        // Do not block the actual download if the user declines notification permission.
        if (bulk != null) runBulkDownload(bulk);
        else beginDownloadChapter(chapter, button);
    }

    // ================= GRID / LIST TOGGLE =================

    private void setChapterGrid(boolean grid) {
        Settings.setChapterGrid(this, grid);
        updateViewToggle();
        if (cachedChapters != null) showFilteredChapters(cachedChapters);
    }

    private void updateViewToggle() {
        boolean grid = Settings.isChapterGrid(this);
        btnViewGrid.setImageTintList(ColorStateList.valueOf(
                getResources().getColor(grid ? R.color.orange : R.color.text_muted)));
        btnViewList.setImageTintList(ColorStateList.valueOf(
                getResources().getColor(grid ? R.color.text_muted : R.color.orange)));
    }

    // ================= READER =================

    private void openReader(Chapter chapter, int index) {
        // Progress is no longer saved here: the Reader updates it only when the
        // last page of a chapter is reached.
        Intent intent = new Intent(this, ReaderActivity.class);
        intent.putExtra("media_id", mediaId);
        intent.putExtra("chapter_id", chapter.getId());
        intent.putExtra("chapter_number", chapter.getNumber());
        intent.putExtra("chapter_index", index);
        intent.putExtra("chapter_list", new ArrayList<>(cachedChapters));
        intent.putExtra("total_chapters", totalChapters);
        intent.putExtra("source_name", selectedSource);
        intent.putExtra("media_title", searchTitle);
        intent.putExtra("saved_progress", savedProgress);
        startActivity(intent);
    }

    private void handleContinueReading() {
        if (anime) {
            if (animeEpisodeController != null) animeEpisodeController.continueWatching(savedProgress);
            return;
        }
        if (cachedChapters == null || cachedChapters.isEmpty()) {
            Feedback.info(this, getString(R.string.load_chapters_first));
            return;
        }

        // progress = last chapter fully read, so Continue opens the next one
        int index = nextChapterIndex();
        if (index < 0) return;
        openReader(cachedChapters.get(index), index);
    }

    /** Smallest chapter number above the user's progress (or the first chapter if nothing is read). */
    private int nextChapterIndex() {
        if (cachedChapters == null || cachedChapters.isEmpty()) return -1;

        float best = Float.MAX_VALUE;
        int bestIdx = -1;
        float maxNum = -Float.MAX_VALUE;
        int maxIdx = 0;

        for (int i = 0; i < cachedChapters.size(); i++) {
            float n = chapterNumber(cachedChapters.get(i), i + 1);
            if (n > maxNum) {
                maxNum = n;
                maxIdx = i;
            }
            boolean candidate = savedProgress <= 0 || n > savedProgress;
            if (candidate && n < best) {
                best = n;
                bestIdx = i;
            }
        }
        return bestIdx >= 0 ? bestIdx : maxIdx; // everything read: offer the last chapter
    }

    private float chapterNumber(Chapter chapter, int fallback) {
        try {
            String cleaned = com.example.manhwanest.ChapterNumber.clean(chapter.getNumber());
            if (cleaned.isEmpty()) return fallback;
            return Float.parseFloat(cleaned);
        } catch (Exception e) {
            return fallback;
        }
    }

    private String continueLabel() {
        if (savedProgress <= 0) return getString(R.string.start_reading);
        int idx = nextChapterIndex();
        if (idx >= 0) {
            Chapter next = cachedChapters.get(idx);
            if (chapterNumber(next, idx + 1) <= savedProgress) return getString(R.string.read_again_chapter, next.getNumber());
            return getString(R.string.continue_chapter, next.getNumber());
        }
        return getString(R.string.continue_chapter, (savedProgress + 1));
    }

    private int pendingFromReader() {
        Integer p = ReaderActivity.PENDING_PROGRESS.get(mediaId);
        return p == null ? 0 : p;
    }

    // ================= LIST EDITOR =================

    private void showListEditor() {
        ListEntryEditor.open(this, mediaId, anime, currentTitle, totalChapters, entry -> {
            ReaderActivity.PENDING_PROGRESS.remove(mediaId);     // the user's edit wins
            if (entry == null) {                                  // removed from AniList
                savedStatus = "";
                savedProgress = 0;
                savedScore = 0;
            } else {
                savedStatus = mapStatusToUi(entry.getStatus());
                savedProgress = entry.getProgress();
                savedScore = Math.round(entry.getScoreRaw() / 10f);
                currentStatus = savedStatus;
            }
            updateTrackingUI();
            if (cachedChapters != null) showFilteredChapters(cachedChapters);
            Freshness.bump();
        });
    }

    private void saveListProgressToApi() {
        String token = com.example.manhwanest.TokenStore.get(DetailActivity.this);
        if (token == null || mediaId == -1) return;

        AniListApi.saveToList(DetailActivity.this, token, mediaId, savedProgress, mapStatusToApi(savedStatus), new AniListApi.ApiCallback() {
            @Override public void onSuccess(JSONObject response) {
                Feedback.success(DetailActivity.this, getString(R.string.saved));
            }
            @Override public void onError(String error) {
                Feedback.error(DetailActivity.this, getString(R.string.couldnt_save_changes), getString(R.string.retry), DetailActivity.this::saveListProgressToApi);
            }
        });
    }

    // ================= SOURCE / TITLE DIALOGS =================

    private void showSourceDialog() {
        if (anime) {
            if (animeEpisodeController != null) animeEpisodeController.showSourceDialog();
            return;
        }
        String[] options = java.util.Arrays.copyOf(Settings.SOURCES, Settings.SOURCES.length + 1);
        options[options.length - 1] = "Downloads";
        SourceHealth.pick(this, getString(R.string.select_source), options, selectedSource, false, searchTitle, which -> {
            selectedSource = options[which];
            sourceName.setText(selectedSource);
            cachedChapters = null;
            currentStart = 1;
            loadChaptersFromSource();
        });
    }

    /** The gear: make the current source the app-wide default. */
    private void confirmDefaultSource() {
        if ("Downloads".equals(selectedSource)) {
            Feedback.info(this, getString(R.string.downloads_is_library));
            return;
        }
        if (anime) {
            if (animeEpisodeController != null) animeEpisodeController.confirmDefaultSource();
            return;
        }
        Sheets.confirm(this, getString(R.string.default_source),
                getString(R.string.use_as_default, selectedSource), getString(R.string.set_as_default), () -> {
                    Settings.setDefaultSource(this, selectedSource);
                    Feedback.success(this, getString(R.string.now_default, selectedSource));
                });
    }

    /** Lets the user search the source with a different title when the automatic match is wrong. */
    private void showWrongTitleDialog() {
        if (anime) {
            if (animeEpisodeController != null) animeEpisodeController.showSearchTitleDialog(currentTitle);
            return;
        }
        Sheets.input(this, getString(R.string.search_source_by_title), searchTitle, getString(R.string.title_hint), getString(R.string.search),
                getString(R.string.reset), () -> applySearchTitle(currentTitle), text -> {
                    String t = text.trim();
                    if (!t.isEmpty()) applySearchTitle(t);
                });
    }

    private void applySearchTitle(String title) {
        searchTitle = title;
        selectedText.setText(getString(R.string.selected_title, searchTitle));
        cachedChapters = null;
        currentStart = 1;
        loadChaptersFromSource();
    }

    // ================= LOADER =================

    private void showLoader() {
        if (chapterHost != null) {          // manga: skeleton rows inside the chapter list
            chapterHost.setLoading(true);
            return;
        }
        loaderOverlay.setVisibility(View.VISIBLE);
        chapterLoader.setVisibility(View.VISIBLE);
        chaptersGrid.removeAllViews();
        chaptersList.removeAllViews();
        rangeContainer.removeAllViews();
    }

    private void hideLoader() {
        if (chapterHost != null) chapterHost.setLoading(false);
        loaderOverlay.setVisibility(View.GONE);
        chapterLoader.setVisibility(View.GONE);
    }

    // ================= HELPERS =================

    private boolean isCurrentStatus(String uiStatus) {
        return uiStatus.equals("Reading") || uiStatus.equals("Watching");
    }

    /** Anime: the Watch tab has no episode source yet, so hide the chapter tools. */
    private void applyMediaTypeLabels() {
        if (!anime) return;
        readLabel.setText(getString(R.string.watch_caps));
        readIcon.setImageResource(R.drawable.ic_anime);

        // Reuse the Manga Read section's source selector, Continue card and list rows.
        chapterTools.setVisibility(View.VISIBLE);
        noSourceText.setVisibility(View.GONE);
        chaptersHeaderText.setText(getString(R.string.episodes));
        rangeContainer.setVisibility(View.GONE);
        chaptersGrid.setVisibility(View.GONE);
        btnViewGrid.setVisibility(View.GONE);
        btnViewList.setVisibility(View.GONE);
        chaptersList.setVisibility(View.VISIBLE);
    }

    private void updateAnimeMessage() {
        if (!anime) return;
        if (animeEpisodeController != null) animeEpisodeController.updateProgress(savedProgress);
    }

    private int safeParseInt(String val, int defaultVal) {
        try {
            if (TextUtils.isEmpty(val)) return defaultVal;
            String cleaned = com.example.manhwanest.ChapterNumber.clean(val);
            if (cleaned.isEmpty()) return defaultVal;
            return (int) Float.parseFloat(cleaned);
        } catch (Exception e) {
            return defaultVal;
        }
    }

    private String mapStatusToApi(String uiStatus) {
        switch (uiStatus) {
            case "Reading":
            case "Watching": return "CURRENT";
            case "Completed": return "COMPLETED";
            case "Dropped": return "DROPPED";
            case "Paused": return "PAUSED";
            case "Re-reading":
            case "Re-watching": return "REPEATING";
            default: return "PLANNING";
        }
    }

    private String mapStatusToUi(String apiStatus) {
        switch (apiStatus) {
            case "CURRENT": return anime ? "Watching" : "Reading";
            case "COMPLETED": return "Completed";
            case "DROPPED": return "Dropped";
            case "PAUSED": return "Paused";
            case "REPEATING": return anime ? "Re-watching" : "Re-reading";
            default: return "Planning";
        }
    }
}
