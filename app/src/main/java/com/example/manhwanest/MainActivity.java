package com.example.manhwanest;

import com.example.manhwanest.notify.UpdateScheduler;
import com.example.manhwanest.ui.nav.NavScroll;

import android.graphics.Color;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Hosts the 5 bottom-nav tabs. Tabs keep their state (show/hide, not replace).
 */
public class MainActivity extends AppCompatActivity {

    private static final String TAG_HOME = "tab_home";
    private static final String TAG_MANGA = "tab_manga";
    private static final String TAG_ANIME = "tab_anime";
    private static final String TAG_LIBRARY = "tab_library";
    private static final String TAG_PROFILE = "tab_profile";

    private BottomNavigationView nav;
    private Fragment active;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        Settings.init(this);
        setContentView(R.layout.activity_main);
        UpdateScheduler.schedule(this);      // background check for new episodes / chapters (kept if already scheduled)
        UpdateScheduler.checkOnLaunch(this);
        if (savedInstanceState == null && android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 8410);
        }

        // keep content below the status bar (bottom nav handles its own inset)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, bars.top, 0, 0);
            return insets;
        });

        nav = findViewById(R.id.bottomNav);

        if (savedInstanceState == null) {
            Fragment home = new HomeFragment();
            Fragment manga = new MangaFragment();
            Fragment anime = new AnimeFragment();
            Fragment library = new LibraryFragment();
            Fragment profile = new ProfileFragment();

            getSupportFragmentManager().beginTransaction()
                    .setReorderingAllowed(true)
                    .add(R.id.fragmentContainer, home, TAG_HOME)
                    .add(R.id.fragmentContainer, manga, TAG_MANGA).hide(manga)
                    .add(R.id.fragmentContainer, anime, TAG_ANIME).hide(anime)
                    .add(R.id.fragmentContainer, library, TAG_LIBRARY).hide(library)
                    .add(R.id.fragmentContainer, profile, TAG_PROFILE).hide(profile)
                    .commit();
            active = home;
        } else {
            // after rotation: find whichever tab is currently visible
            for (String tag : new String[]{TAG_HOME, TAG_MANGA, TAG_ANIME, TAG_LIBRARY, TAG_PROFILE}) {
                Fragment f = getSupportFragmentManager().findFragmentByTag(tag);
                if (f != null && !f.isHidden()) active = f;
            }
        }

        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();

            Fragment target = fragmentFor(id);
            if (target == null || target == active) return true;

            FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
            tx.setCustomAnimations(R.anim.tab_in, R.anim.tab_out);
            if (active != null) tx.hide(active);
            tx.show(target).commit();
            active = target;
            bounce(nav.findViewById(id));
            return true;
        });

        // tapping the tab you are already on scrolls it back to the top
        nav.setOnItemReselectedListener(item -> {
            Fragment current = fragmentForTag(item.getItemId());
            if (current instanceof ScrollsToTop) ((ScrollsToTop) current).scrollToTop();
            else if (current != null) NavScroll.toTop(current.getView());
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 8410 && results.length > 0
                && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            UpdateScheduler.runNow(this);
        }
    }

    private void bounce(android.view.View item) {
        if (item == null) return;
        item.setScaleX(0.9f);
        item.setScaleY(0.9f);
        item.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new android.view.animation.OvershootInterpolator()).start();
    }

    private Fragment fragmentForTag(int menuId) { return fragmentFor(menuId); }

    private Fragment fragmentFor(int menuId) {
        String tag;
        if (menuId == R.id.nav_home) tag = TAG_HOME;
        else if (menuId == R.id.nav_manga) tag = TAG_MANGA;
        else if (menuId == R.id.nav_anime) tag = TAG_ANIME;
        else if (menuId == R.id.nav_library) tag = TAG_LIBRARY;
        else if (menuId == R.id.nav_profile) tag = TAG_PROFILE;
        else return null;
        return getSupportFragmentManager().findFragmentByTag(tag);
    }
}
