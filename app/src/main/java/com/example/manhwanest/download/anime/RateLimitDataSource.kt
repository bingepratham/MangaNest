@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download.anime

import android.net.Uri
import android.util.Log
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.InterruptedIOException

/** When the server answers 429, waits (as long as it asks, if it says) and tries again. */
class RateLimitDataSource(private val upstream: DataSource) : DataSource {

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = RateLimitDataSource(upstream.createDataSource())
    }

    override fun open(dataSpec: DataSpec): Long {
        var attempt = 0
        while (true) {
            try {
                return upstream.open(dataSpec)
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                if (e.responseCode != 429 || attempt >= MAX_RETRIES) throw e
                upstream.close()
                val asked = e.headerFields.entries
                    .firstOrNull { it.key?.equals("Retry-After", ignoreCase = true) == true }
                    ?.value?.firstOrNull()?.toLongOrNull()
                // 2, 4, 8, 16, 32 seconds unless the server names a time.
                val seconds = (asked ?: (2L shl attempt)).coerceIn(1L, 60L)
                attempt++
                Log.w("AnimeDL", "429: waiting ${seconds}s (try $attempt of $MAX_RETRIES)")
                try {
                    Thread.sleep(seconds * 1000)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException()
                }
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        upstream.read(buffer, offset, length)

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()

    private companion object {
        const val MAX_RETRIES = 5
    }
}
