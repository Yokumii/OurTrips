package cn.yokumi.ourtrips.core.designsystem

import androidx.compose.ui.graphics.Color

/**
 * 解析 "#RRGGBB" 十六进制颜色，行为与 iOS 的 Color(hexString:) 一致：
 * 去掉前导 "#" 后必须是恰好 6 位十六进制，否则返回 [fallback]。
 */
fun parseHexColor(raw: String, fallback: Color): Color {
    val hex = raw.trim().removePrefix("#")
    if (hex.length != 6) return fallback
    val value = hex.toULongOrNull(16) ?: return fallback
    return Color((0xFF000000UL or value).toLong())
}
