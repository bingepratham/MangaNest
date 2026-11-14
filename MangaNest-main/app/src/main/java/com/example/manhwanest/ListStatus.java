package com.example.manhwanest;

/** Maps the list editor's words to AniList's status enum. */
public final class ListStatus {

    private ListStatus() {}

    public static String toApi(String ui) {
        switch (ui) {
            case "Reading":
            case "Watching": return "CURRENT";
            case "Completed": return "COMPLETED";
            case "Dropped": return "DROPPED";
            case "Paused": return "PAUSED";
            case "Re-reading":
            case "Re-watching": return "REPEATING";
            default: return "PLANNING";
        }
    }

    public static String toUi(String api, boolean anime) {
        switch (api) {
            case "CURRENT": return anime ? "Watching" : "Reading";
            case "COMPLETED": return "Completed";
            case "DROPPED": return "Dropped";
            case "PAUSED": return "Paused";
            case "REPEATING": return anime ? "Re-watching" : "Re-reading";
            default: return "Planning";
        }
    }
}
