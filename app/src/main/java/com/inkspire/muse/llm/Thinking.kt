package com.inkspire.muse.llm

import com.inkspire.muse.data.Protocol

/**
 * 一次请求要发给服务端的「思考」参数（契约 §3.2）。
 *
 * 四个字段对应四套协议方言：OpenAI 的 `reasoning_effort`、Anthropic 的
 * `thinking.budget_tokens`、Gemini 2.5 的 `thinkingBudget`、Gemini 3.x 的 `thinkingLevel`。
 * **全空 = 本次不干预模型**：adapter 里只在非空时才 put 字段，所以「自动」档的请求体
 * 与 1.4.0 保持字节级一致（不会因为多一个 null 而被服务端判成未知参数）。
 */
data class ThinkingPlan(
    val openAiEffort: String? = null,
    val anthropicBudget: Int? = null,
    val geminiBudget: Int? = null,
    val geminiLevel: String? = null,
) {
    /**
     * 判空只看 null：Gemini 快速档是 `thinkingBudget = 0`（显式关闭思考），
     * 0 是一个**有效取值**而不是「没设置」，用 `?:` 或真假值判断都会错。
     */
    val isEmpty: Boolean
        get() = openAiEffort == null && anthropicBudget == null &&
            geminiBudget == null && geminiLevel == null
}

/**
 * 思考等级 → 各协议实际字段的映射表。
 *
 * 纯 Kotlin（不 import org.json / Android），可被 JVM 单测直接覆盖。
 *
 * 三条硬规则：
 * 1. [AUTO] **永远**返回空 plan —— 1.4.0 的线上行为零变化，是本功能的安全底线；
 * 2. 模型名匹配不到白名单一律返回空 plan —— 宁可不发，也不要给非推理模型塞
 *    `reasoning_effort`（会直接 400）；
 * 3. 同一档位在不同厂商的合法取值不同（GLM/Kimi 不认 medium、Qwen 不认 high），
 *    所以 effort 按模型家族分别给，不能一张表套所有。
 */
object Thinking {

    const val AUTO = 0
    const val FAST = 1
    const val NORMAL = 2
    const val DEEP = 3

    /** 设置页四个 chip 的文案，下标即等级值。 */
    val labels: List<String> = listOf("自动", "快速", "标准", "深度")

    /** 设置页副标题，只用于「思考深度」这一行的说明。 */
    val descriptions: List<String> = listOf(
        "不干预模型，交给它自己判断",
        "先想一步再回答，最快最省",
        "思考与速度的平衡（推荐）",
        "最长思考预算，复杂任务更稳",
    )

