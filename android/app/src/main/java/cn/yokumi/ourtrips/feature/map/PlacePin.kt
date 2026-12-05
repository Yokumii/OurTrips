package cn.yokumi.ourtrips.feature.map

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Museum
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO

/**
 * 地点地图标记，对齐 iOS `PlacePinView` 与 DESIGN.md `.map-pin`：
 * - 有封面照时渲染 40×40dp 白色圆角相框 + 年份色圆点；
 * - 无封面照时渲染 32dp 年份色分类圆形图标；
 * - 超过 1 条记录时显示右下角等宽数字徽章；
 * - 底部展示半透明地点名称胶囊。
 */
@Composable
internal fun PlacePin(
    place: PlaceDTO,
    coverMedia: MediaDTO?,
    momentCount: Int,
    accentColor: Color,
    isSelected: Boolean,
    isDimmed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
) {
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.14f else 1.0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "placePinScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (isDimmed) 0.3f else 1.0f,
        animationSpec = tween(durationMillis = 180),
        label = "placePinAlpha",
    )
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
            .scale(scale)
            .alpha(alpha)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            if (coverMedia != null) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Box(
                        modifier = Modifier
                            .shadow(
                                elevation = if (isSelected) 8.dp else 4.dp,
                                shape = RoundedCornerShape(11.dp),
                            )
                            .background(Color.White, RoundedCornerShape(11.dp))
                            .padding(2.5.dp),
                    ) {
                        AuthenticatedMediaImage(
                            path = coverMedia.thumbUrl,
                            mimeTypeHint = coverMedia.mimeType,
                            contentDescription = place.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.5.dp)),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .offset(x = 3.dp, y = (-3).dp)
                            .size(11.dp)
                            .background(accentColor, CircleShape)
                            .border(2.dp, Color.White, CircleShape),
                    )
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .shadow(elevation = if (isSelected) 7.dp else 4.dp, shape = CircleShape)
                        .size(32.dp)
                        .background(accentColor, CircleShape)
                        .border(2.dp, Color.White, CircleShape),
                ) {
                    Icon(
                        imageVector = placeKindIcon(place.kind),
                        contentDescription = place.name,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (momentCount > 1) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = 5.dp, y = 4.dp)
                        .background(MaterialTheme.colorScheme.onSurface, CircleShape)
                        .border(1.5.dp, Color.White, CircleShape)
                        .padding(horizontal = 4.5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = momentCount.toString(),
                        color = MaterialTheme.colorScheme.background,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 12.sp,
                    )
                }
            }
        }

        if (showLabel) {
            Text(
                text = place.name,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 118.dp)
                    .shadow(elevation = 2.dp, shape = RoundedCornerShape(5.dp))
                    .background(
                        MaterialTheme.colorScheme.background.copy(alpha = 0.9f),
                        RoundedCornerShape(5.dp),
                    )
                    .border(
                        0.5.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                        RoundedCornerShape(5.dp),
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** 将后端内置 `place.kind` 映射为 Material 图标（对齐 iOS `BuiltInPlaceKind.sfSymbol`）。 */
internal fun placeKindIcon(rawKind: String): ImageVector = when (rawKind) {
    "spot" -> Icons.Filled.CameraAlt
    "restaurant" -> Icons.Filled.Restaurant
    "cafe" -> Icons.Filled.LocalCafe
    "hotel" -> Icons.Filled.Hotel
    "station" -> Icons.Filled.Train
    "airport" -> Icons.Filled.Flight
    "park" -> Icons.Filled.Park
    "museum" -> Icons.Filled.Museum
    "shop" -> Icons.Filled.ShoppingBag
    "city" -> Icons.Filled.LocationCity
    else -> Icons.Filled.Place
}
