package com.inkspire.muse.llm

import com.inkspire.muse.data.Protocol
import com.inkspire.muse.data.Provider

/**
 * 协议 adapter 对「一帧数据」的处理结果。
 *
 * 注意：SSE 的行解析（`data:` / `event:` / 空行）由 [SseLineParser] 完成，
 * adapter 只接管已经拼好的 data 负载，保持纯函数、好测试。
 */
sealed class FrameAction {
    /** 增量文本（正文片段）。 */
    data class Text(val text: String) : FrameAction()

    /** 流结束，带服务端 stop reason（`stop` / `length` / `max_tokens` / `SAFETY` …）。 */
    data class Finish(val stopReason: String? = null) : FrameAction()

    /** 服务端在流里报错（Anthropic `event: error`、OpenAI `{"error":...}`）。 */
    data class Error(val message: String) : FrameAction()

    /** 不需要处理的帧（心跳、role 首包、usage、content_block_start/stop …）。 */
    object Ignore : FrameAction()
}

/**
 * 三家协议的统一接口。加一个供应商 = 实现本接口 + 一条预设（proposal-llm §0）。
 */
interface LlmAdapter {

    /** 最终请求 URL（可复用 [UrlResolver]）。 */
    fun buildUrl(p: Provider, stream: Boolean): String

    /** 完整请求头（已含鉴权、Content-Type、Accept、用户自定义覆盖）。 */
    fun buildHeaders(p: Provider, key: String): Map<String, String>

    /** 请求体 JSON 字符串。 */
    fun buildBody(p: Provider, req: LlmRequest): String

    /** 处理一条 SSE data 负载。 */
    fun parseLine(payload: String): FrameAction

    /** 非 SSE 整包回退时取正文。 */
    fun parseWhole(body: String): String

    /** 从错误响应体里取服务端 `error.message`（取不到回退整段）。 */
    fun parseErrorBody(body: String): String
}

/** 协议 → adapter 的工厂 + 各 adapter 共用的请求头拼装。 */
object Adapters {

    fun of(protocol: Protocol): LlmAdapter = when (protocol) {
        Protocol.OPENAI -> OpenAiCompat
        Protocol.ANTHROPIC -> Anthropic
        Protocol.GEMINI -> Gemini
    }

    /** 三家共用的基础头：JSON + SSE + 关闭透明 gzip（流式解码更可控）。 */
    fun baseHeaders(): MutableMap<String, String> = linkedMapOf(
        "Content-Type" to "application/json",
        "Accept" to "text/event-stream",
        "Accept-Encoding" to "identity",
    )

    /**
     * 解析用户自定义头。格式：一行一个 `Key: Value`，空行与 `#` 注释忽略。
     * 解析不出来的行也忽略，绝不抛异常（用户手填的东西不可信）。
     */
    fun parseCustomHeaders(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (line in raw.split('\n', '\r')) {
            val text = line.trim()
            if (text.isEmpty() || text.startsWith("#")) continue
            val idx = text.indexOf(':')
            if (idx <= 0) continue
            val k = text.substring(0, idx).trim()
            val v = text.substring(idx + 1).trim()
            if (k.isNotEmpty()) out[k] = v
        }
        return out
    }

    /** 用户头最后写入，可覆盖任何默认项。 */
    fun applyCustom(base: MutableMap<String, String>, p: Provider): Map<String, String> {
        base.putAll(parseCustomHeaders(p.headers))
        return base
    }

    /** 温度按协议 clamp：Anthropic 0~1，OpenAI/Gemini 0~2。 */
    fun clampTemperature(protocol: Protocol, t: Float): Double {
        val safe = if (t.isNaN() || t.isInfinite()) 0.7f else t
        return when (protocol) {
            Protocol.ANTHROPIC -> safe.coerceIn(0f, 1f).toDouble()
            else -> safe.coerceIn(0f, 2f).toDouble()
        }
    }

    fun clampMaxTokens(raw: Int): Int = if (raw <= 0) 1024 else raw.coerceIn(1, 128_000)
}
