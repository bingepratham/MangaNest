package com.example.manhwanest.sources;

import java.util.List;

public interface Source {

    interface ChapterCallback {
        void onSuccess(List<Chapter> chapters);
        void onError(String error);
    }

    // 🔥 NEW: Callback for fetching images
    interface ImageCallback {
        void onSuccess(List<String> images);
        void onError(String error);
    }

    interface DownloadImagesCallback {
        void onSuccess(List<com.example.manhwanest.download.DownloadPage> images);
        void onError(String error);
    }

    /** Optional richer image result used by downloaders that must preserve scraper headers. */
    default void getImagesForDownload(String chapterUrl, DownloadImagesCallback callback) {
        getImages(chapterUrl, new ImageCallback() {
            @Override public void onSuccess(List<String> images) {
                java.util.Map<String, String> headers = new java.util.HashMap<>();
                try {
                    java.net.URI chapterUri = java.net.URI.create(chapterUrl);
                    if (chapterUri.getScheme() != null && chapterUri.getHost() != null) {
                        headers.put("Referer", chapterUri.getScheme() + "://" + chapterUri.getHost() + "/");
                    }
                } catch (Exception ignored) { }
                java.util.List<com.example.manhwanest.download.DownloadPage> pages = new java.util.ArrayList<>();
                for (String image : images) pages.add(new com.example.manhwanest.download.DownloadPage(image, headers));
                callback.onSuccess(pages);
            }
            @Override public void onError(String error) { callback.onError(error); }
        });
    }

    void getChapters(String title, ChapterCallback callback);

    // 🔥 NEW: Method signature for fetching images
    void getImages(String chapterUrl, ImageCallback callback);
}