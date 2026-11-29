package com.example.manhwanest;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.manhwanest.ui.library.LibraryHost;
import com.example.manhwanest.ui.nav.PullToRefresh;

/**
 * The Library tab. The screen itself is Compose (ui/library); this class only connects it to the
 * tab lifecycle: refresh when shown (not on every resume), pull-to-refresh, scroll-to-top.
 */
public class LibraryFragment extends Fragment implements ScrollsToTop {

    private LibraryHost host;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        host = new LibraryHost(requireActivity());
        return PullToRefresh.wrap(requireContext(), host.getView(), host::canScrollUp, host::forceRefresh);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden() && host != null) host.refreshIfNeeded();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && host != null) host.refreshIfNeeded();
    }

    @Override
    public void scrollToTop() {
        if (host != null) host.scrollToTop();
    }
}
