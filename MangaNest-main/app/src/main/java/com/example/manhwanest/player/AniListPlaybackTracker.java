package com.example.manhwanest.player;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.example.manhwanest.AniListApi;

/**
 * Syncs anime watching progress to AniList. AniList itself decides what happens:
 *
 *   not on list / Planning  -> ask "Start watching?"
 *   Paused / Dropped        -> ask "Continue watching?"
 *   Watching / Repeating    -> track silently
 *   Completed               -> do nothing
 *
 * Nothing about the anime is remembered locally except two opt-outs the viewer chose:
 * "don't ask again" and "tracking switched off in Settings".
 */
public final class AniListPlaybackTracker {
    public static final int PROMPT_NONE = 0;
    public static final int PROMPT_START = 1;
    public static final int PROMPT_CONTINUE = 2;

    public interface PromptCallback { void onResult(int prompt); }

    public interface Listener {
        void onEpisodeSaved(int episode, String status);
        void onSignInNeeded();
    }

    private static final String PREFS = "anilist_playback_tracking";
    private final Activity activity;
    private final int mediaId;
    private final int totalEpisodes;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;

    private boolean enabled;
    private boolean stateKnown;
    private String entryStatus = "";
    private int entryProgress;
    private int currentEpisode;
    private int lastSubmittedProgress;
    private int pendingProgress;

    public AniListPlaybackTracker(Activity activity, int mediaId, int totalEpisodes) {
        this.activity = activity;
        this.mediaId = mediaId;
        this.totalEpisodes = Math.max(0, totalEpisodes);
        prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public boolean isTrackingEnabled() { return enabled; }

    /** Highest episode number known to be watched (synced or pending). */
    public int getProgress() { return Math.max(lastSubmittedProgress, pendingProgress); }

    public void onEpisodeChanged(int episode) {
        if (mediaId <= 0 || episode <= 0) return;
        currentEpisode = episode;
    }

    private String token() {
        return activity.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null);
    }

    public boolean isSignedIn() {
        String token = token();
        return token != null && !token.trim().isEmpty();
    }

    public boolean canTrack() { return mediaId > 0 && isSignedIn(); }

    // ---- reading AniList's state ------------------------------------------------------------

    /** Looks the anime up on AniList and reports whether a question should be asked. */
    public void checkPrompt(PromptCallback callback) {
        if (!canTrack()) {
            enabled = false;
            stateKnown = false;
            callback.onResult(PROMPT_NONE);
            return;
        }
        AniListApi.fetchMediaListEntry(activity, mediaId, new AniListApi.AniListCallback() {
            @Override public void onSuccess(String status, int progress, int score) {
                main.post(() -> {
                    applyEntry(status, progress);
                    callback.onResult(promptKindNow());
                });
            }
            @Override public void onEmpty() {
                main.post(() -> {
                    applyEntry("", 0);
                    callback.onResult(promptKindNow());
                });
            }
            @Override public void onFailure(String error) {
                android.util.Log.w("MangaNest-AniList", "Lookup failed: " + error);
                main.post(() -> {
                    stateKnown = false;
                    enabled = false;
                    callback.onResult(PROMPT_NONE);
                });
            }
        });
    }

    private void applyEntry(String status, int progress) {
        entryStatus = status == null ? "" : status;
        entryProgress = Math.max(0, progress);
        stateKnown = true;
        lastSubmittedProgress = entryProgress;
        pendingProgress = entryProgress;
        boolean watching = "CURRENT".equals(entryStatus) || "REPEATING".equals(entryStatus);
        enabled = watching && !prefs.getBoolean(key("tracking_off"), false);
        android.util.Log.i("MangaNest-AniList", "AniList says status='" + entryStatus
                + "' progress=" + entryProgress + " -> tracking=" + enabled);
    }

    /** Which question (if any) applies right now, based only on AniList's state. */
    public int promptKindNow() {
        if (!stateKnown || enabled || !canTrack()) return PROMPT_NONE;
        if (prefs.getBoolean(key("dont_ask"), false)) return PROMPT_NONE;
        switch (entryStatus) {
            case "PAUSED":
            case "DROPPED":
                return PROMPT_CONTINUE;
            case "PLANNING":
            case "":
                return PROMPT_START;
            default:
                return PROMPT_NONE; // Completed (or anything else): leave it alone
        }
    }

