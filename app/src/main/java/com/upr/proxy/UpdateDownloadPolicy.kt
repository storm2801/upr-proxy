package com.upr.proxy

/**
 * Reglas puras del actualizador: reintentos, espera creciente y reanudación
 * de descargas con `Range`. Se prueba en la JVM sin red ni archivos reales.
 */
object UpdateDownloadPolicy {
    const val MAX_ATTEMPTS = 4

    sealed class ResponsePlan {
        data class Proceed(
            val append: Boolean,
            val startOffset: Long,
            val expectedRemaining: Long,
        ) : ResponsePlan()

        data class Invalid(
            val deletePartial: Boolean,
            val message: String,
        ) : ResponsePlan()
    }

    fun isRetryableHttp(code: Int): Boolean = code == 408 || code == 429 || code >= 500

    /** Esperas de 1, 2 y 4 segundos entre los 4 intentos. */
    fun backoffDelayMs(attempt: Int): Long {
        val safeAttempt = attempt.coerceIn(1, 5)
        return 1000L shl (safeAttempt - 1)
    }

    /**
     * Interpreta la respuesta HTTP de una descarga o reanudación.
     *
     * - `206` con bytes parciales: continúa añadiendo al `.part`.
     * - `200` (aunque se pidiera `Range`): reinicia desde cero.
     * - `206` sin bytes parciales, o tamaño que no cuadra: inválido.
     */
    fun planResponse(
        statusCode: Int,
        existingBytes: Long,
        expectedTotal: Long,
        contentLength: Long,
    ): ResponsePlan {
        if (statusCode != 200 && statusCode != 206) {
            return ResponsePlan.Invalid(false, "Respuesta HTTP inesperada")
        }
        if (expectedTotal <= 0 || existingBytes < 0) {
            return ResponsePlan.Invalid(true, "Tamaño de descarga inválido.")
        }
        if (statusCode == 206 && existingBytes == 0L) {
            return ResponsePlan.Invalid(false, "El servidor envió una respuesta parcial inesperada.")
        }
        val append = statusCode == 206 && existingBytes > 0
        val start = if (append) existingBytes else 0L
        if (start >= expectedTotal) {
            return ResponsePlan.Invalid(true, "El archivo parcial no coincide con el tamaño esperado.")
        }
        val remaining = expectedTotal - start
        if (contentLength >= 0 && contentLength != remaining) {
            return ResponsePlan.Invalid(true, "El tamaño anunciado no coincide con el manifiesto.")
        }
        return ResponsePlan.Proceed(append, start, remaining)
    }

    fun progressPercent(downloaded: Long, expected: Long): Int {
        if (expected <= 0) return 0
        val clamped = downloaded.coerceIn(0L, expected)
        return ((clamped * 100L) / expected).toInt().coerceIn(0, 100)
    }

    fun isComplete(downloaded: Long, expected: Long): Boolean =
        expected > 0 && downloaded == expected
}
