package com.inkspire.muse

import com.inkspire.muse.data.Note
import com.inkspire.muse.ui.notes.DailyReview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 每日回顾纯逻辑：池子边界、48h 年龄门槛、洗牌稳定性与「换一批」、回收站/归档排除、空库。
 * 纯 JVM，固定 now 与 dayKey，不读系统时间。
 */
class DailyReviewTest {

    private val now = 1_700_000_000_000L
    private val day = 86_400_000L
    private val dayKey = 2026337

    private fun note(
        id: String,
        ageDays: Long = 10,
        ageMs: Long = 0,
        trashed: Boolean = false,
        archived: Boolean = false,
    ): Note = Note(
        id = id,
        updatedAt = now - ageDays * day + ageMs,
        trashedAt = if (trashed) now - day else 0L,
        archived = archived,
    )

    private fun ids(list: List<Note>): List<String> = list.map { it.id }

    // ---------------------------------------------------------------- 池子大小

    @Test
    fun poolOfOneReturnsTheOnlyNoteForEveryRound() {
        val notes = listOf(note("only"))
        for (round in 0..3) {
            assertEquals(listOf("only"), ids(DailyReview.pick(notes, dayKey, round, now = now)))
        }
        assertFalse(DailyReview.canShuffle(notes, now = now))
    }

    @Test
    fun poolOfTwoReturnsBothForEveryRound() {
        val notes = listOf(note("a"), note("b"))
        for (round in 0..3) {
            // 不足 3 篇返回已有的；顺序由洗牌决定，但集合稳定
            assertEquals(setOf("a", "b"), ids(DailyReview.pick(notes, dayKey, round, now = now)).toSet())
            assertEquals(2, DailyReview.pick(notes, dayKey, round, now = now).size)
        }
        assertFalse(DailyReview.canShuffle(notes, now = now))
    }

    @Test
    fun poolOfThreeReturnsAllAndCannotShuffle() {
        val notes = listOf(note("a"), note("b"), note("c"))
        for (round in 0..2) {
            assertEquals(setOf("a", "b", "c"), ids(DailyReview.pick(notes, dayKey, round, now = now)).toSet())
        }
        assertFalse(DailyReview.canShuffle(notes, now = now))
    }

    @Test
    fun canShuffleOnlyWhenPoolIsBiggerThanOneBatch() {
        val four = (1..4).map { note("n$it") }
        assertTrue(DailyReview.canShuffle(four, count = 3, now = now))
        assertEquals(3, DailyReview.pick(four, dayKey, 0, now = now).size)
    }

    // ---------------------------------------------------------------- 年龄门槛

    @Test
    fun exactlyMinAgeIsIncludedButOneMillisecondNewerIsExcluded() {
        val notes = listOf(
            note("exactlyTwoDays", ageDays = 2),
            note("justUnderTwoDays", ageDays = 2, ageMs = 1),
            note("older", ageDays = 30),
        )
        val got = ids(DailyReview.pick(notes, dayKey, 0, count = 10, now = now))
        assertEquals(listOf("exactlyTwoDays", "older"), got.sorted())
    }

    @Test
    fun youngerNotesAreExcludedEvenWhenPoolWouldOtherwiseBeEmpty() {
        val notes = listOf(note("today", ageDays = 0), note("yesterday", ageDays = 1))
        assertTrue(DailyReview.pick(notes, dayKey, now = now).isEmpty())
        assertFalse(DailyReview.canShuffle(notes, now = now))
    }

    // ---------------------------------------------------------------- 排除项

    @Test
    fun trashedAndArchivedAreExcluded() {
        val notes = listOf(
            note("live"),
            note("trashed", trashed = true),
            note("archived", archived = true),
        )
        assertEquals(listOf("live"), ids(DailyReview.pick(notes, dayKey, count = 10, now = now)))
        assertFalse(DailyReview.canShuffle(notes, now = now))
    }

    @Test
    fun emptyLibraryReturnsEmpty() {
        assertTrue(DailyReview.pick(emptyList(), dayKey, now = now).isEmpty())
        assertFalse(DailyReview.canShuffle(emptyList(), now = now))
    }

    // ---------------------------------------------------------------- 稳定性 / 换一批

    @Test
    fun sameDayAndRoundIsStableRegardlessOfInputOrder() {
        val notes = (1..9).map { note("n$it") }
        val forward = ids(DailyReview.pick(notes, dayKey, round = 1, now = now))
        val backward = ids(DailyReview.pick(notes.reversed(), dayKey, round = 1, now = now))
        assertEquals(forward, backward)
        assertEquals(3, forward.size)
    }

    @Test
    fun differentRoundsGiveDifferentDisjointBatches() {
        val notes = (1..9).map { note("n$it") }
        val r0 = ids(DailyReview.pick(notes, dayKey, round = 0, now = now))
        val r1 = ids(DailyReview.pick(notes, dayKey, round = 1, now = now))
        val r2 = ids(DailyReview.pick(notes, dayKey, round = 2, now = now))
        assertNotEquals(r0, r1)
        assertNotEquals(r1, r2)
        assertNotEquals(r0, r2)
        // 9 篇分 3 批正好覆盖全部，说明「换一批」不是同一批重播
        assertEquals(9, (r0 + r1 + r2).toSet().size)
    }

    @Test
    fun negativeAndLargeRoundsDoNotCrashAndStayInBounds() {
        val notes = (1..5).map { note("n$it") }
        for (round in listOf(-7, -1, 0, 5, 99)) {
            val picked = DailyReview.pick(notes, dayKey, round, now = now)
            assertEquals(3, picked.size)
            assertEquals(3, picked.toSet().size)
        }
    }
}
