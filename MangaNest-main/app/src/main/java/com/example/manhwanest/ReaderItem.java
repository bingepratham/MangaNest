package com.example.manhwanest;

/** One row of the reader: either an image page or a "chapter finished / continue" card. */
public class ReaderItem {

    public static final int PAGE = 0;
    public static final int TRANSITION = 1;

    public final int type;
    public final int chapterIndex;   // index in the chapter list (for a transition: the chapter that just ended)
    public final int page;           // 0-based page inside its chapter (pages only)
    public final String url;         // image url (pages only)
    public final String finishedTitle; // "Chapter 341 finished" (transitions only)
    public final String nextTitle;     // "Continue : Chapter 342", or null on the last chapter

    private ReaderItem(int type, int chapterIndex, int page, String url, String finishedTitle, String nextTitle) {
        this.type = type;
        this.chapterIndex = chapterIndex;
        this.page = page;
        this.url = url;
        this.finishedTitle = finishedTitle;
        this.nextTitle = nextTitle;
    }

    public static ReaderItem page(int chapterIndex, int page, String url) {
        return new ReaderItem(PAGE, chapterIndex, page, url, null, null);
    }

    public static ReaderItem transition(int chapterIndex, String finishedTitle, String nextTitle) {
        return new ReaderItem(TRANSITION, chapterIndex, -1, null, finishedTitle, nextTitle);
    }
}
