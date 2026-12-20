package com.upr.proxy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * Fondo bento oscuro: degradado vertical Rich Black → Dark Green, dos halos
 * radiales verdes (arriba a la derecha y abajo a la izquierda) y una cuadrícula
 * muy tenue, igual que el fondo de UPR Proxy Desktop.
 */
class BentoBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val gridStep = 52f * density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowTopPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowBottomPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0A2CC295")
        strokeWidth = max(1f, density * 0.6f)
        style = Paint.Style.STROKE
    }

    private var shaderReady = false

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        bgPaint.shader = LinearGradient(
            0f, 0f, w * 0.25f, h.toFloat(),
            intArrayOf(
                context.getColor(R.color.window_top),
                context.getColor(R.color.window_mid),
                context.getColor(R.color.window_bottom),
            ),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP,
        )

        val maxDim = max(w, h).toFloat()

        // Halo superior derecho (Caribbean Green).
        glowTopPaint.shader = RadialGradient(
            w * 0.92f, -h * 0.04f, maxDim * 0.68f,
            intArrayOf(0x2900DF81, 0x1400DF81, 0x0000DF81),
            floatArrayOf(0f, 0.38f, 0.70f),
            Shader.TileMode.CLAMP,
        )

        // Halo inferior izquierdo (Meadow).
        glowBottomPaint.shader = RadialGradient(
            -w * 0.10f, h * 0.96f, maxDim * 0.62f,
            intArrayOf(0x1F2CC295, 0x0D2CC295, 0x002CC295),
            floatArrayOf(0f, 0.42f, 0.70f),
            Shader.TileMode.CLAMP,
        )
        shaderReady = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (!shaderReady || w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bgPaint)
        canvas.drawRect(0f, 0f, w, h, glowTopPaint)
        canvas.drawRect(0f, 0f, w, h, glowBottomPaint)

        var x = 0f
        while (x <= w) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += gridStep
        }
        var y = 0f
        while (y <= h) {
            canvas.drawLine(0f, y, w, y, gridPaint)
            y += gridStep
        }
    }
}
