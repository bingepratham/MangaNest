package com.example.manhwanest;

import android.content.Context;
import android.content.SharedPreferences;

/** Reader settings, persisted in SharedPreferences ("reader_settings"). */
public final class ReaderPrefs {

    private ReaderPrefs() {}

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences("reader_settings", Context.MODE_PRIVATE);
    }

    // ---- per-series reading mode ----
    // While a reader is open for a series, mode / direction / fit are read from that series' own
    // saved values first and fall back to the global default. Changing them saves BOTH the series
    // value and the global default (so a brand-new series starts with what you used last).
    private static volatile int activeSeries = -1;

    public static void setActiveSeries(int mediaId) { activeSeries = mediaId; }

    /** Only clears if [mediaId] is still the active series (a newer reader may have taken over). */
    public static void clearActiveSeries(int mediaId) { if (activeSeries == mediaId) activeSeries = -1; }

    private static String seriesKey(String key) { return "s" + activeSeries + "_" + key; }

    private static boolean readMode(Context c, String key, boolean def) {
        SharedPreferences sp = p(c);
        if (activeSeries > 0 && sp.contains(seriesKey(key))) return sp.getBoolean(seriesKey(key), def);
        return sp.getBoolean(key, def);
    }

    private static void writeMode(Context c, String key, boolean v) {
        SharedPreferences.Editor e = p(c).edit().putBoolean(key, v);
        if (activeSeries > 0) e.putBoolean(seriesKey(key), v);
        e.apply();
    }

    // reading mode: false = webtoon (vertical scroll), true = paged
    public static boolean isPaged(Context c) { return readMode(c, "paged", false); }
    public static void setPaged(Context c, boolean v) { writeMode(c, "paged", v); }

    // paged direction: false = left-to-right, true = right-to-left
    public static boolean isRtl(Context c) { return readMode(c, "rtl", false); }
    public static void setRtl(Context c, boolean v) { writeMode(c, "rtl", v); }

    // paged fit: false = fit screen, true = fit width
    public static boolean isFitWidth(Context c) { return readMode(c, "fit_width", false); }
    public static void setFitWidth(Context c, boolean v) { writeMode(c, "fit_width", v); }

    // webtoon gap in dp: 0 / 8 / 16
    public static int gapDp(Context c) { return p(c).getInt("gap_dp", 0); }
    public static void setGapDp(Context c, int v) { p(c).edit().putInt("gap_dp", v).apply(); }

    public static boolean autoContinue(Context c) { return p(c).getBoolean("auto_continue", true); }
    public static void setAutoContinue(Context c, boolean v) { p(c).edit().putBoolean("auto_continue", v).apply(); }

    public static boolean tapZones(Context c) { return p(c).getBoolean("tap_zones", true); }
    public static void setTapZones(Context c, boolean v) { p(c).edit().putBoolean("tap_zones", v).apply(); }

    public static boolean volumeKeys(Context c) { return p(c).getBoolean("volume_keys", false); }
    public static void setVolumeKeys(Context c, boolean v) { p(c).edit().putBoolean("volume_keys", v).apply(); }

    public static boolean keepScreenOn(Context c) { return p(c).getBoolean("keep_on", true); }
    public static void setKeepScreenOn(Context c, boolean v) { p(c).edit().putBoolean("keep_on", v).apply(); }

    public static boolean fullscreen(Context c) { return p(c).getBoolean("fullscreen", true); }
    public static void setFullscreen(Context c, boolean v) { p(c).edit().putBoolean("fullscreen", v).apply(); }

    public static boolean customBrightness(Context c) { return p(c).getBoolean("custom_brightness", false); }
    public static void setCustomBrightness(Context c, boolean v) { p(c).edit().putBoolean("custom_brightness", v).apply(); }

    /** 0.05 - 1.0 */
    public static float brightness(Context c) { return p(c).getFloat("brightness", 0.6f); }
    public static void setBrightness(Context c, float v) { p(c).edit().putFloat("brightness", v).apply(); }
}
