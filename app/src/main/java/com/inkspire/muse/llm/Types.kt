package com.inkspire.muse.llm

/**
 * LLM 协议层的全部数据模型。
 *
 * 设计口径（proposal-llm §0）：
 * - 上层只认 `LlmRequest -> LlmResult / StreamEvent`，协议差异全部收敛在 [LlmAdapter]；
 * - 本文件零 Android 依赖，可被 JVM 单测直接使用；
 * - 任何结构都不包含 apiKey 字段，避免 `toString()` 把密钥打进日志与崩溃堆栈。
 */

/** 消息角色。OpenAI / Anthropic / Gemini 的映射差异在各自 adapter 内消化。 */
enum class LlmRole { SYSTEM, USER, ASSISTANT }

/** 一条对话消息。 */
data class LlmMessage(val role: LlmRole, val content: String)

/**
 * 一次请求。
 *
 * @param messages 已经拼好的消息列表（system 已在其中）
 * @param temperature 采样温度，adapter 内按协议 clamp：Anthropic 0~1，OpenAI/Gemini 0~2
 * @param maxTokens 输出上限
 * @param stream 是否流式；adapter 会同时决定 URL（Gemini）和 body（OpenAI/Anthropic）
 * @param jsonSchemaHint 给模型的 JSON schema 文本（仅提示词用途，不保证服务商约束）
 * @param thinking 思考参数；默认空 plan 表示「不干预」，请求体里不会多出任何字段（与 1.4.0 一致）
 */
data class LlmRequest(
    val messages: List<LlmMessage>,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 1024,
    val stream: Boolean = true,
    val jsonSchemaHint: String? = null,
    val thinking: ThinkingPlan = ThinkingPlan(),
)

/**
 * 流式事件。
 *
 * [Delta] 携带的是**全文快照**而不是增量：每条都是上一条的超集，UI 取最新值即可，
 * 中间帧被覆盖不会丢字，也不会出现「增量拼接错位」。
 */
sealed class StreamEvent {
    data class Delta(val text: String) : StreamEvent()
    data object Done : StreamEvent()
    data class Failure(val error: LlmError) : StreamEvent()
}

/** 错误分类。见 proposal-llm §3 的判定表。 */
enum class LlmErrorKind {
    NO_KEY,
    BAD_KEY,
    FORBIDDEN,
    NOT_FOUND,
    MODEL_NOT_FOUND,
    RATE_LIMITED,
    SERVER_ERROR,
    TIMEOUT,
    OFFLINE,
    TLS,
    TRUNCATED,
    BLOCKED,
    NON_JSON,
    EMPTY,
    CANCELLED,
    UNKNOWN,
}

/** 给 UI 的恢复动作：决定按钮显示「去设置 / 重试 / 换模型 / 开网络」。 */
enum class RecoveryAction {
    EDIT_PROVIDER,
    RETRY,
    RETRY_NON_STREAM,
    CHANGE_MODEL,
    OPEN_NETWORK,
    RAISE_MAX_TOKENS,
    CONTINUE_FROM_TRUNCATION,
    REWRITE_INPUT,
    NOTHING,
}

/**
 * 一次 LLM 调用的失败描述。
 *
 * 继承 [Exception] 是为了能塞进 `Result.failure(...)`（INTERFACES §2 约定所有方法不抛异常、
 * 失败返回 `Result.failure`），`message` 即 [userMessage]，可以直接展示给用户。
 * [rawExcerpt] 已经过 [Redactor]，只放「详情」折叠区，绝不进日志。
 */
data class LlmError(
    val kind: LlmErrorKind,
    val httpCode: Int? = null,
    val providerId: String = "",
    val userMessage: String,
    val action: RecoveryAction = RecoveryAction.NOTHING,
    val retryAfterMs: Long? = null,
    val rawExcerpt: String? = null,
) : Exception(userMessage)

/** [LlmClient.chat] 的返回：要么全文（可能被截断），要么一个可展示的错误。 */
sealed class LlmResult {
    /**
     * @param text 已收到的全文
     * @param partial 是否因为 maxTokens / 空闲超时而只拿到一部分（UI 给「继续」而不是清空）
     */
    data class Success(val text: String, val partial: Boolean = false) : LlmResult()

    data class Failure(val error: LlmError) : LlmResult()

    val isSuccess: Boolean get() = this is Success

    val textOrEmpty: String
        get() = when (this) {
            is Success -> text
            is Failure -> ""
        }
}
