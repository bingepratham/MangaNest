package com.example.manhwanest;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import com.example.manhwanest.player.EpisodeProgressStore;
import android.widget.TextView;
import android.widget.Toast;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.SharedPreferences;

import com.bumptech.glide.Glide;

import com.example.manhwanest.scrapers.Episode;
import com.example.manhwanest.scrapers.ParserEntry;
import com.example.manhwanest.scrapers.ScraperBridge;
import com.example.manhwanest.scrapers.ScraperCallback;
import com.example.manhwanest.scrapers.ShowResponse;
import com.example.manhwanest.scrapers.VideoServer;
import com.example.manhwanest.scrapers.VideoExtractor;
import com.example.manhwanest.scrapers.VideoContainer;
import com.example.manhwanest.scrapers.Video;
import com.example.manhwanest.player.AnimePlayerActivity;
import com.example.manhwanest.scrapers.BaseAnimeParser;
import com.example.manhwanest.scrapers.anime.AnimeSources;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Anime-specific controller for the existing DetailActivity Read section.
 * Reuses the Manga source selector, Continue card and chapter-row presentation.
 */
public final class AnimeEpisodeController {
    private static final String PREFS = "settings";
    private static final String PREF_SOURCE = "default_anime_source";

    private final Activity activity;
    private final LinearLayout episodesList;
    private final LinearLayout rangeContainer;
    private static final int EPISODES_PER_RANGE = 25;
    private int currentRangeStart = 0;
    private final SharedPreferences watchedPrefs;
    private final EpisodeProgressStore progressStore;
    private final TextView sourceName;
    private final TextView selectedText;
    private final TextView episodesHeader;
    private final TextView continueText;
    private final View continueButton;
    private final ProgressBar loader;
    private final View loaderOverlay;
    private final View sourceSettingsButton;

    private final AnimeSources registry = new AnimeSources();
    private final List<ParserEntry<BaseAnimeParser>> entries = new ArrayList<>();

    private String selectedSource;
    private String searchTitle = "";
    private int malId = -1;
    private int aniListMediaId = -1;
    private int aniListEpisodeCount = 0;
    private final List<String> animeTitles = new ArrayList<>();
    private BaseAnimeParser parser;
    private ShowResponse selectedShow;
    private List<Episode> episodes = new ArrayList<>();
    private boolean loading = false;
    private boolean loaded = false;
    private int currentProgress = 0;
    private volatile boolean disposed = false;

    public AnimeEpisodeController(
            Activity activity,
            LinearLayout episodesList,
            LinearLayout rangeContainer,
            TextView sourceName,
            TextView selectedText,
            TextView episodesHeader,
            TextView continueText,
            View continueButton,
            ProgressBar loader,
            View loaderOverlay,
            View wrongTitleLink,
            View sourceSettingsButton
    ) {
        this.activity = activity;
        this.episodesList = episodesList;
        this.rangeContainer = rangeContainer;
        this.watchedPrefs = activity.getSharedPreferences("anime_episode_watch_state", Activity.MODE_PRIVATE);
        this.progressStore = new EpisodeProgressStore(activity);
        this.sourceName = sourceName;
        this.selectedText = selectedText;
        this.episodesHeader = episodesHeader;
        this.continueText = continueText;
        this.continueButton = continueButton;
        this.loader = loader;
        this.loaderOverlay = loaderOverlay;
        this.sourceSettingsButton = sourceSettingsButton;

        entries.addAll(registry.getSources());
        selectedSource = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
                .getString(PREF_SOURCE, "Anizone");
        if (findEntry(selectedSource) == null && !entries.isEmpty()) {
            selectedSource = entries.get(0).getDisplayName();
        }
        sourceName.setText(selectedSource);
        episodesHeader.setText("Episodes");
    }

    /**
     * Called when the owning Activity is destroyed.
     * ScraperBridge does not expose a cancellation handle, so callbacks are
     * ignored after disposal to prevent touching views owned by a dead Activity.
     */
    public void dispose() {
        disposed = true;
        loading = false;
    }

    public void setTitle(String title) {
        if (title != null && !title.trim().isEmpty() && !title.equals(searchTitle)) {
            searchTitle = title.trim();
            if (!animeTitles.contains(searchTitle)) animeTitles.add(0, searchTitle);
            resetLoadedResults();
        }
    }

    public void setAniListMediaId(int value) { aniListMediaId = value > 0 ? value : -1; }
    public void setAniListEpisodeCount(int count) { aniListEpisodeCount = Math.max(0, count); }

    /** MyAnimeList ID used by AniSkip timestamp lookup. */
    public void setMalId(int value) {
        malId = value > 0 ? value : -1;
    }

