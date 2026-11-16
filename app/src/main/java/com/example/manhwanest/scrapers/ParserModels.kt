package com.example.manhwanest.scrapers

import java.io.Serializable

data class ShowResponse(
    val name: String,
    val link: String,
    val coverUrl: FileUrl,
    val episodes: List<Episode>? = null,
    val otherNames: List<String> = emptyList(),
    val total: Int? = null,
    val extra: Map<String, String>? = null
) : Serializable {
    constructor(name: String, link: String, coverUrl: String) : this(name, link, FileUrl(coverUrl))
    constructor(name: String, link: String, coverUrl: String, otherNames: List<String>) :
        this(name, link, FileUrl(coverUrl), null, otherNames)
}

data class Episode(
    val number: String,
    val link: String,
    val title: String? = null,
    val thumbnail: FileUrl? = null,
    val description: String? = null,
    val isFiller: Boolean = false,
    val extra: Map<String, String>? = null
) : Serializable {
    constructor(number: String, link: String, title: String?, thumbnail: String,
                description: String? = null, isFiller: Boolean = false,
                extra: Map<String, String>? = null) :
        this(number, link, title, FileUrl(thumbnail), description, isFiller, extra)
}

data class MangaChapter(
    val number: String,
    val link: String,
    val title: String? = null,
    val description: String? = null
) : Serializable

data class MangaImage(
    val url: FileUrl,
    val useTransformation: Boolean = false
) : Serializable {
    constructor(url: String, useTransformation: Boolean = false) : this(FileUrl(url), useTransformation)
}

data class VideoServer(
    val name: String,
    val embed: FileUrl,
    val extraData: Map<String, String>? = null
) : Serializable {
    constructor(name: String, embedUrl: String, extraData: Map<String, String>? = null) :
        this(name, FileUrl(embedUrl), extraData)
}

data class AudioTrack(
    val url: String,
    val bitrate: String? = null,
    val language: String? = null,
    val note: String? = null,
    val headers: Map<String, String>? = null
) : Serializable

enum class VideoType { CONTAINER, M3U8, DASH }
enum class SubtitleType { VTT, SRT, ASS }

data class Video(
    val quality: Int?,
    val format: VideoType,
    val file: FileUrl,
    val size: Double? = null,
    val extraNote: String? = null
) : Serializable

data class Subtitle(
    val language: String,
    val file: FileUrl,
    val type: SubtitleType = SubtitleType.VTT,
    val headers: Map<String, String>? = null,
    val isDefault: Boolean = false
) : Serializable

data class VideoContainer(
    val videos: List<Video>,
    val subtitles: List<Subtitle> = emptyList(),
    val audioTracks: List<AudioTrack> = emptyList()
) : Serializable

/** The AniList fields Saikou's autoSearch reads from its Media object. */
data class AutoSearchMedia(
    val id: Int,
    val userPreferredName: String,
    val nameRomaji: String,
    val synonyms: List<String> = emptyList()
)

/** Result of auto-search + episode loading for one source. [show] is null when nothing matched. */
data class EpisodeLoadResult(
    val show: ShowResponse?,
    val episodes: List<Episode>
)
