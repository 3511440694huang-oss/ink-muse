package com.inkspire.muse.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.inkspire.muse.MainActivity
import com.inkspire.muse.R
import com.inkspire.muse.data.Note
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.Texts
import com.inkspire.muse.data.TodoItem
import kotlin.math.roundToInt

/**
 * RemoteViews 渲染：单一入口按尺寸出不同密度，颜色每次注入（不依赖宿主重绘）。
 *
 * 硬约束（见 docs/proposal-widget.md §1）：只用 LinearLayout / TextView / ImageView；
 * 不用 CheckBox（minSdk 23 拿不到 setCheckBoxChecked）；所有点击 = PendingIntent；
 * 每个 PendingIntent 的 requestCode 与 data 都不同（filterEquals 不比较 extras）。
 */
object WidgetRender {

    /** 布局只有 8 个行槽位；WidgetDensity 的行数上限也是 8。 */
    private const val MAX_ROWS = 8

    /** 待办布局 widget_todo.xml 写死的内容内边距：1.5.0 随 32dp 行一起从 12dp 压到 8dp。 */
    private const val ROOT_PAD_DP = 8

    /** 底部固定 8dp：31+ 只放大其余三边；行数预算不再扣它（见 WidgetDensity.rows 的取舍说明）。 */
    private const val ROOT_PAD_BOTTOM_DP = 8

    /**
     * 31+ 内边距的上限，兼作取不到系统值时的兜底；必须 >= ROOT_PAD_DP（这里取相等，等于不再放大）。
     * 32dp 行下，170dp（部分启动器上报的 2×2 高度）只有 170 - 8 - 32 = 130dp 给行，正好 4 行；
     * 若按 Pixel 的 16dp 内圆角注入，就只剩 122dp → 掉到 3 行，正是这次要消灭的「2×2 行太少」。
     * 8dp 已足够：header 文字垂直居中在 24dp 处，早避开了 16dp 的圆角弧线。
     * 上限等于布局值 → applyRootInset 会直接返回，31+ 不再注入不同内边距（读取路径保留，
     * 将来系统内圆角变化时只改这一个常量即可）。
     */
    private const val ROOT_PAD_MAX_DP = 8

    /**
     * header 里固定宽度的控件之和：‹32 + ›32 + 筛选 32 + ＋32 = 128。
     * 少于「128 + 左右内边距」的宽度再放翻页键就会把标题挤没（＋ 也会被父布局裁掉）。
     */
    private const val HEADER_FIXED_WIDTH_DP = 128

    /** 笔记布局 widget_note_*.xml 仍是 48dp 行 / 12dp padding，1.5.0 本轮不动：
     *  用独立常量，避免待办压扁时把笔记的内边距和行数一起改出回归。 */
    private const val NOTE_PAD_DP = 12
    private const val NOTE_PAD_BOTTOM_DP = 12
    private const val NOTE_PAD_MAX_DP = 16

    private val TODO_ROWS = intArrayOf(
        R.id.row_0, R.id.row_1, R.id.row_2, R.id.row_3,
        R.id.row_4, R.id.row_5, R.id.row_6, R.id.row_7,
    )
    private val TODO_CHECKS = intArrayOf(
        R.id.check_0, R.id.check_1, R.id.check_2, R.id.check_3,
        R.id.check_4, R.id.check_5, R.id.check_6, R.id.check_7,
    )
    private val TODO_TITLES = intArrayOf(
        R.id.title_0, R.id.title_1, R.id.title_2, R.id.title_3,
        R.id.title_4, R.id.title_5, R.id.title_6, R.id.title_7,
    )
    private val TODO_DUES = intArrayOf(
        R.id.due_0, R.id.due_1, R.id.due_2, R.id.due_3,
        R.id.due_4, R.id.due_5, R.id.due_6, R.id.due_7,
    )

