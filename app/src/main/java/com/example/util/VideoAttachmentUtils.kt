package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

private const val TAG = "VideoAttachmentUtils"
const val MAX_VIDEO_BYTES = 18 * 1024 * 1024L // 18 MB (< 20 MB Firebase AI inline media limit)
private const val MAX_VIDEO_THUMB_DIM = 640

data class AttachedVideoData(
    val path: String,
    val mimeType: String,
    val displayName: String,
    val durationMs: Long,
    val thumbnail: Bitmap?,
    val sizeBytes: Long
)

fun formatVideoDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSeconds = durationMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}

fun formatFileSizeMb(sizeBytes: Long): String {
    if (sizeBytes <= 0L) return ""
    val mb = sizeBytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        val kb = (sizeBytes / 1024.0).coerceAtLeast(1.0)
        String.format(Locale.US, "%.0f KB", kb)
    }
}

fun extractVideoFrameAndDuration(path: String): Pair<Bitmap?, Long> {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull() ?: 0L
        val rawFrame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        val scaled = rawFrame?.let { bmp ->
            val maxDim = maxOf(bmp.width, bmp.height)
            if (maxDim > MAX_VIDEO_THUMB_DIM) {
                val scale = MAX_VIDEO_THUMB_DIM.toFloat() / maxDim.toFloat()
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bmp
            }
        }
        scaled to duration
    } catch (e: Exception) {
        Log.w(TAG, "Failed to extract video thumbnail/duration", e)
        null to 0L
    } finally {
        runCatching { retriever.release() }
    }
}

fun copyAndInspectVideo(context: Context, uri: Uri): Result<AttachedVideoData> {
    return try {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(uri)
        val mimeType = if (rawMime != null && rawMime.startsWith("video/")) rawMime else "video/mp4"
        var displayName = "video.mp4"
        var reportedSize = -1L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }

        if (reportedSize > MAX_VIDEO_BYTES) {
            return Result.failure(IllegalStateException("TOO_LARGE"))
        }

        val ext = when {
            mimeType.contains("webm") -> "webm"
            mimeType.contains("quicktime") -> "mov"
            mimeType.contains("3gpp") -> "3gp"
            mimeType.contains("matroska") -> "mkv"
            else -> "mp4"
        }
        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val targetFile = File(dir, "vid_${UUID.randomUUID()}.$ext")

        var totalCopied = 0L
        val buffer = ByteArray(16 * 1024)
        val input = resolver.openInputStream(uri)
            ?: return Result.failure(IllegalStateException("EMPTY"))

        input.use { inStream ->
            FileOutputStream(targetFile).use { outStream ->
                while (true) {
                    val read = inStream.read(buffer)
                    if (read == -1) break
                    totalCopied += read
                    if (totalCopied > MAX_VIDEO_BYTES) {
                        outStream.close()
                        targetFile.delete()
                        return Result.failure(IllegalStateException("TOO_LARGE"))
                    }
                    outStream.write(buffer, 0, read)
                }
            }
        }

        if (totalCopied <= 0L) {
            targetFile.delete()
            return Result.failure(IllegalStateException("EMPTY"))
        }

        val (thumb, durationMs) = extractVideoFrameAndDuration(targetFile.absolutePath)
        Result.success(
            AttachedVideoData(
                path = targetFile.absolutePath,
                mimeType = mimeType,
                displayName = displayName,
                durationMs = durationMs,
                thumbnail = thumb,
                sizeBytes = totalCopied
            )
        )
    } catch (e: Exception) {
        Log.e(TAG, "Failed to copy attached video", e)
        Result.failure(e)
    }
}
