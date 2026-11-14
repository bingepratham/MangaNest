package com.example.manhwanest;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.example.manhwanest.scrapers.Episode;
import com.example.manhwanest.scrapers.ParserEntry;
import com.example.manhwanest.scrapers.ScraperBridge;
import com.example.manhwanest.scrapers.ScraperCallback;
import com.example.manhwanest.scrapers.ShowResponse;
import com.example.manhwanest.scrapers.VideoServer;
import com.example.manhwanest.scrapers.BaseAnimeParser;
import com.example.manhwanest.scrapers.anime.AnimeSources;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Anime-specific controller for the existing DetailActivity Read section.
 * Reuses the Manga source selector, Continue card and chapter-row presentation.
 */
public final class AnimeEpisodeController {
    private static final String PREFS = "settings";
    private static final String PREF_SOURCE = "default_anime_source";

    private final Activity activity;
    private final LinearLayout episodesList;
    private final TextView sourceName;
    private final TextView selectedText;
    private final TextView episodesHeader;
    private final TextView continueText;
    private final View continueButton;
    private final ProgressBar loader;
    private final View loaderOverlay;
    private final View sourceSettingsButton;

    private final AnimeSources registry = new AnimeSources();
    private final List<ParserEntry<BaseAnimeParser>> entries = new ArrayList<>();

    private String selectedSource;
    private String searchTitle = "";
    private BaseAnimeParser parser;
    private ShowResponse selectedShow;
    private List<Episode> episodes = new ArrayList<>();
    private boolean loading = false;
    private boolean loaded = false;
    private int currentProgress = 0;

    public AnimeEpisodeController(
            Activity activity,
            LinearLayout episodesList,
            TextView sourceName,
            TextView selectedText,
            TextView episodesHeader,
            TextView continueText,
            View continueButton,
            ProgressBar loader,
            View loaderOverlay,
            View wrongTitleLink,
            View sourceSettingsButton
    ) {
        this.activity = activity;
        this.episodesList = episodesList;
        this.sourceName = sourceName;
        this.selectedText = selectedText;
        this.episodesHeader = episodesHeader;
        this.continueText = continueText;
        this.continueButton = continueButton;
        this.loader = loader;
        this.loaderOverlay = loaderOverlay;
        this.sourceSettingsButton = sourceSettingsButton;

        entries.addAll(registry.getSources());
        selectedSource = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
                .getString(PREF_SOURCE, "Anizone");
        if (findEntry(selectedSource) == null && !entries.isEmpty()) {
            selectedSource = entries.get(0).getDisplayName();
        }
        sourceName.setText(selectedSource);
        episodesHeader.setText("Episodes");
    }

    public void setTitle(String title) {
        if (title != null && !title.trim().isEmpty() && !title.equals(searchTitle)) {
            searchTitle = title.trim();
            loaded = false;
            selectedShow = null;
            episodes.clear();
            episodesList.removeAllViews();
        }
    }

    public void load() {
        if (loading || loaded || searchTitle.trim().isEmpty()) return;
        parser = parserForSelectedSource();
        if (parser == null) {
            showMessage("No anime sources are available.");
            return;
        }

        loading = true;
        showLoading(true);
        selectedText.setText("Searching " + selectedSource + " for " + searchTitle + "…");
        episodesList.removeAllViews();

        ScraperBridge.search(parser, searchTitle, new ScraperCallback<List<ShowResponse>>() {
            @Override public void onSuccess(List<ShowResponse> results) {
                loading = false;
                if (results == null || results.isEmpty()) {
                    showLoading(false);
                    loaded = true;
                    showMessage("No matching anime found on " + selectedSource + ". Try Wrong Title?");
                    return;
                }
                selectedShow = bestMatch(results, searchTitle);
                selectedText.setText("Matched: " + selectedShow.getName());
                loadEpisodes();
            }

            @Override public void onError(Throwable error) {
                loading = false;
                showLoading(false);
                loaded = true;
                showMessage("Search failed: " + safeMessage(error));
            }
        });
    }

