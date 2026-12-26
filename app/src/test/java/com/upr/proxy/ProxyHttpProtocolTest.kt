package com.upr.proxy

import java.nio.charset.StandardCharsets
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyHttpProtocolTest {

    @Test
    fun basicAuthHeaderUsesUtf8() {
        assertNull(ProxyHttpProtocol.basicAuthHeader(null, "x"))
        assertNull(ProxyHttpProtocol.basicAuthHeader("", "x"))
        val expected = "Basic " + Base64.getEncoder()
            .encodeToString("usuario:clave".toByteArray(StandardCharsets.UTF_8))
        assertEquals(expected, ProxyHttpProtocol.basicAuthHeader("usuario", "clave"))
        val withoutPass = "Basic " + Base64.getEncoder()
            .encodeToString("usuario:".toByteArray(StandardCharsets.UTF_8))
        assertEquals(withoutPass, ProxyHttpProtocol.basicAuthHeader("usuario", null))
    }

    @Test
    fun formatTargetBracketsIpv6() {
        assertEquals("example.com:443", ProxyHttpProtocol.formatTarget("example.com", 443))
        assertEquals("[2001:db8::1]:8443", ProxyHttpProtocol.formatTarget("2001:db8::1", 8443))
        assertEquals("[::1]:443", ProxyHttpProtocol.formatTarget("[::1]", 443))
    }

    @Test
    fun buildConnectRequestIncludesHeadersAndOptionalAuth() {
        val request = String(
            ProxyHttpProtocol.buildConnectRequest("example.com", 443, "Basic abc"),
            StandardCharsets.UTF_8,
        )
        assertTrue(request.startsWith("CONNECT example.com:443 HTTP/1.1\r\n"))
        assertTrue(request.contains("Host: example.com:443\r\n"))
        assertTrue(request.contains("Proxy-Connection: keep-alive\r\n"))
        assertTrue(request.contains("Connection: keep-alive\r\n"))
        assertTrue(request.contains("Proxy-Authorization: Basic abc\r\n"))
        assertTrue(request.endsWith("\r\n\r\n"))

        val noAuth = String(
            ProxyHttpProtocol.buildConnectRequest("example.com", 443),
            StandardCharsets.UTF_8,
        )
        assertFalse(noAuth.contains("Proxy-Authorization"))
    }

    @Test
    fun parseStatusLineAcceptsHttpResponses() {
        val ok = ProxyHttpProtocol.parseStatusLine("HTTP/1.1 200 Connection established")
        assertEquals(ProxyHttpProtocol.STATUS_OK, ok?.code)
        assertEquals("HTTP/1.1 200 Connection established", ok?.line)
        assertEquals(407, ProxyHttpProtocol.parseStatusLine("HTTP/1.0 407 Auth")?.code)
        assertEquals(503, ProxyHttpProtocol.parseStatusLine("  HTTP/1.1 503 Busy  ")?.code)
        assertNull(ProxyHttpProtocol.parseStatusLine(null))
        assertNull(ProxyHttpProtocol.parseStatusLine(""))
        assertNull(ProxyHttpProtocol.parseStatusLine("HTTP/1.1"))
        assertNull(ProxyHttpProtocol.parseStatusLine("ICMP 200 OK"))
        assertNull(ProxyHttpProtocol.parseStatusLine("HTTP/1.1 abc OK"))
        assertNull(ProxyHttpProtocol.parseStatusLine("HTTP/1.1 99 Low"))
        assertNull(ProxyHttpProtocol.parseStatusLine("HTTP/1.1 600 High"))
    }

    @Test
    fun statusHelpers() {
        val ok = ProxyHttpProtocol.Status(200, "HTTP/1.1 200 OK")
        val created = ProxyHttpProtocol.Status(204, "HTTP/1.1 204 No Content")
        val redirect = ProxyHttpProtocol.Status(302, "HTTP/1.1 302 Found")
        val auth = ProxyHttpProtocol.Status(407, "HTTP/1.1 407 Proxy Authentication Required")
        val busy = ProxyHttpProtocol.Status(503, "HTTP/1.1 503 Service Unavailable")
        val forbidden = ProxyHttpProtocol.Status(403, "HTTP/1.1 403 Forbidden")

        assertTrue(ProxyHttpProtocol.isSuccess(ok))
        assertTrue(ProxyHttpProtocol.isSuccess(created))
        assertFalse(ProxyHttpProtocol.isSuccess(redirect))
        assertFalse(ProxyHttpProtocol.isSuccess(null))
        assertTrue(ProxyHttpProtocol.isAuthRequired(auth))
        assertFalse(ProxyHttpProtocol.isAuthRequired(ok))
        assertTrue(ProxyHttpProtocol.isTransientUnavailable(busy))
        assertFalse(ProxyHttpProtocol.isTransientUnavailable(auth))
        assertTrue(ProxyHttpProtocol.shouldRetryAsHostname(forbidden, true))
        assertFalse(ProxyHttpProtocol.shouldRetryAsHostname(forbidden, false))
        assertFalse(ProxyHttpProtocol.shouldRetryAsHostname(auth, true))
        assertFalse(ProxyHttpProtocol.shouldRetryAsHostname(null, true))
    }
}
