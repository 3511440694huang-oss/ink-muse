package com.inkspire.muse.llm.prompts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptTextsTest {

    @Test
    fun shortTextIsNotClipped() {
        val raw = "a".repeat(1200)
        assertEquals(raw, PromptBuilder.clip(raw, PromptBudget.SUGGEST))
    }

    @Test
    fun clipKeepsHeadAndTailWithinBudget() {
        val raw = "a".repeat(4001)
        val out = PromptBuilder.clip(raw, PromptBudget.POLISH)
        // 4000 预算：首 2400 + 末 1600，省略标记不计入
        assertTrue(out.startsWith("a".repeat(2400)))
        assertTrue(out.endsWith("a".repeat(1600)))
        assertTrue(out.contains("省略 1 字"))
        assertEquals(4000 + "\n…（省略 1 字）…\n".length, out.length)
    }

    @Test
    fun eachTaskHasItsOwnBudget() {
        assertEquals(1200, PromptBudget.SUGGEST)
        assertEquals(4000, PromptBudget.POLISH)
        assertEquals(6000, PromptBudget.SUMMARIZE)
        assertEquals(6000, PromptBudget.EXTRACT_TODOS)
        assertEquals(8000, PromptBudget.ASK)
        assertEquals(4000, PromptBudget.CONTINUE)
    }

    @Test
    fun longNoteTasksGetMoreOutputTokens() {
        assertEquals(1600, PromptTexts.maxTokensOf(AiTask.POLISH))
        assertEquals(2048, PromptTexts.maxTokensOf(AiTask.ASK))
        assertEquals(1200, PromptTexts.maxTokensOf(AiTask.SUMMARIZE))
        assertEquals(1000, PromptTexts.maxTokensOf(AiTask.EXTRACT_TODOS))
        assertEquals(600, PromptTexts.maxTokensOf(AiTask.CONTINUE))
    }

    @Test
    fun buildSendsClippedBodyWithinTaskBudget() {
        val text = "字".repeat(9000)
        val req = PromptBuilder.build(AiTask.ASK, text = text)
        val user = req.messages.last().content
        assertTrue(user.contains("省略 "))
        // 正文被裁到 8000（首 4800 + 末 3200），不会把 9000 字整段塞进请求
        assertTrue(user.length < 9000)
    }
}
