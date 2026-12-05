package com.inkspire.muse

import com.inkspire.muse.data.Protocol
import com.inkspire.muse.llm.Thinking
import com.inkspire.muse.llm.ThinkingPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 思考等级映射的单测（纯 JVM）。
 *
 * 覆盖三类容易回归的点：
 * 1. 「自动」档必须永远是空 plan —— 否则 1.4.0 的请求体被改，老模型开始 400；
 * 2. 各家模型的合法取值不同（GLM 没有 medium、Qwen 没有 high…），发错就是 400；
 * 3. 不支持思考的模型宁可空 plan，也不能瞎发。
 */
class ThinkingTest {

    private fun openAi(level: Int, model: String): ThinkingPlan =
        Thinking.plan(level, Protocol.OPENAI, model)

    private fun anthropic(level: Int, model: String): ThinkingPlan =
        Thinking.plan(level, Protocol.ANTHROPIC, model)

    private fun gemini(level: Int, model: String): ThinkingPlan =
        Thinking.plan(level, Protocol.GEMINI, model)

    // ---------------------------------------------------------- 自动档 / 常量

    @Test
    fun autoIsAlwaysEmpty() {
        val models = listOf(
            "o3-mini", "gpt-5", "glm-5", "deepseek-chat", "qwen3-32b", "kimi-k3",
            "claude-3-7-sonnet-latest", "gemini-2.5-pro", "gemini-3-pro-preview", "gpt-4o",
        )
        for (protocol in Protocol.entries) {
            for (model in models) {
                assertTrue("${protocol}/${model} 自动档必须空 plan", Thinking.plan(Thinking.AUTO, protocol, model).isEmpty)
            }
        }
    }

    @Test
    fun invalidLevelIsTreatedAsAuto() {
        assertTrue(openAi(-1, "o3-mini").isEmpty)
        assertTrue(openAi(9, "gpt-5").isEmpty)
    }

    @Test
    fun labelsAndDescriptionsCoverFourLevels() {
        assertEquals(listOf("自动", "快速", "标准", "深度"), Thinking.labels)
        assertEquals(4, Thinking.descriptions.size)
    }

    @Test
    fun isEmptyOnlyTreatsNullAsUnset() {
        assertTrue(ThinkingPlan().isEmpty)
        // Gemini 快速档是 thinkingBudget = 0（显式关闭思考），是个有效值，不能算「没设置」
        assertFalse(ThinkingPlan(geminiBudget = 0).isEmpty)
        assertFalse(ThinkingPlan(openAiEffort = "low").isEmpty)
    }

    // ---------------------------------------------------------- OpenAI 系

    @Test
    fun defaultReasoningModelUsesLowMediumHigh() {
        assertEquals("low", openAi(Thinking.FAST, "o3-mini").openAiEffort)
        assertEquals("medium", openAi(Thinking.NORMAL, "o3-mini").openAiEffort)
        assertEquals("high", openAi(Thinking.DEEP, "o3-mini").openAiEffort)
        assertEquals("medium", openAi(Thinking.NORMAL, "gpt-5").openAiEffort)
        assertEquals("high", openAi(Thinking.DEEP, "gpt-5-mini").openAiEffort)
    }

    @Test
    fun gptProIsForcedToHigh() {
        // 这两个模型只认 high，发 low/medium 会 400
        assertEquals("high", openAi(Thinking.FAST, "gpt-5-pro").openAiEffort)
        assertEquals("high", openAi(Thinking.NORMAL, "gpt-5-pro").openAiEffort)
        assertEquals("high", openAi(Thinking.FAST, "gpt-6-pro").openAiEffort)
    }

    @Test
    fun glmAndKimiUseLowHighMax() {
        // GLM/Kimi 不认 medium
        assertEquals("low", openAi(Thinking.FAST, "glm-5").openAiEffort)
        assertEquals("high", openAi(Thinking.NORMAL, "glm-5").openAiEffort)
        assertEquals("max", openAi(Thinking.DEEP, "glm-5").openAiEffort)
        assertEquals("high", openAi(Thinking.NORMAL, "kimi-k3").openAiEffort)
        assertEquals("max", openAi(Thinking.DEEP, "kimi-k3").openAiEffort)
    }

    @Test
    fun qwenDeepUsesXhigh() {
        // Qwen 只认 low/medium/xhigh，不认 high
        assertEquals("low", openAi(Thinking.FAST, "qwen3-32b").openAiEffort)
        assertEquals("medium", openAi(Thinking.NORMAL, "qwen3-32b").openAiEffort)
        assertEquals("xhigh", openAi(Thinking.DEEP, "qwen3-32b").openAiEffort)
    }

    @Test
    fun deepseekOnlyReasoningVariantsGetEffort() {
        assertEquals("low", openAi(Thinking.FAST, "deepseek-reasoner").openAiEffort)
        assertEquals("high", openAi(Thinking.NORMAL, "deepseek-reasoner").openAiEffort)
        assertEquals("high", openAi(Thinking.DEEP, "deepseek-v3.1-think").openAiEffort)
        // 非推理的 deepseek-chat 放行会每次先吃 400 再自愈，等于白烧一次请求
        assertTrue(openAi(Thinking.NORMAL, "deepseek-chat").isEmpty)
    }

    @Test
    fun nonReasoningOpenAiModelsGetNoPlan() {
        listOf("gpt-4o", "gpt-4o-mini", "llama-3.3-70b", "claude-3-5-sonnet-latest", "deepseek-chat").forEach {
            assertTrue("$it 不该发 reasoning_effort", openAi(Thinking.NORMAL, it).isEmpty)
        }
    }

