package com.example.openlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin

class ContourBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0x26FFFFFF
    }
    private val path = Path()

    fun setLineColor(color: Int) {
        if (linePaint.color != color) {
            linePaint.color = color
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val baseAlpha = (linePaint.color ushr 24) and 0xFF
        val lineCount = 8
        val bandTop = h * 0.16f
        val bandSpan = h * 0.28f

        for (i in 0 until lineCount) {
            val fraction = i.toFloat() / (lineCount - 1)
            val yStart = bandTop + bandSpan * (0.62f + fraction * 0.38f)
            val yEnd = bandTop + bandSpan * (fraction * 0.42f)

            val alphaScale = 1f - 0.45f * kotlin.math.abs(fraction - 0.45f)
            linePaint.alpha = (baseAlpha * alphaScale).toInt().coerceIn(8, 255)

            path.reset()
            val steps = 28
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val x = t * w
                val baseline = yStart + (yEnd - yStart) * t
                val wave1 = sin((t * 2.1 + fraction * 0.55) * Math.PI).toFloat() * (14f * density)
                val wave2 = sin((t * 3.8 - fraction * 0.7) * Math.PI).toFloat() * (6f * density)
                val y = baseline + wave1 + wave2
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, linePaint)
        }
    }
}
