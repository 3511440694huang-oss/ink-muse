package com.inkspire.muse.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SseLineParserTest {

    @Test
    fun singleFrameDispatchesOnBlankLine() {
        val parser = SseLineParser()
        assertNull(parser.feed("data: hello"))
        val frame = parser.feed("")
        assertEquals("hello", frame?.data)
        assertNull(frame?.event)
    }

    @Test
    fun multilineDataIsJoinedWithNewline() {
        val parser = SseLineParser()
        parser.feed("data: line1")
        parser.feed("data: line2")
        assertEquals("line1\nline2", parser.feed("")?.data)
    }

    @Test
    fun eventAndIdAndRetryAreParsed() {
        val parser = SseLineParser()
        parser.feed("event: message_start")
        parser.feed("id: 42")
        parser.feed("retry: 1500")
        parser.feed("data: {}")
        val frame = parser.feed("")!!
        assertEquals("message_start", frame.event)
        assertEquals("42", frame.id)
        assertEquals(1500L, frame.retryMs)
    }

    @Test
    fun commentsDoNotProduceFrames() {
        val parser = SseLineParser()
        assertNull(parser.feed(": ping"))
        assertNull(parser.feed(""))
    }

    @Test
    fun crlfAndBomAreTolerated() {
        val parser = SseLineParser()
        parser.feed("\uFEFFdata: ok\r")
        assertEquals("ok", parser.feed("\r")?.data)
    }

    @Test
    fun onlyOneSpaceAfterColonIsRemoved() {
        val parser = SseLineParser()
        parser.feed("data:  two")
        assertEquals(" two", parser.feed("")?.data)
    }

    @Test
    fun oversizedFrameThrows() {
        val parser = SseLineParser(maxDataBytes = 8)
        var thrown = false
        try {
            parser.feed("data: 0123456789")
        } catch (e: SseFrameOverflowException) {
            thrown = true
        }
        assertTrue(thrown)
    }
}
