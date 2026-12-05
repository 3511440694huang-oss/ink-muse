package com.inkspire.muse.llm

import com.inkspire.muse.data.Protocol
import com.inkspire.muse.data.Provider

/**
 * 端点拼装（纯函数，proposal-llm §1.2）。
 *
 * 规则：
 * 1. 去掉首尾空白、query / fragment、末尾斜杠；
 * 2. 已经是完整端点（含 `/chat/completions`、`/messages`、`:generateContent`）则原样返回；
 * 3. 路径为空（`""` 或 `/`）时补版本段：OpenAI/Anthropic → `v1`，Gemini → `v1beta`；
 * 4. 拼端点：
 *    - OPENAI：`{base}/chat/completions`
 *    - ANTHROPIC：`{base}/messages`
 *    - GEMINI：`{base}/models/{model}:generateContent`，流式加 `:streamGenerateContent?alt=sse`
 * 5. Gemini 的 model 若带 `models/` 前缀先剥掉；baseUrl 以 `/models` 结尾时先剥掉，避免重复。
 *
 * 编辑页要显示「将请求：POST <最终 URL>」，所以这里是排错时最需要正确的一行。
 */
object UrlResolver {

    /** 供应商对象入口，供 adapter 与 UI 预览共用。 */
    fun resolve(provider: Provider, stream: Boolean): String =
        resolve(provider.protocol, provider.baseUrl, provider.model, stream)

    /** 纯函数入口：不依赖 Android，单测直接调用。 */
    fun resolve(protocol: Protocol, baseUrl: String, model: String, stream: Boolean): String {
        var raw = scrub(baseUrl) ?: return ""

        val lower = raw.lowercase()

        // 已经是完整端点：原样返回
        if (lower.endsWith("/chat/completions") || lower.contains(":generatecontent")) return raw
        if (protocol == Protocol.ANTHROPIC && lower.endsWith("/messages")) return raw

        // Gemini 的 base 可能已经写到 /models
        if (protocol == Protocol.GEMINI && lower.endsWith("/models")) {
            raw = raw.substring(0, raw.length - "/models".length)
            while (raw.endsWith("/")) raw = raw.substring(0, raw.length - 1)
        }

        val version = versionOf(protocol)

        // 只看 path 部分判断是否为空
        val base = if (hasPath(raw)) raw else "$raw/$version"

        return when (protocol) {
            Protocol.OPENAI -> "$base/chat/completions"
            Protocol.ANTHROPIC -> "$base/messages"
            Protocol.GEMINI -> {
                val name = model.trim().removePrefix("models/").trim().ifBlank { "gemini-2.0-flash" }
                if (stream) "$base/models/$name:streamGenerateContent?alt=sse"
                else "$base/models/$name:generateContent"
            }
        }
    }

    /**
     * 模型列表端点（GET）：
     * - OPENAI：`{base}/models`（OpenAI / DeepSeek / 硅基流动 / 中转站 / Ollama 的兼容层）
     * - ANTHROPIC：`{base}/models`
     * - GEMINI：`{base}/models`（Google 的 ListModels 就在 v1beta/models）
     *
     * 用户把地址填成完整对话端点（`/chat/completions`、`/messages`、`:generateContent`）时
     * 会先退回父路径，避免拼出 `/chat/completions/models` 这种死路。
     */
    fun modelsUrl(protocol: Protocol, baseUrl: String): String {
        var raw = scrub(baseUrl) ?: return ""
        var lower = raw.lowercase()

        // 完整对话端点 → 退回父路径
        if (lower.endsWith("/chat/completions")) {
            raw = raw.dropLast("/chat/completions".length)
        } else if (lower.endsWith("/messages")) {
            raw = raw.dropLast("/messages".length)
        } else if (protocol == Protocol.GEMINI) {
            val gen = lower.indexOf(":generatecontent").takeIf { it >= 0 }
                ?: lower.indexOf(":streamgeneratecontent")
            if (gen >= 0) raw = raw.substring(0, gen)
        }
        raw = raw.trimEnd('/')
        if (raw.isEmpty()) return ""
        lower = raw.lowercase()

        // Gemini 的 base 可能已经带到具体模型：.../models/gemini-2.0-flash
        if (protocol == Protocol.GEMINI) {
            val modelsAt = lower.lastIndexOf("/models/")
            if (modelsAt >= 0) raw = raw.substring(0, modelsAt + "/models".length)
            lower = raw.lowercase()
        }

        if (lower.endsWith("/models")) return raw
        val base = if (hasPath(raw)) raw else "$raw/${versionOf(protocol)}"
        return "$base/models"
    }

    /**
     * Ollama 原生列表端点：`{host}/api/tags`。
     * 老版本 Ollama 的 `/v1/models` 可能不可用，这里作为 OpenAI 分支的兜底。
     */
    fun ollamaTagsUrl(baseUrl: String): String {
        val raw = scrub(baseUrl) ?: return ""
        val after = raw.substringAfter("://", raw)
        val slash = after.indexOf('/')
        val root = if (slash < 0) raw else raw.substring(0, raw.length - (after.length - slash))
        return "$root/api/tags"
    }

    private fun versionOf(protocol: Protocol): String = when (protocol) {
        Protocol.OPENAI -> "v1"
        Protocol.ANTHROPIC -> "v1"
        Protocol.GEMINI -> "v1beta"
    }

    /** 只看 path 部分判断是否为空（`https://host` 没有 path）。 */
    private fun hasPath(url: String): Boolean {
        val after = url.substringAfter("://", url)
        return after.contains('/')
    }

    /** 去空白 / 补 scheme / 去 query、fragment / 去尾斜杠；空串返回 null。 */
    private fun scrub(rawIn: String): String? {
        var raw = rawIn.trim()
        if (raw.isEmpty()) return null

        // 没写 scheme 的话按 http 处理（本地 Ollama / 局域网服务常见）
        if (!raw.contains("://")) raw = "http://$raw"

        // 去掉 query / fragment（Gemini 的 ?alt=sse 由我们统一补）
        val cut = raw.indexOfFirst { it == '?' || it == '#' }
        if (cut >= 0) raw = raw.substring(0, cut)

        // 去尾斜杠
        while (raw.endsWith("/")) raw = raw.substring(0, raw.length - 1)
        if (raw.isEmpty() || raw == "http:/" || raw == "https:/") return null
        return raw
    }
}
