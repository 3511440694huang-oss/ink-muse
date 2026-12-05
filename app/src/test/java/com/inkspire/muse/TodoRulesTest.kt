package com.inkspire.muse

import com.inkspire.muse.llm.TodoRules
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 本地待办规则的单测（纯 JVM，只依赖 java.util.Calendar）。
 *
 * 固定「现在」= 2026-12-03 10:00（周四），所有日期断言都不受跑测时间影响。
 * 前 8 个用例是契约 §4.2 点名必须过的例子，后面是边界。
 */
class TodoRulesTest {

    private fun at(y: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(y, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun cal(ts: Long): Calendar = Calendar.getInstance().apply { timeInMillis = ts }

    /** 2026-12-03 10:00，周四。 */
    private val now = at(2026, 12, 3, 10, 0)

    // ---------------------------------------------------------- 契约点名例子

    @Test
    fun checkboxBecomesTodo() {
        val items = TodoRules.extract("- [ ] 买牛奶", now)
        assertEquals(1, items.size)
        assertEquals("买牛奶", items[0].title)
        assertEquals(0L, items[0].dueAt)
    }

    @Test
    fun numberedItemKeepsFridayDue() {
        val items = TodoRules.extract("1. 周五前把报告发给王老师", now)
        assertEquals(1, items.size)
        assertEquals("周五前把报告发给王老师", items[0].title)
        val due = cal(items[0].dueAt)
        assertEquals(Calendar.FRIDAY, due.get(Calendar.DAY_OF_WEEK))
        assertEquals(4, due.get(Calendar.DAY_OF_MONTH)) // 本周五 = 12-04
        assertEquals(23, due.get(Calendar.HOUR_OF_DAY))
        assertEquals(59, due.get(Calendar.MINUTE))
    }

    @Test
    fun tomorrowAfternoonThreeMeansFifteenOClock() {
        val items = TodoRules.extract("明天下午三点开组会", now)
        assertEquals(1, items.size)
        assertEquals("明天下午三点开组会", items[0].title)
        val due = cal(items[0].dueAt)
        assertEquals(4, due.get(Calendar.DAY_OF_MONTH))
        assertEquals(15, due.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, due.get(Calendar.MINUTE))
    }

    @Test
    fun guideWordsAreStrippedButActionKept() {
        val items = TodoRules.extract("记得给妈妈打电话", now)
        assertEquals(1, items.size)
        assertEquals("给妈妈打电话", items[0].title)
    }

    @Test
    fun nextMondayMeansMondayNextWeek() {
        val items = TodoRules.extract("下周一交实验报告", now)
        assertEquals(1, items.size)
        val due = cal(items[0].dueAt)
        assertEquals(Calendar.MONDAY, due.get(Calendar.DAY_OF_WEEK))
        assertEquals(7, due.get(Calendar.DAY_OF_MONTH)) // 12-07
        assertTrue(due.timeInMillis > now)
    }

    @Test
    fun proseSentenceSplitsIntoThreeTodos() {
        val items = TodoRules.extract("今天先把第三章读完，然后整理笔记，最后写一段总结", now)
        assertEquals(3, items.size)
        // 句首动作词（整理/写）置信度高于「日期 + 句中动词」，所以排前面
        assertEquals(listOf("整理笔记", "写一段总结", "今天先把第三章读完"), items.map { it.title })
    }

    @Test
    fun starBulletIsRecognised() {
        val items = TodoRules.extract("* 取快递", now)
        assertEquals(1, items.size)
        assertEquals("取快递", items[0].title)
    }

    @Test
    fun todoPrefixIsRecognised() {
        val items = TodoRules.extract("TODO: 续费域名", now)
        assertEquals(1, items.size)
        assertEquals("续费域名", items[0].title)
    }

    // ---------------------------------------------------------- 切分 / 清洗

    @Test
    fun otherMarkersAreRecognised() {
        assertEquals(listOf("交水费"), TodoRules.extract("□ 交水费", now).map { it.title })
        assertEquals(listOf("拿快递"), TodoRules.extract("(1) 拿快递", now).map { it.title })
        assertEquals(listOf("预约体检"), TodoRules.extract("待办：预约体检", now).map { it.title })
        assertEquals(listOf("读论文"), TodoRules.extract("□ 读论文", now).map { it.title })
    }

    @Test
    fun doneCheckboxIsSkipped() {
        // 已经勾掉的事不该再被提成新待办
        assertTrue(TodoRules.extract("- [x] 给妈妈打电话", now).isEmpty())
    }

    @Test
    fun plainStatementWithoutActionOrDateIsIgnored() {
        assertTrue(TodoRules.extract("这本书挺好看的。", now).isEmpty())
    }

    @Test
    fun markdownHeadingIsNotTodo() {
        assertTrue(TodoRules.extract("## 明天的计划", now).isEmpty())
    }

    @Test
    fun titlesAreDedupedAndCapped() {
        val dup = TodoRules.extract("- [ ] 买牛奶\n买牛奶\n- [ ] 买牛奶", now)
        assertEquals(1, dup.size)

        val many = (1..15).joinToString("\n") { "1. 任务$it" }
        assertEquals(12, TodoRules.extract(many, now).size)

        val long = TodoRules.extract("1. " + "很长的任务描述".repeat(10), now)
        assertEquals(40, long[0].title.length)
    }

    @Test
    fun priorityIsDetected() {
        assertEquals(2, TodoRules.extract("紧急：交报告", now)[0].priority)
        assertEquals(2, TodoRules.extract("重要：确认合同", now)[0].priority)
        assertEquals(1, TodoRules.extract("有空整理旧照片", now)[0].priority)
        assertEquals(0, TodoRules.extract("- [ ] 买牛奶", now)[0].priority)
    }

    // ---------------------------------------------------------- 误提取反例（audit15b P1-3/4）

    @Test
    fun relativeDayOrPeriodAloneIsNotATodo() {
        // 纯「今天/晚上」不构成待办，否则会议记录类描述会把 12 条上限挤满
        assertTrue(TodoRules.extract("今天的会议记录如下", now).isEmpty())
        assertTrue(TodoRules.extract("晚上一起吃饭", now).isEmpty())
        // 但带具体时刻就算（否则契约必过的「明天下午三点开组会」会漏）
        assertEquals(1, TodoRules.extract("明天下午三点开组会", now).size)
        // 显式日历日期单独出现仍然算
        assertEquals(1, TodoRules.extract("3月5日 开会", now).size)
    }

    @Test
    fun commonEventPhrasesWithRelativeDayAreExtracted() {
        // 「明天开会」这类只有相对日、没有「记得/要」的口语，靠动词性事件词命中
        val meet = TodoRules.extract("明天开会", now)
        assertEquals(1, meet.size)
        assertTrue(meet[0].dueAt > now)
        assertEquals(1, TodoRules.extract("下周三面试", now).size)
        // 名词性描述（会议记录）仍然不算
        assertTrue(TodoRules.extract("今天的会议记录如下", now).isEmpty())
    }

    @Test
    fun singleCharVerbOnlyCountsAtStartOrWithDate() {
        // 「取」在句中、又没有日期/列表标记 → 不算
        assertTrue(TodoRules.extract("有空取快递", now).isEmpty())
        // 句首的「取」算
        assertEquals(listOf("取快递"), TodoRules.extract("取快递", now).map { it.title })
        // 与日期共现的「交」算
        assertEquals(1, TodoRules.extract("明天交实验报告", now).size)
        // 冒号后等同句首
        assertEquals(1, TodoRules.extract("紧急：交报告", now).size)
    }

    @Test
    fun oneSentenceWithTwoActionsIsNotSplit() {
        val items = TodoRules.extract("周五前把报告发给王老师并抄送李老师", now)
        assertEquals(1, items.size)
        assertEquals("周五前把报告发给王老师并抄送李老师", items[0].title)
    }

    @Test
    fun highConfidenceItemsSurviveTruncation() {
        // 12 条弱命中 + 末尾 1 条复选框：先排序再截断，复选框必须留下
        val body = (1..12).joinToString("\n") { "今天整理第${it}项" } + "\n- [ ] 交周报"
        val items = TodoRules.extract(body, now)
        assertEquals(12, items.size)
        assertTrue("高置信度条目被截断丢掉了", items.any { it.title == "交周报" })
    }

    @Test
    fun blankInputGivesNothing() {
        assertTrue(TodoRules.extract("", now).isEmpty())
        assertTrue(TodoRules.extract("   \n\n  ", now).isEmpty())
    }

    // ---------------------------------------------------------- 日期解析

    @Test
    fun todayAndTomorrowDefaultToEndOfDay() {
        val today = cal(TodoRules.parseDue("今天先把第三章读完", now))
        assertEquals(3, today.get(Calendar.DAY_OF_MONTH))
        assertEquals(23, today.get(Calendar.HOUR_OF_DAY))
        assertEquals(59, today.get(Calendar.MINUTE))

        val tomorrow = cal(TodoRules.parseDue("明天", now))
        assertEquals(4, tomorrow.get(Calendar.DAY_OF_MONTH))
        assertEquals(23, tomorrow.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun clockTimeKeepsHourAndMinute() {
        val due = cal(TodoRules.parseDue("15:30 开会", now))
        assertEquals(3, due.get(Calendar.DAY_OF_MONTH))
        assertEquals(15, due.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, due.get(Calendar.MINUTE))
    }

    @Test
    fun chineseHourWithPeriodIsConverted() {
        assertEquals(15, cal(TodoRules.parseDue("下午三点", now)).get(Calendar.HOUR_OF_DAY))
        val half = cal(TodoRules.parseDue("明天上午九点半", now))
        assertEquals(4, half.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, half.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, half.get(Calendar.MINUTE))
        assertEquals(20, cal(TodoRules.parseDue("晚上八点", now)).get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun monthDayRollsOverToNextYearWhenPassed() {
        // 12 月的笔记写「3月5日」通常是明年
        val next = cal(TodoRules.parseDue("3月5日 交材料", now))
        assertEquals(2027, next.get(Calendar.YEAR))
        assertEquals(Calendar.MARCH, next.get(Calendar.MONTH))
        assertEquals(5, next.get(Calendar.DAY_OF_MONTH))

        // 还没到的日子留在今年
        val thisYear = cal(TodoRules.parseDue("12月25日 圣诞节", now))
        assertEquals(2026, thisYear.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, thisYear.get(Calendar.MONTH))
    }

    @Test
    fun isoAndSlashDatesAreParsed() {
        val iso = cal(TodoRules.parseDue("2027-01-05 交初稿", now))
        assertEquals(2027, iso.get(Calendar.YEAR))
        assertEquals(Calendar.JANUARY, iso.get(Calendar.MONTH))
        assertEquals(5, iso.get(Calendar.DAY_OF_MONTH))
        assertEquals(23, iso.get(Calendar.HOUR_OF_DAY))

        val slash = cal(TodoRules.parseDue("12/25 团建", now))
        assertEquals(Calendar.DECEMBER, slash.get(Calendar.MONTH))
        assertEquals(25, slash.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun nextFridayIsInNextWeek() {
        val due = cal(TodoRules.parseDue("下周五交周报", now))
        assertEquals(Calendar.FRIDAY, due.get(Calendar.DAY_OF_WEEK))
        assertEquals(11, due.get(Calendar.DAY_OF_MONTH)) // 下周五 = 12-11
    }

    @Test
    fun noDateReturnsZero() {
        assertEquals(0L, TodoRules.parseDue("没有日期的事", now))
        assertEquals(0L, TodoRules.parseDue("", now))
    }

    @Test
    fun weekdayAliasesWork() {
        // 星期日 / 星期天 都指向周日
        val sunday = cal(TodoRules.parseDue("星期天 休息", now))
        assertEquals(Calendar.SUNDAY, sunday.get(Calendar.DAY_OF_WEEK))
        val thursday = cal(TodoRules.parseDue("周四 交实验", now))
        assertEquals(Calendar.THURSDAY, thursday.get(Calendar.DAY_OF_WEEK))
    }
}
