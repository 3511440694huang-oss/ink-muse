package com.inkspire.muse.ui.todos

import java.util.Calendar

/** 快速添加解析结果。dueAt = 0 表示没有日期。 */
data class ParsedTodo(
    val title: String,
    val dueAt: Long = 0L,
    val hasTime: Boolean = false,
)

/**
 * 本地自然语言日期解析（不联网、不依赖 AI）。
 *
 * 支持：今天/明天/后天/大后天、周一~周日、下周X、X月X号、本月X号、
 * 上午/中午/下午/傍晚/晚上 + N点/N点半/整点。
 */
object QuickParse {

    private val WEEK_NAMES = listOf("日", "一", "二", "三", "四", "五", "六")

    fun parse(input: String, now: Long = System.currentTimeMillis()): ParsedTodo {
        val raw = input.trim()
        if (raw.isEmpty()) return ParsedTodo("")

        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        var work = raw
        var matched = false

        // 1. 相对日
        val relative = listOf("大后天" to 3, "后天" to 2, "明天" to 1, "今天" to 0, "今日" to 0, "明日" to 1)
        for ((word, delta) in relative) {
            if (work.contains(word)) {
                cal.add(Calendar.DAY_OF_YEAR, delta)
                work = work.replace(word, " ")
                matched = true
                break
            }
        }

        // 2. 周X
        if (!matched) {
            val weekRegex = Regex("""(下周|这周|本周|周|星期)([一二三四五六日天])""")
            val m = weekRegex.find(work)
            if (m != null) {
                val prefix = m.groupValues[1]
                val dayChar = m.groupValues[2].replace("天", "日")
                val target = WEEK_NAMES.indexOf(dayChar)
                if (target >= 0) {
                    val current = cal.get(Calendar.DAY_OF_WEEK) - 1
                    var delta = target - current
                    if (delta <= 0) delta += 7
                    if (prefix == "下周") delta += 7
                    cal.add(Calendar.DAY_OF_YEAR, delta)
                    work = work.replace(m.value, " ")
                    matched = true
                }
            }
        }

        // 3. X月X号
        if (!matched) {
            val md = Regex("""(\d{1,2})月(\d{1,2})[日号]""").find(work)
            if (md != null) {
                val mo = md.groupValues[1].toIntOrNull()
                val day = md.groupValues[2].toIntOrNull()
                if (mo != null && day != null && mo in 1..12 && day in 1..31) {
                    cal.set(Calendar.MONTH, mo - 1)
                    cal.set(Calendar.DAY_OF_MONTH, day)
                    work = work.replace(md.value, " ")
                    matched = true
                }
            }
        }

        // 4. 本月X号 / X号
        if (!matched) {
            val d = Regex("""(?:本月)?(\d{1,2})[日号]""").find(work)
            if (d != null) {
                val day = d.groupValues[1].toIntOrNull()
                if (day != null && day in 1..31) {
                    cal.set(Calendar.DAY_OF_MONTH, day)
                    work = work.replace(d.value, " ")
                    matched = true
                }
            }
        }

        // 5. 时段 + 点数
        var hour: Int? = null
        var minute = 0
        val periodRegex = Regex("""(上午|早上|中午|下午|傍晚|晚上|夜里|凌晨)""")
        val periodMatch = periodRegex.find(work)
        val period = periodMatch?.value
        if (periodMatch != null) {
            work = work.replace(periodMatch.value, " ")
        }

        val timeRegex = Regex("""(\d{1,2})\s*[点時时](?:(\d{1,2}|半|一刻)?)""")
        val tm = timeRegex.find(work)
        if (tm != null) {
            hour = tm.groupValues[1].toIntOrNull()
            minute = when (val mm = tm.groupValues[2]) {
                "", "整" -> 0
                "半" -> 30
                "一刻" -> 15
                else -> mm.toIntOrNull() ?: 0
            }
            work = work.replace(tm.value, " ")
            matched = true
        }

        if (hour != null) {
            var h = hour.coerceIn(0, 23)
            when (period) {
                "下午", "傍晚", "晚上", "夜里" -> if (h < 12) h += 12
                "中午" -> if (h < 11) h += 12
                "凌晨" -> if (h == 12) h = 0
            }
            cal.set(Calendar.HOUR_OF_DAY, h)
            cal.set(Calendar.MINUTE, minute)
        } else {
            val defaultHour = when (period) {
                "上午", "早上" -> 9
                "中午" -> 12
                "下午" -> 15
                "傍晚" -> 18
                "晚上", "夜里" -> 20
                "凌晨" -> 6
                else -> -1
            }
            if (defaultHour >= 0) {
                cal.set(Calendar.HOUR_OF_DAY, defaultHour)
                cal.set(Calendar.MINUTE, 0)
                matched = true
            }
        }

        val hasTime = hour != null
        if (matched && !hasTime) {
            cal.set(Calendar.HOUR_OF_DAY, 23)
            cal.set(Calendar.MINUTE, 59)
        }

        val title = work
            .replace(Regex("\\s{2,}"), " ")
            .trim()
            .trimStart(',', '，', '。', '、', '-', ' ')

        return ParsedTodo(
            title = title.ifBlank { raw },
            dueAt = if (matched) cal.timeInMillis else 0L,
            hasTime = hasTime,
        )
    }
}
