package cn.yokumi.ourtrips.core.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Train
import androidx.compose.ui.graphics.vector.ImageVector
import cn.yokumi.ourtrips.core.model.RouteMode

/** 交通方式到 Material 图标的统一映射，供回放实时时钟胶囊与双地图引擎移动徽标复用。 */
object RouteModeUi {
    fun iconFor(mode: RouteMode): ImageVector = when (mode) {
        RouteMode.CAR -> Icons.Filled.DirectionsCar
        RouteMode.TRAIN -> Icons.Filled.Train
        RouteMode.PLANE -> Icons.Filled.Flight
        RouteMode.FERRY -> Icons.Filled.DirectionsBoat
    }
}
