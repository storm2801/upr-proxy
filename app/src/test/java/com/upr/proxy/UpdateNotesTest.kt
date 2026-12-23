package com.upr.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateNotesTest {

    private val changelog = """
        ### Corregido
        - **Acceso a la intranet**: `*.upr.edu.cu` sale directo por WiFi.
        - **Reintento**: prueba `10.0.0.8` y `10.0.0.9` si la primera IP falla.

        ### Añadido
        - Detalle de [notas](https://example.com) sin enlaces crudos.
    """.trimIndent()

    @Test
    fun limpiaEncabezadosMarcasYEnlaces() {
        val items = UpdateNotes.clean(changelog)
        assertEquals(
            listOf(
                "Acceso a la intranet: *.upr.edu.cu sale directo por WiFi.",
                "Reintento: prueba 10.0.0.8 y 10.0.0.9 si la primera IP falla.",
                "Detalle de notas sin enlaces crudos.",
            ),
            items,
        )
        assertTrue(items.none { it.contains("**") || it.contains("`") || it.contains("#") })
        assertTrue(items.none { it.startsWith("Corregido") || it.startsWith("Añadido") })
    }

    @Test
    fun ignoraMarcasObligatorioYListasNumeradas() {
        val items = UpdateNotes.clean("[MANDATORY]\n• Primera\n1. Segunda\n* Tercera")
        assertEquals(listOf("Primera", "Segunda", "Tercera"), items)
    }

    @Test
    fun resumenVacioSiNoHayNotasUtiles() {
        val summary = UpdateNotes.summary("### Corregido\n\n### Añadido\n")
        assertEquals("", summary.text)
        assertFalse(summary.hasMore)
    }

    @Test
    fun resumenCortoNoMarcaVerTodo() {
        val summary = UpdateNotes.summary("- Mejora de rendimiento.\n- Corrección menor.")
        assertEquals("• Mejora de rendimiento.\n• Corrección menor.", summary.text)
        assertFalse(summary.hasMore)
    }

    @Test
    fun resumenLargoSeAcortaYOfreceVerTodo() {
        val raw = """
            - Acceso directo a la intranet de la UPR con la VPN activa para todos los hosts
              y rangos privados configurados en la aplicación móvil.
            - Segunda nota que tampoco debe desbordar la tarjeta del diálogo.
            - Tercera nota.
            - Cuarta nota que queda fuera del resumen.
        """.trimIndent()
        val summary = UpdateNotes.summary(raw, maxChars = 90, maxItems = 3)
        assertTrue(summary.text.length <= 90)
        assertTrue(summary.text.endsWith("…"))
        assertTrue(summary.hasMore)
        assertFalse(UpdateNotes.full(raw).isEmpty())
    }

    @Test
    fun textoCompletoConservaTodasLasNotas() {
        val full = UpdateNotes.full(changelog)
        assertTrue(full.contains("• Acceso a la intranet: *.upr.edu.cu sale directo por WiFi."))
        assertTrue(full.contains("• Detalle de notas sin enlaces crudos."))
        assertFalse(full.contains("**"))
    }

    @Test
    fun textoCompletoTieneRespaldoSiNoHayNotas() {
        assertEquals("• ${UpdateNotes.DEFAULT_NOTES}", UpdateNotes.full(null))
    }
}
