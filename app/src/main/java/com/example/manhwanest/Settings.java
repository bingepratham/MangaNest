package com.example.manhwanest;

import android.content.Context;
import android.content.SharedPreferences;

/** App preferences set from Profile (separate from the "user" prefs, so logout keeps them). */
public final class Settings {

    private Settings() {}

    private static final String PREFS = "settings";

    /** Reading sources the scraper layer supports. */
    public static final String[] SOURCES = {"MangaPill", "MangaKatana", "WeebCentral", "MangaRead", "Manhwa18", "MangaK"};

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Call once at startup so cards use the saved title language. */
    public static void init(Context c) {
        MediaParser.preferRomaji = isRomaji(c);
    }

    // ---- default reading source ----
    public static String getDefaultSource(Context c) {
        String s = prefs(c).getString("default_source", SOURCES[0]);
        for (String known : SOURCES) if (known.equals(s)) return s;
        return SOURCES[0];
    }

    public static void setDefaultSource(Context c, String source) {
        prefs(c).edit().putString("default_source", source).apply();
    }

    // ---- chapter view: grid or list (default list) ----
    public static boolean isChapterGrid(Context c) {
        return prefs(c).getBoolean("chapter_grid", false);
    }

    public static void setChapterGrid(Context c, boolean grid) {
        prefs(c).edit().putBoolean("chapter_grid", grid).apply();
    }

    // ---- title language ----
    public static boolean isRomaji(Context c) {
        return "romaji".equals(prefs(c).getString("title_lang", "english"));
    }

    public static void setRomaji(Context c, boolean romaji) {
        prefs(c).edit().putString("title_lang", romaji ? "romaji" : "english").apply();
        MediaParser.preferRomaji = romaji;
    }
}
