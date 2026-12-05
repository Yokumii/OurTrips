package cn.yokumi.ourtrips.core.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Hotel
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Train
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import cn.yokumi.ourtrips.R

/** 账单内置分类的图标与多语言文案映射；自定义分类回退为原值与收据图标。 */
internal object BillCategoryUi {
    val builtIn: List<String> = listOf("餐饮", "交通", "住宿", "门票", "购物", "体验", "其他")

    fun iconFor(category: String): ImageVector = when (category) {
        "餐饮" -> Icons.Outlined.Restaurant
        "交通" -> Icons.Outlined.Train
        "住宿" -> Icons.Outlined.Hotel
        "门票" -> Icons.Outlined.ConfirmationNumber
        "购物" -> Icons.Outlined.ShoppingBag
        "体验" -> Icons.Outlined.AutoAwesome
        else -> Icons.AutoMirrored.Outlined.ReceiptLong
    }

    @StringRes
    fun labelResFor(category: String): Int? = when (category) {
        "餐饮" -> R.string.bill_category_food
        "交通" -> R.string.bill_category_transport
        "住宿" -> R.string.bill_category_lodging
        "门票" -> R.string.bill_category_tickets
        "购物" -> R.string.bill_category_shopping
        "体验" -> R.string.bill_category_experience
        "其他", "" -> R.string.bill_category_other
        else -> null
    }

    @Composable
    fun displayName(category: String): String = labelResFor(category)?.let { stringResource(it) } ?: category
}
