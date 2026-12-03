package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO

/**
 * 地图 Tab 的纯参数绑定：状态与动作由 Hilt 接线方（根组件的内容槽）组装，
 * MapTabScreen 与 MainShell 保持纯 UI，测试可用替身。
 */
data class MapTabBindings(
    val selectedYear: Int? = null,
    val settings: MapSettings = MapSettings(),
    val fogResult: FogOfWarResult? = null,
    val cities: List<CityBoundary> = emptyList(),
    val onSetYear: (Int?) -> Unit = {},
    val onSetShowRoutes: (Boolean) -> Unit = {},
    val onSetShowFog: (Boolean) -> Unit = {},
    val computeFog: (places: List<PlaceDTO>, moments: List<MomentDTO>, trips: List<TripDTO>, year: Int?) -> Unit = { _, _, _, _ -> },
)
