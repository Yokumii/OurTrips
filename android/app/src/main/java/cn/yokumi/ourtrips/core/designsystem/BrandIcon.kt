package cn.yokumi.ourtrips.core.designsystem

import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * OurTrips "Orbit" 品牌图标样式：
 * - [Badge]：暖炭底深色圆角徽章，与桌面图标一致；
 * - [Mark]：无底框全彩双轨图标，随深浅主题自适应轨道墨色；
 * - [Monochrome]：单色自适应字形，用于水印、页脚署名等紧凑场景。
 */
enum class BrandIconStyle {
    Badge,
    Mark,
    Monochrome,
}

private val OrbitBadgeBgStart = Color(0xFF2A2824)
private val OrbitBadgeBgEnd = Color(0xFF161513)
private val OrbitBadgeArc = Color(0xFFF6F5F0)
private val OrbitBadgeHole = Color(0xFF1A1916)
private val OrbitEmerald = Color(0xFF10B981)
private val OrbitSky = Color(0xFF38BDF8)
private val OrbitCobalt = Color(0xFF3B82F6)
private val OrbitSettleEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val OrbitLoopTurnEasing = CubicBezierEasing(0.65f, 0.0f, 0.35f, 1.0f)

private const val BRAND_BADGE_CORNER_RATIO = 0.225f
private const val LOOP_CYCLE_MS = 2350

/** 返回与 [BrandIconStyle.Badge] 匹配的连续圆角形状，便于外层叠加阴影或描边。 */
fun brandBadgeShape(size: Dp): RoundedCornerShape = RoundedCornerShape(size * BRAND_BADGE_CORNER_RATIO)

/**
 * OurTrips "Orbit" 矢量品牌图标：
 * 两段错落圆弧勾勒字母「O」，由翡翠绿至钴蓝的共享旅程 S 曲线连通两枚同行路标点。
 *
 * 动画模式（自动响应系统「移除动画」无障碍设置）：
 * - `animated = true, looping = false`：入场编排 —— 轨道弧与路标点绽放，旅程曲线描边贯通，
 *   随后完成一次柔和的 360° 轨道旋转并定格在标准姿态；
 * - `animated = true, looping = true`：基于 `rememberInfiniteTransition` 的克制律动循环，
 *   适合启动闪屏与空间同步等待态（且不会阻塞 Compose 测试空闲检测）。
 */
@Composable
fun BrandIcon(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    style: BrandIconStyle = BrandIconStyle.Badge,
    animated: Boolean = false,
    looping: Boolean = false,
    tint: Color = LocalContentColor.current,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { isSystemReducedMotion(context) }
    val activeAnimated = animated && !reduceMotion

    val inkColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background

    val animState = rememberOrbitAnimationState(
        animated = activeAnimated,
        looping = looping,
    )

    val clipPath = remember { Path() }
    val routePath = remember { Path() }
    val routeSegmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Canvas(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics {},
    ) {
        val canvasSize = this.size.minDimension
        if (canvasSize <= 0f) return@Canvas
        val s = canvasSize / 128f
        val cornerPx = canvasSize * BRAND_BADGE_CORNER_RATIO

        val drawMark: DrawScope.() -> Unit = {
            if (style == BrandIconStyle.Badge) {
                drawBadgeBackground(canvasSize = canvasSize)
            }
            rotate(degrees = animState.orbitDegrees, pivot = center) {
                drawOrbitMark(
                    s = s,
                    sizeDp = size,
                    style = style,
                    inkColor = inkColor,
                    bgColor = bgColor,
                    monoTint = tint,
                    arcTrimEnd = animState.arcTrimEnd,
                    routeTrimStart = animState.routeTrimStart,
                    routeTrimEnd = animState.routeTrimEnd,
                    nodeScale = animState.nodeScale,
                    routePath = routePath,
                    routeSegmentPath = routeSegmentPath,
                    pathMeasure = pathMeasure,
                )
            }
            if (style == BrandIconStyle.Badge) {
                val borderStroke = maxOf(0.75.dp.toPx(), canvasSize * 0.012f)
                val inset = borderStroke / 2f
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.11f),
                    topLeft = Offset(inset, inset),
                    size = Size(canvasSize - borderStroke, canvasSize - borderStroke),
                    cornerRadius = CornerRadius(
                        (cornerPx - inset).coerceAtLeast(0f),
                        (cornerPx - inset).coerceAtLeast(0f),
                    ),
                    style = Stroke(width = borderStroke),
                )
            }
        }

        if (style == BrandIconStyle.Badge) {
            clipPath.reset()
            clipPath.addRoundRect(
                RoundRect(
                    rect = Rect(Offset.Zero, Size(canvasSize, canvasSize)),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                ),
            )
            clipPath(clipPath) {
                drawMark()
            }
        } else {
            drawMark()
        }
    }
}

private data class OrbitAnimState(
    val orbitDegrees: Float,
    val arcTrimEnd: Float,
    val routeTrimStart: Float,
    val routeTrimEnd: Float,
    val nodeScale: Float,
)