    /** AniList's complete title set is shared by every anime provider. */
    public void setAnimeMetadata(List<String> titles) {
        animeTitles.clear();
        if (titles != null) {
            for (String title : titles) {
                if (title != null && !title.trim().isEmpty() && !animeTitles.contains(title.trim())) {
                    animeTitles.add(title.trim());
                }
            }
        }
        if (animeTitles.isEmpty() && !searchTitle.isEmpty()) animeTitles.add(searchTitle);
        resetLoadedResults();
    }

    private void resetLoadedResults() {
        loaded = false;
        selectedShow = null;
        episodes.clear();
        currentRangeStart = 0;
        episodesList.removeAllViews();
        rangeContainer.removeAllViews();
    }

    public void load() {
        if (disposed || loading || loaded || searchTitle.trim().isEmpty()) return;
        parser = parserForSelectedSource();
        if (parser == null) {
            showMessage("No anime sources are available.");
            return;
        }

        loading = true;
        showLoading(true);
        selectedText.setText("Searching " + selectedSource + " using alternate titles…");
        episodesList.removeAllViews();
        searchTitleVariants(buildSearchQueries(), 0, new ArrayList<>(), new LinkedHashSet<>());
    }

    /** Search AniList title variants sequentially, merge duplicate results, then rank globally. */
    private void searchTitleVariants(List<String> queries, int index,
                                     List<ShowResponse> collected, Set<String> seenLinks) {
        if (disposed) return;
        if (index >= queries.size()) {
            finishTitleMatching(collected);
            return;
        }
        String query = queries.get(index);
        selectedText.setText("Searching " + selectedSource + " • " + query);
        ScraperBridge.search(parser, query, new ScraperCallback<List<ShowResponse>>() {
            @Override public void onSuccess(List<ShowResponse> results) {
                if (disposed) return;
                if (results != null) {
                    for (ShowResponse result : results) {
                        if (result == null) continue;
                        String key = result.getLink() == null ? result.getName() : result.getLink();
                        if (key != null && seenLinks.add(key)) collected.add(result);
                    }
                }
                MatchResult best = findBestMatch(collected);
                // An exact/near-exact title hit is strong enough; otherwise try the next alias.
                if (best != null && best.score >= 94) finishTitleMatching(collected);
                else searchTitleVariants(queries, index + 1, collected, seenLinks);
            }

            @Override public void onError(Throwable error) {
                if (disposed) return;
                searchTitleVariants(queries, index + 1, collected, seenLinks);
            }
        });
    }

    private List<String> buildSearchQueries() {
        LinkedHashSet<String> queries = new LinkedHashSet<>();
        if (!searchTitle.isEmpty()) queries.add(searchTitle);
        for (String title : animeTitles) {
            if (title == null || title.trim().isEmpty()) continue;
            queries.add(title.trim());
            String base = stripSeasonMarkers(title);
            if (!base.isEmpty() && !base.equalsIgnoreCase(title.trim())) queries.add(base);
        }
        // Avoid excessive source requests while retaining English, Romaji, native and synonyms.
        List<String> limited = new ArrayList<>();
        for (String query : queries) {
            if (limited.size() == 8) break;
            if (!query.trim().isEmpty()) limited.add(query.trim());
        }
        return limited;
    }

    private void finishTitleMatching(List<ShowResponse> results) {
        if (disposed) return;
        loading = false;
        if (results == null || results.isEmpty()) {
            showLoading(false);
            loaded = true;
            showMessage("No matching anime found on " + selectedSource + ". Try Wrong Title?");
            return;
        }
        List<MatchResult> ranked = rankMatches(results);
        if (ranked.isEmpty()) {
            showLoading(false);
            loaded = true;
            showMessage("No usable title matches found on " + selectedSource + ". Try Wrong Title?");
            return;
        }
        MatchResult best = ranked.get(0);
        int second = ranked.size() > 1 ? ranked.get(1).score : -1;
        // Never silently load a weak or ambiguous match.
        if (best.score < 68 || (second >= 0 && best.score - second < 4 && best.score < 90)) {
            showMatchPicker(ranked);
            return;
        }
        selectedShow = best.show;
        selectedText.setText("Matched: " + selectedShow.getName() + "  •  " + best.score + "%");
        loadEpisodes();
    }

