package com.example.manhwanest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One place that turns AniList JSON into Manga objects.
 * Used by Home now, and by Manga / Anime / Library / Search later.
 */
public final class MediaParser {

    private MediaParser() {}

    public static final String MANGA = "MANGA";
    public static final String ANIME = "ANIME";

    /** data.Page.media[] -> list */
    public static List<Manga> parsePage(JSONObject response, String type) {
        List<Manga> list = new ArrayList<>();
        try {
            JSONArray arr = response.getJSONObject("data").getJSONObject("Page").getJSONArray("media");
            for (int i = 0; i < arr.length(); i++) {
                Manga m = parseMedia(arr.getJSONObject(i), type, -1);
                if (m != null) list.add(m);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return list;
    }

    /** data.MediaListCollection.lists[].entries[] -> list (subtitle shows user's progress) */
    public static List<Manga> parseListCollection(JSONObject response, String type) {
        return parseListCollection(response, type, true);
    }

    /** withProgress=false for Planning lists: cards show score/status instead of "Read 0". */
    public static List<Manga> parseListCollection(JSONObject response, String type, boolean withProgress) {
        List<Manga> list = new ArrayList<>();
        try {
            JSONArray lists = response.getJSONObject("data")
                    .getJSONObject("MediaListCollection").getJSONArray("lists");
            if (lists.length() == 0) return list;

            // use every normal (non-custom) list: custom lists only repeat entries,
            // but a status can be split in several (e.g. "Completed TV" / "Completed Movie")
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            boolean usedAny = false;
            for (int pass = 0; pass < 2 && !usedAny; pass++) {
                for (int i = 0; i < lists.length(); i++) {
                    JSONObject l = lists.getJSONObject(i);
                    boolean custom = l.optBoolean("isCustomList", false);
                    if (pass == 0 && custom) continue;   // first pass: normal lists only
                    if (pass == 1 && i > 0) break;       // fallback: only custom lists exist
                    usedAny = true;

                    JSONArray entries = l.getJSONArray("entries");
                    for (int k = 0; k < entries.length(); k++) {
                        JSONObject e = entries.getJSONObject(k);
                        Manga m = parseMedia(e.getJSONObject("media"), type,
                                withProgress ? e.optInt("progress", 0) : -1);
                        if (m != null && seen.add(m.getId())) list.add(m);
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return list;
    }

    /** progress < 0 means "not a list entry". */
    public static Manga parseMedia(JSONObject m, String type, int progress) {
        try {
            if (!m.isNull("type")) {
                String nodeType = m.optString("type", type);
                if (ANIME.equals(nodeType) || MANGA.equals(nodeType)) type = nodeType;
            }
            boolean anime = ANIME.equals(type);
            int id = m.getInt("id");
            String title = pickTitle(m.optJSONObject("title"));

            JSONObject cover = m.optJSONObject("coverImage");
            String large = cover == null ? "" : str(cover, "large");
            String xl = cover == null ? "" : str(cover, "extraLarge");
            String banner = str(m, "bannerImage");
            if (banner.isEmpty()) banner = xl.isEmpty() ? large : xl;

            int total = anime ? m.optInt("episodes", 0) : m.optInt("chapters", 0);
            int score = m.optInt("averageScore", 0);
            String typeLabel = typeLabel(m, anime);

            Manga manga = new Manga(id, title, large, str(m, "description"));
            manga.setType(type);
            manga.setBannerUrl(banner);
            manga.setScore(score);
            manga.setTotal(total);
            manga.setProgress(progress);
            manga.setTypeLabel(typeLabel);

            List<String> genres = new ArrayList<>();
            JSONArray g = m.optJSONArray("genres");
            if (g != null) for (int i = 0; i < g.length(); i++) genres.add(g.optString(i));
            manga.setGenres(genres);

            manga.setSubtitle(buildSubtitle(anime, progress, total, score, str(m, "status")));
            manga.setMetaLine(buildMetaLine(typeLabel, anime, score, total, str(m, "status")));
            return manga;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    // ---------- label builders ----------

    /** Poster subtitle. List entries: "Read 165/220". Browse cards: "★ 8.5 · Ongoing". */
    private static String buildSubtitle(boolean anime, int progress, int total, int score, String status) {
        if (progress >= 0) {
            String verb = anime ? "Watched " : "Read ";
            return total > 0 ? verb + progress + "/" + total : verb + progress;
        }
        List<String> parts = new ArrayList<>();
        if (score > 0) parts.add(scoreLabel(score));
        String countOrStatus = total > 0 ? countLabel(anime, total) : statusLabel(status);
        if (!countOrStatus.isEmpty()) parts.add(countOrStatus);
        return join(parts);
    }

    /** Hero details line: "Manhwa · ★ 8.7 · Ch. 200 · Completed". */
    private static String buildMetaLine(String typeLabel, boolean anime, int score, int total, String status) {
        List<String> parts = new ArrayList<>();
        parts.add(typeLabel);
        if (score > 0) parts.add(scoreLabel(score));
        if (total > 0) parts.add(countLabel(anime, total));
        String s = statusLabel(status);
        if (!s.isEmpty()) parts.add(s);
        return join(parts);
    }

    private static String typeLabel(JSONObject m, boolean anime) {
        if (anime) return "Anime";
        switch (str(m, "countryOfOrigin")) {
            case "KR": return "Manhwa";
            case "CN":
            case "TW": return "Manhua";
            default: return "Manga";
        }
    }

    private static String scoreLabel(int score) {
        return String.format(Locale.US, "★ %.1f", score / 10f);
    }

    private static String countLabel(boolean anime, int total) {
        return anime ? total + " Eps" : "Ch. " + total;
    }

    private static String statusLabel(String status) {
        switch (status) {
            case "RELEASING": return "Ongoing";
            case "FINISHED": return "Completed";
            case "NOT_YET_RELEASED": return "Upcoming";
            case "HIATUS": return "Hiatus";
            case "CANCELLED": return "Cancelled";
            default: return "";
        }
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(p);
        }
        return sb.toString();
    }

    /** Set from Profile > Language (see Settings). Only affects card/list titles. */
    public static boolean preferRomaji = false;

    public static String pickTitle(JSONObject t) {
        if (t == null) return "Unknown";
        String s;
        if (preferRomaji) {
            s = str(t, "romaji");
            if (s.isEmpty()) s = str(t, "userPreferred");
            if (s.isEmpty()) s = str(t, "english");
        } else {
            s = str(t, "english");
            if (s.isEmpty()) s = str(t, "userPreferred");
            if (s.isEmpty()) s = str(t, "romaji");
        }
        return s.isEmpty() ? "Unknown" : s;
    }

    /** Entries across the user's non-custom lists (MediaListCollection { lists { isCustomList entries { id } } }). */
    public static int countListEntries(JSONObject response) {
        int total = 0;
        try {
            JSONArray lists = response.getJSONObject("data")
                    .getJSONObject("MediaListCollection").getJSONArray("lists");
            for (int i = 0; i < lists.length(); i++) {
                JSONObject l = lists.getJSONObject(i);
                if (!l.optBoolean("isCustomList", false)) total += l.getJSONArray("entries").length();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return total;
    }

    /** JSON null safe string getter (org.json returns "null" otherwise). */
    private static String str(JSONObject o, String key) {
        if (o == null || o.isNull(key)) return "";
        return o.optString(key, "");
    }
}
