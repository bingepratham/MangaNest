package com.example.manhwanest;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;

import androidx.core.app.ActivityOptionsCompat;

/** Screen-to-screen motion (P17). */
public final class Motion {
    private Motion() {}

    public static final String POSTER = "poster";
    public static final String EXTRA_COVER = "cover_url";

    /** Opens a title, flying the tapped poster into the detail cover. */
    public static void openDetail(Context context, View poster, Manga manga) {
        Intent intent = new Intent(context, DetailActivity.class)
                .putExtra("id", manga.getId())
                .putExtra("type", manga.getType());
        if (!(context instanceof Activity) || poster == null) {
            context.startActivity(intent);
            return;
        }
        intent.putExtra(EXTRA_COVER, manga.getImageUrl());
        poster.setTransitionName(POSTER);
        context.startActivity(intent, ActivityOptionsCompat
                .makeSceneTransitionAnimation((Activity) context, poster, POSTER)
                .toBundle());
    }
}
