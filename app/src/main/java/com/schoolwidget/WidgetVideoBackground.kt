package com.schoolwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Converts a short, silent section of a selected video into lightweight
 * still frames. The widget host animates those frames with its RemoteViews
 * ViewFlipper, so no permanent service or recurring widget updates are needed.
 */
object WidgetVideoBackground {
    const val FRAME_COUNT = 16
    const val FLIP_INTERVAL_MS = 180
    private const val MAX_LOOP_DURATION_MS = 2_880L
    private const val MAX_FRAME_SIDE = 240
    private const val JPEG_QUALITY = 76

    fun importVideo(context: Context, uri: Uri, widgetId: Int?): Long {
        val appContext = context.applicationContext
        val retriever = MediaMetadataRetriever()
        val temporaryFiles = (0 until FRAME_COUNT).map { index ->
            File(appContext.filesDir, fileName(widgetId, index) + ".tmp")
        }
        var committed = false

        try {
            retriever.setDataSource(appContext, uri)
            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: throw IllegalArgumentException("Не удалось определить длительность видео")

            if (durationMs < 250L) {
                throw IllegalArgumentException("Выбери видео длиннее четверти секунды")
            }

            // Keep the widget animation short and light: the first 2.88 seconds
            // are sampled evenly and looped silently.
            val loopDurationMs = durationMs.coerceAtMost(MAX_LOOP_DURATION_MS)

            for (index in 0 until FRAME_COUNT) {
                val timeMs = loopDurationMs * index / FRAME_COUNT
                val source = retriever.getFrameAtTime(
                    timeMs * 1_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST
                ) ?: throw IllegalArgumentException("Не удалось прочитать кадр видео")

                val scale = minOf(
                    1f,
                    MAX_FRAME_SIDE.toFloat() / maxOf(source.width, source.height).coerceAtLeast(1)
                )
                val frame = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        source,
                        (source.width * scale).toInt().coerceAtLeast(1),
                        (source.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    source
                }

                try {
                    FileOutputStream(temporaryFiles[index]).use { output ->
                        if (!frame.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                            throw IllegalStateException("Не удалось сохранить кадр видео")
                        }
                    }
                } finally {
                    if (frame !== source) frame.recycle()
                    source.recycle()
                }
            }

            // Replace the previous frame set only after every new frame was
            // extracted successfully.
            for (index in 0 until FRAME_COUNT) {
                val destination = frameFile(appContext, widgetId, index)
                if (destination.exists() && !destination.delete()) {
                    throw IllegalStateException("Не удалось заменить старые кадры видео")
                }
                if (!temporaryFiles[index].renameTo(destination)) {
                    temporaryFiles[index].copyTo(destination, overwrite = true)
                    temporaryFiles[index].delete()
                }
            }

            committed = true
            return loopDurationMs
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
            if (!committed) temporaryFiles.forEach { it.delete() }
        }
    }

    fun decodeFrame(context: Context, widgetId: Int?, index: Int): Bitmap? {
        if (index !in 0 until FRAME_COUNT) return null
        val file = frameFile(context.applicationContext, widgetId, index)
        if (!file.isFile || file.length() <= 0L) return null
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                inDither = true
            }
        )
    }

    fun hasFrames(context: Context, widgetId: Int?, count: Int): Boolean {
        if (count < 2) return false
        return (0 until count.coerceAtMost(FRAME_COUNT)).count { index ->
            val file = frameFile(context.applicationContext, widgetId, index)
            file.isFile && file.length() > 0L
        } >= 2
    }

    fun copy(context: Context, sourceWidgetId: Int?, targetWidgetId: Int?): Int {
        val appContext = context.applicationContext
        var copied = 0
        for (index in 0 until FRAME_COUNT) {
            val source = frameFile(appContext, sourceWidgetId, index)
            val target = frameFile(appContext, targetWidgetId, index)
            if (source.isFile && source.length() > 0L) {
                source.copyTo(target, overwrite = true)
                copied++
            } else {
                target.delete()
            }
        }
        return copied
    }

    fun clear(context: Context, widgetId: Int?) {
        val appContext = context.applicationContext
        for (index in 0 until FRAME_COUNT) {
            frameFile(appContext, widgetId, index).delete()
            File(appContext.filesDir, fileName(widgetId, index) + ".tmp").delete()
        }
    }

    private fun frameFile(context: Context, widgetId: Int?, index: Int): File =
        File(context.filesDir, fileName(widgetId, index))

    private fun fileName(widgetId: Int?, index: Int): String {
        val scope = widgetId?.toString() ?: "global"
        return "widget_video_${scope}_frame_${index.toString().padStart(2, '0')}.jpg"
    }
}
