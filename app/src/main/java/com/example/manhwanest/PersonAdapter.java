package com.example.manhwanest;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** Characters / staff in the same poster-grid look as the manga grid. Tap opens EntityActivity. */
public class PersonAdapter extends RecyclerView.Adapter<PersonAdapter.VH> {

    public static class Item {
        public final int id;
        public final String name, image, role;

        public Item(int id, String name, String image, String role) {
            this.id = id;
            this.name = name;
            this.image = image;
            this.role = role;
        }
    }

    private List<Item> items = new ArrayList<>();
    private final String kind; // EntityActivity.CHARACTER or STAFF

    public PersonAdapter(String kind) {
        this.kind = kind;
    }

    public void setData(List<Item> list) {
        items = list;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_person, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Item p = items.get(position);
        Context c = h.itemView.getContext();

        Glide.with(c).load(p.image).placeholder(R.color.surface_alt).into(h.image);
        h.name.setText(p.name);
        h.role.setText(p.role);
        h.role.setVisibility(TextUtils.isEmpty(p.role) ? View.GONE : View.VISIBLE);

        h.itemView.setOnClickListener(v -> EntityActivity.open(c, kind, p.id));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        ImageView image;
        TextView name, role;

        VH(View v) {
            super(v);
            image = v.findViewById(R.id.personImage);
            name = v.findViewById(R.id.personName);
            role = v.findViewById(R.id.personRole);
        }
    }
}
