package com.example.manhwanest;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** Poster card adapter, shared by Home, Manga, Anime, Library and Search. */
public class MangaAdapter extends RecyclerView.Adapter<MangaAdapter.ViewHolder> {

    private List<Manga> mangaList = new ArrayList<>();
    private Context context;

    public static final int TYPE_HOME = 0;
    public static final int TYPE_GRID = 1;

    private final int type;
    private boolean showPlayBadge = false;
    private int lastAnimated = -1;

    public MangaAdapter(int type) {
        this.type = type;
    }

    /** Draws the little play button on posters (used for anime rows). */
    public void setShowPlayBadge(boolean show) {
        this.showPlayBadge = show;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        context = parent.getContext();
        int layout = (type == TYPE_HOME) ? R.layout.item_manga_home : R.layout.item_manga_grid;
        View view = LayoutInflater.from(context).inflate(layout, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Manga manga = mangaList.get(position);

        Glide.with(context)
                .load(manga.getImageUrl())
                .placeholder(R.color.surface_alt)
                .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(180))
                .into(holder.image);

        holder.title.setText(manga.getTitle());
        animateIn(holder.itemView, position);

        if (holder.subtitle != null) {
            holder.subtitle.setText(manga.getSubtitle());
            holder.subtitle.setVisibility(TextUtils.isEmpty(manga.getSubtitle()) ? View.GONE : View.VISIBLE);
        }
        if (holder.progressBar != null) {
            boolean show = manga.getProgress() >= 0 && manga.getTotal() > 0;
            holder.progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) {
                holder.progressBar.setMax(manga.getTotal());
                holder.progressBar.setProgress(Math.min(manga.getProgress(), manga.getTotal()));
            }
        }
        if (holder.playBadge != null) {
            holder.playBadge.setVisibility(showPlayBadge ? View.VISIBLE : View.GONE);
        }

        if (type == TYPE_HOME) {
            // Long press always shows the detail page.
            holder.itemView.setOnLongClickListener(v -> {
                context.startActivity(new Intent(context, DetailActivity.class)
                        .putExtra("id", manga.getId()).putExtra("type", manga.getType()));
                return true;
            });
        }

        holder.itemView.setOnClickListener(v -> {
            // A Home card with history goes straight back into the reader or player.
            if (type == TYPE_HOME && context instanceof android.app.Activity
                    && com.example.manhwanest.history.Resume.open((android.app.Activity) context,
                            manga.getId(), manga.getType())) {
                return;
            }
            Motion.openDetail(context, holder.image, manga);
        });
    }

    /** Each position fades up once, so scrolling back does not replay it. */
    private void animateIn(View view, int position) {
        view.animate().cancel();
        view.setAlpha(1f);
        view.setTranslationY(0f);
        if (position <= lastAnimated) return;
        lastAnimated = position;
        view.setAlpha(0f);
        view.setTranslationY(12 * view.getResources().getDisplayMetrics().density);
        view.animate().alpha(1f).translationY(0f).setDuration(220).start();
    }

    @Override
    public int getItemCount() {
        return mangaList.size();
    }

    public void appendData(List<Manga> more) {
        if (more == null || more.isEmpty()) return;
        int start = mangaList.size();
        mangaList.addAll(more);
        notifyItemRangeInserted(start, more.size());
    }

    public void setData(List<Manga> list) {
        this.mangaList = list;
        lastAnimated = -1;
        notifyDataSetChanged();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView image;
        ImageView playBadge;
        ProgressBar progressBar;
        TextView title;
        TextView subtitle;

        public ViewHolder(View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.mangaImage);
            playBadge = itemView.findViewById(R.id.playBadge);
            progressBar = itemView.findViewById(R.id.mangaProgress);
            title = itemView.findViewById(R.id.mangaTitle);
            subtitle = itemView.findViewById(R.id.mangaSubtitle);
        }
    }
}
