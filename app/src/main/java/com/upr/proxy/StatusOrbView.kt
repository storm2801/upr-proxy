package com.upr.proxy

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * Orbe de estado de la tarjeta hero, equivalente al de UPR Proxy Desktop:
 * - Reposo / procesando: núcleo verde apagado con brillo superior.
 * - Conectado: núcleo verde luminoso que crece (550 ms), resplandor blanco
 *   y anillo de pulso que se expande y se desvanece (2.2 s, cada 5.2 s).
 * - Error: núcleo rojo con resplandor rojo.
 * Las transiciones entre estados hacen fundido cruzado de 300-500 ms.
 */
class StatusOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    enum class State { IDLE, BUSY, CONNECTED, ERROR }

    private var state = State.IDLE
    private var previousState = State.IDLE
    private var stateMix = 1f
    private var coreGrowth = 0f
    private var pulse = 0f
    private var pulseRunning = false
    private var leaveProgress = 1f

    private val density = resources.displayMetrics.density
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val logo = context.getDrawable(R.drawable.logo)?.mutate()?.apply {
        setTint(Color.WHITE)
    }

    private val colorCaribbean = context.getColor(R.color.caribbean)
    private val colorMeadow = context.getColor(R.color.meadow)
    private val colorInk = context.getColor(R.color.rich_black)
    private val colorOrbGlow = context.getColor(R.color.orb_connected_glow)
    private val colorOrbRing = context.getColor(R.color.orb_connected_ring)
    private val colorOrbPulse = context.getColor(R.color.orb_connected_pulse)
    private val colorOrbCoreTop = context.getColor(R.color.orb_connected_core_top)
    private val colorOrbCoreMid = context.getColor(R.color.orb_connected_core_mid)
    private val colorOrbCoreBottom = context.getColor(R.color.orb_connected_core_bottom)
    private val colorOrbBorder = context.getColor(R.color.orb_connected_border)

    private val handler = Handler(Looper.getMainLooper())

    private var mixAnim: ValueAnimator? = null
    private var growthAnim: ValueAnimator? = null
    private var pulseAnim: ValueAnimator? = null
    private var leaveAnim: ValueAnimator? = null

    private val pulseLoop = object : Runnable {
        override fun run() {
            if (state != State.CONNECTED || !isAttachedToWindow) return
            startPulse()
            handler.postDelayed(this, PULSE_PERIOD_MS)
        }
    }

    fun setState(newState: State) {
        if (state == newState) return
        val leavingConnected = state == State.CONNECTED && newState != State.CONNECTED
        previousState = state
        state = newState
        stateMix = 0f
        leaveAnim?.cancel()
        if (leavingConnected && ValueAnimator.areAnimatorsEnabled() && isAttachedToWindow) {
            leaveProgress = 0f
            leaveAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520L
                interpolator = DecelerateInterpolator(1.4f)
                addUpdateListener {
                    leaveProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            leaveProgress = 1f
        }
        startStateAnimations()
        invalidate()
    }

    fun getState(): State = state

    private fun startStateAnimations() {
        val animationsOn = ValueAnimator.areAnimatorsEnabled() && isAttachedToWindow
        mixAnim?.cancel()
        growthAnim?.cancel()
        if (!animationsOn) {
            stateMix = 1f
            coreGrowth = if (state == State.CONNECTED) 1f else 0f
        } else {
            val mixDuration = when (state) {
                State.CONNECTED -> 500L
                State.ERROR -> 300L
                else -> 400L
            }
            mixAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = mixDuration
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    stateMix = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
            if (state == State.CONNECTED) {
                growthAnim = ValueAnimator.ofFloat(coreGrowth, 1f).apply {
                    duration = 550L
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        coreGrowth = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            } else if (previousState == State.CONNECTED) {
                growthAnim = ValueAnimator.ofFloat(coreGrowth, 0f).apply {
                    duration = 400L
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        coreGrowth = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            } else {
                coreGrowth = 0f
            }
        }
        syncPulse()
    }

    private fun syncPulse() {
        handler.removeCallbacks(pulseLoop)
        pulseAnim?.cancel()
        pulseAnim = null
        pulseRunning = false
        pulse = 0f
        if (state == State.CONNECTED && isAttachedToWindow) {
            // Primer pulso casi inmediato para acompañar la onda de conexión.
            handler.postDelayed(pulseLoop, 140L)
        }
    }

    private fun startPulse() {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        pulseAnim?.cancel()
        pulseRunning = true
        pulseAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = PULSE_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                pulse = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    pulseRunning = false
                }
            })
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startStateAnimations()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(pulseLoop)
        mixAnim?.cancel(); mixAnim = null
        growthAnim?.cancel(); growthAnim = null
        pulseAnim?.cancel(); pulseAnim = null
        leaveAnim?.cancel(); leaveAnim = null
        pulseRunning = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        val s = density

        if (stateMix < 1f && previousState != state) {
            drawState(canvas, cx, cy, s, previousState, (1f - stateMix) * layerAlpha(previousState))
        }
        drawState(canvas, cx, cy, s, state, stateMix * layerAlpha(state))
    }

    /** IDLE y BUSY comparten el aspecto apagado de escritorio. */
    private fun layerAlpha(state: State): Float = when (state) {
        State.CONNECTED, State.ERROR -> 1f
        State.BUSY, State.IDLE -> 1f
    }

    private fun normalized(state: State): State = when (state) {
        State.BUSY -> State.IDLE
        else -> state
    }

    private fun drawState(canvas: Canvas, cx: Float, cy: Float, s: Float, rawState: State, alpha: Float) {
        if (alpha <= 0.001f) return
        val st = normalized(rawState)

        // Resplandor exterior.
        val glowRadius = 110f * s
        val glowColors = when (st) {
            State.CONNECTED -> intArrayOf(colorOrbGlow, colorOrbGlow and 0x00FFFFFF)
            State.ERROR -> intArrayOf(0x59FF6B5E, 0x00FF6B5E)
            State.IDLE -> intArrayOf(0x4529A65E, 0x0029A65E)
            else -> intArrayOf(0x4529A65E, 0x0029A65E)
        }
        if (st == State.CONNECTED) {
            // Resplandor suave que aparece con el estado conectado.
            glowPaint.shader = RadialGradient(
                cx, cy, glowRadius,
                scaleAlpha(glowColors[0], alpha), scaleAlpha(glowColors[1], alpha),
                Shader.TileMode.CLAMP,
            )
        } else {
            val idleAlpha = if (rawState == State.BUSY) alpha * 0.75f else alpha
            glowPaint.shader = RadialGradient(
                cx, cy, glowRadius,
                scaleAlpha(glowColors[0], idleAlpha), scaleAlpha(glowColors[1], idleAlpha),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, glowRadius, glowPaint)

        // Anillo exterior fijo.
        strokePaint.strokeWidth = 1f * s
        strokePaint.color = when (st) {
            State.CONNECTED -> scaleAlpha(colorOrbRing, alpha)
            State.ERROR -> scaleAlpha(0x66FF6B5E, alpha)
            State.IDLE -> scaleAlpha(0x422ECC71, alpha)
            else -> scaleAlpha(0x422ECC71, alpha)
        }
        canvas.drawCircle(cx, cy, 66f * s, strokePaint)

        // Anillo de pulso al estar conectado: crece de 132 a 196 y se desvanece.
        if (st == State.CONNECTED && state == State.CONNECTED) {
            if (pulseRunning) {
                val r = (66f + 32f * pulse) * s
                val alphaPulse = ((1f - pulse).coerceIn(0f, 1f) * 0.65f * 255f * alpha).toInt()
                strokePaint.color = scaleAlpha(colorOrbPulse, alphaPulse / 255f)
                strokePaint.strokeWidth = 1.2f * s
                canvas.drawCircle(cx, cy, r, strokePaint)
            } else {
                // Anillo base tenue cuando el pulso está en pausa.
                strokePaint.color = scaleAlpha(colorOrbPulse, alpha * 0.45f)
                strokePaint.strokeWidth = 1f * s
                canvas.drawCircle(cx, cy, 66f * s, strokePaint)
            }
        }
        // Al desconectar, el pulso se contrae y se apaga con el orbe.
        if (st == State.CONNECTED && rawState == State.CONNECTED && state != State.CONNECTED) {
            val lp = leaveProgress.coerceIn(0f, 1f)
            val r = (66f + 32f * (1f - lp)) * s
            val alphaLeave = ((1f - lp).coerceIn(0f, 1f) * 0.7f * alpha)
            strokePaint.color = scaleAlpha(colorOrbPulse, alphaLeave)
            strokePaint.strokeWidth = 1.2f * s
            canvas.drawCircle(cx, cy, r, strokePaint)
        }

        // Núcleo (45 → 49 al conectar).
        val grow = if (st == State.CONNECTED) coreGrowth else 0f
        val coreRadius = (45f + 4f * grow) * s
        val coreColors = when (st) {
            State.CONNECTED -> intArrayOf(colorOrbCoreTop, colorOrbCoreMid, colorOrbCoreBottom)
            State.ERROR -> intArrayOf(0xFFFF8A7D.toInt(), 0xFFD92D20.toInt())
            State.IDLE -> intArrayOf(0xFF4F7D63.toInt(), 0xFF28543B.toInt(), 0xFF0F3020.toInt())
            else -> intArrayOf(0xFF4F7D63.toInt(), 0xFF28543B.toInt(), 0xFF0F3020.toInt())
        }
        fillPaint.shader = LinearGradient(
            cx - coreRadius, cy - coreRadius,
            cx + coreRadius, cy + coreRadius,
            coreColors.map { scaleAlpha(it, alpha) }.toIntArray(),
            if (coreColors.size == 3) floatArrayOf(0f, 0.45f, 1f) else floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, coreRadius, fillPaint)
        fillPaint.shader = null

        // Borde del núcleo.
        strokePaint.color = scaleAlpha(if (st == State.CONNECTED) colorOrbBorder else 0x26FFFFFF, alpha)
        strokePaint.strokeWidth = 1f * s
        canvas.drawCircle(cx, cy, coreRadius, strokePaint)

        // Brillo superior del núcleo.
        val hlBase = when (st) {
            State.CONNECTED -> 0.28f
            State.ERROR -> 0.20f
            else -> 0.12f
        }
        highlightPaint.alpha = (hlBase * alpha * 255f).toInt().coerceIn(0, 255)
        val hlLeft = cx - coreRadius + coreRadius * 0.408f
        val hlTop = cy - coreRadius + coreRadius * 0.184f
        val hlW = coreRadius * 0.776f
        val hlH = coreRadius * 0.306f
        canvas.drawRoundRect(hlLeft, hlTop, hlLeft + hlW, hlTop + hlH, hlH / 2f, hlH / 2f, highlightPaint)

        // Logotipo de la estrella con ondas, en blanco.
        val l = logo
        if (l != null) {
            val logoSize = (42f * s).toInt()
            val left = (cx - logoSize / 2f).toInt()
            val top = (cy - logoSize / 2f).toInt()
            l.setBounds(left, top, left + logoSize, top + logoSize)
            l.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
            l.draw(canvas)
        }
    }

    private fun scaleAlpha(color: Int, factor: Float): Int {
        val a = (((color ushr 24) and 0xFF) * factor.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private companion object {
        const val PULSE_PERIOD_MS = 5200L
        const val PULSE_DURATION_MS = 2200L
    }
}
