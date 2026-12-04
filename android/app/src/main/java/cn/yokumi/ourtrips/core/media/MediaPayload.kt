package cn.yokumi.ourtrips.core.media

import android.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import com.caverock.androidsvg.SVG
import kotlin.math.roundToInt

/** 已解码的媒体载荷：位图或 SVG。 */
sealed interface MediaPayload {
    data class Image(val bitmap: ImageBitmap) : MediaPayload
    data class Svg(val markup: String) : MediaPayload
}

private const val DEFAULT_SVG_SIZE_PX = 512f
private const val MAX_SVG_DIMENSION_PX = 1280f

internal data class SvgRenderSize(val width: Int, val height: Int)

/**
 * 推导 SVG 固有尺寸（优先文档宽高，其次 viewBox，最后兜底 512×512），
 * 再按屏幕密度等比计算目标光栅尺寸并限制长边上限。
 */
internal fun resolveSvgRenderSize(
    docWidth: Float?,
    docHeight: Float?,
    viewBoxWidth: Float?,
    viewBoxHeight: Float?,
    density: Float,
    maxDimensionPx: Float = MAX_SVG_DIMENSION_PX,
): SvgRenderSize {
    val validDocWidth = docWidth?.takeIf { it.isFinite() && it > 0f }
    val validDocHeight = docHeight?.takeIf { it.isFinite() && it > 0f }
    val validViewBoxWidth = viewBoxWidth?.takeIf { it.isFinite() && it > 0f }
    val validViewBoxHeight = viewBoxHeight?.takeIf { it.isFinite() && it > 0f }

    val (intrinsicWidth, intrinsicHeight) = when {
        validDocWidth != null && validDocHeight != null -> validDocWidth to validDocHeight

        validDocWidth != null && validViewBoxWidth != null && validViewBoxHeight != null ->
            validDocWidth to (validDocWidth * validViewBoxHeight / validViewBoxWidth)

        validDocHeight != null && validViewBoxWidth != null && validViewBoxHeight != null ->
            (validDocHeight * validViewBoxWidth / validViewBoxHeight) to validDocHeight

        validViewBoxWidth != null && validViewBoxHeight != null -> validViewBoxWidth to validViewBoxHeight

        else -> (validDocWidth ?: DEFAULT_SVG_SIZE_PX) to (validDocHeight ?: DEFAULT_SVG_SIZE_PX)
    }

    val safeDensity = density.takeIf { it.isFinite() && it > 0f } ?: 1f
    val scaledWidth = intrinsicWidth * safeDensity
    val scaledHeight = intrinsicHeight * safeDensity
    val longestEdge = maxOf(scaledWidth, scaledHeight)
    val clampScale = if (longestEdge > maxDimensionPx) maxDimensionPx / longestEdge else 1f

    return SvgRenderSize(
        width = (scaledWidth * clampScale).roundToInt().coerceAtLeast(1),
        height = (scaledHeight * clampScale).roundToInt().coerceAtLeast(1),
    )
}

/**
 * SVG markup → 位图：
 * 补齐缺失的 viewBox 并将文档宽高对齐到目标画布尺寸，避免固定宽高的 SVG 在高密度画布上仅绘制到左上角。
 */
internal fun decodeSvgBitmap(markup: String, density: Float): ImageBitmap? = runCatching {
    val svg = SVG.getFromString(markup) ?: return@runCatching null
    val viewBox = svg.documentViewBox
    val docWidth = svg.documentWidth.takeIf { it > 0f }
    val docHeight = svg.documentHeight.takeIf { it > 0f }
    val viewBoxWidth = viewBox?.width()?.takeIf { it > 0f }
    val viewBoxHeight = viewBox?.height()?.takeIf { it > 0f }

    val target = resolveSvgRenderSize(
        docWidth = docWidth,
        docHeight = docHeight,
        viewBoxWidth = viewBoxWidth,
        viewBoxHeight = viewBoxHeight,
        density = density,
    )

    if (viewBoxWidth == null || viewBoxHeight == null) {
        svg.setDocumentViewBox(
            0f,
            0f,
            docWidth ?: DEFAULT_SVG_SIZE_PX,
            docHeight ?: DEFAULT_SVG_SIZE_PX,
        )
    }
    svg.setDocumentWidth(target.width.toFloat())
    svg.setDocumentHeight(target.height.toFloat())

    val bitmap = createBitmap(target.width, target.height)
    svg.renderToCanvas(Canvas(bitmap))
    bitmap.asImageBitmap()
}.getOrNull()
