package com.upr.proxy

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.math.max

/**
 * Fondo bento con degradado vertical, dos halos radiales verdes que derivan
 * lentamente, un halo central que respira con la conexión y una cuadrícula
 * muy tenue. Replica la escena de fondo de UPR Proxy Desktop y sigue el tema
 * claro/oscuro activo.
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
    private val glowCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val colorWindowTop = context.getColor(R.color.window_top)
    private val colorWindowMid = context.getColor(R.color.window_mid)
    private val colorWindowBottom = context.getColor(R.color.window_bottom)
    private val colorGrid = context.getColor(R.color.grid_line)

    private val handler = Handler(Looper.getMainLooper())
    private var haloPhase = 0f
    private var litProgress = 0.35f
    private var litTarget = false
    private var haloAnim: ValueAnimator? = null
    private var litAnim: ValueAnimator? = null
    private var shaderReady = false
    private var drifting = false

    private val toggleHalo = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            animateHaloTo(if (haloPhase > 0.5f) 0f else 1f)
            handler.postDelayed(this, HALO_HOLD_MS)
        }
    }

    fun setLit(lit: Boolean, animate: Boolean = true) {
        val target = if (lit) 1f else 0.35f
        if (litTarget == lit && (!animate || kotlin.math.abs(litProgress - target) < 0.001f)) return
        litTarget = lit
        litAnim?.cancel()
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            litProgress = target
            invalidate()
            return
        }
        val from = litProgress
        litAnim = ValueAnimator.ofFloat(from, target).apply {
            duration = 900L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                litProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun animateHaloTo(target: Float) {
        haloAnim?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            haloPhase = target
            invalidate()
            return
        }
        haloAnim = ValueAnimator.ofFloat(haloPhase, target).apply {
            duration = HALO_MOVE_MS
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                haloPhase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun startDrift() {
        if (drifting) return
        drifting = true
        if (ValueAnimator.areAnimatorsEnabled()) {
            handler.postDelayed(toggleHalo, HALO_HOLD_MS)
        }
    }

    private fun stopDrift() {
        drifting = false
        handler.removeCallbacks(toggleHalo)
        haloAnim?.cancel()
        haloAnim = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startDrift()
    }

    override fun onDetachedFromWindow() {
        stopDrift()
        litAnim?.cancel()
        litAnim = null
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        bgPaint.shader = LinearGradient(
            0f, 0f, w * 0.25f, h.toFloat(),
            intArrayOf(colorWindowTop, colorWindowMid, colorWindowBottom),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP,
        )

        gridPaint.color = colorGrid
        gridPaint.strokeWidth = max(1f, density * 0.6f)
        shaderReady = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (!shaderReady || w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Halo superior derecho (Caribbean Green): deriva lenta entre dos fases.
        val topX = w - 260f * density + haloPhase * 80f * density
        val topY = 110f * density - haloPhase * 70f * density
        val topR = 340f * density
        glowTopPaint.shader = RadialGradient(
            topX, topY, topR,
            intArrayOf(withAlpha(CARIBBEAN, 41), withAlpha(CARIBBEAN, 20), withAlpha(CARIBBEAN, 0)),
            floatArrayOf(0f, 0.38f, 0.70f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(topX, topY, topR, glowTopPaint)

        // Halo inferior izquierdo (Meadow).
        val botX = 80f * density + haloPhase * 90f * density
        val botY = h - 250f * density + haloPhase * 90f * density
        val botR = 310f * density
        glowBottomPaint.shader = RadialGradient(
            botX, botY, botR,
            intArrayOf(withAlpha(MEADOW, 31), withAlpha(MEADOW, 13), withAlpha(MEADOW, 0)),
            floatArrayOf(0f, 0.42f, 0.70f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(botX, botY, botR, glowBottomPaint)

        // Halo central que respira con la conexión (0.35 en reposo, 1.0 conectado).
        val centerX = w / 2f + 90f * density
        val centerY = h / 2f - 20f * density
        val centerR = 210f * density
        val centerOpacity = litProgress.coerceIn(0f, 1f)
        glowCenterPaint.shader = RadialGradient(
            centerX, centerY, centerR,
            intArrayOf(withAlpha(CARIBBEAN, 36), withAlpha(CARIBBEAN, 0)),
            floatArrayOf(0f, 0.68f),
            Shader.TileMode.CLAMP,
        )
        glowCenterPaint.alpha = (centerOpacity * 255f).toInt().coerceIn(0, 255)
        canvas.drawCircle(centerX, centerY, centerR, glowCenterPaint)

        // Cuadrícula tenue al estilo escritorio.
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

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha shl 24)

    private companion object {
        const val HALO_HOLD_MS = 14000L
        const val HALO_MOVE_MS = 4600L
        const val CARIBBEAN = 0x2ECC71
        const val MEADOW = 0x1F9D55
    }
}
