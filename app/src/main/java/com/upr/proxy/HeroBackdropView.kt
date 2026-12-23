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
 * - Onda de conexión: dos aros que nacen detrás del botón Conectar y un brillo
 *   diagonal que recorre la tarjeta.
 * - Onda de desconexión: dos aros que se contraen desde los bordes hacia el botón.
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
    private val cSheen = context.getColor(R.color.hero_sheen)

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
            duration = if (lit) LIT_IN_MS else LIT_OUT_MS
            interpolator = DecelerateInterpolator(1.4f)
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
            duration = DISCONNECT_WAVE_MS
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
        val lit = litProgress.coerceIn(0f, 1f)

        clipPath.reset()
        rect.set(0f, 0f, w, h)
        clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)

        val save = canvas.save()
        canvas.clipPath(clipPath)

        // 1. Degradado base de la tarjeta, con fundido suave hacia el estado conectado.
        fillPaint.shader = LinearGradient(
            0f, 0f, w * 0.55f, h,
            intArrayOf(
                blend(cHeroTop, cLitTop, lit),
                blend(cHeroMid, cLitMid, lit),
                blend(cHeroBottom, cLitBottom, lit),
            ),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        // 2. Ondas ambientales que derivan lentamente.
        val waveOpacity = (1f - lit) * (1f - 0.65f * failProgress)
        val waveAx = (220f - 140f * wavePhase) * u
        val waveAy = h * (0.55f - 0.15f * wavePhase)
        val waveAR = 270f * u
        val litWaveFade = withAlpha(cLitWave, 0)
        drawWave(
            canvas, waveAx, waveAy, waveAR,
            cWaveA, cWaveAFade, waveOpacity,
            litColor = cLitWave, litFade = litWaveFade, litAlpha = lit,
        )

        val waveBx = (380f - 140f * driftPhase) * u
        val waveBy = h * (0.50f + 0.20f * driftPhase)
        val waveBR = 250f * u
        drawWave(
            canvas, waveBx, waveBy, waveBR,
            cWaveB, cWaveBFade, waveOpacity,
            litColor = cLitWave, litFade = litWaveFade, litAlpha = lit * 0.75f,
        )

        // 3. Contornos curvos que acompañan la onda.
        strokePaint.strokeWidth = 1f * density
        strokePaint.color = blend(scaleAlpha(cWaveLine, waveOpacity), cLitWaveLine, lit)
        rect.set(-170f * u - 130f * wavePhase * u, h * 0.70f - 0.10f * h * wavePhase, -170f * u - 130f * wavePhase * u + 760f * u, h * 0.70f - 0.10f * h * wavePhase + 380f * u)
        canvas.drawRoundRect(rect, 190f * u, 190f * u, strokePaint)

        strokePaint.color = blend(scaleAlpha(cWaveLineSoft, waveOpacity), cLitWaveLine, lit)
        rect.set(40f * u - 130f * driftPhase * u, h * 0.12f - 0.10f * h * driftPhase, 40f * u - 130f * driftPhase * u + 700f * u, h * 0.12f - 0.10f * h * driftPhase + 350f * u)
        canvas.drawRoundRect(rect, 175f * u, 175f * u, strokePaint)

        // 4. Resplandor diagonal suave de la tarjeta iluminada.
        if (lit > 0.001f) {
            val shineX = w - 85f * u
            val shineY = 45f * u
            val shineR = 215f * u
            fillPaint.shader = RadialGradient(
                shineX, shineY, shineR,
                intArrayOf(
                    scaleAlpha(cLitGlow, lit),
                    scaleAlpha(cLitGlow, lit * 0.45f),
                    withAlpha(cLitGlow, 0),
                ),
                floatArrayOf(0f, 0.42f, 0.78f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(shineX, shineY, shineR, fillPaint)
            fillPaint.shader = null
        }

        // 5. Resplandor verde en reposo.
        val idleAlpha = 1f - lit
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
        val errAlpha = failProgress * (1f - lit)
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
        strokePaint.color = blend(cRing, cLitRing, lit)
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

        // 9. Brillo diagonal que acompaña a la onda de conexión.
        if (connectActive) {
            drawSheen(canvas, w, h, connectProgress)
        }

        // 10. Onda de conexión: aros luminosos que nacen detrás del botón.
        drawTransitionWave(canvas, w, h, u, connectProgress, connectActive, expanding = true)
        // 11. Onda de desconexión: los aros se contraen hacia el botón.
        drawTransitionWave(canvas, w, h, u, disconnectProgress, disconnectActive, expanding = false)

        canvas.restoreToCount(save)

        // 12. Borde de la tarjeta: neutro, rojo en error o menta al conectar.
        strokePaint.strokeWidth = 1f * density
        strokePaint.color = blend(cBorder, cLitBorder, lit)
        rect.set(0.5f * density, 0.5f * density, w - 0.5f * density, h - 0.5f * density)
        canvas.drawRoundRect(rect, radius, radius, strokePaint)
        if (errAlpha > 0.001f) {
            strokePaint.color = withAlpha(0xFF66FF6B.toInt(), (0x66 * errAlpha).toInt().coerceIn(0, 255))
            rect.set(0f, 0f, w, h)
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
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f) return
        val cx = w / 2f
        val cy = h - 46f * u
        val fadeIn = if (expanding) 0.07f else 0.05f
        val fadeOutStart = if (expanding) 0.68f else 0.76f

        // Aro principal.
        drawRing(
            canvas, cx, cy,
            diameter = ringDiameter(p, u, 1160f, expanding),
            alpha = ringEnvelope(p, fadeIn, fadeOutStart) * 0.82f,
            strokeDesign = 2.2f,
            u = u,
        )
        // Aro secundario, más fino y con retardo.
        if (p > 0.16f) {
            val p2 = ((p - 0.16f) / 0.84f).coerceIn(0f, 1f)
            drawRing(
                canvas, cx, cy,
                diameter = ringDiameter(p2, u, 1080f, expanding),
                alpha = ringEnvelope(p2, fadeIn, fadeOutStart) * 0.34f,
                strokeDesign = 1.4f,
                u = u,
            )
        }
    }

    private fun drawRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        diameter: Float,
        alpha: Float,
        strokeDesign: Float,
        u: Float,
    ) {
        if (alpha <= 0.002f) return
        val r = max(1f, diameter / 2f)
        val a = alpha.coerceIn(0f, 1f)
        val color = cConnectWave

        // Halo interior suave que acompaña al aro.
        fillPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                withAlpha(color, (0.045f * a * 255f).toInt()),
                withAlpha(color, (0.015f * a * 255f).toInt()),
                withAlpha(color, 0),
                withAlpha(color, (0.05f * a * 255f).toInt()),
                withAlpha(color, (0.16f * a * 255f).toInt()),
                withAlpha(color, 0),
            ),
            floatArrayOf(0f, 0.42f, 0.76f, 0.90f, 0.975f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.shader = null

        // Halo exterior tenue y línea nítida.
        strokePaint.strokeWidth = 9f * u
        strokePaint.color = withAlpha(color, (0.08f * a * 255f).toInt())
        canvas.drawCircle(cx, cy, r, strokePaint)

        val sw = strokeDesign * u
        strokePaint.strokeWidth = sw
        strokePaint.color = withAlpha(color, (0.86f * a * 255f).toInt())
        canvas.drawCircle(cx, cy, (r - sw / 2f).coerceAtLeast(1f), strokePaint)
    }

    private fun ringDiameter(p: Float, u: Float, maxDesign: Float, expanding: Boolean): Float {
        val minD = 52f * u
        val maxD = maxDesign * u
        val eased = if (expanding) {
            val inv = 1f - p
            1f - inv * inv * inv
        } else {
            // Contracción suave: empieza despacio, acelera y frena al llegar al botón.
            1f - (p * p * (3f - 2f * p))
        }
        return minD + (maxD - minD) * eased
    }

    private fun ringEnvelope(p: Float, fadeInEnd: Float, fadeOutStart: Float): Float {
        val aIn = smoothstep((p / fadeInEnd).coerceIn(0f, 1f))
        val aOut = if (p > fadeOutStart) {
            smoothstep(((1f - p) / (1f - fadeOutStart)).coerceIn(0f, 1f))
        } else {
            1f
        }
        return aIn * aOut
    }

    private fun drawSheen(canvas: Canvas, w: Float, h: Float, progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f || p >= 1f) return
        val env = when {
            p < 0.12f -> p / 0.12f
            p > 0.72f -> (1f - p) / 0.28f
            else -> 1f
        }
        if (env <= 0.001f) return
        val ease = 1f - (1f - p) * (1f - p) * (1f - p)
        val bandW = w * 0.28f
        val cx = -bandW + (w + bandW * 2f) * ease
        val x0 = cx - bandW / 2f
        val x1 = cx + bandW / 2f
        val a = (alphaOf(cSheen) * env).toInt().coerceIn(0, 255)
        val save = canvas.save()
        canvas.rotate(-18f, w / 2f, h / 2f)
        fillPaint.shader = LinearGradient(
            x0, 0f, x1, 0f,
            intArrayOf(withAlpha(cSheen, 0), withAlpha(cSheen, a), withAlpha(cSheen, 0)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(x0, -h * 0.6f, x1, h * 1.6f, fillPaint)
        fillPaint.shader = null
        canvas.restoreToCount(save)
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

    private fun smoothstep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun blend(from: Int, to: Int, t: Float): Int {
        val tt = t.coerceIn(0f, 1f)
        val inv = 1f - tt
        val a = ((alphaOf(from) * inv) + (alphaOf(to) * tt)).toInt().coerceIn(0, 255)
        val r = ((((from ushr 16) and 0xFF) * inv) + (((to ushr 16) and 0xFF) * tt)).toInt().coerceIn(0, 255)
        val g = ((((from ushr 8) and 0xFF) * inv) + (((to ushr 8) and 0xFF) * tt)).toInt().coerceIn(0, 255)
        val b = (((from and 0xFF) * inv) + ((to and 0xFF) * tt)).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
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
        const val CONNECT_WAVE_MS = 1250L
        const val DISCONNECT_WAVE_MS = 1200L
        const val LIT_IN_MS = 620L
        const val LIT_OUT_MS = 480L
    }
}
