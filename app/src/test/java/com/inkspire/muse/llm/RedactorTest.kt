package com.inkspire.muse.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorTest {

    @Test
    fun geminiKeyIsMasked() {
        val key = "AIza" + "A".repeat(35)
        assertEquals("key=AIza***", Redactor.scrub("key=$key"))
    }

    @Test
    fun shortGeminiLikeStringIsKept() {
        assertFalse(Redactor.scrub("AIza123").contains("***"))
    }

    @Test
    fun openAiKeyAndBearerAreMasked() {
        val text = "Authorization: Bearer sk-abcdefghijklmnopqrstuvwx"
        val out = Redactor.scrub(text)
        assertFalse(out.contains("sk-abcdefghijklmnopqrstuvwx"))
        assertTrue(out.contains("***"))
    }

    @Test
    fun rememberedCustomKeyIsMasked() {
        val key = "oc_sk_custom_key_for_test"
        Redactor.remember(key)
        assertFalse(Redactor.scrub("token=$key").contains(key))
    }

    @Test
    fun scrubIsIdempotent() {
        val once = Redactor.scrub("Bearer sk-abcdefghijklmnopqrstuvwx")
        assertEquals(once, Redactor.scrub(once))
    }
}
