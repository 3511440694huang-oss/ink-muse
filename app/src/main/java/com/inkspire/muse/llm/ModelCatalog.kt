package com.inkspire.muse.llm

import com.inkspire.muse.data.Protocol
import com.inkspire.muse.data.Provider
import org.json.JSONArray
import org.json.JSONObject

/** 从供应商拉回来的一个模型：id 是填进请求里的那个，label 只用于界面提示。 */
data class ModelOption(val id: String, val label: String = "")

sealed class ModelListResult {
    data class Success(val options: List<ModelOption>) : ModelListResult()
    data class Failure(val message: String) : ModelListResult()
}

/**
 * 模型列表自动获取（三家协议的 ListModels）。
 *
 * - OpenAI 兼容：`GET {base}/models`，读 `data[].id`；
 * - Anthropic：`GET {base}/models`，读 `data[].id` 与 `display_name`；
 * - Gemini：`GET {base}/models`，读 `models[].name`（剥掉 `models/`）与 `displayName`，
 *   并跳过 embedding 之类不支持 generateContent 的条目；
 * - Ollama：`/v1/models` 不可用时退回原生 `GET /api/tags`，读 `models[].name`。
 *
 * 这个对象只负责「拿到并解析」，不弹 UI、不落盘；Key 只在请求头里出现，不进日志。
 */
object ModelCatalog {

    suspend fun fetch(
        provider: Provider,
        key: String,
        headersRaw: String = provider.headers,
        timeoutMs: Int = 15_000,
    ): ModelListResult {
        val protocol = provider.protocol
        var url = UrlResolver.modelsUrl(protocol, provider.baseUrl)
        if (url.isBlank()) return ModelListResult.Failure("接口地址不知道去哪要模型列表，先填 Base URL。")

        // 两家默认只回一页；明确要全量，省得用户看不到自己的模型
        when (protocol) {
            Protocol.ANTHROPIC -> url += "?limit=1000"
            Protocol.GEMINI -> url += "?pageSize=1000"
            Protocol.OPENAI -> Unit
        }

        val headers = headersFor(protocol, provider.baseUrl, key, headersRaw)
        val outcome = HttpTransport.execute(url, headers, "", timeoutMs, method = "GET")

        if (outcome.status == 0) {
            return ModelListResult.Failure(
                ErrorMapper.map(0, "", null, null, outcome.throwable).userMessage
            )
        }

        if (outcome.status !in 200..299) {
            val noEndpoint = outcome.status == 404 || outcome.status == 405 || outcome.status == 501
            if (protocol == Protocol.OPENAI && noEndpoint) {
                // Ollama 老版本只实现了 /api/tags
                val tags = fetchOllamaTags(provider, headers, timeoutMs)
                if (tags.isNotEmpty()) return ModelListResult.Success(tags)
            }
            if (noEndpoint) {
                return ModelListResult.Failure("这个服务没有开放模型列表接口，手动填写模型名吧。")
            }
            return ModelListResult.Failure(
                ErrorMapper.map(
                    outcome.status,
                    outcome.errorBody ?: "",
                    outcome.contentType,
                    null,
                ).userMessage
            )
        }

        var options = runCatching { parse(protocol, outcome.body.orEmpty()) }.getOrDefault(emptyList())

        // 200 但列表是空的：OpenAI 兼容层可能没实现，再试一次原生 tags
        if (options.isEmpty() && protocol == Protocol.OPENAI) {
            options = fetchOllamaTags(provider, headers, timeoutMs)
        }

        return if (options.isEmpty()) {
            ModelListResult.Failure("列表是空的，这个服务可能没实现模型列表，手动填写模型名吧。")
        } else {
            ModelListResult.Success(options)
        }
    }

    /** 纯解析入口：输入响应体，输出去重后的模型列表。 */
    fun parse(protocol: Protocol, body: String): List<ModelOption> {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        return dedupe(
            when (protocol) {
                Protocol.OPENAI -> parseOpenAi(root)
                Protocol.ANTHROPIC -> parseAnthropic(root)
                Protocol.GEMINI -> parseGemini(root)
            }
        )
    }

