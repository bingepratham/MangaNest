package com.example.manhwanest;

import android.graphics.Color;
import android.os.Bundle;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

/**
 * Generic results page: pass type / genre / origin / title as extras.
 * Genre tiles open it now; "See All" buttons and Anime will reuse it.
 */
public class BrowseActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_browse);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.browseRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, bars.top, 0, bars.bottom);
            return insets;
        });

        String type = getIntent().getStringExtra("type");
        if (type == null) type = MediaParser.MANGA;
        String genre = getIntent().getStringExtra("genre");
        String origin = getIntent().getStringExtra("origin");
        String title = getIntent().getStringExtra("title");

        ((TextView) findViewById(R.id.browseTitle)).setText(title != null ? title : "Browse");
        findViewById(R.id.btnBrowseBack).setOnClickListener(v -> finish());

        String sort = getIntent().getStringExtra("sort");
        if (sort == null) sort = ExploreSection.POPULAR;
        String status = getIntent().getStringExtra("status");

        ExploreSection explore = new ExploreSection(
                findViewById(R.id.exploreRoot),
                (NestedScrollView) findViewById(R.id.browseScroll),
                type, sort, genre, origin);
        if (status != null) explore.setStatus(status);
        explore.reload();
    }
}
