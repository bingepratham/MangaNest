package com.example.manhwanest;

import android.content.Context;
import android.content.SharedPreferences;

import android.os.Handler;
import android.os.Looper;

import com.android.volley.AuthFailureError;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.Response;
import com.android.volley.toolbox.JsonObjectRequest;
import com.android.volley.toolbox.Volley;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import com.example.manhwanest.data.AniListCache;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AniListApi {

    private static final String URL_GRAPHQL = "https://graphql.anilist.co";

    /** Fields every poster/hero card needs. Works for both MANGA and ANIME. */
    private static final String MEDIA_FIELDS =
            "id title { english romaji userPreferred } coverImage { large extraLarge } " +
            "bannerImage genres averageScore chapters episodes status description countryOfOrigin format type";

    /** Slim fields for relation / recommendation / works cards (no description). */
    private static final String CARD_FIELDS =
            "id type format title { english romaji userPreferred } coverImage { large } " +
            "averageScore status chapters episodes";

    private static RequestQueue queue;

    private static RequestQueue getQueue(Context context) {
        if (queue == null) queue = Volley.newRequestQueue(context.getApplicationContext());
        return queue;
    }

    // ================= CORE NETWORK HELPER =================

    private static void executeGraphQL(Context context, String query, JSONObject variables, String token,
                                       Response.Listener<JSONObject> onSuccess, Response.ErrorListener onError) {
        try {
            JSONObject jsonBody = new JSONObject();
            jsonBody.put("query", query);
            if (variables != null) jsonBody.put("variables", variables);

            JsonObjectRequest request = new JsonObjectRequest(Request.Method.POST, URL_GRAPHQL, jsonBody, onSuccess, onError) {
                @Override
                public Map<String, String> getHeaders() throws AuthFailureError {
                    Map<String, String> headers = new HashMap<>();
                    headers.put("Content-Type", "application/json");
                    headers.put("Accept", "application/json");
                    if (token != null && !token.isEmpty()) {
                        headers.put("Authorization", "Bearer " + token);
                    }
                    return headers;
                }
            };

            getQueue(context).add(request);

        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    // ================= CACHE (public, user-independent queries only) =================

    /**
     * NONE    - always the network.
     * ONCE    - a fresh cached copy is returned without a request; otherwise the network (a stale
     *           copy is used only if the network fails). The listener is called ONCE.
     * REPLACE - a cached copy (even stale) is returned immediately and, if it is stale, the
     *           network result is delivered AFTERWARDS to the same listener. Use only where the
     *           listener simply replaces what is on screen (never where it appends).
     */
    public enum CachePolicy { NONE, ONCE, REPLACE }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Pull-to-refresh: forget everything cached so the next requests go to the network. */
    public static void invalidateCache(Context context) {
        AniListCache.clear(context);
    }

    private static JSONObject parseOrNull(String json) {
        try { return new JSONObject(json); } catch (JSONException e) { return null; }
    }

    private static void executeCached(Context context, String query, JSONObject variables, CachePolicy policy,
                                      Response.Listener<JSONObject> onSuccess, Response.ErrorListener onError) {
        if (policy == CachePolicy.NONE) {
            executeGraphQL(context, query, variables, null, onSuccess, onError);
            return;
        }
        final String key = AniListCache.keyFor(query, variables == null ? null : variables.toString());
        final AniListCache.Entry hit = AniListCache.get(context, key);
        final JSONObject cached = hit == null ? null : parseOrNull(hit.getJson());

        if (cached != null && System.currentTimeMillis() - hit.getTime() < AniListCache.FRESH_MS) {
            MAIN.post(() -> onSuccess.onResponse(cached));      // async, like a network answer
            return;
        }
        final boolean staleFirst = cached != null && policy == CachePolicy.REPLACE;
        if (staleFirst) MAIN.post(() -> onSuccess.onResponse(cached));

        executeGraphQL(context, query, variables, null, response -> {
            if (response != null && response.has("data") && !response.has("errors")) {
                AniListCache.put(context, key, response.toString());
            }
            // nothing new since the stale copy was shown: do not redraw the same thing
            if (staleFirst && hit != null && response != null && response.toString().equals(hit.getJson())) return;
            onSuccess.onResponse(response);
        }, error -> {
            if (staleFirst) return;                              // the user already has the stale copy
            if (cached != null) { onSuccess.onResponse(cached); return; }   // stale beats an error
            onError.onErrorResponse(error);
        });
    }

    // ================= BROWSE (type-aware) =================

    /** Old signatures kept so existing callers still compile (manga). */
    public static void fetchTrending(Context context, ApiCallback callback) {
        fetchBySort(context, MediaParser.MANGA, "TRENDING_DESC", 20, callback);
    }

    public static void fetchPopular(Context context, ApiCallback callback) {
        fetchBySort(context, MediaParser.MANGA, "POPULARITY_DESC", 20, callback);
    }

    /** type = "MANGA" | "ANIME", sort = AniList MediaSort value. */
    public static void fetchBySort(Context context, String type, String sort, int perPage, ApiCallback callback) {
        fetchBySort(context, type, sort, perPage, CachePolicy.ONCE, callback);
    }

    private static void fetchBySort(Context context, String type, String sort, int perPage,
                                    CachePolicy policy, ApiCallback callback) {
        String query = "{ Page(page: 1, perPage: " + perPage + ") { media(type: " + type +
                ", sort: " + sort + ", isAdult: false) { " + MEDIA_FIELDS + " } } }";

        executeCached(context, query, null, policy,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    /** Hero carousel = a handful of trending titles. */
    public static void fetchHero(Context context, String type, ApiCallback callback) {
        fetchHero(context, type, 6, callback);
    }

    public static void fetchHero(Context context, String type, int count, ApiCallback callback) {
        fetchBySort(context, type, "TRENDING_DESC", count, CachePolicy.REPLACE, callback);
    }

    /** Recommended: popular titles in the given genres; falls back to top rated. */
    public static void fetchRecommended(Context context, String type, List<String> genres, ApiCallback callback) {
        String query;
        JSONObject variables = null;

        if (genres != null && !genres.isEmpty()) {
            query = "query ($genres: [String]) { Page(page: 1, perPage: 20) { media(type: " + type +
                    ", genre_in: $genres, sort: POPULARITY_DESC, isAdult: false) { " + MEDIA_FIELDS + " } } }";
            variables = new JSONObject();
            try { variables.put("genres", new JSONArray(genres)); } catch (JSONException ignored) {}
        } else {
            query = "{ Page(page: 1, perPage: 20) { media(type: " + type +
                    ", sort: SCORE_DESC, isAdult: false) { " + MEDIA_FIELDS + " } } }";
        }

        executeCached(context, query, variables, CachePolicy.REPLACE,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    /**
     * Paged, filterable browse used by the Manga/Anime screens and genre pages.
     * sort: START_DATE_DESC (latest) | POPULARITY_DESC | TITLE_ROMAJI (A-Z) | TRENDING_DESC
     * genre / origin ("KR","JP","CN") / status may be null.
     */
    public static void fetchBrowse(Context context, String type, String sort, int page, int perPage,
                                   String genre, String origin, String status, ApiCallback callback) {
        fetchBrowse(context, type, sort, page, perPage, genre, origin, status, CachePolicy.ONCE, callback);
    }

    /** Same, with an explicit cache policy (REPLACE for rows/heroes that just replace their data). */
    public static void fetchBrowse(Context context, String type, String sort, int page, int perPage,
                                   String genre, String origin, String status,
                                   CachePolicy policy, ApiCallback callback) {
        StringBuilder q = new StringBuilder();
        q.append("query ($page: Int, $perPage: Int, $sort: [MediaSort], $genre: String, ")
                .append("$country: CountryCode, $status: MediaStatus) { ")
                .append("Page(page: $page, perPage: $perPage) { pageInfo { hasNextPage } ")
                .append("media(type: ").append(type)
                .append(", sort: $sort, genre: $genre, countryOfOrigin: $country, status: $status, isAdult: false");
        if ("START_DATE_DESC".equals(sort)) {
            q.append(", startDate_greater: 19000000");
            if (status == null) q.append(", status_not: NOT_YET_RELEASED");
        }
        q.append(") { ").append(MEDIA_FIELDS).append(" } } }");

        JSONObject vars = new JSONObject();
        try {
            vars.put("page", page);
            vars.put("perPage", perPage);
            vars.put("sort", new JSONArray().put(sort));
            if (genre != null) vars.put("genre", genre);
            if (origin != null) vars.put("country", origin);
            if (status != null) vars.put("status", status);
        } catch (JSONException ignored) {}

        executeCached(context, q.toString(), vars, policy,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    /** All genre names AniList knows about (live). */
    public static void fetchGenres(Context context, ApiCallback callback) {
        executeCached(context, "{ GenreCollection }", null, CachePolicy.ONCE,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    // ================= SEARCH =================

    /**
     * Search and/or browse with filters. Every filter is optional (null / 0 = not set).
     * [sort] and [type] must be AniList enum names (letters and underscores only).
     */
    public static void fetchSearchFiltered(Context context, String type, String search, int page, int perPage,
                                           boolean isAdult, String sort, String format, String startLike,
                                           String genre, String status, ApiCallback callback) {
        if (sort == null || !sort.matches("[A-Z_]+")) sort = "POPULARITY_DESC";
        StringBuilder decl = new StringBuilder("$page: Int, $perPage: Int, $isAdult: Boolean");
        StringBuilder args = new StringBuilder("sort: [" + sort + "], isAdult: $isAdult");
        JSONObject vars = new JSONObject();
        try {
            vars.put("page", page);
            vars.put("perPage", perPage);
            vars.put("isAdult", isAdult);
            if (search != null && !search.trim().isEmpty()) {
                decl.append(", $search: String");
                args.append(", search: $search");
                vars.put("search", search.trim());
            }
            if (format != null && format.matches("[A-Z_]+")) {
                decl.append(", $format: MediaFormat");
                args.append(", format: $format");
                vars.put("format", format);
            }
            if (status != null && status.matches("[A-Z_]+")) {
                decl.append(", $status: MediaStatus");
                args.append(", status: $status");
                vars.put("status", status);
            }
            if (genre != null && !genre.isEmpty()) {
                decl.append(", $genre: String");
                args.append(", genre: $genre");
                vars.put("genre", genre);
            }
            // a year ("2024%") or a decade ("201%"): AniList matches the start date against the pattern
            if (startLike != null && startLike.matches("[0-9]{1,4}%")) {
                decl.append(", $startLike: String");
                args.append(", startDate_like: $startLike");
                vars.put("startLike", startLike);
            }
        } catch (JSONException ignored) {}
        if (type != null && type.matches("[A-Z_]+")) args.append(", type: ").append(type);

        String query = "query (" + decl + ") { Page(page: $page, perPage: $perPage) { pageInfo { hasNextPage } media("
                + args + ") { " + MEDIA_FIELDS + " } } }";

        SharedPreferences prefs = context.getSharedPreferences("user", Context.MODE_PRIVATE);
        String token = prefs.getString("token", null);
        executeGraphQL(context, query, vars, token,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    public static void searchManga(Context context, String search, ApiCallback callback) {
        String query = "query ($search: String) { Page(page: 1, perPage: 20) { media(type: MANGA, search: $search, sort: POPULARITY_DESC) { id title { english romaji userPreferred } coverImage { large } description } } }";

        JSONObject variables = new JSONObject();
        try { variables.put("search", search); } catch (JSONException ignored) {}

        executeGraphQL(context, query, variables, null,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    /**
     * Read AniList's account-level 18+ permission. Saikou follows the same rule:
     * adult search is only exposed when Viewer.options.displayAdultContent is true.
     */
    public static void fetchAdultContentPreference(Context context, ApiCallback callback) {
        SharedPreferences prefs = context.getSharedPreferences("user", Context.MODE_PRIVATE);
        String token = prefs.getString("token", null);
        if (token == null || token.isEmpty()) {
            callback.onError("AniList login required");
            return;
        }
        executeGraphQL(context, "{ Viewer { options { displayAdultContent } } }", null, token,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    /** Backwards-compatible safe search overload. */
    public static void fetchSearch(Context context, String type, String search, int page, int perPage, ApiCallback callback) {
        fetchSearch(context, type, search, page, perPage, false, callback);
    }

    /**
     * Paged search. type: "MANGA", "ANIME" or null for both.
     * isAdult=true returns only AniList entries marked as 18+.
     */
    public static void fetchSearch(Context context, String type, String search, int page, int perPage,
                                   boolean isAdult, ApiCallback callback) {
        StringBuilder q = new StringBuilder();
        q.append("query ($page: Int, $perPage: Int, $search: String, $isAdult: Boolean) { ")
                .append("Page(page: $page, perPage: $perPage) { pageInfo { hasNextPage } ")
                .append("media(search: $search, sort: SEARCH_MATCH, isAdult: $isAdult");
        if (type != null) q.append(", type: ").append(type);
        q.append(") { ").append(MEDIA_FIELDS).append(" } } }");

        JSONObject vars = new JSONObject();
        try {
            vars.put("page", page);
            vars.put("perPage", perPage);
            vars.put("search", search);
            vars.put("isAdult", isAdult);
        } catch (JSONException ignored) {}

        SharedPreferences prefs = context.getSharedPreferences("user", Context.MODE_PRIVATE);
        String token = prefs.getString("token", null);
        executeGraphQL(context, q.toString(), vars, token,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    // ================= SAVE =================

    public static void saveToList(Context context, String token, int mediaId, int progress, String status, ApiCallback callback) {
        String query = "mutation ($mediaId: Int, $progress: Int, $status: MediaListStatus) { SaveMediaListEntry(mediaId: $mediaId, progress: $progress, status: $status) { id } }";

        JSONObject variables = new JSONObject();
        try {
            variables.put("mediaId", mediaId);
            variables.put("progress", progress);
            variables.put("status", status);
        } catch (JSONException ignored) {}

        executeGraphQL(context, query, variables, token,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    // ================= FULL LIST ENTRY (editor) =================

    /** The user's entry for one title with every editable field; the raw response is returned. */
    public static void fetchListEntryRaw(Context context, String token, int mediaId, ApiCallback callback) {
        String query = "query ($mediaId: Int) { Media(id: $mediaId) { mediaListEntry { "
                + com.example.manhwanest.data.ListEntry.FIELDS + " } } }";
        JSONObject variables = new JSONObject();
        try { variables.put("mediaId", mediaId); } catch (JSONException ignored) {}
        executeGraphQL(context, query, variables, token,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    /** Creates or updates the entry. [variables] come from ListEntry.toVariables(mediaId). */
    public static void saveEntryRaw(Context context, String token, JSONObject variables, ApiCallback callback) {
        String query = "mutation ($mediaId: Int, $status: MediaListStatus, $progress: Int, $scoreRaw: Int, "
                + "$repeat: Int, $notes: String, $private: Boolean, "
                + "$startedAt: FuzzyDateInput, $completedAt: FuzzyDateInput) { "
                + "SaveMediaListEntry(mediaId: $mediaId, status: $status, progress: $progress, scoreRaw: $scoreRaw, "
                + "repeat: $repeat, notes: $notes, private: $private, "
                + "startedAt: $startedAt, completedAt: $completedAt) { "
                + com.example.manhwanest.data.ListEntry.FIELDS + " } }";
        executeGraphQL(context, query, variables, token,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    /** Removes the entry from the user's AniList. */
    public static void deleteEntryRaw(Context context, String token, int entryId, ApiCallback callback) {
        String query = "mutation ($id: Int) { DeleteMediaListEntry(id: $id) { deleted } }";
        JSONObject variables = new JSONObject();
        try { variables.put("id", entryId); } catch (JSONException ignored) {}
        executeGraphQL(context, query, variables, token,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    // ================= FETCH TRACKING =================

    public static void fetchMediaListEntry(Context context, int mediaId, AniListCallback callback) {
        SharedPreferences prefs = context.getSharedPreferences("user", Context.MODE_PRIVATE);
        String token = prefs.getString("token", null);

        if (token == null) {
            callback.onFailure("No token found");
            return;
        }

        String query = "query ($mediaId: Int) { Media(id: $mediaId) { mediaListEntry { status progress score } } }";

        JSONObject variables = new JSONObject();
        try { variables.put("mediaId", mediaId); } catch (JSONException ignored) {}

        executeGraphQL(context, query, variables, token,
                response -> {
                    try {
                        JSONObject data = response.optJSONObject("data");
                        if (data != null && !data.isNull("Media")) {
                            JSONObject media = data.getJSONObject("Media");
                            if (!media.isNull("mediaListEntry")) {
                                JSONObject mediaList = media.getJSONObject("mediaListEntry");
                                callback.onSuccess(
                                        mediaList.optString("status", ""),
                                        mediaList.optInt("progress", 0),
                                        mediaList.optInt("score", 0)
                                );
                            } else {
                                callback.onEmpty();
                            }
                        } else {
                            callback.onEmpty();
                        }
                    } catch (Exception e) {
                        callback.onFailure(e.getMessage());
                    }
                },
                error -> callback.onFailure(error.toString()));
    }

    public static String getUserQuery() {
        return "{ Viewer { name avatar { large } } }";
    }

    // ================= CONTINUE READING / WATCHING =================

    /** Old signature kept (manga). */
    public static void fetchContinueReading(Context context, ApiCallback callback) {
        fetchContinue(context, MediaParser.MANGA, callback);
    }

    /** The user's CURRENT list for the given type, most recently updated first. */
    public static void fetchContinue(Context context, String type, ApiCallback callback) {
        SharedPreferences prefs = context.getSharedPreferences("user", Context.MODE_PRIVATE);
        String token = prefs.getString("token", null);
        int userId = prefs.getInt("user_id", -1);

        if (token == null) {
            callback.onError("Not logged in");
            return;
        }

        if (userId == -1) {
            String viewerQuery = "{ Viewer { id } }";
            executeGraphQL(context, viewerQuery, null, token, response -> {
                try {
                    int fetchedUserId = response.getJSONObject("data").getJSONObject("Viewer").getInt("id");
                    prefs.edit().putInt("user_id", fetchedUserId).apply();
                    fetchUserMediaList(context, fetchedUserId, token, type, callback);
                } catch (Exception e) {
                    callback.onError("Failed to parse Viewer ID");
                }
            }, error -> callback.onError(error.toString()));
        } else {
            fetchUserMediaList(context, userId, token, type, callback);
        }
    }

    private static void fetchUserMediaList(Context context, int userId, String token, String type, ApiCallback callback) {
        String query = "query ($userId: Int) { MediaListCollection(userId: $userId, type: " + type +
                ", status: CURRENT, sort: UPDATED_TIME_DESC) { lists { isCustomList entries { progress media { " +
                MEDIA_FIELDS + " } } } } }";

        JSONObject variables = new JSONObject();
        try { variables.put("userId", userId); } catch (Exception ignored) {}

        executeGraphQL(context, query, variables, token,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    // ================= DETAIL =================

    /** Everything the Detail screen shows, in one request. */
    public static void fetchDetail(Context context, int id, String type, ApiCallback callback) {
        String query = "query ($id: Int, $type: MediaType) { Media(id: $id, type: $type) { " +
                "id idMal type format title { english romaji userPreferred native } synonyms description " +
                "bannerImage coverImage { large extraLarge } genres averageScore status chapters episodes " +
                "duration season seasonYear startDate { year month day } endDate { year month day } " +
                "popularity favourites trailer { id site thumbnail } " +
                "nextAiringEpisode { episode timeUntilAiring } " +
                "studios(isMain: true) { nodes { id name } } " +
                "staff(sort: RELEVANCE, perPage: 12) { edges { role node { id name { full } image { large } } } } " +
                "characters(sort: [ROLE, RELEVANCE], perPage: 24) { edges { role node { id name { full } image { large } } } } " +
                "relations { edges { relationType node { " + CARD_FIELDS + " } } } " +
                "recommendations(sort: RATING_DESC, perPage: 12) { nodes { mediaRecommendation { " + CARD_FIELDS + " } } } " +
                "} }";
        JSONObject vars = new JSONObject();
        try {
            vars.put("id", id);
            vars.put("type", type);
        } catch (JSONException ignored) {}

        executeGraphQL(context, query, vars, null,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    /** Relations of one media (used to walk prequel / sequel chains). */
    public static void fetchRelations(Context context, int id, ApiCallback callback) {
        String query = "query ($id: Int) { Media(id: $id) { relations { edges { relationType node { " +
                CARD_FIELDS + " } } } } }";
        JSONObject vars = new JSONObject();
        try { vars.put("id", id); } catch (JSONException ignored) {}

        executeGraphQL(context, query, vars, null,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    /** kind: CHARACTER | STAFF | STUDIO */
    public static void fetchEntity(Context context, String kind, int id, ApiCallback callback) {
        String body;
        switch (kind) {
            case "CHARACTER":
                body = "Character(id: $id) { id name { full native alternative } image { large } " +
                        "description(asHtml: false) gender age dateOfBirth { year month day } bloodType favourites " +
                        "media(sort: POPULARITY_DESC, perPage: 30) { nodes { " + CARD_FIELDS + " } } }";
                break;
            case "STAFF":
                body = "Staff(id: $id) { id name { full native } image { large } " +
                        "description(asHtml: false) primaryOccupations gender age dateOfBirth { year month day } " +
                        "homeTown favourites " +
                        "staffMedia(sort: POPULARITY_DESC, perPage: 30) { nodes { " + CARD_FIELDS + " } } }";
                break;
            default:
                body = "Studio(id: $id) { id name isAnimationStudio favourites " +
                        "media(sort: POPULARITY_DESC, perPage: 30) { nodes { " + CARD_FIELDS + " } } }";
        }
        JSONObject vars = new JSONObject();
        try { vars.put("id", id); } catch (JSONException ignored) {}

        executeGraphQL(context, "query ($id: Int) { " + body + " }", vars, null,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    // ================= PROFILE =================

    /** { Viewer { id name avatar { large } } } for the logged-in user. */
    public static void fetchViewer(Context context, ApiCallback callback) {
        String token = context.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null);
        if (token == null) {
            callback.onError("Not logged in");
            return;
        }
        executeGraphQL(context, "{ Viewer { id name avatar { large } } }", null, token,
                callback::onSuccess,
                error -> callback.onError(error.toString()));
    }

    // ================= LIBRARY (user lists) =================

    private interface UserReady {
        void onReady(int userId, String token);
    }

    /** Resolves the logged-in user's id (cached in prefs), then continues. */
    private static void withUser(Context context, ApiCallback errorCb, UserReady next) {
        SharedPreferences prefs = context.getSharedPreferences("user", Context.MODE_PRIVATE);
        String token = prefs.getString("token", null);
        int userId = prefs.getInt("user_id", -1);

        if (token == null) {
            errorCb.onError("Not logged in");
            return;
        }
        if (userId != -1) {
            next.onReady(userId, token);
            return;
        }
        executeGraphQL(context, "{ Viewer { id } }", null, token, response -> {
            try {
                int id = response.getJSONObject("data").getJSONObject("Viewer").getInt("id");
                prefs.edit().putInt("user_id", id).apply();
                next.onReady(id, token);
            } catch (Exception e) {
                errorCb.onError("Failed to parse Viewer ID");
            }
        }, error -> errorCb.onError(error.toString()));
    }

    /**
     * The user's list for one status.
     * status: CURRENT | PLANNING | COMPLETED | PAUSED | DROPPED | REPEATING
     * sort: UPDATED_TIME_DESC | MEDIA_TITLE_ROMAJI | SCORE_DESC
     */
    public static void fetchUserList(Context context, String type, String status, String sort, ApiCallback callback) {
        withUser(context, callback, (userId, token) -> {
            String query = "query ($userId: Int) { MediaListCollection(userId: $userId, type: " + type +
                    ", status: " + status + ", sort: " + sort + ") { lists { isCustomList entries { progress media { " +
                    MEDIA_FIELDS + " } } } } }";
            JSONObject variables = new JSONObject();
            try { variables.put("userId", userId); } catch (Exception ignored) {}
            executeGraphQL(context, query, variables, token,
                    callback::onSuccess,
                    error -> callback.onError(error.toString()));
        });
    }

    /** How many entries the user has saved (any status) for a type. */
    /**
     * Everything on the user's list for one type, all statuses at once (the Library filters and
     * searches this locally). Anime also carries the next airing episode, for "N new" badges.
     */
    public static void fetchFullLibrary(Context context, String type, ApiCallback callback) {
        withUser(context, callback, (userId, token) -> {
            String extra = "ANIME".equals(type) ? " nextAiringEpisode { episode }" : "";
            String query = "query ($userId: Int) { MediaListCollection(userId: $userId, type: " + type
                    + ") { lists { isCustomList entries { status progress updatedAt score(format: POINT_100) media { "
                    + MEDIA_FIELDS + extra + " } } } } }";
            JSONObject variables = new JSONObject();
            try { variables.put("userId", userId); } catch (Exception ignored) {}
            executeGraphQL(context, query, variables, token,
                    callback::onSuccess,
                    error -> callback.onError(error.toString()));
        });
    }

    /** Fetches Saikou-style upcoming airing schedules for the authenticated AniList user. */
    public static void fetchAiringSchedule(Context context, ApiCallback callback) {
        withUser(context, callback, (userId, token) -> {
            String query = "query ($userId: Int) { MediaListCollection(userId: $userId, type: ANIME, " +
                    "status_in: [CURRENT, REPEATING, PLANNING]) { lists { entries { media { id status " +
                    "title { userPreferred english romaji } nextAiringEpisode { episode airingAt } } } } } }";
            JSONObject variables = new JSONObject();
            try { variables.put("userId", userId); } catch (JSONException ignored) {}
            executeGraphQL(context, query, variables, token, callback::onSuccess,
                    error -> callback.onError(error.toString()));
        });
    }

    public static void fetchListCount(Context context, String type, ApiCallback callback) {
        withUser(context, callback, (userId, token) -> {
            // ids only (small payload). Page.pageInfo.total is capped at 5000 by AniList,
            // so the real count is the number of entries across the user's non-custom lists.
            String query = "query ($userId: Int) { MediaListCollection(userId: $userId, type: " + type +
                    ") { lists { isCustomList entries { id } } } }";
            JSONObject variables = new JSONObject();
            try { variables.put("userId", userId); } catch (Exception ignored) {}
            executeGraphQL(context, query, variables, token,
                    callback::onSuccess,
                    error -> callback.onError(error.toString()));
        });
    }

    // ================= INTERFACES =================

    public interface ApiCallback {
        void onSuccess(JSONObject response);
        void onError(String error);
    }

    public interface AniListCallback {
        void onSuccess(String status, int progress, int score);
        void onEmpty();
        void onFailure(String error);
    }
}
