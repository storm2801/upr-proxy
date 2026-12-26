package com.upr.proxy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Socks5ProtocolTest {

    @Test
    fun parseHeaderReadsFieldsAndRejectsShortInput() {
        assertNull(Socks5Protocol.parseHeader(byteArrayOf(5, 1, 0)))
        val header = Socks5Protocol.parseHeader(byteArrayOf(5, 1, 0, 3))
        assertEquals(5, header?.version)
        assertEquals(1, header?.command)
        assertEquals(0, header?.reserved)
        assertEquals(3, header?.addressType)
        assertTrue(Socks5Protocol.parseHeader(ByteArray(4)) != null)
    }

    @Test
    fun selectMethodPrefersNoAuthElseRejects() {
        assertEquals(
            Socks5Protocol.METHOD_NO_AUTH,
            Socks5Protocol.selectMethod(byteArrayOf(0x02, 0x00, 0x01)),
        )
        assertEquals(
            Socks5Protocol.METHOD_NO_ACCEPTABLE,
            Socks5Protocol.selectMethod(byteArrayOf(0x02, 0x01)),
        )
        assertEquals(
            Socks5Protocol.METHOD_NO_ACCEPTABLE,
            Socks5Protocol.selectMethod(byteArrayOf()),
        )
    }

    @Test
    fun greetingAndReplyHaveExpectedShape() {
        assertArrayEquals(
            byteArrayOf(5, 0),
            Socks5Protocol.encodeGreetingResponse(Socks5Protocol.METHOD_NO_AUTH),
        )
        assertArrayEquals(
            byteArrayOf(5, 0xFF.toByte()),
            Socks5Protocol.encodeGreetingResponse(Socks5Protocol.METHOD_NO_ACCEPTABLE),
        )
        assertArrayEquals(
            byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0),
            Socks5Protocol.encodeReply(Socks5Protocol.REPLY_SUCCEEDED),
        )
        assertArrayEquals(
            byteArrayOf(5, 7, 0, 1, 0, 0, 0, 0, 0, 0),
            Socks5Protocol.encodeReply(Socks5Protocol.REPLY_COMMAND_NOT_SUPPORTED),
        )
    }

    @Test
    fun portEncodingRoundTrips() {
        val encoded = Socks5Protocol.encodePort(8080)
        assertArrayEquals(byteArrayOf(0x1F, 0x90.toByte()), encoded)
        assertEquals(8080, Socks5Protocol.parsePort(encoded[0], encoded[1]))
        assertEquals(0, Socks5Protocol.parsePort(0, 0))
        assertEquals(65535, Socks5Protocol.parsePort(0xFF.toByte(), 0xFF.toByte()))
        assertArrayEquals(
            byteArrayOf(0xFF.toByte(), 0xFF.toByte()),
            Socks5Protocol.encodePort(-1),
        )
        assertArrayEquals(
            byteArrayOf(0x11, 0x70),
            Socks5Protocol.encodePort(70000),
        )
    }

    @Test
    fun formatIpv4AndIpv6() {
        assertEquals(
            "10.2.1.80",
            Socks5Protocol.formatIpv4(byteArrayOf(10, 2, 1, 80)),
        )
        assertNull(Socks5Protocol.formatIpv4(byteArrayOf(10, 2, 1)))
        assertNull(Socks5Protocol.formatIpv4(byteArrayOf(10, 2, 1, 80), offset = -1))
        assertNull(Socks5Protocol.formatIpv4(byteArrayOf(10, 2, 1, 80), offset = 1))

        val ipv6 = ByteArray(16)
        ipv6[0] = 0x20
        ipv6[1] = 0x01
        ipv6[2] = 0x0d
        ipv6[3] = 0xb8.toByte()
        ipv6[14] = 0x00
        ipv6[15] = 0x01
        assertEquals("2001:db8:0:0:0:0:0:1", Socks5Protocol.formatIpv6(ipv6))
        assertNull(Socks5Protocol.formatIpv6(ByteArray(15)))
        assertFalse(Socks5Protocol.formatIpv6(ByteArray(16)).isNullOrEmpty())
    }
}
