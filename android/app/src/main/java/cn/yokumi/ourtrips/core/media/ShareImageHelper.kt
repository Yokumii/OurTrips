package cn.yokumi.ourtrips.core.media

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 共享图片导出与系统分享工具：
 * 将位图写入 `cacheDir/shared_media/`，通过 `FileProvider` 授权并唤起带预览缩略图的系统分享面板。
 */
object ShareImageHelper {
    private const val SHARE_DIR_NAME = "shared_media"
    private const val STALE_FILE_TTL_MS = 24 * 60 * 60 * 1000L
    private val UNSAFE_FILE_CHARS = Regex("[^A-Za-z0-9._-]+")

    /** 将文件名片段规范为安全字符，避免路径穿越或非法文件名。 */
    fun sanitizeFileName(raw: String, fallback: String = "export"): String {
        val cleaned = raw.trim().replace(UNSAFE_FILE_CHARS, "_").trim('_')
        return cleaned.ifEmpty { fallback }.take(48)
    }

    /** 直接拷贝已缓存的原始图片文件并启动系统分享选择器，避免解码后再压缩造成二次画质损失。 */
    suspend fun shareCachedFile(
        context: Context,
        sourceFile: File,
        mimeType: String?,
        fileNamePrefix: String,
        chooserTitle: String,
    ): Boolean {
        val resolvedMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
            .ifEmpty { "image/jpeg" }
        val extension = extensionForMime(resolvedMime)
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                if (!sourceFile.isFile || sourceFile.length() <= 0L) return@runCatching null
                val shareDir = File(context.cacheDir, SHARE_DIR_NAME).apply { mkdirs() }
                pruneStaleFiles(shareDir)
                val safePrefix = sanitizeFileName(fileNamePrefix)
                val outFile = File(shareDir, "ourtrips_${safePrefix}_${System.currentTimeMillis()}.$extension")
                sourceFile.copyTo(outFile, overwrite = true)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            }.getOrNull()
        } ?: return false

        return launchShareChooser(
            context = context,
            uri = uri,
            mimeType = resolvedMime,
            chooserTitle = chooserTitle,
        )
    }

    /** 将位图保存至分享缓存目录并启动系统分享选择器。 */
    suspend fun shareBitmap(
        context: Context,
        bitmap: Bitmap,
        fileNamePrefix: String,
        chooserTitle: String,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG,
        quality: Int = 95,
    ): Boolean {
        val extension = if (format == Bitmap.CompressFormat.JPEG) "jpg" else "png"
        val mimeType = if (format == Bitmap.CompressFormat.JPEG) "image/jpeg" else "image/png"
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                val shareDir = File(context.cacheDir, SHARE_DIR_NAME).apply { mkdirs() }
                pruneStaleFiles(shareDir)
                val safePrefix = sanitizeFileName(fileNamePrefix)
                val outFile = File(shareDir, "ourtrips_${safePrefix}_${System.currentTimeMillis()}.$extension")
                FileOutputStream(outFile).use { stream ->
                    bitmap.compress(format, quality, stream)
                }
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            }.getOrNull()
        } ?: return false

        return launchShareChooser(
            context = context,
            uri = uri,
            mimeType = mimeType,
            chooserTitle = chooserTitle,
        )
    }

    private fun launchShareChooser(context: Context, uri: Uri, mimeType: String, chooserTitle: String): Boolean {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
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

    private fun extensionForMime(mimeType: String): String = when (mimeType) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/avif" -> "avif"
        else -> "jpg"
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
