package com.example.manhwanest.player;

import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.net.Uri;
import android.content.pm.ActivityInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.util.Rational;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import com.example.manhwanest.R;
import com.example.manhwanest.scrapers.Subtitle;
import com.example.manhwanest.scrapers.Video;
import com.example.manhwanest.scrapers.VideoServer;
import com.example.manhwanest.scrapers.ShowResponse;
import com.example.manhwanest.scrapers.Episode;
import com.example.manhwanest.scrapers.ScraperCallback;
import com.example.manhwanest.scrapers.ParserNetwork;

import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import androidx.media3.common.util.UnstableApi;

import com.example.manhwanest.player.AnimePlayerEngine;
import com.example.manhwanest.player.AnimePlayerSourceManager;
import com.example.manhwanest.player.PlayerSourceResolution;
import com.example.manhwanest.player.PlayerTrackOption;
import com.example.manhwanest.player.ui.GestureFeedbackView;
import com.example.manhwanest.player.ui.PlayerControlsView;
import com.example.manhwanest.player.ui.PlayerErrorView;
import com.example.manhwanest.player.ui.PlayerSheet;
import com.example.manhwanest.player.ui.PlayerPromptView;
import com.example.manhwanest.player.ui.PlayerSettingsSheet;
import com.example.manhwanest.player.ui.PlayerSheets;
import com.example.manhwanest.player.ui.StatusPillView;
import com.example.manhwanest.player.ui.SubtitleController;
import com.example.manhwanest.player.ui.SubtitleSettingsSheet;

/** Full-screen Media3 player for migrated anime sources. */
@UnstableApi
public final class AnimePlayerActivity extends AppCompatActivity {
    public static final String EXTRA_VIDEO = "anime_player_video";
    public static final String EXTRA_SUBTITLES = "anime_player_subtitles";
    public static final String EXTRA_EPISODE_TITLE = "anime_player_episode_title";
    public static final String EXTRA_SERVER_NAME = "anime_player_server_name";
    public static final String EXTRA_SOURCE_NAME = "anime_player_source_name";
    public static final String EXTRA_SHOW_RESPONSE = "anime_player_show_response";
    public static final String EXTRA_EPISODE = "anime_player_episode";
    public static final String EXTRA_VIDEO_SERVER = "anime_player_video_server";
    public static final String EXTRA_SHOW_TITLE = "anime_player_show_title";
    public static final String EXTRA_SHOW_POSTER = "anime_player_show_poster";
    public static final String EXTRA_SHOW_BANNER = "anime_player_show_banner";
    public static final String EXTRA_SHOW_LOGO = "anime_player_show_logo";
    public static final String EXTRA_PAUSED_EPISODE_TITLE = "anime_player_paused_episode_title";
    public static final String EXTRA_PAUSED_EPISODE_DESCRIPTION = "anime_player_paused_episode_description";
    public static final String EXTRA_MAL_ID = "anime_player_mal_id";
    public static final String EXTRA_ANILIST_MEDIA_ID = "anime_player_anilist_media_id";
    public static final String EXTRA_ANILIST_EPISODE_COUNT = "anime_player_anilist_episode_count";
    public static final String EXTRA_ANIME_TITLES = "anime_player_anime_titles";

    private SaikouStyleLoadingOverlay cinematicLoadingOverlay;
    private SaikouStylePausedOverlay pausedInfoOverlay;
    private String showLogo = "";
    private String showBackdrop = "";
    private String pausedEpisodeTitle = "";
    private String pausedEpisodeDescription = "";
    private boolean hasRenderedFirstFrame = false;

    private PlayerView playerView;
    private ExoPlayer player;
    private SubtitleController subtitleController;
    private PlayerSheet activeSheet;
    private PlayerControlsView controls;
    private PlayerErrorView playbackErrorView;
    private PlayerPromptView startPrompt;
    private EpisodeProgressStore episodeStore;
    private int progressMediaId = -1;
    private String episodeNumberText = "";
    private long resumePillMs = 0L;
    private final Runnable positionSaver = new Runnable() {
        @Override public void run() {
            saveEpisodeProgress();
            mainHandler.postDelayed(this, 5000L);
        }
    };
    private StatusPillView statusPill;
    private boolean awaitingStartDecision = false;
    private boolean trackingChecked = false;
    private int trackingGeneration = 0;
    private int lastPromptedEpisode = -1;
    private Runnable trackingTimeout;
    private int navRequestId = 0;
    private final Set<String> failedServers = new HashSet<>();
    private AnimePlayerEngine playerEngine;
    private AnimePlayerSourceManager sourceManager;
    private TextView titleView;
    private Video video;
    private ArrayList<Subtitle> subtitles = new ArrayList<>();
    private String episodeTitle = "Anime";
    private String serverName = "";
    private String sourceName = "";
    private String showTitle = "Anime";
    private String showPoster = "";
    private long restorePosition = 0L;
    private boolean restorePlayWhenReady = true;
    private int malId = -1;
    private int episodeNumber = -1;
    private AniListPlaybackTracker aniListTracker;
    private Button skipButton;
    private Button autoSkipButton;
    private AlertDialog playbackErrorDialog;
    private long errorRecoveryPosition = 0L;
    private boolean errorRecoveryPlayWhenReady = true;
    private AniSkipRepository.SkipInterval activeSkipInterval;
    private List<AniSkipRepository.SkipInterval> skipIntervals = Collections.emptyList();
    private boolean skipFetchStarted = false;
    private int skipFetchAttempts = 0;
    private long nextSkipRetryAtMs = 0L;
    private final Set<String> autoSkippedIntervals = new HashSet<>();
    private boolean autoSkipEnabled = true;
    private ImageView muteButton;
    private Button autoNextButton;
    private ImageView lockButton;
    private ImageView unlockButton;
    private int totalEpisodes = 0;
    private boolean neighborsKnown = false;
    private boolean hasNextEpisode = false;
    private boolean startedMessageShown = false;
    private FrameLayout rootLayout;
    private LinearLayout topActionsLayout;
    private LinearLayout playbackActionsLayout;
    private TextView gestureOverlay;
    private AudioManager audioManager;
    private boolean controlsLocked = false;
    private boolean inPictureInPicture = false;
    private static final int GESTURE_NONE = 0;
    private static final int GESTURE_BRIGHTNESS = 1;
    private static final int GESTURE_VOLUME = 2;
    private static final int GESTURE_SEEK = 3;
    private long gestureStartPosition;
    private long gestureSeekTarget;
    private GestureFeedbackView gestureFeedback;
    private int activeVerticalGesture = GESTURE_NONE;
    private float gestureStartX;
    private float gestureStartY;
    private float gestureStartBrightness = 0.5f;
    private int gestureStartVolume;
    private final Runnable hideGestureOverlay = () -> {
        if (gestureOverlay != null) gestureOverlay.setVisibility(View.GONE);
    };
    private boolean autoNextEnabled = true;
    private boolean nextEpisodeLoading = false;
    private float lastNonMutedVolume = 1.0f;
    private static final String PLAYER_PREFS = "manganest_player_preferences";
    private static final String PREF_AUTO_NEXT = "auto_next_enabled";
    private static final String PREF_AUTO_SKIP = "auto_skip_enabled";
    private static final String PREF_MUTED = "player_muted";
    private static final String PREF_LAST_VOLUME = "player_last_volume";
    private static final String PREF_DEFAULT_SPEED = "default_playback_speed";
    private static final String PREF_ORIENTATION = "orientation_mode";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable pausedInfoRunnable = () -> {
        if (player == null || player.isPlaying() || !hasRenderedFirstFrame
                || player.getPlaybackState() == Player.STATE_ENDED || inPictureInPicture
                || isFinishing() || isDestroyed() || pausedInfoOverlay == null) return;
        if (controls != null) controls.hideImmediately();
        pausedInfoOverlay.show(showLogo, pausedEpisodeTitle, pausedEpisodeDescription);
    };
    private final ExecutorService skipExecutor = Executors.newSingleThreadExecutor();
    private final Runnable skipTicker = new Runnable() {
        @Override public void run() {
            requestSkipTimesIfNeeded();
            updateSkipButton();
            if (aniListTracker != null && player != null) {
                aniListTracker.onPlaybackPosition(player.getCurrentPosition(), player.getDuration());
            }
            if (player != null) mainHandler.postDelayed(this, 400L);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // This Activity is the dedicated immersive player: enter landscape fullscreen automatically.
        applyOrientationMode(getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE)
                .getInt(PREF_ORIENTATION, PlayerSettingsSheet.ORIENTATION_LANDSCAPE));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(android.graphics.Color.BLACK);
        getWindow().setNavigationBarColor(android.graphics.Color.BLACK);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);

        video = (Video) getIntent().getSerializableExtra(EXTRA_VIDEO);
        episodeTitle = getIntent().getStringExtra(EXTRA_EPISODE_TITLE);
        if (episodeTitle == null) episodeTitle = "Anime";
        serverName = getIntent().getStringExtra(EXTRA_SERVER_NAME);
        if (serverName == null) serverName = "";
        sourceName = getIntent().getStringExtra(EXTRA_SOURCE_NAME);
        if (sourceName == null) sourceName = "";
        showTitle = getIntent().getStringExtra(EXTRA_SHOW_TITLE);
        if (showTitle == null) showTitle = "Anime";
        showPoster = getIntent().getStringExtra(EXTRA_SHOW_POSTER);
        if (showPoster == null) showPoster = "";
        showLogo = getIntent().getStringExtra(EXTRA_SHOW_LOGO);
        if (showLogo == null) showLogo = "";
        showBackdrop = getIntent().getStringExtra(EXTRA_SHOW_BANNER);
        if (showBackdrop == null) showBackdrop = "";
        pausedEpisodeTitle = getIntent().getStringExtra(EXTRA_PAUSED_EPISODE_TITLE);
        if (pausedEpisodeTitle == null || pausedEpisodeTitle.trim().isEmpty()) pausedEpisodeTitle = episodeTitle;
        pausedEpisodeDescription = getIntent().getStringExtra(EXTRA_PAUSED_EPISODE_DESCRIPTION);
        if (pausedEpisodeDescription == null) pausedEpisodeDescription = "";

