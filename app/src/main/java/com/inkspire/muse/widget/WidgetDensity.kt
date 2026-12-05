package com.inkspire.muse.widget

/**
 * 待办小组件的密度数学：纯 Kotlin（不 import Android），单测见 WidgetDensityTest。
 *
 * 1.5.0 用户口径：「2×2 只显示 2 行、字大」。方案是不动组件尺寸，把行从 48dp 压到 32dp、
 * 标题 13sp → 12sp，让同样的宿主高度塞下更多行。这里的数字必须与 res/layout/widget_todo.xml
 * 保持一致：布局里 header / 行 / 勾选盘都是 32dp，根 padding 8dp；本对象只负责算「能放几行」。
 */
object WidgetDensity {

    /** 布局里 row_0..7 / check_0..7 的固定高度（dp）。 */
    const val ROW_DP = 32

    /** 布局里 header_row 的固定高度（dp）。 */
    const val HEADER_DP = 32

    /** 布局根节点 padding（dp）；31+ 的内边距上限也压到它，见 WidgetRender.rootInsetDp。 */
    const val PAD_DP = 8

    /**
     * 2×2 及以上才显示 header（标题 / 筛选 / ＋）。
     * 低于 150dp 时 header 会把仅剩的 1–2 行待办挤没，所以 150dp 起才显示；
     * 150dp 恰好是 8 + 32(header) + 3×32 行 + 余量的水平。
     * heightDp <= 0（宿主还没上报尺寸）当作常规尺寸，带 header。
     */
    fun showHeader(heightDp: Int): Boolean = heightDp <= 0 || heightDp >= 150

    /**
     * 按可用高度算能显示几行待办，结果恒定在 1..8（布局只有 8 个槽位）。
     *
     * 公式：`(heightDp - padTopDp - padBottomDp - header) / ROW_DP`（整除，向下取整）。
     *
     * 两个刻意的取舍：
     * 1. 高度拿不到（heightDp <= 0）时不猜，固定 4 行——4 行是 2×2 的典型容量，
     *    多了会裁、少了浪费。
     * 2. [padBottomDp] 默认 0：底部 8dp 只是视觉留白，不参与行数预算，最后一行可以压进留白。
     *    若把底部 8dp 也算进去，170dp（部分启动器上报的 2×2 高度）只有
     *    (170 - 8 - 8 - 32) / 32 = 3 行，与契约「170dp / 180dp ≥ 4 行」冲突；而 4 行在
     *    170dp 下结束于 8 + 32 + 128 = 168dp，仍在视图内，只是吃掉 6dp 留白。
     *    用留白换一行，符合用户「多显示几条」的诉求；需要保底留白时由调用方显式传入。
     */
    fun rows(
        heightDp: Int,
        padTopDp: Int = PAD_DP,
        padBottomDp: Int = 0,
        hasHeader: Boolean = showHeader(heightDp),
    ): Int {
        if (heightDp <= 0) return 4
        val headerDp = if (hasHeader) HEADER_DP else 0
        return ((heightDp - padTopDp - padBottomDp - headerDp) / ROW_DP).coerceIn(1, 8)
    }

    /**
     * 待办组件的行数入口（契约 §6 的命名）：顶部固定按布局的 8dp 算，底部预算交给调用方。
     * 渲染侧只调本对象，别在 WidgetRender 里再写一遍行数公式。
     */
    fun rowsForTodo(
        heightDp: Int,
        padBottomDp: Int = 0,
        hasHeader: Boolean = showHeader(heightDp),
    ): Int = rows(heightDp, PAD_DP, padBottomDp, hasHeader)
}
