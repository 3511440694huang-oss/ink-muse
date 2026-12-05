package com.inkspire.muse.llm

import java.util.Calendar

/** 本地规则抽出的一条待办（纯 Kotlin，不依赖 Android / org.json，可直接被 JVM 单测覆盖）。 */
data class RuleTodo(val title: String, val dueAt: Long = 0L, val priority: Int = 0)

/**
 * 不联网的待办提取规则（契约 §4.2）。
 *
 * 设计取舍：这是**召回优先**的启发式，不是语义理解。笔记里一句话只要带动作词、
 * 日期或显式列表标记就成条，宁可多给几条让用户在提取浮层里取消，也不要漏。
 * 为了不让 400 行散文变成 40 条待办，最后按标题去重并截断到 12 条。
 *
 * 纯函数：[extract] / [parseDue] 只依赖入参 `now`，不读系统时钟，方便单测。
 */
object TodoRules {

    private const val MAX_ITEMS = 12
    private const val MAX_TITLE = 40

    // ------------------------------------------------------------ 词表

    /** 动作词 / 祈使语（契约 §4.2 的清单，按需补了几个高频词）。 */
    private val ACTION_WORDS = listOf(
        "记得", "别忘了", "别忘记", "需要", "应该", "准备", "安排", "提交", "发给",
        "发送", "预约", "打电话", "确认", "回复", "缴费", "续费", "整理", "完成",
        "报名", "联系", "修改", "检查", "复习", "预订",
        // 高频「动词性事件」：只靠相对日期时它们才可能成条（「明天开会」不该漏）
        "开会", "面试", "体检", "付款", "转账", "出差", "上课", "打卡", "健身",
        // 单字动词放最后：它们最容易误伤，但契约明确要求认这些
        "要", "买", "取", "写", "改", "修", "交", "还", "读", "订", "背", "带", "查",
    )

    private val PRIORITY_HIGH = listOf("紧急", "重要", "尽快", "asap", "立刻", "马上")
    private val PRIORITY_LOW = listOf("尽量", "有空", "不急", "随时")

    // ------------------------------------------------------------ 标记

    /** 复选框：`- [ ]` / `[x]`。`[x]` 已勾选 = 做完了，不再提取。 */
    private val CHECKBOX = Regex("""^(?:[-*+•·—–]\s*)?\[([ xX]?)]\s*""")

    /** 列表符号 / 方框 / 序号 / TODO 前缀，命中即视为「显式列表项」。 */
    private val LIST_PREFIX = listOf(
        Regex("""^[-*+•·—–]\s*"""),
        Regex("""^\[[ xX]?]\s*"""),
        Regex("""^[□☐☑]\s*"""),
        Regex("""^(?:[Tt][Oo][Dd][Oo])[:：]\s*"""),
        Regex("""^待办[:：]\s*"""),
        Regex("""^\(\s*\d{1,2}\s*\)\s*"""),
        Regex("""^[（(]\s*[\d一二三四五六七八九十]{1,3}\s*[）)]\s*"""),
        Regex("""^\d{1,2}[.、)]\s*(?!\d)"""),
        Regex("""^\d{1,2}、\s*"""),
    )

    /** 句首连接词/引导词：切句后残留的「然后」「最后」「记得」这类词不进标题。 */
    private val FILLERS = Regex(
        """^(?:然后|接下来|接着|随后|其次|最后|还有|另外|此外|并且|同时|以及|顺便|再|""" +
            """记得|别忘了|别忘记|请|麻烦)\s*""",
    )

    private const val TITLE_EDGE = " 　，。；;、,.:：!！?？-*+·•…—–"

    // ------------------------------------------------------------ 主流程

