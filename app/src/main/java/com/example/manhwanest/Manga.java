package com.example.manhwanest;

import java.util.ArrayList;
import java.util.List;

public class Manga {

    int id;
    String title;
    String imageUrl;
    String description;

    // V2 additions (all optional, so the old 4-arg constructor keeps working)
    String bannerUrl = "";
    String subtitle = "";
    String type = "MANGA";          // "MANGA" or "ANIME"
    int score = 0;                  // AniList averageScore (0-100)
    List<String> genres = new ArrayList<>();

    int progress = -1;              // user's progress, -1 = not a list entry
    int total = 0;                  // total chapters / episodes, 0 = unknown
    String typeLabel = "";          // Manhwa / Manga / Manhua / Anime
    String metaLine = "";           // "Manhwa · ★ 8.7 · Ch. 200 · Completed"

    public Manga(int id, String title, String imageUrl, String description) {
        this.id = id;
        this.title = title;
        this.imageUrl = imageUrl;
        this.description = description;
    }

    public int getId() { return id; }
    public String getTitle() { return title; }
    public String getImageUrl() { return imageUrl; }
    public String getDescription() { return description; }
    public String getBannerUrl() { return bannerUrl; }
    public String getSubtitle() { return subtitle; }
    public String getType() { return type; }
    public int getScore() { return score; }
    public List<String> getGenres() { return genres; }
    public int getProgress() { return progress; }
    public int getTotal() { return total; }
    public String getTypeLabel() { return typeLabel; }
    public String getMetaLine() { return metaLine; }

    public Manga setBannerUrl(String v) { this.bannerUrl = v; return this; }
    public Manga setSubtitle(String v) { this.subtitle = v; return this; }
    public Manga setType(String v) { this.type = v; return this; }
    public Manga setScore(int v) { this.score = v; return this; }
    public Manga setGenres(List<String> v) { this.genres = v; return this; }
    public Manga setProgress(int v) { this.progress = v; return this; }
    public Manga setTotal(int v) { this.total = v; return this; }
    public Manga setTypeLabel(String v) { this.typeLabel = v; return this; }
    public Manga setMetaLine(String v) { this.metaLine = v; return this; }
}
