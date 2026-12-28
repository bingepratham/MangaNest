package com.example.manhwanest;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the chapter number out of a site's label, ignoring season, volume and part numbers. */
public final class ChapterNumber {
    private ChapterNumber() {}

    private static final Pattern OTHER = Pattern.compile(
            "(?i)\\b(?:season|volume|vol|part|book|s)\\.?\\s*\\d+(?:\\.\\d+)?");
    private static final Pattern MARKED = Pattern.compile(
            "(?i)\\b(?:chapter|chap|ch|episode|ep)\\.?\\s*#?\\s*(\\d+(?:\\.\\d+)?)");
    private static final Pattern ANY = Pattern.compile("\\d+(?:\\.\\d+)?");

    /** Returns the number as text, or "" when the label has none. */
    public static String clean(String label) {
        if (label == null) return "";
        String rest = OTHER.matcher(label).replaceAll(" ");
        Matcher marked = MARKED.matcher(rest);
        if (marked.find()) return marked.group(1);
        Matcher any = ANY.matcher(rest);
        return any.find() ? any.group() : "";
    }
}
