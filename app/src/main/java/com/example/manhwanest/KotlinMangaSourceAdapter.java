package com.example.manhwanest;

import android.content.Context;

import com.example.manhwanest.scrapers.BaseMangaParser;
import com.example.manhwanest.scrapers.MangaChapter;
import com.example.manhwanest.scrapers.MangaImage;
import com.example.manhwanest.scrapers.ParserEntry;
import com.example.manhwanest.scrapers.ParserNetwork;
import com.example.manhwanest.scrapers.ScraperBridge;
import com.example.manhwanest.scrapers.ScraperCallback;
import com.example.manhwanest.scrapers.ShowResponse;
import com.example.manhwanest.scrapers.manga.MangaSources;
import com.example.manhwanest.sources.Chapter;
import com.example.manhwanest.sources.Source;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Bridges Kotlin migrated manga parsers into the existing Java Source contract. */
public final class KotlinMangaSourceAdapter implements Source {
    private final Context context;
    private final String sourceName;
    private final BaseMangaParser parser;
    private boolean exactOnly;

    /** For automatic fallback: accept a result only when its title matches exactly. */
    public KotlinMangaSourceAdapter requireExactTitle() {
        exactOnly = true;
        return this;
    }

    public KotlinMangaSourceAdapter(Context context, String sourceName) {
        this.context = context.getApplicationContext();
        this.sourceName = sourceName;
        ParserNetwork.INSTANCE.initialize(this.context);
        this.parser = findParser(sourceName);
    }

    private BaseMangaParser findParser(String name) {
        List<ParserEntry<BaseMangaParser>> entries = new MangaSources().getSources();
        for (ParserEntry<BaseMangaParser> entry : entries) {
            if (entry.getDisplayName().equals(name)) return entry.getParser();
        }
        throw new IllegalArgumentException("Unknown migrated manga source: " + name);
    }

    @Override
    public void getChapters(String title, ChapterCallback callback) {
        ScraperBridge.search(parser, title, new ScraperCallback<List<ShowResponse>>() {
            @Override public void onSuccess(List<ShowResponse> results) {
                if (results == null || results.isEmpty()) {
                    callback.onError("No manga found on " + sourceName + ".");
                    return;
                }
                ShowResponse match = bestMatch(results, title);
                if (exactOnly && (normalize(title).isEmpty()
                        || !normalize(match.getName()).equals(normalize(title)))) {
                    callback.onError("No exact match on " + sourceName + ".");
                    return;
                }
                ScraperBridge.loadChapters(parser, match.getLink(), match.getExtra(),
                        new ScraperCallback<List<MangaChapter>>() {
                            @Override public void onSuccess(List<MangaChapter> migrated) {
                                List<Chapter> chapters = new ArrayList<>();
                                if (migrated != null) {
                                    for (MangaChapter chapter : migrated) {
                                        chapters.add(new Chapter(chapter.getLink(), chapter.getNumber()));
                                    }
                                }
                                if (chapters.isEmpty()) callback.onError("No chapters found on " + sourceName + ".");
                                else callback.onSuccess(chapters);
                            }
                            @Override public void onError(Throwable error) {
                                callback.onError(message(error));
                            }
                        });
            }
            @Override public void onError(Throwable error) {
                callback.onError(message(error));
            }
        });
    }

    @Override
    public void getImages(String chapterUrl, ImageCallback callback) {
        ScraperBridge.loadImages(parser, chapterUrl, new ScraperCallback<List<MangaImage>>() {
            @Override public void onSuccess(List<MangaImage> images) {
                List<String> urls = new ArrayList<>();
                if (images != null) {
                    for (MangaImage image : images) {
                        if (image != null && image.getUrl() != null
                                && image.getUrl().getUrl() != null
                                && !image.getUrl().getUrl().trim().isEmpty()) {
                            urls.add(image.getUrl().getUrl());
                        }
                    }
                }
                if (urls.isEmpty()) callback.onError("No pages found on " + sourceName + ".");
                else callback.onSuccess(urls);
            }
            @Override public void onError(Throwable error) {
                callback.onError(message(error));
            }
        });
    }

    @Override
    public void getImagesForDownload(String chapterUrl, DownloadImagesCallback callback) {
        ScraperBridge.loadImages(parser, chapterUrl, new ScraperCallback<List<MangaImage>>() {
            @Override public void onSuccess(List<MangaImage> images) {
                List<com.example.manhwanest.download.DownloadPage> pages = new ArrayList<>();
                if (images != null) {
                    for (MangaImage image : images) {
                        if (image == null || image.getUrl() == null) continue;
                        String url = image.getUrl().getUrl();
                        if (url != null && !url.trim().isEmpty()) {
                            pages.add(new com.example.manhwanest.download.DownloadPage(
                                    url, image.getUrl().getHeaders()));
                        }
                    }
                }
                if (pages.isEmpty()) callback.onError("No pages found on " + sourceName + ".");
                else callback.onSuccess(pages);
            }
            @Override public void onError(Throwable error) { callback.onError(message(error)); }
        });
    }

    private ShowResponse bestMatch(List<ShowResponse> results, String query) {
        String q = normalize(query);
        ShowResponse best = results.get(0);
        int bestScore = -1;
        for (ShowResponse result : results) {
            String title = normalize(result.getName());
            int score = title.equals(q) ? 100 : title.contains(q) || q.contains(title) ? 60 : tokenScore(q, title);
            if (score > bestScore) {
                best = result;
                bestScore = score;
            }
        }
        return best;
    }

    private int tokenScore(String query, String title) {
        int score = 0;
        for (String token : query.split(" ")) if (token.length() > 1 && title.contains(token)) score++;
        return score;
    }

    private String normalize(String text) {
        return text == null ? "" : text.toLowerCase().replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private String message(Throwable error) {
        return sourceName + " error: " + (error == null || error.getMessage() == null
                ? "unknown error" : error.getMessage());
    }
}