@Composable
private fun rememberOrbitAnimationState(animated: Boolean, looping: Boolean): OrbitAnimState {
    if (!animated) {
        return OrbitAnimState(
            orbitDegrees = 0f,
            arcTrimEnd = 1f,
            routeTrimStart = 0f,
            routeTrimEnd = 1f,
            nodeScale = 1f,
        )
    }

    if (looping) {
        val transition = rememberInfiniteTransition(label = "orbitBrandLoop")
        val orbitDegrees by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = LOOP_CYCLE_MS
                    0f at 0 using OrbitLoopTurnEasing
                    360f at 1050 using LinearEasing
                    360f at LOOP_CYCLE_MS
                },
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbitLoopDegrees",
        )
        val routeTrimStart by transition.animateFloat(
            initialValue = 0f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = LOOP_CYCLE_MS
                    0f at 0 using OrbitLoopTurnEasing
                    0.85f at 450 using LinearEasing
                    0f at 460 using LinearEasing
                    0f at LOOP_CYCLE_MS
                },
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbitLoopRouteStart",
        )
        val routeTrimEnd by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = LOOP_CYCLE_MS
                    1f at 0 using LinearEasing
                    1f at 450 using LinearEasing
                    0f at 460 using LinearOutSlowInEasing
                    1f at 1080 using LinearEasing
                    1f at LOOP_CYCLE_MS
                },
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbitLoopRouteEnd",
        )
        val nodeScale by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = LOOP_CYCLE_MS
                    1f at 0 using LinearEasing
                    1f at 460 using FastOutSlowInEasing
                    1.08f at 700 using LinearOutSlowInEasing
                    1f at 960 using LinearEasing
                    1f at LOOP_CYCLE_MS
                },
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbitLoopNodeScale",
        )
        return OrbitAnimState(
            orbitDegrees = orbitDegrees,
            arcTrimEnd = 1f,
            routeTrimStart = routeTrimStart,
            routeTrimEnd = routeTrimEnd,
            nodeScale = nodeScale,
        )
    }

    // 有限单次入场编排（对齐 iOS BrandIconView animated: true, looping: false）
    val orbitDegrees = remember { Animatable(-45f) }
    val arcTrimEnd = remember { Animatable(0f) }
    val routeTrimEnd = remember { Animatable(0f) }
    val nodeScale = remember { Animatable(0.55f) }

    LaunchedEffect(Unit) {
        launch {
            arcTrimEnd.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 340, easing = LinearOutSlowInEasing),
            )
        }
        launch {
            nodeScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }

        delay(140)
        launch {
            routeTrimEnd.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing),
            )
        }

        delay(220)
        launch {
            orbitDegrees.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = 720, easing = OrbitSettleEasing),
            )
        }

        delay(560)
        nodeScale.animateTo(
            targetValue = 1.08f,
            animationSpec = spring(
                dampingRatio = 0.58f,
                stiffness = Spring.StiffnessMedium,
            ),
        )
        nodeScale.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 240, easing = LinearOutSlowInEasing),
        )
    }

    return OrbitAnimState(
        orbitDegrees = orbitDegrees.value,
        arcTrimEnd = arcTrimEnd.value,
        routeTrimStart = 0f,
        routeTrimEnd = routeTrimEnd.value,
        nodeScale = nodeScale.value,
    )
}

private fun DrawScope.drawBadgeBackground(canvasSize: Float) {
    val s = canvasSize / 128f
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(OrbitBadgeBgStart, OrbitBadgeBgEnd),
            start = Offset(16f * s, 0f),
            end = Offset(112f * s, 128f * s),
        ),
        size = Size(canvasSize, canvasSize),
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(OrbitCobalt.copy(alpha = 0.26f), Color.Transparent),
            center = Offset(canvasSize * 0.80f, canvasSize * 0.22f),
            radius = canvasSize * 0.62f,
        ),
        size = Size(canvasSize, canvasSize),
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(OrbitEmerald.copy(alpha = 0.22f), Color.Transparent),
            center = Offset(canvasSize * 0.22f, canvasSize * 0.82f),
            radius = canvasSize * 0.60f,
        ),
        size = Size(canvasSize, canvasSize),
    )
}

