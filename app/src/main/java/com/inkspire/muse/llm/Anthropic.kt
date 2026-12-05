package com.inkspire.muse.llm

import com.inkspire.muse.data.Protocol
import com.inkspire.muse.data.Provider
import org.json.JSONArray
import org.json.JSONObject

/**
 * Anthropic Messages 协议。
 *
 * 请求：POST {base}/v1/messages，鉴权 `x-api-key`，必须带 `anthropic-version`；
 * system 是顶层字符串，不是 messages 里的一条。
 * 流式帧靠 `type` 区分：`content_block_delta` 出字、`message_delta` 带 stop_reason、`message_stop` 结束、`error` 报错。
 */
object Anthropic : LlmAdapter {

    private const val VERSION = "2023-06-01"

    override fun buildUrl(p: Provider, stream: Boolean): String =
        UrlResolver.resolve(Protocol.ANTHROPIC, p.baseUrl, p.model, stream)

    override fun buildHeaders(p: Provider, key: String): Map<String, String> {
        val base = Adapters.baseHeaders()
        if (key.isNotBlank()) base["x-api-key"] = key
        base["anthropic-version"] = VERSION
        return Adapters.applyCustom(base, p)
    }

    override fun buildBody(p: Provider, req: LlmRequest): String {
        val root = JSONObject()
        root.put("model", p.model.trim().ifBlank { "claude-3-5-sonnet-latest" })

        // 思考预算：0 不是有效取值（Anthropic 最小 1024），所以 <=0 一律当作没开
        val budget = req.thinking.anthropicBudget?.takeIf { it > 0 }
        var maxTokens = Adapters.clampMaxTokens(req.maxTokens)
        if (budget != null) {
            // 两条硬要求：思考预算必须小于 max_tokens；temperature 必须是 1（否则 400）
            maxTokens = maxOf(maxTokens, budget + 1024)
            root.put("thinking", JSONObject().put("type", "enabled").put("budget_tokens", budget))
        }
        root.put("max_tokens", maxTokens)

        val system = StringBuilder()
        val messages = JSONArray()
        for (m in req.messages) {
            when (m.role) {
                LlmRole.SYSTEM -> {
                    if (system.isNotEmpty()) system.append("\n\n")
                    system.append(m.content)
                }
                LlmRole.USER -> messages.put(
                    JSONObject().put("role", "user").put("content", m.content)
                )
                LlmRole.ASSISTANT -> messages.put(
                    JSONObject().put("role", "assistant").put("content", m.content)
                )
            }
        }
        if (system.isNotEmpty()) root.put("system", system.toString())
        root.put("messages", messages)
        // 开思考时温度锁死 1.0（协议硬要求）；否则沿用原有 clamp
        root.put(
            "temperature",
            if (budget != null) 1.0 else Adapters.clampTemperature(Protocol.ANTHROPIC, req.temperature)
        )
        if (req.stream) root.put("stream", true)
        return root.toString()
    }

    override fun parseLine(payload: String): FrameAction {
        val text = payload.trim()
        if (text.isEmpty()) return FrameAction.Ignore
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return FrameAction.Ignore

        when (JsonSafe.str(obj, "type")) {
            "content_block_delta" -> {
                val delta = JsonSafe.obj(obj, "delta")
                val t = JsonSafe.str(delta, "text")
                if (t.isNotEmpty()) return FrameAction.Text(t)
                val thinking = JsonSafe.str(delta, "thinking")
                if (thinking.isNotEmpty()) return FrameAction.Ignore
                return FrameAction.Ignore
            }
            "content_block_start" -> {
                // 少数代理会把完整文本塞在 start 帧里
                val block = JsonSafe.obj(obj, "content_block")
                val t = JsonSafe.str(block, "text")
                return if (t.isNotEmpty()) FrameAction.Text(t) else FrameAction.Ignore
            }
            "message_delta" -> {
                val delta = JsonSafe.obj(obj, "delta")
                val stop = JsonSafe.str(delta, "stop_reason")
                return FrameAction.Finish(stop.ifBlank { "stop" })
            }
            "message_stop" -> return FrameAction.Finish("stop")
            "error" -> {
                val err = JsonSafe.obj(obj, "error")
                val msg = JsonSafe.str(err, "message").ifBlank { "模型服务返回错误" }
                return FrameAction.Error(msg)
            }
            else -> return FrameAction.Ignore
        }
    }

    override fun parseWhole(body: String): String {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return ""
        val arr = JsonSafe.arr(obj, "content") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val block = arr.optJSONObject(i) ?: continue
            if (JsonSafe.str(block, "type") == "text") sb.append(JsonSafe.str(block, "text"))
        }
        return sb.toString()
    }

    override fun parseErrorBody(body: String): String {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return body.trim().take(400)
        val err = JsonSafe.obj(obj, "error")
        val msg = JsonSafe.str(err, "message")
        if (msg.isNotEmpty()) return msg
        val direct = JsonSafe.str(obj, "message")
        if (direct.isNotEmpty()) return direct
        return body.trim().take(400)
    }
}