    /**
     * 从正文里抽待办。句子级切分 + 标记/动作词/日期三选一命中。
     *
     * 命中口径（audit15b P1-3/4）：
     * - 显式列表项（复选框/圆点/序号/TODO）全收；
     * - 有动作词、或有具体时刻（HH:mm、或「下午三点」这类带日期的时刻）、或有**显式日历日期**
     *   （2026-12-03 / 12月3日 / 12/3）才算；
     * - 「今天/明天/下午/晚上」这种纯相对词**单独出现不算**——否则「今天的会议记录如下」
     *   「晚上一起吃饭」都会被提成待办，还会挤掉真正的待办。
     *
     * 先全部收集、按置信度排序，最后才截断 [MAX_ITEMS] 条：否则前 12 句弱命中会把后面
     * 真正带复选框的待办挤掉。
     *
     * @param now 当前时刻（毫秒），日期解析全部基于它
     */
    fun extract(text: String, now: Long): List<RuleTodo> {
        if (text.isBlank()) return emptyList()
        val ranked = LinkedHashMap<String, Ranked>() // 按标题去重（保留位置），记最高置信度
        for (rawLine in text.split('\n')) {
            val line = rawLine.trim().trimStart('\uFEFF')
            if (line.isEmpty() || line.startsWith("#")) continue // Markdown 标题不是待办
            val stripped = stripMarkers(line)
            if (stripped.body.isBlank()) continue
            for (segment in splitSentences(stripped.body, stripped.marked)) {
                val cleaned = cleanTitle(segment)
                if (cleaned.length < 2) continue
                val strength = dateStrength(cleaned)
                val hit = actionHit(cleaned, stripped.marked, strength != DateStrength.NONE)
                val clock = hasClock(cleaned)
                if (!stripped.marked && !hit.any && !clock && strength != DateStrength.STRONG) continue

                val title = if (cleaned.length > MAX_TITLE) cleaned.take(MAX_TITLE).trim() else cleaned
                if (title.length < 2) continue
                val score = when {
                    stripped.marked -> 3 // 复选框 / 列表标记
                    hit.atStart -> 2 // 句首动作词
                    hit.any -> 1 // 日期 + 动作词等中等命中
                    else -> 0 // 显式日期/时刻单独出现这类弱命中
                }
                val candidate = RuleTodo(title, parseDue(cleaned, now), priorityOf(cleaned))
                val prev = ranked[title]
                // LinkedHashMap 覆盖已有 key 不会改变位置，同分排序就是原文顺序
                if (prev == null) ranked[title] = Ranked(candidate, score)
                else if (score > prev.score) ranked[title] = Ranked(candidate, score)
            }
        }
        return ranked.values.sortedByDescending { it.score }.take(MAX_ITEMS).map { it.todo }
    }

    /** 抽取过程中的候选：置信度用于「先排序再截断」。 */
    private class Ranked(val todo: RuleTodo, val score: Int)

    /**
     * 把外部来源（AI）的标题按本地规则清洗并截断到 40 字，空串表示这条不合格。
     * 让 AI 路径与本地路径的标题口径一致（AI 原来自己 take(60)）。
     */
    fun normalizeTitle(raw: String): String {
        // 模型偶尔把多条塞进一个 title：只取第一行，别让换行进到待办标题里
        val firstLine = raw.lineSequence().firstOrNull { it.isNotBlank() } ?: return ""
        val cleaned = cleanTitle(firstLine)
        return if (cleaned.length > MAX_TITLE) cleaned.take(MAX_TITLE).trim() else cleaned
    }

    // ------------------------------------------------------------ 切分与清洗

    private class Stripped(val body: String, val marked: Boolean)

    private fun stripMarkers(line: String): Stripped {
        var s = line
        var marked = false

        val box = CHECKBOX.find(s)
        if (box != null) {
            val state = box.groupValues[1]
            s = s.substring(box.range.last + 1)
            // `- [x]` 已经做完，再提成待办会让用户每次提取都重复添加
            if (state.equals("x", true)) return Stripped("", true)
            marked = true
        }
        for (re in LIST_PREFIX) {
            val m = re.find(s) ?: continue
            s = s.substring(m.range.last + 1)
            marked = true
        }
        return Stripped(s.trim(), marked)
    }

    /**
     * 一行切成多句。逗号、句号、分号、问号感叹号都算断句。
     *
     * `、` 只在**非列表行**里当分句符：散文里它是分句（「今天先读完，然后整理、最后总结」），
     * 列表项里它多是同类枚举（`- 买牛奶、鸡蛋`），切开会把一件事拆成三件。
     */
    private fun splitSentences(body: String, marked: Boolean): List<String> {
        val seps = if (marked) "，。；;！？!?," else "，。；;！？!?、"
        val out = ArrayList<String>()
        val buf = StringBuilder()
        for (ch in body) {
            if (seps.indexOf(ch) >= 0) {
                if (buf.isNotBlank()) out.add(buf.toString())
                buf.setLength(0)
            } else {
                buf.append(ch)
            }
        }
        if (buf.isNotBlank()) out.add(buf.toString())
        return out
    }

