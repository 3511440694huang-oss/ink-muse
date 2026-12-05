package com.inkspire.muse.llm

import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorMapperTest {

    @Test
    fun unauthorizedMapsToBadKey() {
        val error = ErrorMapper.map(401, "{\"error\":\"invalid api key\"}", "application/json", null)
        assertEquals(LlmErrorKind.BAD_KEY, error.kind)
        assertEquals(RecoveryAction.EDIT_PROVIDER, error.action)
    }

    @Test
    fun rateLimitUsesRetryAfterHeader() {
        val error = ErrorMapper.map(429, "too many requests", "application/json", "7")
        assertEquals(LlmErrorKind.RATE_LIMITED, error.kind)
        assertEquals(7000L, error.retryAfterMs)
        assertEquals(RecoveryAction.RETRY, error.action)
    }

    @Test
    fun notFoundWithModelNameMapsToModelNotFound() {
        val error = ErrorMapper.map(404, "{\"error\":{\"message\":\"model gpt-9 does not exist\"}}", "application/json", null)
        assertEquals(LlmErrorKind.MODEL_NOT_FOUND, error.kind)
        assertEquals(RecoveryAction.CHANGE_MODEL, error.action)
    }

    @Test
    fun htmlResponseIsNonJson() {
        val error = ErrorMapper.map(200, "<html><body>login</body></html>", "text/html", null)
        assertEquals(LlmErrorKind.NON_JSON, error.kind)
    }

    @Test
    fun serverErrorRetries() {
        val error = ErrorMapper.map(503, "oops", "text/plain", null)
        assertEquals(LlmErrorKind.SERVER_ERROR, error.kind)
        assertEquals(RecoveryAction.RETRY, error.action)
    }

    @Test
    fun badRequestSurfacesServerMessage() {
        val body = """{"type":"error","error":{"type":"MissingSessionID","message":"Request is missing x-opencode-session"}}"""
        val error = ErrorMapper.map(400, body, "application/json", null)
        assertEquals(LlmErrorKind.UNKNOWN, error.kind)
        assertTrue(error.userMessage.contains("400"))
        assertTrue(error.userMessage.contains("x-opencode-session"))
    }

    @Test
    fun timeoutComesFromThrowable() {
        val error = ErrorMapper.map(0, "", null, null, SocketTimeoutException("timeout"))
        assertEquals(LlmErrorKind.TIMEOUT, error.kind)
    }

    @Test
    fun offlineComesFromIOException() {
        val error = ErrorMapper.fromThrowable(IOException("network unreachable"))
        assertTrue(error.kind == LlmErrorKind.OFFLINE || error.kind == LlmErrorKind.UNKNOWN)
    }
}
