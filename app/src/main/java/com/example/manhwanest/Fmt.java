package com.example.manhwanest;

import org.json.JSONObject;

import java.text.NumberFormat;
import java.util.Locale;

/** Small text formatters shared by Detail and Entity screens. */
public final class Fmt {

    private Fmt() {}

    private static final String[] MONTHS = {"January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"};

    /** AniList FuzzyDate {year month day} -> "16 February 2015" / "February 2015" / "2015" / "?" */
    public static String date(JSONObject d) {
        if (d == null) return "?";
        int year = d.isNull("year") ? 0 : d.optInt("year", 0);
        int month = d.isNull("month") ? 0 : d.optInt("month", 0);
        int day = d.isNull("day") ? 0 : d.optInt("day", 0);

        StringBuilder sb = new StringBuilder();
        if (day > 0) sb.append(day).append(' ');
        if (month >= 1 && month <= 12) sb.append(MONTHS[month - 1]).append(' ');
        if (year > 0) sb.append(year);
        String s = sb.toString().trim();
        return s.isEmpty() ? "?" : s;
    }

    public static String number(int n) {
        return NumberFormat.getIntegerInstance(Locale.US).format(n);
    }

    /** "SIDE_STORY" -> "Side Story" */
    public static String pretty(String enumValue) {
        if (enumValue == null || enumValue.isEmpty()) return "";
        String[] words = enumValue.toLowerCase(Locale.US).split("_");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    public static String status(String api) {
        switch (api) {
            case "RELEASING": return "Releasing";
            case "FINISHED": return "Completed";
            case "NOT_YET_RELEASED": return "Not Yet Released";
            case "CANCELLED": return "Cancelled";
            case "HIATUS": return "On Hiatus";
            default: return api.isEmpty() ? "Unknown" : pretty(api);
        }
    }

    public static String relation(String api) {
        switch (api) {
            case "PARENT": return "Parent Story";
            case "SPIN_OFF": return "Spin-off";
            case "CHARACTER": return "Shared Characters";
            default: return pretty(api);
        }
    }

    /** Removes AniList spoiler blocks (~!...!~) and markdown noise from descriptions. */
    public static String cleanDescription(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("(?s)~!.*?!~", "");
        s = s.replace("__", "").replace("**", "");
        return s.trim();
    }
}