    private void loadEpisodes() {
        if (selectedShow == null || parser == null) {
            showLoading(false);
            return;
        }
        ScraperBridge.loadEpisodes(parser, selectedShow.getLink(), selectedShow.getExtra(),
                new ScraperCallback<List<Episode>>() {
                    @Override public void onSuccess(List<Episode> result) {
                        showLoading(false);
                        loaded = true;
                        episodes = result == null ? new ArrayList<>() : new ArrayList<>(result);
                        Collections.sort(episodes, Comparator.comparingDouble(
                                episode -> parseEpisodeNumber(episode.getNumber())));
                        renderEpisodes();
                    }

                    @Override public void onError(Throwable error) {
                        showLoading(false);
                        loaded = true;
                        showMessage("Couldn't load episodes: " + safeMessage(error));
                    }
                });
    }

    private void renderEpisodes() {
        episodesList.removeAllViews();
        episodesHeader.setText("Episodes (" + episodes.size() + ")");
        if (episodes.isEmpty()) {
            addMessageRow("No episodes returned by " + selectedSource + ".");
            updateProgress(currentProgress);
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(activity);
        for (Episode episode : episodes) {
            View row = inflater.inflate(R.layout.item_chapter_row, episodesList, false);
            TextView title = row.findViewById(R.id.chapterRowTitle);
            TextView sub = row.findViewById(R.id.chapterRowSub);
            ImageView icon = row.findViewById(R.id.chapterRowEye);
            String number = episode.getNumber() == null ? "?" : episode.getNumber();
            String episodeTitle = episode.getTitle();
            title.setText("Episode " + number + (episodeTitle == null || episodeTitle.trim().isEmpty()
                    ? "" : " · " + episodeTitle));
            sub.setText(episode.isFiller() ? "Filler · Tap to choose server" : "Tap to choose server");
            icon.setImageResource(R.drawable.ic_play);
            row.setOnClickListener(v -> loadServers(episode));
            episodesList.addView(row);
        }
        updateProgress(currentProgress);
    }

    private void loadServers(Episode episode) {
        if (parser == null) return;
        showLoading(true);
        ScraperBridge.loadVideoServers(parser, episode.getLink(), episode.getExtra(),
                new ScraperCallback<List<VideoServer>>() {
                    @Override public void onSuccess(List<VideoServer> servers) {
                        showLoading(false);
                        if (servers == null || servers.isEmpty()) {
                            Toast.makeText(activity, "No servers found for this episode.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        String[] labels = new String[servers.size()];
                        for (int i = 0; i < servers.size(); i++) labels[i] = servers.get(i).getName();
                        new AlertDialog.Builder(activity)
                                .setTitle("Episode " + episode.getNumber() + " · Select server")
                                .setItems(labels, (dialog, which) -> {
                                    VideoServer chosen = servers.get(which);
                                    new AlertDialog.Builder(activity)
                                            .setTitle(chosen.getName())
                                            .setMessage("Server selected. Video playback will be connected in the next phase.")
                                            .setPositiveButton("OK", null)
                                            .show();
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }

                    @Override public void onError(Throwable error) {
                        showLoading(false);
                        Toast.makeText(activity, "Server lookup failed: " + safeMessage(error),
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    public void continueWatching(int progress) {
        if (episodes.isEmpty()) {
            if (!loaded) load();
            else Toast.makeText(activity, "No episodes are available yet.", Toast.LENGTH_SHORT).show();
            return;
        }
        Episode next = episodes.get(episodes.size() - 1);
        for (Episode episode : episodes) {
            if (parseEpisodeNumber(episode.getNumber()) > progress) {
                next = episode;
                break;
            }
        }
        loadServers(next);
    }

    public void updateProgress(int progress) {
        currentProgress = Math.max(0, progress);
        if (continueText == null) return;
        if (episodes.isEmpty()) {
            continueText.setText(progress > 0 ? "Continue Watching · Episode " + (progress + 1) : "Start Watching");
            return;
        }
        Episode next = episodes.get(episodes.size() - 1);
        for (Episode episode : episodes) {
            if (parseEpisodeNumber(episode.getNumber()) > progress) {
                next = episode;
                break;
            }
        }
        continueText.setText((progress <= 0 ? "Start Watching" : "Continue Watching")
                + " · Episode " + next.getNumber());
    }

    public void showSourceDialog() {
        String[] names = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) names[i] = entries.get(i).getDisplayName();
        new AlertDialog.Builder(activity)
                .setTitle("Select anime source")
                .setItems(names, (dialog, which) -> {
                    selectedSource = names[which];
                    sourceName.setText(selectedSource);
                    parser = null;
                    selectedShow = null;
                    episodes.clear();
                    loaded = false;
                    episodesList.removeAllViews();
                    selectedText.setText("Selected source: " + selectedSource);
                    load();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    public void confirmDefaultSource() {
        new AlertDialog.Builder(activity)
                .setTitle("Default anime source")
                .setMessage("Use " + selectedSource + " as your default anime source?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Yes", (dialog, which) -> {
                    activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit()
                            .putString(PREF_SOURCE, selectedSource).apply();
                    Toast.makeText(activity, selectedSource + " is now your default anime source.",
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    public void showSearchTitleDialog(String currentTitle) {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(currentTitle == null ? searchTitle : currentTitle);
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(activity)
                .setTitle("Search anime source by title")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Reset", (dialog, which) -> {
                    setTitle(currentTitle);
                    loaded = false;
                    load();
                })
                .setPositiveButton("Search", (dialog, which) -> {
                    String query = input.getText().toString().trim();
                    if (!query.isEmpty()) {
                        setTitle(query);
                        load();
                    }
                })
                .show();
    }

    private BaseAnimeParser parserForSelectedSource() {
        ParserEntry<BaseAnimeParser> entry = findEntry(selectedSource);
        return entry == null ? null : entry.getParser();
    }

    private ParserEntry<BaseAnimeParser> findEntry(String name) {
        for (ParserEntry<BaseAnimeParser> entry : entries) {
            if (entry.getDisplayName().equals(name)) return entry;
        }
        return null;
    }

    private ShowResponse bestMatch(List<ShowResponse> results, String query) {
        String q = normalize(query);
        ShowResponse best = results.get(0);
        int bestScore = -1;
        for (ShowResponse item : results) {
            String title = normalize(item.getName());
            int score = title.equals(q) ? 100 : title.contains(q) || q.contains(title) ? 60 : tokenScore(q, title);
            if (score > bestScore) {
                bestScore = score;
                best = item;
            }
        }
        return best;
    }

    private int tokenScore(String a, String b) {
        int score = 0;
        for (String token : a.split(" ")) if (token.length() > 1 && b.contains(token)) score++;
        return score;
    }

    private String normalize(String value) {
        return value == null ? "" : value.toLowerCase().replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private double parseEpisodeNumber(String value) {
        if (value == null) return Double.MAX_VALUE;
        try {
            String clean = value.replaceAll("[^0-9.]", "");
            return clean.isEmpty() ? Double.MAX_VALUE : Double.parseDouble(clean);
        } catch (Exception ignored) {
            return Double.MAX_VALUE;
        }
    }

    private void addMessageRow(String message) {
        TextView text = new TextView(activity);
        text.setText(message);
        text.setTextColor(activity.getResources().getColor(R.color.text_secondary));
        text.setPadding(0, 20, 0, 20);
        episodesList.addView(text);
    }

    private void showMessage(String message) {
        selectedText.setText(message);
        episodesHeader.setText("Episodes");
        episodesList.removeAllViews();
        addMessageRow(message);
    }

    private void showLoading(boolean show) {
        loaderOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        loader.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private String safeMessage(Throwable error) {
        return error == null || error.getMessage() == null ? "unknown error" : error.getMessage();
    }
}