    /** 去标记 / 序号 / 句首连接词 / 首尾标点。 */
    private fun cleanTitle(raw: String): String {
        var s = raw.trim()
        var guard = 0
        while (guard++ < 4) {
            val before = s
            for (re in LIST_PREFIX) s = re.replace(s, "")
            s = FILLERS.replace(s, "")
            s = s.trim().trimStart(*TITLE_EDGE.toCharArray())
            if (s == before) break
        }
        return s.trim().trimEnd(*TITLE_EDGE.toCharArray()).trim()
    }

    private fun actionHit(text: String, marked: Boolean, hasDate: Boolean): ActionHit {
        if (text.isEmpty()) return ActionHit(false, false)
        var any = false
        var atStart = false
        for (word in ACTION_WORDS) {
            var from = 0
            while (true) {
                val idx = text.indexOf(word, from)
                if (idx < 0) break
                from = idx + 1
                if (word.length > 1) {
                    any = true
                    if (idx == 0 || isClauseStart(text, idx)) atStart = true
                    continue
                }
                // 单字动词最容易误伤（「交流」的「交」、「带走」的「带」）：
                // 只有在句首/冒号后，或与列表标记、日期同时出现时才算命中
                if (isFakeSingle(text, idx)) continue
                if (idx == 0 || isClauseStart(text, idx)) {
                    any = true
                    atStart = true
                } else if (marked || hasDate) {
                    any = true
                }
            }
        }
        return ActionHit(any, atStart)
    }

    /** 动作词命中的两个维度：是否命中、是否出现在句首（置信度更高）。 */
    private class ActionHit(val any: Boolean, val atStart: Boolean)

    /** 「紧急：交报告」这种冒号后的内容相当于新的小句，按句首算。 */
    private fun isClauseStart(text: String, idx: Int): Boolean =
        idx > 0 && (text[idx - 1] == '：' || text[idx - 1] == ':')

    /** 「重要/主要/只要/要么/必要」里的「要」不是祈使动词。 */
    private fun isFakeSingle(text: String, idx: Int): Boolean {
        if (idx <= 0) return false
        return when (text[idx - 1]) {
            '重', '主', '只', '么', '必' -> true
            else -> false
        }
    }

    private fun priorityOf(text: String): Int {
        val t = text.lowercase()
        if (PRIORITY_HIGH.any { t.contains(it) }) return 2
        if (PRIORITY_LOW.any { t.contains(it) }) return 1
        return 0
    }

    // ------------------------------------------------------------ 日期

    /** 相对日：词组 → 天数偏移。**必须长的在前**（「大后天」要先于「后天」命中）。 */
    private val RELATIVE_DAYS = listOf(
        "大后天" to 3, "后天" to 2, "明天" to 1, "明日" to 1, "明早" to 1, "明晚" to 1,
        "今天" to 0, "今日" to 0, "今晚" to 0, "今早" to 0,
    )

    /** 相对日自带的时段（「明早八点」→ 8 点，「今晚八点」→ 20 点）。 */
    private val RELATIVE_PERIOD = mapOf(
        "明早" to "早上", "明晚" to "晚上", "今早" to "早上", "今晚" to "晚上",
    )

    private val WEEK = Regex("""(下周|下星期|这周|本周|这星期|周|星期)([一二三四五六日天])""")

    private val PERIOD_ORDER = listOf("凌晨", "早上", "上午", "中午", "下午", "傍晚", "晚上", "夜里")

    private val PERIOD_DEFAULT_HOUR = mapOf(
        "凌晨" to 6, "早上" to 8, "上午" to 9, "中午" to 12,
        "下午" to 15, "傍晚" to 18, "晚上" to 20, "夜里" to 20,
    )

    private val CLOCK = Regex("""(?<!\d)(\d{1,2})[:：](\d{2})(?!\d)""")

    private val CN_HOUR = Regex("""(?:(\d{1,2})|([零一二两三四五六七八九十]{1,3}))\s*[点时]""")

