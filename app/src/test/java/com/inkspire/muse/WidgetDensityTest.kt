package com.inkspire.muse

import com.inkspire.muse.widget.WidgetDensity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 待办小组件密度：32dp 行 + 8dp 内边距 + 32dp header。
 *
 * 纯 JVM 单测，不碰 Android / org.json —— 行数数学全部在 [WidgetDensity] 里。
 */
class WidgetDensityTest {

    @Test
    fun headerOnlyFrom150dpUp() {
        assertFalse(WidgetDensity.showHeader(120))
        assertFalse(WidgetDensity.showHeader(149))
        assertTrue(WidgetDensity.showHeader(150))
        assertTrue(WidgetDensity.showHeader(180))
        // 宿主还没上报尺寸（0 / 负数）时按常规尺寸带 header
        assertTrue(WidgetDensity.showHeader(0))
        assertTrue(WidgetDensity.showHeader(-1))
    }

    @Test
    fun rowCountsAtContractHeights() {
        // 120/130/140 不带 header；150 起带 32dp header。
        // 旧实现 180dp 只有 2 行（上下 12dp padding + 48dp header + 48dp 行）。
        val expected = linkedMapOf(
            120 to 3,
            130 to 3,
            140 to 4,
            150 to 3,
            170 to 4,
            180 to 4,
            200 to 5,
            230 to 5,
            280 to 7,
            320 to 8,
        )
        expected.forEach { (heightDp, rows) ->
            assertEquals("height=${heightDp}dp", rows, WidgetDensity.rows(heightDp))
        }
    }

    @Test
    fun twoByTwoShowsAtLeastFourRows() {
        // 契约硬要求：2×2（启动器上报 170–180dp）≥ 4 行，150dp ≥ 3 行，130dp ≥ 2 行。
        assertTrue(WidgetDensity.rows(170) >= 4)
        assertTrue(WidgetDensity.rows(180) >= 4)
        assertTrue(WidgetDensity.rows(150) >= 3)
        assertTrue(WidgetDensity.rows(130) >= 2)
    }

    @Test
    fun denserThanLegacyDensity() {
        val legacyRows = (180 - 24 - 48) / 48 // 旧公式：(高度 - 上下 12dp - 48dp header) / 48dp 行
        assertEquals(2, legacyRows)
        assertTrue(WidgetDensity.rows(180) > legacyRows)
        assertTrue(WidgetDensity.rows(170) > legacyRows)
    }

    @Test
    fun unknownHeightFallsBackToFourRows() {
        assertEquals(4, WidgetDensity.rows(0))
        assertEquals(4, WidgetDensity.rows(-1))
        assertEquals(4, WidgetDensity.rows(-320))
        assertEquals(4, WidgetDensity.rowsForTodo(0))
    }

    @Test
    fun rowsAlwaysStayWithinSlots() {
        for (heightDp in -50..800) {
            val rows = WidgetDensity.rows(heightDp)
            assertTrue("height=${heightDp}dp rows=$rows", rows in 1..8)
        }
        // 超小 / 超大高度都不越界
        assertEquals(1, WidgetDensity.rows(1))
        assertEquals(1, WidgetDensity.rows(40))
        assertEquals(8, WidgetDensity.rows(1000))
    }

    @Test
    fun v31InsetCapCostsARowIfLeftAt16dp() {
        // ROOT_PAD_MAX_DP 从 16 压到 8 的原因：170dp 的 2×2 经不起 16dp 顶部内边距，
        // 8 + 32(header) + 4×32(行) = 168dp 刚好落在 170dp 里。
        assertEquals(4, WidgetDensity.rows(170, padTopDp = 8))
        assertEquals(3, WidgetDensity.rows(170, padTopDp = 16))
    }

    @Test
    fun rowsForTodoMatchesRows() {
        assertEquals(WidgetDensity.rows(180), WidgetDensity.rowsForTodo(180))
        assertEquals(WidgetDensity.rows(230), WidgetDensity.rowsForTodo(230))
        assertEquals(4, WidgetDensity.rowsForTodo(180, padBottomDp = 0))
    }
}
