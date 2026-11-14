package com.example.manhwanest.scrapers

/**
 * One extractor instance represents one embed/server for one episode.
 * Concrete host extractors will be migrated in a later phase.
 */
abstract class VideoExtractor : java.io.Serializable {
    abstract val server: VideoServer

    @Volatile
    var videos: List<Video> = emptyList()
        protected set

    @Volatile
    var subtitles: List<Subtitle> = emptyList()
        protected set

    @Volatile
    var audioTracks: List<AudioTrack> = emptyList()
        protected set

    abstract suspend fun extract(): VideoContainer

    open suspend fun load(): VideoExtractor {
        val result = extract()
        videos = result.videos
        subtitles = result.subtitles
        audioTracks = result.audioTracks
        return this
    }

    open suspend fun onVideoPlayed(video: Video?) {}
    open suspend fun onVideoStopped(video: Video?) {}
}
