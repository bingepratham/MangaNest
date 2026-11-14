package com.example.manhwanest;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Live genre list from AniList (fetched once per app run, then reused). */
public final class GenreRepo {

    private GenreRepo() {}

    public interface Listener {
        void onGenres(List<String> genres);
    }

    private static List<String> cache;

    public static void get(Context context, Listener listener) {
        if (cache != null) {
            listener.onGenres(cache);
            return;
        }
        AniListApi.fetchGenres(context.getApplicationContext(), new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                List<String> list = new ArrayList<>();
                try {
                    JSONArray arr = response.getJSONObject("data").getJSONArray("GenreCollection");
                    for (int i = 0; i < arr.length(); i++) {
                        String g = arr.optString(i);
                        if (!g.isEmpty() && !g.equals("Hentai")) list.add(g); // adult genre
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
                if (!list.isEmpty()) cache = list;
                listener.onGenres(list);
            }

            @Override
            public void onError(String error) {
                listener.onGenres(new ArrayList<>());
            }
        });
    }

    /** The six tiles shown on the Manga screen: favourites first (only if AniList has them), then the rest. */
    public static List<String> featured(List<String> all, int count) {
        return featured(all, new String[]{"Action", "Fantasy", "Romance", "Drama", "Comedy", "Slice of Life"}, count);
    }

    public static List<String> featured(List<String> all, String[] preferred, int count) {
        List<String> out = new ArrayList<>();
        for (String p : preferred) if (all.contains(p) && out.size() < count) out.add(p);
        for (String g : all) if (out.size() < count && !out.contains(g)) out.add(g);
        return out;
    }
}
