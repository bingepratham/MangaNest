package com.example.manhwanest;

import com.example.manhwanest.ui.feedback.Feedback;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/**
 * Fill these in when you have them. Empty = the row shows "Not available yet".
 * AniList pages open straight away.
 */
public final class Links {

    private Links() {}

    public static final String PRIVACY_URL = "";
    public static final String TERMS_URL = "";
    public static final String SUPPORT_EMAIL = "";

    public static final String ANILIST_SETTINGS = "https://anilist.co/settings";
    public static final String ANILIST_ACCOUNT = "https://anilist.co/settings/account";
    public static final String ANILIST_NOTIFICATIONS = "https://anilist.co/notifications";

    public static String anilistProfile(String userName) {
        return "https://anilist.co/user/" + userName;
    }

    public static void open(Context c, String url) {
        if (url == null || url.isEmpty()) {
            Feedback.info(c, "Not available yet");
            return;
        }
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Feedback.error(c, "No app can open this link");
        }
    }

    public static void email(Context c, String address) {
        if (address == null || address.isEmpty()) {
            Feedback.info(c, "Not available yet");
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + address));
            i.putExtra(Intent.EXTRA_SUBJECT, "MangaNest feedback");
            c.startActivity(i);
        } catch (Exception e) {
            Feedback.error(c, "No email app found");
        }
    }
}