    @Test
    fun vendorPrefixedModelNameStillMatches() {
        // 中转站常写成 openai/o3-mini，`^` 锚点会失配
        assertEquals("medium", openAi(Thinking.NORMAL, "openai/o3-mini").openAiEffort)
    }

    // ---------------------------------------------------------- Anthropic

    @Test
    fun anthropicOldModelsGetBudget() {
        assertEquals(1024, anthropic(Thinking.FAST, "claude-3-7-sonnet-latest").anthropicBudget)
        assertEquals(4096, anthropic(Thinking.NORMAL, "claude-sonnet-4-20250514").anthropicBudget)
        assertEquals(12288, anthropic(Thinking.DEEP, "claude-opus-4-1").anthropicBudget)
    }

    @Test
    fun anthropic47AndNewerGetNoThinking() {
        // 4.7/4.8+ 拒 `thinking.type=enabled`，传了必 400 —— 宁可不发
        listOf("claude-opus-4-7", "claude-sonnet-4-8", "claude-sonnet-4-7-20260101").forEach {
            assertTrue("$it 不该发 thinking.type=enabled", anthropic(Thinking.NORMAL, it).isEmpty)
        }
    }

    @Test
    fun anthropicUnsupportedModelsGetNoThinking() {
        listOf("claude-3-5-sonnet-latest", "claude-3-haiku-20240307", "claude-haiku-4-5").forEach {
            assertTrue("$it 不在白名单", anthropic(Thinking.NORMAL, it).isEmpty)
        }
    }

    // ---------------------------------------------------------- Gemini

    @Test
    fun gemini25FlashFastDisablesThinking() {
        val plan = gemini(Thinking.FAST, "gemini-2.5-flash")
        assertEquals(0, plan.geminiBudget)
        assertFalse(plan.isEmpty) // 0 是「显式关闭」，字段必须发出去
        assertEquals(4096, gemini(Thinking.NORMAL, "gemini-2.5-flash").geminiBudget)
        assertEquals(12288, gemini(Thinking.DEEP, "gemini-2.5-flash").geminiBudget)
    }

    @Test
    fun gemini25ProFastUsesMinimumBudget() {
        // pro 传 thinkingBudget=0 会 400，快速档退成最小合法值 1024
        assertEquals(1024, gemini(Thinking.FAST, "gemini-2.5-pro").geminiBudget)
        assertEquals(4096, gemini(Thinking.NORMAL, "gemini-2.5-pro").geminiBudget)
    }

    @Test
    fun gemini3UsesThinkingLevel() {
        assertEquals("low", gemini(Thinking.FAST, "gemini-3-flash").geminiLevel)
        assertEquals("medium", gemini(Thinking.NORMAL, "gemini-3-flash").geminiLevel)
        assertEquals("high", gemini(Thinking.DEEP, "gemini-3-flash").geminiLevel)
        assertNull(gemini(Thinking.NORMAL, "gemini-3-flash").geminiBudget)
    }

    @Test
    fun gemini30ProSkipsMedium() {
        // 3.0 Pro 只认 low/high，medium 会 400
        assertEquals("high", gemini(Thinking.NORMAL, "gemini-3-pro-preview").geminiLevel)
        assertEquals("low", gemini(Thinking.FAST, "gemini-3-pro-preview").geminiLevel)
        // 3.x 其它型号（带小版本号）仍然认 medium
        assertEquals("medium", gemini(Thinking.NORMAL, "gemini-3.5-flash").geminiLevel)
    }

    @Test
    fun geminiNonThinkingModelsGetNoPlan() {
        listOf("gemini-1.5-flash", "gemini-2.0-flash").forEach {
            assertTrue("$it 不支持思考参数", gemini(Thinking.NORMAL, it).isEmpty)
        }
    }

    // ---------------------------------------------------------- 交叉 / 辅助

    @Test
    fun protocolMismatchNeverSendsForeignField() {
        // 选了 OpenAI 协议但模型是 Gemini：不能把 geminiLevel 塞进 OpenAI 请求体
        assertTrue(openAi(Thinking.NORMAL, "gemini-2.5-pro").isEmpty)
        assertTrue(anthropic(Thinking.NORMAL, "gpt-5").isEmpty)
        assertTrue(gemini(Thinking.NORMAL, "o3-mini").isEmpty)
    }

    @Test
    fun planOnlyFillsItsOwnProtocolField() {
        val openAiPlan = openAi(Thinking.NORMAL, "o3-mini")
        assertNull(openAiPlan.anthropicBudget)
        assertNull(openAiPlan.geminiBudget)
        assertNull(openAiPlan.geminiLevel)

        val anthropicPlan = anthropic(Thinking.NORMAL, "claude-sonnet-4-20250514")
        assertNull(anthropicPlan.openAiEffort)
        assertNull(anthropicPlan.geminiBudget)

        val geminiPlan = gemini(Thinking.NORMAL, "gemini-2.5-flash")
        assertNull(geminiPlan.openAiEffort)
        assertNull(geminiPlan.anthropicBudget)
    }

    @Test
    fun supportedMatchesPlanEmptiness() {
        assertTrue(Thinking.supported(Thinking.NORMAL, Protocol.OPENAI, "gpt-5"))
        assertFalse(Thinking.supported(Thinking.NORMAL, Protocol.OPENAI, "gpt-4o"))
        assertFalse(Thinking.supported(Thinking.AUTO, Protocol.OPENAI, "gpt-5"))
    }
}
