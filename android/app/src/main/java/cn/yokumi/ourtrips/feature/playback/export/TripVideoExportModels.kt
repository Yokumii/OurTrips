package cn.yokumi.ourtrips.feature.playback.export

import android.graphics.Bitmap
import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettings
import cn.yokumi.ourtrips.core.data.preferences.VideoExportAspectRatio
import cn.yokumi.ourtrips.core.data.preferences.VideoExportSettings
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.feature.playback.PlaybackLeg
import cn.yokumi.ourtrips.feature.playback.PlaybackSlide
import cn.yokumi.ourtrips.feature.playback.PlaybackStop
import cn.yokumi.ourtrips.feature.playback.PlaybackSummaryStat
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** 导出视频画面的明暗外观策略（对齐 iOS `TripVideoAppearance`）。 */
enum class TripVideoAppearance {
    AUTO,
    LIGHT,
    DARK,
    ;

    fun resolveDark(mapIsDark: Boolean): Boolean = when (this) {
        AUTO -> mapIsDark
        LIGHT -> false
        DARK -> true
    }
}

/** 单次导出的完整配置快照（由持久化设置与当次外观选择组合而成）。 */
data class TripVideoExportConfig(
    val aspectRatio: VideoExportAspectRatio = VideoExportAspectRatio.PORTRAIT,
    val respectsSafeArea: Boolean = true,
    val flyover: Boolean = false,
    val speed: Double = PlaybackSettings.DEFAULT_SPEED,
    val appearance: TripVideoAppearance = TripVideoAppearance.AUTO,
) {
    fun toSettings(): VideoExportSettings = VideoExportSettings(
        aspectRatio = aspectRatio,
        respectsSafeArea = respectsSafeArea,
        isFlyover = flyover,
        speed = PlaybackSettings.normalizeSpeed(speed),
    )

    companion object {
        fun fromSettings(
            settings: VideoExportSettings,
            appearance: TripVideoAppearance = TripVideoAppearance.AUTO,
        ): TripVideoExportConfig = TripVideoExportConfig(
            aspectRatio = settings.aspectRatio,
            respectsSafeArea = settings.respectsSafeArea,
            flyover = settings.isFlyover,
            speed = PlaybackSettings.normalizeSpeed(settings.speed),
            appearance = appearance,
        )
    }
}

/** 自动生成的视频章节目录项（对齐 Web 导出章节文件与 iOS `TripVideoChapter`）。 */
data class TripVideoChapter(val id: String, val seconds: Int, val title: String) {
    val timestamp: String
        get() {
            val safeSeconds = seconds.coerceAtLeast(0)
            val mins = safeSeconds / 60
            val secs = safeSeconds % 60
            return String.format(Locale.ROOT, "%02d:%02d", mins, secs)
        }

    val formattedLine: String
        get() = "$timestamp $title"
}

/** 导出流水线的阶段状态。 */
sealed interface TripVideoExportPhase {
    data class PreparingMedia(val loaded: Int, val total: Int) : TripVideoExportPhase
    data object PreparingMap : TripVideoExportPhase
    data class Rendering(val frame: Int, val totalFrames: Int) : TripVideoExportPhase
    data object Finishing : TripVideoExportPhase
}

/** 导出进度快照（包含阶段、归一化进度与降采样预览帧）。 */
data class TripVideoExportProgress(
    val phase: TripVideoExportPhase,
    val fraction: Double,
    val previewBitmap: Bitmap? = null,
)

/** 导出底图实际使用的层级（用于诊断与结果展示）。 */
enum class BasemapTier {
    MAPBOX_3D_SNAPSHOT,
    MAPBOX_RASTER_TILES,
    VECTOR_FOOTPRINT,
}

/** 导出成功产出的本地 MP4 结果与元信息。 */
data class TripVideoExportResult(
    val outputFile: File,
    val width: Int,
    val height: Int,
    val durationSeconds: Double,
    val fileSizeBytes: Long,
    val chapters: List<TripVideoChapter>,
    val tripTitle: String,
    val basemapTier: BasemapTier,
    val used3DFlyover: Boolean,
) {
    val usedMapboxTiles: Boolean
        get() = basemapTier != BasemapTier.VECTOR_FOOTPRINT

    val usedMapbox3D: Boolean
        get() = basemapTier == BasemapTier.MAPBOX_3D_SNAPSHOT

    val formattedDuration: String
        get() {
            val total = max(1, durationSeconds.roundToInt())
            return String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60)
        }

    val chapterCopyText: String
        get() = chapters.joinToString(separator = "\n") { it.formattedLine }
}

/** 导出过程中可区分处理的领域错误。 */
sealed class TripVideoExportException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class EmptyTrip : TripVideoExportException("Empty trip")
    class Cancelled : TripVideoExportException("Export cancelled")
    class EncoderInitFailed(detail: String, cause: Throwable? = null) : TripVideoExportException(detail, cause)
    class EncodingFailed(detail: String, cause: Throwable? = null) : TripVideoExportException(detail, cause)
    class SaveFailed(detail: String, cause: Throwable? = null) : TripVideoExportException(detail, cause)
}

/** 确定性视频时间轴上的单段幻灯片窗口。 */
data class TripVideoTimelineSegment(
    val slide: PlaybackSlide,
    val startTimeSec: Double,
    val durationSec: Double,
    val arrivalDelaySec: Double,
    val arrivalLegIndex: Int?,
) {
    val endTimeSec: Double
        get() = startTimeSec + durationSec
}

/** 确定性 30fps 导出计划（由 [TripVideoPlanBuilder.build] 一次性计算）。 */
data class TripVideoPlan(
    val trip: TripDTO,
    val spaceName: String,
    val isOrganization: Boolean,
    val tripColorHex: String,
    val stops: List<PlaybackStop>,
    val legs: List<PlaybackLeg>,
    val covers: List<MediaDTO>,
    val plannedRoute: List<LatLng>,
    val stopBaseRoutes: List<List<LatLng>>,
    val segments: List<TripVideoTimelineSegment>,
    val chapters: List<TripVideoChapter>,
    val totalDurationSec: Double,
    val summaryStats: List<PlaybackSummaryStat>,
    val dateRangeText: String,
) {
    val totalFrames: Int
        get() = max(FPS, (totalDurationSec * FPS).roundToInt())

    val totalDurationUs: Long
        get() = totalFrames * 1_000_000L / FPS

    companion object {
        const val FPS: Int = 30
    }
}
