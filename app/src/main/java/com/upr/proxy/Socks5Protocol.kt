package com.upr.proxy

/**
 * Funciones puras del protocolo SOCKS5 que usa el puente local.
 *
 * No conoce Android ni sockets: recibe y devuelve bytes para poder probar el
 * protocolo en la JVM.
 */
object Socks5Protocol {
    const val VERSION = 0x05
    const val CMD_CONNECT = 0x01
    const val ATYP_IPV4 = 0x01
    const val ATYP_DOMAIN = 0x03
    const val ATYP_IPV6 = 0x04
    const val METHOD_NO_AUTH = 0x00
    const val METHOD_NO_ACCEPTABLE = 0xFF
    const val REPLY_SUCCEEDED = 0x00
    const val REPLY_GENERAL_FAILURE = 0x01
    const val REPLY_COMMAND_NOT_SUPPORTED = 0x07
    const val REPLY_ADDRESS_TYPE_NOT_SUPPORTED = 0x08

    data class Header(
        val version: Int,
        val command: Int,
        val reserved: Int,
        val addressType: Int,
    )

    fun parseHeader(bytes: ByteArray): Header? {
        if (bytes.size < 4) return null
        return Header(
            version = bytes[0].toInt() and 0xFF,
            command = bytes[1].toInt() and 0xFF,
            reserved = bytes[2].toInt() and 0xFF,
            addressType = bytes[3].toInt() and 0xFF,
        )
    }

    /** Elige el método sin autenticación si el cliente lo ofrece. */
    fun selectMethod(methods: ByteArray): Int {
        for (raw in methods) {
            if ((raw.toInt() and 0xFF) == METHOD_NO_AUTH) return METHOD_NO_AUTH
        }
        return METHOD_NO_ACCEPTABLE
    }

    fun encodeGreetingResponse(method: Int): ByteArray =
        byteArrayOf(VERSION.toByte(), method.toByte())

    /** Respuesta SOCKS5 con IPv4 0.0.0.0 y puerto 0. */
    fun encodeReply(reply: Int): ByteArray = byteArrayOf(
        VERSION.toByte(),
        reply.toByte(),
        0x00,
        ATYP_IPV4.toByte(),
        0x00, 0x00, 0x00, 0x00,
        0x00, 0x00,
    )

    fun parsePort(high: Byte, low: Byte): Int =
        ((high.toInt() and 0xFF) shl 8) or (low.toInt() and 0xFF)

    fun encodePort(port: Int): ByteArray {
        val safe = port and 0xFFFF
        return byteArrayOf(
            ((safe ushr 8) and 0xFF).toByte(),
            (safe and 0xFF).toByte(),
        )
    }

    fun formatIpv4(bytes: ByteArray, offset: Int = 0): String? {
        if (offset < 0 || bytes.size < offset + 4) return null
        return buildString {
            for (index in 0 until 4) {
                if (index > 0) append('.')
                append(bytes[offset + index].toInt() and 0xFF)
            }
        }
    }

    fun formatIpv6(bytes: ByteArray, offset: Int = 0): String? {
        if (offset < 0 || bytes.size < offset + 16) return null
        return buildString {
            for (index in 0 until 16 step 2) {
                if (index > 0) append(':')
                val group = ((bytes[offset + index].toInt() and 0xFF) shl 8) or
                    (bytes[offset + index + 1].toInt() and 0xFF)
                append(Integer.toHexString(group))
            }
        }
    }
}
