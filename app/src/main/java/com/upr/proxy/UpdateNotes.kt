package com.upr.proxy

/**
 * Limpia y acorta las notas de una actualización para mostrarlas en el diálogo.
 *
 * Las notas vienen del manifiesto firmado y suelen conservar marcas de Markdown
 * del CHANGELOG. Aquí se convierten en viñetas legibles y se limitan a unas
 * pocas líneas; el texto completo queda disponible aparte.
 */
object UpdateNotes {
    const val SUMMARY_MAX_CHARS = 120
    const val SUMMARY_MAX_ITEMS = 3

    data class Summary(val text: String, val hasMore: Boolean)

    private val HEADING_RE = Regex("^#{1,6}\\s+")
    private val LIST_MARKER_RE = Regex("^(?:[-*+•]|\\d+[.)])\\s+")
    private val LINK_RE = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    private val MANDATORY_RE = Regex("^\\[MANDATORY]\\s*", RegexOption.IGNORE_CASE)
    private val WHITESPACE_RE = Regex("\\s+")

    // El workflow de release quita "### " del CHANGELOG, así que las secciones
    // llegan como líneas sueltas ("Corregido", "Añadido"...). No son viñetas.
    private val SECTION_LABELS = setOf(
        "corregido", "añadido", "agregado", "cambiado", "eliminado", "mejorado",
        "mejoras", "correcciones", "novedades", "cambios", "fixed", "added",
        "changed", "removed", "improved",
    )

    /** Devuelve las notas como texto plano, una entrada por viñeta. */
    fun clean(raw: String?): List<String> {
        val result = mutableListOf<String>()
        for (rawLine in raw.orEmpty().lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || HEADING_RE.containsMatchIn(line)) continue
            val plain = stripInline(LIST_MARKER_RE.replaceFirst(MANDATORY_RE.replaceFirst(line, ""), ""))
            if (plain.isEmpty()) continue
            if (SECTION_LABELS.contains(plain.trimEnd(':', '.').lowercase())) continue
            if (result.lastOrNull() != plain) result.add(plain)
        }
        return result
    }

    /** Resumen corto para la tarjeta del diálogo, con viñetas y límite de caracteres. */
    fun summary(
        raw: String?,
        maxChars: Int = SUMMARY_MAX_CHARS,
        maxItems: Int = SUMMARY_MAX_ITEMS,
    ): Summary {
        val items = clean(raw)
        if (items.isEmpty()) return Summary("", false)

        val selected = items.take(maxItems.coerceAtLeast(1))
        var text = selected.joinToString("\n") { "• $it" }
        var hasMore = items.size > selected.size

        if (text.length > maxChars) {
            val cut = text.take(maxChars - 1)
            val boundary = cut.lastIndexOfAny(charArrayOf(' ', '\n', ',', ';', '.', ':'))
            val safe = if (boundary >= maxChars / 2) cut.substring(0, boundary) else cut
            text = safe.trimEnd().trimEnd(',', ';', ':', '.') + "…"
            hasMore = true
        }
        return Summary(text, hasMore)
    }

    /** Texto completo para el diálogo de detalle, con una viñeta por línea. */
    fun full(raw: String?): String {
        val items = clean(raw).ifEmpty { listOf(DEFAULT_NOTES) }
        return items.joinToString("\n\n") { "• $it" }
    }

    const val DEFAULT_NOTES = "Mejoras de rendimiento y estabilidad."

    private fun stripInline(value: String): String {
        var s = LINK_RE.replace(value, "$1")
        s = s.replace("**", "").replace("__", "").replace("`", "")
        return WHITESPACE_RE.replace(s, " ").trim()
    }
}
