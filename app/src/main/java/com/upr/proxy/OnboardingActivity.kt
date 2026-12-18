package com.upr.proxy

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity

class OnboardingActivity : AppCompatActivity() {

    private lateinit var slide1: View
    private lateinit var slide2: View
    private lateinit var slide3: View
    private lateinit var dot1: View
    private lateinit var dot2: View
    private lateinit var dot3: View
    private lateinit var btnNext: Button
    private var current = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // FLAG_SECURE eliminado: se permiten capturas de pantalla
        setContentView(R.layout.activity_onboarding)

        slide1 = findViewById(R.id.slide1)
        slide2 = findViewById(R.id.slide2)
        slide3 = findViewById(R.id.slide3)
        dot1 = findViewById(R.id.dot1)
        dot2 = findViewById(R.id.dot2)
        dot3 = findViewById(R.id.dot3)
        btnNext = findViewById(R.id.btnNext)
        val btnSkip: Button = findViewById(R.id.btnSkip)

        btnNext.setOnClickListener { if (current < 2) mostrarSlide(current + 1) else terminar() }
        btnSkip.setOnClickListener { terminar() }
        actualizarIndicadores()
    }

    private fun mostrarSlide(index: Int) {
        if (index == current) return
        val oldV = getSlide(current)
        val newV = getSlide(index)
        val offset = 60f * resources.displayMetrics.density
        newV.visibility = View.VISIBLE
        newV.alpha = 0f
        newV.translationX = offset
        newV.animate().alpha(1f).translationX(0f).setDuration(280)
            .setInterpolator(AccelerateDecelerateInterpolator()).start()
        oldV.animate().alpha(0f).translationX(-offset).setDuration(220)
            .withEndAction {
                oldV.visibility = View.GONE
                oldV.alpha = 1f
                oldV.translationX = 0f
            }.start()
        current = index
        actualizarIndicadores()
        btnNext.setText(if (current == 2) R.string.onboarding_finish else R.string.onboarding_next)
    }

    private fun getSlide(i: Int): View = when (i) {
        0 -> slide1
        1 -> slide2
        else -> slide3
    }

    private fun actualizarIndicadores() {
        val dots = listOf(dot1, dot2, dot3)
        dots.forEachIndexed { i, dot ->
            dot.setBackgroundResource(if (current == i) R.drawable.dot_green else R.drawable.dot_gray)
        }
    }

    private fun terminar() {
        SecurePrefs.get(this).edit().putBoolean("onboarding_done", true).apply()
        startActivity(Intent(this, MainActivity::class.java))
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        finish()
    }
}