    private void showMatchPicker(List<MatchResult> ranked) {
        showLoading(false);
        loaded = true;
        int count = Math.min(ranked.size(), 12);
        String[] labels = new String[count];
        for (int i = 0; i < count; i++) {
            MatchResult item = ranked.get(i);
            labels[i] = item.show.getName() + "  •  " + item.score + "%";
        }
        new AlertDialog.Builder(activity)
                .setTitle("Choose the correct anime")
                .setMessage("The source returned several possible matches. Choose one to avoid loading the wrong series.")
                .setItems(labels, (dialog, which) -> {
                    selectedShow = ranked.get(which).show;
                    selectedText.setText("Selected: " + selectedShow.getName());
                    loaded = false;
                    loadEpisodes();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadEpisodes() {
        if (selectedShow == null || parser == null) {
            showLoading(false);
            return;
        }
        ScraperBridge.loadEpisodes(parser, selectedShow.getLink(), selectedShow.getExtra(),
                new ScraperCallback<List<Episode>>() {
                    @Override public void onSuccess(List<Episode> result) {
                        if (disposed) return;
                        showLoading(false);
                        loaded = true;
                        episodes = result == null ? new ArrayList<>() : new ArrayList<>(result);
                        Collections.sort(episodes, Comparator.comparingDouble(
                                episode -> parseEpisodeNumber(episode.getNumber())));
                        final ShowResponse loadedShow = selectedShow;
                        final int loadedAniListId = aniListMediaId;
                        AnimeEpisodeMetadataRepository.enrich(activity, loadedAniListId, episodes, enriched -> {
                            if (disposed || selectedShow != loadedShow || aniListMediaId != loadedAniListId) return;
                            episodes = new ArrayList<>(enriched);
                            renderEpisodes();
                        });
                        renderEpisodes();
                    }

                    @Override public void onError(Throwable error) {
                        if (disposed) return;
                        showLoading(false);
                        loaded = true;
                        showMessage("Couldn't load episodes: " + safeMessage(error));
                    }
                });
    }

    private void renderEpisodes() {
        episodesList.removeAllViews();
        rangeContainer.removeAllViews();
        episodesHeader.setText("Episodes (" + episodes.size() + ")");
        if (episodes.isEmpty()) {
            rangeContainer.setVisibility(View.GONE);
            addMessageRow("No episodes returned by " + selectedSource + ".");
            updateProgress(currentProgress);
            return;
        }

        rangeContainer.setVisibility(View.VISIBLE);
        if (currentRangeStart < 0 || currentRangeStart >= episodes.size()) currentRangeStart = 0;
        renderRangeChips();
        renderVisibleEpisodes();
        updateProgress(currentProgress);
    }

    /** Saikou-style episode ranges: 1–25, 26–50, etc. */
    private void renderRangeChips() {
        rangeContainer.removeAllViews();
        float density = activity.getResources().getDisplayMetrics().density;
        for (int start = 0; start < episodes.size(); start += EPISODES_PER_RANGE) {
            final int rangeStart = start;
            int end = Math.min(start + EPISODES_PER_RANGE, episodes.size());
            String label = episodes.get(start).getNumber() + " - " + episodes.get(end - 1).getNumber();
            TextView chip = new TextView(activity);
            chip.setText(label);
            chip.setTextSize(13);
            chip.setTypeface(Typeface.DEFAULT_BOLD);
            chip.setGravity(android.view.Gravity.CENTER);
            chip.setPadding(dp(15), dp(9), dp(15), dp(9));
            boolean selected = currentRangeStart == start;
            chip.setTextColor(selected ? Color.WHITE : 0xFFCCCCCC);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(selected ? 0xFFFF6A00 : 0xFF111111);
            bg.setCornerRadius(dp(9));
            bg.setStroke(dp(1), selected ? 0xFFFF6A00 : 0xFF555555);
            chip.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, dp(9), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                currentRangeStart = rangeStart;
                renderRangeChips();
                renderVisibleEpisodes();
            });
            rangeContainer.addView(chip);
        }
    }

    private void renderVisibleEpisodes() {
        episodesList.removeAllViews();
        int end = Math.min(currentRangeStart + EPISODES_PER_RANGE, episodes.size());
        for (int i = currentRangeStart; i < end; i++) {
            Episode episode = episodes.get(i);
            episodesList.addView(createEpisodeCard(episode));
        }
    }

    /** Rich episode card: thumbnail, number badge, title, watched action and description. */
    private View createEpisodeCard(Episode episode) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xFF141414);
        cardBg.setCornerRadius(dp(17));
        cardBg.setStroke(dp(1), 0xFF242424);
        card.setBackground(cardBg);
        // Removed the platform list selector: it caused a bright flash on tap.
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(13);
        card.setLayoutParams(cardLp);

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        card.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout imageFrame = new FrameLayout(activity);
        LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(dp(164), dp(96));
        imageLp.rightMargin = dp(12);
        top.addView(imageFrame, imageLp);
        ImageView thumbnail = new ImageView(activity);
        thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbnail.setBackgroundColor(0xFF252525);
        imageFrame.addView(thumbnail, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        String thumbnailUrl = episode.getThumbnail() == null ? null : episode.getThumbnail().getUrl();
        if (thumbnailUrl == null || thumbnailUrl.trim().isEmpty()) {
            thumbnailUrl = selectedShow == null || selectedShow.getCoverUrl() == null
                    ? null : selectedShow.getCoverUrl().getUrl();
        }
        if (thumbnailUrl != null && !thumbnailUrl.trim().isEmpty()) {
            Glide.with(activity).load(thumbnailUrl).centerCrop()
                    .placeholder(new android.graphics.drawable.ColorDrawable(0xFF252525))
                    .error(new android.graphics.drawable.ColorDrawable(0xFF252525)).into(thumbnail);
        }

        float watchedFraction = progressStore.fraction(progressScope(), episode.getNumber());
        if (watchedFraction > 0.01f) {
            ProgressBar episodeBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            episodeBar.setIndeterminate(false);
            episodeBar.setMax(1000);
            episodeBar.setProgress(Math.round(Math.min(1f, watchedFraction) * 1000f));
            episodeBar.setProgressDrawable(activity.getDrawable(R.drawable.progress_orange));
            episodeBar.setContentDescription(Math.round(watchedFraction * 100f) + " percent watched");
            imageFrame.addView(episodeBar, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(4), android.view.Gravity.BOTTOM));
        }