    /**
     * 认 `reasoning_effort` 的 OpenAI 系模型。
     *
     * 相对契约表的三处修正（research15 2026-12 核实 + audit15b）：
     * - `kimi-k2` → `kimi-k3`：K2 只认 `thinking.type`，发 reasoning_effort 会 400；
     * - 补 `gpt-6`；
     * - `deepseek` 收窄成只放推理型号：`deepseek-chat` 这类非推理模型发 reasoning_effort
     *   每次都会先吃 400 再自愈，等于白烧一次请求。
     */
    private val OPENAI_SUPPORT = Regex(
        "^o[1-9]|gpt-5|gpt-6|reasoner|deepseek-reasoner|deepseek-r1|deepseek-v3.*think" +
            "|qwen3|glm-5|kimi-k3|grok-[3-9]",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Anthropic 只有 4.6 及更早认 `thinking.type = enabled`；4.7/4.8+ 传了必 400
     * （它们要 `thinking.type = adaptive` + `output_config.effort`，那是另一套结构）。
     * 这里只放行明确是旧版的：`claude-3-7`、`claude-sonnet-4`/`claude-opus-4` 且
     * 不带 -7/-8/-9 后缀。命不中就不发（宁可不思考，也不要每次先 400 再自愈）。
     */
    private val ANTHROPIC_SUPPORT = Regex(
        "claude-3[-.]7|claude-(?:sonnet|opus)-4(?![.-][7-9])",
        RegexOption.IGNORE_CASE,
    )

    private val GEMINI_3 = Regex("gemini-3", RegexOption.IGNORE_CASE)
    private val GEMINI_25 = Regex("gemini-2\\.5", RegexOption.IGNORE_CASE)

    /** Gemini 3.0 Pro：只认 low/high（medium 会 400）。带小版本号的 3.x 不在此列。 */
    private val GEMINI_3_PRO = Regex("gemini-3(?:\\.0)?-pro", RegexOption.IGNORE_CASE)

    /**
     * 很多中转站/网关给模型名加了厂商前缀（`openai/o3-mini`、`models/gemini-2.5-pro`），
     * 带 `^` 锚点的那条正则在前缀存在时会失配，所以整串和「最后一段」各试一次。
     */
    private fun matches(raw: String, re: Regex): Boolean {
        val model = raw.trim()
        if (model.isEmpty()) return false
        return re.containsMatchIn(model) || re.containsMatchIn(model.substringAfterLast('/'))
    }

    /**
     * 按等级 + 协议 + 模型算出这次请求真正要发的思考参数。
     *
     * @return 空 plan 表示「这个模型不支持 / 用户选了自动」→ 请求体里不出现思考字段
     */
    fun plan(level: Int, protocol: Protocol, model: String): ThinkingPlan {
        // 自动档与非法值（越界、老版本残留）都当「不干预」处理，绝不让脏数据打 400
        if (level != FAST && level != NORMAL && level != DEEP) return ThinkingPlan()
        val budget = when (level) {
            FAST -> 1024
            NORMAL -> 4096
            else -> 12288
        }
        return when (protocol) {
            Protocol.OPENAI ->
                if (matches(model, OPENAI_SUPPORT)) ThinkingPlan(openAiEffort = openAiEffort(level, model))
                else ThinkingPlan()

            Protocol.ANTHROPIC ->
                if (matches(model, ANTHROPIC_SUPPORT)) ThinkingPlan(anthropicBudget = budget)
                else ThinkingPlan()

            Protocol.GEMINI -> when {
                matches(model, GEMINI_3) -> ThinkingPlan(geminiLevel = geminiLevel(level, model))
                matches(model, GEMINI_25) -> ThinkingPlan(geminiBudget = geminiBudget(level, model))
                else -> ThinkingPlan()
            }
        }
    }

    /** [level] 这个模型是否真的会发思考参数（设置页可以用来标注「当前模型不支持」）。 */
    fun supported(level: Int, protocol: Protocol, model: String): Boolean =
        !plan(level, protocol, model).isEmpty

    /**
     * OpenAI 系取值。默认 low/medium/high；各厂商合法域不同，越界会 400：
     * - `gpt-5-pro` / `gpt-6-pro`：只认 high；
     * - `glm-5` / `kimi-k3`：只认 low/high/max（没有 medium）；
     * - `qwen3`：low/medium/xhigh（没有 high）；
     * - `deepseek`：low/high/max，标准与深度都按 high（它没有更细的中档）。
     */
    private fun openAiEffort(level: Int, model: String): String {
        val m = model.lowercase()
        return when {
            m.contains("gpt-5-pro") || m.contains("gpt-6-pro") -> "high"
            m.contains("glm-5") || m.contains("kimi-k3") -> when (level) {
                FAST -> "low"
                NORMAL -> "high"
                else -> "max"
            }
            m.contains("qwen3") -> when (level) {
                FAST -> "low"
                NORMAL -> "medium"
                else -> "xhigh"
            }
            m.contains("deepseek") -> if (level == FAST) "low" else "high"
            else -> when (level) {
                FAST -> "low"
                NORMAL -> "medium"
                else -> "high"
            }
        }
    }

    /** Gemini 3.x：low/medium/high；3.0 Pro 不认 medium，标准档抬到 high。 */
    private fun geminiLevel(level: Int, model: String): String = when (level) {
        FAST -> "low"
        NORMAL -> if (matches(model, GEMINI_3_PRO)) "high" else "medium"
        else -> "high"
    }

    /**
     * Gemini 2.5 的预算：flash 快速档传 0（显式关闭思考，合法），pro 传 0 会 400，
     * 所以 2.5-pro 快速档退成最小合法预算 1024 —— 契约 §3.3 特意点名的坑。
     */
    private fun geminiBudget(level: Int, model: String): Int = when (level) {
        FAST -> if (model.contains("pro", true)) 1024 else 0
        NORMAL -> 4096
        else -> 12288
    }
}
