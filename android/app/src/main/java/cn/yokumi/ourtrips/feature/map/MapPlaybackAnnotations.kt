package cn.yokumi.ourtrips.feature.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.ui.RouteModeUi

/** 逐站回放地图上随路径移动的交通工具圆标（Mapbox 与离线矢量图共用）。 */
@Composable
internal fun PlaybackVehicleHeadBadge(mode: RouteMode, colorHex: String, modifier: Modifier = Modifier) {
    val accent = parseHexColor(colorHex, fallback = YearPaletteDefaultColor)
    Surface(
        shape = CircleShape,
        color = accent,
        border = BorderStroke(2.dp, Color.White),
        shadowElevation = 6.dp,
        tonalElevation = 0.dp,
        modifier = modifier.size(28.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = RouteModeUi.iconFor(mode),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** 逐站回放地图上当前站的悬浮地名胶囊（Mapbox 与离线矢量图共用）。 */
@Composable
internal fun PlaybackPlaceLabelPill(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 6.dp,
        tonalElevation = 0.dp,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}