    private val CN_MINUTE = Regex("""^\s*(半|一刻|三刻|\d{1,2})\s*分?""")

    private val ISO_DATE = Regex("""(\d{4})[-/](\d{1,2})[-/](\d{1,2})""")
    private val CN_MONTH_DAY = Regex("""(\d{1,2})\s*月\s*(\d{1,2})\s*[日号]""")
    private val SLASH_MONTH_DAY = Regex("""(?<![\d/:：])(\d{1,2})/(\d{1,2})(?![\d/])""")

    /** 日期的「强弱」：显式日历日期能单独成条，纯相对词只用于配合动作词/时刻。 */
    private enum class DateStrength { NONE, WEAK, STRONG }

    private fun dateStrength(text: String): DateStrength = when {
        ISO_DATE.containsMatchIn(text) || CN_MONTH_DAY.containsMatchIn(text) ||
            SLASH_MONTH_DAY.containsMatchIn(text) -> DateStrength.STRONG
        WEEK.containsMatchIn(text) || RELATIVE_DAYS.any { text.contains(it.first) } ||
            PERIOD_ORDER.any { text.contains(it) } -> DateStrength.WEAK
        else -> DateStrength.NONE
    }

    /**
     * 句子里是否有「具体时刻」。
     *
     * `HH:mm` 最明确；「三点」这种中文时刻必须同时带日期/时段词才算 —— 否则散文里的
     * 「这一点很重要」「有一点累」会被当成 1 点钟，直接误命中。
     */
    private fun hasClock(text: String): Boolean =
        CLOCK.containsMatchIn(text) ||
            (CN_HOUR.containsMatchIn(text) && dateStrength(text) != DateStrength.NONE)

