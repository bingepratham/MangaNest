package com.example.manhwanest;

import com.example.manhwanest.ui.feedback.Feedback;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Html;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * One page for characters, staff/authors and studios.
 * Image, name, key facts, about text and the titles they appear in.
 */
public class EntityActivity extends AppCompatActivity {

    public static final String CHARACTER = "CHARACTER";
    public static final String STAFF = "STAFF";
    public static final String STUDIO = "STUDIO";

    public static void open(Context c, String kind, int id) {
        if (id <= 0) return;
        Intent i = new Intent(c, EntityActivity.class);
        i.putExtra("kind", kind);
        i.putExtra("id", id);
        c.startActivity(i);
    }

    private String kind;
    private LinearLayout infoBox;
    private View loading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_entity);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.entityRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, bars.top, 0, bars.bottom);
            return insets;
        });

        findViewById(R.id.btnEntityBack).setOnClickListener(v -> finish());
        infoBox = findViewById(R.id.entityInfo);
        loading = findViewById(R.id.entityLoading);

        kind = getIntent().getStringExtra("kind");
        int id = getIntent().getIntExtra("id", -1);
        if (kind == null || id <= 0) {
            finish();
            return;
        }

        AniListApi.fetchEntity(getApplicationContext(), kind, id, new AniListApi.ApiCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                loading.setVisibility(View.GONE);
                try {
                    bind(response.getJSONObject("data"));
                } catch (Exception e) {
                    e.printStackTrace();
                    Feedback.error(EntityActivity.this, "Couldn't load this page", "Retry", EntityActivity.this::recreate);
                }
            }

            @Override
            public void onError(String error) {
                loading.setVisibility(View.GONE);
                Feedback.error(EntityActivity.this, "Couldn't load this page", "Retry", EntityActivity.this::recreate);
            }
        });
    }

    private void bind(JSONObject data) throws Exception {
        JSONObject obj;
        String worksKey;
        String worksTitle;
        switch (kind) {
            case CHARACTER:
                obj = data.getJSONObject("Character");
                worksKey = "media";
                worksTitle = "Appears In";
                break;
            case STAFF:
                obj = data.getJSONObject("Staff");
                worksKey = "staffMedia";
                worksTitle = "Works";
                break;
            default:
                obj = data.getJSONObject("Studio");
                worksKey = "media";
                worksTitle = "Productions";
        }

        // ---- name / image ----
        JSONObject nameObj = obj.optJSONObject("name");
        String name = nameObj != null ? nameObj.optString("full", "") : obj.optString("name", "");
        ((TextView) findViewById(R.id.entityName)).setText(TextUtils.isEmpty(name) ? "Unknown" : name);

        if (nameObj != null && !nameObj.isNull("native") && !nameObj.optString("native").isEmpty()) {
            TextView nativeText = findViewById(R.id.entityNative);
            nativeText.setText(nameObj.optString("native"));
            nativeText.setVisibility(View.VISIBLE);
        }

        JSONObject image = obj.optJSONObject("image");
        if (image != null && !image.isNull("large")) {
            Glide.with(this).load(image.optString("large")).into((ImageView) findViewById(R.id.entityImage));
        } else {
            findViewById(R.id.entityImageCard).setVisibility(View.GONE); // studios have no picture
        }

        int favs = obj.optInt("favourites", 0);
        if (favs > 0) {
            TextView favText = findViewById(R.id.entityFavs);
            favText.setText("\u2665 " + Fmt.number(favs) + " favourites");
            favText.setVisibility(View.VISIBLE);
        }

        // ---- info rows ----
        List<String[]> rows = new ArrayList<>();
        if (CHARACTER.equals(kind)) {
            JSONArray alt = nameObj == null ? null : nameObj.optJSONArray("alternative");
            if (alt != null && alt.length() > 0) rows.add(new String[]{"Also Known As", joinArray(alt)});
            addRow(rows, "Gender", obj, "gender");
            addRow(rows, "Age", obj, "age");
            addDate(rows, "Birthday", obj.optJSONObject("dateOfBirth"));
            addRow(rows, "Blood Type", obj, "bloodType");
        } else if (STAFF.equals(kind)) {
            JSONArray jobs = obj.optJSONArray("primaryOccupations");
            if (jobs != null && jobs.length() > 0) rows.add(new String[]{"Occupation", joinArray(jobs)});
            addRow(rows, "Gender", obj, "gender");
            addRow(rows, "Age", obj, "age");
            addDate(rows, "Birthday", obj.optJSONObject("dateOfBirth"));
            addRow(rows, "Hometown", obj, "homeTown");
        } else {
            rows.add(new String[]{"Type", obj.optBoolean("isAnimationStudio", false) ? "Animation studio" : "Studio"});
        }
        for (String[] r : rows) {
            View row = LayoutInflater.from(this).inflate(R.layout.item_stat_row, infoBox, false);
            ((TextView) row.findViewById(R.id.statLabel)).setText(r[0]);
            ((TextView) row.findViewById(R.id.statValue)).setText(r[1]);
            infoBox.addView(row);
        }
        infoBox.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);

        // ---- about ----
        String desc = Fmt.cleanDescription(obj.isNull("description") ? "" : obj.optString("description", ""));
        if (!TextUtils.isEmpty(desc)) {
            View header = findViewById(R.id.hdrAbout);
            ((TextView) header.findViewById(R.id.sectionTitle)).setText("About");
            header.findViewById(R.id.sectionAction).setVisibility(View.GONE);

            final TextView descView = findViewById(R.id.entityDescription);
            final TextView toggle = findViewById(R.id.entityToggle);
            descView.setText(Html.fromHtml(desc.replace("\n", "<br>"), Html.FROM_HTML_MODE_LEGACY));
            toggle.setVisibility(desc.length() > 300 ? View.VISIBLE : View.GONE);
            toggle.setOnClickListener(x -> {
                boolean expanded = descView.getMaxLines() == Integer.MAX_VALUE;
                descView.setMaxLines(expanded ? 6 : Integer.MAX_VALUE);
                toggle.setText(expanded ? "Read more" : "Show less");
            });
            findViewById(R.id.entityAboutSection).setVisibility(View.VISIBLE);
        }

        // ---- works ----
        JSONObject worksObj = obj.optJSONObject(worksKey);
        JSONArray nodes = worksObj == null ? null : worksObj.optJSONArray("nodes");
        List<Manga> works = new ArrayList<>();
        if (nodes != null) {
            for (int i = 0; i < nodes.length(); i++) {
                JSONObject n = nodes.optJSONObject(i);
                if (n == null) continue;
                Manga m = MediaParser.parseMedia(n, MediaParser.MANGA, -1);
                if (m != null) works.add(m);
            }
        }
        if (!works.isEmpty()) {
            View header = findViewById(R.id.hdrWorks);
            ((TextView) header.findViewById(R.id.sectionTitle)).setText(worksTitle);
            header.findViewById(R.id.sectionAction).setVisibility(View.GONE);

            RecyclerView rv = findViewById(R.id.entityWorks);
            rv.setLayoutManager(new GridLayoutManager(this, 3));
            MangaAdapter adapter = new MangaAdapter(MangaAdapter.TYPE_GRID);
            adapter.setData(works);
            rv.setAdapter(adapter);
            findViewById(R.id.entityWorksSection).setVisibility(View.VISIBLE);
        }
    }

    private void addRow(List<String[]> rows, String label, JSONObject obj, String key) {
        if (obj.isNull(key)) return;
        String v = obj.optString(key, "");
        if (!v.isEmpty()) rows.add(new String[]{label, v});
    }

    private void addDate(List<String[]> rows, String label, JSONObject date) {
        String d = Fmt.date(date);
        if (!"?".equals(d)) rows.add(new String[]{label, d});
    }

    private String joinArray(JSONArray arr) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i);
            if (!s.isEmpty()) parts.add(s);
        }
        return TextUtils.join(", ", parts);
    }
}
