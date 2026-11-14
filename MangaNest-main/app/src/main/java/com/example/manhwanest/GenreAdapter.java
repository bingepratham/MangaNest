package com.example.manhwanest;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Genre tiles (icon + name). Names come live from AniList; icons are local. */
public class GenreAdapter extends RecyclerView.Adapter<GenreAdapter.VH> {

    public interface OnGenreClick {
        void onClick(String genre);
    }

    private List<String> items = new ArrayList<>();
    private final OnGenreClick listener;

    public GenreAdapter(OnGenreClick listener) {
        this.listener = listener;
    }

    public void setData(List<String> list) {
        items = list;
        notifyDataSetChanged();
    }

    static int iconFor(String genre) {
        switch (genre) {
            case "Action": return R.drawable.ic_genre_action;
            case "Fantasy": return R.drawable.ic_genre_fantasy;
            case "Romance": return R.drawable.ic_genre_romance;
            case "Drama": return R.drawable.ic_genre_drama;
            case "Comedy": return R.drawable.ic_genre_comedy;
            case "Slice of Life": return R.drawable.ic_genre_slice;
            case "Adventure": return R.drawable.ic_genre_adventure;
            case "Mystery": return R.drawable.ic_search;
            default: return R.drawable.ic_genre_default;
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_genre, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        String g = items.get(position);
        h.name.setText(g);
        h.icon.setImageResource(iconFor(g));
        h.itemView.setOnClickListener(v -> listener.onClick(g));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        ImageView icon;
        TextView name;

        VH(View v) {
            super(v);
            icon = v.findViewById(R.id.genreIcon);
            name = v.findViewById(R.id.genreName);
        }
    }
}