        TextView numberBadge = new TextView(activity);
        numberBadge.setText(episode.getNumber() == null ? "?" : episode.getNumber());
        numberBadge.setTextColor(Color.WHITE);
        numberBadge.setTextSize(14);
        numberBadge.setTypeface(Typeface.DEFAULT_BOLD);
        numberBadge.setGravity(android.view.Gravity.CENTER);
        numberBadge.setPadding(dp(5), dp(2), dp(5), dp(2));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(0xCCFF6A00);
        badgeBg.setCornerRadius(dp(7));
        numberBadge.setBackground(badgeBg);
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP | android.view.Gravity.START);
        imageFrame.addView(numberBadge, badgeLp);

        LinearLayout details = new LinearLayout(activity);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setGravity(android.view.Gravity.CENTER_VERTICAL);
        top.addView(details, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout titleLine = new LinearLayout(activity);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setGravity(android.view.Gravity.CENTER_VERTICAL);
        details.addView(titleLine, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(activity);
        String episodeTitle = episode.getTitle();
        title.setText(episodeTitle == null || episodeTitle.trim().isEmpty()
                ? "Episode " + episode.getNumber() : episodeTitle.trim());
        title.setTextColor(0xFFF1F1F1);
        title.setTextSize(14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(3);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleLine.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView watched = new ImageView(activity);
        watched.setImageResource(android.R.drawable.ic_menu_view);
        watched.setColorFilter(isWatched(episode) ? 0xFFFF6A00 : 0xFFBDBDBD);
        watched.setContentDescription(isWatched(episode) ? "Mark episode unwatched" : "Mark episode watched");
        watched.setPadding(dp(7), dp(7), dp(7), dp(7));
        titleLine.addView(watched, new LinearLayout.LayoutParams(dp(38), dp(38)));
        watched.setOnClickListener(v -> {
            boolean nowWatched = !isWatched(episode);
            watchedPrefs.edit().putBoolean(watchedKey(episode), nowWatched).apply();
            watched.setColorFilter(nowWatched ? 0xFFFF6A00 : 0xFFBDBDBD);
            watched.setContentDescription(nowWatched ? "Mark episode unwatched" : "Mark episode watched");
            Toast.makeText(activity, nowWatched ? "Marked as watched" : "Marked as unwatched",
                    Toast.LENGTH_SHORT).show();
        });

        if (episode.isFiller()) {
            TextView filler = new TextView(activity);
            filler.setText("FILLER");
            filler.setTextColor(0xFFFF9A4D);
            filler.setTextSize(10);
            filler.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams fillerLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fillerLp.topMargin = dp(5);
            details.addView(filler, fillerLp);
        }

        // Show only a real synopsis, or the filler label when no synopsis exists.
        // Never use playback instructions as placeholder description text.
        String desc = episode.getDescription();
        String displayDescription = (desc == null || desc.trim().isEmpty())
                ? (episode.isFiller() ? "Filler episode" : null)
                : desc.trim();
        if (displayDescription != null && !displayDescription.isEmpty()) {
            TextView description = new TextView(activity);
            description.setText(displayDescription);
            description.setTextColor(0xFF929292);
            description.setTextSize(12);
            description.setMaxLines(3);
            description.setEllipsize(android.text.TextUtils.TruncateAt.END);
            description.setFocusable(true);
            description.setClickable(true);
            description.setContentDescription("Episode synopsis. Tap to expand or collapse.");
            description.setOnClickListener(v -> {
                boolean expanded = description.getMaxLines() == 3;
                description.setMaxLines(expanded ? 100 : 3);
            });
            LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            descLp.topMargin = dp(9);
            card.addView(description, descLp);
        }

        card.setOnClickListener(v -> loadServers(episode));
        return card;
    }

    private boolean isWatched(Episode episode) {
        String key = watchedKey(episode);
        if (watchedPrefs.contains(key)) return watchedPrefs.getBoolean(key, false);
        return parseEpisodeNumber(episode.getNumber()) <= currentProgress && currentProgress > 0;
    }

    private String watchedKey(Episode episode) {
        String showKey = selectedShow == null ? searchTitle : selectedShow.getLink();
        return selectedSource + "|" + showKey + "|" + String.valueOf(episode.getNumber());
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private boolean isHiddenServer(VideoServer server) {
        if (server == null || server.getName() == null) return true;
        String normalized = server.getName().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return normalized.contains("birdstream") || normalized.contains("subhd1") || normalized.contains("vidplay");
    }

    private void loadServers(Episode episode) {
        if (parser == null) return;
        showLoading(true);
        ScraperBridge.loadVideoServers(parser, episode.getLink(), episode.getExtra(),
                new ScraperCallback<List<VideoServer>>() {
                    @Override public void onSuccess(List<VideoServer> servers) {
                        if (disposed) return;
                        showLoading(false);
                        List<VideoServer> visibleServers = new ArrayList<>();
                        if (servers != null) {
                            for (VideoServer server : servers) if (!isHiddenServer(server)) visibleServers.add(server);
                        }
                        if (visibleServers.isEmpty()) {
                            Toast.makeText(activity, "No supported servers found for this episode.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        String[] labels = new String[visibleServers.size()];
                        for (int i = 0; i < visibleServers.size(); i++) labels[i] = visibleServers.get(i).getName();
                        new AlertDialog.Builder(activity)
                                .setTitle("Episode " + episode.getNumber() + " · Select server")
                                .setItems(labels, (dialog, which) -> {
                                    VideoServer chosen = visibleServers.get(which);
                                    extractServer(episode, chosen);
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }

                    @Override public void onError(Throwable error) {
                        if (disposed) return;
                        showLoading(false);
                        Toast.makeText(activity, "Server lookup failed: " + safeMessage(error),
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void extractServer(Episode episode, VideoServer server) {
        if (parser == null) return;
        showLoading(true);
        selectedText.setText("Extracting " + server.getName() + "…");
        ScraperBridge.getVideoExtractor(parser, server, new ScraperCallback<VideoExtractor>() {
            @Override public void onSuccess(VideoExtractor extractor) {
                if (disposed) return;
                ScraperBridge.extractVideo(extractor, new ScraperCallback<VideoContainer>() {
                    @Override public void onSuccess(VideoContainer container) {
                        if (disposed) return;
                        showLoading(false);
                        if (container == null || container.getVideos() == null || container.getVideos().isEmpty()) {
                            Toast.makeText(activity, "This server did not return a playable video. Try another server.",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        chooseQualityAndPlay(episode, server, container);
                    }

                    @Override public void onError(Throwable error) {
                        if (disposed) return;
                        showLoading(false);
                        Toast.makeText(activity, "Video extraction failed: " + safeMessage(error),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }

            @Override public void onError(Throwable error) {
                if (disposed) return;
                showLoading(false);
                Toast.makeText(activity, "Could not open server: " + safeMessage(error),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void chooseQualityAndPlay(Episode episode, VideoServer server, VideoContainer container) {
        List<Video> videos = container.getVideos();
        if (videos.size() == 1) {
            launchPlayer(episode, server, videos.get(0), container);
            return;
        }
        String[] labels = new String[videos.size()];
        for (int i = 0; i < videos.size(); i++) {
            Video video = videos.get(i);
            String quality = video.getQuality() == null ? "Auto / Unknown" : video.getQuality() + "p";
            String format = video.getFormat() == null ? "" : video.getFormat().name();
            labels[i] = quality + (format.isEmpty() ? "" : " · " + format)
                    + (video.getExtraNote() == null ? "" : " · " + video.getExtraNote());
        }
        new AlertDialog.Builder(activity)
                .setTitle("Choose video quality")
                .setItems(labels, (dialog, which) -> launchPlayer(episode, server, videos.get(which), container))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launchPlayer(Episode episode, VideoServer server, Video video, VideoContainer container) {
        android.content.Intent intent = new android.content.Intent(activity, AnimePlayerActivity.class);
        intent.putExtra(AnimePlayerActivity.EXTRA_VIDEO, video);
        intent.putExtra(AnimePlayerActivity.EXTRA_EPISODE_TITLE,
                "Episode " + episode.getNumber()
                        + (episode.getTitle() == null || episode.getTitle().trim().isEmpty()
                        ? "" : " · " + episode.getTitle()));
        intent.putExtra(AnimePlayerActivity.EXTRA_SERVER_NAME, server.getName());
        intent.putExtra(AnimePlayerActivity.EXTRA_SOURCE_NAME, selectedSource);
        intent.putExtra(AnimePlayerActivity.EXTRA_SHOW_RESPONSE, selectedShow);
        intent.putExtra(AnimePlayerActivity.EXTRA_SHOW_TITLE, selectedShow.getName());
        intent.putExtra(AnimePlayerActivity.EXTRA_MAL_ID, malId);
        intent.putExtra(AnimePlayerActivity.EXTRA_ANILIST_MEDIA_ID, aniListMediaId);
        intent.putExtra(AnimePlayerActivity.EXTRA_ANILIST_EPISODE_COUNT, aniListEpisodeCount);
        intent.putStringArrayListExtra(AnimePlayerActivity.EXTRA_ANIME_TITLES,
                new ArrayList<>(animeTitles));
        intent.putExtra(AnimePlayerActivity.EXTRA_SHOW_POSTER,
                selectedShow.getCoverUrl() == null ? "" : selectedShow.getCoverUrl().getUrl());
        java.util.Map<String, String> episodeExtra = episode.getExtra();
        if (episodeExtra != null) {
            intent.putExtra(AnimePlayerActivity.EXTRA_SHOW_LOGO, episodeExtra.get("kenjitsu_logo"));
            intent.putExtra(AnimePlayerActivity.EXTRA_SHOW_BANNER, episodeExtra.get("kenjitsu_backdrop"));
        }
        intent.putExtra(AnimePlayerActivity.EXTRA_PAUSED_EPISODE_TITLE,
                episode.getTitle() == null || episode.getTitle().trim().isEmpty()
                        ? "Episode " + episode.getNumber() : episode.getTitle());
        intent.putExtra(AnimePlayerActivity.EXTRA_PAUSED_EPISODE_DESCRIPTION, episode.getDescription());
        intent.putExtra(AnimePlayerActivity.EXTRA_EPISODE, episode);
        intent.putExtra(AnimePlayerActivity.EXTRA_VIDEO_SERVER, server);
        intent.putExtra(AnimePlayerActivity.EXTRA_SUBTITLES,
                new ArrayList<>(container.getSubtitles()));
        activity.startActivity(intent);
    }

    public void continueWatching(int progress) {
        if (disposed) return;
        if (episodes.isEmpty()) {
            if (!loaded) load();
            else Toast.makeText(activity, "No episodes are available yet.", Toast.LENGTH_SHORT).show();
            return;
        }
        Episode target = continueTarget(progress);
        if (target != null) loadServers(target);
    }

    private String progressScope() {
        return EpisodeProgressStore.scope(aniListMediaId, selectedShow == null ? searchTitle : selectedShow.getName());
    }

    private Episode findEpisode(String number) {
        String wanted = EpisodeProgressStore.normalize(number);
        for (Episode candidate : episodes) {
            if (EpisodeProgressStore.normalize(candidate.getNumber()).equals(wanted)) return candidate;
        }
        return null;
    }

    /**
     * The episode Continue opens: the one left part-way through if there is one (it resumes from
     * its saved position), otherwise the first episode after what AniList or the viewer finished.
     */
    private Episode continueTarget(int progress) {
        if (episodes.isEmpty()) return null;
        String scope = progressScope();
        double base = progress;
        String lastNumber = progressStore.lastEpisode(scope);
        if (lastNumber != null) {
            Episode last = findEpisode(lastNumber);
            if (last != null) {
                float fraction = progressStore.fraction(scope, last.getNumber());
                if (EpisodeProgressStore.isPartial(fraction)) return last;
                if (fraction >= EpisodeProgressStore.FINISHED) {
                    base = Math.max(base, parseEpisodeNumber(last.getNumber()));
                }
            }
        }
        for (Episode episode : episodes) {
            if (parseEpisodeNumber(episode.getNumber()) > base) return episode;
        }
        return episodes.get(episodes.size() - 1);
    }

    /** Re-draws the episode lines and the Continue card, e.g. after coming back from the player. */
    public void refreshEpisodeProgress() {
        if (disposed) return;
        if (!episodes.isEmpty()) renderVisibleEpisodes();
        updateProgress(currentProgress);
    }

    public void updateProgress(int progress) {
        if (disposed) return;
        currentProgress = Math.max(0, progress);
        if (continueText == null) return;
        // The orange line on the Continue card shows how far through THAT episode you are.
        ProgressBar bar = continueButton == null ? null : continueButton.findViewById(R.id.continueProgress);
        String scope = progressScope();
        String number;
        float fraction;
        if (episodes.isEmpty()) {
            number = progressStore.lastEpisode(scope);
            fraction = number == null ? 0f : progressStore.fraction(scope, number);
            if (!EpisodeProgressStore.isPartial(fraction)) {
                number = progress > 0 ? String.valueOf(progress + 1) : null;
                fraction = 0f;
            }
        } else {
            Episode target = continueTarget(progress);
            number = target == null ? null : target.getNumber();
            fraction = target == null ? 0f : progressStore.fraction(scope, target.getNumber());
        }
        boolean partial = EpisodeProgressStore.isPartial(fraction);
        if (number == null) {
            continueText.setText("Start Watching");
        } else {
            continueText.setText((progress <= 0 && !partial ? "Start Watching" : "Continue Watching")
                    + " · Episode " + number);
        }
        if (bar != null) {
            if (partial) {
                bar.setMax(1000);
                bar.setProgress(Math.round(fraction * 1000f));
                bar.setVisibility(View.VISIBLE);
            } else {
                bar.setVisibility(View.GONE);
            }
        }
    }

    public void showSourceDialog() {
        if (disposed) return;
        String[] names = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) names[i] = entries.get(i).getDisplayName();
        new AlertDialog.Builder(activity)
                .setTitle("Select anime source")
                .setItems(names, (dialog, which) -> {
                    selectedSource = names[which];
                    sourceName.setText(selectedSource);
                    parser = null;
                    selectedShow = null;
                    episodes.clear();
                    loaded = false;
                    episodesList.removeAllViews();
                    rangeContainer.removeAllViews();
                    currentRangeStart = 0;
                    selectedText.setText("Selected source: " + selectedSource);
                    load();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    public void confirmDefaultSource() {
        if (disposed) return;
        new AlertDialog.Builder(activity)
                .setTitle("Default anime source")
                .setMessage("Use " + selectedSource + " as your default anime source?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Yes", (dialog, which) -> {
                    activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit()
                            .putString(PREF_SOURCE, selectedSource).apply();
                    Toast.makeText(activity, selectedSource + " is now your default anime source.",
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    public void showSearchTitleDialog(String currentTitle) {
        if (disposed) return;
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(currentTitle == null ? searchTitle : currentTitle);
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(activity)
                .setTitle("Search anime source by title")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Reset", (dialog, which) -> {
                    setTitle(currentTitle);
                    loaded = false;
                    load();
                })
                .setPositiveButton("Search", (dialog, which) -> {
                    String query = input.getText().toString().trim();
                    if (!query.isEmpty()) {
                        setTitle(query);
                        load();
                    }
                })
                .show();
    }

    private BaseAnimeParser parserForSelectedSource() {
        ParserEntry<BaseAnimeParser> entry = findEntry(selectedSource);
        return entry == null ? null : entry.getParser();
    }

    private ParserEntry<BaseAnimeParser> findEntry(String name) {
        for (ParserEntry<BaseAnimeParser> entry : entries) {
            if (entry.getDisplayName().equals(name)) return entry;
        }
        return null;
    }

    private static final class MatchResult {
        final ShowResponse show;
        final int score;
        MatchResult(ShowResponse show, int score) { this.show = show; this.score = score; }
    }

    private MatchResult findBestMatch(List<ShowResponse> results) {
        List<MatchResult> ranked = rankMatches(results);
        return ranked.isEmpty() ? null : ranked.get(0);
    }

    private List<MatchResult> rankMatches(List<ShowResponse> results) {
        List<MatchResult> ranked = new ArrayList<>();
        if (results == null) return ranked;
        for (ShowResponse item : results) {
            if (item == null) continue;
            List<String> candidateTitles = new ArrayList<>();
            candidateTitles.add(item.getName());
            if (item.getOtherNames() != null) candidateTitles.addAll(item.getOtherNames());
            int best = 0;
            for (String target : animeTitles) {
                for (String candidate : candidateTitles) {
                    best = Math.max(best, titleSimilarity(target, candidate));
                }
            }
            if (animeTitles.isEmpty()) best = titleSimilarity(searchTitle, item.getName());
            best = applySeasonPenalty(best, animeTitles, candidateTitles);
            ranked.add(new MatchResult(item, best));
        }
        Collections.sort(ranked, (a, b) -> Integer.compare(b.score, a.score));
        return ranked;
    }

    private int titleSimilarity(String first, String second) {
        String a = normalize(first), b = normalize(second);
        if (a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 100;
        String sortedA = sortTokens(a), sortedB = sortTokens(b);
        int ratio = levenshteinRatio(sortedA, sortedB);
        int token = tokenCoverage(a, b);
        int contains = (a.contains(b) || b.contains(a)) ? 82 : 0;
        return Math.max(contains, Math.max(ratio, token));
    }

    private int tokenCoverage(String a, String b) {
        Set<String> left = new LinkedHashSet<>(java.util.Arrays.asList(a.split(" ")));
        Set<String> right = new LinkedHashSet<>(java.util.Arrays.asList(b.split(" ")));
        left.remove(""); right.remove("");
        if (left.isEmpty() || right.isEmpty()) return 0;
        int common = 0;
        for (String token : left) if (right.contains(token)) common++;
        double precision = (double) common / right.size();
        double recall = (double) common / left.size();
        double f1 = precision + recall == 0 ? 0 : 2 * precision * recall / (precision + recall);
        return (int) Math.round(f1 * 100);
    }

    private int levenshteinRatio(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previous[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous; previous = current; current = swap;
        }
        int max = Math.max(a.length(), b.length());
        return max == 0 ? 100 : (int) Math.round((1.0 - (double) previous[b.length()] / max) * 100);
    }

    private String sortTokens(String value) {
        String[] tokens = value.split(" ");
        java.util.Arrays.sort(tokens);
        return android.text.TextUtils.join(" ", tokens);
    }

    private String normalize(String value) {
        if (value == null) return "";
        String plain = Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return plain.toLowerCase(Locale.ROOT).replace('&', ' ')
                .replaceAll("[^a-z0-9]+", " ").replaceAll("\\s+", " ").trim();
    }

    private int applySeasonPenalty(int score, List<String> targets, List<String> candidates) {
        Integer targetSeason = null;
        for (String title : targets) {
            Integer detected = detectSeason(title);
            if (detected != null) { targetSeason = detected; break; }
        }
        if (targetSeason == null) return score;
        Integer candidateSeason = null;
        for (String title : candidates) {
            Integer detected = detectSeason(title);
            if (detected != null) { candidateSeason = detected; break; }
        }
        if (candidateSeason == null) return Math.max(0, score - 12);
        return candidateSeason.equals(targetSeason) ? score : Math.max(0, score - 45);
    }

    private Integer detectSeason(String title) {
        if (title == null) return null;
        String value = title.toLowerCase(Locale.ROOT);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:season|series|part|cour)\\s*(\\d+|first|second|third|fourth|fifth|final|ii|iii|iv|v)|\\b(\\d+)(?:st|nd|rd|th)\\s+season\\b|\\bs(\\d{1,2})\\b")
                .matcher(value);
        if (!m.find()) {
            java.util.regex.Matcher trailing = java.util.regex.Pattern.compile("(?:^|\\s)(\\d{1,2}|ii|iii|iv|v)$")
                    .matcher(value.trim());
            if (!trailing.find()) return null;
            String suffix = trailing.group(1);
            switch (suffix) {
                case "ii": return 2; case "iii": return 3; case "iv": return 4; case "v": return 5;
                default: try { return Integer.parseInt(suffix); } catch (Exception ignored) { return null; }
            }
        }
        String number = m.group(1) != null ? m.group(1) : (m.group(2) != null ? m.group(2) : m.group(3));
        if (number == null) return null;
        switch (number) {
            case "first": return 1; case "second": return 2; case "third": return 3;
            case "fourth": return 4; case "fifth": return 5; case "final": return 99;
            case "ii": return 2; case "iii": return 3; case "iv": return 4; case "v": return 5;
            default: try { return Integer.parseInt(number); } catch (Exception ignored) { return null; }
        }
    }

    private String stripSeasonMarkers(String title) {
        if (title == null) return "";
        String cleaned = title.replaceAll("(?i)\\b(?:season|series|part|cour)\\s*(?:\\d+|first|second|third|fourth|fifth|final|ii|iii|iv|v)\\b", " ")
                .replaceAll("(?i)\\b(?:\\d+)(?:st|nd|rd|th)\\s+season\\b", " ")
                .replaceAll("(?i)\\bs\\d{1,2}\\b", " ")
                .replaceAll("\\s+", " ").trim();
        return cleaned;
    }

    private double parseEpisodeNumber(String value) {
        if (value == null) return Double.MAX_VALUE;
        try {
            String clean = value.replaceAll("[^0-9.]", "");
            return clean.isEmpty() ? Double.MAX_VALUE : Double.parseDouble(clean);
        } catch (Exception ignored) {
            return Double.MAX_VALUE;
        }
    }

    private void addMessageRow(String message) {
        TextView text = new TextView(activity);
        text.setText(message);
        text.setTextColor(activity.getResources().getColor(R.color.text_secondary));
        text.setPadding(0, 20, 0, 20);
        episodesList.addView(text);
    }

    private void showMessage(String message) {
        if (disposed) return;
        selectedText.setText(message);
        episodesHeader.setText("Episodes");
        episodesList.removeAllViews();
        rangeContainer.removeAllViews();
        rangeContainer.setVisibility(View.GONE);
        addMessageRow(message);
    }

    private void showLoading(boolean show) {
        if (disposed) return;
        loaderOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        loader.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private String safeMessage(Throwable error) {
        return error == null || error.getMessage() == null ? "unknown error" : error.getMessage();
    }
}
