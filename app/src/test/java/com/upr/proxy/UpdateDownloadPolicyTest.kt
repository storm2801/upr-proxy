package com.upr.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDownloadPolicyTest {

    @Test
    fun retryableHttpCodes() {
        assertTrue(UpdateDownloadPolicy.isRetryableHttp(408))
        assertTrue(UpdateDownloadPolicy.isRetryableHttp(429))
        assertTrue(UpdateDownloadPolicy.isRetryableHttp(500))
        assertTrue(UpdateDownloadPolicy.isRetryableHttp(503))
        assertFalse(UpdateDownloadPolicy.isRetryableHttp(200))
        assertFalse(UpdateDownloadPolicy.isRetryableHttp(400))
        assertFalse(UpdateDownloadPolicy.isRetryableHttp(403))
        assertFalse(UpdateDownloadPolicy.isRetryableHttp(404))
        assertFalse(UpdateDownloadPolicy.isRetryableHttp(416))
    }

    @Test
    fun backoffGrowsAndIsBounded() {
        assertEquals(1000L, UpdateDownloadPolicy.backoffDelayMs(1))
        assertEquals(2000L, UpdateDownloadPolicy.backoffDelayMs(2))
        assertEquals(4000L, UpdateDownloadPolicy.backoffDelayMs(3))
        assertEquals(8000L, UpdateDownloadPolicy.backoffDelayMs(4))
        assertEquals(16000L, UpdateDownloadPolicy.backoffDelayMs(5))
        assertEquals(1000L, UpdateDownloadPolicy.backoffDelayMs(0))
        assertEquals(1000L, UpdateDownloadPolicy.backoffDelayMs(-3))
        assertEquals(16000L, UpdateDownloadPolicy.backoffDelayMs(99))
    }

    @Test
    fun planResponseStartsNewDownloadOn200() {
        val plan = UpdateDownloadPolicy.planResponse(
            statusCode = 200,
            existingBytes = 0,
            expectedTotal = 1000,
            contentLength = 1000,
        )
        assertEquals(
            UpdateDownloadPolicy.ResponsePlan.Proceed(
                append = false,
                startOffset = 0,
                expectedRemaining = 1000,
            ),
            plan,
        )
    }

    @Test
    fun planResponseRestartsOn200EvenWithPartialFile() {
        val plan = UpdateDownloadPolicy.planResponse(
            statusCode = 200,
            existingBytes = 300,
            expectedTotal = 1000,
            contentLength = 1000,
        )
        assertEquals(
            UpdateDownloadPolicy.ResponsePlan.Proceed(
                append = false,
                startOffset = 0,
                expectedRemaining = 1000,
            ),
            plan,
        )
    }

    @Test
    fun planResponseResumesOn206() {
        val plan = UpdateDownloadPolicy.planResponse(
            statusCode = 206,
            existingBytes = 400,
            expectedTotal = 1000,
            contentLength = 600,
        )
        assertEquals(
            UpdateDownloadPolicy.ResponsePlan.Proceed(
                append = true,
                startOffset = 400,
                expectedRemaining = 600,
            ),
            plan,
        )
    }

    @Test
    fun planResponseAllowsUnknownContentLength() {
        val plan = UpdateDownloadPolicy.planResponse(
            statusCode = 200,
            existingBytes = 0,
            expectedTotal = 1000,
            contentLength = -1,
        )
        assertTrue(plan is UpdateDownloadPolicy.ResponsePlan.Proceed)
    }

    @Test
    fun planResponseRejectsInvalidCases() {
        assertTrue(
            UpdateDownloadPolicy.planResponse(206, 0, 1000, 1000)
                is UpdateDownloadPolicy.ResponsePlan.Invalid,
        )
        assertTrue(
            UpdateDownloadPolicy.planResponse(200, 0, 1000, 999)
                is UpdateDownloadPolicy.ResponsePlan.Invalid,
        )
        assertTrue(
            UpdateDownloadPolicy.planResponse(206, 400, 1000, 999)
                is UpdateDownloadPolicy.ResponsePlan.Invalid,
        )
        assertTrue(
            UpdateDownloadPolicy.planResponse(200, 1000, 1000, 0)
                is UpdateDownloadPolicy.ResponsePlan.Invalid,
        )
        assertTrue(
            UpdateDownloadPolicy.planResponse(200, -1, 1000, 1000)
                is UpdateDownloadPolicy.ResponsePlan.Invalid,
        )
        assertTrue(
            UpdateDownloadPolicy.planResponse(200, 0, 0, 0)
                is UpdateDownloadPolicy.ResponsePlan.Invalid,
        )
        assertFalse(
            UpdateDownloadPolicy.planResponse(302, 0, 1000, 1000)
                .let { it is UpdateDownloadPolicy.ResponsePlan.Invalid && it.deletePartial },
        )
        assertTrue(
            UpdateDownloadPolicy.planResponse(200, 0, 1000, 999)
                .let { it is UpdateDownloadPolicy.ResponsePlan.Invalid && it.deletePartial },
        )
        assertTrue(
            UpdateDownloadPolicy.planResponse(302, 0, 1000, 1000)
                is UpdateDownloadPolicy.ResponsePlan.Invalid,
        )
    }

    @Test
    fun progressPercentClampsAndHandlesZeroExpected() {
        assertEquals(0, UpdateDownloadPolicy.progressPercent(0, 100))
        assertEquals(50, UpdateDownloadPolicy.progressPercent(50, 100))
        assertEquals(100, UpdateDownloadPolicy.progressPercent(150, 100))
        assertEquals(0, UpdateDownloadPolicy.progressPercent(-5, 100))
        assertEquals(0, UpdateDownloadPolicy.progressPercent(50, 0))
        assertEquals(0, UpdateDownloadPolicy.progressPercent(50, -10))
    }

    @Test
    fun isCompleteRequiresExactPositiveMatch() {
        assertTrue(UpdateDownloadPolicy.isComplete(100, 100))
        assertFalse(UpdateDownloadPolicy.isComplete(99, 100))
        assertFalse(UpdateDownloadPolicy.isComplete(101, 100))
        assertFalse(UpdateDownloadPolicy.isComplete(0, 0))
        assertFalse(UpdateDownloadPolicy.isComplete(10, -1))
    }
}
