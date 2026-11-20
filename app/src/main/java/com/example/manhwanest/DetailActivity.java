package com.example.manhwanest;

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
import com.example.manhwanest.download.MangaDownloadService;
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
        applyMediaTypeLabels();
        setupClickListeners();
        updateViewToggle();

        mediaId = getIntent().getIntExtra("id", -1);

        // Shared scraper HTTP client; initialization is idempotent.
        ParserNetwork.INSTANCE.initialize(getApplicationContext());
        if (anime) {
            animeEpisodeController = new AnimeEpisodeController(
                    this, chaptersList, rangeContainer, sourceName, selectedText, chaptersHeaderText,
                    continueText, continueButton, chapterLoader, loaderOverlay, wrongTitleLink,
                    btnSourceSettings
            );
        }

        if (mediaId != -1) {
            fetchDetails(mediaId);
        } else {
            Toast.makeText(this, "Invalid ID", Toast.LENGTH_SHORT).show();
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
        findViewById(R.id.btnDetailBack).setOnClickListener(v -> finish());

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
        continueButton.setOnClickListener(v -> handleContinueReading());

        btnViewGrid.setOnClickListener(v -> setChapterGrid(true));
        btnViewList.setOnClickListener(v -> setChapterGrid(false));
    }

    // ================= BOTTOM TABS =================

    private void switchTab(boolean isInfoTab) {
        infoLayout.setVisibility(isInfoTab ? View.VISIBLE : View.GONE);
        readLayout.setVisibility(isInfoTab ? View.GONE : View.VISIBLE);

        styleTab(infoIndicator, infoIcon, infoLabel, isInfoTab);
        styleTab(readIndicator, readIcon, readLabel, !isInfoTab);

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

        searchTitle = currentTitle;
        selectedText.setText("Selected : " + searchTitle);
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
            Glide.with(this).load(cover.optString("large")).into(coverImage);
        }
        String wide = null;
        if (!media.isNull("bannerImage")) {
            wide = media.optString("bannerImage");
        } else if (cover != null) {
            wide = cover.isNull("extraLarge") ? cover.optString("large") : cover.optString("extraLarge");
        }
        if (wide != null) {
            Glide.with(this).load(wide).into(bannerImage);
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
        new AlertDialog.Builder(this)
                .setTitle("Couldn't load details")
                .setMessage("Check your connection and try again.")
                .setCancelable(false)
                .setPositiveButton("Retry", (d, w) -> fetchDetails(mediaId))
                .setNegativeButton("Back", (d, w) -> finish())
                .show();
    }

    // ================= TRACKING =================

    private void fetchTrackingData() {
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

        listEditorButton.setText(hasEntry ? savedStatus : "Add to List");
        progressText.setVisibility(hasEntry ? View.VISIBLE : View.GONE);
        progressText.setText((anime ? "Watched " : "Read ") + savedProgress + " / " + total);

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
    }

    // ================= CHAPTERS =================

    private void loadChaptersFromSource() {
        if (anime) {
            if (animeEpisodeController != null) animeEpisodeController.load();
            return;
        }
        if (TextUtils.isEmpty(searchTitle)) {
            Feedback.info(this, "Title not loaded yet");
            return;
        }

        if ("Downloads".equals(selectedSource)) {
            cachedChapters = DownloadStorage.chaptersForTitle(this, searchTitle);
            currentStart = 1;
            hideLoader();
            renderChapters(cachedChapters);
            if (cachedChapters.isEmpty()) Feedback.info(this, "No downloaded chapters for this title");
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
            Feedback.info(this, "Source not implemented yet");
            hideLoader();
            return;
        }

        source.getChapters(searchTitle, new Source.ChapterCallback() {
            @Override
            public void onSuccess(List<Chapter> chapters) {
                cachedChapters = chapters;
                positionRangeOnProgress(chapters);
                updateTrackingUI(); // Continue label can now name the real next chapter
                hideLoader();
                renderChapters(chapters);
            }

            @Override
            public void onError(String error) {
                hideLoader();
                Feedback.error(DetailActivity.this, ErrorMessages.friendlyOrSelf(error),
                        "Retry", DetailActivity.this::loadChaptersFromSource);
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
        chaptersHeaderText.setText("Chapters (" + chapters.size() + ")");
        buildRangeChips(chapters);
        showFilteredChapters(chapters);
    }

    /** "Ch. 1 - Ch. 50", "Ch. 51 - Ch. 100" ... one chip per range. */
    private void buildRangeChips(List<Chapter> chapters) {
        rangeContainer.removeAllViews();
        int n = chapters.size();
        float d = getResources().getDisplayMetrics().density;

        for (int start = 0; start < n; start += rangeSize) {
            final int rangeStart = start;
            int end = Math.min(start + rangeSize, n) - 1;
            String label = "Ch. " + chapters.get(start).getNumber() + " - " + chapters.get(end).getNumber();

            TextView chip = UiChips.make(this, label, start + 1 == currentStart);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * d));
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                currentStart = rangeStart + 1;
                buildRangeChips(chapters);
                showFilteredChapters(chapters);
            });
            rangeContainer.addView(chip);
        }
    }

    private void showFilteredChapters(List<Chapter> chapters) {
        chaptersGrid.removeAllViews();
        chaptersList.removeAllViews();
        chaptersGrid.setColumnCount(4);

        boolean grid = Settings.isChapterGrid(this);
        chaptersGrid.setVisibility(grid ? View.VISIBLE : View.GONE);
        chaptersList.setVisibility(grid ? View.GONE : View.VISIBLE);

        int startIndex = currentStart - 1;
        int endIndex = Math.min(startIndex + rangeSize, chapters.size());
        if (startIndex >= chapters.size()) return;

        for (int i = startIndex; i < endIndex; i++) {
            final int index = i;
            final Chapter chapter = chapters.get(i);
            int number = safeParseInt(chapter.getNumber(), i + 1);
            boolean read = savedProgress > 0 && number <= savedProgress;

            if (grid) {
                TextView btn = new TextView(this);
                btn.setText(chapter.getNumber());
                btn.setBackgroundResource(R.drawable.bg_chip);
                btn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
                btn.setTextColor(getResources().getColor(read ? R.color.orange : R.color.white));
                btn.setPadding(0, 24, 0, 24);

                GridLayout.LayoutParams params = new GridLayout.LayoutParams();
                params.width = 0;
                params.height = GridLayout.LayoutParams.WRAP_CONTENT;
                params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                params.setMargins(8, 8, 8, 8);
                btn.setLayoutParams(params);

                btn.setOnClickListener(v -> openReader(chapter, index));
                chaptersGrid.addView(btn);
            } else {
                View row = getLayoutInflater().inflate(R.layout.item_chapter_row, chaptersList, false);
                ((TextView) row.findViewById(R.id.chapterRowTitle)).setText("Chapter " + chapter.getNumber());
                ((TextView) row.findViewById(R.id.chapterRowSub)).setText(read ? "Read" : "Unread");
                ((ImageView) row.findViewById(R.id.chapterRowEye)).setImageTintList(ColorStateList.valueOf(
                        getResources().getColor(read ? R.color.orange : R.color.text_muted)));
                row.setOnClickListener(v -> openReader(chapter, index));
                TextView downloadButton = row.findViewById(R.id.chapterRowDownload);
                if ("Downloads".equals(selectedSource)) {
                    downloadButton.setVisibility(View.GONE);
                } else {
                    downloadButton.setVisibility(View.VISIBLE);
                    if (DownloadStorage.chaptersForTitle(this, searchTitle).stream()
                            .anyMatch(saved -> saved.getNumber().equals(chapter.getNumber()))) {
                        downloadButton.setText("✓");
                        downloadButton.setContentDescription("Already downloaded");
                    } else {
                        downloadButton.setText("↓");
                        downloadButton.setContentDescription("Download chapter");
                    }
                    downloadButton.setOnClickListener(v -> downloadChapter(chapter, downloadButton));
                }
                chaptersList.addView(row);
            }
        }
    }

    private void downloadChapter(Chapter chapter, TextView button) {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            pendingNotificationChapter = chapter;
            pendingNotificationButton = button;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_POST_NOTIFICATIONS);
            return;
        }
        beginDownloadChapter(chapter, button);
    }

    private void beginDownloadChapter(Chapter chapter, TextView button) {
        if ("Downloads".equals(selectedSource)) return;
        if (DownloadStorage.chaptersForTitle(this, searchTitle).stream()
                .anyMatch(saved -> saved.getNumber().equals(chapter.getNumber()))) {
            Feedback.info(this, "Chapter already downloaded");
            return;
        }
        Source downloadSource;
        if ("MangaPill".equals(selectedSource)) downloadSource = new MangaPillSource();
        else if ("MangaKatana".equals(selectedSource)) downloadSource = new MangaKatanaSource();
        else downloadSource = new KotlinMangaSourceAdapter(this, selectedSource);
        button.setEnabled(false);
        button.setText("…");
        downloadSource.getImagesForDownload(chapter.getId(), new Source.DownloadImagesCallback() {
            @Override public void onSuccess(List<com.example.manhwanest.download.DownloadPage> pages) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    try {
                        MangaDownloadService.enqueue(DetailActivity.this, searchTitle,
                                chapter.getNumber(), selectedSource, pages);
                        button.setText("…");
                        button.setContentDescription("Download queued; waiting for completion");
                        Feedback.success(DetailActivity.this, "Chapter added to download queue", "View",
                                () -> startActivity(new android.content.Intent(
                                        DetailActivity.this, DownloadLibraryActivity.class)));
                    } catch (Exception error) {
                        button.setText("↓"); button.setEnabled(true);
                        Feedback.error(DetailActivity.this, "Download failed: " + error.getMessage(),
                                "Retry", () -> beginDownloadChapter(chapter, button));
                    }
                });
            }
            @Override public void onError(String error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    button.setText("↓"); button.setEnabled(true);
                    Feedback.error(DetailActivity.this, ErrorMessages.friendlyOrSelf(error),
                            "Retry", () -> beginDownloadChapter(chapter, button));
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
        pendingNotificationChapter = null;
        pendingNotificationButton = null;
        if (chapter == null || button == null) return;

        if (grantResults.length == 0 || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
            Feedback.info(this, "Notifications are disabled. The download can continue, but Android may hide its notification.");
        }
        // Do not block the actual download if the user declines notification permission.
        beginDownloadChapter(chapter, button);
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
            Feedback.info(this, "Load chapters first");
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
            String cleaned = chapter.getNumber().replaceAll("[^0-9.]", "");
            if (cleaned.isEmpty()) return fallback;
            return Float.parseFloat(cleaned);
        } catch (Exception e) {
            return fallback;
        }
    }

    private String continueLabel() {
        if (savedProgress <= 0) return "Start Reading";
        int idx = nextChapterIndex();
        if (idx >= 0) {
            Chapter next = cachedChapters.get(idx);
            if (chapterNumber(next, idx + 1) <= savedProgress) return "Read again : Chapter " + next.getNumber();
            return "Continue : Chapter " + next.getNumber();
        }
        return "Continue : Chapter " + (savedProgress + 1);
    }

    private int pendingFromReader() {
        Integer p = ReaderActivity.PENDING_PROGRESS.get(mediaId);
        return p == null ? 0 : p;
    }

    // ================= LIST EDITOR =================

    private void showListEditor() {
        ListEditorBottomSheet sheet = new ListEditorBottomSheet();
        Bundle args = new Bundle();
        args.putString("status", savedStatus.isEmpty() ? currentStatus : savedStatus);
        args.putInt("progress", savedProgress);
        args.putInt("score", savedScore);
        args.putString("type", mediaType);
        sheet.setArguments(args);

        sheet.setOnSaveListener((status, progress, score) -> {
            ReaderActivity.PENDING_PROGRESS.remove(mediaId); // the user's manual edit wins
            savedStatus = status;
            savedScore = safeParseInt(score, 0);
            savedProgress = safeParseInt(progress, 0);

            if (totalChapters > 0 && savedProgress > totalChapters) {
                savedProgress = totalChapters;
                Feedback.info(this, "Max chapters reached");
            }

            if (isCurrentStatus(status) && totalChapters > 0 && savedProgress >= totalChapters) {
                savedProgress = totalChapters - 1;
            }

            updateTrackingUI();
            saveListProgressToApi();
        });

        sheet.show(getSupportFragmentManager(), "ListEditor");
    }

    private void saveListProgressToApi() {
        String token = getSharedPreferences("user", MODE_PRIVATE).getString("token", null);
        if (token == null || mediaId == -1) return;

        AniListApi.saveToList(DetailActivity.this, token, mediaId, savedProgress, mapStatusToApi(savedStatus), new AniListApi.ApiCallback() {
            @Override public void onSuccess(JSONObject response) {
                Feedback.success(DetailActivity.this, "Saved");
            }
            @Override public void onError(String error) {
                Feedback.error(DetailActivity.this, "Couldn't save your changes", "Retry", DetailActivity.this::saveListProgressToApi);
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
        new AlertDialog.Builder(this)
                .setTitle("Select Source")
                .setItems(options, (dialog, which) -> {
                    selectedSource = options[which];
                    sourceName.setText(selectedSource);
                    cachedChapters = null;
                    currentStart = 1;
                    loadChaptersFromSource();
                }).show();
    }

    /** The gear: make the current source the app-wide default. */
    private void confirmDefaultSource() {
        if ("Downloads".equals(selectedSource)) {
            Feedback.info(this, "Downloads is a library view, not a scraper source");
            return;
        }
        if (anime) {
            if (animeEpisodeController != null) animeEpisodeController.confirmDefaultSource();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Default source")
                .setMessage("Use " + selectedSource + " as your default reading source?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Yes", (d, w) -> {
                    Settings.setDefaultSource(this, selectedSource);
                    Feedback.success(this, selectedSource + " is now your default");
                })
                .show();
    }

    /** Lets the user search the source with a different title when the automatic match is wrong. */
    private void showWrongTitleDialog() {
        if (anime) {
            if (animeEpisodeController != null) animeEpisodeController.showSearchTitleDialog(currentTitle);
            return;
        }
        final EditText input = new EditText(this);
        input.setText(searchTitle);
        input.setSelection(input.getText().length());
        input.setSingleLine(true);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("Search the source by title")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Reset", (d, w) -> applySearchTitle(currentTitle))
                .setPositiveButton("Search", (d, w) -> {
                    String t = input.getText().toString().trim();
                    if (!t.isEmpty()) applySearchTitle(t);
                })
                .show();
    }

    private void applySearchTitle(String title) {
        searchTitle = title;
        selectedText.setText("Selected : " + searchTitle);
        cachedChapters = null;
        currentStart = 1;
        loadChaptersFromSource();
    }

    // ================= LOADER =================

    private void showLoader() {
        loaderOverlay.setVisibility(View.VISIBLE);
        chapterLoader.setVisibility(View.VISIBLE);
        chaptersGrid.removeAllViews();
        chaptersList.removeAllViews();
        rangeContainer.removeAllViews();
    }

    private void hideLoader() {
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
        readLabel.setText("WATCH");
        readIcon.setImageResource(R.drawable.ic_anime);

        // Reuse the Manga Read section's source selector, Continue card and list rows.
        chapterTools.setVisibility(View.VISIBLE);
        noSourceText.setVisibility(View.GONE);
        chaptersHeaderText.setText("Episodes");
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
            String cleaned = val.replaceAll("[^0-9.]", "");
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