private fun DrawScope.drawOrbitMark(
    s: Float,
    sizeDp: Dp,
    style: BrandIconStyle,
    inkColor: Color,
    bgColor: Color,
    monoTint: Color,
    arcTrimEnd: Float,
    routeTrimStart: Float,
    routeTrimEnd: Float,
    nodeScale: Float,
    routePath: Path,
    routeSegmentPath: Path,
    pathMeasure: PathMeasure,
) {
    val isMono = style == BrandIconStyle.Monochrome
    val showGuide = !isMono && sizeDp >= 24.dp
    val arcStrokeWidth = (if (isMono) 10.6f else 9.6f) * s
    val routeStrokeWidth = (if (isMono) 8.8f else 8.2f) * s

    // 1. 细腻虚线子午引导圆
    if (showGuide) {
        val guideColor = if (style == BrandIconStyle.Badge) {
            OrbitBadgeArc.copy(alpha = 0.14f)
        } else {
            inkColor.copy(alpha = 0.14f)
        }
        drawCircle(
            color = guideColor,
            radius = 34f * s,
            center = Offset(64f * s, 64f * s),
            style = Stroke(
                width = 2.0f * s,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.2f * s, 5.2f * s)),
            ),
        )
    }

    // 2. 双段错落轨道弧（构成「O」轮廓）
    val arcColor = when (style) {
        BrandIconStyle.Badge -> OrbitBadgeArc.copy(alpha = 0.96f)
        BrandIconStyle.Mark -> inkColor.copy(alpha = 0.92f)
        BrandIconStyle.Monochrome -> monoTint
    }
    val arcSweep = 114f * arcTrimEnd.coerceIn(0f, 1f)
    if (arcSweep > 0.1f) {
        val arcTopLeft = Offset(30f * s, 30f * s)
        val arcSize = Size(68f * s, 68f * s)
        val arcStroke = Stroke(width = arcStrokeWidth, cap = StrokeCap.Round)
        drawArc(
            color = arcColor,
            startAngle = 168f,
            sweepAngle = arcSweep,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = arcStroke,
        )
        drawArc(
            color = arcColor,
            startAngle = -12f,
            sweepAngle = arcSweep,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = arcStroke,
        )
    }

    // 3. 共享旅程 S 曲线
    val trimStart = routeTrimStart.coerceIn(0f, 1f)
    val trimEnd = routeTrimEnd.coerceIn(0f, 1f)
    if (trimEnd > trimStart + 0.002f) {
        routePath.reset()
        routePath.moveTo(40f * s, 88f * s)
        routePath.cubicTo(44f * s, 55f * s, 84f * s, 73f * s, 88f * s, 40f * s)

        val drawPath = if (trimStart <= 0.001f && trimEnd >= 0.999f) {
            routePath
        } else {
            pathMeasure.setPath(routePath, forceClosed = false)
            val totalLen = pathMeasure.length
            routeSegmentPath.reset()
            pathMeasure.getSegment(
                startDistance = totalLen * trimStart,
                stopDistance = totalLen * trimEnd,
                destination = routeSegmentPath,
                startWithMoveTo = true,
            )
            routeSegmentPath
        }

        val routeStroke = Stroke(width = routeStrokeWidth, cap = StrokeCap.Round)
        if (isMono) {
            drawPath(path = drawPath, color = monoTint, style = routeStroke)
        } else {
            drawPath(
                path = drawPath,
                brush = Brush.linearGradient(
                    colors = listOf(OrbitEmerald, OrbitSky, OrbitCobalt),
                    start = Offset(40f * s, 88f * s),
                    end = Offset(88f * s, 40f * s),
                ),
                style = routeStroke,
            )
        }
    }

    // 4. 起点与终点同行路标圆点
    val holeColor = if (style == BrandIconStyle.Badge) OrbitBadgeHole else bgColor
    val originCenter = Offset(40f * s, 88f * s)
    val originOuterRadius = (if (isMono) 10.5f else 10.6f) * s * nodeScale
    drawCircle(
        color = if (isMono) monoTint else OrbitEmerald,
        radius = originOuterRadius,
        center = originCenter,
    )
    if (!isMono) {
        drawCircle(
            color = holeColor,
            radius = 4.0f * s * nodeScale,
            center = originCenter,
        )
    }

    val destCenter = Offset(88f * s, 40f * s)
    val destOuterRadius = (if (isMono) 11.2f else 11.6f) * s * nodeScale
    drawCircle(
        color = if (isMono) monoTint else OrbitCobalt,
        radius = destOuterRadius,
        center = destCenter,
    )
    if (!isMono) {
        drawCircle(
            color = holeColor,
            radius = 4.4f * s * nodeScale,
            center = destCenter,
        )
    }
}

/** 读取系统全局动画缩放因子；为 0 时视为开启「减少动态效果」。 */
internal fun isSystemReducedMotion(context: Context): Boolean = try {
    val scale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
    scale <= 0f
} catch (_: Exception) {
    false
}

@Preview(showBackground = true)
@Composable
private fun BrandIconLightPreview() {
    OurTripsTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(20.dp),
        ) {
            BrandIcon(size = 64.dp, style = BrandIconStyle.Badge)
            BrandIcon(size = 52.dp, style = BrandIconStyle.Mark)
            BrandIcon(
                size = 32.dp,
                style = BrandIconStyle.Monochrome,
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BrandIconDarkPreview() {
    OurTripsTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(20.dp),
        ) {
            BrandIcon(size = 64.dp, style = BrandIconStyle.Badge)
            BrandIcon(size = 52.dp, style = BrandIconStyle.Mark)
            BrandIcon(
                size = 32.dp,
                style = BrandIconStyle.Monochrome,
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}
