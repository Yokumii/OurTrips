package cn.yokumi.ourtrips.core.data.preferences

import java.util.Calendar

/** 底图样式，与 Web (`MAP_STYLES`) 和 iOS (`MapStyleOption`) 保持一致。 */
enum class MapStyleOption(val storageValue: String) {
    STANDARD("standard"),
    FADED("faded"),
    MONOCHROME("monochrome"),
    CLASSIC("classic"),
    ;

    /** Standard 3D 样式支持光照、3D 图层开关与随缩放倾斜；经典 2D 样式不支持。 */
    val isStandard3D: Boolean
        get() = this != CLASSIC

    companion object {
        fun fromStorageValue(value: String?): MapStyleOption =
            entries.firstOrNull { it.storageValue == value } ?: STANDARD
    }
}

/** 经解析后的 Mapbox Standard 具体光照预设。 */
enum class ResolvedMapLight(val presetValue: String) {
    DAY("day"),
    DAWN("dawn"),
    DUSK("dusk"),
    NIGHT("night"),
    ;

    val isDark: Boolean
        get() = this == DUSK || this == NIGHT
}

/** 地图光照模式，与 Web (`MAP_LIGHTS`) 和 iOS (`MapLightOption`) 保持一致。 */
enum class MapLightOption(val storageValue: String) {
    AUTO("auto"),
    TIME("time"),
    DAY("day"),
    DAWN("dawn"),
    DUSK("dusk"),
    NIGHT("night"),
    ;

    /** 按系统深浅色或当前小时解析为具体的 Mapbox Standard 光照预设。 */
    fun resolve(systemDark: Boolean, hourOfDay: Int = MapSettings.currentHourOfDay()): ResolvedMapLight = when (this) {
        AUTO -> if (systemDark) ResolvedMapLight.NIGHT else ResolvedMapLight.DAY

        TIME -> when (hourOfDay) {
            in 5..6 -> ResolvedMapLight.DAWN
            in 7..17 -> ResolvedMapLight.DAY
            in 18..19 -> ResolvedMapLight.DUSK
            else -> ResolvedMapLight.NIGHT
        }

        DAY -> ResolvedMapLight.DAY

        DAWN -> ResolvedMapLight.DAWN

        DUSK -> ResolvedMapLight.DUSK

        NIGHT -> ResolvedMapLight.NIGHT
    }

    companion object {
        fun fromStorageValue(value: String?): MapLightOption = entries.firstOrNull { it.storageValue == value } ?: AUTO
    }
}

/** 地图投影方式，与 Web (`MAP_PROJECTIONS`) 和 iOS (`MapProjectionOption`) 保持一致。 */
enum class MapProjectionOption(val storageValue: String) {
    GLOBE("globe"),
    MERCATOR("mercator"),
    ;

    companion object {
        fun fromStorageValue(value: String?): MapProjectionOption =
            entries.firstOrNull { it.storageValue == value } ?: GLOBE
    }
}

/**
 * 地图外观与图层设置，与 Web 和 iOS `MapSettings` 一一对应。
 */
data class MapSettings(
    val style: MapStyleOption = MapStyleOption.STANDARD,
    val light: MapLightOption = MapLightOption.AUTO,
    val showBuildings: Boolean = true,
    val showRoads: Boolean = true,
    val showPOIs: Boolean = false,
    val showTransit: Boolean = false,
    val showLandmarks: Boolean = false,
    val autoTilt: Boolean = true,
    val projection: MapProjectionOption = MapProjectionOption.GLOBE,
    val showRoutes: Boolean = true,
    val showFog: Boolean = false,
) {
    /** 地图画布本身是否为深色（用于迷雾墨色对比与悬浮控件明暗自适应）。 */
    fun isMapDark(systemDark: Boolean, hourOfDay: Int = currentHourOfDay()): Boolean {
        if (!style.isStandard3D || light == MapLightOption.AUTO) {
            return systemDark
        }
        return light.resolve(systemDark = systemDark, hourOfDay = hourOfDay).isDark
    }

    /**
     * 按缩放级别计算目标俯仰角（精确对齐 Web `basemap.ts` 与 iOS `MapSettings.targetPitch`）：
     * `[3→0, 6→20, 9→40, 13→50]` 分段线性插值；经典 2D 或关闭自动倾斜时始终为 `0.0`。
     */
    fun targetPitch(zoom: Double): Double {
        if (!style.isStandard3D || !autoTilt) return 0.0
        if (zoom <= PITCH_STOPS.first().first) return PITCH_STOPS.first().second
        if (zoom >= PITCH_STOPS.last().first) return PITCH_STOPS.last().second

        for (index in 1 until PITCH_STOPS.size) {
            val (lowZoom, lowPitch) = PITCH_STOPS[index - 1]
            val (highZoom, highPitch) = PITCH_STOPS[index]
            if (zoom <= highZoom) {
                val share = ((zoom - lowZoom) / (highZoom - lowZoom)).coerceIn(0.0, 1.0)
                return lowPitch + (highPitch - lowPitch) * share
            }
        }
        return PITCH_STOPS.last().second
    }

    companion object {
        val Default = MapSettings()

        private val PITCH_STOPS: List<Pair<Double, Double>> = listOf(
            3.0 to 0.0,
            6.0 to 20.0,
            9.0 to 40.0,
            13.0 to 50.0,
        )

        fun currentHourOfDay(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    }
}
