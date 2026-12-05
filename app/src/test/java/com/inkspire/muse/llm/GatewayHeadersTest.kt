package com.inkspire.muse.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewayHeadersTest {

    @Test
    fun openCodeGetsSessionHeader() {
        val headers = GatewayHeaders.apply(mapOf("Authorization" to "Bearer x"), "https://opencode.ai/zen/go/v1")
        assertTrue(headers.containsKey("x-opencode-session"))
        assertEquals("Bearer x", headers["Authorization"])
    }

    @Test
    fun otherHostsAreUntouched() {
        val original = mapOf("Authorization" to "Bearer x")
        assertEquals(original, GatewayHeaders.apply(original, "https://api.openai.com/v1"))
    }

    @Test
    fun userSessionHeaderWins() {
        val original = mapOf("x-opencode-session" to "mine")
        assertEquals("mine", GatewayHeaders.apply(original, "https://opencode.ai/zen/go/v1")["x-opencode-session"])
    }
}
