package com.example.manhwanest;

import com.example.manhwanest.ui.sheets.LoadingHandle;
import com.example.manhwanest.ui.sheets.Sheets;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Html;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Fills the Info tab of the Detail screen from one AniList media response:
 * countdown, stats, synopsis, genres, series, trailer, characters, relations, staff, recommended.
 */
public class DetailInfoBinder {

    private final Activity activity;
    private final View root;
    private final String mediaType;
    private final boolean anime;

    // views
    private final View countdownCard;
    private final TextView countdownLabel, countdownTimer;
    private final LinearLayout statsContainer;
    private final TextView descriptionText, synopsisToggle, btnPrequel, btnWatchOrder;
    private final ViewGroup genreGroup;
    private final ImageView trailerThumb;
    private final View secGenres, secSeries, secTrailer, secCharacters, secRelations, secStaff, secRecommended;

    private final PersonAdapter charactersAdapter = new PersonAdapter(EntityActivity.CHARACTER);
    private final PersonAdapter staffAdapter = new PersonAdapter(EntityActivity.STAFF);
    private final MangaAdapter relationsAdapter = new MangaAdapter(MangaAdapter.TYPE_HOME);
    private final MangaAdapter recommendedAdapter = new MangaAdapter(MangaAdapter.TYPE_HOME);

    // data
    private int mediaId = -1;
    private String mediaTitle = "";
    private String coverUrl = "";
    private JSONArray relationEdges = new JSONArray();

