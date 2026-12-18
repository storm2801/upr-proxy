package com.upr.proxy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * Gráfica tipo sparkline que muestra la velocidad de los últimos 30 puntos.
 * Fondo con degradado verde y línea verde oscura.
 */
class SparklineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val speeds = FloatArray(POINTS)
    private var index = 0
    private var filled = 0

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#107530")
        strokeWidth = 4f
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E5EFE9")
        strokeWidth = 1.5f
        style = Paint.Style.STROKE
    }
    private val linePath = Path()
    private val fillPath = Path()

    fun push(value: Float) {
        speeds[index] = value
        index = (index + 1) % POINTS
        if (filled < POINTS) filled++
        invalidate()
    }

    fun clear() {
        speeds.fill(0f)
        index = 0
        filled = 0
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f || h == 0f) return

        val padding = 6f
        val drawW = w - padding * 2
        val drawH = h - padding * 2
        val bottom = h - padding

        // Líneas guía
        canvas.drawLine(padding, bottom - drawH / 2, w - padding, bottom - drawH / 2, gridPaint)
        canvas.drawLine(padding, bottom, w - padding, bottom, gridPaint)

        if (filled < 2) return

        val maxVal = (speeds.maxOrNull() ?: 1f).coerceAtLeast(1f) * 1.15f
        linePath.reset()
        fillPath.reset()

        val count = filled
        val stepX = drawW / (POINTS - 1)
        val startOffset = (POINTS - count) * stepX

        for (i in 0 until count) {
            val realIdx = (index - count + i + POINTS * 2) % POINTS
            val v = speeds[realIdx]
            val x = padding + startOffset + i * stepX
            val y = bottom - (v / maxVal) * drawH
            if (i == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, bottom)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        val lastX = padding + startOffset + (count - 1) * stepX
        fillPath.lineTo(lastX, bottom)
        fillPath.close()

        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, bottom,
            Color.parseColor("#809DC0A9"), Color.parseColor("#109DC0A9"),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, linePaint)
    }

    companion object {
        private const val POINTS = 30
    }
}