    /** Ollama 原生 `/api/tags`。 */
    fun parseOllamaTags(body: String): List<ModelOption> {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("models") ?: return emptyList()
        val out = mutableListOf<ModelOption>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = JsonSafe.str(item, "name").ifBlank { JsonSafe.str(item, "model") }
            if (id.isNotBlank()) out.add(ModelOption(id))
        }
        return dedupe(out)
    }

    private fun parseOpenAi(root: JSONObject): List<ModelOption> {
        val arr = root.optJSONArray("data") ?: root.optJSONArray("models") ?: return emptyList()
        val out = mutableListOf<ModelOption>()
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is JSONObject -> {
                    val id = JsonSafe.str(item, "id").ifBlank { JsonSafe.str(item, "name") }
                    if (id.isBlank()) continue
                    val label = JsonSafe.str(item, "display_name")
                        .ifBlank { JsonSafe.str(item, "name") }
                        .takeIf { it.isNotBlank() && it != id }
                        .orEmpty()
                    out.add(ModelOption(id, label))
                }
                is String -> if (item.isNotBlank()) out.add(ModelOption(item))
                else -> continue
            }
        }
        return out
    }

    private fun parseAnthropic(root: JSONObject): List<ModelOption> {
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<ModelOption>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = JsonSafe.str(item, "id")
            if (id.isBlank()) continue
            val label = JsonSafe.str(item, "display_name").takeIf { it.isNotBlank() && it != id }.orEmpty()
            out.add(ModelOption(id, label))
        }
        return out
    }

    private fun parseGemini(root: JSONObject): List<ModelOption> {
        val arr = root.optJSONArray("models") ?: return emptyList()
        val out = mutableListOf<ModelOption>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawName = JsonSafe.str(item, "name")
            val id = rawName.removePrefix("models/").trim()
            if (id.isBlank()) continue

            // 只留能对话的；字段缺失（部分代理不返回）时不筛，避免把列表清空
            val methods = item.optJSONArray("supportedGenerationMethods")
            if (methods != null && !containsText(methods, "generateContent")) continue

            val label = JsonSafe.str(item, "displayName").takeIf { it.isNotBlank() && it != id }.orEmpty()
            out.add(ModelOption(id, label))
        }
        return out
    }

    private fun containsText(arr: JSONArray, needle: String): Boolean {
        for (i in 0 until arr.length()) {
            if (arr.optString(i).equals(needle, ignoreCase = true)) return true
        }
        return false
    }

    private fun dedupe(list: List<ModelOption>): List<ModelOption> {
        val seen = HashSet<String>()
        val out = mutableListOf<ModelOption>()
        for (item in list) {
            val id = item.id.trim()
            if (id.isEmpty()) continue
            if (!seen.add(id.lowercase())) continue
            out.add(ModelOption(id, item.label))
        }
        return out
    }

    private suspend fun fetchOllamaTags(
        provider: Provider,
        headers: Map<String, String>,
        timeoutMs: Int,
    ): List<ModelOption> {
        val tagsUrl = UrlResolver.ollamaTagsUrl(provider.baseUrl)
        if (tagsUrl.isBlank()) return emptyList()
        val tags = HttpTransport.execute(tagsUrl, headers, "", timeoutMs, method = "GET")
        if (tags.status !in 200..299) return emptyList()
        return runCatching { parseOllamaTags(tags.body.orEmpty()) }.getOrDefault(emptyList())
    }

    private fun headersFor(
        protocol: Protocol,
        baseUrl: String,
        key: String,
        headersRaw: String,
    ): Map<String, String> {
        val headers = linkedMapOf(
            "Accept" to "application/json",
            "Accept-Encoding" to "identity",
        )
        if (key.isNotBlank()) {
            when (protocol) {
                Protocol.OPENAI -> headers["Authorization"] = "Bearer $key"
                Protocol.ANTHROPIC -> {
                    headers["x-api-key"] = key
                    headers["anthropic-version"] = "2023-06-01"
                }
                Protocol.GEMINI -> headers["x-goog-api-key"] = key
            }
        }
        Adapters.parseCustomHeaders(headersRaw).forEach { (k, v) -> headers[k] = v }
        return GatewayHeaders.apply(headers, baseUrl)
    }
}
