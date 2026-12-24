package com.example.manhwanest;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.example.manhwanest.download.MangaDownloadService;
import com.example.manhwanest.ui.downloads.DownloadsHost;

/**
 * Download manager for completed offline manga chapters and anime episodes.
 * The screen itself is Compose (ui/downloads); this class only owns the lifecycle and the
 * "a download finished" broadcast.
 */
public class DownloadLibraryActivity extends AppCompatActivity {
    private DownloadsHost host;
    private boolean downloadsReceiverRegistered = false;

    private final BroadcastReceiver downloadsChangedReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (host != null) host.refresh();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable(this);
        host = new DownloadsHost(this);
        setContentView(host.getView());
        com.example.manhwanest.download.DownloadCache.refresh(this);
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(MangaDownloadService.ACTION_DOWNLOADS_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(downloadsChangedReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(downloadsChangedReceiver, filter);
        }
        downloadsReceiverRegistered = true;
        host.refresh();     // re-scan storage every time the screen is opened
    }

    @Override protected void onStop() {
        if (downloadsReceiverRegistered) {
            unregisterReceiver(downloadsChangedReceiver);
            downloadsReceiverRegistered = false;
        }
        super.onStop();
    }
}
