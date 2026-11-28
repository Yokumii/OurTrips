package cn.yokumi.ourtrips.core.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import com.caverock.androidsvg.SVG
import java.io.ByteArrayInputStream

/** 已解码的媒体载荷：位图或 SVG。 */
sealed interface MediaPayload {
    data class Image(val bitmap: ImageBitmap) : MediaPayload
    data class Svg(val markup: String) : MediaPayload
}

/**
 * SVG markup → 位图；画布尺寸取 SVG 自身文档尺寸乘屏幕密度。
 */
internal fun decodeSvgBitmap(markup: String, density: Float): ImageBitmap? {
    val svg = runCatching { SVG.getFromInputStream(ByteArrayInputStream(markup.toByteArray())) }.getOrNull()
        ?: return null
    val width = (svg.documentWidth.takeIf { it > 0f } ?: 512f)
    val height = (svg.documentHeight.takeIf { it > 0f } ?: 512f)
    val bitmap = createBitmap(
        (width * density).toInt().coerceAtLeast(1),
        (height * density).toInt().coerceAtLeast(1),
    )
    svg.renderToCanvas(android.graphics.Canvas(bitmap))
    return bitmap.asImageBitmap()
}
