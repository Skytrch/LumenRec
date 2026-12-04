package com.lumenrec.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.MediaStore

data class Recording(
    val id: Long,
    val uri: Uri,
    val name: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateMs: Long,
)

data class RecordingInfo(
    val resolution: String,
    val videoCodec: String,
    val configuredFps: String,
    val measuredFps: String,
    val bitrate: String,
    val audio: String,
    val duration: String,
    val size: String,
)

object RecordingsRepository {
    private val collection: Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    fun list(ctx: Context): List<Recording> {
        val out = ArrayList<Recording>()
        val proj = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED,
        )
        ctx.contentResolver.query(
            collection, proj,
            "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0",
            arrayOf(ctx.packageName),
            "${MediaStore.Video.Media.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                out += Recording(
                    id, ContentUris.withAppendedId(collection, id), c.getString(1) ?: "video.mp4",
                    c.getLong(2), c.getLong(3), c.getInt(4), c.getInt(5), c.getLong(6) * 1000,
                )
            }
        }
        return out
    }

    fun uriFor(id: Long): Uri = ContentUris.withAppendedId(collection, id)

    fun rename(ctx: Context, r: Recording, newBase: String): Boolean {
        val clean = newBase.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").removeSuffix(".mp4")
        if (clean.isEmpty()) return false
        val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "$clean.mp4") }
        return runCatching { ctx.contentResolver.update(r.uri, v, null, null) > 0 }.getOrDefault(false)
    }

    fun delete(ctx: Context, r: Recording): Boolean =
        runCatching { ctx.contentResolver.delete(r.uri, null, null) > 0 }.getOrDefault(false)

    fun shareIntent(r: Recording): Intent = Intent.createChooser(
        Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, r.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Compartilhar gravação",
    )

    /** Estatísticas gravadas pelo próprio serviço ao final de cada sessão. */
    fun saveMeta(ctx: Context, id: Long, targetFps: Int, mbps: Int, codec: String, measuredFps: Float, audio: String) {
        ctx.getSharedPreferences("lumen_meta", Context.MODE_PRIVATE).edit()
            .putString("id_$id", "$targetFps|$mbps|$codec|${"%.1f".format(measuredFps)}|$audio").apply()
    }

    fun info(ctx: Context, r: Recording): RecordingInfo {
        val meta = ctx.getSharedPreferences("lumen_meta", Context.MODE_PRIVATE)
            .getString("id_${r.id}", null)?.split("|")
        var vMime = "n/d"; var aMime = "sem áudio"
        runCatching {
            val ex = MediaExtractor()
            ex.setDataSource(ctx, r.uri, null)
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val m = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("video/")) vMime = m.removePrefix("video/").uppercase()
                if (m.startsWith("audio/")) aMime = m.removePrefix("audio/").uppercase()
            }
            ex.release()
        }
        val secs = r.durationMs / 1000
        val realMbps = if (r.durationMs > 0) r.sizeBytes * 8.0 / (r.durationMs / 1000.0) / 1_000_000 else 0.0
        return RecordingInfo(
            resolution = "${r.width}x${r.height}",
            videoCodec = vMime,
            configuredFps = meta?.getOrNull(0)?.let { "$it fps" } ?: "n/d",
            measuredFps = meta?.getOrNull(3)?.let { "$it fps (média)" } ?: "n/d",
            bitrate = "%.1f Mbps real".format(realMbps) + (meta?.getOrNull(1)?.let { " · alvo $it Mbps" } ?: ""),
            audio = meta?.getOrNull(4) ?: aMime,
            duration = "%d:%02d".format(secs / 60, secs % 60),
            size = formatBytes(r.sizeBytes),
        )
    }

    fun formatBytes(b: Long): String = when {
        b >= 1L shl 30 -> "%.2f GB".format(b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> "%.1f MB".format(b / (1L shl 20).toDouble())
        else -> "%d KB".format(b / 1024)
    }
}
