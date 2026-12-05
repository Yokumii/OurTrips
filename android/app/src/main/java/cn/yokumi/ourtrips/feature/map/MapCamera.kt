package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.LatLng

/** 地图相机指令：聚焦地点、适配一组点的范围、定位到当前位置或回到初始视图。 */
sealed interface MapCameraTarget {
    data class Place(val target: LatLng) : MapCameraTarget
    data class RouteBounds(val points: List<LatLng>) : MapCameraTarget
    data class UserLocation(val target: LatLng) : MapCameraTarget
    data object FitAll : MapCameraTarget
}

/** 相机指令的生效序号：递增后由地图组件应用对应目标。 */
data class MapCameraRequest(val revision: Int, val target: MapCameraTarget)
