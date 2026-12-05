package cn.yokumi.ourtrips.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 编辑风语义扩展色板（对齐 DESIGN.md 与 iOS `OTTheme`）：
 * 补充 Material 3 `ColorScheme` 未区分的半透明玻璃层、聊天气泡底色与自适应语义状态色。
 */
@Immutable
data class OurTripsColors(
    val isDark: Boolean,
    val inlineFill: Color,
    val bubbleFill: Color,
    val glass: Color,
    val glassBorder: Color,
    val accent: Color,
    val good: Color,
    val warn: Color,
    val danger: Color,
    val goodFill: Color,
    val warnFill: Color,
)

private val LightOurTripsColors = OurTripsColors(
    isDark = false,
    inlineFill = PaperInlineFill,
    bubbleFill = PaperBubbleFill,
    glass = PaperGlass,
    glassBorder = PaperGlassBorder,
    accent = AccentLight,
    good = Good,
    warn = Warn,
    danger = Danger,
    goodFill = Good,
    warnFill = Warn,
)

private val DarkOurTripsColors = OurTripsColors(
    isDark = true,
    inlineFill = CharcoalInlineFill,
    bubbleFill = CharcoalBubbleFill,
    glass = CharcoalGlass,
    glassBorder = CharcoalGlassBorder,
    accent = AccentDark,
    good = GoodDark,
    warn = WarnDark,
    danger = DangerDark,
    goodFill = GoodFillDark,
    warnFill = WarnFillDark,
)

val LocalOurTripsColors = staticCompositionLocalOf { LightOurTripsColors }

/**
 * 完整覆写 Material 3 全部 36 个颜色角色，并关闭 `surfaceTint`：
 * 避免任何未覆写的 `secondaryContainer` / `surfaceContainer*` 回退到 Material 3 默认紫色调色板。
 */
private val LightColorScheme = lightColorScheme(
    primary = Ink,
    onPrimary = PaperBackground,
    primaryContainer = PaperBubbleFill,
    onPrimaryContainer = Ink,
    inversePrimary = PaperBackground,
    secondary = InkSecondary,
    onSecondary = PaperBackground,
    secondaryContainer = PaperBubbleFill,
    onSecondaryContainer = Ink,
    tertiary = InkTertiary,
    onTertiary = PaperBackground,
    tertiaryContainer = PaperInlineFill,
    onTertiaryContainer = InkSecondary,
    background = PaperBackground,
    onBackground = Ink,
    surface = PaperSurface,
    onSurface = Ink,
    surfaceVariant = PaperInlineFill,
    onSurfaceVariant = InkSecondary,
    surfaceTint = Color.Transparent,
    inverseSurface = Ink,
    inverseOnSurface = PaperBackground,
    error = Danger,
    onError = PaperSurface,
    errorContainer = PaperErrorSurface,
    onErrorContainer = Danger,
    outline = PaperBorder,
    outlineVariant = PaperBorder,
    scrim = Color(0x52000000),
    surfaceBright = PaperSurface,
    surfaceDim = PaperInlineFill,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = PaperBackground,
    surfaceContainer = PaperBackground,
    surfaceContainerHigh = PaperInlineFill,
    surfaceContainerHighest = PaperBubbleFill,
)

private val DarkColorScheme = darkColorScheme(
    primary = CharcoalInk,
    onPrimary = CharcoalBackground,
    primaryContainer = CharcoalBubbleFill,
    onPrimaryContainer = CharcoalInk,
    inversePrimary = CharcoalBackground,
    secondary = CharcoalInkSecondary,
    onSecondary = CharcoalBackground,
    secondaryContainer = CharcoalBubbleFill,
    onSecondaryContainer = CharcoalInk,
    tertiary = CharcoalInkTertiary,
    onTertiary = CharcoalBackground,
    tertiaryContainer = CharcoalInlineFill,
    onTertiaryContainer = CharcoalInkSecondary,
    background = CharcoalBackground,
    onBackground = CharcoalInk,
    surface = CharcoalSurface,
    onSurface = CharcoalInk,
    surfaceVariant = CharcoalInlineFill,
    onSurfaceVariant = CharcoalInkSecondary,
    surfaceTint = Color.Transparent,
    inverseSurface = CharcoalInk,
    inverseOnSurface = CharcoalBackground,
    error = DangerDark,
    onError = CharcoalBackground,
    errorContainer = CharcoalErrorSurface,
    onErrorContainer = DangerDark,
    outline = CharcoalBorder,
    outlineVariant = CharcoalBorder,
    scrim = Color(0x73000000),
    surfaceBright = CharcoalBubbleFill,
    surfaceDim = CharcoalBackground,
    surfaceContainerLowest = CharcoalBackground,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = CharcoalSurface,
    surfaceContainerHigh = CharcoalInlineFill,
    surfaceContainerHighest = CharcoalBubbleFill,
)

object OurTripsThemeDefaults {
    val colors: OurTripsColors
        @Composable
        @ReadOnlyComposable
        get() = LocalOurTripsColors.current
}

@Composable
fun OurTripsTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val extendedColors = if (darkTheme) DarkOurTripsColors else LightOurTripsColors
    CompositionLocalProvider(LocalOurTripsColors provides extendedColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = OurTripsTypography,
            content = content,
        )
    }
}
