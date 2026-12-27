package com.upr.proxy

import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CampusHttpChunkedTest {

    private fun decode(raw: String): String =
        CampusHttp.ChunkedInputStream(
            ByteArrayInputStream(raw.toByteArray(StandardCharsets.US_ASCII)),
        ).use { input -> String(input.readBytes(), StandardCharsets.UTF_8) }

    @Test
    fun decodificaVariosChunksConExtensionYTamanoHexadecimal() {
        val body = "5;foo=bar\r\nhello\r\nA\r\n0123456789\r\n0\r\n\r\n"
        assertEquals("hello0123456789", decode(body))
    }

    @Test
    fun aceptaSaltosDeLineaSinCrEIgnoraTrailers() {
        val body = "4\nWiki\n0\nX-Trailer: 1\n\n"
        assertEquals("Wiki", decode(body))
    }

    @Test
    fun rechazaTamanoInvalidoOChunkTruncado() {
        assertThrows(IOException::class.java) { decode("ZZ\r\nabc\r\n0\r\n\r\n") }
        assertThrows(IOException::class.java) { decode("5\r\nabc") }
    }
}
