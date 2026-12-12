package cn.yokumi.ourtrips.feature.playback.export

import android.content.res.Resources
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaLoader
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.feature.playback.PlaybackClock
import cn.yokumi.ourtrips.feature.playback.PlaybackStatKind
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 视频帧绘制所需的本地化文案集合（与 Android `Context` 解耦，支持中英双语）。 */
internal data class TripVideoRenderLabels(
    val locale: Locale,
    val dayLabel: (Int) -> String,
    val introMeta: (dateRange: String, dayCount: Int, stopCount: Int) -> String,
    val summaryEyebrow: String,
    val enRoute: String,
    val statLabel: (PlaybackStatKind) -> String,
) {
    fun formatClockDateTime(clock: PlaybackClock): String {
        val date = DateText.formatDate(clock.dateKey, includeYear = false, locale = locale)
        val weekday = DateText.weekday(clock.dateKey, locale = locale)
        return buildString {
            append(date)
            if (weekday.isNotEmpty()) {
                append(" ")
                append(weekday)
            }
            if (!clock.time.isNullOrBlank()) {
                append(" · ")
                append(clock.time)
            }
        }
    }

    companion object {
        fun fromResources(resources: Resources): TripVideoRenderLabels {
            val locale = resources.configuration.locales[0] ?: Locale.getDefault()
            return TripVideoRenderLabels(
                locale = locale,
                dayLabel = { day -> resources.getString(R.string.playback_day_label, day) },
                introMeta = { range, days, stops ->
                    resources.getString(R.string.playback_intro_meta, range, days, stops)
                },
                summaryEyebrow = resources.getString(R.string.playback_summary_eyebrow),
                enRoute = resources.getString(R.string.playback_en_route),
                statLabel = { kind ->
                    when (kind) {
                        PlaybackStatKind.DAYS -> resources.getString(R.string.playback_stat_days)
                        PlaybackStatKind.MOMENTS -> resources.getString(R.string.playback_stat_moments)
                        PlaybackStatKind.PLACES -> resources.getString(R.string.playback_stat_places)
                        PlaybackStatKind.PHOTOS -> resources.getString(R.string.playback_stat_photos)
                        PlaybackStatKind.DRIVING_KM -> resources.getString(R.string.playback_stat_driving_km)
                        PlaybackStatKind.DRIVING_HOURS -> resources.getString(R.string.playback_stat_driving_hours)
                        PlaybackStatKind.TOTAL_KM -> resources.getString(R.string.playback_stat_total_km)
                    }
                },
            )
        }
    }
}

/**
 * 导出帧渲染所需的预加载位图集合。
 * 注意：其中的 [Bitmap] 由 [AuthenticatedMediaLoader] 内存缓存托管，导出结束时切勿对其调用 `recycle()`。
 */
internal data class TripVideoExportAssets(val mediaBitmaps: Map<String, Bitmap> = emptyMap())

/** 收集导出计划中去重后的全部封面与站点媒体列表（保持出现顺序）。 */
internal fun collectUniqueVideoMedia(plan: TripVideoPlan): List<MediaDTO> {
    val seenIds = HashSet<String>()
    val result = ArrayList<MediaDTO>()
    for (cover in plan.covers) {
        if (seenIds.add(cover.id)) result.add(cover)
    }
    for (stop in plan.stops) {
        for (img in stop.images) {
            if (seenIds.add(img.id)) result.add(img)
        }
    }
    return result
}

/**
 * 预加载视频导出所需的全部鉴权照片（含 `androidsvg` 栅格化）：
 * 优先加载主图（降采样上限 1440px），失败时回退缩略图；每加载完成一张即时回报进度并响应协程取消。
 */
internal suspend fun preloadTripVideoAssets(
    plan: TripVideoPlan,
    mediaLoader: AuthenticatedMediaLoader,
    onProgress: (loaded: Int, total: Int) -> Unit,
): TripVideoExportAssets {
    val uniqueMedia = collectUniqueVideoMedia(plan)
    val total = uniqueMedia.size
    onProgress(0, total)
    if (total == 0) return TripVideoExportAssets()

    val loadedMap = HashMap<String, Bitmap>(total)
    uniqueMedia.forEachIndexed { idx, media ->
        currentCoroutineContext().ensureActive()
        val bitmap = runCatching {
            mediaLoader.loadBitmap(
                path = media.url,
                mimeTypeHint = media.mimeType,
                density = 2f,
                maxDimensionPx = VIDEO_MEDIA_MAX_DIMENSION_PX,
            )?.asAndroidBitmap()
                ?: mediaLoader.loadBitmap(
                    path = media.thumbUrl,
                    mimeTypeHint = media.mimeType,
                    density = 2f,
                    maxDimensionPx = VIDEO_MEDIA_MAX_DIMENSION_PX,
                )?.asAndroidBitmap()
        }.getOrNull()
        if (bitmap != null && !bitmap.isRecycled) {
            loadedMap[media.id] = bitmap
        }
        onProgress(idx + 1, total)
    }
    return TripVideoExportAssets(mediaBitmaps = loadedMap)
}

private const val VIDEO_MEDIA_MAX_DIMENSION_PX: Int = 1440
