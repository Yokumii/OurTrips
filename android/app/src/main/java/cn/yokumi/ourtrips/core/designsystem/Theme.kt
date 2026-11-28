package cn.yokumi.ourtrips.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

// DESIGN.md 要求主操作使用墨色、前景与背景互换，
// 所以这里由中性的「墨色」token 承担 primary 角色，而不是饱和的品牌色。
private val LightColorScheme = lightColorScheme(
    primary = Ink,
    onPrimary = PaperBackground,
    secondary = InkSecondary,
    onSecondary = PaperBackground,
    tertiary = InkTertiary,
    onTertiary = PaperBackground,
    background = PaperBackground,
    onBackground = Ink,
    surface = PaperSurface,
    onSurface = Ink,
    surfaceVariant = PaperInlineFill,
    onSurfaceVariant = InkSecondary,
    outline = PaperBorder,
    outlineVariant = PaperBorder,
    error = Danger,
)

private val DarkColorScheme = darkColorScheme(
    primary = CharcoalInk,
    onPrimary = CharcoalBackground,
    secondary = CharcoalInkSecondary,
    onSecondary = CharcoalBackground,
    tertiary = CharcoalInkTertiary,
    onTertiary = CharcoalBackground,
    background = CharcoalBackground,
    onBackground = CharcoalInk,
    surface = CharcoalSurface,
    onSurface = CharcoalInk,
    surfaceVariant = CharcoalInlineFill,
    onSurfaceVariant = CharcoalInkSecondary,
    outline = CharcoalBorder,
    outlineVariant = CharcoalBorder,
    error = Danger,
)

@Composable
fun OurTripsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        content = content,
    )
}
