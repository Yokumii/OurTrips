package cn.yokumi.ourtrips.core.media

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 将导出的 MP4 视频保存到系统相册的结果。 */
sealed interface VideoSaveOutcome {
    data class Saved(val uri: Uri) : VideoSaveOutcome

    /** Android 7–9（API 24–28）无 Scoped Storage，调用方需通过 SAF `CreateDocument` 让用户选择保存位置。 */
    data object RequiresSafPicker : VideoSaveOutcome

    data class Failed(val message: String) : VideoSaveOutcome
}

/**
 * 视频媒体保存与系统分享工具：
 * - Android 10+（API 29+）通过 `MediaStore.Video.Media` + `IS_PENDING` 零权限原子写入 `Movies/OurTrips`；
 * - Android 7–9（API 24–28）支持配合系统 SAF 写入用户选定的 `Uri`；
 * - 系统分享复用 `cacheDir/shared_media/` 与现有 `FileProvider` 授权 `video/mp4`。
 */
object VideoMediaStoreHelper {
    private const val SHARE_DIR_NAME = "shared_media"
    private const val STALE_FILE_TTL_MS = 24 * 60 * 60 * 1000L
    private const val GALLERY_SUBDIR = "OurTrips"
    private const val VIDEO_MIME = "video/mp4"

    /** 将本地 MP4 写入系统相册（API 29+ 直接落盘，API 24–28 返回 [VideoSaveOutcome.RequiresSafPicker]）。 */
    suspend fun saveVideoToGallery(context: Context, sourceFile: File, displayName: String): VideoSaveOutcome {
        if (!sourceFile.isFile || sourceFile.length() <= 0L) {
            return VideoSaveOutcome.Failed("Video file is missing")
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return VideoSaveOutcome.RequiresSafPicker
        }

        return withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val safeName = ShareImageHelper.sanitizeFileName(displayName, fallback = "OurTrips")
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$safeName.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, VIDEO_MIME)
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$GALLERY_SUBDIR")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val itemUri = resolver.insert(collection, values)
                ?: return@withContext VideoSaveOutcome.Failed("MediaStore insert returned null")

            try {
                val outStream = resolver.openOutputStream(itemUri)
                    ?: throw IllegalStateException("Cannot open output stream for $itemUri")
                outStream.use { output ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(output)
                    }
                }
                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, finalizeValues, null, null)
                VideoSaveOutcome.Saved(itemUri)
            } catch (e: Exception) {
                runCatching { resolver.delete(itemUri, null, null) }
                VideoSaveOutcome.Failed(e.message ?: "Failed to write video to MediaStore")
            }
        }
    }

    /** 将本地 MP4 写入 SAF 返回的 [targetUri]（用于 API 24–28 兜底保存）。 */
    suspend fun writeVideoToUri(context: Context, sourceFile: File, targetUri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!sourceFile.isFile || sourceFile.length() <= 0L) return@runCatching false
                val outStream = context.contentResolver.openOutputStream(targetUri) ?: return@runCatching false
                outStream.use { output ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(output)
                    }
                }
                true
            }.getOrDefault(false)
        }

    /** 将导出的 MP4 拷贝至分享缓存并通过 `FileProvider` 调起系统分享面板。 */
    suspend fun shareVideo(context: Context, sourceFile: File, fileNamePrefix: String, chooserTitle: String): Boolean {
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                if (!sourceFile.isFile || sourceFile.length() <= 0L) return@runCatching null
                val shareDir = File(context.cacheDir, SHARE_DIR_NAME).apply { mkdirs() }
                pruneStaleFiles(shareDir)
                val safePrefix = ShareImageHelper.sanitizeFileName(fileNamePrefix, fallback = "trip_video")
                val outFile = File(shareDir, "ourtrips_${safePrefix}_${System.currentTimeMillis()}.mp4")
                sourceFile.copyTo(outFile, overwrite = true)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            }.getOrNull()
        } ?: return false

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = VIDEO_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(chooserTitle, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    private fun pruneStaleFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - STALE_FILE_TTL_MS
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                file.delete()
            }
        }
    }
}
