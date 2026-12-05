package com.inkspire.muse.llm

import java.net.URI

/**
 * 明文 HTTP 白名单（proposal-llm §6.4）：只放行本机与局域网，公网必须 https。
 * 手机上 127.0.0.1 是手机自己，连电脑上的 Ollama 要填电脑的局域网 IP。
 *
 * 除保存时的 [check] 外，重定向也要逐跳校验（[checkRedirect]）：
 * `HttpURLConnection` 默认会自动跟随 3xx，网关只要把 https 跳到公网 http，
 * 请求就绕过了这里的白名单，所以 [HttpTransport] 关掉了自动跟随、改用它逐跳判断。
 */
object NetworkPolicy {

    /** 一次重定向的判定结果：跟随时带上解析后的绝对 URL，拒绝时带错误文案。 */
    sealed class RedirectDecision {

        /** 可以跟随；[url] 是以原地址为基准解析出的绝对 URL。 */
        data class Follow(val url: String) : RedirectDecision()

        /** 不能跟随；[reason] 是可以直接给用户看的原因。 */
        data class Rejected(val reason: String) : RedirectDecision()
    }

    /** 返回错误文案；null 表示可以保存。 */
    fun check(baseUrl: String): String? {
        val raw = baseUrl.trim()
        if (raw.isEmpty()) return "接口地址不能为空"
        val lower = raw.lowercase()
        if (lower.startsWith("https://")) return null
        if (!lower.startsWith("http://")) return "接口地址要以 http:// 或 https:// 开头"
        return if (isPrivateHost(hostOf(raw))) {
            null
        } else {
            "公网地址必须用 https；明文 http 只允许本机或局域网服务"
        }
    }

    /**
     * 解析并校验一次重定向（纯函数，JVM 单测可直接跑）。
     *
     * [location] 既可以是绝对 URL，也可以是 RFC 3986 相对引用（`/v1/chat`、`../models`、
     * `//host/path`），都以 [from] 为基准解析；解析失败、为空，或目标不满足 [check]
     * 的明文白名单（公网 http）时返回 [RedirectDecision.Rejected]。
     */
    fun checkRedirect(from: String, location: String): RedirectDecision {
        val raw = location.trim()
        if (raw.isEmpty()) return RedirectDecision.Rejected("重定向缺少 Location")
        val resolved = try {
            URI(from).resolve(URI(raw)).toString()
        } catch (t: Exception) {
            return RedirectDecision.Rejected("重定向地址无法解析")
        }
        if (resolved.isEmpty()) return RedirectDecision.Rejected("重定向地址无法解析")
        val reason = check(resolved)
        return if (reason == null) RedirectDecision.Follow(resolved) else RedirectDecision.Rejected(reason)
    }

    /** 取 host（去掉 scheme、userinfo、端口、路径），小写。 */
    fun hostOf(url: String): String {
        val noScheme = url.substringAfter("://", url)
        val authority = noScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPort = authority.substringAfter('@', authority)
        val host = if (hostPort.startsWith("[")) {
            hostPort.substringBefore(']').removePrefix("[")
        } else {
            hostPort.substringBefore(':')
        }
        return host.lowercase()
    }

    fun isPrivateHost(host: String): Boolean {
        if (host.isEmpty()) return false
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "0.0.0.0") return true
        if (host.endsWith(".local") || host == "host.docker.internal" || host == "10.0.2.2") return true
        // 不带点的单标签主机名（mypc、nas）按内网处理
        if (!host.contains('.')) return true
        val parts = host.split('.')
        if (parts.size != 4) return false
        val nums = parts.map { it.toIntOrNull() ?: return false }
        if (nums.any { it !in 0..255 }) return false
        return when {
            nums[0] == 10 -> true
            nums[0] == 192 && nums[1] == 168 -> true
            nums[0] == 172 && nums[1] in 16..31 -> true
            nums[0] == 169 && nums[1] == 254 -> true
            else -> false
        }
    }
}
