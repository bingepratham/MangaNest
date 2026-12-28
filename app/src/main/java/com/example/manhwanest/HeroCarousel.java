package com.example.manhwanest;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;

import androidx.viewpager2.widget.ViewPager2;

import java.util.List;

/** ViewPager2 + dots + auto-advance. Reused by Manga now and Anime next. */
public class HeroCarousel {

    private static final long INTERVAL_MS = 5000;

    private final ViewPager2 pager;
    private final LinearLayout dots;
    private final HeroAdapter adapter = new HeroAdapter();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable auto = new Runnable() {
        @Override
        public void run() {
            int n = adapter.getItemCount();
            if (n > 1) {
                pager.setCurrentItem((pager.getCurrentItem() + 1) % n, true);
                handler.postDelayed(this, INTERVAL_MS);
            }
        }
    };

    public HeroCarousel(ViewPager2 pager, LinearLayout dots) {
        this.pager = pager;
        this.dots = dots;
        pager.setAdapter(adapter);
        pager.setOffscreenPageLimit(1);
        addParallax(pager);
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                selectDot(position);
                start(); // restart timer after manual swipe
            }
        });
    }

    /** Edge parallax: the artwork moves at half the speed of its page. Shared with Home. */
    static void addParallax(ViewPager2 pager) {
        pager.setPageTransformer((page, position) -> {
            View image = page.findViewById(R.id.heroImage);
            if (image == null) return;
            image.setTranslationX(Math.abs(position) < 1f ? -position * page.getWidth() * 0.5f : 0f);
        });
    }

    public void setData(List<Manga> list) {
        adapter.setData(list);
        pager.setCurrentItem(0, false);
        buildDots(list.size());
        start();
    }

    public void start() {
        handler.removeCallbacks(auto);
        if (adapter.getItemCount() > 1) handler.postDelayed(auto, INTERVAL_MS);
    }

    public void stop() {
        handler.removeCallbacks(auto);
    }

    private void buildDots(int count) {
        dots.removeAllViews();
        dots.setVisibility(count > 1 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < count; i++) {
            View dot = new View(dots.getContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(6), dp(6));
            lp.setMargins(dp(3), 0, dp(3), 0);
            dot.setLayoutParams(lp);
            dots.addView(dot);
        }
        selectDot(pager.getCurrentItem());
    }

    private void selectDot(int position) {
        android.transition.TransitionManager.beginDelayedTransition(dots);
        for (int i = 0; i < dots.getChildCount(); i++) {
            View dot = dots.getChildAt(i);
            boolean on = i == position;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) dot.getLayoutParams();
            lp.width = dp(on ? 16 : 6);
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(on ? R.drawable.bg_dot_active : R.drawable.bg_dot_inactive);
        }
    }

    private int dp(int v) {
        return Math.round(v * dots.getResources().getDisplayMetrics().density);
    }
}
