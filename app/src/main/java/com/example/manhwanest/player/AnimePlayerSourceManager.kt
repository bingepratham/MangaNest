package com.example.manhwanest.player

import com.example.manhwanest.scrapers.BaseAnimeParser
import com.example.manhwanest.scrapers.Episode
import com.example.manhwanest.scrapers.ParserEntry
import com.example.manhwanest.scrapers.ScraperCallback
import com.example.manhwanest.scrapers.ShowResponse
import com.example.manhwanest.scrapers.Subtitle
import com.example.manhwanest.scrapers.Video
import com.example.manhwanest.scrapers.VideoContainer
import com.example.manhwanest.scrapers.VideoServer
import com.example.manhwanest.scrapers.anime.AnimeSources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Result returned to the player UI after changing provider or streaming server. */
data class PlayerSourceResolution(
    val sourceName: String,
    val show: ShowResponse,
    val episode: Episode,
    val server: VideoServer,
    val video: Video,
    val subtitles: List<Subtitle>,
    val container: VideoContainer
)

/** The episodes directly before and after the current one in the current source (null at the ends). */
data class EpisodeNeighbors(val previous: Episode?, val next: Episode?)

/** Every episode in the current source, ascending, and the index of the one now playing (-1 if unknown). */
data class EpisodeList(val episodes: List<Episode>, val currentIndex: Int)

