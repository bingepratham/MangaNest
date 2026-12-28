package com.example.manhwanest;

import android.content.Context;
import android.content.Intent;
import android.text.Html;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** Pages of the big featured carousel (ViewPager2). Reused on Home, Manga and Anime. */
public class HeroAdapter extends RecyclerView.Adapter<HeroAdapter.VH> {

    private List<Manga> items = new ArrayList<>();

    public void setData(List<Manga> list) {
        this.items = list;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_hero, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Manga m = items.get(position);
        Context c = h.itemView.getContext();

        String img = !TextUtils.isEmpty(m.getBannerUrl()) ? m.getBannerUrl() : m.getImageUrl();
        Glide.with(c).load(img)
                .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(250))
                .into(h.image);

        h.title.setText(m.getTitle());
        h.meta.setText(m.getMetaLine());

        h.tags.removeAllViews();
        int n = Math.min(3, m.getGenres().size());
        for (int i = 0; i < n; i++) {
            TextView tag = (TextView) LayoutInflater.from(c).inflate(R.layout.item_tag, h.tags, false);
            tag.setText(m.getGenres().get(i));
            h.tags.addView(tag);
        }

        String d = m.getDescription();
        h.desc.setText(TextUtils.isEmpty(d) ? "" : Html.fromHtml(d, Html.FROM_HTML_MODE_COMPACT));

        View.OnClickListener open = v -> {
            Intent intent = new Intent(c, DetailActivity.class);
            intent.putExtra("id", m.getId());
            intent.putExtra("type", m.getType());
            // the detail page grows out of the artwork
            c.startActivity(intent, android.app.ActivityOptions.makeScaleUpAnimation(
                    h.image, 0, 0, h.image.getWidth(), h.image.getHeight()).toBundle());
        };
        h.button.setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(
                c, R.animator.press_scale));
        h.itemView.setOnClickListener(open);
        h.button.setOnClickListener(open);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        ImageView image;
        TextView title, desc, meta;
        LinearLayout tags;
        View button;

        VH(View v) {
            super(v);
            image = v.findViewById(R.id.heroImage);
            title = v.findViewById(R.id.heroTitle);
            desc = v.findViewById(R.id.heroDesc);
            meta = v.findViewById(R.id.heroMeta);
            tags = v.findViewById(R.id.heroTags);
            button = v.findViewById(R.id.heroButton);
        }
    }
}
