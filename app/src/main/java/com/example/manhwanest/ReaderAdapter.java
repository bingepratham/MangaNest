package com.example.manhwanest;

import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.load.model.LazyHeaders;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.RequestOptions;
import com.bumptech.glide.request.target.Target;
import com.example.manhwanest.ui.reader.ReaderPageUi;
import com.github.chrisbanes.photoview.PhotoView;

import java.util.List;

/**
 * Serves both reading modes (webtoon RecyclerView / paged ViewPager2).
 * The list is shared with ReaderActivity, which tells the adapter when it changes.
 */
public class ReaderAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onContinue(ReaderItem transition);
    }

    private final List<ReaderItem> items;
    private final boolean paged;
    private final boolean fitWidth;
    private final String source;
    private final Listener listener;

    public ReaderAdapter(List<ReaderItem> items, boolean paged, boolean fitWidth, String source, Listener listener) {
        this.items = items;
        this.paged = paged;
        this.fitWidth = fitWidth;
        this.source = source;
        this.listener = listener;
    }

    public ReaderItem getItem(int position) {
        return items.get(position);
    }

    /** Image url + the Referer header the source needs. */
    public static GlideUrl glideUrl(String url, String source) {
        String referer = "https://mangapill.com/";
        if ("MangaKatana".equals(source)) referer = "https://mangakatana.com/";
        else if ("WeebCentral".equals(source)) referer = "https://weebcentral.com/";
        else if ("MangaRead".equals(source)) referer = "https://mangaread.org/";
        else if ("Manhwa18".equals(source)) referer = "https://manhwa18.cc/";
        else if ("MangaK".equals(source)) referer = "https://mangak.io/";
        LazyHeaders.Builder headers = new LazyHeaders.Builder()
                .addHeader("Referer", referer)
                .addHeader("User-Agent", "Mozilla/5.0");
        if ("Manhwa18".equals(source)) {
            headers.addHeader("User-Agent",
                    "Mozilla/5.0 (iPhone; CPU iPhone OS 13_2_3 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.0.3 Mobile/15E148 Safari/604.1");
        }
        return new GlideUrl(url, headers.build());
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());

        if (viewType == ReaderItem.PAGE) {
            int layout = paged ? R.layout.item_reader_page_paged : R.layout.item_reader_page;
            return new PageVH(inflater.inflate(layout, parent, false));
        }

        View v = inflater.inflate(R.layout.item_reader_transition, parent, false);
        if (paged) {
            // ViewPager2 pages must fill the whole pager
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            v.setLayoutParams(lp);
        }
        return new TransitionVH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ReaderItem item = items.get(position);

        if (holder instanceof TransitionVH) {
            bindTransition((TransitionVH) holder, item);
        } else {
            bindPage((PageVH) holder, item);
        }
    }

    // ================= TRANSITION =================

    private void bindTransition(TransitionVH h, ReaderItem item) {
        h.finished.setText(item.finishedTitle);
        if (item.nextTitle != null) {
            h.next.setVisibility(View.VISIBLE);
            h.next.setText(item.nextTitle);
            h.next.setOnClickListener(v -> listener.onContinue(item));
            h.end.setVisibility(View.GONE);
        } else {
            h.next.setVisibility(View.GONE);
            h.end.setVisibility(View.VISIBLE);
        }
    }

    // ================= PAGE =================

    private void bindPage(PageVH h, ReaderItem item) {
        h.boundItem = item;
        h.homeScale = 1f;
        ReaderPageUi.hideRetry((FrameLayout) h.itemView);
        h.image.setImageDrawable(null);
        h.loader.setVisibility(View.VISIBLE);
        h.image.setVisibility(View.INVISIBLE);

        if (!paged) {
            // tall placeholder so the list doesn't try to load hundreds of pages at once
            h.itemView.setMinimumHeight(Math.round(480 * h.itemView.getResources().getDisplayMetrics().density));
        }

        Object imageModel = item.url != null && item.url.startsWith("file:")
                ? Uri.parse(item.url) : glideUrl(item.url, source);
        com.bumptech.glide.RequestBuilder<Drawable> request = Glide.with(h.itemView.getContext())
                .load(imageModel);
        if (paged && fitWidth) {
            // keep full resolution so zooming to fit width stays sharp
            request = request.apply(new RequestOptions().override(Target.SIZE_ORIGINAL));
        }

        request.listener(new RequestListener<Drawable>() {
            @Override
            public boolean onLoadFailed(@Nullable GlideException e, Object model, Target<Drawable> target, boolean isFirstResource) {
                if (h.boundItem != item) return false;      // the holder was recycled for another page
                h.loader.setVisibility(View.GONE);
                int tileHeight = paged ? 0
                        : Math.round(480 * h.itemView.getResources().getDisplayMetrics().density);
                ReaderPageUi.showRetry((FrameLayout) h.itemView, item.page + 1, tileHeight,
                        () -> bindPage(h, item));
                return false;
            }

            @Override
            public boolean onResourceReady(Drawable resource, Object model, Target<Drawable> target,
                                           DataSource dataSource, boolean isFirstResource) {
                if (h.boundItem != item) return false;
                h.loader.setVisibility(View.GONE);
                h.image.setVisibility(View.VISIBLE);
                h.itemView.setMinimumHeight(0);
                if (paged && fitWidth) h.image.post(() -> applyFitWidth(h));
                return false;
            }
        }).into(h.image);
    }

    /** Zoom a tall page so its width fills the screen, starting at the top. */
    private void applyFitWidth(PageVH h) {
        PhotoView pv = h.image;
        try {
            Drawable d = pv.getDrawable();
            if (d == null) return;
            int dw = d.getIntrinsicWidth(), dh = d.getIntrinsicHeight();
            int vw = pv.getWidth(), vh = pv.getHeight();
            if (dw <= 0 || dh <= 0 || vw <= 0 || vh <= 0) return;

            float fitCenter = Math.min((float) vw / dw, (float) vh / dh);
            float widthScale = (float) vw / dw;
            float factor = widthScale / fitCenter;
            if (factor <= 1.02f) return; // already fills the width

            pv.setMaximumScale(Math.max(pv.getMaximumScale(), factor * 3f));
            pv.setScale(factor, vw / 2f, 0f, false);
            h.homeScale = factor;      // double-tap zooms relative to the fit-width size
        } catch (Exception ignored) {
            // fit width is a nicety; fall back to fit screen
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    // ================= HOLDERS =================

    static class PageVH extends RecyclerView.ViewHolder {
        final PhotoView image;
        final ProgressBar loader;
        ReaderItem boundItem;     // which page this holder currently shows
        float homeScale = 1f;     // the "resting" zoom (1, or the fit-width factor)

        PageVH(View v) {
            super(v);
            image = v.findViewById(R.id.pageImage);
            loader = v.findViewById(R.id.pageLoader);

            // Double-tap toggles between the resting size and ~2.2x, centered on the tapped point.
            // (Taps for the reader's zones/menu are observed by the Activity, not by PhotoView.)
            image.setOnDoubleTapListener(new GestureDetector.OnDoubleTapListener() {
                @Override public boolean onSingleTapConfirmed(MotionEvent e) { return false; }
                @Override public boolean onDoubleTapEvent(MotionEvent e) { return false; }

                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    try {
                        float scale = image.getScale();
                        float zoomed = Math.min(Math.max(homeScale * 2.2f, homeScale + 0.9f),
                                image.getMaximumScale());
                        float target = scale < homeScale * 1.35f ? zoomed : homeScale;
                        image.setScale(target, e.getX(), e.getY(), true);
                    } catch (Exception ignored) {
                        // zoom is a nicety
                    }
                    return true;
                }
            });
        }
    }

    static class TransitionVH extends RecyclerView.ViewHolder {
        final TextView finished, next, end;

        TransitionVH(View v) {
            super(v);
            finished = v.findViewById(R.id.transFinished);
            next = v.findViewById(R.id.transContinue);
            end = v.findViewById(R.id.transEnd);
        }
    }
}
