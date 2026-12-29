package com.example.manhwanest.update

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.manhwanest.ui.feedback.Feedback
import com.example.manhwanest.ui.sheets.ComposeSheet
import java.io.File
import kotlin.concurrent.thread

/** Bottom sheet that downloads an update and hands it to Android's installer. */
internal object UpdateSheet {

    var isOpen = false
        private set

    /** @return false if this screen can't show the sheet. */
    fun show(activity: Activity, version: String, url: String): Boolean =
        ComposeSheet.show(activity) { close -> Content(activity, version, url) { close {} } }

    @Composable
    private fun Content(activity: Activity, version: String, url: String, close: () -> Unit) {
        var attempt by remember { mutableIntStateOf(0) }
        var progress by remember { mutableFloatStateOf(-1f) }
        var ready by remember { mutableStateOf<File?>(null) }
        var error by remember { mutableStateOf<String?>(null) }

        DisposableEffect(Unit) {
            isOpen = true
            onDispose { isOpen = false }
        }

        // Closing the sheet leaves the composition, which cancels the download.
        DisposableEffect(attempt) {
            val download = ApkDownload(activity, version, url)
            val main = Handler(Looper.getMainLooper())
            var active = true
            error = null
            ready = null
            progress = -1f
            thread(name = "update-download") {
                val result = runCatching {
                    download.run { value -> main.post { if (active) progress = value } }
                }
                main.post {
                    if (!active) return@post
                    result.onSuccess {
                        ready = download.target
                        install(activity, download.target)
                    }.onFailure {
                        error = if (it is java.net.UnknownHostException) "No connection"
                        else it.message ?: "Download failed"
                    }
                }
            }
            onDispose {
                active = false
                download.cancel()
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Update to $version", style = MaterialTheme.typography.titleLarge)

            val file = ready
            val problem = error
            when {
                problem != null -> {
                    Text(problem, color = MaterialTheme.colorScheme.error)
                    Button(onClick = { attempt++ }, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                }
                file != null -> {
                    Text("Downloaded. If Android asks, allow MangaNest to install apps, then come back and tap Install.")
                    Button(onClick = { install(activity, file) }, modifier = Modifier.fillMaxWidth()) { Text("Install") }
                }
                progress >= 0f -> {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("Downloading ${(progress * 100).toInt()}%")
                }
                else -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Downloading")
                }
            }
            TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) {
                Text(if (file != null || problem != null) "Close" else "Cancel")
            }
        }
    }

    private fun install(activity: Activity, file: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !activity.packageManager.canRequestPackageInstalls()
            ) {
                activity.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")
                    )
                )
                return
            }
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
            activity.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (e: Exception) {
            Feedback.error(activity, "Couldn't open the installer")
        }
    }
}
