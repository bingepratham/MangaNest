package com.example.manhwanest;

import android.graphics.Color;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.manhwanest.ui.inbox.InboxHost;

/** The notification inbox (new episodes and chapters). The screen itself is Compose. */
public class NotificationsActivity extends AppCompatActivity {

    private InboxHost host;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        host = new InboxHost(this);
        setContentView(host.getView());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (host != null) host.refresh();      // new items may have arrived in the background
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (host != null) host.refresh();
    }
}
