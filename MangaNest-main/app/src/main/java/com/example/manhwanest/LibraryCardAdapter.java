package com.example.manhwanest;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** The "Continue Reading / Continue Watching" progress cards on the Library screen. */
public class LibraryCardAdapter extends RecyclerView.Adapter<LibraryCardAdapter.VH> {

    public interface Listener {
        void onOpen(Manga manga);
        void onMenu(View anchor, Manga manga);
    }

    private List<Manga> items = new ArrayList<>();
    private final boolean anime;
    private final Listener listener;

    public LibraryCardAdapter(boolean anime, Listener listener) {
        this.anime = anime;
        this.listener = listener;
    }

    public void setData(List<Manga> list) {
        items = list;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_library_card, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Manga m = items.get(position);

        Glide.with(h.itemView.getContext()).load(m.getImageUrl())
                .placeholder(R.color.surface_alt).into(h.poster);
        h.title.setText(m.getTitle());

        String unit = anime ? "Episode " : "Chapter ";
        int progress = Math.max(0, m.getProgress());
        h.subtitle.setText(m.getTotal() > 0
                ? unit + progress + " / " + m.getTotal()
                : unit + progress);

        // progress bar + percent only when AniList knows the total
        if (m.getTotal() > 0) {
            int pct = Math.min(100, Math.round(progress * 100f / m.getTotal()));
            h.progressRow.setVisibility(View.VISIBLE);
            h.progress.setMax(100);
            h.progress.setProgress(pct);
            h.percent.setText(pct + "%");
        } else {
            h.progressRow.setVisibility(View.GONE);
        }

        h.button.setText(anime ? "Continue Watching" : "Continue Reading");
        h.button.setOnClickListener(v -> listener.onOpen(m));
        h.itemView.setOnClickListener(v -> listener.onOpen(m));
        h.menu.setOnClickListener(v -> listener.onMenu(v, m));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        ImageView poster, menu;
        TextView title, subtitle, percent, button;
        ProgressBar progress;
        View progressRow;

        VH(View v) {
            super(v);
            poster = v.findViewById(R.id.libPoster);
            menu = v.findViewById(R.id.libMenu);
            title = v.findViewById(R.id.libTitle);
            subtitle = v.findViewById(R.id.libSubtitle);
            percent = v.findViewById(R.id.libPercent);
            button = v.findViewById(R.id.libButton);
            progress = v.findViewById(R.id.libProgress);
            progressRow = v.findViewById(R.id.libProgressRow);
        }
    }
}
