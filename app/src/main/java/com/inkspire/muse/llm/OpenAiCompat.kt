package com.inkspire.muse.llm

import com.inkspire.muse.data.Protocol
import com.inkspire.muse.data.Provider
import org.json.JSONArray
import org.json.JSONObject

/**
 * OpenAI 兼容协议（OpenAI / DeepSeek / 硅基流动 / Kimi / Ollama / 各类中转站）。
 *
 * 流式帧：`choices[0].delta.content`，结束靠 `data: [DONE]` 或 `finish_reason`。
 * 兼容：部分中转站会把整包结果放进 `choices[0].message.content`，这里一并接住。
 */
object OpenAiCompat : LlmAdapter {

    override fun buildUrl(p: Provider, stream: Boolean): String =
        UrlResolver.resolve(Protocol.OPENAI, p.baseUrl, p.model, stream)

    override fun buildHeaders(p: Provider, key: String): Map<String, String> {
        val base = Adapters.baseHeaders()
        if (key.isNotBlank()) base["Authorization"] = "Bearer $key"
        return Adapters.applyCustom(base, p)
    }

    override fun buildBody(p: Provider, req: LlmRequest): String {
        val root = JSONObject()
        root.put("model", p.model.trim().ifBlank { "gpt-4o-mini" })

        val arr = JSONArray()
        for (m in req.messages) {
            arr.put(
                JSONObject()
                    .put("role", roleOf(m.role))
                    .put("content", m.content)
            )
        }
        root.put("messages", arr)
        root.put("temperature", Adapters.clampTemperature(Protocol.OPENAI, req.temperature))
        // 思考参数：只有推理模型（plan 里已按白名单过滤）才会非空；空则不写，保持旧请求体不变
        val effort = req.thinking.openAiEffort
        var maxTokens = Adapters.clampMaxTokens(req.maxTokens)
        if (effort != null) {
            // 推理 token 也计入 max_tokens：标题/分类这类短任务只给 80~200，
            // 开思考后会被推理过程吃光、正文变空，所以按档位抬一个下限
            val floor = when (effort) {
                "low" -> 2048
                "medium" -> 4096
                else -> 8192 // high / xhigh / max
            }
            maxTokens = maxOf(maxTokens, floor)
            root.put("reasoning_effort", effort)
        }
        root.put("max_tokens", maxTokens)
        if (req.stream) root.put("stream", true)
        return root.toString()
    }

    override fun parseLine(payload: String): FrameAction {
        val text = payload.trim()
        if (text.isEmpty()) return FrameAction.Ignore
        if (text == "[DONE]" || text == "\"[DONE]\"") return FrameAction.Finish("stop")

        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return FrameAction.Ignore

        val err = obj.optJSONObject("error")
        if (err != null) {
            val msg = JsonSafe.str(err, "message").ifBlank { err.toString() }
            return FrameAction.Error(msg)
        }

        val choices = obj.optJSONArray("choices") ?: return FrameAction.Ignore
        if (choices.length() == 0) return FrameAction.Ignore
        val choice = choices.optJSONObject(0) ?: return FrameAction.Ignore

        val sb = StringBuilder()
        val delta = choice.optJSONObject("delta")
        if (delta != null) {
            val content = JsonSafe.str(delta, "content")
            if (content.isNotEmpty()) sb.append(content)
        }
        val message = choice.optJSONObject("message")
        if (message != null) {
            val content = JsonSafe.str(message, "content")
            if (content.isNotEmpty()) sb.append(content)
        }
        if (sb.isNotEmpty()) return FrameAction.Text(sb.toString())

        val finish = JsonSafe.str(choice, "finish_reason")
        if (finish.isNotEmpty()) {
            if (finish == "content_filter") return FrameAction.Error("content_filter")
            return FrameAction.Finish(finish)
        }
        return FrameAction.Ignore
    }

    override fun parseWhole(body: String): String {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return ""
        val choices = obj.optJSONArray("choices") ?: return ""
        val choice = choices.optJSONObject(0) ?: return ""
        val message = choice.optJSONObject("message")
        val content = JsonSafe.str(message, "content")
        if (content.isNotEmpty()) return content
        return JsonSafe.str(choice, "text")
    }

    override fun parseErrorBody(body: String): String {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return body.trim()
        val err = obj.optJSONObject("error")
        if (err != null) {
            val msg = JsonSafe.str(err, "message")
            if (msg.isNotEmpty()) return msg
        }
        val msg = JsonSafe.str(obj, "message")
        if (msg.isNotEmpty()) return msg
        return if (body.length > 400) body.take(400) else body.trim()
    }

    private fun roleOf(role: LlmRole): String = when (role) {
        LlmRole.SYSTEM -> "system"
        LlmRole.USER -> "user"
        LlmRole.ASSISTANT -> "assistant"
    }
}

/**
 * org.json 的安全取值小工具（只被三个 adapter 使用）：
 * 值可能是 `JSONObject.NULL`，`optString` 会得到字面量 "null"，这里统一成空串。
 */
internal object JsonSafe {

    fun str(o: JSONObject?, key: String): String {
        if (o == null) return ""
        val v = o.optString(key, "")
        return if (v == "null") "" else v
    }

    fun int(o: JSONObject?, key: String, fallback: Int = 0): Int {
        if (o == null) return fallback
        return o.optInt(key, fallback)
    }

    fun bool(o: JSONObject?, key: String, fallback: Boolean = false): Boolean {
        if (o == null) return fallback
        return o.optBoolean(key, fallback)
    }

    fun obj(o: JSONObject?, key: String): JSONObject? {
        if (o == null) return null
        val v = o.opt(key)
        return if (v is JSONObject) v else null
    }

    fun arr(o: JSONObject?, key: String): JSONArray? {
        if (o == null) return null
        val v = o.opt(key)
        return if (v is JSONArray) v else null
    }
}