    /** "paused" or "dropped", for the Continue question. */
    public String entryStatusLabel() {
        return "DROPPED".equals(entryStatus) ? "dropped" : "paused";
    }

    /** One line for the Settings sheet. */
    public String describe() {
        if (!isSignedIn()) return "Sign in to AniList to track this anime.";
        if (!stateKnown) return "AniList status unavailable right now.";
        String status;
        switch (entryStatus) {
            case "CURRENT": status = "Watching"; break;
            case "REPEATING": status = "Rewatching"; break;
            case "COMPLETED": status = "Completed"; break;
            case "PAUSED": status = "Paused"; break;
            case "DROPPED": status = "Dropped"; break;
            case "PLANNING": status = "Planning"; break;
            default: status = "Not on your list"; break;
        }
        return "On AniList: " + status + (enabled ? " · progress sync is on" : " · progress sync is off");
    }

    // ---- answers ---------------------------------------------------------------------------

    /** Yes: set to Watching (keeping progress when continuing a paused/dropped anime). */
    public void answerYes() {
        boolean keepProgress = "PAUSED".equals(entryStatus) || "DROPPED".equals(entryStatus);
        int progress = keepProgress ? entryProgress : 0;
        startTracking(progress, "CURRENT");
    }

    /** No: play without tracking. With [dontAskAgain] the question stops for this anime. */
    public void answerNo(boolean dontAskAgain) {
        enabled = false;
        if (dontAskAgain) prefs.edit().putBoolean(key("dont_ask"), true).apply();
    }

    /** Settings switch. On behaves like Yes; off stays off even if AniList says Watching. */
    public void setTrackingEnabled(boolean on) {
        if (!canTrack()) return;
        if (!on) {
            enabled = false;
            prefs.edit().putBoolean(key("tracking_off"), true).apply();
            return;
        }
        prefs.edit().remove(key("tracking_off")).remove(key("dont_ask")).apply();
        if (!stateKnown) {
            checkPrompt(kind -> { if (stateKnown) enableFromSettings(); });
            return;
        }
        enableFromSettings();
    }

    private void enableFromSettings() {
        switch (entryStatus) {
            case "CURRENT":
            case "REPEATING":
                enabled = true; // already Watching/Rewatching: just turn syncing on
                break;
            case "COMPLETED":
                startTracking(0, "REPEATING"); // rewatch without losing the completion
                break;
            case "PAUSED":
            case "DROPPED":
                startTracking(entryProgress, "CURRENT");
                break;
            default:
                startTracking(0, "CURRENT");
        }
    }

    private void startTracking(int progress, String status) {
        enabled = true;
        lastSubmittedProgress = progress;
        pendingProgress = progress;
        entryStatus = status;
        entryProgress = progress;
        save(progress, status, false);
    }

    // ---- progress at 85% -------------------------------------------------------------------

    public void onPlaybackPosition(long positionMs, long durationMs) {
        if (!enabled || currentEpisode <= 0 || durationMs <= 0L || positionMs < 0L) return;
        if (positionMs < (long) (durationMs * 0.85d) || currentEpisode <= pendingProgress) return;
        pendingProgress = currentEpisode;
        boolean completed = totalEpisodes > 0 && currentEpisode >= totalEpisodes;
        save(currentEpisode, completed ? "COMPLETED" : "CURRENT", true);
    }

    private void save(int progress, String status, boolean announce) {
        String token = token();
        if (token == null || token.trim().isEmpty()) {
            if (announce && listener != null) listener.onSignInNeeded();
            return;
        }
        AniListApi.saveToList(activity, token, mediaId, progress, status, new AniListApi.ApiCallback() {
            @Override public void onSuccess(org.json.JSONObject response) {
                main.post(() -> {
                    lastSubmittedProgress = Math.max(lastSubmittedProgress, progress);
                    entryStatus = status;
                    entryProgress = Math.max(entryProgress, progress);
                    if (announce && listener != null) listener.onEpisodeSaved(progress, status);
                });
            }
            @Override public void onError(String error) {
                android.util.Log.w("MangaNest-AniList", "Progress sync failed: " + error);
                pendingProgress = Math.min(pendingProgress, lastSubmittedProgress);
            }
        });
    }

    private String key(String suffix) { return mediaId + "_" + suffix; }
}
