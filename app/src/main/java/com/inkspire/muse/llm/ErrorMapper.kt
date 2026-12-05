package com.inkspire.muse.llm

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Locale
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * HTTP / 异常 → [LlmError] 的纯函数映射（proposal-llm §3 全表）。
 *
 * 纯 Kotlin：body 只用字符串匹配，不 import `org.json`（单测里 org.json 是 Stub）。
 * 文案口径：除状态码外不出现技术词；[LlmError.rawExcerpt] 一律先过 [Redactor]。
 */
object ErrorMapper {

    /** 429 未给 Retry-After 时的默认退避：5 秒。 */
    private const val DEFAULT_RETRY_AFTER_MS = 5_000L

    private val MODEL_JSON = Regex("""(?i)"(?:model|model_name)"\s*:\s*"([^"]+)"""")

    /** 服务端 `{"error":{"message":"..."}}` 里的一句话原因。 */
    private val MESSAGE_JSON = Regex("(?i)\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.){1,300})\"")

    /** 主映射入口。httpCode <= 0 表示没拿到响应（连接异常），此时看 [previous]。 */
    fun map(
        httpCode: Int,
        body: String,
        contentType: String?,
        retryAfter: String?,
        previous: Throwable? = null,
    ): LlmError {
        // 没拿到响应：超时 / 断网 / 证书，全部看异常
        if (httpCode <= 0) {
            return if (previous != null) fromThrowable(previous) else unknown(Redactor.excerpt(body))
        }

        val lower = body.lowercase()
        val excerpt = Redactor.excerpt(body)

        // 200 但返回网页 → baseUrl 指错 / 需要登录
        if (httpCode in 200..299) {
            if (looksLikeHtml(body, contentType)) return nonJson(body)
            return unknown(excerpt)
        }

        // 429 / 配额耗尽（Gemini 会回 400 + RESOURCE_EXHAUSTED）
        if (httpCode == 429 || lower.contains("resource_exhausted") || lower.contains("rate limit") || lower.contains("too many requests")) {
            val waitMs = parseRetryAfterMs(retryAfter) ?: DEFAULT_RETRY_AFTER_MS
            val sec = ((waitMs + 999) / 1000).toInt().coerceAtLeast(1)
            return LlmError(
                kind = LlmErrorKind.RATE_LIMITED,
                httpCode = httpCode,
                userMessage = "请求太频繁，$sec 秒后自动重试。",
                action = RecoveryAction.RETRY,
                retryAfterMs = waitMs,
                rawExcerpt = excerpt,
            )
        }

        // Key 无效 / 无权限
        if (httpCode == 401) {
            return LlmError(
                LlmErrorKind.BAD_KEY, httpCode, "",
                "API Key 无效或已过期（401），去设置里重新填一下。",
                RecoveryAction.EDIT_PROVIDER, rawExcerpt = excerpt,
            )
        }
        if (httpCode == 403) {
            return LlmError(
                LlmErrorKind.FORBIDDEN, httpCode, "",
                "这个 Key 没权限用该模型（403），换一个模型或换 Key。",
                RecoveryAction.CHANGE_MODEL, rawExcerpt = excerpt,
            )
        }
        if (lower.contains("api key not valid") || lower.contains("invalid api key") || lower.contains("api_key_invalid")) {
            return LlmError(
                LlmErrorKind.BAD_KEY, httpCode, "",
                "API Key 无效或已过期，去设置里重新填一下。",
                RecoveryAction.EDIT_PROVIDER, rawExcerpt = excerpt,
            )
        }

        // 404：区分「模型不存在」与「路径不对」
        if (httpCode == 404) {
            val model = findModel(body)
            if (model != null || lower.contains("model")) {
                val name = model ?: "这个模型"
                return LlmError(
                    LlmErrorKind.MODEL_NOT_FOUND, httpCode, "",
                    "模型「$name」不存在，检查一下模型名。",
                    RecoveryAction.CHANGE_MODEL, rawExcerpt = excerpt,
                )
            }
            return LlmError(
                LlmErrorKind.NOT_FOUND, httpCode, "",
                "接口地址不对，或者这个模型不存在。",
                RecoveryAction.EDIT_PROVIDER, rawExcerpt = excerpt,
            )
        }

        // 上下文 / 输出被 maxTokens 卡住（各家都回 400）
        if (lower.contains("max_tokens") || lower.contains("max_output_tokens") ||
            lower.contains("maximum context length") || lower.contains("context_length_exceeded") ||
            lower.contains("too many tokens")
        ) {
            return LlmError(
                LlmErrorKind.TRUNCATED, httpCode, "",
                "这次内容太长了，超过了模型一次能处理的上限。",
                RecoveryAction.RAISE_MAX_TOKENS, rawExcerpt = excerpt,
            )
        }

        if (httpCode == 400 || httpCode == 422) {
            // 400 的原因往往很具体（缺 header、模型不支持某参数），把服务端原话带出来
            val serverMessage = findMessage(body)
            val text = if (serverMessage != null) {
                "请求被服务端拒绝（$httpCode）：${Redactor.excerpt(serverMessage, 120)}"
            } else {
                "请求参数有问题（$httpCode），检查一下模型名或温度设置。"
            }
            return LlmError(
                LlmErrorKind.UNKNOWN, httpCode, "",
                text,
                RecoveryAction.EDIT_PROVIDER, rawExcerpt = excerpt,
            )
        }

        // 5xx / 529（Anthropic 过载）
        if (httpCode >= 500) {
            return LlmError(
                LlmErrorKind.SERVER_ERROR, httpCode, "",
                "对方服务暂时不可用（$httpCode），跟你的设置无关。",
                RecoveryAction.RETRY,
                retryAfterMs = parseRetryAfterMs(retryAfter),
                rawExcerpt = excerpt,
            )
        }

        return LlmError(
            LlmErrorKind.UNKNOWN, httpCode, "",
            "AI 服务返回了意外结果（$httpCode），稍后再试。",
            RecoveryAction.RETRY, rawExcerpt = excerpt,
        )
    }

    // ------------------------------------------------------------ 便捷构造

    fun noKey(): LlmError = LlmError(
        LlmErrorKind.NO_KEY, null, "",
        "还没有配置模型，AI 先关着，笔记照常能写。",
        RecoveryAction.EDIT_PROVIDER,
    )

    fun empty(): LlmError = LlmError(
        LlmErrorKind.EMPTY, null, "",
        "模型这次什么都没说，再试一次。",
        RecoveryAction.RETRY,
    )

    fun cancelled(): LlmError = LlmError(
        LlmErrorKind.CANCELLED, null, "",
        "已取消。",
        RecoveryAction.NOTHING,
    )

    fun truncated(): LlmError = LlmError(
        LlmErrorKind.TRUNCATED, null, "",
        "结果被 maxTokens 上限截断了，可以点「继续」往下写。",
        RecoveryAction.CONTINUE_FROM_TRUNCATION,
    )

    fun blocked(reason: String? = null): LlmError = LlmError(
        LlmErrorKind.BLOCKED, null, "",
        "模型拒绝处理这段内容（触发内容安全策略）。",
        RecoveryAction.REWRITE_INPUT,
        rawExcerpt = reason?.let { Redactor.excerpt(it) },
    )

    /** 200 但拿到 HTML / 非 JSON。 */
    fun nonJson(body: String): LlmError = LlmError(
        LlmErrorKind.NON_JSON, null, "",
        "返回的是网页不是 API 数据，可能 baseUrl 指错或要登录。",
        RecoveryAction.EDIT_PROVIDER,
        rawExcerpt = Redactor.excerpt(body),
    )

    /** 服务端在流里塞的错误帧（Anthropic `event: error`）。 */
    fun streamError(message: String, httpCode: Int? = null): LlmError {
        val lower = message.lowercase()
        if (lower.contains("safety") || lower.contains("block") || lower.contains("refus")) {
            return blocked(message)
        }
        val clean = Redactor.excerpt(message)
        return LlmError(
            LlmErrorKind.SERVER_ERROR, httpCode, "",
            "模型那头报错了，稍后再试。",
            RecoveryAction.RETRY,
            rawExcerpt = clean,
        )
    }

    /** 任意异常 → LlmError（超时 / 断网 / 证书 / 其它）。 */
    fun fromThrowable(t: Throwable): LlmError = when (t) {
        is SocketTimeoutException -> LlmError(
            LlmErrorKind.TIMEOUT, null, "",
            "等太久没等到回应，可能是网络慢或者模型排队。",
            RecoveryAction.RETRY_NON_STREAM,
        )
        is HttpTransport.RedirectBlockedException -> LlmError(
            LlmErrorKind.UNKNOWN, null, "",
            "接口地址发生了不安全的明文跳转，已中止。检查一下 Base URL。",
            RecoveryAction.EDIT_PROVIDER,
        )
        is SSLHandshakeException, is SSLPeerUnverifiedException -> tls()
        is UnknownHostException, is ConnectException, is NoRouteToHostException -> offline()
        is SSLException -> tls()
        is IOException -> offline()
        else -> unknown(null)
    }

    // ------------------------------------------------------------ 内部工具

    fun looksLikeHtml(body: String, contentType: String?): Boolean {
        if (contentType != null && contentType.contains("text/html", ignoreCase = true)) return true
        val head = body.trimStart()
        if (head.isEmpty()) return false
        if (!head.startsWith("<")) return false
        val lower = head.lowercase()
        return lower.startsWith("<!doctype") || lower.startsWith("<html") ||
            lower.contains("<head") || lower.contains("<body") || lower.contains("<title")
    }

    /** 解析 Retry-After：秒数或 HTTP-date；解析不出来返回 null。 */
    fun parseRetryAfterMs(header: String?): Long? {
        val raw = header?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { sec ->
            return (sec * 1000L).coerceIn(0L, 10 * 60_000L)
        }
        return try {
            val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
            val date = fmt.parse(raw) ?: return null
            (date.time - System.currentTimeMillis()).coerceIn(0L, 10 * 60_000L)
        } catch (t: Throwable) {
            null
        }
    }

    private fun tls(): LlmError = LlmError(
        LlmErrorKind.TLS, null, "",
        "对方 HTTPS 证书不受信任（常见于公司代理或自签证书）。",
        RecoveryAction.EDIT_PROVIDER,
    )

    private fun offline(): LlmError = LlmError(
        LlmErrorKind.OFFLINE, null, "",
        "现在没有网络，AI 暂停；笔记照常能写。",
        RecoveryAction.OPEN_NETWORK,
    )

    private fun unknown(excerpt: String?): LlmError = LlmError(
        LlmErrorKind.UNKNOWN, null, "",
        "AI 服务出了点问题，稍后再试。",
        RecoveryAction.RETRY,
        rawExcerpt = excerpt,
    )

    private fun findModel(body: String): String? {
        val m = MODEL_JSON.find(body) ?: return null
        val v = m.groupValues.getOrNull(1)?.trim().orEmpty()
        return v.ifBlank { null }
    }

    private fun findMessage(body: String): String? {
        val raw = MESSAGE_JSON.find(body)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return raw
            .replace("\\n", " ")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .trim()
            .ifBlank { null }
    }
}
