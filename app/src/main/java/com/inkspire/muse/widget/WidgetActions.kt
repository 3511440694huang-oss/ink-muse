package com.inkspire.muse.widget

/** 小组件与 App 之间的动作常量（全部显式 Intent，exported=false）。 */
object WidgetActions {

    // 广播（Ptr → Provider）
    const val TOGGLE_TODO = "com.inkspire.muse.action.WIDGET_TOGGLE_TODO"
    const val NEXT_PAGE = "com.inkspire.muse.action.WIDGET_NEXT_PAGE"
    const val TOGGLE_FILTER = "com.inkspire.muse.action.WIDGET_TOGGLE_FILTER"

    // Activity
    const val OPEN_APP = "com.inkspire.muse.action.WIDGET_OPEN_APP"
    const val QUICK_ADD = "com.inkspire.muse.action.WIDGET_QUICK_ADD"

    const val EXTRA_WIDGET_ID = "widgetId"
    const val EXTRA_TODO_ID = "todoId"
    const val EXTRA_DELTA = "delta"
    const val EXTRA_KIND = "kind"

    const val KIND_TODO = "todo"
    const val KIND_NOTE = "note"
}
