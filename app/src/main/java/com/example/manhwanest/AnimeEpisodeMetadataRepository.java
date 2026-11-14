package com.example.manhwanest;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.example.manhwanest.scrapers.Episode;
import com.example.manhwanest.scrapers.FileUrl;
import com.example.manhwanest.BuildConfig;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Enriches scraper episodes with Kenjitsu/TMDb metadata. Scraper links remain authoritative. */
public final class AnimeEpisodeMetadataRepository {
    public interface Callback { void onResult(List<Episode> episodes); }

    private static final String PREFS = "kenjitsu_episode_metadata";
    private static final long CACHE_TTL_MS = TimeUnit.DAYS.toMillis(30);
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS).build();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private AnimeEpisodeMetadataRepository() {}

    public static void enrich(Context context, int aniListId, List<Episode> source, Callback callback) {
        final ArrayList<Episode> original = new ArrayList<>(source == null ? new ArrayList<>() : source);
        if (aniListId <= 0 || BuildConfig.KENJITSU_BASE_URL.trim().isEmpty()) {
            callback.onResult(original); return;
        }
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            List<Episode> result = original;
            try {
                String cacheKey = "anilist_" + aniListId;
                String json = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(cacheKey, null);
                long cachedAt = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(cacheKey + "_at", 0L);
                if (json == null || System.currentTimeMillis() - cachedAt > CACHE_TTL_MS) {
                    String base = BuildConfig.KENJITSU_BASE_URL.trim().replaceAll("/+$", "");
                    Request.Builder request = new Request.Builder()
                            .url(base + "/api/anilist/anime/" + aniListId + "/meta").get();
                    if (!BuildConfig.KENJITSU_API_KEY.trim().isEmpty())
                        request.header("x-api-key", BuildConfig.KENJITSU_API_KEY.trim());
                    try (Response response = CLIENT.newCall(request.build()).execute()) {
                        if (!response.isSuccessful() || response.body() == null) throw new IOException("Kenjitsu HTTP " + response.code());
                        json = response.body().string();
                    }
                    app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putString(cacheKey, json).putLong(cacheKey + "_at", System.currentTimeMillis()).apply();
                }
                result = merge(original, new JSONObject(json));
            } catch (Exception ignored) {
                // Metadata is optional; preserve scraper-provided episodes on every failure.
            }
            List<Episode> finalResult = result;
            MAIN.post(() -> callback.onResult(finalResult));
        });
    }

    private static List<Episode> merge(List<Episode> source, JSONObject root) {
        JSONObject data = root.optJSONObject("data");
        JSONArray metadata = data == null ? null : data.optJSONArray("parsedEpisodes");
        if (metadata == null || metadata.length() == 0) return source;
        JSONObject artWorks = data.optJSONObject("artWorks");
        String showLogo = firstArrayValue(artWorks == null ? null : artWorks.optJSONArray("logos"));
        String showBackdrop = firstNonBlank(data.optString("backdrop", null),
                firstArrayValue(artWorks == null ? null : artWorks.optJSONArray("backdrop")));
        ArrayList<Episode> merged = new ArrayList<>(source.size());
        for (Episode episode : source) {
            JSONObject match = findEpisode(metadata, episode.getNumber());
            String title = match == null ? episode.getTitle()
                    : firstNonBlank(episode.getTitle(), match.optString("title", null));
            String description = match == null ? episode.getDescription()
                    : firstNonBlank(episode.getDescription(), match.optString("summary", null));
            String thumb = match == null || episode.getThumbnail() != null
                    ? null : match.optString("images", null);
            FileUrl thumbnail = episode.getThumbnail();
            if (thumbnail == null && !isBlank(thumb))
                thumbnail = new FileUrl(thumb, java.util.Collections.emptyMap());
            java.util.HashMap<String, String> extra = new java.util.HashMap<>();
            if (episode.getExtra() != null) extra.putAll(episode.getExtra());
            if (!isBlank(showLogo)) extra.put("kenjitsu_logo", showLogo);
            if (!isBlank(showBackdrop)) extra.put("kenjitsu_backdrop", showBackdrop);
            merged.add(new Episode(episode.getNumber(), episode.getLink(), title, thumbnail,
                    description, episode.isFiller(), extra));
        }
        return merged;
    }

    private static String firstArrayValue(JSONArray values) {
        if (values == null) return null;
        for (int i = 0; i < values.length(); i++) {
            String value = values.optString(i, null);
            if (!isBlank(value)) return value.trim();
        }
        return null;
    }

    private static JSONObject findEpisode(JSONArray list, String scraperNumber) {
        double number = parseNumber(scraperNumber);
        if (Double.isNaN(number)) return null;
        // Kenjitsu's episodeNumber is the normalized sequence for this AniList entry.
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item != null && Math.abs(item.optDouble("episodeNumber", Double.NaN) - number) < 0.001) return item;
        }
        return null;
    }

    private static double parseNumber(String value) {
        if (value == null) return Double.NaN;
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("^\\s*(\\d+(?:\\.\\d+)?)").matcher(value);
        return matcher.find() ? Double.parseDouble(matcher.group(1)) : Double.NaN;
    }
    private static String firstNonBlank(String preferred, String fallback) {
        return !isBlank(preferred) ? preferred : (isBlank(fallback) ? null : fallback.trim());
    }
    private static boolean isBlank(String value) { return value == null || value.trim().isEmpty() || "null".equals(value); }
}
