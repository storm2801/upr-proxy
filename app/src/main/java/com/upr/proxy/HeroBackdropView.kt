package com.upr.proxy

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.max

/**
 * Fondo animado de la tarjeta hero, equivalente a la tarjeta principal de
 * UPR Proxy Desktop:
 * - Degradado bento con ondas ambientales que derivan (7 s y 9 s).
 * - Contornos curvos que acompañan el movimiento.
 * - Estado conectado: fundido verde luminoso, brillo diagonal y borde menta.
 * - Estado de error: resplandor rojo.
 * - Onda de conexión que nace detrás del botón Conectar al conectar.
 * - Onda de desconexión que se contrae hacia el botón al desconectar.
 */
class HeroBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val cornerRadius = 24f * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val clipPath = Path()
    private val rect = RectF()

    private val cHeroTop = context.getColor(R.color.hero_top)
    private val cHeroMid = context.getColor(R.color.hero_mid)
    private val cHeroBottom = context.getColor(R.color.hero_bottom)
    private val cBorder = context.getColor(R.color.border)
    private val cWaveA = context.getColor(R.color.hero_wave_a)
    private val cWaveAFade = context.getColor(R.color.hero_wave_a_fade)
    private val cWaveB = context.getColor(R.color.hero_wave_b)
    private val cWaveBFade = context.getColor(R.color.hero_wave_b_fade)
    private val cWaveLine = context.getColor(R.color.hero_wave_line)
    private val cWaveLineSoft = context.getColor(R.color.hero_wave_line_soft)
    private val cRing = context.getColor(R.color.ring)
    private val cLitTop = context.getColor(R.color.hero_lit_top)
    private val cLitMid = context.getColor(R.color.hero_lit_mid)
    private val cLitBottom = context.getColor(R.color.hero_lit_bottom)
    private val cLitGlow = context.getColor(R.color.hero_lit_glow)
    private val cLitWave = context.getColor(R.color.hero_lit_wave)
    private val cLitWaveLine = context.getColor(R.color.hero_lit_wave_line)
    private val cLitRing = context.getColor(R.color.hero_lit_ring)
    private val cLitBorder = context.getColor(R.color.hero_lit_border)
    private val cConnectWave = context.getColor(R.color.hero_connect_wave)

    private val handler = Handler(Looper.getMainLooper())

    // Fases de las animaciones, igual que en la app de escritorio.
    private var wavePhase = 0f
    private var driftPhase = 0f
    private var litProgress = 0f
    private var failProgress = 0f
    private var connectProgress = 0f
    private var connectActive = false
    private var disconnectProgress = 0f
    private var disconnectActive = false
    private var litTarget = false
    private var failTarget = false

    private var waveAnim: ValueAnimator? = null
    private var driftAnim: ValueAnimator? = null
    private var litAnim: ValueAnimator? = null
    private var failAnim: ValueAnimator? = null
    private var connectAnim: ValueAnimator? = null
    private var disconnectAnim: ValueAnimator? = null
    private var waveReady = false

    private val startWave = Runnable {
        if (!isAttachedToWindow) return@Runnable
        waveReady = true
        if (ValueAnimator.areAnimatorsEnabled()) {
            waveAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = WAVE_MS
                interpolator = AccelerateDecelerateInterpolator()
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                addUpdateListener {
                    wavePhase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    fun setLit(lit: Boolean) {
        if (litTarget == lit && litProgress == if (lit) 1f else 0f) return
        litTarget = lit
        litAnim?.cancel()
        val target = if (lit) 1f else 0f
        if (!ValueAnimator.areAnimatorsEnabled()) {
            litProgress = target
            invalidate()
            return
        }
        litAnim = ValueAnimator.ofFloat(litProgress, target).apply {
            duration = if (lit) 520L else 380L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                litProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun setFailed(failed: Boolean) {
        if (failTarget == failed) return
        failTarget = failed
        failAnim?.cancel()
        val target = if (failed) 1f else 0f
        if (!ValueAnimator.areAnimatorsEnabled()) {
            failProgress = target
            invalidate()
            return
        }
        failAnim = ValueAnimator.ofFloat(failProgress, target).apply {
            duration = 450L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                failProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Onda luminosa que recorre la tarjeta al pasar a conectado. */
    fun playConnectWave() {
        if (!isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) return
        connectAnim?.cancel()
        connectProgress = 0f
        connectActive = true
        connectAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = CONNECT_WAVE_MS
            interpolator = LinearInterpolator()
            addUpdateListener {
                connectProgress = it.animatedValue as Float
                if (connectProgress >= 1f) connectActive = false
                invalidate()
            }
            start()
        }
    }

    /** Onda luminosa que se contrae hacia el botón al desconectar. */
    fun playDisconnectWave() {
        if (!isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) return
        disconnectAnim?.cancel()
        disconnectProgress = 0f
        disconnectActive = true
        disconnectAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = CONNECT_WAVE_MS
            interpolator = LinearInterpolator()
            addUpdateListener {
                disconnectProgress = it.animatedValue as Float
                if (disconnectProgress >= 1f) disconnectActive = false
                invalidate()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!waveReady) handler.postDelayed(startWave, 180L)
        if (ValueAnimator.areAnimatorsEnabled()) {
            driftAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                startDelay = 320L
                duration = DRIFT_MS
                interpolator = AccelerateDecelerateInterpolator()
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                addUpdateListener {
                    driftPhase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            driftPhase = 1f
            wavePhase = 1f
        }
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(startWave)
        waveAnim?.cancel(); waveAnim = null
        driftAnim?.cancel(); driftAnim = null
        litAnim?.cancel(); litAnim = null
        failAnim?.cancel(); failAnim = null
        connectAnim?.cancel(); connectAnim = null
        disconnectAnim?.cancel(); disconnectAnim = null
        connectActive = false
        disconnectActive = false
        waveReady = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Unidades de diseño: la tarjeta de escritorio mide 420 px de ancho.
        val u = w / 420f
        val radius = cornerRadius.coerceAtMost(minOf(w, h) / 2f)

        clipPath.reset()
        rect.set(0f, 0f, w, h)
        clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)

        val save = canvas.save()
        canvas.clipPath(clipPath)

        // 1. Degradado base de la tarjeta.
        fillPaint.shader = LinearGradient(
            0f, 0f, w * 0.55f, h,
            intArrayOf(cHeroTop, cHeroMid, cHeroBottom),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        // 2. Ondas ambientales que derivan lentamente.
        val waveOpacity = (1f - litProgress) * (1f - 0.65f * failProgress)
        val waveAx = (220f - 140f * wavePhase) * u
        val waveAy = h * (0.55f - 0.15f * wavePhase)
        val waveAR = 270f * u
        val litWaveFade = withAlpha(cLitWave, 0)
        drawWave(
            canvas, waveAx, waveAy, waveAR,
            cWaveA, cWaveAFade, waveOpacity,
            litColor = cLitWave, litFade = litWaveFade, litAlpha = litProgress,
        )

        val waveBx = (380f - 140f * driftPhase) * u
        val waveBy = h * (0.50f + 0.20f * driftPhase)
        val waveBR = 250f * u
        drawWave(
            canvas, waveBx, waveBy, waveBR,
            cWaveB, cWaveBFade, waveOpacity,
            litColor = cLitWave, litFade = litWaveFade, litAlpha = litProgress * 0.75f,
        )

        // 3. Contornos curvos que acompañan la onda.
        strokePaint.strokeWidth = 1f * density
        strokePaint.color = mixStroke(cWaveLine, cLitWaveLine, litProgress, waveOpacity)
        rect.set(-170f * u - 130f * wavePhase * u, h * 0.70f - 0.10f * h * wavePhase, -170f * u - 130f * wavePhase * u + 760f * u, h * 0.70f - 0.10f * h * wavePhase + 380f * u)
        canvas.drawRoundRect(rect, 190f * u, 190f * u, strokePaint)

        strokePaint.color = mixStroke(cWaveLineSoft, cLitWaveLine, litProgress, waveOpacity)
        rect.set(40f * u - 130f * driftPhase * u, h * 0.12f - 0.10f * h * driftPhase, 40f * u - 130f * driftPhase * u + 700f * u, h * 0.12f - 0.10f * h * driftPhase + 350f * u)
        canvas.drawRoundRect(rect, 175f * u, 175f * u, strokePaint)

        // 4. Iluminación conectada: verde esmeralda profundo, sin neón.
        if (litProgress > 0.001f) {
            fillPaint.shader = LinearGradient(
                0f, 0f, w, h * 0.85f,
                intArrayOf(cLitTop, cLitMid, cLitBottom),
                floatArrayOf(0f, 0.46f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            fillPaint.shader = null

            // Resplandor diagonal suave de la tarjeta iluminada.
            val shineX = w - 85f * u
            val shineY = 45f * u
            val shineR = 215f * u
            fillPaint.shader = RadialGradient(
                shineX, shineY, shineR,
                intArrayOf(
                    scaleAlpha(cLitGlow, litProgress),
                    scaleAlpha(cLitGlow, litProgress * 0.45f),
                    withAlpha(cLitGlow, 0),
                ),
                floatArrayOf(0f, 0.42f, 0.78f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(shineX, shineY, shineR, fillPaint)
            fillPaint.shader = null
        }

        // 5. Resplandor verde en reposo.
        val idleAlpha = 1f - litProgress
        if (idleAlpha > 0.001f) {
            val gx = w - 40f * u
            val gy = 40f * u
            val gr = 180f * u
            fillPaint.shader = RadialGradient(
                gx, gy, gr,
                intArrayOf(
                    withAlpha(0xFF2ECC71.toInt(), (0x3D * idleAlpha).toInt().coerceIn(0, 255)),
                    withAlpha(0xFF2ECC71.toInt(), 0),
                ),
                floatArrayOf(0f, 0.70f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(gx, gy, gr, fillPaint)
            fillPaint.shader = null
        }

        // 6. Resplandor rojo ante error.
        val errAlpha = failProgress * (1f - litProgress)
        if (errAlpha > 0.001f) {
            val ex = 60f * u
            val ey = h - 60f * u
            val er = 180f * u
            fillPaint.shader = RadialGradient(
                ex, ey, er,
                intArrayOf(
                    withAlpha(0xFFFF6B5E.toInt(), (0x33 * errAlpha).toInt().coerceIn(0, 255)),
                    withAlpha(0xFFFF6B5E.toInt(), 0),
                ),
                floatArrayOf(0f, 0.70f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(ex, ey, er, fillPaint)
            fillPaint.shader = null
        }

        // 7. Anillo decorativo inferior derecho.
        val ringCx = w - 23f * u
        val ringCy = h - 45f * u
        val ringR = 105f * u
        strokePaint.strokeWidth = 1.5f * density
        val ringBase = if (litProgress > 0.5f) cLitRing else cRing
        val ringFactor = if (litProgress > 0.5f) litProgress else 1f - litProgress * 0.9f
        strokePaint.color = scaleAlpha(ringBase, ringFactor)
        canvas.drawCircle(ringCx, ringCy, ringR, strokePaint)

        // 8. Cuadrado luminoso tipo Green Future.
        val sqAlpha = 0.6f * idleAlpha
        if (sqAlpha > 0.01f) {
            val sq = 58f * u
            val sqLeft = w - 66f * u
            val sqTop = h - 212f * u
            val sqCx = sqLeft + sq / 2f
            val sqCy = sqTop + sq / 2f
            val sqGlowR = 95f * u
            fillPaint.shader = RadialGradient(
                sqCx, sqCy, sqGlowR,
                intArrayOf(
                    withAlpha(0xFF2ECC71.toInt(), (0x44 * sqAlpha).toInt().coerceIn(0, 255)),
                    withAlpha(0xFF2ECC71.toInt(), 0),
                ),
                floatArrayOf(0f, 0.70f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(sqCx, sqCy, sqGlowR, fillPaint)
            fillPaint.shader = LinearGradient(
                sqLeft, sqTop, sqLeft + sq, sqTop + sq,
                intArrayOf(
                    withAlpha(0xFF2ECC71.toInt(), (0.6f * 255f * idleAlpha).toInt().coerceIn(0, 255)),
                    withAlpha(0xFF1F9D55.toInt(), (0.6f * 255f * idleAlpha).toInt().coerceIn(0, 255)),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
            rect.set(sqLeft, sqTop, sqLeft + sq, sqTop + sq)
            val sqRadius = 17f * u
            canvas.drawRoundRect(rect, sqRadius, sqRadius, fillPaint)
            fillPaint.shader = null
        }

        // 9. Onda de conexión: aro luminoso que nace detrás del botón.
        drawTransitionWave(canvas, w, h, u, connectProgress, connectActive, expanding = true)
        // 9b. Onda de desconexión: el mismo aro se contrae hacia el botón.
        drawTransitionWave(canvas, w, h, u, disconnectProgress, disconnectActive, expanding = false)

        canvas.restoreToCount(save)

        // 10. Borde de la tarjeta: neutro, rojo en error o menta al conectar.
        strokePaint.strokeWidth = 1f * density
        strokePaint.color = cBorder
        canvas.drawRoundRect(rect.also { it.set(0.5f * density, 0.5f * density, w - 0.5f * density, h - 0.5f * density) }, radius, radius, strokePaint)
        if (failProgress * (1f - litProgress) > 0.001f) {
            strokePaint.color = withAlpha(0xFF66FF6B.toInt(), (0x66 * failProgress * (1f - litProgress)).toInt().coerceIn(0, 255))
            canvas.drawRoundRect(rect, radius, radius, strokePaint)
        }
        if (litProgress > 0.001f) {
            strokePaint.color = scaleAlpha(cLitBorder, litProgress)
            canvas.drawRoundRect(rect, radius, radius, strokePaint)
        }
    }

    private fun drawTransitionWave(
        canvas: Canvas,
        w: Float,
        h: Float,
        u: Float,
        progress: Float,
        active: Boolean,
        expanding: Boolean,
    ) {
        if (!active && progress <= 0f) return
        val diameter = if (expanding) {
            val inv = 1f - progress
            52f * u + (1500f * u - 52f * u) * (1f - inv * inv * inv)
        } else {
            52f * u + (1500f * u - 52f * u) * (1f - progress * progress * progress)
        }
        val fade = if (progress > 0.72f) (1f - progress) / 0.28f else 1f
        val cx = w / 2f
        val cy = h - 46f * u
        val r = max(1f, diameter / 2f)
        fillPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                withAlpha(cConnectWave, (0x1C * fade).toInt().coerceIn(0, 255)),
                withAlpha(cConnectWave, (0x0D * fade).toInt().coerceIn(0, 255)),
                withAlpha(cConnectWave, 0),
                withAlpha(cConnectWave, (0x8C * fade).toInt().coerceIn(0, 255)),
                withAlpha(cConnectWave, 0),
                withAlpha(cConnectWave, 0),
            ),
            floatArrayOf(0f, 0.40f, 0.66f, 0.74f, 0.83f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.shader = null
    }

    private fun drawWave(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        idleColor: Int,
        idleFade: Int,
        idleAlpha: Float,
        litColor: Int,
        litFade: Int,
        litAlpha: Float,
    ) {
        if (idleAlpha > 0.01f) {
            fillPaint.shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(scaleAlpha(idleColor, idleAlpha), scaleAlpha(idleFade, idleAlpha)),
                floatArrayOf(0f, 0.68f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius, fillPaint)
        }
        if (litAlpha > 0.01f) {
            fillPaint.shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(scaleAlpha(litColor, litAlpha), scaleAlpha(litFade, litAlpha)),
                floatArrayOf(0f, 0.68f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius, fillPaint)
        }
        fillPaint.shader = null
    }

    private fun mixStroke(base: Int, lit: Int, litProgress: Float, idleOpacity: Float): Int {
        val useLit = litProgress > 0.5f
        val src = if (useLit) lit else base
        val op = if (useLit) litProgress else idleOpacity
        return withAlpha(src, (alphaOf(src) * op.coerceIn(0f, 1f)).toInt())
    }

    private fun alphaOf(color: Int): Int = (color ushr 24) and 0xFF

    private fun scaleAlpha(color: Int, factor: Float): Int {
        val a = (alphaOf(color) * factor.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private companion object {
        const val WAVE_MS = 7000L
        const val DRIFT_MS = 9000L
        const val CONNECT_WAVE_MS = 1120L
    }
}
