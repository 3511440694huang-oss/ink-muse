package com.inkspire.muse.ui.notes

import com.inkspire.muse.data.Note

/**
 * 每日回顾的纯逻辑（不依赖 Android，可直接单测）。
 *
 * 目标：每天从「旧笔记」里挑几篇让人回看，别让笔记只进不出。
 * 规则（契约 §2）：排除回收站与归档；排除最近 [DEFAULT_MIN_AGE_DAYS] 天内改过的；
 * 同一天、同一批（[round]）结果稳定；「换一批」能换到不同的几篇。
 *
 * 为什么要自己算 dayKey：`System.currentTimeMillis() / 86400000` 是 UTC 日界，在东八区要早上 8 点才翻篇，
 * 「今天」会在上班中间突然变化。这里按本地日历取年+年内第几天，跨零点才变。
 */
object DailyReview {

    const val DEFAULT_COUNT = 3
    const val DEFAULT_MIN_AGE_DAYS = 2

    private const val DAY_MS = 86_400_000L
    private const val DAY_FACTOR = 31L

    /** 本地自然日序号（年 × 1000 + 一年中的第几天）：同一个自然日返回同一个值。 */
    fun dayKey(now: Long = System.currentTimeMillis()): Int {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = now
        return cal.get(java.util.Calendar.YEAR) * 1000 + cal.get(java.util.Calendar.DAY_OF_YEAR)
    }

    /**
     * 可以回顾的旧笔记：不在回收站、未归档，且距上次更新至少 [minAgeDays] 天。
     * 顺序沿用传入列表（调用方通常已经按更新时间排过），本函数不排序。
     */
    fun eligible(
        notes: List<Note>,
        minAgeDays: Int = DEFAULT_MIN_AGE_DAYS,
        now: Long = System.currentTimeMillis(),
    ): List<Note> {
        val minAgeMs = minAgeDays.coerceAtLeast(0).toLong() * DAY_MS
        return notes.filter { note ->
            note.trashedAt <= 0L && !note.archived && now - note.updatedAt >= minAgeMs
        }
    }

    /**
     * 稳定洗牌后取一批。
     *
     * 排序种子沿用契约公式的骨架：`(dayKey * 31) * 31 + id.hashCode()`，
     * 保证同一天、同一批笔记顺序不变（与传入顺序无关）。
     *
     * 契约里 `round * 7919` 这一项对每篇笔记是**同一个常数**，加进排序键不会改变任何两篇的相对顺序，
     * 直接按它排序会导致每一轮结果完全一样。所以这里把 round 当作「按批挪窗口」：
     * round=0 取洗牌后的第 1..count 篇，round=1 取下一批，池子不足一批就回绕。
     * 这样不同 round 一定不同（池子 > count 时），而且每一篇旧笔记都会被翻到。
     *
     * @return 最多 [count] 篇；不足 [count] 篇返回全部；一篇都没有返回空列表。
     */
    fun pick(
        notes: List<Note>,
        dayKey: Int,
        round: Int = 0,
        count: Int = DEFAULT_COUNT,
        minAgeDays: Int = DEFAULT_MIN_AGE_DAYS,
        now: Long = System.currentTimeMillis(),
    ): List<Note> {
        if (count <= 0) return emptyList()
        val pool = eligible(notes, minAgeDays, now)
        if (pool.isEmpty()) return emptyList()
        val ordered = pool.sortedWith(
            compareBy<Note> { shuffledKey(it, dayKey) }.thenBy { it.id },
        )
        if (ordered.size <= count) return ordered
        // 纯算术取模：Math.floorMod(long, long) 是 API 24 才有的方法，
        // minSdk 23 上走到这一行会 NoSuchMethodError（池子 ≤3 篇时恰好不经过，更难发现）。
        val size = ordered.size.toLong()
        val shift = round.toLong() * count.toLong()
        val start = ((shift % size + size) % size).toInt()
        return List(count) { offset -> ordered[(start + offset) % ordered.size] }
    }

    /**
     * 「换一批」是否还有别的可挑：可回顾池子大于一批才有意义。
     * 池子 ≤ [count] 时 UI 应把「换一批」置灰，避免点下去只是同一批重播动画。
     */
    fun canShuffle(
        notes: List<Note>,
        count: Int = DEFAULT_COUNT,
        minAgeDays: Int = DEFAULT_MIN_AGE_DAYS,
        now: Long = System.currentTimeMillis(),
    ): Boolean = count > 0 && eligible(notes, minAgeDays, now).size > count

    /** 当日的洗牌键：契约公式的骨架（round 项见 [pick] 注释，放到窗口偏移里）。 */
    private fun shuffledKey(note: Note, dayKey: Int): Long =
        (dayKey.toLong() * DAY_FACTOR) * DAY_FACTOR + note.id.hashCode().toLong()
}
