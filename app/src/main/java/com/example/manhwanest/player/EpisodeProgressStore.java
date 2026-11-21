package com.example.manhwanest.player;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Remembers how far the viewer got in each anime episode, so playback can resume where it
 * stopped and the app can draw a per-episode orange progress line.
 *
 * Entries are keyed by the anime (AniList id, or its title as a fallback) and the episode number,
 * not by source or server, so switching sources keeps the position.
 */
public final class EpisodeProgressStore {
    /** At or beyond this fraction an episode counts as finished: it restarts from 0 next time. */
    public static final float FINISHED = 0.95f;
    private static final long MIN_RESUME_MS = 10_000L;
    private static final long REWIND_ON_RESUME_MS = 2_000L;
    private static final String PREFS = "anime_episode_positions";

    private final SharedPreferences prefs;

    public EpisodeProgressStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Same value in the Detail screen and the player, so both read the same entries. */
    public static String scope(int aniListMediaId, String showName) {
        if (aniListMediaId > 0) return "m" + aniListMediaId;
        return "t" + (showName == null ? "" : showName.trim().toLowerCase(Locale.ROOT));
    }

    /** "05", "5" and "5.0" all become "5"; "12.5" stays "12.5". */
    public static String normalize(String number) {
        if (number == null) return "";
        String trimmed = number.trim();
        try {
            double value = Double.parseDouble(trimmed);
            if (value == Math.rint(value)) return String.valueOf((long) value);
            return String.valueOf(value);
        } catch (NumberFormatException ignored) {
            return trimmed;
        }
    }

    private static String key(String scope, String episode, String field) {
        return scope + "|" + normalize(episode) + "|" + field;
    }

    public void save(String scope, String episodeNumber, long positionMs, long durationMs) {
        if (durationMs <= 0L || positionMs < 0L || normalize(episodeNumber).isEmpty()) return;
        long position = Math.min(positionMs, durationMs);
        prefs.edit()
                .putLong(key(scope, episodeNumber, "pos"), position)
                .putLong(key(scope, episodeNumber, "dur"), durationMs)
                .putString(scope + "|last", normalize(episodeNumber))
                .apply();
    }

    /** 0..1 of the episode watched so far (1 when finished). */
    public float fraction(String scope, String episodeNumber) {
        long duration = prefs.getLong(key(scope, episodeNumber, "dur"), 0L);
        if (duration <= 0L) return 0f;
        long position = prefs.getLong(key(scope, episodeNumber, "pos"), 0L);
        return Math.max(0f, Math.min(1f, position / (float) duration));
    }

    /** Where to start this episode: 0 unless it was left part-way through. */
    public long resumePosition(String scope, String episodeNumber) {
        long duration = prefs.getLong(key(scope, episodeNumber, "dur"), 0L);
        long position = prefs.getLong(key(scope, episodeNumber, "pos"), 0L);
        if (duration <= 0L || position < MIN_RESUME_MS) return 0L;
        if (position / (float) duration >= FINISHED) return 0L;
        return Math.max(0L, position - REWIND_ON_RESUME_MS);
    }

    /** The episode of this anime that was played most recently, or null. */
    public String lastEpisode(String scope) {
        return prefs.getString(scope + "|last", null);
    }

    // ---- watched flag (an explicit choice always beats anything derived from playback) ----

    /** TRUE / FALSE if the viewer (or the player) decided, null if nothing was decided yet. */
    public Boolean watchedOverride(String scope, String episodeNumber) {
        String k = key(scope, episodeNumber, "watched");
        return prefs.contains(k) ? Boolean.valueOf(prefs.getBoolean(k, false)) : null;
    }

    public void setWatchedOverride(String scope, String episodeNumber, boolean watched) {
        prefs.edit().putBoolean(key(scope, episodeNumber, "watched"), watched).apply();
    }

    public void clearWatchedOverride(String scope, String episodeNumber) {
        prefs.edit().remove(key(scope, episodeNumber, "watched")).apply();
    }

    /** Called by the player when an episode is finished (or past the point AniList counts it). */
    public void markWatched(String scope, String episodeNumber) {
        if (normalize(episodeNumber).isEmpty()) return;
        if (Boolean.TRUE.equals(watchedOverride(scope, episodeNumber))) return;
        setWatchedOverride(scope, episodeNumber, true);
    }

    // ---- saved position: reset on "unwatched", restored on Undo ----

    /** {positionMs, durationMs}; zeros when nothing was saved. */
    public long[] snapshot(String scope, String episodeNumber) {
        return new long[]{
                prefs.getLong(key(scope, episodeNumber, "pos"), 0L),
                prefs.getLong(key(scope, episodeNumber, "dur"), 0L)
        };
    }

    public void restore(String scope, String episodeNumber, long[] snapshot) {
        if (snapshot == null || snapshot.length < 2 || snapshot[1] <= 0L) {
            clearPosition(scope, episodeNumber);
            return;
        }
        prefs.edit()
                .putLong(key(scope, episodeNumber, "pos"), snapshot[0])
                .putLong(key(scope, episodeNumber, "dur"), snapshot[1])
                .apply();
    }

    public void clearPosition(String scope, String episodeNumber) {
        prefs.edit()
                .remove(key(scope, episodeNumber, "pos"))
                .remove(key(scope, episodeNumber, "dur"))
                .apply();
    }

    public static boolean isPartial(float fraction) {
        return fraction > 0.01f && fraction < FINISHED;
    }
}
