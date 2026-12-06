package cn.yokumi.ourtrips.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.placeKindBadgeColor

/** 地点内置类型的图标、多语言文案与徽章底色映射（对齐 iOS `BuiltInPlaceKind`）。 */
internal object PlaceKindUi {
    val builtIn: List<String> = listOf(
        "spot",
        "restaurant",
        "cafe",
        "hotel",
        "station",
        "airport",
        "park",
        "museum",
        "shop",
        "city",
    )

    fun iconFor(rawKind: String): ImageVector = when (rawKind) {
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

    @StringRes
    fun labelResFor(rawKind: String): Int? = when (rawKind) {
        "spot" -> R.string.place_kind_spot
        "restaurant" -> R.string.place_kind_restaurant
        "cafe" -> R.string.place_kind_cafe
        "hotel" -> R.string.place_kind_hotel
        "station" -> R.string.place_kind_station
        "airport" -> R.string.place_kind_airport
        "park" -> R.string.place_kind_park
        "museum" -> R.string.place_kind_museum
        "shop" -> R.string.place_kind_shop
        "city" -> R.string.place_kind_city
        "" -> R.string.place_kind_spot
        else -> null
    }

    @Composable
    fun displayName(rawKind: String): String = labelResFor(rawKind)?.let { stringResource(it) } ?: rawKind

    @Composable
    fun badgeColor(rawKind: String): Color = placeKindBadgeColor(rawKind, darkTheme = isSystemInDarkTheme())
}
