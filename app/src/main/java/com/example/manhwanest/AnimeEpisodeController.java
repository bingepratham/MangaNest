package com.example.manhwanest;

import com.example.manhwanest.ui.sheets.Sheets;

import com.example.manhwanest.ui.episodes.EpisodeListCallbacks;
import com.example.manhwanest.ui.episodes.EpisodeListHost;
import com.example.manhwanest.ui.episodes.EpisodeRow;
import com.example.manhwanest.ui.feedback.Feedback;
import com.example.manhwanest.ui.sources.SourceHealth;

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

import com.example.manhwanest.scrapers.AutoSearchMedia;
import com.example.manhwanest.scrapers.Episode;
import com.example.manhwanest.scrapers.EpisodeLoadResult;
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
    // Saikou's Media fields used by autoSearch: userPreferredName, nameRomaji, synonyms.
    private String preferredTitle = "";
    private String romajiTitle = "";
    private final List<String> synonymTitles = new ArrayList<>();
    // Full AniList title set, only handed to the player's own source switcher.
    private final List<String> playerTitles = new ArrayList<>();
    // Saikou's epsLoaded: per-source result for this anime, so switching back is instant.
    private final java.util.Map<String, EpisodeLoadResult> episodeCache = new java.util.HashMap<>();
    private kotlinx.coroutines.Job episodeJob;
    private BaseAnimeParser parser;
    private ShowResponse selectedShow;
    private List<Episode> episodes = new ArrayList<>();
    private boolean loading = false;
    private int streamRequest = 0;
    private com.example.manhwanest.ui.stream.StreamCard streamCard;
    private static final String DOWNLOADS = "Downloads";
    private java.util.Map<String, String> downloadIds = new java.util.HashMap<>();
    private boolean loaded = false;
    private int currentProgress = 0;
    private volatile boolean disposed = false;
    private final EpisodeListHost host;
    private ProgressSync progressSync;

    /** Lets the controller write watch progress to AniList through the Detail screen. */
    public interface ProgressSync {
        boolean canSync();                 // signed in and the title has an AniList id
        String apiStatus();                // "" when the title is not on the user's list
        int totalEpisodes();               // 0 when unknown
        void write(int progress, String apiStatus, SyncDone done);
    }

    public interface SyncDone { void onDone(boolean ok); }

    public void setProgressSync(ProgressSync sync) { this.progressSync = sync; }
    private androidx.activity.OnBackPressedCallback selectionBack;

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
        if (!DOWNLOADS.equals(selectedSource) && findEntry(selectedSource) == null && !entries.isEmpty()) {
            selectedSource = entries.get(0).getDisplayName();
        }
        sourceName.setText(selectedSource);
        episodesHeader.setText(activity.getString(R.string.episodes));

        // The episode list is drawn with Compose; the old range scroller and list stay hidden.
        View rangeScroll = (View) rangeContainer.getParent();
        ViewGroup content = (ViewGroup) rangeScroll.getParent();
        int at = content.indexOfChild(rangeScroll);
        rangeScroll.setVisibility(View.GONE);
        episodesList.setVisibility(View.GONE);
        host = new EpisodeListHost(activity, content, at, new EpisodeListCallbacks() {
            @Override public void onOpen(int index) {
                if (index >= 0 && index < episodes.size()) loadServers(episodes.get(index), null);
            }

            @Override public void onDelete(List<Integer> indices) {
                confirmDelete(indices);
            }

            @Override public void onDownload(List<Integer> indices) {
                List<Episode> chosen = new ArrayList<>();
                for (int index : indices) {
                    if (index >= 0 && index < episodes.size()) chosen.add(episodes.get(index));
                }
                if (chosen.isEmpty()) return;
                if (chosen.size() > 1
                        && com.example.manhwanest.download.anime.AnimeBatchDownloader.isRunning()) {
                    Feedback.error(activity, activity.getString(R.string.still_adding_the_last_batch_try_again_sh));
                    return;
                }
                loadServers(chosen.get(0), chosen);
            }

            @Override public void onSetWatched(List<Integer> indices, boolean watched) {
                setWatched(indices, watched);
            }

            @Override public void onRangeSelected(int start) {
                currentRangeStart = start;
                pushToHost();
            }

            @Override public void onSelectionChanged(boolean active) {
                if (selectionBack != null) selectionBack.setEnabled(active);
            }
        });
        if (activity instanceof androidx.activity.ComponentActivity) {
            androidx.activity.ComponentActivity owner = (androidx.activity.ComponentActivity) activity;
            selectionBack = new androidx.activity.OnBackPressedCallback(false) {
                @Override public void handleOnBackPressed() { host.clearSelection(); }
            };
            owner.getOnBackPressedDispatcher().addCallback(owner, selectionBack);
        }
    }

    /**
     * Called when the owning Activity is destroyed.
     * ScraperBridge does not expose a cancellation handle, so callbacks are
     * ignored after disposal to prevent touching views owned by a dead Activity.
     */
    public void dispose() {
        disposed = true;
        if (streamCard != null) streamCard.close();
        loading = false;
        if (episodeJob != null) { episodeJob.cancel(null); episodeJob = null; }
        if (parser != null) parser.setShowUserTextListener(null);
    }

    public void setTitle(String title) {
        if (title != null && !title.trim().isEmpty() && !title.equals(searchTitle)) {
            searchTitle = title.trim();
            resetLoadedResults();
        }
    }

    public void setAniListMediaId(int value) {
        int next = value > 0 ? value : -1;
        if (next != aniListMediaId) episodeCache.clear();
        aniListMediaId = next;
    }
    public void setAniListEpisodeCount(int count) { aniListEpisodeCount = Math.max(0, count); }

    /** MyAnimeList ID used by AniSkip timestamp lookup. */
    public void setMalId(int value) {
        malId = value > 0 ? value : -1;
    }

    /**
     * The AniList fields Saikou's autoSearch uses: preferred title, Romaji title and synonyms.
     * Native/English titles are only used if they are also the preferred title or a synonym.
     */
    public void setAnimeMetadata(String preferred, String romaji, List<String> synonyms) {
        preferredTitle = preferred == null ? "" : preferred;
        romajiTitle = romaji == null ? "" : romaji;
        synonymTitles.clear();
        if (synonyms != null) synonymTitles.addAll(synonyms);
        episodeCache.clear();
        resetLoadedResults();
    }

    /** Full AniList title set for the player's own source switcher (not used by autoSearch). */
    public void setPlayerTitles(List<String> titles) {
        playerTitles.clear();
        if (titles != null) playerTitles.addAll(titles);
    }

    private void resetLoadedResults() {
        loaded = false;
        selectedShow = null;
        episodes.clear();
        currentRangeStart = 0;
        host.clear();
    }

    private final java.util.Set<String> triedSources = new java.util.HashSet<>();
    private String fallbackFrom;

    private boolean tryNextSource(String failed) {
        triedSources.add(failed);
        for (int i = 0; i < entries.size(); i++) {
            String name = entries.get(i).getDisplayName();
            if (triedSources.contains(name)) continue;
            if (fallbackFrom == null) fallbackFrom = failed;
            switchTo(name);
            return true;
        }
        return false;
    }

    /** Nothing worked: go back to the chosen source and offer a retry. */
    private void restoreOriginalSource() {
        String original = fallbackFrom;
        fallbackFrom = null;
        triedSources.clear();
        cancelEpisodeJob();
        selectedSource = original;
        sourceName.setText(original);
        parser = null;
        loaded = true;
        showMessage(activity.getString(R.string.no_episodes_anywhere), () -> {
            loaded = false;
            load();
        });
    }

    private void switchTo(String name) {
        cancelEpisodeJob();
        selectedSource = name;
        sourceName.setText(name);
        parser = null;
        selectedShow = null;
        episodes.clear();
        loaded = false;
        host.clear();
        currentRangeStart = 0;
        load();
    }

    private boolean exactTitle(String found) {
        String wanted = plain(found);
        if (wanted.isEmpty()) return false;
        if (wanted.equals(plain(preferredTitle)) || wanted.equals(plain(romajiTitle))) return true;
        for (String synonym : synonymTitles) if (wanted.equals(plain(synonym))) return true;
        return false;
    }

    private static String plain(String value) {
        return value == null ? "" : value.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    public void load() {
        if (disposed || loading) return;
        if (DOWNLOADS.equals(selectedSource)) {
            loadDownloads();
            return;
        }
        if (loaded || searchTitle.trim().isEmpty()) return;
        parser = parserForSelectedSource();
        if (parser == null) {
            showMessage(activity.getString(R.string.no_anime_sources_are_available));
            return;
        }
        if (aniListMediaId <= 0) {
            showMessage(activity.getString(R.string.missing_anilist_id_can_t_match, selectedSource));
            return;
        }

        final String source = selectedSource;
        final BaseAnimeParser activeParser = parser;

        // Saikou's epsLoaded: reuse what this source already returned for this anime.
        EpisodeLoadResult cached = episodeCache.get(source);
        if (cached != null) {
            applyLoadResult(cached);
            return;
        }

        loading = true;
        showLoading(true);
        selectedText.setText(activity.getString(R.string.searching, source));

        // Saikou shows the parser's live status ("Searching : title", "Selected : name").
        activeParser.setShowUserTextListener(message -> {
            activity.runOnUiThread(() -> {
                if (!disposed && loading && source.equals(selectedSource)) selectedText.setText(message);
            });
            return kotlin.Unit.INSTANCE;
        });

        AutoSearchMedia media = new AutoSearchMedia(
                aniListMediaId, preferredTitle, romajiTitle, new ArrayList<>(synonymTitles));
        episodeJob = ScraperBridge.loadEpisodesFromMedia(activity, activeParser, media,
                new ScraperCallback<EpisodeLoadResult>() {
                    @Override public void onSuccess(EpisodeLoadResult result) {
                        if (disposed || !source.equals(selectedSource)) return;
                        boolean usable = result.getShow() != null && !result.getEpisodes().isEmpty()
                                && (fallbackFrom == null || exactTitle(result.getShow().getName()));
                        if (!usable && tryNextSource(source)) return;
                        if (usable && fallbackFrom != null) {
                            Feedback.info(activity, activity.getString(
                                    R.string.switched_source, fallbackFrom, source));
                        } else if (!usable && fallbackFrom != null) {
                            restoreOriginalSource();
                            return;
                        }
                        fallbackFrom = null;
                        triedSources.clear();
                        episodeCache.put(source, result);
                        applyLoadResult(result);
                    }

                    @Override public void onError(Throwable error) {
                        if (disposed || !source.equals(selectedSource)) return;
                        if (tryNextSource(source)) return;
                        if (fallbackFrom != null) {
                            restoreOriginalSource();
                            return;
                        }
                        triedSources.clear();
                        loading = false;
                        showLoading(false);
                        loaded = true;
                        showMessage(activity.getString(R.string.couldn_t_load_episodes, safeMessage(error)), () -> {
                            episodeCache.remove(source);
                            loaded = false;
                            load();
                        });
                    }
                });
    }

    private void confirmDelete(List<Integer> indices) {
        if (!DOWNLOADS.equals(selectedSource)) return;
        List<Episode> chosen = new ArrayList<>();
        for (int index : indices) {
            if (index >= 0 && index < episodes.size()) chosen.add(episodes.get(index));
        }
        if (chosen.isEmpty()) return;
        String what = chosen.size() == 1
                ? activity.getString(R.string.episode, chosen.get(0).getNumber()) : activity.getString(R.string.n_episodes, chosen.size());
        Sheets.confirm(activity, activity.getString(R.string.delete_download), activity.getString(R.string.will_be_removed, what),
                activity.getString(R.string.delete), true, () -> deleteDownloads(chosen));
    }

    private void deleteDownloads(List<Episode> chosen) {
        if (disposed || !DOWNLOADS.equals(selectedSource)) return;
        java.util.Set<String> ids = com.example.manhwanest.download.anime.AnimeDownloadStatus.INSTANCE
                .getItems().getValue().keySet();
        for (Episode episode : chosen) {
            String wanted = aniListMediaId + "-" + episode.getNumber() + "-";
            // The same episode may be saved in more than one quality: remove them all.
            for (String id : ids) {
                if (id.startsWith(wanted)) {
                    com.example.manhwanest.download.anime.AnimeOfflineStore.INSTANCE.delete(activity, id);
                }
            }
            String listed = downloadIds.remove(episode.getNumber());
            if (listed != null && !ids.contains(listed)) {
                com.example.manhwanest.download.anime.AnimeOfflineStore.INSTANCE.delete(activity, listed);
            }
        }
        episodes.removeAll(chosen);
        if (episodes.isEmpty()) {
            host.clear();
            episodesHeader.setText(activity.getString(R.string.episodes_0));
            host.showMessage(activity.getString(R.string.no_downloaded_episodes_of_this_anime_yet), null, null);
        } else {
            renderEpisodes();
        }
    }

    /** The "Downloads" source: only what is saved on this device, no network search. */
    private void loadDownloads() {
        if (aniListMediaId <= 0) {
            showMessage(activity.getString(R.string.missing_anilist_id_can_t_list_downloads));
            return;
        }
        final int id = aniListMediaId;
        selectedText.setText(activity.getString(R.string.selected_title, DOWNLOADS));
        com.example.manhwanest.download.anime.AnimeOfflineStore.completed(activity, id, (saved, ids) -> {
            if (disposed || !DOWNLOADS.equals(selectedSource) || aniListMediaId != id) return;
            downloadIds = ids;
            selectedShow = null;
            episodes = new ArrayList<>(saved);
            Collections.sort(episodes, Comparator.comparingDouble(
                    episode -> parseEpisodeNumber(episode.getNumber())));
            if (episodes.isEmpty()) {
                host.clear();
                episodesHeader.setText(activity.getString(R.string.episodes_0));
                host.showMessage(activity.getString(R.string.no_downloaded_episodes_of_this_anime_yet), null, null);
                return;
            }
            renderEpisodes();
            AnimeEpisodeMetadataRepository.enrich(activity, id, episodes, enriched -> {
                if (disposed || !DOWNLOADS.equals(selectedSource) || aniListMediaId != id) return;
                episodes = new ArrayList<>(enriched);
                renderEpisodes();
            });
        });
    }

    private void applyLoadResult(EpisodeLoadResult result) {
        loading = false;
        showLoading(false);
        loaded = true;
        selectedShow = result.getShow();
        if (selectedShow == null) {
            showMessage(activity.getString(R.string.no_matching_anime_found_on_try_wrong_tit, selectedSource));
            return;
        }
        selectedText.setText(activity.getString(R.string.selected_title, selectedShow.getName()));
        episodes = new ArrayList<>(result.getEpisodes());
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

    /** Saikou cancels the running fetch whenever the source changes. */
    private void cancelEpisodeJob() {
        if (episodeJob != null) {
            episodeJob.cancel(null);
            episodeJob = null;
        }
        if (parser != null) parser.setShowUserTextListener(null);
        loading = false;
        showLoading(false);
    }

    private void renderEpisodes() {
        episodesHeader.setText(activity.getString(R.string.episodes_2, episodes.size()));
        if (episodes.isEmpty()) {
            host.showMessage(activity.getString(R.string.no_episodes_returned_by, selectedSource), null, null);
            updateProgress(currentProgress);
            return;
        }
        if (currentRangeStart < 0 || currentRangeStart >= episodes.size()) currentRangeStart = 0;
        updateProgress(currentProgress);     // also pushes the rows to the list
    }

    /** Resolves progress / watched / thumbnails for every episode and hands them to the Compose list. */
    private void pushToHost() {
        if (disposed || episodes.isEmpty()) return;
        String scope = progressScope();
        Episode target = continueTarget(currentProgress);
        String showCover = selectedShow == null || selectedShow.getCoverUrl() == null
                ? null : selectedShow.getCoverUrl().getUrl();
        List<EpisodeRow> rows = new ArrayList<>(episodes.size());
        for (int i = 0; i < episodes.size(); i++) {
            Episode e = episodes.get(i);
            float fraction = progressStore.fraction(scope, e.getNumber());
            boolean watched = isWatched(e);
            boolean isContinue = e == target && (!watched || EpisodeProgressStore.isPartial(fraction));
            String thumb = e.getThumbnail() == null ? null : e.getThumbnail().getUrl();
            if (thumb == null || thumb.trim().isEmpty()) thumb = showCover;
            rows.add(new EpisodeRow(i,
                    e.getNumber() == null ? "?" : e.getNumber(),
                    e.getTitle() == null ? "" : e.getTitle(),
                    e.getDescription(), thumb, e.isFiller(), watched, fraction, isContinue));
        }
        host.setMediaId(aniListMediaId);
        host.setDownloadsMode(DOWNLOADS.equals(selectedSource));
        host.update(rows, currentRangeStart, EPISODES_PER_RANGE);
    }

    /**
     * Marks episodes watched / unwatched and keeps AniList in step, with Undo.
     *
     * AniList stores ONE number (episodes watched), so:
     *   watched   -> progress becomes the highest selected episode (if that is further than now);
     *                the last episode completes the show, like the player does
     *   unwatched -> progress drops to just before the lowest selected episode; episodes above it
     *                stop counting as watched too
     */
    private void setWatched(List<Integer> indices, boolean watched) {
        final List<Integer> touched = new ArrayList<>();
        final java.util.Set<Integer> seen = new java.util.HashSet<>();
        double min = Double.MAX_VALUE;
        double max = 0;
        int selectedCount = 0;
        String lastNumber = "";
        for (int i : indices) {
            if (i < 0 || i >= episodes.size() || !seen.add(i)) continue;
            double n = parseEpisodeNumber(episodes.get(i).getNumber());
            min = Math.min(min, n);
            max = Math.max(max, n);
            touched.add(i);
            selectedCount++;
            lastNumber = episodes.get(i).getNumber();
        }
        if (touched.isEmpty()) return;

        final int beforeProgress = currentProgress;
        final String beforeStatus = progressSync == null ? "" : progressSync.apiStatus();
        int newProgress = beforeProgress;
        String newStatus = beforeStatus;

        if (watched) {
            int top = (int) Math.floor(max);
            if (top > beforeProgress) {
                newProgress = top;
                int total = progressSync == null ? 0 : progressSync.totalEpisodes();
                if (total > 0 && top >= total) newStatus = "COMPLETED";
                else newStatus = "REPEATING".equals(beforeStatus) ? "REPEATING" : "CURRENT";
            }
        } else {
            int first = (int) Math.ceil(min);
            if (beforeProgress >= first) {
                newProgress = Math.max(0, first - 1);
                newStatus = "COMPLETED".equals(beforeStatus) ? "CURRENT" : beforeStatus;
                for (int i = 0; i < episodes.size(); i++) {      // the ones above stop being watched
                    double n = parseEpisodeNumber(episodes.get(i).getNumber());
                    if (n >= first && n <= beforeProgress && seen.add(i)) touched.add(i);
                }
            }
        }

        // remember everything we are about to change (flag + saved position) so Undo is exact
        final String scope = progressScope();
        final List<Boolean> beforeFlag = new ArrayList<>();   // null = nothing was decided before
        final List<long[]> beforePosition = new ArrayList<>();
        for (int i : touched) {
            String number = episodes.get(i).getNumber();
            beforeFlag.add(progressStore.watchedOverride(scope, number));
            beforePosition.add(progressStore.snapshot(scope, number));
            progressStore.setWatchedOverride(scope, number, watched);
            if (!watched) progressStore.clearPosition(scope, number);   // bar goes back to empty
        }
        pushToHost();

        final String base = selectedCount == 1
                ? activity.getString(watched ? R.string.episode_marked_watched : R.string.episode_marked_unwatched, lastNumber)
                : activity.getString(watched ? R.string.marked_episodes_watched : R.string.marked_episodes_unwatched, selectedCount);

        boolean progressChanges = newProgress != beforeProgress || !newStatus.equals(beforeStatus);
        boolean canSync = progressSync != null && progressSync.canSync();

        if (!progressChanges) {                       // AniList already agrees: nothing to send
            Feedback.success(activity, base, activity.getString(R.string.undo), () -> restoreFlags(touched, beforeFlag, beforePosition));
            return;
        }
        if (!canSync) {                               // flags are saved, but there is no account to sync
            Feedback.success(activity, activity.getString(R.string.log_in_to_sync_anilist, base), activity.getString(R.string.undo),
                    () -> restoreFlags(touched, beforeFlag, beforePosition));
            return;
        }

        final int sentProgress = newProgress;
        progressSync.write(newProgress, newStatus, ok -> {
            if (!ok) {
                restoreFlags(touched, beforeFlag, beforePosition);
                Feedback.error(activity, activity.getString(R.string.couldn_t_update_anilist), activity.getString(R.string.retry), () -> setWatched(indices, watched));
                return;
            }
            String note = watched ? activity.getString(R.string.anilist_updated)
                    : activity.getString(R.string.anilist_progress_set_to, sentProgress);
            Feedback.success(activity, base + note, activity.getString(R.string.undo), () -> {
                restoreFlags(touched, beforeFlag, beforePosition);
                String undoStatus = beforeStatus.isEmpty() ? "PLANNING" : beforeStatus;
                progressSync.write(beforeProgress, undoStatus, undoOk -> {
                    if (!undoOk) Feedback.error(activity, activity.getString(R.string.couldn_t_undo_on_anilist));
                });
            });
        });
    }

    private void restoreFlags(List<Integer> touched, List<Boolean> flags, List<long[]> positions) {
        String scope = progressScope();
        for (int k = 0; k < touched.size(); k++) {
            int idx = touched.get(k);
            if (idx >= episodes.size()) continue;
            String number = episodes.get(idx).getNumber();
            Boolean flag = flags.get(k);
            if (flag == null) progressStore.clearWatchedOverride(scope, number);
            else progressStore.setWatchedOverride(scope, number, flag);
            progressStore.restore(scope, number, positions.get(k));
        }
        pushToHost();
    }

    /**
     * Order of truth: an explicit choice (the eye, multi-select, or the player finishing the
     * episode) > a flag saved by an older version > finished playback > AniList progress.
     */
    private boolean isWatched(Episode episode) {
        String scope = progressScope();
        Boolean decided = progressStore.watchedOverride(scope, episode.getNumber());
        if (decided != null) return decided;
        String key = watchedKey(episode);
        if (watchedPrefs.contains(key)) return watchedPrefs.getBoolean(key, false);
        if (progressStore.fraction(scope, episode.getNumber()) >= EpisodeProgressStore.FINISHED) return true;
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

    private com.example.manhwanest.ui.stream.StreamCard streamCard() {
        if (streamCard == null) {
            // Dismissing the card makes any answer still on its way irrelevant.
            streamCard = new com.example.manhwanest.ui.stream.StreamCard(activity, () -> streamRequest++);
        }
        return streamCard;
    }

    private void loadServers(Episode episode, List<Episode> download) {
        if (DOWNLOADS.equals(selectedSource)) {
            String saved = downloadIds.get(episode.getNumber());
            if (download == null && saved != null) {
                com.example.manhwanest.download.anime.AnimeOfflineStore.INSTANCE.play(activity, saved);
            }
            return;
        }
        if (parser == null) return;
        final int request = ++streamRequest;
        final Runnable retry = () -> loadServers(episode, download);
        streamCard().loading();
        ScraperBridge.loadVideoServers(parser, episode.getLink(), episode.getExtra(),
                new ScraperCallback<List<VideoServer>>() {
                    @Override public void onSuccess(List<VideoServer> servers) {
                        if (disposed || request != streamRequest) return;
                        List<VideoServer> visibleServers = new ArrayList<>();
                        if (servers != null) {
                            for (VideoServer server : servers) if (!isHiddenServer(server)) visibleServers.add(server);
                        }
                        if (visibleServers.isEmpty()) {
                            streamCard().error(activity.getString(R.string.no_supported_servers_found_for_this_epis), retry);
                            return;
                        }
                        String[] labels = new String[visibleServers.size()];
                        for (int i = 0; i < visibleServers.size(); i++) labels[i] = visibleServers.get(i).getName();
                        streamCard().options(activity.getString(R.string.episode_select_server, episode.getNumber()),
                                labels, which -> extractServer(episode, visibleServers.get(which), download));
                    }

                    @Override public void onError(Throwable error) {
                        if (disposed || request != streamRequest) return;
                        streamCard().error(activity.getString(R.string.server_lookup_failed, safeMessage(error)), retry);
                    }
                });
    }

    private void extractServer(Episode episode, VideoServer server, List<Episode> download) {
        if (parser == null) return;
        final int request = streamRequest;
        final Runnable retry = () -> loadServers(episode, download);   // back to the server list
        streamCard().loading();
        ScraperBridge.getVideoExtractor(parser, server, new ScraperCallback<VideoExtractor>() {
            @Override public void onSuccess(VideoExtractor extractor) {
                if (disposed || request != streamRequest) return;
                ScraperBridge.extractVideo(extractor, new ScraperCallback<VideoContainer>() {
                    @Override public void onSuccess(VideoContainer container) {
                        if (disposed || request != streamRequest) return;
                        if (container == null || container.getVideos() == null || container.getVideos().isEmpty()) {
                            streamCard().error(activity.getString(R.string.this_server_did_not_return_a_playable_vi), retry);
                            return;
                        }
                        chooseQualityAndPlay(episode, server, container, download);
                    }

                    @Override public void onError(Throwable error) {
                        if (disposed || request != streamRequest) return;
                        streamCard().error(activity.getString(R.string.video_extraction_failed, safeMessage(error)), retry);
                    }
                });
            }

            @Override public void onError(Throwable error) {
                if (disposed || request != streamRequest) return;
                streamCard().error(activity.getString(R.string.could_not_open_server, safeMessage(error)), retry);
            }
        });
    }

    private void chooseQualityAndPlay(Episode episode, VideoServer server, VideoContainer container,
            List<Episode> download) {
        List<Video> videos = container.getVideos();
        if (videos.size() == 1) {
            streamCard().close();
            useVideo(episode, server, videos.get(0), container, download);
            return;
        }
        String[] labels = new String[videos.size()];
        for (int i = 0; i < videos.size(); i++) {
            Video video = videos.get(i);
            String quality = video.getQuality() == null ? activity.getString(R.string.auto_unknown) : video.getQuality() + "p";
            String format = video.getFormat() == null ? "" : video.getFormat().name();
            labels[i] = quality + (format.isEmpty() ? "" : " · " + format)
                    + (video.getExtraNote() == null ? "" : " · " + video.getExtraNote());
        }
        streamCard().options(activity.getString(R.string.choose_video_quality), labels, which -> {
            streamCard().close();
            useVideo(episode, server, videos.get(which), container, download);
        });
    }

    /** download == null means play; otherwise the episodes the user asked to save. */
    private void useVideo(Episode episode, VideoServer server, Video video, VideoContainer container,
            List<Episode> download) {
        if (download == null) {
            launchPlayer(episode, server, video, container);
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(
                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 8402);
        }
        String poster = selectedShow.getCoverUrl() == null ? "" : selectedShow.getCoverUrl().getUrl();
        if (download.size() > 1) {
            com.example.manhwanest.download.anime.AnimeBatchDownloader.start(activity, download,
                    selectedSource, server.getName(),
                    video.getQuality() == null ? 1080 : video.getQuality(),
                    selectedShow.getName(), poster, aniListMediaId, malId, aniListEpisodeCount);
            return;
        }
        String id = aniListMediaId + "-" + episode.getNumber() + "-" + selectedSource
                + "-" + server.getName() + "-" + video.getQuality();
        com.example.manhwanest.download.anime.AnimeOfflineStore.save(activity, id, video,
                container.getSubtitles(), selectedShow.getName(), episode.getNumber(),
                episode.getTitle(), poster, aniListMediaId, malId, aniListEpisodeCount, selectedSource);
        com.example.manhwanest.download.anime.AnimeLinkRefresher.save(
                activity, id, selectedSource, episode, server);
        com.example.manhwanest.download.anime.AnimeEpisodeDownloader.start(activity, video, id);
    }

    private void launchPlayer(Episode episode, VideoServer server, Video video, VideoContainer container) {
        android.content.Intent intent = new android.content.Intent(activity, AnimePlayerActivity.class);
        intent.putExtra(AnimePlayerActivity.EXTRA_VIDEO, video);
        intent.putExtra(AnimePlayerActivity.EXTRA_EPISODE_TITLE,
                activity.getString(R.string.episode, episode.getNumber())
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
                new ArrayList<>(playerTitles));
        intent.putExtra(AnimePlayerActivity.EXTRA_SHOW_POSTER,
                selectedShow.getCoverUrl() == null ? "" : selectedShow.getCoverUrl().getUrl());
        java.util.Map<String, String> episodeExtra = episode.getExtra();
        if (episodeExtra != null) {
            intent.putExtra(AnimePlayerActivity.EXTRA_SHOW_LOGO, episodeExtra.get("kenjitsu_logo"));
            intent.putExtra(AnimePlayerActivity.EXTRA_SHOW_BANNER, episodeExtra.get("kenjitsu_backdrop"));
        }
        intent.putExtra(AnimePlayerActivity.EXTRA_PAUSED_EPISODE_TITLE,
                episode.getTitle() == null || episode.getTitle().trim().isEmpty()
                        ? activity.getString(R.string.episode, episode.getNumber()) : episode.getTitle());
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
            else Feedback.info(activity, activity.getString(R.string.no_episodes_are_available_yet));
            return;
        }
        Episode target = continueTarget(progress);
        if (target != null) loadServers(target, null);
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
        if (!episodes.isEmpty()) pushToHost();
        updateProgress(currentProgress);
    }

    public void updateProgress(int progress) {
        if (disposed) return;
        currentProgress = Math.max(0, progress);
        if (!episodes.isEmpty()) pushToHost();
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
            continueText.setText(activity.getString(R.string.start_watching));
        } else {
            continueText.setText(activity.getString(progress <= 0 && !partial ? R.string.start_watching : R.string.continue_watching)
                    + activity.getString(R.string.episode_2, number));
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
        String[] names = new String[entries.size() + 1];
        for (int i = 0; i < entries.size(); i++) names[i] = entries.get(i).getDisplayName();
        names[entries.size()] = DOWNLOADS;
        SourceHealth.pick(activity, activity.getString(R.string.select_anime_source), names, selectedSource, true, searchTitle,
                which -> {
                    fallbackFrom = null;
                    triedSources.clear();
                    cancelEpisodeJob();
                    selectedSource = names[which];
                    sourceName.setText(selectedSource);
                    parser = null;
                    selectedShow = null;
                    episodes.clear();
                    loaded = false;
                    host.clear();
                    currentRangeStart = 0;
                    selectedText.setText(activity.getString(R.string.selected_source, selectedSource));
                    load();
                },
                new AutoSearchMedia(aniListMediaId, preferredTitle, romajiTitle,
                        new ArrayList<>(synonymTitles)));
    }

    public void confirmDefaultSource() {
        if (disposed) return;
        Sheets.confirm(activity, activity.getString(R.string.default_anime_source),
                activity.getString(R.string.use_as_your_default_anime_source, selectedSource), activity.getString(R.string.set_as_default), () -> {
                    activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit()
                            .putString(PREF_SOURCE, selectedSource).apply();
                    Feedback.success(activity, activity.getString(R.string.now_default_anime, selectedSource));
                });
    }

    public void showSearchTitleDialog(String currentTitle) {
        if (disposed) return;
        Sheets.input(activity, activity.getString(R.string.search_anime_source_by_title),
                currentTitle == null ? searchTitle : currentTitle, activity.getString(R.string.title_hint), activity.getString(R.string.search),
                activity.getString(R.string.reset), this::resetMatch, text -> {
                    String query = text.trim();
                    if (!query.isEmpty()) runManualSearch(query);
                });
    }

    /** Forget the saved match and let autoSearch pick again. */
    private void resetMatch() {
        if (disposed) return;
        cancelEpisodeJob();
        BaseAnimeParser active = parserForSelectedSource();
        if (active != null && aniListMediaId > 0) active.deleteSavedShowResponse(activity, aniListMediaId);
        episodeCache.remove(selectedSource);
        resetLoadedResults();
        load();
    }

    /** Saikou's manual override: search the source, let the user pick, save as "Selected". */
    private void runManualSearch(String query) {
        BaseAnimeParser active = parserForSelectedSource();
        if (active == null) return;
        parser = active;
        final String source = selectedSource;
        cancelEpisodeJob();
        showLoading(true);
        selectedText.setText(activity.getString(R.string.searching_2, source, query));
        episodeJob = ScraperBridge.search(active, query, new ScraperCallback<List<ShowResponse>>() {
            @Override public void onSuccess(List<ShowResponse> results) {
                if (disposed || !source.equals(selectedSource)) return;
                showLoading(false);
                if (results == null || results.isEmpty()) {
                    selectedText.setText(activity.getString(R.string.no_results_found));
                    return;
                }
                showSearchResultPicker(results);
            }

            @Override public void onError(Throwable error) {
                if (disposed || !source.equals(selectedSource)) return;
                showLoading(false);
                selectedText.setText(activity.getString(R.string.couldn_t_search, safeMessage(error)));
            }
        });
    }

    private void showSearchResultPicker(List<ShowResponse> results) {
        int count = Math.min(results.size(), 30);
        String[] labels = new String[count];
        for (int i = 0; i < count; i++) labels[i] = results.get(i).getName();
        Sheets.pick(activity, activity.getString(R.string.choose_the_correct_anime), Sheets.labels(labels), -1,
                which -> overrideWith(results.get(which)));
    }

    private void overrideWith(ShowResponse show) {
        if (disposed || parser == null || aniListMediaId <= 0) return;
        final String source = selectedSource;
        cancelEpisodeJob();
        loading = true;
        showLoading(true);
        selectedText.setText(activity.getString(R.string.selected_title, show.getName()));
        episodeJob = ScraperBridge.overrideEpisodes(activity, parser, aniListMediaId, show,
                new ScraperCallback<EpisodeLoadResult>() {
                    @Override public void onSuccess(EpisodeLoadResult result) {
                        if (disposed || !source.equals(selectedSource)) return;
                        episodeCache.put(source, result);
                        applyLoadResult(result);
                    }

                    @Override public void onError(Throwable error) {
                        if (disposed || !source.equals(selectedSource)) return;
                        loading = false;
                        showLoading(false);
                        loaded = true;
                        showMessage(activity.getString(R.string.couldn_t_load_episodes, safeMessage(error)),
                                () -> overrideWith(show));
                    }
                });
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

    private double parseEpisodeNumber(String value) {
        if (value == null) return Double.MAX_VALUE;
        try {
            String clean = value.replaceAll("[^0-9.]", "");
            return clean.isEmpty() ? Double.MAX_VALUE : Double.parseDouble(clean);
        } catch (Exception ignored) {
            return Double.MAX_VALUE;
        }
    }

    private void showMessage(String message) {
        showMessage(message, null);
    }

    private void showMessage(String message, Runnable retry) {
        if (disposed) return;
        selectedText.setText(message);
        episodesHeader.setText(activity.getString(R.string.episodes));
        host.showMessage(message, retry == null ? null : activity.getString(R.string.retry), retry);
    }

    private void showLoading(boolean show) {
        if (disposed) return;
        host.setLoading(show);
    }

    private String safeMessage(Throwable error) {
        return error == null || error.getMessage() == null ? "unknown error" : error.getMessage();
    }
}