    /**
     * 从一句话里解析截止时间。返回 0 表示「没有日期」。
     *
     * 优先级：`yyyy-MM-dd` > `M月D日` > `M/D` > 相对日 > 周X；时刻优先 `HH:mm`，
     * 其次「下午三点/晚上八点半」。只有日期没时刻 → 当天 23:59（与全 App 口径一致）。
     */
    fun parseDue(text: String, now: Long): Long {
        if (text.isBlank()) return 0L
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        var hasDay = false
        var rolloverYear = false // M月D日/M/D 没写年份：已经过去的日期顺延到明年
        var adjustPeriod: String? = null
        var hour = -1
        var minute = 0

        // 换月/换年时先把 DAY_OF_MONTH 归 1，否则「今天 31 号 + 2月」会先被 Calendar 归一到 3 月
        val iso = ISO_DATE.find(text)
        val cnMd = if (iso == null) CN_MONTH_DAY.find(text) else null
        val slashMd = if (iso == null && cnMd == null) SLASH_MONTH_DAY.find(text) else null

        if (iso != null) {
            val y = iso.groupValues[1].toIntOrNull()
            val mo = iso.groupValues[2].toIntOrNull()
            val d = iso.groupValues[3].toIntOrNull()
            if (y != null && mo != null && d != null && mo in 1..12 && d in 1..31) {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.YEAR, y)
                cal.set(Calendar.MONTH, mo - 1)
                cal.set(Calendar.DAY_OF_MONTH, d)
                hasDay = true
            }
        } else if (cnMd != null || slashMd != null) {
            val m = cnMd ?: slashMd!!
            val mo = m.groupValues[1].toIntOrNull()
            val d = m.groupValues[2].toIntOrNull()
            if (mo != null && d != null && mo in 1..12 && d in 1..31) {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.MONTH, mo - 1)
                cal.set(Calendar.DAY_OF_MONTH, d)
                hasDay = true
                rolloverYear = true
            }
        }

        if (!hasDay) {
            val rel = RELATIVE_DAYS.firstOrNull { text.contains(it.first) }
            if (rel != null) {
                cal.add(Calendar.DAY_OF_YEAR, rel.second)
                hasDay = true
                adjustPeriod = RELATIVE_PERIOD[rel.first]
            } else {
                val wk = WEEK.find(text)
                if (wk != null) {
                    val delta = weekDelta(wk.groupValues[1], wk.groupValues[2], cal)
                    if (delta != null) {
                        cal.add(Calendar.DAY_OF_YEAR, delta)
                        hasDay = true
                    }
                }
            }
        }

        // 时段词：显式写的优先于相对日自带的（「明早」+「下午」这种矛盾写法听显式的）
        val scanned = PERIOD_ORDER.firstOrNull { text.contains(it) }
        if (scanned != null) adjustPeriod = scanned

        // 时刻 1：HH:mm
        val clock = CLOCK.find(text)
        if (clock != null) {
            val h = clock.groupValues[1].toIntOrNull()
            val m = clock.groupValues[2].toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) {
                hour = h
                minute = m
            }
        }
        // 时刻 2：「三点 / 下午三点半 / 15点」
        if (hour < 0) {
            val cn = CN_HOUR.find(text)
            if (cn != null) {
                val raw = if (cn.groupValues[1].isNotEmpty()) {
                    cn.groupValues[1].toIntOrNull()
                } else {
                    cnToInt(cn.groupValues[2])
                }
                if (raw != null && raw in 0..23) {
                    hour = applyPeriod(raw, adjustPeriod)
                    val tail = text.substring(cn.range.last + 1)
                    minute = minutesOf(tail)
                }
            }
        }
        // 只有时段词没有点数：「明天下午开会」→ 15 点，「下午开会」→ 今天 15 点
        if (hour < 0) {
            val def = scanned?.let { PERIOD_DEFAULT_HOUR[it] }
            if (def != null) {
                hour = def
                minute = 0
            }
        }

        if (!hasDay && hour < 0) return 0L
        if (hour < 0) {
            hour = 23
            minute = 59
        }

        // 只写了月日、且今年已经过去 → 顺延到明年（12 月的笔记写「1月5日」通常是明年）
        if (rolloverYear) {
            cal.set(Calendar.HOUR_OF_DAY, hour)
            cal.set(Calendar.MINUTE, minute)
            val todayStart = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            if (cal.timeInMillis < todayStart) cal.add(Calendar.YEAR, 1)
        }

        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        return cal.timeInMillis
    }

    /** 12 小时制 → 24 小时制：「下午三点」= 15 点，「凌晨十二点」= 0 点。 */
    private fun applyPeriod(hour: Int, period: String?): Int {
        if (period == null) return hour
        return when (period) {
            "下午", "傍晚", "晚上", "夜里" -> if (hour < 12) hour + 12 else hour
            "中午" -> if (hour < 11) hour + 12 else hour
            "凌晨" -> if (hour == 12) 0 else hour
            else -> hour
        }
    }

    private fun minutesOf(tail: String): Int {
        val m = CN_MINUTE.find(tail) ?: return 0
        return when (val raw = m.groupValues[1]) {
            "半" -> 30
            "一刻" -> 15
            "三刻" -> 45
            else -> (raw.toIntOrNull() ?: 0).coerceIn(0, 59)
        }
    }

    /**
     * 「周X」的偏移天数。
     * `下周三` 严格按**下一个自然周**算（今天周日说「下周一」是明天，说「下周五」是 +5 天），
     * `下周三` 在周三当天说才是 +7 —— 这是中文「下周」最不容易引起歧义的解释。
     */
    private fun weekDelta(prefix: String, dayChar: String, cal: Calendar): Int? {
        val target = "一二三四五六日".indexOf(if (dayChar == "天") "日" else dayChar)
        if (target < 0) return null
        // Calendar 里周日 = 1；换算成「周一 = 0」的序号
        val dowMon = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
        return if (prefix == "下周" || prefix == "下星期") {
            (7 - dowMon) + target
        } else {
            (target - dowMon + 7) % 7
        }
    }

    /** 中文数字：一~二十三（「十二点」「十点半」）。 */
    private fun cnToInt(raw: String): Int? {
        if (raw.isEmpty()) return null
        val digits = mapOf(
            '零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5,
            '六' to 6, '七' to 7, '八' to 8, '九' to 9,
        )
        var total = 0
        var pending = 0
        for (ch in raw) {
            when {
                ch == '十' -> {
                    total += (if (pending == 0) 1 else pending) * 10
                    pending = 0
                }
                digits.containsKey(ch) -> pending = digits.getValue(ch)
                else -> return null
            }
        }
        return total + pending
    }
}
