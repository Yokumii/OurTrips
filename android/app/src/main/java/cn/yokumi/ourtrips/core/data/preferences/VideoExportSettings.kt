package cn.yokumi.ourtrips.core.data.preferences

/** 回放导出视频画幅比例（对齐 iOS `TripVideoAspectRatio`）。 */
enum class VideoExportAspectRatio(val storageValue: String, val width: Int, val height: Int, val fileSuffix: String) {
    PORTRAIT(
        storageValue = "portrait",
        width = 1080,
        height = 1920,
        fileSuffix = "portrait",
    ),
    LANDSCAPE(
        storageValue = "landscape",
        width = 1920,
        height = 1080,
        fileSuffix = "landscape",
    ),
    ;

    val resolutionLabel: String
        get() = "$width×$height"

    val isPortrait: Boolean
        get() = this == PORTRAIT

    companion object {
        fun fromStorageValue(value: String?): VideoExportAspectRatio =
            entries.firstOrNull { it.storageValue == value } ?: PORTRAIT
    }
}

/** 回放视频导出偏好（画幅、竖屏短视频安全区、3D 飞越视角与导出倍速；与 iOS 持久化键对齐）。 */
data class VideoExportSettings(
    val aspectRatio: VideoExportAspectRatio = VideoExportAspectRatio.PORTRAIT,
    val respectsSafeArea: Boolean = true,
    val isFlyover: Boolean = false,
    val speed: Double = PlaybackSettings.DEFAULT_SPEED,
) {
    companion object {
        val Default: VideoExportSettings = VideoExportSettings()
    }
}
