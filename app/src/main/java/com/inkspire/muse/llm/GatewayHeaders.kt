package com.inkspire.muse.llm

import java.util.UUID

/**
 * 网关级请求头补丁。
 *
 * opencode.ai/zen 的推理接口要求带 `x-opencode-session`，否则直接 400
 * （MissingSessionID：请求无法被路由）。模型列表接口不强求，但一起带上更稳。
 *
 * 只在命中已知 host 时补，用户自定义请求头优先；session id 每个进程一个，
 * 只用于网关路由/缓存，不含任何用户信息。
 */
object GatewayHeaders {

    private val sessionId: String =
        "muse-" + UUID.randomUUID().toString().replace("-", "").take(24)

    fun apply(headers: Map<String, String>, baseUrl: String): Map<String, String> {
        val host = NetworkPolicy.hostOf(baseUrl)
        val isOpenCode = host == "opencode.ai" || host.endsWith(".opencode.ai")
        if (!isOpenCode) return headers
        if (headers.keys.any { it.equals("x-opencode-session", ignoreCase = true) }) return headers

        val out = LinkedHashMap<String, String>(headers.size + 1)
        out.putAll(headers)
        out["x-opencode-session"] = sessionId
        return out
    }
}
