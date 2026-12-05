package com.inkspire.muse.llm

/**
 * 从模型输出里抠出第一个 JSON 对象 / 数组（proposal-llm §4.3 兜底）。
 *
 * 纯 Kotlin、零 `org.json`：JVM 单测里的 `org.json` 是 android.jar 的 `Stub!`，
 * 用它做解析在单测里必然失败。这里的规则：
 * 1. 剥掉 ``` 围栏（围栏出现在首个括号之前才处理，避免正文里的反引号误伤）；
 * 2. 定位首个 `{` 或 `[`（谁先出现用谁）；
 * 3. 括号配平，跳过字符串内部与 `\"` 转义；
 * 4. 未闭合 / 括号错配返回 null（绝不抛异常）。
 */
object JsonExtract {

    /** 返回第一个完整的 JSON 对象/数组子串；找不到返回 null。 */
    fun firstJsonObject(text: String): String? {
        if (text.isEmpty()) return null
        var s = text
        if (s.startsWith("\uFEFF")) s = s.substring(1)

        // 可能需要多次跳过围栏（```json 前面还有别的围栏）
        var guard = 0
        while (guard++ < 8) {
            val open = indexOfJsonStart(s)
            if (open < 0) return null
            val fence = s.indexOf("```")
            if (fence in 0 until open) {
                // 围栏在 JSON 之前：跳到围栏这一行的下一行，重新找
                val nl = s.indexOf('\n', fence + 3)
                if (nl < 0) return null
                s = s.substring(nl + 1)
                continue
            }
            return matchBalanced(s, open)
        }
        return null
    }

    private fun indexOfJsonStart(s: String): Int {
        val a = s.indexOf('{')
        val b = s.indexOf('[')
        return when {
            a < 0 -> b
            b < 0 -> a
            else -> if (a < b) a else b
        }
    }

    private fun matchBalanced(s: String, start: Int): String? {
        val stack = ArrayList<Char>(8)
        var inString = false
        var escaped = false
        var i = start
        while (i < s.length) {
            val c = s[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else when (c) {
                    '\\' -> escaped = true
                    '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{', '[' -> stack.add(c)
                    '}', ']' -> {
                        if (stack.isEmpty()) return null
                        val open = stack.removeAt(stack.size - 1)
                        val matched = (open == '{' && c == '}') || (open == '[' && c == ']')
                        if (!matched) return null
                        if (stack.isEmpty()) return s.substring(start, i + 1)
                    }
                    else -> Unit
                }
            }
            i++
        }
        return null
    }
}
