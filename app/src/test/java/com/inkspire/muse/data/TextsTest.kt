package com.inkspire.muse.data

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

class TextsTest {

    @Test
    fun previewFlattensWhitespaceAndEllipsizes() {
        assertEquals("a b c", Texts.preview("a\n\nb   c", 10))
        assertEquals("abc…", Texts.preview("abcdef", 3))
    }

    @Test
    fun countIgnoresWhitespace() {
        assertEquals(3, Texts.count("a b\nc"))
    }

    @Test
    fun dueLabelsTodayTomorrowAndOverdue() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val today = now + 2 * 60 * 60 * 1000L
        val tomorrow = now + 30 * 60 * 60 * 1000L
        val yesterday = now - 26 * 60 * 60 * 1000L
        assertEquals("今天", Texts.due(today, now))
        assertEquals("明天", Texts.due(tomorrow, now))
        assertEquals("已逾期", Texts.due(yesterday, now))
        assertEquals("", Texts.due(0L, now))
    }

    /** 小组件 due 槽：今天给时刻，今年内给 M/d，跨年补两位年。 */
    @Test
    fun dueCompactUsesTimeForTodayAndMonthDayWithinYear() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, 3)
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val todayAt15 = (cal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 15) }.timeInMillis
        val dec28 = (cal.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 28)
            set(Calendar.HOUR_OF_DAY, 9)
        }.timeInMillis
        assertEquals("15:00", Texts.dueCompact(todayAt15, now))
        assertEquals("12/28", Texts.dueCompact(dec28, now))
        assertEquals("", Texts.dueCompact(0L, now))
    }

    @Test
    fun dueCompactAddsTwoDigitYearAcrossYearBoundary() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, 3)
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val jan5 = (cal.clone() as Calendar).apply {
            set(Calendar.YEAR, 2027)
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 5)
        }.timeInMillis
        assertEquals("27/1/5", Texts.dueCompact(jan5, now))
    }
}