        android.content.SharedPreferences playerPrefs = getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE);
        autoNextEnabled = playerPrefs.getBoolean(PREF_AUTO_NEXT, true);
        autoSkipEnabled = playerPrefs.getBoolean(PREF_AUTO_SKIP, true);
        lastNonMutedVolume = playerPrefs.getFloat(PREF_LAST_VOLUME, 1.0f);
        if (lastNonMutedVolume <= 0.001f) lastNonMutedVolume = 1.0f;

        malId = getIntent().getIntExtra(EXTRA_MAL_ID, -1);
        int aniListMediaId = getIntent().getIntExtra(EXTRA_ANILIST_MEDIA_ID, -1);
        progressMediaId = aniListMediaId;
        episodeStore = new EpisodeProgressStore(this);
        int aniListEpisodeCount = getIntent().getIntExtra(EXTRA_ANILIST_EPISODE_COUNT, 0);
        totalEpisodes = aniListEpisodeCount;
        if (aniListMediaId > 0) {
            aniListTracker = new AniListPlaybackTracker(this, aniListMediaId, aniListEpisodeCount);
            aniListTracker.setListener(new AniListPlaybackTracker.Listener() {
                @Override public void onEpisodeSaved(int episode, String status) {
                    showStatusPill(StatusPillView.KIND_SUCCESS, "COMPLETED".equals(status)
                            ? "Anime marked completed on AniList"
                            : "Episode " + episode + " marked complete");
                }
                @Override public void onSignInNeeded() {
                    showStatusPill(StatusPillView.KIND_WARNING, getString(R.string.p5_sign_in_to_anilist_to_sync_progress));
                }
            });
        }
        Object showObject = getIntent().getSerializableExtra(EXTRA_SHOW_RESPONSE);
        Object episodeObject = getIntent().getSerializableExtra(EXTRA_EPISODE);
        Object serverObject = getIntent().getSerializableExtra(EXTRA_VIDEO_SERVER);
        if (episodeObject instanceof Episode) {
            episodeNumber = parseEpisodeNumber(((Episode) episodeObject).getNumber());
            String numberText = ((Episode) episodeObject).getNumber();
            episodeNumberText = numberText == null ? "" : numberText;
            if (aniListTracker != null) aniListTracker.onEpisodeChanged(episodeNumber);
        }
        ParserNetwork.INSTANCE.initialize(getApplicationContext());
        if (video != null && showObject instanceof ShowResponse && episodeObject instanceof Episode
                && serverObject instanceof VideoServer && !sourceName.isEmpty()) {
            ParserNetwork.INSTANCE.initialize(getApplicationContext());
            ArrayList<String> titleCandidates = getIntent().getStringArrayListExtra(EXTRA_ANIME_TITLES);
            sourceManager = new AnimePlayerSourceManager(sourceName,
                    (ShowResponse) showObject, (Episode) episodeObject, (VideoServer) serverObject,
                    video, titleCandidates == null ? Collections.emptyList() : titleCandidates);
        }

        Object rawSubtitles = getIntent().getSerializableExtra(EXTRA_SUBTITLES);
        if (rawSubtitles instanceof ArrayList<?>) {
            for (Object item : (ArrayList<?>) rawSubtitles) {
                if (item instanceof Subtitle) subtitles.add((Subtitle) item);
            }
        }

        if (video == null || video.getFile() == null || video.getFile().getUrl() == null) {
            Toast.makeText(this, getString(R.string.p5_invalid_video_url), Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        if (savedInstanceState != null) {
            restorePosition = savedInstanceState.getLong("position", 0L);
            restorePlayWhenReady = savedInstanceState.getBoolean("play_when_ready", true);
        }

        FrameLayout root = new FrameLayout(this);
        rootLayout = root;
        root.setBackgroundColor(android.graphics.Color.BLACK);

        playerView = new PlayerView(this);
        // MangaNest draws its own controls (PlayerControlsView); the stock controller stays off.
        playerView.setUseController(false);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        root.addView(playerView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        controls = new PlayerControlsView(this);
        controls.setListener(new PlayerControlsView.Listener() {
            @Override public void onBack() { getOnBackPressedDispatcher().onBackPressed(); }
            @Override public void onPreviousEpisode() { navigateEpisode(-1); }
            @Override public void onNextEpisode() { navigateEpisode(1); }
            @Override public void onShowEpisodes() { showEpisodePanel(); }
            @Override public void onControlsVisibilityChanged(boolean visible) {
                // Keep the skip and status pills attached to the bottom controls: drop them when they hide.
                if (statusPill != null) {
                    android.animation.ObjectAnimator.ofFloat(statusPill, View.TRANSLATION_Y,
                            visible ? 0f : dp(72)).setDuration(200L).start();
                }
                if (skipButton == null) return;
                android.animation.ObjectAnimator.ofFloat(skipButton, View.TRANSLATION_Y,
                        visible ? 0f : dp(72)).setDuration(200L).start();
            }
        });
        root.addView(controls, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        gestureFeedback = new GestureFeedbackView(this);
        root.addView(gestureFeedback, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        updateControlsHeader();

        titleView = new TextView(this);
        titleView.setText(showTitle + " · " + episodeTitle + (serverName.isEmpty() ? "" : "  ·  " + serverName));
        titleView.setTextColor(android.graphics.Color.WHITE);
        titleView.setTextSize(14);
        titleView.setMaxLines(1);
        titleView.setPadding(dp(16), dp(12), dp(8), dp(12));
        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        titleParams.rightMargin = dp(310);
        // The title now lives in PlayerControlsView's header (see updateControlsHeader()).

        LinearLayout actions = new LinearLayout(this);
        topActionsLayout = actions;
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        int[] actionIcons = {
                R.drawable.ic_pl_source, R.drawable.ic_pl_server, R.drawable.ic_pl_subtitles,
                R.drawable.ic_pl_audio, R.drawable.ic_pl_quality, R.drawable.ic_pl_speed,
                R.drawable.ic_pl_settings, R.drawable.ic_pl_pip
        };
        String[] actionDescriptions = {
                "Source", "Server", "Subtitles", "Audio", "Quality", getString(R.string.p5_playback_speed),
                "Settings", "Picture in picture"
        };
        View.OnClickListener[] actionListeners = {
                v -> showSourcePicker(),
                v -> showServerPicker(),
                v -> showTrackPicker(C.TRACK_TYPE_TEXT, "Subtitles", true),
                v -> showTrackPicker(C.TRACK_TYPE_AUDIO, getString(R.string.p5_audio_tracks), false),
                v -> showQualityPicker(),
                v -> showSpeedSheet(),
                v -> showSettingsSheet(),
                v -> enterPictureInPictureManually()
        };
        for (int i = 0; i < actionIcons.length; i++) {
            ImageView button = makeIconButton(actionIcons[i], actionDescriptions[i]);
            button.setOnClickListener(actionListeners[i]);
            LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(dp(44), dp(44));
            buttonParams.setMargins(dp(2), dp(4), dp(2), 0);
            actions.addView(button, buttonParams);
        }
        FrameLayout.LayoutParams actionsParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        actionsParams.setMargins(0, dp(4), dp(4), 0);
        controls.setTopActions(actions);

        // Compact playback settings row; the final visual design can be refined by Claude later.
        LinearLayout playbackActions = new LinearLayout(this);
        playbackActionsLayout = playbackActions;
        playbackActions.setOrientation(LinearLayout.HORIZONTAL);
        playbackActions.setGravity(Gravity.END);
        muteButton = makeIconButton(R.drawable.ic_pl_volume_up, getString(R.string.p5_mute));
        muteButton.setOnClickListener(v -> toggleMute());
        muteButton.setOnLongClickListener(v -> { showVolumeDialog(); return true; });
        playbackActions.addView(muteButton, new LinearLayout.LayoutParams(dp(44), dp(44)));

        autoNextButton = new Button(this);
        autoNextButton.setAllCaps(false);
        autoNextButton.setTextSize(10);
        autoNextButton.setMinWidth(0);
        autoNextButton.setPadding(dp(6), 0, dp(6), 0);
        autoNextButton.setTextColor(android.graphics.Color.WHITE);
        autoNextButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xCC242424));
        autoNextButton.setOnClickListener(v -> {
            autoNextEnabled = !autoNextEnabled;
            getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE).edit()
                    .putBoolean(PREF_AUTO_NEXT, autoNextEnabled).apply();
            updateAutoNextButton();
        });
        LinearLayout.LayoutParams autoNextParams = new LinearLayout.LayoutParams(dp(116), dp(40));
        autoNextParams.leftMargin = dp(4);
        // Auto-next now lives in the Settings sheet.

        autoSkipButton = new Button(this);
        autoSkipButton.setAllCaps(false);
        autoSkipButton.setTextSize(10);
        autoSkipButton.setMinWidth(0);
        autoSkipButton.setPadding(dp(6), 0, dp(6), 0);
        autoSkipButton.setTextColor(android.graphics.Color.WHITE);
        autoSkipButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xCC242424));
        autoSkipButton.setOnClickListener(v -> {
            autoSkipEnabled = !autoSkipEnabled;
            getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE).edit()
                    .putBoolean(PREF_AUTO_SKIP, autoSkipEnabled).apply();
            updateAutoSkipButton();
            if (autoSkipEnabled) updateSkipButton();
        });
        LinearLayout.LayoutParams autoSkipParams = new LinearLayout.LayoutParams(dp(126), dp(40));
        autoSkipParams.leftMargin = dp(4);
        // Auto-skip now lives in the Settings sheet.

        lockButton = makeIconButton(R.drawable.ic_pl_lock, getString(R.string.p5_lock_controls));
        lockButton.setOnClickListener(v -> lockPlayerControls());
        LinearLayout.LayoutParams lockParams = new LinearLayout.LayoutParams(dp(44), dp(44));
        lockParams.leftMargin = dp(4);
        playbackActions.addView(lockButton, lockParams);
        FrameLayout.LayoutParams playbackActionsParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        playbackActionsParams.setMargins(0, dp(50), dp(4), 0);
        controls.setBottomActions(playbackActions);
        updateAutoNextButton();
        updateAutoSkipButton();
        updateMuteButton(0f);

        // Gesture feedback is intentionally minimal; Claude can redesign this overlay later.
        gestureOverlay = new TextView(this);
        gestureOverlay.setTextColor(android.graphics.Color.WHITE);
        gestureOverlay.setTextSize(16);
        gestureOverlay.setGravity(Gravity.CENTER);
        gestureOverlay.setPadding(dp(18), dp(12), dp(18), dp(12));
        gestureOverlay.setBackgroundColor(0xCC161616);
        gestureOverlay.setVisibility(View.GONE);
        FrameLayout.LayoutParams gestureOverlayParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        root.addView(gestureOverlay, gestureOverlayParams);

        unlockButton = makeIconButton(R.drawable.ic_pl_unlock, getString(R.string.p5_unlock_controls));
        unlockButton.setBackground(circleBackground(0x99000000, 0xCC000000));
        unlockButton.setVisibility(View.GONE);
        unlockButton.setOnClickListener(v -> unlockPlayerControls());
        FrameLayout.LayoutParams unlockParams = new FrameLayout.LayoutParams(
                dp(44), dp(44), Gravity.CENTER);
        root.addView(unlockButton, unlockParams);

        skipButton = new Button(this);
        skipButton.setText(getString(R.string.p5_skip));
        skipButton.setAllCaps(false);
        skipButton.setTextSize(14);
        skipButton.setTextColor(new android.content.res.ColorStateList(
                new int[][] { { android.R.attr.state_pressed }, {} },
                new int[] { com.example.manhwanest.ui.theme.AppArgb.NAV_BG, com.example.manhwanest.ui.theme.AppArgb.TEXT_PRIMARY }));
        skipButton.setTypeface(com.example.manhwanest.ui.theme.AppFonts.bold);
        skipButton.setMinWidth(0);
        skipButton.setMinHeight(0);
        skipButton.setStateListAnimator(null);
        skipButton.setPadding(dp(18), 0, dp(12), 0);
        skipButton.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_pl_next, 0);
        skipButton.setCompoundDrawablePadding(dp(6));
        skipButton.setCompoundDrawableTintList(new android.content.res.ColorStateList(
                new int[][] { { android.R.attr.state_pressed }, {} },
                new int[] { com.example.manhwanest.ui.theme.AppArgb.NAV_BG, com.example.manhwanest.ui.theme.AppArgb.ORANGE }));
        // Clear fill with a white outline; fills orange while pressed.
        android.graphics.drawable.GradientDrawable skipIdle = new android.graphics.drawable.GradientDrawable();
        skipIdle.setColor(0x40000000);
        skipIdle.setCornerRadius(dp(10));
        skipIdle.setStroke(dp(2), com.example.manhwanest.ui.theme.AppArgb.TEXT_PRIMARY);
        android.graphics.drawable.GradientDrawable skipDown = new android.graphics.drawable.GradientDrawable();
        skipDown.setColor(com.example.manhwanest.ui.theme.AppArgb.ORANGE);
        skipDown.setCornerRadius(dp(10));
        skipDown.setStroke(dp(2), com.example.manhwanest.ui.theme.AppArgb.ORANGE);
        android.graphics.drawable.StateListDrawable skipBg = new android.graphics.drawable.StateListDrawable();
        skipBg.addState(new int[] { android.R.attr.state_pressed }, skipDown);
        skipBg.addState(new int[] {}, skipIdle);
        skipButton.setBackground(skipBg);
        skipButton.setVisibility(View.GONE);
        skipButton.setOnClickListener(v -> {
            if (player == null || activeSkipInterval == null) return;
            long target = activeSkipInterval.getEndTimeMs() + 250L;
            if (player.getDuration() > 0L) target = Math.min(target, player.getDuration());
            autoSkippedIntervals.add(skipIntervalKey(activeSkipInterval));
            player.seekTo(target);
            activeSkipInterval = null;
            setSkipVisible(false);
        });
        // Bottom-left, sitting just above the seek bar (never centred over the video).
        FrameLayout.LayoutParams skipParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, dp(40), Gravity.BOTTOM | Gravity.START);
        skipParams.bottomMargin = dp(104);
        skipParams.leftMargin = dp(24);
        root.addView(skipButton, skipParams);

        setContentView(root);

        cinematicLoadingOverlay = new SaikouStyleLoadingOverlay(this);

        root.addView(cinematicLoadingOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        String showArtwork = showBackdrop;
        if (showArtwork == null || showArtwork.trim().isEmpty()) showArtwork = showPoster;
        cinematicLoadingOverlay.show(showTitle, showArtwork, showLogo);
        statusPill = new StatusPillView(this);
        FrameLayout.LayoutParams pillParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.START);
        pillParams.bottomMargin = dp(156);
        pillParams.leftMargin = dp(24);
        root.addView(statusPill, pillParams);
        playbackErrorView = new PlayerErrorView(this);
        root.addView(playbackErrorView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        startPrompt = new PlayerPromptView(this);
        root.addView(startPrompt, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        pausedInfoOverlay = new SaikouStylePausedOverlay(this);
        pausedInfoOverlay.setOnClickListener(v -> {
            mainHandler.removeCallbacks(pausedInfoRunnable);
            pausedInfoOverlay.hide();
            if (controls != null) controls.show();
            schedulePausedInfoScreen();
        });
        root.addView(pausedInfoOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        playerView.setContentDescription(getString(R.string.p5_video_player));

        GestureDetector gestures = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(MotionEvent event) { return true; }
                    @Override public boolean onDoubleTap(MotionEvent event) {
                        if (player == null || controlsLocked || inPictureInPicture) return false;
                        long delta = event.getX() < playerView.getWidth() / 2f ? -10_000L : 10_000L;
                        long target = Math.max(0L, player.getCurrentPosition() + delta);
                        if (player.getDuration() > 0) target = Math.min(target, player.getDuration());
                        player.seekTo(target);
                        controls.showSeekFeedback(delta > 0, 10);
                        return true;
                    }
                    @Override public boolean onSingleTapConfirmed(MotionEvent event) {
                        if (playerView == null || controlsLocked || inPictureInPicture) return false;
                        controls.toggle();
                        return true;
                    }
                });
        playerView.setOnTouchListener((v, event) -> {
            if (controlsLocked || inPictureInPicture) return true;
            gestures.onTouchEvent(event);
            handleVerticalGesture(event);
            return true;
        });

        hideSystemBars();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (video != null && player == null) initializePlayer();
    }

    private void initializePlayer() {
        player = new ExoPlayer.Builder(this).build();
        playerEngine = new AnimePlayerEngine(this, player);
        boolean muted = getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE).getBoolean(PREF_MUTED, false);
        playerEngine.setVolume(muted ? 0f : lastNonMutedVolume);
        updateMuteButton(playerEngine.volume());
        playerEngine.setPlaybackSpeed(getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE)
                .getFloat(PREF_DEFAULT_SPEED, 1f));
        playerView.setPlayer(player);
        subtitleController = new SubtitleController(this, playerView);
        subtitleController.attach(player);
        controls.bind(player);
        controls.show();
        updateControlsHeader();
        refreshEpisodeNav();
        player.addListener(new Player.Listener() {
            @Override
            public void onRenderedFirstFrame() {
                hasRenderedFirstFrame = true;
                if (cinematicLoadingOverlay != null) {
                    cinematicLoadingOverlay.hideImmediately();
                }
                if (playbackErrorView != null) playbackErrorView.hide();
                maybeShowStartedMessage();
                requestSkipTimesIfNeeded();
                if (player != null && !player.isPlaying()) schedulePausedInfoScreen();
            }
            @Override public void onPlayerError(PlaybackException error) {
                errorRecoveryPosition = Math.max(0L, player == null ? restorePosition : player.getCurrentPosition());
                errorRecoveryPlayWhenReady = player != null && player.getPlayWhenReady();
                restorePosition = errorRecoveryPosition;
                restorePlayWhenReady = errorRecoveryPlayWhenReady;
                android.util.Log.e("MangaNest-Player", "Playback failed at "
                        + errorRecoveryPosition + "ms: " + error.getErrorCodeName(), error);
                showPlaybackErrorDialog(error);
            }
            @Override public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    if (playbackErrorView != null) playbackErrorView.hide();
                    requestSkipTimesIfNeeded();
                    if (player != null && !player.isPlaying()) schedulePausedInfoScreen();
                }
                if (playbackState == Player.STATE_ENDED) {
                    mainHandler.removeCallbacks(pausedInfoRunnable);
                    if (pausedInfoOverlay != null) pausedInfoOverlay.hide();
                    if (player != null && episodeStore != null && player.getDuration() > 0L) {
                        episodeStore.save(progressScope(), episodeNumberText, player.getDuration(), player.getDuration());
                        episodeStore.markWatched(progressScope(), episodeNumberText);   // finished = watched
                    }
                    if (aniListTracker != null && player != null) {
                        aniListTracker.onPlaybackPosition(player.getCurrentPosition(), player.getDuration());
                    }
                    if (isLastEpisode()) {
                        showStatusPill(StatusPillView.KIND_SUCCESS, "Anime completed · " + showTitle);
                    } else if (autoNextEnabled) {
                        startNextCountdown();
                    }
                } else {
                    cancelNextCountdown();   // replayed, sought back or changed episode
                }
                updateSkipButton();
                updatePictureInPictureParams();
            }
            @Override public void onTimelineChanged(androidx.media3.common.Timeline timeline, int reason) {
                // Some streams report their duration only after the timeline is prepared.
                requestSkipTimesIfNeeded();
            }
            @Override public void onIsPlayingChanged(boolean isPlaying) {
                updatePictureInPictureParams();
                if (isPlaying) {
                    mainHandler.removeCallbacks(pausedInfoRunnable);
                    if (pausedInfoOverlay != null) pausedInfoOverlay.hide();
                } else {
                    schedulePausedInfoScreen();
                }
            }
            @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize videoSize) {
                updatePictureInPictureParams();
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,
                                                          Player.PositionInfo newPosition, int reason) {
                updateSkipButton();
            }
        });
        // AniList decides whether to ask "Start/Continue watching?". Stay paused until it answers
        // (at most a few seconds); resumed sessions never pause for the question.
        boolean askTracking = aniListTracker != null && !trackingChecked && aniListTracker.canTrack();
        boolean gate = askTracking && restorePosition <= 1000L;
        awaitingStartDecision = gate;
        long startAt = restorePosition;
        if (startAt <= 0L && episodeStore != null) {
            long saved = episodeStore.resumePosition(progressScope(), episodeNumberText);
            if (saved > 0L) {
                startAt = saved;
                resumePillMs = saved;
            }
        }
        playerEngine.replaceMedia(video, subtitles, startAt, restorePlayWhenReady && !gate);
        if (askTracking) runTrackingCheck(gate);
        updatePictureInPictureParams();
        mainHandler.removeCallbacks(skipTicker);
        mainHandler.post(skipTicker);
        mainHandler.removeCallbacks(positionSaver);
        mainHandler.postDelayed(positionSaver, 5000L);
    }

    private void schedulePausedInfoScreen() {
        mainHandler.removeCallbacks(pausedInfoRunnable);
        if (!hasRenderedFirstFrame || player == null || player.isPlaying()
                || player.getPlaybackState() == Player.STATE_ENDED || inPictureInPicture
                || isFinishing() || isDestroyed()) return;
        mainHandler.postDelayed(pausedInfoRunnable, 10_000L);
    }

    /** Plain-language explanation of why playback failed, with a hint for what to try. */
    private static String friendlyErrorMessage(PlaybackException error) {
        if (error == null) return "The stream couldn't continue. Your position has been saved.";
        switch (error.errorCode) {
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED:
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT:
            case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS:
                return "Couldn't reach the stream. Check your connection, or try another server.";
            case PlaybackException.ERROR_CODE_DECODER_INIT_FAILED:
            case PlaybackException.ERROR_CODE_DECODING_FAILED:
                return "This device couldn't decode the video. Try another server.";
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED:
                return "The stream data looks broken. Try another server.";
            default:
                return "The stream couldn't continue. Your position has been saved.";
        }
    }

    /** Error panel with Retry / Switch server / Back; the failed position is kept for Retry. */
    private void showPlaybackErrorDialog(PlaybackException error) {
        if (isFinishing() || isDestroyed() || playbackErrorView == null) return;
        if (cinematicLoadingOverlay != null) cinematicLoadingOverlay.setBusy(false);
        if (controls != null) controls.hideImmediately();
        playbackErrorView.show(friendlyErrorMessage(error),
                error == null ? "UNKNOWN" : error.getErrorCodeName(),
                new PlayerErrorView.Host() {
                    @Override public void onRetry() {
                        playbackErrorView.hide();
                        if (cinematicLoadingOverlay != null) cinematicLoadingOverlay.setBusy(true);
                        retryPlayback();
                    }
                    @Override public void onSwitchServer() { showServerSheet(); }
                    @Override public void onBack() { getOnBackPressedDispatcher().onBackPressed(); }
                });
    }

    /** Re-prepare the current media item without resolving or switching sources. */
    private void retryPlayback() {
        if (player == null || isFinishing() || isDestroyed()) return;
        restorePosition = errorRecoveryPosition;
        restorePlayWhenReady = errorRecoveryPlayWhenReady;
        try {
            player.seekTo(errorRecoveryPosition);
            player.prepare();
            player.setPlayWhenReady(errorRecoveryPlayWhenReady);
        } catch (RuntimeException retryError) {
            android.util.Log.e("MangaNest-Player", "Could not retry current stream", retryError);
            showPlaybackErrorDialog(null);
        }
    }

    private android.animation.ValueAnimator nextCountdown;
    private android.view.View nextCountdownView;

    /** Five-second ring before the next episode; tapping it cancels. */
    private void startNextCountdown() {
        cancelNextCountdown();
        if (inPictureInPicture) { startAutoNextEpisode(); return; }
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(12), dp(18), dp(12));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xE6161616);
        bg.setCornerRadius(dp(16));
        card.setBackground(bg);
        com.google.android.material.progressindicator.CircularProgressIndicator ring =
                new com.google.android.material.progressindicator.CircularProgressIndicator(this);
        ring.setIndicatorSize(dp(32));
        ring.setMax(1000);
        card.addView(ring);
        android.widget.TextView label = new android.widget.TextView(this);
        label.setText(getString(R.string.p5_next_episode_tap_to_cancel));
        label.setTextColor(android.graphics.Color.WHITE);
        label.setPadding(dp(12), 0, 0, 0);
        card.addView(label);
        card.setOnClickListener(v -> cancelNextCountdown());
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                -2, -2, Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, dp(32), dp(88));
        ((android.view.ViewGroup) findViewById(android.R.id.content)).addView(card, lp);
        nextCountdownView = card;
        nextCountdown = android.animation.ValueAnimator.ofInt(0, 1000);
        nextCountdown.setDuration(5000L);
        nextCountdown.setInterpolator(new android.view.animation.LinearInterpolator());
        nextCountdown.addUpdateListener(a -> ring.setProgress((int) a.getAnimatedValue()));
        nextCountdown.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (nextCountdown != animation) return;   // cancelled
                cancelNextCountdown();
                startAutoNextEpisode();
            }
        });
        nextCountdown.start();
    }

    private void cancelNextCountdown() {
        android.animation.ValueAnimator running = nextCountdown;
        nextCountdown = null;
        if (running != null) running.cancel();
        if (nextCountdownView != null) {
            ((android.view.ViewGroup) nextCountdownView.getParent()).removeView(nextCountdownView);
            nextCountdownView = null;
        }
    }

    private void startAutoNextEpisode() {
        if (nextEpisodeLoading || player == null || isFinishing() || isDestroyed()) return;
        if (sourceManager == null) return;
        nextEpisodeLoading = true;
        if (autoNextButton != null) {
            autoNextButton.setEnabled(false);
            autoNextButton.setText(getString(R.string.p5_loading_next));
        }
        sourceManager.loadNextEpisode(new ScraperCallback<PlayerSourceResolution>() {
            @Override public void onSuccess(PlayerSourceResolution result) {
                if (isFinishing() || isDestroyed()) return;
                nextEpisodeLoading = false;
                if (autoNextButton != null) autoNextButton.setEnabled(true);
                updateAutoNextButton();
                applyResolution(result, 0L, true);
            }

            @Override public void onError(Throwable error) {
                if (isFinishing() || isDestroyed()) return;
                nextEpisodeLoading = false;
                if (autoNextButton != null) autoNextButton.setEnabled(true);
                updateAutoNextButton();
                showInfoSheet("Couldn't load the next episode", safeMessage(error));
            }
        });
    }

    private void updateAutoNextButton() {
        if (autoNextButton != null) autoNextButton.setText("Auto-next: " + (autoNextEnabled ? "ON" : "OFF"));
    }

    private void updateMuteButton(float volume) {
        if (muteButton == null) return;
        boolean muted = volume <= 0.001f;
        muteButton.setImageResource(muted ? R.drawable.ic_pl_volume_off : R.drawable.ic_pl_volume_up);
        muteButton.setContentDescription(muted ? getString(R.string.p5_unmute) : getString(R.string.p5_mute));
    }

    private void toggleMute() {
        if (playerEngine == null) return;
        android.content.SharedPreferences prefs = getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE);
        float current = playerEngine.volume();
        boolean muted = current > 0.001f;
        if (muted) {
            lastNonMutedVolume = current;
            playerEngine.setVolume(0f);
        } else {
            if (lastNonMutedVolume <= 0.001f) lastNonMutedVolume = 1.0f;
            playerEngine.setVolume(lastNonMutedVolume);
        }
        prefs.edit().putBoolean(PREF_MUTED, muted)
                .putFloat(PREF_LAST_VOLUME, lastNonMutedVolume).apply();
        updateMuteButton(playerEngine.volume());
    }

    /** Long-press the mute button to set the ExoPlayer software volume. */
    private void showVolumeDialog() {
        if (playerEngine == null) return;
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(22), dp(12), dp(22), dp(4));
        TextView value = new TextView(this);
        value.setText("Volume " + Math.round(playerEngine.volume() * 100f) + "%");
        value.setTextColor(android.graphics.Color.WHITE);
        content.addView(value);
        SeekBar slider = new SeekBar(this);
        slider.setMax(100);
        slider.setProgress(Math.round(playerEngine.volume() * 100f));
        content.addView(slider);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.p5_player_volume))
                .setView(content)
                .setPositiveButton(getString(R.string.p5_done), null)
                .create();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser || playerEngine == null) return;
                float newVolume = progress / 100f;
                playerEngine.setVolume(newVolume);
                if (newVolume > 0.001f) lastNonMutedVolume = newVolume;
                getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE).edit()
                        .putBoolean(PREF_MUTED, newVolume <= 0.001f)
                        .putFloat(PREF_LAST_VOLUME, lastNonMutedVolume).apply();
                value.setText("Volume " + progress + "%");
                updateMuteButton(newVolume);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        dialog.show();
    }

    /** Locks playback controls while leaving a single unlock affordance on screen. */
    private void lockPlayerControls() {
        if (inPictureInPicture || controlsLocked) return;
        positionUnlockButtonOverLock();
        controlsLocked = true;
        if (titleView != null) titleView.setVisibility(View.GONE);
        if (topActionsLayout != null) topActionsLayout.setVisibility(View.GONE);
        if (playbackActionsLayout != null) playbackActionsLayout.setVisibility(View.GONE);
        if (skipButton != null) skipButton.setVisibility(View.GONE);
        if (gestureOverlay != null) gestureOverlay.setVisibility(View.GONE);
        if (controls != null) controls.setLocked(true);
        if (gestureFeedback != null) gestureFeedback.hideNow();
        if (unlockButton != null) unlockButton.setVisibility(View.VISIBLE);
    }

    /** Puts the Unlock button exactly where the Lock button was, so one spot toggles both. */
    private void positionUnlockButtonOverLock() {
        if (lockButton == null || unlockButton == null || !(unlockButton.getParent() instanceof View)) return;
        View parent = (View) unlockButton.getParent();
        if (lockButton.getWidth() <= 0 || lockButton.getHeight() <= 0 || parent.getWidth() <= 0) return;
        int[] lockLocation = new int[2];
        int[] parentLocation = new int[2];
        lockButton.getLocationInWindow(lockLocation);
        parent.getLocationInWindow(parentLocation);
        int width = lockButton.getWidth();
        int height = lockButton.getHeight();
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                width, height, Gravity.TOP | Gravity.START);
        params.leftMargin = Math.max(0, Math.min(parent.getWidth() - width, lockLocation[0] - parentLocation[0]));
        params.topMargin = Math.max(0, Math.min(parent.getHeight() - height, lockLocation[1] - parentLocation[1]));
        unlockButton.setLayoutParams(params);
    }

    private void unlockPlayerControls() {
        controlsLocked = false;
        if (unlockButton != null) unlockButton.setVisibility(View.GONE);
        if (titleView != null) titleView.setVisibility(View.VISIBLE);
        if (topActionsLayout != null) topActionsLayout.setVisibility(View.VISIBLE);
        if (playbackActionsLayout != null) playbackActionsLayout.setVisibility(View.VISIBLE);
        if (controls != null) controls.setLocked(false);
        updateSkipButton();
        if (controls != null) controls.show();
    }

    /**
     * Vertical swipe on the left half adjusts this window's brightness; on the right half
     * adjusts Android media volume. The central area is reserved for normal player gestures.
     */
    private boolean handleVerticalGesture(MotionEvent event) {
        if (playerView == null || audioManager == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                gestureStartX = event.getX();
                gestureStartY = event.getY();
                activeVerticalGesture = GESTURE_NONE;
                return false;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - gestureStartX;
                float dy = event.getY() - gestureStartY;
                if (activeVerticalGesture == GESTURE_NONE && player != null
                        && Math.abs(dx) >= dp(24) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    activeVerticalGesture = GESTURE_SEEK;
                    gestureStartPosition = player.getCurrentPosition();
                }
                if (activeVerticalGesture == GESTURE_SEEK) {
                    updateSeekGesture(dx);
                    return true;
                }
                if (activeVerticalGesture == GESTURE_NONE) {
                    if (Math.abs(dy) < dp(12) || Math.abs(dy) < Math.abs(dx) * 1.25f) return false;
                    float xRatio = gestureStartX / Math.max(1f, playerView.getWidth());
                    if (xRatio <= 0.38f) {
                        activeVerticalGesture = GESTURE_BRIGHTNESS;
                        float current = getWindow().getAttributes().screenBrightness;
                        gestureStartBrightness = current < 0f ? 0.5f : current;
                    } else if (xRatio >= 0.62f) {
                        activeVerticalGesture = GESTURE_VOLUME;
                        gestureStartVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                    } else {
                        return false;
                    }
                }
                float fraction = (gestureStartY - event.getY()) / Math.max(1f, playerView.getHeight());
                if (activeVerticalGesture == GESTURE_BRIGHTNESS) {
                    float brightness = Math.max(0.02f, Math.min(1f, gestureStartBrightness + fraction * 1.5f));
                    setWindowBrightness(brightness);
                    gestureFeedback.showLevel(GestureFeedbackView.KIND_BRIGHTNESS, Math.round(brightness * 100f));
                } else if (activeVerticalGesture == GESTURE_VOLUME) {
                    int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    int volume = Math.max(0, Math.min(max,
                            gestureStartVolume + Math.round(fraction * max * 1.5f)));
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
                    int percent = Math.round(volume * 100f / max);
                    gestureFeedback.showLevel(GestureFeedbackView.KIND_VOLUME, percent);
                }
                return activeVerticalGesture != GESTURE_NONE;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (activeVerticalGesture == GESTURE_SEEK) {
                    finishSeekGesture(event.getActionMasked() == MotionEvent.ACTION_UP);
                }
                boolean consumed = activeVerticalGesture != GESTURE_NONE;
                activeVerticalGesture = GESTURE_NONE;
                return consumed;
            default:
                return activeVerticalGesture != GESTURE_NONE;
        }
    }

    private void setWindowBrightness(float brightness) {
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.screenBrightness = Math.max(0.02f, Math.min(1f, brightness));
        getWindow().setAttributes(attributes);
    }

    private void showGestureFeedback(String message) {
        if (gestureOverlay == null || inPictureInPicture || controlsLocked) return;
        gestureOverlay.setText(message);
        gestureOverlay.setVisibility(View.VISIBLE);
        mainHandler.removeCallbacks(hideGestureOverlay);
        mainHandler.postDelayed(hideGestureOverlay, 850L);
    }

    /** Show a quality menu with real track resolution/bitrate data when the stream exposes it. */
    private void showQualityPicker() {
        if (playerEngine == null) return;
        List<PlayerTrackOption> all = playerEngine.availableTracks(C.TRACK_TYPE_VIDEO);
        List<PlayerTrackOption> options = new ArrayList<>();
        for (PlayerTrackOption option : all) if (option.getSupported()) options.add(option);
        List<PlayerSheets.Choice> choices = new ArrayList<>();
        if (!options.isEmpty()) {
            boolean manual = playerEngine.hasTrackOverride(C.TRACK_TYPE_VIDEO);
            choices.add(new PlayerSheets.Choice("Auto", getString(R.string.p5_adaptive_quality), !manual, () -> {
                if (playerEngine != null) playerEngine.clearTrackOverride(C.TRACK_TYPE_VIDEO);
            }));
            for (PlayerTrackOption option : options) {
                StringBuilder detail = new StringBuilder();
                if (option.getBitrate() > 0) detail.append(formatBitrate(option.getBitrate()));
                if (option.getFrameRate() > 0f) {
                    if (detail.length() > 0) detail.append(" · ");
                    detail.append(Math.round(option.getFrameRate())).append(" fps");
                }
                String title = option.getHeight() > 0 ? option.getHeight() + "p" : option.getLabel();
                choices.add(new PlayerSheets.Choice(title, detail.length() == 0 ? null : detail.toString(),
                        manual && option.getSelected(), () -> {
                    if (playerEngine != null) playerEngine.selectTrack(option);
                }));
            }
        }
        beginSheet();
        activeSheet = PlayerSheets.showChoices(this, "Quality", choices,
                getString(R.string.p5_this_stream_does_not_expose_selectable_q), null, null);
    }

    private void showSpeedSheet() {
        if (playerEngine == null) return;
        float current = playerEngine.playbackSpeed();
        float[] speeds = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        List<PlayerSheets.Choice> choices = new ArrayList<>();
        for (float speed : speeds) {
            String title = (speed == (int) speed ? String.valueOf((int) speed)
                    : String.valueOf(speed)) + "x";
            choices.add(new PlayerSheets.Choice(title, speed == 1f ? "Normal" : null,
                    Math.abs(current - speed) < 0.01f, () -> {
                if (playerEngine != null) playerEngine.setPlaybackSpeed(speed);
            }));
        }
        beginSheet();
        activeSheet = PlayerSheets.showChoices(this, getString(R.string.p5_playback_speed), choices, null, null, null);
    }

    private String formatBitrate(int bitsPerSecond) {
        if (bitsPerSecond >= 1_000_000) return String.format(java.util.Locale.US, "%.1f Mbps", bitsPerSecond / 1_000_000f);
        return Math.max(1, bitsPerSecond / 1000) + " kbps";
    }

    private void updatePictureInPictureParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || isFinishing() || isDestroyed()) return;
        try {
            PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();
            builder.setAspectRatio(pictureInPictureAspectRatio());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setAutoEnterEnabled(player != null && player.getPlayWhenReady()
                        && player.getPlaybackState() != Player.STATE_ENDED);
                builder.setSeamlessResizeEnabled(true);
            }
            setPictureInPictureParams(builder.build());
        } catch (IllegalArgumentException | IllegalStateException error) {
            android.util.Log.w("MangaNest-Player", "Unable to update PiP parameters", error);
        }
    }

    private Rational pictureInPictureAspectRatio() {
        int width = 16;
        int height = 9;
        if (player != null) {
            androidx.media3.common.VideoSize size = player.getVideoSize();
            if (size.width > 0 && size.height > 0) {
                double ratio = (double) size.width / (double) size.height;
                if (ratio >= 0.42d && ratio <= 2.39d) {
                    width = size.width;
                    height = size.height;
                }
            }
        }
        return new Rational(width, height);
    }

    private void enterPictureInPictureManually() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        if (player == null) return;
        updatePictureInPictureParams();
        try {
            enterPictureInPictureMode(new PictureInPictureParams.Builder()
                    .setAspectRatio(pictureInPictureAspectRatio()).build());
        } catch (IllegalStateException | IllegalArgumentException error) {
            android.util.Log.w("MangaNest-Player", "Manual PiP entry failed", error);
        }
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                && player != null && player.getPlayWhenReady()
                && player.getPlaybackState() != Player.STATE_ENDED) {
            try {
                updatePictureInPictureParams();
                enterPictureInPictureMode(new PictureInPictureParams.Builder()
                        .setAspectRatio(pictureInPictureAspectRatio()).build());
            } catch (IllegalStateException | IllegalArgumentException error) {
                android.util.Log.w("MangaNest-Player", "Could not enter PiP", error);
            }
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        if (isInPictureInPictureMode) {
            mainHandler.removeCallbacks(pausedInfoRunnable);
            if (pausedInfoOverlay != null) pausedInfoOverlay.hide();
        }
        inPictureInPicture = isInPictureInPictureMode;
        if (inPictureInPicture) {
            if (titleView != null) titleView.setVisibility(View.GONE);
            if (topActionsLayout != null) topActionsLayout.setVisibility(View.GONE);
            if (playbackActionsLayout != null) playbackActionsLayout.setVisibility(View.GONE);
            if (skipButton != null) skipButton.setVisibility(View.GONE);
            if (gestureOverlay != null) gestureOverlay.setVisibility(View.GONE);
            if (unlockButton != null) unlockButton.setVisibility(View.GONE);
            if (controls != null) controls.hideImmediately();
            if (gestureFeedback != null) gestureFeedback.hideNow();
        } else if (!controlsLocked) {
            if (titleView != null) titleView.setVisibility(View.VISIBLE);
            if (topActionsLayout != null) topActionsLayout.setVisibility(View.VISIBLE);
            if (playbackActionsLayout != null) playbackActionsLayout.setVisibility(View.VISIBLE);
            if (controls != null) controls.show();
            updateSkipButton();
        } else if (unlockButton != null) {
            unlockButton.setVisibility(View.VISIBLE);
        }
        if (!isInPictureInPictureMode) hideSystemBars();
    }

    private int parseEpisodeNumber(String value) {
        if (value == null) return -1;
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(\\d+)").matcher(value.trim());
        if (!matcher.find()) return -1;
        try { return Integer.parseInt(matcher.group(1)); }
        catch (NumberFormatException ignored) { return -1; }
    }

    private void requestSkipTimesIfNeeded() {
        if (skipFetchStarted || malId <= 0 || episodeNumber <= 0 || player == null) return;
        if (skipFetchAttempts >= 3 || System.currentTimeMillis() < nextSkipRetryAtMs) return;

        long durationMs = player.getDuration();
        // HLS/DASH providers can report TIME_UNSET or zero initially. The player ticker
        // retries this method until a real duration is available.
        if (durationMs == C.TIME_UNSET || durationMs <= 0L) return;

        skipFetchStarted = true;
        skipFetchAttempts++;
        final int requestedMalId = malId;
        final int requestedEpisode = episodeNumber;
        final long durationSeconds = Math.max(1L, durationMs / 1000L);

        skipExecutor.execute(() -> {
            try {
                List<AniSkipRepository.SkipInterval> result =
                        AniSkipRepository.INSTANCE.fetchSkipIntervals(
                                requestedMalId, requestedEpisode, durationSeconds);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    // Ignore stale responses if the user changed episode while the request ran.
                    if (malId != requestedMalId || episodeNumber != requestedEpisode) return;
                    skipIntervals = result == null ? Collections.emptyList() : result;
                    skipFetchStarted = true; // A valid empty response is still a completed lookup.
                    android.util.Log.i("MangaNest-AniSkip",
                            "Loaded " + skipIntervals.size() + " skip intervals for MAL "
                                    + requestedMalId + ", episode " + requestedEpisode);
                    updateSkipButton();
                });
            } catch (Throwable error) {
                android.util.Log.w("MangaNest-AniSkip", "Could not load skip timestamps", error);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (malId != requestedMalId || episodeNumber != requestedEpisode) return;
                    skipFetchStarted = false;
                    nextSkipRetryAtMs = System.currentTimeMillis() + 8_000L;
                    updateSkipButton();
                });
            }
        });
    }

    private String skipIntervalKey(AniSkipRepository.SkipInterval interval) {
        return interval.getSkipId() + ":" + interval.getStartTimeMs() + ":" + interval.getEndTimeMs()
                + ":" + interval.getType();
    }

    private void updateAutoSkipButton() {
        if (autoSkipButton != null) {
            autoSkipButton.setText(autoSkipEnabled ? getString(R.string.p5_auto_skip_on) : getString(R.string.p5_auto_skip_off));
        }
    }

    private void updateSkipButton() {
        if (skipButton == null || player == null || skipIntervals.isEmpty()) {
            if (skipButton != null) setSkipVisible(false);
            activeSkipInterval = null;
            return;
        }

        long position = player.getCurrentPosition();
        AniSkipRepository.SkipInterval match = null;
        for (AniSkipRepository.SkipInterval interval : skipIntervals) {
            if (position >= interval.getStartTimeMs() && position < interval.getEndTimeMs()) {
                match = interval;
                break;
            }
        }

        activeSkipInterval = match;
        // The manual action is transient: show it only while the player is actively
        // playing inside a known OP/ED/recap interval. Hide immediately on pause,
        // buffering, or as soon as playback leaves that interval.
        if (match == null || !player.isPlaying()) {
            setSkipVisible(false);
            return;
        }

        String key = skipIntervalKey(match);
        if (autoSkipEnabled && player.isPlaying() && !autoSkippedIntervals.contains(key)) {
            autoSkippedIntervals.add(key);
            long target = match.getEndTimeMs() + 250L;
            long duration = player.getDuration();
            if (duration > 0L && duration != C.TIME_UNSET) target = Math.min(target, duration);
            android.util.Log.i("MangaNest-AniSkip",
                    "Automatically skipping " + match.getType() + " to " + target + "ms");
            activeSkipInterval = null;
            setSkipVisible(false);
            player.seekTo(target);
            return;
        }

        if (autoSkipEnabled || autoSkippedIntervals.contains(key)) {
            setSkipVisible(false);
        } else {
            String type = match.getType() == null ? "" : match.getType().trim().toLowerCase(java.util.Locale.ROOT);
            String label;
            if (type.contains("opening") || type.equals("op") || type.contains("mixed opening")) {
                label = getString(R.string.p5_skip_intro);
            } else if (type.contains("ending") || type.equals("ed") || type.contains("mixed ending")) {
                label = getString(R.string.p5_skip_outro);
            } else if (type.contains("recap")) {
                label = getString(R.string.p5_skip_recap);
            } else {
                label = "Skip " + match.getType();
            }
            skipButton.setText(label);
            setSkipVisible(true);
        }
    }

    private boolean skipFadingOut = false;

    /** Idempotent fade/slide show-hide; safe to call every ticker pass. */
    private void setSkipVisible(boolean show) {
        if (skipButton == null) return;
        boolean visible = skipButton.getVisibility() == View.VISIBLE;
        if (show) {
            if (visible && !skipFadingOut) return;
            skipFadingOut = false;
            skipButton.animate().cancel();
            skipButton.setAlpha(0f);
            skipButton.setTranslationX(-dp(12));
            skipButton.setVisibility(View.VISIBLE);
            skipButton.animate().alpha(1f).translationX(0f).setDuration(180L).start();
        } else {
            if (!visible || skipFadingOut) return;
            skipFadingOut = true;
            skipButton.animate().alpha(0f).translationX(-dp(12)).setDuration(140L)
                    .withEndAction(() -> {
                        if (skipFadingOut) {
                            skipButton.setVisibility(View.GONE);
                            skipFadingOut = false;
                        }
                    }).start();
        }
    }

    private void updateControlsHeader() {
        if (controls == null) return;
        String source = sourceName.isEmpty() ? serverName
                : (serverName.isEmpty() ? sourceName : sourceName + " · " + serverName);
        controls.setHeader(showTitle, episodeTitle, source);
    }

    private static String episodeLabel(Episode episode) {
        return episode == null ? null : "Ep " + episode.getNumber();
    }

    /** Enables/disables Previous and Next from the current source's episode list. */
    private void refreshEpisodeNav() {
        if (controls == null) return;
        if (sourceManager == null) {
            controls.setEpisodeNav(null, null);
            return;
        }
        neighborsKnown = false;
        final int requestId = ++navRequestId;
        sourceManager.loadEpisodeNeighbors(new ScraperCallback<EpisodeNeighbors>() {
            @Override public void onSuccess(EpisodeNeighbors neighbors) {
                if (isFinishing() || isDestroyed() || requestId != navRequestId) return;
                neighborsKnown = true;
                hasNextEpisode = neighbors.getNext() != null;
                controls.setEpisodeNav(episodeLabel(neighbors.getPrevious()), episodeLabel(neighbors.getNext()));
            }
            @Override public void onError(Throwable error) {
                if (isFinishing() || isDestroyed() || requestId != navRequestId) return;
                controls.setEpisodeNav(null, null);
            }
        });
    }

    /** Previous (-1) / next (+1) episode through the same resolution path auto-next uses. */
    private void navigateEpisode(int delta) {
        if (nextEpisodeLoading || player == null || sourceManager == null
                || isFinishing() || isDestroyed()) return;
        nextEpisodeLoading = true;
        sourceManager.loadAdjacentEpisode(delta, new ScraperCallback<PlayerSourceResolution>() {
            @Override public void onSuccess(PlayerSourceResolution result) {
                if (isFinishing() || isDestroyed()) return;
                nextEpisodeLoading = false;
                applyResolution(result, 0L, true);
            }
            @Override public void onError(Throwable error) {
                if (isFinishing() || isDestroyed()) return;
                nextEpisodeLoading = false;
                showInfoSheet("Couldn't load that episode", safeMessage(error));
            }
        });
    }

    /** Horizontal swipe maps a full screen width to 90 seconds of seeking. */
    private void updateSeekGesture(float dx) {
        if (player == null || gestureFeedback == null) return;
        long duration = player.getDuration();
        long delta = Math.round(dx / Math.max(1f, playerView.getWidth()) * 90_000f);
        long target = Math.max(0L, gestureStartPosition + delta);
        if (duration != C.TIME_UNSET && duration > 0L) target = Math.min(target, duration);
        gestureSeekTarget = target;
        gestureFeedback.showSeek(target - gestureStartPosition, target,
                duration == C.TIME_UNSET ? 0L : duration);
    }

    private void finishSeekGesture(boolean commit) {
        if (commit && player != null) player.seekTo(gestureSeekTarget);
        if (gestureFeedback != null) gestureFeedback.finishSeek();
    }

    private void setAutoNextEnabled(boolean enabled) {
        autoNextEnabled = enabled;
        getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE).edit().putBoolean(PREF_AUTO_NEXT, enabled).apply();
        updateAutoNextButton();
    }

    private void setAutoSkipEnabled(boolean enabled) {
        autoSkipEnabled = enabled;
        getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE).edit().putBoolean(PREF_AUTO_SKIP, enabled).apply();
        updateAutoSkipButton();
        if (enabled) updateSkipButton();
    }

    private void applyOrientationMode(int mode) {
        int requested;
        switch (mode) {
            case PlayerSettingsSheet.ORIENTATION_AUTO:
                requested = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
                break;
            case PlayerSettingsSheet.ORIENTATION_PORTRAIT:
                requested = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
                break;
            default:
                requested = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        }
        setRequestedOrientation(requested);
    }

    private void showSettingsSheet() {
        beginSheet();
        activeSheet = PlayerSettingsSheet.show(this, new PlayerSettingsSheet.Host() {
            @Override public boolean autoNext() { return autoNextEnabled; }
            @Override public void setAutoNext(boolean enabled) { setAutoNextEnabled(enabled); }
            @Override public boolean autoSkip() { return autoSkipEnabled; }
            @Override public void setAutoSkip(boolean enabled) { setAutoSkipEnabled(enabled); }
            @Override public int defaultSpeedIndex() {
                float saved = getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE).getFloat(PREF_DEFAULT_SPEED, 1f);
                for (int i = 0; i < PlayerSettingsSheet.SPEEDS.length; i++) {
                    if (Math.abs(PlayerSettingsSheet.SPEEDS[i] - saved) < 0.01f) return i;
                }
                return 2;
            }
            @Override public void setDefaultSpeedIndex(int index) {
                float speed = PlayerSettingsSheet.SPEEDS[index];
                getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE).edit()
                        .putFloat(PREF_DEFAULT_SPEED, speed).apply();
                if (playerEngine != null) playerEngine.setPlaybackSpeed(speed);
            }
            @Override public int orientationMode() {
                return getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE)
                        .getInt(PREF_ORIENTATION, PlayerSettingsSheet.ORIENTATION_LANDSCAPE);
            }
            @Override public void setOrientationMode(int mode) {
                getSharedPreferences(PLAYER_PREFS, MODE_PRIVATE).edit().putInt(PREF_ORIENTATION, mode).apply();
                applyOrientationMode(mode);
            }
            @Override public void openSubtitleAppearance() { showSubtitleAppearance(); }
            @Override public boolean trackingAvailable() { return aniListTracker != null; }
            @Override public boolean signedIn() {
                String token = com.example.manhwanest.TokenStore.get(AnimePlayerActivity.this);
                return token != null && !token.trim().isEmpty();
            }
            @Override public boolean tracking() { return aniListTracker != null && aniListTracker.isTrackingEnabled(); }
            @Override public void setTracking(boolean enabled) {
                if (aniListTracker != null) aniListTracker.setTrackingEnabled(enabled);
            }
            @Override public String trackingStatus() {
                return aniListTracker == null ? "" : aniListTracker.describe();
            }
        });
    }

    /** Anime is complete when the last episode (by AniList count, else by the source list) ends. */
    private boolean isLastEpisode() {
        if (totalEpisodes > 0) return episodeNumber >= totalEpisodes;
        return neighborsKnown && !hasNextEpisode;
    }

    private String progressScope() {
        return EpisodeProgressStore.scope(progressMediaId, showTitle);
    }

    /** Remember how far this episode got (ignores the first seconds and a paused-on-prompt start). */
    private void saveEpisodeProgress() {
        if (player == null || episodeStore == null || episodeNumberText.isEmpty() || awaitingStartDecision) return;
        long duration = player.getDuration();
        long position = player.getCurrentPosition();
        if (duration == C.TIME_UNSET || duration <= 0L || position < 5_000L) return;
        episodeStore.save(progressScope(), episodeNumberText, position, duration);
        // past the point AniList counts as watched (85%): the episode list shows it as watched
        if (position >= (long) (duration * 0.85d)) {
            episodeStore.markWatched(progressScope(), episodeNumberText);
        }
    }

    private static String formatClock(long ms) {
        long total = Math.max(0L, ms / 1000L);
        long h = total / 3600;
        long m = (total % 3600) / 60;
        long sec = total % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(java.util.Locale.US, "%d:%02d", m, sec);
    }

    private void showStatusPill(int kind, String text) {
        if (statusPill != null) statusPill.show(kind, text);
    }

    /** Asks AniList about this anime; while [gate] is set the video waits (max 4 s) for the answer. */
    private void runTrackingCheck(final boolean gate) {
        final int generation = ++trackingGeneration;
        if (trackingTimeout != null) mainHandler.removeCallbacks(trackingTimeout);
        trackingTimeout = () -> {
            if (generation != trackingGeneration || trackingChecked) return;
            trackingChecked = true; // AniList too slow: play without asking
            if (gate) finishGate();
        };
        if (gate) mainHandler.postDelayed(trackingTimeout, 4000L);
        aniListTracker.checkPrompt(prompt -> {
            if (generation != trackingGeneration || trackingChecked || isFinishing() || isDestroyed()) return;
            trackingChecked = true;
            mainHandler.removeCallbacks(trackingTimeout);
            if (gate && prompt != AniListPlaybackTracker.PROMPT_NONE) {
                lastPromptedEpisode = episodeNumber;
                showTrackingPrompt(prompt);
            } else if (gate) {
                finishGate();
            }
        });
    }

    /** No question to ask: let the held video play. */
    private void finishGate() {
        awaitingStartDecision = false;
        if (player != null && restorePlayWhenReady) player.play();
        if (controls != null) controls.show();
        maybeShowStartedMessage();
    }

    /** From the second episode on, ask again while tracking is off (unless "don't ask again"). */
    private void maybePromptForEpisode() {
        if (aniListTracker == null || !trackingChecked || awaitingStartDecision) return;
        if (episodeNumber == lastPromptedEpisode) return; // same episode, e.g. a server switch
        int prompt = aniListTracker.promptKindNow();
        if (prompt == AniListPlaybackTracker.PROMPT_NONE) return;
        lastPromptedEpisode = episodeNumber;
        if (player != null) player.pause();
        showTrackingPrompt(prompt);
    }

    private void showTrackingPrompt(int prompt) {
        if (startPrompt == null || aniListTracker == null) {
            finishGate();
            return;
        }
        awaitingStartDecision = true;
        if (controls != null) controls.hideImmediately();
        boolean continuing = prompt == AniListPlaybackTracker.PROMPT_CONTINUE;
        String title = continuing ? getString(R.string.p5_continue_watching) : getString(R.string.p5_start_watching);
        String message = continuing
                ? showTitle + " is " + aniListTracker.entryStatusLabel()
                        + " on your AniList. Set it back to Watching and keep your progress?"
                : "Start " + showTitle + " and set it to Watching on your AniList?";
        startPrompt.show(title, message, continuing ? "Yes, continue" : "Yes, start",
                "No, just play", "Don't ask again for this anime",
                new PlayerPromptView.Host() {
                    @Override public void onYes() { answerTrackingPrompt(true, false); }
                    @Override public void onNo(boolean dontAskAgain) { answerTrackingPrompt(false, dontAskAgain); }
                });
    }

    private void answerTrackingPrompt(boolean yes, boolean dontAskAgain) {
        if (aniListTracker != null) {
            if (yes) aniListTracker.answerYes();
            else aniListTracker.answerNo(dontAskAgain);
        }
        if (startPrompt != null) startPrompt.hide();
        awaitingStartDecision = false;
        if (player != null) player.play();
        if (controls != null) controls.show();
        maybeShowStartedMessage();
    }

    /** One short note when a show begins from episode 1; never on resumes or later episodes. */
    private void maybeShowStartedMessage() {
        if (awaitingStartDecision) return;
        if (resumePillMs > 0L && player != null) {
            showStatusPill(StatusPillView.KIND_INFO, "Resumed from " + formatClock(resumePillMs));
            resumePillMs = 0L;
        }
        if (startedMessageShown || player == null || episodeNumber != 1) return;
        if (player.getCurrentPosition() > 15_000L) return;
        startedMessageShown = true;
        showStatusPill(StatusPillView.KIND_INFO, "Anime started · " + showTitle);
    }

    /** Failures that the user triggered are shown in a sheet instead of a popup. */
    private void showInfoSheet(String title, String message) {
        beginSheet();
        activeSheet = PlayerSheets.showChoices(this, title, new ArrayList<PlayerSheets.Choice>(),
                message, null, null);
    }

    private android.graphics.drawable.StateListDrawable circleBackground(int normal, int pressed) {
        android.graphics.drawable.GradientDrawable idle = new android.graphics.drawable.GradientDrawable();
        idle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        idle.setColor(normal);
        android.graphics.drawable.GradientDrawable down = new android.graphics.drawable.GradientDrawable();
        down.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        down.setColor(pressed);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[] { android.R.attr.state_pressed }, down);
        states.addState(new int[] {}, idle);
        return states;
    }

    /** Round, icon-only player button; the label is kept for accessibility. */
    private ImageView makeIconButton(int drawableRes, String description) {
        ImageView button = new ImageView(this);
        button.setImageResource(drawableRes);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(10), dp(10), dp(10), dp(10));
        button.setContentDescription(description);
        button.setClickable(true);
        button.setFocusable(true);
        button.setBackground(circleBackground(0x00000000, 0x33FFFFFF));
        return button;
    }

    private void showSubtitleAppearance() {
        if (subtitleController == null) return;
        beginSheet();
        activeSheet = SubtitleSettingsSheet.show(this, subtitleController, playerView.getHeight());
    }

    /** Japanese first, then English, then everything else. */
    private static int languageRank(PlayerTrackOption option) {
        String language = option.getLanguage() == null ? "" : option.getLanguage().toLowerCase(java.util.Locale.ROOT);
        String label = option.getLabel() == null ? "" : option.getLabel().toLowerCase(java.util.Locale.ROOT);
        if (language.startsWith("ja") || label.contains("japan") || label.contains("日本")) return 0;
        if (language.startsWith("en") || label.contains("english")) return 1;
        return 2;
    }

    private void showTrackPicker(int type, String dialogTitle, boolean allowOff) {
        if (playerEngine == null) return;
        List<PlayerTrackOption> options = new ArrayList<>(playerEngine.availableTracks(type));
        java.util.Collections.sort(options, (a, b) -> {
            int byRank = Integer.compare(languageRank(a), languageRank(b));
            return byRank != 0 ? byRank : a.getLabel().compareToIgnoreCase(b.getLabel());
        });
        List<PlayerSheets.Choice> choices = new ArrayList<>();
        if (!options.isEmpty()) {
            if (allowOff) {
                boolean anySelected = false;
                for (PlayerTrackOption option : options) if (option.getSelected()) anySelected = true;
                choices.add(new PlayerSheets.Choice("Off", null, !anySelected, () -> {
                    if (playerEngine != null) playerEngine.disableTrackType(type);
                }));
            }
            for (PlayerTrackOption option : options) {
                choices.add(new PlayerSheets.Choice(option.getLabel(), null,
                        option.getSelected(), () -> {
                    if (playerEngine != null) playerEngine.selectTrack(option);
                }));
            }
        }
        boolean subtitles = type == C.TRACK_TYPE_TEXT;
        beginSheet();
        activeSheet = PlayerSheets.showChoices(this, dialogTitle, choices,
                subtitles ? "No subtitle tracks are available for this stream."
                        : "No selectable tracks are available.",
                subtitles ? "Subtitle appearance" : null,
                subtitles ? this::showSubtitleAppearance : null);
    }

    private void showSourcePicker() { showSourceSheet(); }

    private void showServerPicker() { showServerSheet(); }

    /** Cancels any open sheet and tucks the controls away so the sheet has the screen. */
    private void beginSheet() {
        if (activeSheet != null) {
            activeSheet.dismissNow();
            activeSheet = null;
        }
        if (controls != null) controls.hide();
    }

    private void showSourceSheet() {
        if (sourceManager == null) {
            showInfoSheet("Source", getString(R.string.p5_source_switching_isn_t_available_for_thi));
            return;
        }
        beginSheet();
        activeSheet = PlayerSheets.showSources(this, buildSourceHost());
    }

    private void showServerSheet() {
        if (sourceManager == null) {
            showInfoSheet("Server", getString(R.string.p5_server_switching_isn_t_available_for_thi));
            return;
        }
        beginSheet();
        activeSheet = PlayerSheets.showServers(this, buildSourceHost());
    }

    private PlayerSheets.SourceHost buildSourceHost() {
        return new PlayerSheets.SourceHost() {
            @Override public List<String> sourceNames() { return sourceManager.sourceNames(); }
            @Override public String currentSource() { return sourceManager.getCurrentSourceName(); }
            @Override public String currentServer() { return sourceManager.getCurrentServerName(); }
            @Override public boolean isServerFailed(String name) {
                return failedServers.contains(name.toLowerCase(java.util.Locale.ROOT));
            }
            @Override public void loadServers(PlayerSheets.ServersCallback callback) {
                sourceManager.loadServers(new ScraperCallback<List<VideoServer>>() {
                    @Override public void onSuccess(List<VideoServer> servers) {
                        List<String> names = new ArrayList<>();
                        if (servers != null) for (VideoServer server : servers) names.add(server.getName());
                        callback.loaded(names, null);
                    }
                    @Override public void onError(Throwable error) {
                        callback.loaded(null, safeMessage(error));
                    }
                });
            }
            @Override public void switchSource(String name, PlayerSheets.Done done) {
                sourceManager.switchSource(name, serverName, new ScraperCallback<PlayerSourceResolution>() {
                    @Override public void onSuccess(PlayerSourceResolution result) {
                        applyResolution(result);
                        done.finished(null);
                    }
                    @Override public void onError(Throwable error) { done.finished(safeMessage(error)); }
                });
            }
            @Override public void switchServer(String name, PlayerSheets.Done done) {
                sourceManager.switchServer(name, new ScraperCallback<PlayerSourceResolution>() {
                    @Override public void onSuccess(PlayerSourceResolution result) {
                        applyResolution(result);
                        done.finished(null);
                    }
                    @Override public void onError(Throwable error) {
                        failedServers.add(name.toLowerCase(java.util.Locale.ROOT));
                        done.finished(safeMessage(error));
                    }
                });
            }
        };
    }

    private boolean isEpisodeWatched(Episode episode) {
        String key = sourceManager.getCurrentSourceName() + "|" + sourceManager.getCurrentShowLink()
                + "|" + episode.getNumber();
        android.content.SharedPreferences watched =
                getSharedPreferences("anime_episode_watch_state", MODE_PRIVATE);
        if (watched.contains(key)) return watched.getBoolean(key, false);
        int number = parseEpisodeNumber(episode.getNumber());
        int progress = aniListTracker == null ? 0 : aniListTracker.getProgress();
        return progress > 0 && number > 0 && number <= progress;
    }

    private void showEpisodePanel() {
        if (sourceManager == null) {
            showInfoSheet("Episodes", getString(R.string.p5_the_episode_list_isn_t_available_for_thi));
            return;
        }
        sourceManager.loadEpisodeList(new ScraperCallback<EpisodeList>() {
            @Override public void onSuccess(EpisodeList list) {
                if (isFinishing() || isDestroyed()) return;
                List<Episode> episodes = list.getEpisodes();
                if (episodes.isEmpty()) {
                    showInfoSheet("Episodes", getString(R.string.p5_no_episodes_were_found_for_this_show));
                    return;
                }
                List<PlayerSheets.EpisodeRow> rows = new ArrayList<>();
                for (int i = 0; i < episodes.size(); i++) {
                    Episode episode = episodes.get(i);
                    rows.add(new PlayerSheets.EpisodeRow(episode.getNumber(), episode.getTitle(),
                            isEpisodeWatched(episode), i == list.getCurrentIndex(),
                            episodeStore == null ? 0f : episodeStore.fraction(progressScope(), episode.getNumber())));
                }
                beginSheet();
                activeSheet = PlayerSheets.showEpisodes(AnimePlayerActivity.this, showTitle, rows,
                        (index, done) -> chooseEpisode(episodes.get(index), done));
            }
            @Override public void onError(Throwable error) {
                if (isFinishing() || isDestroyed()) return;
                showInfoSheet("Couldn't load episodes", safeMessage(error));
            }
        });
    }

    private void chooseEpisode(Episode episode, PlayerSheets.Done done) {
        if (nextEpisodeLoading || player == null || sourceManager == null
                || isFinishing() || isDestroyed()) {
            done.finished(getString(R.string.p5_please_wait_for_the_current_episode_chan));
            return;
        }
        nextEpisodeLoading = true;
        sourceManager.loadEpisode(episode, new ScraperCallback<PlayerSourceResolution>() {
            @Override public void onSuccess(PlayerSourceResolution result) {
                nextEpisodeLoading = false;
                if (isFinishing() || isDestroyed()) return;
                applyResolution(result, 0L, true);
                done.finished(null);
            }
            @Override public void onError(Throwable error) {
                nextEpisodeLoading = false;
                done.finished(safeMessage(error));
            }
        });
    }

    private void applyResolution(PlayerSourceResolution result) {
        if (player == null) return;
        applyResolution(result, player.getCurrentPosition(), player.getPlayWhenReady());
    }

    private void applyResolution(PlayerSourceResolution result, long position, boolean playWhenReady) {
        if (result == null || player == null || playerEngine == null) return;
        saveEpisodeProgress();
        restorePosition = Math.max(0L, position);
        restorePlayWhenReady = playWhenReady;
        video = result.getVideo();
        subtitles = new ArrayList<>(result.getSubtitles());
        if (!result.getSourceName().equals(sourceName)) failedServers.clear();
        sourceName = result.getSourceName();
        serverName = result.getServer().getName();
        showTitle = result.getShow().getName();
        showPoster = result.getShow().getCoverUrl() == null ? "" : result.getShow().getCoverUrl().getUrl();
        int resolvedEpisode = parseEpisodeNumber(result.getEpisode().getNumber());
        if (resolvedEpisode != episodeNumber) failedServers.clear();
        episodeNumber = resolvedEpisode;
        String resolvedText = result.getEpisode().getNumber();
        episodeNumberText = resolvedText == null ? "" : resolvedText;
        if (position <= 0L && episodeStore != null) {
            long saved = episodeStore.resumePosition(progressScope(), episodeNumberText);
            if (saved > 0L) {
                position = saved;
                restorePosition = saved;
                resumePillMs = saved;
            }
        }
        if (aniListTracker != null) aniListTracker.onEpisodeChanged(episodeNumber);
        episodeTitle = "Episode " + result.getEpisode().getNumber()
                + (result.getEpisode().getTitle() == null || result.getEpisode().getTitle().trim().isEmpty()
                ? "" : " · " + result.getEpisode().getTitle());
        titleView.setText(showTitle + " · " + episodeTitle + "  ·  " + sourceName + " / " + serverName);
        skipIntervals = Collections.emptyList();
        activeSkipInterval = null;
        skipFetchStarted = false;
        skipFetchAttempts = 0;
        nextSkipRetryAtMs = 0L;
        autoSkippedIntervals.clear();
        updateSkipButton();
        if (playbackErrorView != null) playbackErrorView.hide();
        mainHandler.removeCallbacks(pausedInfoRunnable);
        if (pausedInfoOverlay != null) pausedInfoOverlay.hide();
        hasRenderedFirstFrame = false;
        if (cinematicLoadingOverlay != null) {
            String loadingArtwork = showBackdrop == null || showBackdrop.trim().isEmpty()
                    ? showPoster : showBackdrop;
            cinematicLoadingOverlay.show(showTitle, loadingArtwork, showLogo);
        }
        updateControlsHeader();
        refreshEpisodeNav();
        playerEngine.replaceMedia(video, subtitles, position, playWhenReady);
        maybePromptForEpisode();
    }

    private String safeMessage(Throwable error) {
        String message = error == null ? null : error.getMessage();
        return message == null || message.trim().isEmpty() ? "Unknown error" : message;
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        if (player != null) {
            restorePosition = Math.max(0L, player.getCurrentPosition());
            restorePlayWhenReady = player.getPlayWhenReady();
        }
        outState.putLong("position", restorePosition);
        outState.putBoolean("play_when_ready", restorePlayWhenReady);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onStop() {
        super.onStop();
        cancelNextCountdown();
        com.example.manhwanest.history.HistoryStore.recordAnime(this, progressMediaId, showTitle,
                showPoster, sourceName, serverName,
                getIntent().getSerializableExtra(EXTRA_SHOW_RESPONSE), episodeNumberText, totalEpisodes);
        mainHandler.removeCallbacks(pausedInfoRunnable);
        if (pausedInfoOverlay != null) pausedInfoOverlay.hide();
        if (activeSheet != null) {
            activeSheet.dismissNow();
            activeSheet = null;
        }
        // A PiP Activity remains responsible for playback; do not release its player here.
        if (inPictureInPicture) return;
        mainHandler.removeCallbacks(skipTicker);
        saveEpisodeProgress();
        mainHandler.removeCallbacks(positionSaver);
        if (player != null) {
            restorePosition = player.getCurrentPosition();
            restorePlayWhenReady = player.getPlayWhenReady();
            if (controls != null) controls.bind(null);
            if (subtitleController != null) {
                subtitleController.detach();
                subtitleController = null;
            }
            playerView.setPlayer(null);
            player.release();
            player = null;
            playerEngine = null;
        }
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacks(pausedInfoRunnable);
        mainHandler.removeCallbacks(skipTicker);
        mainHandler.removeCallbacks(positionSaver);
        mainHandler.removeCallbacks(hideGestureOverlay);
        skipExecutor.shutdownNow();
        if (sourceManager != null) sourceManager.close();
        com.example.manhwanest.data.Freshness.bump();      // watch progress changed
        super.onDestroy();
    }
}

