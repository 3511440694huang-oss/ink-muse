package com.inkspire.muse.llm

import com.inkspire.muse.data.Protocol
import com.inkspire.muse.data.Provider
import org.json.JSONArray
import org.json.JSONObject

/**
 * Google Gemini（generativelanguage v1beta）协议。
 *
 * 请求：`/v1beta/models/{model}:streamGenerateContent?alt=sse`（非流式为 `:generateContent`）；
 * 鉴权用 `x-goog-api-key` 头（**不放 ?key= 查询串**，避免密钥进日志）。
 * system 走 `systemInstruction.parts`；assistant 角色叫 `model`。
 * 文本在 `candidates[0].content.parts[*].text`，`thought=true` 的思考片段要跳过。
 */
object Gemini : LlmAdapter {

    override fun buildUrl(p: Provider, stream: Boolean): String =
        UrlResolver.resolve(Protocol.GEMINI, p.baseUrl, p.model, stream)

    override fun buildHeaders(p: Provider, key: String): Map<String, String> {
        val base = Adapters.baseHeaders()
        if (key.isNotBlank()) base["x-goog-api-key"] = key
        return Adapters.applyCustom(base, p)
    }

    override fun buildBody(p: Provider, req: LlmRequest): String {
        val root = JSONObject()
        val system = StringBuilder()
        val contents = JSONArray()

        for (m in req.messages) {
            when (m.role) {
                LlmRole.SYSTEM -> {
                    if (system.isNotEmpty()) system.append("\n\n")
                    system.append(m.content)
                }
                LlmRole.USER -> contents.put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", m.content)))
                )
                LlmRole.ASSISTANT -> contents.put(
                    JSONObject()
                        .put("role", "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", m.content)))
                )
            }
        }

        if (system.isNotEmpty()) {
            root.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system.toString())))
            )
        }
        root.put("contents", contents)

        val level = req.thinking.geminiLevel
        val gen = JSONObject()
        // Gemini 3.x 一旦传了 thinkingLevel，新模型会忽略 temperature，后续版本直接 400
        // INVALID_ARGUMENT；所以有档位时干脆不写（默认 1.0）。2.5 + thinkingBudget 仍可带。
        if (level == null) gen.put("temperature", Adapters.clampTemperature(Protocol.GEMINI, req.temperature))

        // 2.5 系推理模型的 thoughts 也计入 maxOutputTokens：900 这种小预算会被
        // 思考吃光、正文直接空。给一个下限，避免「思考完成、回答为空」。
        var maxOut = Adapters.clampMaxTokens(req.maxTokens).coerceAtLeast(2048)
        val thinking = JSONObject()
        val budget = req.thinking.geminiBudget
        if (budget != null) {
            // 思考预算同样吃 maxOutputTokens：预算大于输出上限时正文会被挤没，跟着抬上去
            maxOut = maxOf(maxOut, budget + 1024)
            thinking.put("thinkingBudget", budget)
        }
        if (level != null) {
            // 3.x 的思考 token 同样计入 maxOutputTokens，而 TITLE/SUGGEST 这类任务只给 80~200：
            // 只抬到 2048 仍会被思考吃光 → 空回复 → LlmClient 判 EMPTY。按档位抬到 8k/4k。
            maxOut = maxOf(maxOut, if (level == "high") 8192 else 4096)
            thinking.put("thinkingLevel", level)
        }
        gen.put("maxOutputTokens", maxOut)
        // 空 thinkingConfig 会让部分代理判成非法参数，所以有内容才写
        if (thinking.length() > 0) gen.put("thinkingConfig", thinking)
        root.put("generationConfig", gen)
        return root.toString()
    }

    override fun parseLine(payload: String): FrameAction {
        val text = payload.trim()
        if (text.isEmpty()) return FrameAction.Ignore
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return FrameAction.Ignore

        // 内容安全拦截
        val feedback = JsonSafe.obj(obj, "promptFeedback")
        val block = JsonSafe.str(feedback, "blockReason")
        if (block.isNotEmpty() && block != "BLOCK_REASON_UNSPECIFIED") {
            return FrameAction.Error("blocked:$block")
        }

        val candidates = JsonSafe.arr(obj, "candidates")
        if (candidates == null || candidates.length() == 0) return FrameAction.Ignore
        val first = candidates.optJSONObject(0) ?: return FrameAction.Ignore

        val sb = StringBuilder()
        val parts = JsonSafe.arr(JsonSafe.obj(first, "content"), "parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (JsonSafe.bool(part, "thought")) continue
                val t = JsonSafe.str(part, "text")
                if (t.isNotEmpty()) sb.append(t)
            }
        }
        if (sb.isNotEmpty()) return FrameAction.Text(sb.toString())

        val finish = JsonSafe.str(first, "finishReason")
        if (finish.isNotEmpty() && finish != "FINISH_REASON_UNSPECIFIED") {
            if (finish == "SAFETY" || finish == "BLOCKLIST" || finish == "PROHIBITED_CONTENT" ||
                finish == "RECITATION"
            ) {
                return FrameAction.Error("blocked:$finish")
            }
            return FrameAction.Finish(finish)
        }
        return FrameAction.Ignore
    }

    override fun parseWhole(body: String): String {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return ""
        val candidates = JsonSafe.arr(obj, "candidates") ?: return ""
        val first = candidates.optJSONObject(0) ?: return ""
        val parts = JsonSafe.arr(JsonSafe.obj(first, "content"), "parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (JsonSafe.bool(part, "thought")) continue
            sb.append(JsonSafe.str(part, "text"))
        }
        return sb.toString()
    }

    override fun parseErrorBody(body: String): String {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return body.trim().take(400)
        val err = JsonSafe.obj(obj, "error")
        val msg = JsonSafe.str(err, "message")
        if (msg.isNotEmpty()) return msg
        return body.trim().take(400)
    }
}
