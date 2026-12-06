package cn.yokumi.ourtrips.feature.root

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.BrandIcon
import cn.yokumi.ourtrips.core.designsystem.BrandIconStyle
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.brandBadgeShape
import cn.yokumi.ourtrips.core.designsystem.isSystemReducedMotion

private val LAUNCH_BADGE_SIZE = 82.dp
private val SplashCobaltGlow = Color(0xFF3B82F6)
private val SplashEmeraldGlow = Color(0xFF10B981)

/**
 * 启动闪屏：暖纸/炭墨大气光晕 + Orbit 品牌图标律动 + 渐隐副标题，
 * 完整对齐 iOS `BootSplashView`。
 */
@Composable
internal fun LaunchScreen(modifier: Modifier = Modifier, showSyncCaption: Boolean = true) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { isSystemReducedMotion(context) }
    var appeared by remember { mutableStateOf(reduceMotion) }

    LaunchedEffect(reduceMotion) {
        if (!reduceMotion) {
            appeared = true
        }
    }

    val badgeScale by animateFloatAsState(
        targetValue = if (appeared || reduceMotion) 1f else 0.88f,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessLow,
        ),
        label = "launchBadgeScale",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (appeared || reduceMotion) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "launchContentAlpha",
    )
    val captionOffsetY by animateDpAsState(
        targetValue = if (appeared || reduceMotion) 0.dp else 8.dp,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessLow,
        ),
        label = "launchCaptionOffset",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (appeared || reduceMotion) 1f else 0f,
        animationSpec = tween(durationMillis = 520),
        label = "launchGlowAlpha",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                // 呼应 AppIcon 与 AuthScreen 的柔和冷暖大气光晕
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SplashCobaltGlow.copy(alpha = 0.08f * glowAlpha),
                            Color.Transparent,
                        ),
                        center = Offset(size.width, 0f),
                        radius = size.maxDimension * 0.72f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SplashEmeraldGlow.copy(alpha = 0.07f * glowAlpha),
                            Color.Transparent,
                        ),
                        center = Offset(0f, size.height),
                        radius = size.maxDimension * 0.72f,
                    ),
                )
            }
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BrandIcon(
                size = LAUNCH_BADGE_SIZE,
                style = BrandIconStyle.Badge,
                animated = true,
                looping = true,
                modifier = Modifier
                    .scale(badgeScale)
                    .alpha(contentAlpha)
                    .shadow(
                        elevation = 16.dp,
                        shape = brandBadgeShape(LAUNCH_BADGE_SIZE),
                        ambientColor = Color.Black.copy(alpha = 0.22f),
                        spotColor = Color.Black.copy(alpha = 0.26f),
                    ),
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .alpha(contentAlpha)
                    .offset(y = captionOffsetY),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp,
                    color = MaterialTheme.colorScheme.onBackground,
                )

                AnimatedContent(
                    targetState = showSyncCaption,
                    transitionSpec = {
                        fadeIn(tween(240)) togetherWith fadeOut(tween(180))
                    },
                    label = "launchCaptionTransition",
                ) { syncing ->
                    Text(
                        text = stringResource(
                            if (syncing) R.string.launch_syncing else R.string.launch_tagline,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LaunchScreenLightPreview() {
    OurTripsTheme {
        LaunchScreen(showSyncCaption = false)
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LaunchScreenDarkPreview() {
    OurTripsTheme {
        LaunchScreen(showSyncCaption = true)
    }
}
