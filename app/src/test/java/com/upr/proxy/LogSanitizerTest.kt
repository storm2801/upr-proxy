package com.upr.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogSanitizerTest {

    @Test
    fun redactaUrlsCabecerasCookiesYAsignaciones() {
        val text = listOf(
            "POST http://alumno:s3cr3t@proxy.upr.edu.cu:8080/login?auth_user=alumno&auth_pass=s3cr3t&next=1",
            "Proxy-Authorization: Basic YWx1bW5vOnMzY3IzdA==",
            "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.token",
            "password=hunter2 user=alumno",
            """{"username":"alumno","token":"abc123","clave":"llave"}""",
            "conexión directa alumno:s3cr3t@10.2.1.80",
            "Set-Cookie: session=xyz; HttpOnly",
        ).joinToString("\n")

        val output = LogSanitizer.redactSensitive(text)

        for (secret in listOf("s3cr3t", "alumno", "YWx1bW5v", "eyJhbGci", "hunter2", "abc123", "llave", "xyz")) {
            assertFalse("quedó $secret en:\n$output", output.contains(secret))
        }
        assertTrue(output.contains("http://[REDACTADO]@proxy.upr.edu.cu:8080/login"))
        assertTrue(output.contains("?auth_user=[REDACTADO]&auth_pass=[REDACTADO]&next=[REDACTADO]"))
        assertTrue(output.contains("Proxy-Authorization: [REDACTADO]"))
        assertTrue(output.contains("Authorization: [REDACTADO]"))
        assertTrue(output.contains("password=[REDACTADO] user=[REDACTADO]"))
        assertTrue(output.contains("\"username\":\"[REDACTADO]\""))
        assertTrue(output.contains("conexión directa [REDACTADO]@10.2.1.80"))
        assertTrue(output.contains("Set-Cookie: [REDACTADO]; HttpOnly"))
    }

    @Test
    fun conservaMensajesNormalesSinAsignaciones() {
        val text = "El usuario o la contraseña son incorrectos. Revisa el portal."
        assertEquals(text, LogSanitizer.redactSensitive(text))
    }

    @Test
    fun sanitizaUsuarioComoPalabraYContrasenaEnCualquierPosicion() {
        val text = "alice falló con hunter2; malice y hunter2x no son secretos."
        val output = LogSanitizer.sanitizeForCredentials(text, "alice", "hunter2")
        assertEquals(
            "[REDACTADO] falló con [REDACTADO]; malice y [REDACTADO]x no son secretos.",
            output,
        )
    }

    @Test
    fun redaccionEsIdempotente() {
        val text = "usuario=alumno pass=s3cr3t Basic dXNlcjpwYXNz ?token=abc"
        val once = LogSanitizer.sanitizeForCredentials(text, "alumno", "s3cr3t")
        val twice = LogSanitizer.sanitizeForCredentials(once, "alumno", "s3cr3t")
        assertEquals(once, twice)
        assertFalse(once.contains("alumno"))
        assertFalse(once.contains("s3cr3t"))
        assertFalse(once.contains("dXNlcjpwYXNz"))
        assertFalse(once.contains("abc"))
    }

    @Test
    fun noConfundeClavesParecidas() {
        val text = "user-agent=curl userland=ok auth_pass=secreto"
        val output = LogSanitizer.redactSensitive(text)
        assertTrue(output.contains("user-agent=curl"))
        assertTrue(output.contains("userland=ok"))
        assertFalse(output.contains("secreto"))
    }
}
