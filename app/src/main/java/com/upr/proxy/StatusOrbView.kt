package com.upr.proxy

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min

/**
 * Orbe de estado de la tarjeta hero, equivalente al de UPR Proxy Desktop:
 * - Reposo: núcleo verde apagado con brillo superior.
 * - Procesando: arco verde girando alrededor del orbe.
 * - Conectado: núcleo luminoso y anillo de pulso.
 * - Error: núcleo rojo con resplandor rojo.
 */
class StatusOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    enum class State { IDLE, BUSY, CONNECTED, ERROR }

    private var state = State.IDLE
    private var pulse = 0f
    private var rotation = 0f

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
    private val arcRect = RectF()
    private val logo = context.getDrawable(R.drawable.logo)?.mutate()?.apply {
        setTint(Color.WHITE)
    }

    private var pulseAnim: ValueAnimator? = null
    private var busyAnim: ValueAnimator? = null

    fun setState(newState: State) {
        if (state == newState) return
        state = newState
        syncAnimators()
        invalidate()
    }

    fun getState(): State = state

    private fun syncAnimators() {
        val animationsOn = ValueAnimator.areAnimatorsEnabled()
        if (state == State.CONNECTED && animationsOn && isAttachedToWindow) {
            if (pulseAnim == null) {
                pulseAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 2200L
                    interpolator = LinearInterpolator()
                    repeatCount = ValueAnimator.INFINITE
                    addUpdateListener {
                        pulse = it.animatedValue as Float
                        invalidate()
                    }
                }
            }
            if (!pulseAnim!!.isStarted) pulseAnim!!.start()
        } else {
            pulseAnim?.cancel()
            pulseAnim = null
            pulse = 0f
        }

        if (state == State.BUSY && animationsOn && isAttachedToWindow) {
            if (busyAnim == null) {
                busyAnim = ValueAnimator.ofFloat(0f, 360f).apply {
                    duration = 1100L
                    interpolator = LinearInterpolator()
                    repeatCount = ValueAnimator.INFINITE
                    addUpdateListener {
                        rotation = it.animatedValue as Float
                        invalidate()
                    }
                }
            }
            if (!busyAnim!!.isStarted) busyAnim!!.start()
        } else {
            busyAnim?.cancel()
            busyAnim = null
            rotation = 0f
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimators()
    }

    override fun onDetachedFromWindow() {
        pulseAnim?.cancel()
        pulseAnim = null
        busyAnim?.cancel()
        busyAnim = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        // Escala basada en el diseño original de 156 px de alto.
        val s = size / 156f
        val cx = width / 2f
        val cy = height / 2f

        // Resplandor exterior.
        val glowRadius = 110f * s
        val glowColors = when (state) {
            State.CONNECTED -> intArrayOf(0x55FFFFFF, 0x00FFFFFF)
            State.ERROR -> intArrayOf(0x59FF6B5E, 0x00FF6B5E)
            State.BUSY -> intArrayOf(0x332CC295, 0x002CC295)
            State.IDLE -> intArrayOf(0x452FA98C, 0x002FA98C)
        }
        glowPaint.shader = RadialGradient(
            cx, cy, glowRadius,
            glowColors[0], glowColors[1], Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, glowRadius, glowPaint)

        // Anillo exterior fijo.
        strokePaint.strokeWidth = 1f * density
        strokePaint.color = when (state) {
            State.CONNECTED -> Color.parseColor("#30021B1A")
            State.ERROR -> Color.parseColor("#66FF6B5E")
            else -> Color.parseColor("#422CC295")
        }
        canvas.drawCircle(cx, cy, 66f * s, strokePaint)

        // Anillo de pulso al estar conectado.
        if (state == State.CONNECTED && pulseAnim != null) {
            val r = (66f + 32f * pulse) * s
            val alpha = ((1f - pulse).coerceIn(0f, 1f) * 0.55f * 255f).toInt()
            strokePaint.color = Color.argb(alpha, 2, 27, 26)
            strokePaint.strokeWidth = 1f * density
            canvas.drawCircle(cx, cy, r, strokePaint)
        }

        // Arco giratorio mientras procesa.
        if (state == State.BUSY) {
            val r = 74f * s
            arcRect.set(cx - r, cy - r, cx + r, cy + r)
            strokePaint.color = context.getColor(R.color.caribbean)
            strokePaint.strokeWidth = 2.2f * density
            strokePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawArc(arcRect, rotation, 64f, false, strokePaint)
            strokePaint.strokeCap = Paint.Cap.BUTT
        }

        // Núcleo.
        val coreRadius = (if (state == State.CONNECTED) 49f else 45f) * s
        val coreColors = when (state) {
            State.CONNECTED -> intArrayOf(0xFF35E3A5.toInt(), 0xFF0FA875.toInt(), 0xFF087452.toInt())
            State.ERROR -> intArrayOf(0xFFFF8A7D.toInt(), 0xFFD92D20.toInt())
            State.BUSY -> intArrayOf(0xFF2FA98C.toInt(), 0xFF17876D.toInt(), 0xFF0B453A.toInt())
            State.IDLE -> intArrayOf(0xFF4A8A76.toInt(), 0xFF235B4D.toInt(), 0xFF0E342C.toInt())
        }
        fillPaint.shader = LinearGradient(
            cx - coreRadius, cy - coreRadius,
            cx + coreRadius, cy + coreRadius,
            coreColors,
            if (coreColors.size == 3) floatArrayOf(0f, 0.45f, 1f) else null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, coreRadius, fillPaint)
        fillPaint.shader = null

        // Borde del núcleo.
        strokePaint.color = if (state == State.CONNECTED) 0x59FFFFFF else 0x26FFFFFF
        strokePaint.strokeWidth = 1f * density
        canvas.drawCircle(cx, cy, coreRadius, strokePaint)

        // Brillo superior del núcleo.
        highlightPaint.alpha = when (state) {
            State.CONNECTED -> 71
            State.ERROR -> 51
            else -> 31
        }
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
            l.draw(canvas)
        }
    }
}
