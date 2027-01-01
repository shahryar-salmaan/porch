package com.porch.app.ui.components

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.porch.app.data.AppState
import com.porch.app.data.VideoRef
import com.porch.app.data.Videos
import com.porch.app.data.ViewAs
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saving a video to the phone's gallery, in an album called Porch. It goes on when its screen is closed. */
internal object VideoSave {
    /** Videos on their way, by name: how far, 0 to 1. */
    val far = mutableStateMapOf<String, Float>()

    /** Not once it has ended, and never in the owner's view of somebody else's Porch. */
    fun can(v: VideoRef) = !v.ended() && !ViewAs.on

    fun start(context: Context, v: VideoRef) {
        if (v.name in far || !can(v)) return
        far[v.name] = 0f
        val app = context.applicationContext
        AppState.finish {
            try {
                val from = Videos.address(v)
                withContext(Dispatchers.IO) { keep(app, from) { far[v.name] = it } }
                AppState.toast("Video saved to your gallery")
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                AppState.toast("Couldn't save the video. Check your internet and try again.")
            } finally { far.remove(v.name) }
        }
    }

    private fun keep(context: Context, from: String, onFar: (Float) -> Unit) {
        val conn = URL(from).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000; conn.readTimeout = 30_000
        try {
            if (conn.responseCode != 200) throw IOException("video ${conn.responseCode}")
            val size = conn.contentLengthLong
            conn.inputStream.use { into(context) { out -> copy(it, out, size, onFar) } }
        } finally { conn.disconnect() }
    }

    /** Copies everything and says how far it is; a video that arrived only in part is an error, never a saved file. */
    internal fun copy(from: InputStream, to: OutputStream, size: Long, onFar: (Float) -> Unit): Long {
        val part = ByteArray(64 * 1024); var all = 0L; var said = 0
        while (true) {
            val n = from.read(part); if (n < 0) break
            to.write(part, 0, n); all += n
            if (size > 0) (all * 50 / size).toInt().let { if (it > said) { said = it; onFar(it / 50f) } }
        }
        if (all == 0L || size > 0 && all != size) throw IOException("only a part")
        return all
    }

    private fun into(context: Context, write: (OutputStream) -> Unit) {
        val name = "Porch_${System.currentTimeMillis()}.mp4"
        if (Build.VERSION.SDK_INT >= 29) {
            val files = context.contentResolver
            val uri = files.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Porch"); put(MediaStore.Video.Media.IS_PENDING, 1)
            }) ?: throw IOException("no gallery")
            try {
                (files.openOutputStream(uri) ?: throw IOException("can't write")).use(write)
                files.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) { files.delete(uri, null, null); throw e }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Porch").apply { mkdirs() }
            val file = File(dir, name)
            try { file.outputStream().use(write) } catch (e: Exception) { file.delete(); throw e }
            MediaScannerConnection.scanFile(context, arrayOf(file.path), arrayOf("video/mp4"), null)
        }
    }
}

/** What a Save button does: up to Android 9 the phone asks first whether Porch may save files. */
@Composable
internal fun rememberVideoSave(video: VideoRef): () -> Unit {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        if (yes) VideoSave.start(context, video) else AppState.toast("Allow storage to save videos.")
    }
    return {
        if (Build.VERSION.SDK_INT >= 29 || ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) VideoSave.start(context, video)
        else ask.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
}
