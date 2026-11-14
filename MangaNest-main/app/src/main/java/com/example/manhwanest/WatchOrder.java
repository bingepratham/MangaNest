package com.example.manhwanest;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

/**
 * Builds a watch/read order by walking AniList PREQUEL and SEQUEL relations
 * (same media type only). Follows the main chain; side stories stay in Relations.
 */
public final class WatchOrder {

    private WatchOrder() {}

    public interface Callback {
        void onResult(List<Manga> ordered, int currentIndex);
    }

    private interface Add {
        void add(Manga m);
    }

    private static final int MAX_STEPS = 12;

    public static void build(Context ctx, Manga self, JSONArray selfEdges, String type, Callback cb) {
        final LinkedList<Manga> before = new LinkedList<>();
        final List<Manga> after = new ArrayList<>();
        final Set<Integer> seen = new HashSet<>();
        seen.add(self.getId());

        walk(ctx, type, selfEdges, "PREQUEL", 0, seen, before::addFirst, () ->
                walk(ctx, type, selfEdges, "SEQUEL", 0, seen, after::add, () -> {
                    List<Manga> all = new ArrayList<>(before);
                    int index = all.size();
                    all.add(self);
                    all.addAll(after);
                    cb.onResult(all, index);
                }));
    }

    private static void walk(Context ctx, String type, JSONArray edges, String relation, int depth,
                             Set<Integer> seen, Add add, Runnable done) {
        Manga next = (edges != null && depth < MAX_STEPS) ? findRelated(edges, relation, type, seen) : null;
        if (next == null) {
            done.run();
            return;
        }
        seen.add(next.getId());
        add.add(next);

        AniListApi.fetchRelations(ctx, next.getId(), new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                walk(ctx, type, parseEdges(response), relation, depth + 1, seen, add, done);
            }

            @Override
            public void onError(String error) {
                done.run();
            }
        });
    }

    private static Manga findRelated(JSONArray edges, String relation, String type, Set<Integer> seen) {
        for (int i = 0; i < edges.length(); i++) {
            JSONObject e = edges.optJSONObject(i);
            if (e == null || !relation.equals(e.optString("relationType"))) continue;
            JSONObject node = e.optJSONObject("node");
            if (node == null || !type.equals(node.optString("type"))) continue;
            if (seen.contains(node.optInt("id", -1))) continue;
            return MediaParser.parseMedia(node, type, -1);
        }
        return null;
    }

    private static JSONArray parseEdges(JSONObject response) {
        try {
            return response.getJSONObject("data").getJSONObject("Media")
                    .getJSONObject("relations").getJSONArray("edges");
        } catch (Exception e) {
            return new JSONArray();
        }
    }
}
