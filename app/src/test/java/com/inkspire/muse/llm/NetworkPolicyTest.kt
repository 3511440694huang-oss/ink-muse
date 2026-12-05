package com.inkspire.muse.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPolicyTest {

    @Test
    fun httpsPublicIsAllowed() {
        assertNull(NetworkPolicy.check("https://api.openai.com/v1"))
    }

    @Test
    fun httpPublicIsRejected() {
        assertNotNull(NetworkPolicy.check("http://api.example.com/v1"))
        assertNotNull(NetworkPolicy.check("http://8.8.8.8/v1"))
    }

    @Test
    fun httpLoopbackAndLanAreAllowed() {
        assertNull(NetworkPolicy.check("http://127.0.0.1:11434/v1"))
        assertNull(NetworkPolicy.check("http://localhost:8080/v1"))
        assertNull(NetworkPolicy.check("http://192.168.1.9:11434/v1"))
        assertNull(NetworkPolicy.check("http://10.0.0.5/v1"))
        assertNull(NetworkPolicy.check("http://172.16.3.4/v1"))
    }

    @Test
    fun missingSchemeIsRejected() {
        assertNotNull(NetworkPolicy.check("api.openai.com/v1"))
        assertNotNull(NetworkPolicy.check(""))
    }

    // ---------------------------------------------------------- 重定向逐跳校验

    @Test
    fun redirectResolvesRelativePaths() {
        val decision = NetworkPolicy.checkRedirect("https://api.example.com/v1/chat", "/v2/chat")
        assertEquals("https://api.example.com/v2/chat", (decision as NetworkPolicy.RedirectDecision.Follow).url)
    }

    @Test
    fun redirectToPublicHttpIsRejected() {
        val decision = NetworkPolicy.checkRedirect("https://api.example.com/v1", "http://api.example.com/v2")
        assertTrue(decision is NetworkPolicy.RedirectDecision.Rejected)
    }

    @Test
    fun redirectToLanHttpIsAllowed() {
        val decision = NetworkPolicy.checkRedirect(
            "http://192.168.1.9:11434/v1",
            "http://192.168.1.9:11434/v2/chat",
        )
        assertEquals(
            "http://192.168.1.9:11434/v2/chat",
            (decision as NetworkPolicy.RedirectDecision.Follow).url,
        )
    }

    @Test
    fun protocolRelativeRedirectKeepsHttps() {
        val decision = NetworkPolicy.checkRedirect("https://api.example.com/v1", "//evil.example.com/x")
        assertEquals(
            "https://evil.example.com/x",
            (decision as NetworkPolicy.RedirectDecision.Follow).url,
        )
    }

    @Test
    fun emptyOrUnsupportedRedirectIsRejected() {
        assertTrue(NetworkPolicy.checkRedirect("https://api.example.com/v1", "") is NetworkPolicy.RedirectDecision.Rejected)
        assertTrue(NetworkPolicy.checkRedirect("https://api.example.com/v1", "ftp://x/y") is NetworkPolicy.RedirectDecision.Rejected)
    }

    @Test
    fun hostOfStripsUserInfoAndPort() {
        org.junit.Assert.assertEquals(
            "192.168.1.9",
            NetworkPolicy.hostOf("http://user:pass@192.168.1.9:11434/v1"),
        )
    }
}
