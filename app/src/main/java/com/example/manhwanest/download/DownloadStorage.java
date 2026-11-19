package com.example.manhwanest.download;

import android.content.Context;
import android.os.Environment;

import com.example.manhwanest.sources.Chapter;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Reads only completed downloads (metadata + all expected page files). */
public final class DownloadStorage {
    public static final String TYPE_MANGA = "Manga";
    public static final String TYPE_ANIME = "Anime";
    private static final String META = ".manganest_download.json";
    private DownloadStorage() {}

    public static File root(Context context, String type) {
        File external = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        return new File(new File(external, "MangaNest"), type);
    }

    public static List<Chapter> chaptersForTitle(Context context, String title) {
        List<Chapter> result = new ArrayList<>();
        File titleDir = new File(root(context, TYPE_MANGA), safe(title));
        File[] dirs = titleDir.listFiles(File::isDirectory);
        if (dirs == null) return result;
        for (File dir : dirs) {
            JSONObject meta = readValidMetadata(dir);
            if (meta == null) continue;
            String number = meta.optString("chapter", dir.getName().replaceFirst("(?i)^chapter\\s*", ""));
            result.add(new Chapter(dir.getAbsolutePath(), number));
        }
        Collections.sort(result, (a,b) -> Float.compare(number(a.getNumber()), number(b.getNumber())));
        return result;
    }

    public static List<DownloadItem> list(Context context, String type) {
        List<DownloadItem> result = new ArrayList<>();
        File root = root(context, type);
        File[] titles = root.listFiles(File::isDirectory);
        if (titles == null) return result;
        for (File title : titles) {
            File[] chapters = title.listFiles(File::isDirectory);
            if (chapters == null) continue;
            for (File chapter : chapters) {
                JSONObject meta = readValidMetadata(chapter);
                if (meta == null) continue;
                String titleName = meta.optString("title", title.getName());
                String chapterName = meta.optString("chapter", chapter.getName());
                result.add(new DownloadItem(type, titleName, chapterName, chapter));
            }
        }
        result.sort(Comparator.comparing((DownloadItem i) -> i.title.toLowerCase())
                .thenComparing(i -> i.chapter.toLowerCase()));
        return result;
    }

    public static boolean isComplete(File directory) { return readValidMetadata(directory) != null; }

    public static boolean delete(DownloadItem item) { return deleteRecursively(item.directory); }

    public static int deleteAll(Context context, String type) {
        int count = 0;
        for (DownloadItem item : list(context, type)) if (delete(item)) count++;
        return count;
    }

    private static JSONObject readValidMetadata(File dir) {
        try {
            File metaFile = new File(dir, META);
            if (!metaFile.isFile()) return null;
            JSONObject meta = new JSONObject(readText(metaFile));
            int expected = meta.optInt("pageCount", 0);
            File[] pages = dir.listFiles((d, name) -> name.matches("page_\\d{4}\\.jpg"));
            return expected > 0 && pages != null && pages.length == expected ? meta : null;
        } catch (Exception ignored) { return null; }
    }
    private static String readText(File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        try { java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(); byte[] b = new byte[4096]; int n; while ((n=in.read(b))>0) out.write(b,0,n); return out.toString("UTF-8"); }
        finally { in.close(); }
    }
    private static boolean deleteRecursively(File f) {
        if (f.isDirectory()) { File[] children=f.listFiles(); if (children!=null) for(File c:children) if(!deleteRecursively(c)) return false; }
        return !f.exists() || f.delete();
    }
    private static String safe(String s) { String value=s.replaceAll("[\\\\/:*?\"<>|]", "_").trim(); return value.length()>100?value.substring(0,100):value; }
    private static float number(String s) { try { java.util.regex.Matcher m=java.util.regex.Pattern.compile("-?\\d+(?:\\.\\d+)?").matcher(s); return m.find()?Float.parseFloat(m.group()):Float.MAX_VALUE; } catch(Exception e){return Float.MAX_VALUE;} }

    public static final class DownloadItem {
        public final String type, title, chapter;
        public final File directory;
        public DownloadItem(String type, String title, String chapter, File directory) { this.type=type; this.title=title; this.chapter=chapter; this.directory=directory; }
        public String label() { return title + "  •  " + (type.equals(TYPE_MANGA) ? "Chapter " : "Episode ") + chapter; }
    }
}