    // countdown
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long baseElapsedMs = 0;
    private long baseRemainingSec = -1;
    private int nextEpisode = 0;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateCountdown();
            if (baseRemainingSec >= 0) handler.postDelayed(this, 1000);
        }
    };

    public DetailInfoBinder(Activity activity, View infoRoot, String mediaType) {
        this.activity = activity;
        this.root = infoRoot;
        this.mediaType = mediaType;
        this.anime = MediaParser.ANIME.equals(mediaType);

        countdownCard = v(R.id.countdownCard);
        countdownLabel = v(R.id.countdownLabel);
        countdownTimer = v(R.id.countdownTimer);
        statsContainer = v(R.id.statsContainer);
        descriptionText = v(R.id.descriptionText);
        synopsisToggle = v(R.id.synopsisToggle);
        genreGroup = v(R.id.genreGroup);
        btnPrequel = v(R.id.btnPrequel);
        btnWatchOrder = v(R.id.btnWatchOrder);
        trailerThumb = v(R.id.trailerThumb);
        secGenres = v(R.id.secGenres);
        secSeries = v(R.id.secSeries);
        secTrailer = v(R.id.secTrailer);
        secCharacters = v(R.id.secCharacters);
        secRelations = v(R.id.secRelations);
        secStaff = v(R.id.secStaff);
        secRecommended = v(R.id.secRecommended);

        header(R.id.hdrSynopsis, activity.getString(R.string.synopsis));
        header(R.id.hdrGenres, activity.getString(R.string.genres));
        header(R.id.hdrSeries, activity.getString(R.string.series));
        header(R.id.hdrTrailer, activity.getString(R.string.trailer));
        header(R.id.hdrCharacters, activity.getString(R.string.characters));
        header(R.id.hdrRelations, activity.getString(R.string.relations));
        header(R.id.hdrStaff, activity.getString(R.string.staff));
        header(R.id.hdrRecommended, activity.getString(R.string.recommended));

        RecyclerView rvChars = v(R.id.rvCharacters);
        rvChars.setLayoutManager(new GridLayoutManager(activity, 3));
        rvChars.setAdapter(charactersAdapter);

        RecyclerView rvStaff = v(R.id.rvStaff);
        rvStaff.setLayoutManager(new GridLayoutManager(activity, 3));
        rvStaff.setAdapter(staffAdapter);

        RecyclerView rvRel = v(R.id.rvRelations);
        rvRel.setLayoutManager(new LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false));
        rvRel.setAdapter(relationsAdapter);

        RecyclerView rvRec = v(R.id.rvRecommended);
        rvRec.setLayoutManager(new LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false));
        rvRec.setAdapter(recommendedAdapter);

        btnWatchOrder.setText(anime ? activity.getString(R.string.watch_order) : activity.getString(R.string.reading_order));
    }

    @SuppressWarnings("unchecked")
    private <T extends View> T v(int id) {
        return (T) root.findViewById(id);
    }

    private void header(int id, String title) {
        View h = root.findViewById(id);
        ((TextView) h.findViewById(R.id.sectionTitle)).setText(title);
        h.findViewById(R.id.sectionAction).setVisibility(View.GONE);
    }

    private void setHeaderTitle(int headerId, String title) {
        ((TextView) root.findViewById(headerId).findViewById(R.id.sectionTitle)).setText(title);
    }

    // ================= LIFECYCLE =================

    public void start() {
        handler.removeCallbacks(tick);
        if (baseRemainingSec >= 0) handler.post(tick);
    }

    public void stop() {
        handler.removeCallbacks(tick);
    }

    // ================= BIND =================

    public void bind(JSONObject media) {
        mediaId = media.optInt("id", -1);
        mediaTitle = MediaParser.pickTitle(media.optJSONObject("title"));
        JSONObject cover = media.optJSONObject("coverImage");
        coverUrl = cover == null || cover.isNull("large") ? "" : cover.optString("large", "");

        safe(() -> bindCountdown(media));
        safe(() -> bindStats(media));
        safe(() -> bindSynopsis(media));
        safe(() -> bindGenres(media));
        safe(() -> bindSeriesAndRelations(media));
        safe(() -> bindTrailer(media));
        safe(() -> bindPeople(media));
        safe(() -> bindRecommended(media));
    }

    private void safe(Runnable r) {
        try {
            r.run();
        } catch (Exception e) {
            e.printStackTrace(); // one broken section shouldn't blank the whole screen
        }
    }

    // ---------- countdown (anime only: AniList has no next-chapter data for manga) ----------

    private void bindCountdown(JSONObject media) {
        JSONObject next = media.optJSONObject("nextAiringEpisode");
        if (next == null || !anime) {
            countdownCard.setVisibility(View.GONE);
            baseRemainingSec = -1;
            return;
        }
        nextEpisode = next.optInt("episode", 0);
        baseRemainingSec = next.optLong("timeUntilAiring", 0);
        baseElapsedMs = SystemClock.elapsedRealtime();
        countdownCard.setVisibility(View.VISIBLE);
        start();
    }

    private void updateCountdown() {
        if (baseRemainingSec < 0) return;
        long elapsedSec = (SystemClock.elapsedRealtime() - baseElapsedMs) / 1000;
        long remaining = baseRemainingSec - elapsedSec;

        if (remaining <= 0) {
            countdownLabel.setText(activity.getString(R.string.episode_is_out, nextEpisode));
            countdownTimer.setText(activity.getString(R.string.reopen_for_next_date));
            baseRemainingSec = -1; // stop ticking
            return;
        }
        long d = remaining / 86400;
        long h = (remaining % 86400) / 3600;
        long m = (remaining % 3600) / 60;
        long s = remaining % 60;

        countdownLabel.setText(activity.getString(R.string.episode_releases_in, nextEpisode));
        countdownTimer.setText(activity.getString(R.string.countdown, d, h, m, s));
    }

    // ---------- stats ----------

    private void bindStats(JSONObject media) {
        statsContainer.removeAllViews();

        int score = media.optInt("averageScore", 0);
        String status = media.optString("status", "");
        int total = media.optInt(anime ? "episodes" : "chapters", 0);

        addStat(activity.getString(R.string.score_label), score > 0 ? String.format(java.util.Locale.US, "%.1f / 10", score / 10f) : "N/A", null);
        addStat(activity.getString(R.string.status_label), Fmt.status(status), null);
        addStat(anime ? activity.getString(R.string.total_episodes) : activity.getString(R.string.total_chapters), total > 0 ? String.valueOf(total) : "?", null);

        if (anime) {
            int duration = media.optInt("duration", 0);
            addStat(activity.getString(R.string.avg_duration), duration > 0 ? activity.getString(R.string.minutes, duration) : "?", null);

            JSONObject studios = media.optJSONObject("studios");
            JSONArray nodes = studios == null ? null : studios.optJSONArray("nodes");
            if (nodes != null && nodes.length() > 0) {
                JSONObject studio = nodes.optJSONObject(0);
                if (studio != null) {
                    final int sid = studio.optInt("id", -1);
                    addStat("Studio", studio.optString("name", "?"),
                            () -> EntityActivity.open(activity, EntityActivity.STUDIO, sid));
                }
            }
        }

        JSONObject author = findAuthor(media);
        if (author != null) {
            final int aid = author.optInt("id", -1);
            JSONObject name = author.optJSONObject("name");
            addStat("Author", name == null ? "?" : name.optString("full", "?"),
                    () -> EntityActivity.open(activity, EntityActivity.STAFF, aid));
        }

        if (anime) {
            String season = media.isNull("season") ? "" : Fmt.pretty(media.optString("season", ""));
            int year = media.isNull("seasonYear") ? 0 : media.optInt("seasonYear", 0);
            String label = (season + (year > 0 ? " " + year : "")).trim();
            addStat(activity.getString(R.string.season), label.isEmpty() ? "?" : label, null);
        }

        addStat(activity.getString(R.string.start_date), Fmt.date(media.optJSONObject("startDate")), null);
        boolean releasing = "RELEASING".equals(status) || "NOT_YET_RELEASED".equals(status);
        addStat(activity.getString(R.string.end_date), releasing ? "?" : Fmt.date(media.optJSONObject("endDate")), null);
        addStat("Popularity", Fmt.number(media.optInt("popularity", 0)), null);
        addStat("Favourites", Fmt.number(media.optInt("favourites", 0)), null);
    }

    /** The story creator: first staff member whose role mentions Story or Original Creator. */
    private JSONObject findAuthor(JSONObject media) {
        JSONObject staff = media.optJSONObject("staff");
        JSONArray edges = staff == null ? null : staff.optJSONArray("edges");
        if (edges == null) return null;
        for (int i = 0; i < edges.length(); i++) {
            JSONObject e = edges.optJSONObject(i);
            if (e == null) continue;
            String role = e.optString("role", "");
            if (role.contains("Story") || role.contains("Original Creator")) {
                return e.optJSONObject("node");
            }
        }
        return null;
    }

    private void addStat(String label, String value, Runnable onClick) {
        View row = LayoutInflater.from(activity).inflate(R.layout.item_stat_row, statsContainer, false);
        ((TextView) row.findViewById(R.id.statLabel)).setText(label);
        TextView val = row.findViewById(R.id.statValue);
        val.setText(value);
        if (onClick != null) {
            val.setTextColor(activity.getResources().getColor(R.color.orange));
            row.setOnClickListener(x -> onClick.run());
        }
        statsContainer.addView(row);
    }

    // ---------- synopsis ----------

    private void bindSynopsis(JSONObject media) {
        String raw = media.isNull("description") ? "" : media.optString("description", "");
        String clean = Fmt.cleanDescription(raw);
        if (TextUtils.isEmpty(clean)) {
            descriptionText.setText(activity.getString(R.string.no_synopsis));
            synopsisToggle.setVisibility(View.GONE);
            return;
        }
        descriptionText.setText(Html.fromHtml(clean, Html.FROM_HTML_MODE_LEGACY));
        descriptionText.setMaxLines(5);

        boolean longText = clean.length() > 280;
        synopsisToggle.setVisibility(longText ? View.VISIBLE : View.GONE);
        synopsisToggle.setText(activity.getString(R.string.read_more));
        synopsisToggle.setOnClickListener(x -> {
            boolean expanded = descriptionText.getMaxLines() == Integer.MAX_VALUE;
            android.transition.TransitionManager.beginDelayedTransition(
                    (android.view.ViewGroup) descriptionText.getParent());
            descriptionText.setMaxLines(expanded ? 5 : Integer.MAX_VALUE);
            synopsisToggle.setText(expanded ? activity.getString(R.string.read_more) : activity.getString(R.string.show_less));
        });
    }

    // ---------- genres ----------

    private void bindGenres(JSONObject media) {
        genreGroup.removeAllViews();
        JSONArray genres = media.optJSONArray("genres");
        if (genres == null || genres.length() == 0) {
            secGenres.setVisibility(View.GONE);
            return;
        }
        for (int i = 0; i < genres.length(); i++) {
            final String genre = genres.optString(i);
            TextView chip = UiChips.make(activity, genre, false);
            chip.setTextColor(activity.getResources().getColor(R.color.white));
            chip.setOnClickListener(x -> {
                Intent intent = new Intent(activity, BrowseActivity.class);
                intent.putExtra("type", mediaType);
                intent.putExtra("genre", genre);
                intent.putExtra("title", genre);
                activity.startActivity(intent);
            });
            genreGroup.addView(chip);
        }
        secGenres.setVisibility(View.VISIBLE);
    }

    // ---------- prequel / watch order / relations ----------

    private void bindSeriesAndRelations(JSONObject media) {
        JSONObject relations = media.optJSONObject("relations");
        relationEdges = relations == null || relations.optJSONArray("edges") == null
                ? new JSONArray() : relations.optJSONArray("edges");

        List<Manga> relationCards = new ArrayList<>();
        Manga prequel = null;
        boolean hasChain = false;

        for (int i = 0; i < relationEdges.length(); i++) {
            JSONObject e = relationEdges.optJSONObject(i);
            if (e == null) continue;
            JSONObject node = e.optJSONObject("node");
            if (node == null) continue;

            String relation = e.optString("relationType", "");
            Manga card = MediaParser.parseMedia(node, mediaType, -1);
            if (card == null) continue;
            card.setSubtitle(Fmt.relation(relation));
            relationCards.add(card);

            boolean sameType = mediaType.equals(node.optString("type"));
            if (sameType && ("PREQUEL".equals(relation) || "SEQUEL".equals(relation))) hasChain = true;
            if (sameType && "PREQUEL".equals(relation) && prequel == null) prequel = card;
        }

        relationsAdapter.setData(relationCards);
        secRelations.setVisibility(relationCards.isEmpty() ? View.GONE : View.VISIBLE);

        secSeries.setVisibility(hasChain ? View.VISIBLE : View.GONE);
        if (prequel != null) {
            final Manga p = prequel;
            btnPrequel.setVisibility(View.VISIBLE);
            btnPrequel.setText(activity.getString(R.string.prequel_title, p.getTitle()));
            btnPrequel.setOnClickListener(x -> openMedia(p));
        } else {
            btnPrequel.setVisibility(View.GONE);
        }
        btnWatchOrder.setOnClickListener(x -> showWatchOrder());
    }

    private void showWatchOrder() {
        final boolean[] cancelled = {false};
        final com.example.manhwanest.ui.stream.StreamCard card =
                new com.example.manhwanest.ui.stream.StreamCard(activity, () -> cancelled[0] = true);
        card.loading();

        Manga self = new Manga(mediaId, mediaTitle, coverUrl, "");
        self.setType(mediaType);

        WatchOrder.build(activity.getApplicationContext(), self, relationEdges, mediaType, (list, index) -> {
            if (cancelled[0] || activity.isFinishing() || activity.isDestroyed()) return;

            String[] names = new String[list.size()];
            for (int i = 0; i < list.size(); i++) {
                Manga m = list.get(i);
                String line = (i + 1) + ". " + m.getTitle();
                if (!TextUtils.isEmpty(m.getSubtitle())) line += "  (" + m.getSubtitle() + ")";
                names[i] = (i == index ? "\u25B6 " : "") + line;
            }
            card.options(anime ? activity.getString(R.string.watch_order_title) : activity.getString(R.string.reading_order_title), names,
                    which -> {
                        card.close();
                        if (which != index) openMedia(list.get(which));
                    });
        });
    }

    private void openMedia(Manga m) {
        Intent intent = new Intent(activity, DetailActivity.class);
        intent.putExtra("id", m.getId());
        intent.putExtra("type", m.getType());
        activity.startActivity(intent);
    }

    // ---------- trailer (AniList only has these for anime) ----------

    private void bindTrailer(JSONObject media) {
        JSONObject trailer = media.optJSONObject("trailer");
        if (trailer == null || trailer.isNull("id") || trailer.isNull("site")) {
            secTrailer.setVisibility(View.GONE);
            return;
        }
        String site = trailer.optString("site", "");
        String id = trailer.optString("id", "");
        final String url;
        if ("youtube".equalsIgnoreCase(site)) url = "https://www.youtube.com/watch?v=" + id;
        else if ("dailymotion".equalsIgnoreCase(site)) url = "https://www.dailymotion.com/video/" + id;
        else {
            secTrailer.setVisibility(View.GONE);
            return;
        }

        String thumb = trailer.isNull("thumbnail") ? "" : trailer.optString("thumbnail", "");
        Glide.with(activity).load(thumb).into(trailerThumb);
        v(R.id.trailerCard).setOnClickListener(x -> Links.open(activity, url));
        secTrailer.setVisibility(View.VISIBLE);
    }

    // ---------- characters + staff ----------

    private void bindPeople(JSONObject media) {
        List<PersonAdapter.Item> chars = parsePeople(media.optJSONObject("characters"), true);
        charactersAdapter.setData(chars);
        setHeaderTitle(R.id.hdrCharacters, activity.getString(R.string.characters_count, chars.size()));
        secCharacters.setVisibility(chars.isEmpty() ? View.GONE : View.VISIBLE);

        List<PersonAdapter.Item> staff = parsePeople(media.optJSONObject("staff"), false);
        staffAdapter.setData(staff);
        setHeaderTitle(R.id.hdrStaff, activity.getString(R.string.staff_count, staff.size()));
        secStaff.setVisibility(staff.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private List<PersonAdapter.Item> parsePeople(JSONObject connection, boolean prettyRole) {
        List<PersonAdapter.Item> out = new ArrayList<>();
        JSONArray edges = connection == null ? null : connection.optJSONArray("edges");
        if (edges == null) return out;

        for (int i = 0; i < edges.length(); i++) {
            JSONObject e = edges.optJSONObject(i);
            if (e == null) continue;
            JSONObject node = e.optJSONObject("node");
            if (node == null) continue;

            JSONObject name = node.optJSONObject("name");
            JSONObject image = node.optJSONObject("image");
            String role = e.isNull("role") ? "" : e.optString("role", "");
            out.add(new PersonAdapter.Item(
                    node.optInt("id", -1),
                    name == null ? "Unknown" : name.optString("full", "Unknown"),
                    image == null || image.isNull("large") ? "" : image.optString("large", ""),
                    prettyRole ? Fmt.pretty(role) : role));
        }
        return out;
    }

    // ---------- recommended ----------

    private void bindRecommended(JSONObject media) {
        List<Manga> list = new ArrayList<>();
        JSONObject recs = media.optJSONObject("recommendations");
        JSONArray nodes = recs == null ? null : recs.optJSONArray("nodes");
        if (nodes != null) {
            for (int i = 0; i < nodes.length(); i++) {
                JSONObject n = nodes.optJSONObject(i);
                if (n == null) continue;
                JSONObject rec = n.optJSONObject("mediaRecommendation");
                if (rec == null) continue;
                Manga m = MediaParser.parseMedia(rec, mediaType, -1);
                if (m != null) list.add(m);
            }
        }
        recommendedAdapter.setData(list);
        secRecommended.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
    }
}
