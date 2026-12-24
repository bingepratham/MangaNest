@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download.anime

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadHelper
import androidx.media3.exoplayer.offline.DownloadService
import com.example.manhwanest.scrapers.Video
import com.example.manhwanest.scrapers.VideoType
import java.io.IOException

/** Queues one episode (HLS, DASH or direct file). Progress is reported by AnimeDownloadStatus. */
object AnimeEpisodeDownloader {
    private const val TAG = "AnimeDL"
    /** Call from the main thread. */
    @JvmStatic
    @JvmOverloads
    fun start(context: Context, video: Video, id: String, resume: Boolean = false) {
        val app = context.applicationContext
        val headers = video.file.headers
        AnimeDownloadStatus.start(app)

        val adaptive = video.format != VideoType.CONTAINER
        val builder = MediaItem.Builder().setUri(video.file.url)
        if (video.format == VideoType.M3U8) builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        if (video.format == VideoType.DASH) builder.setMimeType(MimeTypes.APPLICATION_MPD)
        val item = builder.build()
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)
        val helper = DownloadHelper.forMediaItem(app, item, DefaultRenderersFactory(app), http)

        toast(app, "Preparing download…")
        helper.prepare(object : DownloadHelper.Callback {
            override fun onPrepared(helper: DownloadHelper) {
                try {
                    // A direct file has no tracks to choose from.
                    if (adaptive) {
                        val quality = video.quality
                        if (quality != null && quality > 0) {
                            val params = DownloadHelper.DEFAULT_TRACK_SELECTOR_PARAMETERS.buildUpon()
                                .setMaxVideoSize(Int.MAX_VALUE, quality)
                                .setForceHighestSupportedBitrate(true)
                                .build()
                            for (period in 0 until helper.periodCount) {
                                helper.clearTrackSelections(period)
                                helper.addTrackSelection(period, params)
                            }
                        }
                        // Also keep Japanese / English audio and English in-stream subtitles.
                        helper.addAudioLanguagesToSelection("ja", "en")
                        helper.addTextLanguagesToSelection(true, "en")
                    }
                    val request = helper.getDownloadRequest(id, AnimeDownloads.encodeHeaders(headers))
                    DownloadService.sendAddDownload(app, AnimeDownloadService::class.java, request, false)
                    if (resume) AnimeOfflineStore.setStopReason(app, id, Download.STOP_REASON_NONE)
                    Log.i(TAG, "Queued $id")
                    toast(app, "Download started")
                } catch (e: Exception) {
                    Log.e(TAG, "Could not queue $id", e)
                    toast(app, "Download failed: ${e.message}")
                } finally {
                    helper.release()
                }
            }

            override fun onPrepareError(helper: DownloadHelper, e: IOException) {
                Log.e(TAG, "Prepare failed for $id", e)
                toast(app, "Download failed: ${e.message}")
                helper.release()
            }
        })
    }

    private fun toast(context: Context, text: String) =
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}
