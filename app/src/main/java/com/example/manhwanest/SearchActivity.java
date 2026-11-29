package com.example.manhwanest;

import android.graphics.Color;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;

import com.example.manhwanest.ui.search.SearchHost;

/**
 * Search and browse for manga and anime. The screen is Compose (ui/search): live search with
 * filters (format, year, genre, status), sorting, and trending titles when nothing is typed.
 */
public class SearchActivity extends AppCompatActivity {

    private SearchHost host;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        host = new SearchHost(this, getIntent().getStringExtra("type"));
        setContentView(host.getView());
    }

    @Override
    protected void onPause() {
        super.onPause();
        // remember a search that actually found something (e.g. the user opened a result)
        if (host != null) host.rememberQuery();
    }
}
