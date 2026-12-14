package com.autoclicker.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Represents screen-relative coordinates for a swipe connector line.
 */
data class SwipeLineSegment(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float
)

/**
 * Full-screen non-touchable overlay view that renders connecting arrows between swipe handles.
 */
class SwipeLineOverlayView(context: Context) : View(context) {

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6D00")
        strokeWidth = 6f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(18f, 10f), 0f)
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6D00")
        style = Paint.Style.FILL
    }

    private val arrowPath = Path()
    private var segments: List<SwipeLineSegment> = emptyList()

    fun updateSegments(newSegments: List<SwipeLineSegment>) {
        segments = newSegments
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val arrowLength = 26f
        val arrowAngle = Math.toRadians(28.0)

        for (seg in segments) {
            canvas.drawLine(seg.startX, seg.startY, seg.endX, seg.endY, linePaint)

            val angle = atan2((seg.endY - seg.startY).toDouble(), (seg.endX - seg.startX).toDouble())
            val x1 = seg.endX - arrowLength * cos(angle - arrowAngle).toFloat()
            val y1 = seg.endY - arrowLength * sin(angle - arrowAngle).toFloat()
            val x2 = seg.endX - arrowLength * cos(angle + arrowAngle).toFloat()
            val y2 = seg.endY - arrowLength * sin(angle + arrowAngle).toFloat()

            arrowPath.reset()
            arrowPath.moveTo(seg.endX, seg.endY)
            arrowPath.lineTo(x1, y1)
            arrowPath.lineTo(x2, y2)
            arrowPath.close()
            canvas.drawPath(arrowPath, arrowPaint)
        }
    }
}
