package cn.yokumi.ourtrips.core.designsystem

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * 离屏 [Canvas] 渲染 OurTrips "Orbit" 单色品牌徽标：
 * 供地图截图分享卡（`MapScreenshotRenderer`）与回顾长图（`ReviewLongImageRenderer`）复用，
 * 与 Compose `BrandIcon(style = BrandIconStyle.Monochrome)` 及 iOS `BrandIconView(style: .monochrome)` 保持一致。
 */
object BrandMarkCanvas {
    /**
     * 以 `(cx, cy)` 为中心、外框直径 `size`（px）绘制单色 Orbit 品牌徽标。
     * 所有几何比例均基于 128×128 规范坐标系按 `size / 128f` 等比缩放。
     */
    fun drawMonochromeOrbit(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        if (size <= 0f) return
        val s = size / 128f
        val left = cx - size / 2f
        val top = cy - size / 2f

        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
            strokeWidth = 10.6f * s
            strokeCap = Paint.Cap.ROUND
        }
        val arcBounds = RectF(
            left + 30f * s,
            top + 30f * s,
            left + 98f * s,
            top + 98f * s,
        )
        canvas.drawArc(arcBounds, 168f, 114f, false, arcPaint)
        canvas.drawArc(arcBounds, -12f, 114f, false, arcPaint)

        val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
            strokeWidth = 8.8f * s
            strokeCap = Paint.Cap.ROUND
        }
        val routePath = Path().apply {
            moveTo(left + 40f * s, top + 88f * s)
            cubicTo(
                left + 44f * s,
                top + 55f * s,
                left + 84f * s,
                top + 73f * s,
                left + 88f * s,
                top + 40f * s,
            )
        }
        canvas.drawPath(routePath, routePaint)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }
        canvas.drawCircle(left + 40f * s, top + 88f * s, 10.5f * s, dotPaint)
        canvas.drawCircle(left + 88f * s, top + 40f * s, 11.2f * s, dotPaint)
    }
}