/** Resolves equivalent episodes and servers without coupling scraper code to player UI. */
class AnimePlayerSourceManager(
    initialSourceName: String,
    initialShow: ShowResponse,
    initialEpisode: Episode,
    initialServer: VideoServer,
    initialVideo: Video,
    aniListTitleCandidates: List<String> = emptyList()
) {
    private val entries: List<ParserEntry<BaseAnimeParser>> = AnimeSources().sources
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var sourceEntry: ParserEntry<BaseAnimeParser> = findEntry(initialSourceName)
        ?: entries.firstOrNull()
        ?: error("No anime sources are registered")
    private var show: ShowResponse = initialShow
    private var episode: Episode = initialEpisode
    private var server: VideoServer = initialServer
    private var preferredQuality: Int? = initialVideo.quality
    private val canonicalTitles: List<String> = buildList {
        // Prefer AniList's canonical aliases first; provider-specific titles remain fallbacks.
        addAll(aniListTitleCandidates)
        add(initialShow.name)
        addAll(initialShow.otherNames)
    }.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { normalize(it) }

    val currentSourceName: String get() = sourceEntry.displayName
    val currentServerName: String get() = server.name
    val currentShowLink: String get() = show.link
    fun sourceNames(): List<String> = entries.map { it.displayName }

    fun loadServers(callback: ScraperCallback<List<VideoServer>>) {
        launchResult(callback) {
            sourceEntry.parser.loadVideoServers(episode.link, episode.extra).filterNot { it.isHiddenServer() }
        }
    }

    /** Resolve the next numerically ordered episode using the current source and preferred server. */
    fun loadNextEpisode(callback: ScraperCallback<PlayerSourceResolution>) {
        launchResult(callback) {
            val currentNumber = episodeNumberValue(episode.number)
                ?: throw IllegalStateException("The current episode number is not available")
            val allEpisodes = sourceEntry.parser.loadEpisodes(show.link, show.extra)
            val nextEpisode = allEpisodes.mapNotNull { candidate ->
                episodeNumberValue(candidate.number)?.let { it to candidate }
            }.filter { it.first > currentNumber + 0.0001 }
                .minByOrNull { it.first }?.second
                ?: throw IllegalStateException("There are no more episodes available")

            val servers = sourceEntry.parser.loadVideoServers(nextEpisode.link, nextEpisode.extra)
                .filterNot { it.isHiddenServer() }
            if (servers.isEmpty()) throw IllegalStateException("No supported streaming servers found for the next episode")
            val nextServer = servers.firstOrNull { it.name.equals(server.name, ignoreCase = true) }
                ?: servers.first()
            resolve(sourceEntry, show, nextEpisode, nextServer)
        }
    }

    private var episodeCache: Pair<String, List<Episode>>? = null

    private suspend fun episodesOf(entry: ParserEntry<BaseAnimeParser>, target: ShowResponse): List<Episode> {
        val key = entry.displayName + "|" + target.link
        episodeCache?.let { if (it.first == key) return it.second }
        val loaded = entry.parser.loadEpisodes(target.link, target.extra)
        episodeCache = key to loaded
        return loaded
    }

    private fun neighborsOf(all: List<Episode>, currentNumber: Double): Pair<Episode?, Episode?> {
        val numbered = all.mapNotNull { candidate ->
            episodeNumberValue(candidate.number)?.let { it to candidate }
        }
        val previous = numbered.filter { it.first < currentNumber - 0.0001 }.maxByOrNull { it.first }?.second
        val next = numbered.filter { it.first > currentNumber + 0.0001 }.minByOrNull { it.first }?.second
        return previous to next
    }

    /** Which episodes exist before/after the current one, used to enable the Previous/Next buttons. */
    fun loadEpisodeNeighbors(callback: ScraperCallback<EpisodeNeighbors>) {
        launchResult(callback) {
            val currentNumber = episodeNumberValue(episode.number)
                ?: return@launchResult EpisodeNeighbors(null, null)
            val (previous, next) = neighborsOf(episodesOf(sourceEntry, show), currentNumber)
            EpisodeNeighbors(previous, next)
        }
    }

    /** Resolve the previous (delta < 0) or next (delta > 0) episode with the current source/server. */
    fun loadAdjacentEpisode(delta: Int, callback: ScraperCallback<PlayerSourceResolution>) {
        launchResult(callback) {
            val currentNumber = episodeNumberValue(episode.number)
                ?: throw IllegalStateException("The current episode number is not available")
            val (previous, next) = neighborsOf(episodesOf(sourceEntry, show), currentNumber)
            val target = (if (delta < 0) previous else next)
                ?: throw IllegalStateException(
                    if (delta < 0) "This is the first episode" else "There are no more episodes available")
            resolveOnCurrentSource(target)
        }
    }

    /** Every episode of the current show in this source, for the episode panel. */
    fun loadEpisodeList(callback: ScraperCallback<EpisodeList>) {
        launchResult(callback) {
            val sorted = episodesOf(sourceEntry, show)
                .sortedBy { episodeNumberValue(it.number) ?: Double.MAX_VALUE }
            val current = episodeNumberValue(episode.number)
            EpisodeList(sorted, sorted.indexOfFirst { episodeNumberValue(it.number) == current })
        }
    }

    /** Jump to a specific episode of the current show, keeping the current source and server. */
    fun loadEpisode(target: Episode, callback: ScraperCallback<PlayerSourceResolution>) {
        launchResult(callback) { resolveOnCurrentSource(target) }
    }

    private suspend fun resolveOnCurrentSource(target: Episode): PlayerSourceResolution {
        val servers = sourceEntry.parser.loadVideoServers(target.link, target.extra)
            .filterNot { it.isHiddenServer() }
        if (servers.isEmpty()) throw IllegalStateException("No supported streaming servers found for that episode")
        val chosen = servers.firstOrNull { it.name.equals(server.name, ignoreCase = true) }
            ?: servers.first()
        return resolve(sourceEntry, show, target, chosen)
    }

    fun switchServer(serverName: String, callback: ScraperCallback<PlayerSourceResolution>) {
        launchResult(callback) {
            val selected = sourceEntry.parser.loadVideoServers(episode.link, episode.extra)
                .filterNot { it.isHiddenServer() }
                .firstOrNull { it.name.equals(serverName, ignoreCase = true) }
                ?: throw IllegalStateException("Server '$serverName' is no longer available")
            resolve(sourceEntry, show, episode, selected)
        }
    }

    fun switchSource(sourceName: String, preferredServerName: String?, callback: ScraperCallback<PlayerSourceResolution>) {
        launchResult(callback) {
            val targetEntry = findEntry(sourceName)
                ?: throw IllegalArgumentException("Unknown anime source: $sourceName")

            // Re-run the same multi-title strategy used during initial discovery.
            // Include AniList aliases plus the current provider's own primary/alternate titles.
            val titlePool = (canonicalTitles + listOf(show.name) + show.otherNames)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { normalize(it) }
            val queries = buildSearchQueries(titlePool)
            val collected = linkedMapOf<String, ShowResponse>()
            for (query in queries) {
                val found = try {
                    targetEntry.parser.search(query)
                } catch (_: Throwable) {
                    emptyList()
                }
                for (candidate in found) {
                    if (candidate.link.isNotBlank()) collected.putIfAbsent(candidate.link, candidate)
                }
            }
            if (collected.isEmpty()) {
                throw IllegalStateException("No matching anime found on $sourceName using alternate titles")
            }

            val ranked = collected.values.map { candidate ->
                candidate to scoreCandidate(candidate, titlePool)
            }.sortedByDescending { it.second }
            val best = ranked.first()
            val secondScore = ranked.getOrNull(1)?.second ?: -1
            if (best.second < 68 || (secondScore >= 0 && best.second - secondScore < 4 && best.second < 90)) {
                throw IllegalStateException(
                    "Couldn't confidently match '${show.name}' on $sourceName (best match ${best.second}%). Try correcting the title on the anime details page."
                )
            }

            val targetShow = best.first
            val targetEpisodes = targetEntry.parser.loadEpisodes(targetShow.link, targetShow.extra)
            val targetEpisode = findEpisode(targetEpisodes, episode.number)
                ?: throw IllegalStateException("Episode ${episode.number} is unavailable on $sourceName")
            val servers = targetEntry.parser.loadVideoServers(targetEpisode.link, targetEpisode.extra)
                .filterNot { it.isHiddenServer() }
            if (servers.isEmpty()) throw IllegalStateException("No supported streaming servers found on $sourceName")
            val targetServer = servers.firstOrNull {
                !preferredServerName.isNullOrBlank() && it.name.equals(preferredServerName, ignoreCase = true)
            } ?: servers.first()
            resolve(targetEntry, targetShow, targetEpisode, targetServer)
        }
    }

    private fun buildSearchQueries(titles: List<String>): List<String> {
        val queries = linkedSetOf<String>()
        titles.forEach { title ->
            queries += title
            val base = stripSeasonMarkers(title)
            if (base.isNotBlank() && !base.equals(title, ignoreCase = true)) queries += base
        }
        return queries.filter { it.isNotBlank() }.take(8)
    }

    private fun scoreCandidate(candidate: ShowResponse, targets: List<String>): Int {
        val candidateTitles = (listOf(candidate.name) + candidate.otherNames)
            .filter { it.isNotBlank() }
        var score = 0
        for (target in targets) {
            for (candidateTitle in candidateTitles) {
                score = maxOf(score, titleSimilarity(target, candidateTitle))
            }
        }
        return applySeasonPenalty(score, targets, candidateTitles)
    }

    private fun titleSimilarity(first: String, second: String): Int {
        val a = normalize(first)
        val b = normalize(second)
        if (a.isBlank() || b.isBlank()) return 0
        if (a == b) return 100
        val sortedA = a.split(" ").filter { it.isNotBlank() }.sorted().joinToString(" ")
        val sortedB = b.split(" ").filter { it.isNotBlank() }.sorted().joinToString(" ")
        val ratio = levenshteinRatio(sortedA, sortedB)
        val left = a.split(" ").filter { it.isNotBlank() }.toSet()
        val right = b.split(" ").filter { it.isNotBlank() }.toSet()
        val common = left.intersect(right).size
        val precision = common.toDouble() / right.size.coerceAtLeast(1)
        val recall = common.toDouble() / left.size.coerceAtLeast(1)
        val tokenScore = if (precision + recall == 0.0) 0 else
            (2.0 * precision * recall / (precision + recall) * 100).toInt()
        val contains = if (a.contains(b) || b.contains(a)) 82 else 0
        return maxOf(contains, ratio, tokenScore)
    }

    private fun levenshteinRatio(a: String, b: String): Int {
        if (a.isEmpty() && b.isEmpty()) return 100
        if (a.isEmpty() || b.isEmpty()) return 0
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return ((1.0 - previous[b.length].toDouble() / maxOf(a.length, b.length)) * 100).toInt()
    }

    private fun applySeasonPenalty(score: Int, targets: List<String>, candidates: List<String>): Int {
        val targetSeasons = targets.mapNotNull(::detectSeason).toSet()
        if (targetSeasons.isEmpty()) return score
        val candidateSeasons = candidates.mapNotNull(::detectSeason).toSet()
        if (candidateSeasons.isEmpty()) return (score - 12).coerceAtLeast(0)
        return if (targetSeasons.intersect(candidateSeasons).isNotEmpty()) score
        else (score - 45).coerceAtLeast(0)
    }

    private fun detectSeason(title: String): Int? {
        val value = title.lowercase()
        val regex = Regex("(?:season|series|part|cour)\\s*(\\d+|first|second|third|fourth|fifth|final|ii|iii|iv|v)|\\b(\\d+)(?:st|nd|rd|th)\\s+season\\b|\\bs(\\d{1,2})\\b")
        val match = regex.find(value)
        val token = if (match != null) match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
        else Regex("(?:^|\\s)(\\d{1,2}|ii|iii|iv|v)$").find(value.trim())?.groupValues?.getOrNull(1)
        return when (token) {
            "first" -> 1; "second" -> 2; "third" -> 3; "fourth" -> 4; "fifth" -> 5
            "final" -> 99; "ii" -> 2; "iii" -> 3; "iv" -> 4; "v" -> 5
            else -> token?.toIntOrNull()
        }
    }

    private fun stripSeasonMarkers(title: String): String = title
        .replace(Regex("(?i)\\b(?:season|series|part|cour)\\s*(?:\\d+|first|second|third|fourth|fifth|final|ii|iii|iv|v)\\b"), " ")
        .replace(Regex("(?i)\\b\\d+(?:st|nd|rd|th)\\s+season\\b"), " ")
        .replace(Regex("(?i)\\bs\\d{1,2}\\b"), " ")
        .replace(Regex("\\s+"), " ").trim()

    private fun normalize(value: String): String = java.text.Normalizer
        .normalize(value, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .replace("&", " ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private suspend fun resolve(
        entry: ParserEntry<BaseAnimeParser>,
        targetShow: ShowResponse,
        targetEpisode: Episode,
        targetServer: VideoServer
    ): PlayerSourceResolution {
        val extractor = entry.parser.getVideoExtractor(targetServer)
            ?: throw IllegalStateException("This server does not have a supported extractor")
        val container = extractor.load().let {
            VideoContainer(it.videos, it.subtitles, it.audioTracks)
        }
        val selectedVideo = if (preferredQuality != null) {
            container.videos.minByOrNull { candidate ->
                kotlin.math.abs((candidate.quality ?: preferredQuality!!) - preferredQuality!!)
            }
        } else {
            container.videos.maxByOrNull { it.quality ?: 0 }
        } ?: throw IllegalStateException("The selected server returned no playable video")
        val result = PlayerSourceResolution(
            entry.displayName, targetShow, targetEpisode, targetServer,
            selectedVideo, container.subtitles, container
        )
        sourceEntry = entry
        show = targetShow
        episode = targetEpisode
        server = targetServer
        preferredQuality = selectedVideo.quality ?: preferredQuality
        return result
    }

    /** Hide known non-working servers from every player server picker. */
    private fun VideoServer.isHiddenServer(): Boolean {
        val normalized = name.lowercase().filter(Char::isLetterOrDigit)
        return normalized.contains("birdstream") ||
            normalized.contains("subhd1") ||
            normalized.contains("vidplay")
    }

    private fun episodeNumberValue(value: String): Double? {
        value.toDoubleOrNull()?.let { return it }
        val match = Regex("(\\d+(?:\\.\\d+)?)\\s*$").find(value.trim()) ?: return null
        return match.value.trim().toDoubleOrNull()
    }

    private fun findEpisode(items: List<Episode>, requested: String): Episode? {
        val exact = items.firstOrNull { it.number.trim().equals(requested.trim(), ignoreCase = true) }
        if (exact != null) return exact
        val targetNumber = requested.toDoubleOrNull() ?: return null
        return items.firstOrNull { number ->
            val parsed = number.number.toDoubleOrNull()
            parsed != null && kotlin.math.abs(parsed - targetNumber) < 0.0001
        }
    }

    private fun findEntry(name: String): ParserEntry<BaseAnimeParser>? =
        entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) }

    private fun <T> launchResult(callback: ScraperCallback<T>, operation: suspend () -> T) {
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { operation() }
                callback.onSuccess(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                callback.onError(error)
            }
        }
    }

    fun close() = scope.cancel()
}
