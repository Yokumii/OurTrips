package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.FogOfWarResult

/**
 * 地图 Tab 的纯参数绑定：状态与动作由 Hilt 接线方（根组件的内容槽）组装，
 * MapTabScreen 与 MainShell 保持纯 UI，测试可用替身。
 */
data class MapTabBindings(
    val selectedYear: Int? = null,
    val settings: MapSettings = MapSettings.Default,
    val fogResult: FogOfWarResult? = null,
    val cities: List<CityBoundary> = emptyList(),
    val onSetYear: (Int?) -> Unit = {},
    val onUpdateSettings: ((MapSettings) -> MapSettings) -> Unit = {},
    val onResetSettings: () -> Unit = {},
    val onShowMessage: (String) -> Unit = {},
)
