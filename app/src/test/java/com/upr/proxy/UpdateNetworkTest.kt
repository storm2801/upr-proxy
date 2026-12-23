package com.upr.proxy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URL

class UpdateNetworkTest {
    @Test
    fun allowsOnlyHttpsGithubHosts() {
        assertTrue(UpdateNetwork.isAllowedGithubUrl(URL("https://github.com/storm2801/upr-proxy/releases/download/v2.1.0/file.apk")))
        assertTrue(UpdateNetwork.isAllowedGithubUrl(URL("https://objects.githubusercontent.com/abc")))
        assertTrue(UpdateNetwork.isAllowedGithubUrl(URL("https://release-assets.githubusercontent.com/abc")))
        assertTrue(UpdateNetwork.isAllowedGithubUrl(URL("https://github.com:443/a")))

        assertFalse(UpdateNetwork.isAllowedGithubUrl(URL("http://github.com/a")))
        assertFalse(UpdateNetwork.isAllowedGithubUrl(URL("https://github.com.evil.test/a")))
        assertFalse(UpdateNetwork.isAllowedGithubUrl(URL("https://evil-githubusercontent.com/a")))
        assertFalse(UpdateNetwork.isAllowedGithubUrl(URL("https://githubusercontent.com/a")))
        assertFalse(UpdateNetwork.isAllowedGithubUrl(URL("https://example.com/a")))
        assertFalse(UpdateNetwork.isAllowedGithubUrl(URL("https://user:pass@github.com/a")))
        assertFalse(UpdateNetwork.isAllowedGithubUrl(URL("https://github.com:444/a")))
        assertFalse(UpdateNetwork.isAllowedGithubUrl(URL("ftp://github.com/a")))
    }

    @Test
    fun recognizesOnlyRedirectStatusCodes() {
        assertTrue(UpdateNetwork.isRedirect(301))
        assertTrue(UpdateNetwork.isRedirect(302))
        assertTrue(UpdateNetwork.isRedirect(303))
        assertTrue(UpdateNetwork.isRedirect(307))
        assertTrue(UpdateNetwork.isRedirect(308))
        assertFalse(UpdateNetwork.isRedirect(200))
        assertFalse(UpdateNetwork.isRedirect(206))
        assertFalse(UpdateNetwork.isRedirect(304))
        assertFalse(UpdateNetwork.isRedirect(404))
    }

    @Test
    fun readLimitedAcceptsExactLimitAndRejectsOverflow() {
        val payload = byteArrayOf(1, 2, 3, 4)
        assertArrayEquals(payload, UpdateNetwork.readLimited(ByteArrayInputStream(payload), 4))
        assertThrows(IOException::class.java) {
            UpdateNetwork.readLimited(ByteArrayInputStream(payload), 3)
        }
    }
}
