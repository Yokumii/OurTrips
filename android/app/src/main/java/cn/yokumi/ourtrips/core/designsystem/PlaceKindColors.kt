package cn.yokumi.ourtrips.core.designsystem

import androidx.compose.ui.graphics.Color

// 地点分类徽章配色（对齐 iOS `OTTheme.colorForPlaceKind`）。
private val PlaceKindRestaurant = Color(0xFFEA580C)
private val PlaceKindCafeLight = Color(0xFF92400E)
private val PlaceKindCafeDark = Color(0xFFB45309)
private val PlaceKindHotel = Color(0xFF7C3AED)
private val PlaceKindTransit = Color(0xFF2563EB)
private val PlaceKindPark = Color(0xFF15803D)
private val PlaceKindMuseum = Color(0xFF0891B2)
private val PlaceKindShop = Color(0xFFDB2777)
private val PlaceKindCity = Color(0xFF4F46E5)
private val PlaceKindDefaultDark = Color(0xFF3F3F3C)

/** 按后端 `place.kind` 返回语义徽章底色（白字可读）。 */
fun placeKindBadgeColor(rawKind: String, darkTheme: Boolean): Color = when (rawKind) {
    "restaurant" -> PlaceKindRestaurant
    "cafe" -> if (darkTheme) PlaceKindCafeDark else PlaceKindCafeLight
    "hotel" -> PlaceKindHotel
    "station", "airport" -> PlaceKindTransit
    "park" -> PlaceKindPark
    "museum" -> PlaceKindMuseum
    "shop" -> PlaceKindShop
    "city" -> PlaceKindCity
    else -> if (darkTheme) PlaceKindDefaultDark else Ink
}