    private val NOTE_ROWS = intArrayOf(
        R.id.note_0, R.id.note_1, R.id.note_2, R.id.note_3,
        R.id.note_4, R.id.note_5, R.id.note_6, R.id.note_7,
    )
    private val NOTE_TITLES = intArrayOf(
        R.id.note_title_0, R.id.note_title_1, R.id.note_title_2, R.id.note_title_3,
        R.id.note_title_4, R.id.note_title_5, R.id.note_title_6, R.id.note_title_7,
    )
    private val NOTE_TIMES = intArrayOf(
        R.id.note_time_0, R.id.note_time_1, R.id.note_time_2, R.id.note_time_3,
        R.id.note_time_4, R.id.note_time_5, R.id.note_time_6, R.id.note_time_7,
    )

    // ------------------------------------------------------------------ 待办

    fun todo(context: Context, widgetId: Int, options: Bundle?): RemoteViews {
        val colors = WidgetTheme.colors(context)
        val widthDp = dimension(context, widgetId, options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, true)
        val heightDp = dimension(context, widgetId, options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, false)
        // 2×2 宽约 180dp：32dp 勾选盘 + 标题 + due 10sp 仍然挤，narrow 时隐藏 due 保标题。
        // 1.5.0 只压行高/字号、不放大组件尺寸，这条判定保持现状不动，避免 2×2 的 due 回归。
        val narrow = widthDp in 1 until 200
        val withHeader = WidgetDensity.showHeader(heightDp)
        val padDp = rootInsetDp(context)
        // 32dp 行、8dp 上留白与 header 全部交给纯函数；底部 8dp 视觉留白不进行数预算
        // （否则 170dp 的 2×2 会差 6dp 掉一行，取舍见 WidgetDensity.rows 注释）。
        val rows = WidgetDensity.rows(heightDp, padDp, padBottomDp = 0, hasHeader = withHeader)

        val savedTarget = WidgetPrefs.target(context, widgetId)
        val target = if (savedTarget == "all" || Repo.list(savedTarget) != null) savedTarget else "all"
        val todayOnly = WidgetPrefs.filter(context, widgetId) == "today"
        val all = Repo.widgetTodos(target, if (todayOnly) "today" else "all", MAX_ROWS * 8)
        val pages = ((all.size + rows - 1) / rows).coerceAtLeast(1)
        val savedPage = WidgetPrefs.page(context, widgetId)
        val page = savedPage.coerceIn(0, pages - 1)
        if (page != savedPage) WidgetPrefs.setPage(context, widgetId, page)
        val slice = all.drop(page * rows).take(rows)

        val rv = RemoteViews(context.packageName, R.layout.widget_todo)
        rv.setInt(
            R.id.widget_root,
            "setBackgroundResource",
            if (colors.dark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light,
        )
        applyRootInset(context, rv, padDp)
        rv.setViewVisibility(R.id.header_row, if (withHeader) View.VISIBLE else View.GONE)

        val listName = Repo.list(target)?.name ?: "全部待办"
        val title = if (todayOnly) {
            val (done, total) = Repo.widgetTodayProgress(target)
            if (total > 0) "今天 $done/$total" else "今天"
        } else {
            listName
        }
        rv.setTextViewText(R.id.header_title, title)
        rv.setTextColor(R.id.header_title, colors.textPrimary)

        rv.setTextViewText(R.id.btn_filter, if (todayOnly) "今天" else "全部")
        rv.setTextColor(R.id.btn_filter, colors.accent)
        // TextView 上的文字不会被 TalkBack 朗读成按钮名，只读 contentDescription：
        // 必须把「当前是哪一档」写进去，否则盲操作永远不知道现在是今天还是全部。
        rv.setContentDescription(
            R.id.btn_filter,
            if (todayOnly) "当前：今天，双击改为全部" else "当前：全部，双击只看今天",
        )
        rv.setOnClickPendingIntent(
            R.id.btn_filter,
            broadcast(
                context, TodoWidgetProvider::class.java, WidgetActions.TOGGLE_FILTER,
                widgetId, widgetId * 100 + 21, "muse://widget/todo/$widgetId/filter",
            ),
        )

        rv.setTextColor(R.id.btn_add, colors.accent)
        rv.setOnClickPendingIntent(
            R.id.btn_add,
            quickAdd(context, WidgetActions.KIND_TODO, widgetId, widgetId * 100 + 20),
        )

        // header 固定宽度控件 = ‹32 + ›32 + 筛选 32 + ＋32 = 128dp（见 HEADER_FIXED_WIDTH_DP），
        // 再扣左右 padding 才是标题能用的宽度，不够就整个翻页键不放，否则 ＋ 会被父布局裁掉；
        // 宽度拿不到（0）时也不开翻页。narrow 已要求宽度 >= 200dp，2×2 不会出现翻页键挤标题。
        val pager = pages > 1 && !narrow && withHeader && widthDp >= HEADER_FIXED_WIDTH_DP + padDp * 2
        val hasPrev = page > 0
        val hasNext = page < pages - 1
        // 到边界这里没有用 setBoolean("setEnabled")：View.setEnabled 是否带 @RemotableViewMethod
        // 在本机工具链里核不到（stub 源无注解、framework.jar 只剩 R 类、boot-framework.vdex 只剩
        // verifier deps），而一旦没有该注解，宿主 apply 时会抛 ActionException。
        // 改用零风险的等价物：INVISIBLE —— 位置照占（不跳版）、宿主不再派发点击、
        // TalkBack 也不会把它当成可点按钮。灰色禁用态以后再补。
        rv.setViewVisibility(
            R.id.btn_prev,
            when {
                !pager -> View.GONE
                hasPrev -> View.VISIBLE
                else -> View.INVISIBLE
            },
        )
        rv.setViewVisibility(
            R.id.btn_next,
            when {
                !pager -> View.GONE
                hasNext -> View.VISIBLE
                else -> View.INVISIBLE
            },
        )
        if (pager) {
            rv.setTextColor(R.id.btn_prev, colors.accent)
            rv.setTextColor(R.id.btn_next, colors.accent)
            rv.setContentDescription(
                R.id.btn_prev,
                if (hasPrev) "上一页，第 ${page + 1}/$pages 页" else "已是第一页",
            )
            rv.setContentDescription(
                R.id.btn_next,
                if (hasNext) "下一页，第 ${page + 1}/$pages 页" else "已是最后一页",
            )
            rv.setOnClickPendingIntent(
                R.id.btn_prev,
                broadcast(
                    context, TodoWidgetProvider::class.java, WidgetActions.NEXT_PAGE,
                    widgetId, widgetId * 100 + 22, "muse://widget/todo/$widgetId/page",
                    mapOf(WidgetActions.EXTRA_DELTA to "-1"),
                ),
            )
            rv.setOnClickPendingIntent(
                R.id.btn_next,
                broadcast(
                    context, TodoWidgetProvider::class.java, WidgetActions.NEXT_PAGE,
                    widgetId, widgetId * 100 + 23, "muse://widget/todo/$widgetId/page",
                    mapOf(WidgetActions.EXTRA_DELTA to "1"),
                ),
            )
        }

        rv.setOnClickPendingIntent(
            R.id.widget_root,
            open(
                context, "todos", null,
                widgetId * 100 + 24, "muse://widget/open/$widgetId/todos",
            ),
        )

        val now = System.currentTimeMillis()
        for (i in 0 until MAX_ROWS) {
            if (i >= rows) {
                rv.setViewVisibility(TODO_ROWS[i], View.GONE)
                continue
            }
            val item = slice.getOrNull(i)
            if (item == null) {
                rv.setViewVisibility(TODO_ROWS[i], View.GONE)
                continue
            }
            rv.setViewVisibility(TODO_ROWS[i], View.VISIBLE)
            rv.setTextViewText(TODO_TITLES[i], item.title.ifBlank { "未命名待办" })
            rv.setTextColor(TODO_TITLES[i], colors.textPrimary)
            rv.setImageViewResource(
                TODO_CHECKS[i],
                if (colors.dark) R.drawable.widget_check_off_dark else R.drawable.widget_check_off,
            )
            rv.setContentDescription(TODO_CHECKS[i], "完成：${item.title}")
            rv.setOnClickPendingIntent(
                TODO_CHECKS[i],
                broadcast(
                    context, TodoWidgetProvider::class.java, WidgetActions.TOGGLE_TODO,
                    widgetId, widgetId * 100 + i, "muse://widget/toggle/$widgetId/${item.id}",
                    mapOf(WidgetActions.EXTRA_TODO_ID to item.id),
                ),
            )
            rv.setOnClickPendingIntent(
                TODO_ROWS[i],
                open(
                    context, "todo", item.id,
                    widgetId * 100 + 10 + i, "muse://widget/open/$widgetId/todo/${item.id}",
                ),
            )
            // 56dp 的 due 槽放不下「3月5日」这种全格式；紧凑格式见 Texts.dueCompact（今天 15:00 / 12/28 / 27/1/5）。
            val due = if (item.dueAt > 0L) Texts.dueCompact(item.dueAt, now) else ""
            if (!narrow && due.isNotEmpty()) {
                rv.setViewVisibility(TODO_DUES[i], View.VISIBLE)
                rv.setTextViewText(TODO_DUES[i], due)
                // 逾期口径必须和 App 内一致：按「自然日」算（Texts.due 的判定），
                // 不能用 dueAt < now 的瞬时比较——今天 15:00 的任务在 15:01 会被
                // 组件染红并排到第一，而 App 里仍显示「今天」，两边说法相反。
                rv.setTextColor(
                    TODO_DUES[i],
                    if (Texts.due(item.dueAt, now) == "已逾期") colors.danger else colors.textSecondary,
                )
            } else {
                rv.setViewVisibility(TODO_DUES[i], View.GONE)
            }
        }

        if (all.isEmpty()) {
            val emptyText = if (todayOnly) "今天没有到期的待办，点这里添加一条" else "没有待办，点这里添加一条"
            rv.setViewVisibility(R.id.empty_row, View.VISIBLE)
            rv.setTextViewText(R.id.empty_hint, emptyText)
            rv.setTextColor(R.id.empty_hint, colors.textSecondary)
            // 空态整行就是「＋」：高度 < 150dp 时 header 会连唯一的加号一起隐藏，
            // 只留一句「点 + 添加」会把用户引到一个不存在的按钮上。
            rv.setOnClickPendingIntent(
                R.id.empty_row,
                quickAdd(context, WidgetActions.KIND_TODO, widgetId, widgetId * 100 + 26),
            )
            rv.setContentDescription(R.id.empty_row, "$emptyText，双击添加")
        } else {
            rv.setViewVisibility(R.id.empty_row, View.GONE)
        }
        return rv
    }

    // ------------------------------------------------------------------ 笔记

    fun note(context: Context, widgetId: Int, options: Bundle?): RemoteViews {
        val colors = WidgetTheme.colors(context)
        val widthDp = dimension(context, widgetId, options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, true)
        val heightDp = dimension(context, widgetId, options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, false)
        val narrow = widthDp in 1 until 200
        val scope = WidgetPrefs.scope(context, widgetId)
        val notes = Repo.widgetNotes(scope, MAX_ROWS)
        val single = heightDp in 1 until 160
        val padDp = rootInsetDp(context, NOTE_PAD_DP, NOTE_PAD_MAX_DP)

        return if (single) noteSingle(context, colors, widgetId, padDp, notes.firstOrNull()) else
            noteList(context, colors, widgetId, padDp, notes, heightDp, narrow)
    }

    private fun noteSingle(
        context: Context,
        colors: WidgetColors,
        widgetId: Int,
        padDp: Int,
        note: Note?,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_note_single)
        rv.setInt(
            R.id.widget_root,
            "setBackgroundResource",
            if (colors.dark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light,
        )
        applyRootInset(context, rv, padDp, NOTE_PAD_DP, NOTE_PAD_BOTTOM_DP)
        rv.setTextColor(R.id.note_single_title, colors.textPrimary)
        rv.setTextColor(R.id.note_single_snippet, colors.textSecondary)
        rv.setTextColor(R.id.note_single_time, colors.textSecondary)
        rv.setTextColor(R.id.btn_add, colors.accent)
        rv.setOnClickPendingIntent(
            R.id.btn_add,
            quickAdd(context, WidgetActions.KIND_NOTE, widgetId, widgetId * 100 + 20),
        )
        if (note == null) {
            rv.setTextViewText(R.id.note_single_title, "还没有笔记")
            rv.setTextViewText(R.id.note_single_snippet, "点右上角 + 写第一条")
            rv.setTextViewText(R.id.note_single_time, "")
            rv.setOnClickPendingIntent(
                R.id.widget_root,
                open(context, "notes", null, widgetId * 100 + 24, "muse://widget/open/$widgetId/notes"),
            )
        } else {
            rv.setTextViewText(R.id.note_single_title, note.displayTitle)
            rv.setTextViewText(R.id.note_single_snippet, note.previewText.ifBlank { "空白笔记" })
            rv.setTextViewText(R.id.note_single_time, Texts.relative(note.updatedAt))
            rv.setOnClickPendingIntent(
                R.id.widget_root,
                open(
                    context, "note", note.id,
                    widgetId * 100 + 24, "muse://widget/open/$widgetId/note/${note.id}",
                ),
            )
        }
        return rv
    }

    private fun noteList(
        context: Context,
        colors: WidgetColors,
        widgetId: Int,
        padDp: Int,
        notes: List<Note>,
        heightDp: Int,
        narrow: Boolean,
    ): RemoteViews {
        val rows = if (heightDp <= 0) {
            4
        } else {
            // 笔记本轮不动：还是 48dp 行 + 12dp 底部留白（无需跟待办的 32dp 口径）。
            ((heightDp - padDp - NOTE_PAD_BOTTOM_DP - 48) / 48).coerceIn(1, MAX_ROWS)
        }
        val rv = RemoteViews(context.packageName, R.layout.widget_note_list)
        rv.setInt(
            R.id.widget_root,
            "setBackgroundResource",
            if (colors.dark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light,
        )
        applyRootInset(context, rv, padDp, NOTE_PAD_DP, NOTE_PAD_BOTTOM_DP)
        rv.setTextViewText(R.id.header_title, "笔记")
        rv.setTextColor(R.id.header_title, colors.textPrimary)
        rv.setTextColor(R.id.btn_search, colors.accent)
        rv.setTextColor(R.id.btn_add, colors.accent)
        rv.setOnClickPendingIntent(
            R.id.btn_search,
            open(context, "search", null, widgetId * 100 + 25, "muse://widget/open/$widgetId/search"),
        )
        rv.setOnClickPendingIntent(
            R.id.btn_add,
            quickAdd(context, WidgetActions.KIND_NOTE, widgetId, widgetId * 100 + 20),
        )
        rv.setOnClickPendingIntent(
            R.id.widget_root,
            open(context, "notes", null, widgetId * 100 + 24, "muse://widget/open/$widgetId/notes"),
        )

        for (i in 0 until MAX_ROWS) {
            if (i >= rows) {
                rv.setViewVisibility(NOTE_ROWS[i], View.GONE)
                continue
            }
            val note = notes.getOrNull(i)
            if (note == null) {
                rv.setViewVisibility(NOTE_ROWS[i], View.GONE)
                continue
            }
            rv.setViewVisibility(NOTE_ROWS[i], View.VISIBLE)
            rv.setTextViewText(NOTE_TITLES[i], note.displayTitle)
            rv.setTextColor(NOTE_TITLES[i], colors.textPrimary)
            if (narrow) {
                rv.setViewVisibility(NOTE_TIMES[i], View.GONE)
            } else {
                rv.setViewVisibility(NOTE_TIMES[i], View.VISIBLE)
                rv.setTextViewText(NOTE_TIMES[i], Texts.relative(note.updatedAt))
                rv.setTextColor(NOTE_TIMES[i], colors.textSecondary)
            }
            rv.setOnClickPendingIntent(
                NOTE_ROWS[i],
                open(
                    context, "note", note.id,
                    widgetId * 100 + 10 + i, "muse://widget/open/$widgetId/note/${note.id}",
                ),
            )
        }

        if (notes.isEmpty()) {
            rv.setViewVisibility(R.id.empty_row, View.VISIBLE)
            rv.setTextViewText(R.id.empty_hint, "还没有笔记，点 + 写一条")
            rv.setTextColor(R.id.empty_hint, colors.textSecondary)
        } else {
            rv.setViewVisibility(R.id.empty_row, View.GONE)
        }
        return rv
    }

    /**
     * Android 12+ 的内容内边距：取系统 `system_app_widget_inner_radius`。
     * 待办默认 8dp（= 布局自带值，上限也是 8 → 实际不会注入）；笔记保持原来的 12dp / 上限 16dp。
     */
    private fun rootInsetDp(
        context: Context,
        baseDp: Int = ROOT_PAD_DP,
        maxDp: Int = ROOT_PAD_MAX_DP,
    ): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return baseDp
        return runCatching {
            val px = context.resources.getDimensionPixelSize(R.dimen.widget_root_inset)
            (px / context.resources.displayMetrics.density).roundToInt()
        }.getOrDefault(maxDp).coerceIn(baseDp, maxDp)
    }

    /**
     * 只在 31+ 且内边距与布局默认值不同时注入；底部固定为 [bottomDp]。
     * 待办是 8/8 → 直接返回、不注入；笔记仍走 12/16 的老逻辑。
     */
    private fun applyRootInset(
        context: Context,
        rv: RemoteViews,
        insetDp: Int,
        baseDp: Int = ROOT_PAD_DP,
        bottomDp: Int = ROOT_PAD_BOTTOM_DP,
    ) {
        if (insetDp == baseDp) return
        val density = context.resources.displayMetrics.density
        val inset = (insetDp * density).roundToInt()
        val bottom = (bottomDp * density).roundToInt()
        rv.setViewPadding(R.id.widget_root, inset, inset, inset, bottom)
    }

    /**
     * 宿主可能还没上报 options（首次添加那一刻），回退到 provider info 的 minWidth/minHeight，
     * 避免把 2x2 当成 4 行渲染导致裁切。
     */
    private fun dimension(
        context: Context,
        widgetId: Int,
        options: Bundle?,
        key: String,
        isWidth: Boolean,
    ): Int {
        val fromOptions = options?.getInt(key) ?: 0
        if (fromOptions > 0) return fromOptions
        val info = runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId) }.getOrNull()
        return if (isWidth) info?.minWidth ?: 0 else info?.minHeight ?: 0
    }

    // ------------------------------------------------------------------ Intent 工具

    private fun open(context: Context, route: String, targetId: String?, requestCode: Int, data: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = WidgetActions.OPEN_APP
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            this.data = Uri.parse(data)
            putExtra(MainActivity.EXTRA_WIDGET_ROUTE, route)
            if (targetId != null) putExtra(MainActivity.EXTRA_WIDGET_TARGET_ID, targetId)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun quickAdd(context: Context, kind: String, widgetId: Int, requestCode: Int): PendingIntent {
        val intent = Intent(context, QuickAddActivity::class.java).apply {
            action = WidgetActions.QUICK_ADD
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            this.data = Uri.parse("muse://widget/quickadd/$requestCode")
            putExtra(WidgetActions.EXTRA_KIND, kind)
            putExtra(WidgetActions.EXTRA_WIDGET_ID, widgetId)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun broadcast(
        context: Context,
        target: Class<*>,
        action: String,
        widgetId: Int,
        requestCode: Int,
        data: String,
        extras: Map<String, String> = emptyMap(),
    ): PendingIntent {
        val intent = Intent(context, target).apply {
            this.action = action
            this.data = Uri.parse(data)
            putExtra(WidgetActions.EXTRA_WIDGET_ID, widgetId)
            extras.forEach { (key, value) -> putExtra(key, value) }
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
