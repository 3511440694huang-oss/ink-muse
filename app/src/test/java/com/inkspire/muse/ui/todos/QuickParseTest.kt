package com.inkspire.muse.ui.todos

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickParseTest {

    private fun baseNow(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 9)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun plainTitleHasNoDueDate() {
        val parsed = QuickParse.parse("写周报", baseNow())
        assertEquals("写周报", parsed.title)
        assertEquals(0L, parsed.dueAt)
    }

    @Test
    fun tomorrowWithTimeKeepsHour() {
        val parsed = QuickParse.parse("明天下午3点 开会", baseNow())
        assertEquals("开会", parsed.title)
        assertTrue(parsed.hasTime)
        val cal = Calendar.getInstance().apply { timeInMillis = parsed.dueAt }
        assertEquals(15, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
        val expectedDay = Calendar.getInstance().apply {
            timeInMillis = baseNow()
            add(Calendar.DAY_OF_YEAR, 1)
        }
        assertEquals(expectedDay.get(Calendar.DAY_OF_YEAR), cal.get(Calendar.DAY_OF_YEAR))
    }

    @Test
    fun todayWithoutTimeDefaultsToEndOfDay() {
        val parsed = QuickParse.parse("今天 买牛奶", baseNow())
        assertEquals("买牛奶", parsed.title)
        val cal = Calendar.getInstance().apply { timeInMillis = parsed.dueAt }
        assertEquals(23, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(59, cal.get(Calendar.MINUTE))
    }

    @Test
    fun nextMondayIsMonday() {
        val parsed = QuickParse.parse("下周一 交报告", baseNow())
        assertEquals("交报告", parsed.title)
        val cal = Calendar.getInstance().apply { timeInMillis = parsed.dueAt }
        assertEquals(Calendar.MONDAY, cal.get(Calendar.DAY_OF_WEEK))
    }

    @Test
    fun monthDayIsParsed() {
        val parsed = QuickParse.parse("3月5号 还书", baseNow())
        val cal = Calendar.getInstance().apply { timeInMillis = parsed.dueAt }
        assertEquals(Calendar.MARCH, cal.get(Calendar.MONTH))
        assertEquals(5, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun emptyInputReturnsEmpty() {
        assertEquals("", QuickParse.parse("   ").title)
    }
}
