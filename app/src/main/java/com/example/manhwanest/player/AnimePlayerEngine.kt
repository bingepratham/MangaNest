package com.example.manhwanest.player

import com.example.manhwanest.download.anime.AnimeDownloads
import com.example.manhwanest.download.anime.AnimeOfflineStore
import android.net.Uri
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.ExoPlayer
import com.example.manhwanest.scrapers.Subtitle
import com.example.manhwanest.scrapers.SubtitleType
import com.example.manhwanest.scrapers.Video
import com.example.manhwanest.scrapers.VideoType

/** A UI-independent track option. The UI can render these without knowing Media3 internals. */
data class PlayerTrackOption(
    val type: Int,
    val groupIndex: Int,
    val trackIndex: Int,
    val id: String?,
    val label: String,
    val language: String?,
    val selected: Boolean,
    val supported: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val bitrate: Int = 0,
    val frameRate: Float = 0f
)

/** Kotlin-first Media3 controls used by MangaNest's player screen. */
class AnimePlayerEngine(context: Context, private val player: ExoPlayer) {
    private val appContext = context.applicationContext

    fun availableTracks(type: Int): List<PlayerTrackOption> {
        val result = mutableListOf<PlayerTrackOption>()
        player.currentTracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != type) return@forEachIndexed
            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                val label = format.label?.takeIf { it.isNotBlank() }
                    ?: format.language?.takeIf { it.isNotBlank() }
                    ?: when (type) {
                        C.TRACK_TYPE_AUDIO -> "Audio ${result.size + 1}"
                        C.TRACK_TYPE_TEXT -> "Subtitle ${result.size + 1}"
                        C.TRACK_TYPE_VIDEO -> format.height.takeIf { it > 0 }?.let { "${it}p" } ?: "Video ${result.size + 1}"
                        else -> "Track ${result.size + 1}"
                    }
                result += PlayerTrackOption(
                    type = type,
                    groupIndex = groupIndex,
                    trackIndex = trackIndex,
                    id = format.id,
                    label = label,
                    language = format.language,
                    selected = group.isTrackSelected(trackIndex),
                    supported = group.isTrackSupported(trackIndex),
                    width = format.width.coerceAtLeast(0),
                    height = format.height.coerceAtLeast(0),
                    bitrate = format.bitrate.coerceAtLeast(0),
                    frameRate = format.frameRate.takeIf { it > 0f } ?: 0f
                )
            }
        }
        return result
    }

    /** Select an existing embedded or externally attached track without preparing the media again. */
    fun selectTrack(option: PlayerTrackOption): Boolean {
        val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return false
        if (group.type != option.type || option.trackIndex !in 0 until group.length) return false
        if (!group.isTrackSupported(option.trackIndex)) return false
        val parameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(option.type, false)
            .clearOverridesOfType(option.type)
            .addOverride(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
            .build()
        player.trackSelectionParameters = parameters
        return true
    }

    /**
     * True when the user (not the adaptive selector) chose a specific track of [type].
     * Adaptive streams report every quality as "selected" while on Auto, so the UI uses this
     * to decide whether Auto or one specific row is the real current choice.
     */
    fun hasTrackOverride(type: Int): Boolean =
        player.trackSelectionParameters.overrides.values.any { it.type == type }

    fun clearTrackOverride(type: Int) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, false)
            .build()
    }

    fun disableTrackType(type: Int) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, true)
            .build()
    }

    fun setPlaybackSpeed(speed: Float) {
        val safeSpeed = speed.coerceIn(0.25f, 3.0f)
        player.playbackParameters = PlaybackParameters(safeSpeed)
    }

    fun playbackSpeed(): Float = player.playbackParameters.speed

    /** Software volume multiplier for the current player (0.0 = muted, 1.0 = full). */
    fun volume(): Float = player.volume

    fun setVolume(volume: Float) {
        player.volume = volume.coerceIn(0.0f, 1.0f)
    }

    fun seekBy(deltaMs: Long) {
        val duration = player.duration
        var target = (player.currentPosition + deltaMs).coerceAtLeast(0L)
        if (duration > 0L) target = target.coerceAtMost(duration)
        player.seekTo(target)
    }

    fun replaceMedia(video: Video, subtitles: List<Subtitle>, positionMs: Long, playWhenReady: Boolean) {
        val headers = linkedMapOf<String, String>()
        headers.putAll(video.file.headers)
        subtitles.forEach { subtitle ->
            headers.putAll(subtitle.file.headers)
            subtitle.headers?.let(headers::putAll)
        }
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)
        var dataSourceFactory: androidx.media3.datasource.DataSource.Factory =
            DefaultDataSource.Factory(appContext, httpFactory)
        var mediaItem = buildMediaItem(video, subtitles)

        // Downloaded episodes: read from the download cache, using only the saved tracks.
        val note = video.extraNote
        if (note != null && note.startsWith(AnimeOfflineStore.OFFLINE_PREFIX)) {
            val cacheFactory = androidx.media3.datasource.cache.CacheDataSource.Factory()
                .setCache(AnimeDownloads.cache(appContext))
                .setUpstreamDataSourceFactory(dataSourceFactory)
                .setCacheWriteDataSinkFactory(null)
            dataSourceFactory = cacheFactory
            val id = note.removePrefix(AnimeOfflineStore.OFFLINE_PREFIX)
            val download = runCatching {
                AnimeDownloads.manager(appContext).downloadIndex.getDownload(id)
            }.getOrNull()
            if (download != null) {
                cacheFactory.setCacheKeyFactory(AnimeDownloads.keyFactory(download.request))
                mediaItem = mediaItem.buildUpon()
                    .setUri(download.request.uri)
                    .setStreamKeys(download.request.streamKeys)
                    .build()
            }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        player.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
        player.prepare()
        if (positionMs > 0L) player.seekTo(positionMs)
        player.playWhenReady = playWhenReady
    }

    companion object {
        private const val EXTERNAL_SUBTITLE_PREFIX = "manganest-external-subtitle-"

        /** Attach every supplied subtitle up-front so changing tracks never reloads the video. */
        @JvmStatic
        fun buildMediaItem(video: Video, subtitles: List<Subtitle>): MediaItem {
            val url = video.file.url
            val builder = MediaItem.Builder().setUri(Uri.parse(url))
            val mime = when (video.format) {
                VideoType.M3U8 -> MimeTypes.APPLICATION_M3U8
                VideoType.DASH -> MimeTypes.APPLICATION_MPD
                else -> when {
                    url.contains(".m3u8", ignoreCase = true) -> MimeTypes.APPLICATION_M3U8
                    url.contains(".mpd", ignoreCase = true) -> MimeTypes.APPLICATION_MPD
                    else -> null
                }
            }
            if (mime != null) builder.setMimeType(mime)

            val defaultIndex = subtitles.indexOfFirst { it.isDefault }.takeIf { it >= 0 }
                ?: subtitles.indexOfFirst { it.language.contains("english", ignoreCase = true) }.takeIf { it >= 0 }
                ?: subtitles.indices.firstOrNull()

            val configurations = subtitles.mapIndexedNotNull { index, subtitle ->
                val subtitleUrl = subtitle.file.url.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                val subtitleMime = when (subtitle.type) {
                    SubtitleType.SRT -> MimeTypes.APPLICATION_SUBRIP
                    SubtitleType.ASS -> MimeTypes.TEXT_SSA
                    SubtitleType.VTT -> MimeTypes.TEXT_VTT
                }
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitleUrl))
                    .setId(EXTERNAL_SUBTITLE_PREFIX + index)
                    .setMimeType(subtitleMime)
                    .setLanguage(subtitle.language.ifBlank { "und" })
                    .setLabel(subtitle.language.ifBlank { "Subtitle ${index + 1}" })
                    .setSelectionFlags(if (index == defaultIndex) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
            builder.setSubtitleConfigurations(configurations)
            return builder.build()
        }
    }
}
