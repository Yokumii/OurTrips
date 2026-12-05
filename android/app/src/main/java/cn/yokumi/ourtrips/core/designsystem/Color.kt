package cn.yokumi.ourtrips.core.designsystem

import androidx.compose.ui.graphics.Color

// 与 DESIGN.md 第 2 节及 iOS OTTheme 的色值一一对应。

// 浅色主题（Warm Paper）
val PaperBackground = Color(0xFFFDFDFC)
val PaperSurface = Color(0xFFFFFFFF)
val PaperBorder = Color(0xFFE9E9E7)
val PaperInlineFill = Color(0xFFF7F7F5)
val PaperBubbleFill = Color(0xFFF2F1EF)
val PaperGlass = Color(0xEBFFFFFF)
val PaperGlassBorder = Color(0xDDE9E9E7)
val Ink = Color(0xFF21201C)
val InkSecondary = Color(0xFF63635E)
val InkTertiary = Color(0xFF83827A)

// 深色主题（Warm Charcoal）
val CharcoalBackground = Color(0xFF111110)
val CharcoalSurface = Color(0xFF181817)
val CharcoalBorder = Color(0xFF2A2A28)
val CharcoalInlineFill = Color(0xFF1B1B19)
val CharcoalBubbleFill = Color(0xFF222220)
val CharcoalGlass = Color(0xEB181817)
val CharcoalGlassBorder = Color(0xE02F2F2C)
val CharcoalInk = Color(0xFFEEEEEC)
val CharcoalInkSecondary = Color(0xFFB5B3AD)
val CharcoalInkTertiary = Color(0xFF85837C)

// 辅助强调色（定位蓝点、今日边框、聚焦高亮，对齐 iOS OTTheme.accent）
val AccentLight = Color(0xFF2563EB)
val AccentDark = Color(0xFF3B82F6)

// 语义状态色（浅色基准 + 深色可读变体 + 高对比徽标实底）
val Good = Color(0xFF15803D)
val GoodDark = Color(0xFF4ADE80)
val GoodFillDark = Color(0xFF16803C)
val Warn = Color(0xFFD97706)
val WarnDark = Color(0xFFFBBF24)
val WarnFillDark = Color(0xFFB45309)
val Danger = Color(0xFFDC2626)
val DangerDark = Color(0xFFF87171)

// 错误提示柔和底色（暖纸/炭黑调和，替代 M3 默认高饱和粉红 errorContainer）
val PaperErrorSurface = Color(0xFFFCEEEE)
val CharcoalErrorSurface = Color(0xFF2B1616)

// 旅程封面深色兜底（用于叠白字与白色路线剪影，浅/深模式一致）
val TripCoverFallbackDark = Color(0xFF1E1D1A)
val TripCoverPlaceholder = Color(0xFF2A2925)
