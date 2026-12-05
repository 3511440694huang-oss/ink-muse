package com.inkspire.muse.llm

/**
 * 日志 / 外显文本脱敏（纯 Kotlin，proposal-llm §6.3）。
 *
 * 规则：抹掉 `sk-xxx`、Gemini 的 `AIza…`、`Bearer xxx`、`?key=`、`x-api-key:`，以及本会话登记过的所有真实 key。
 * 本类不打任何日志，只做字符串替换；[remember] 只在拿到 key 的内存路径里调用一次。
 */
object Redactor {

    /** OpenAI 风格 key：`sk-` + 至少 16 位。 */
    private val SK = Regex("""sk-[A-Za-z0-9_\-]{16,}""")

    /** `Authorization: Bearer xxx`。 */
    private val BEARER = Regex("""(?i)(bearer\s+)\S+""")

    /** URL query 里的 `?key=` / `&key=`。 */
    private val QUERY_KEY = Regex("""([?&]key=)[^&\s]+""")

    /** header 文本里的 `x-api-key: xxx`。 */
    private val HEADER_KEY = Regex("""(?i)(x-api-key\s*:\s*)\S+""")

    /** `x-goog-api-key`、`api-key` 这类变体也顺手抹掉。 */
    private val OTHER_HEADER_KEY = Regex("""(?i)((?:x-goog-)?api-key\s*:\s*)\S+""")

    /** Gemini / Google API Key：`AIza` + 35 位（共 39 位），不走 `sk-` 规则。 */
    private val GOOGLE_KEY = Regex("""AIza[0-9A-Za-z_\-]{35}""")

    /** 本会话已知的明文 key（只存在内存里，进程结束即消失）。 */
    private val known = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    /** 登记一个真实 key，之后 [scrub] 会把它整体替换成 `***`。 */
    fun remember(secret: String) {
        val s = secret.trim()
        if (s.length >= 8) known.add(s)
    }

    /** 脱敏一条字符串；null 安全、绝不抛异常。 */
    fun scrub(s: String): String {
        if (s.isEmpty()) return s
        var out = s

        // 先替换已知 key（最可靠），再做模式匹配
        val snapshot = synchronized(known) { known.toList() }
        for (k in snapshot) {
            if (k.isNotEmpty()) out = out.replace(k, "***")
        }

        out = SK.replace(out, "sk-***")
        out = GOOGLE_KEY.replace(out, "AIza***")
        out = BEARER.replace(out, "${'$'}1***")
        out = QUERY_KEY.replace(out, "${'$'}1***")
        out = OTHER_HEADER_KEY.replace(out, "${'$'}1***")
        out = HEADER_KEY.replace(out, "${'$'}1***")
        return out
    }

    /** 截断 + 脱敏，用于「详情」折叠区和 [LlmError.rawExcerpt]。 */
    fun excerpt(s: String, maxChars: Int = 200): String {
        val clean = scrub(s).replace(Regex("""\s+"""), " ").trim()
        return if (clean.length > maxChars) clean.take(maxChars) + "…" else clean
    }
}
