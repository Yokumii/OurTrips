package cn.yokumi.ourtrips.core.data.preferences

/** 矢量地图引擎的显示设置；Mapbox 专属样式字段随 Mapbox 引擎迁移时再加入。 */
data class MapSettings(
    val showRoutes: Boolean = true,
    val showFog: Boolean = false,
)
