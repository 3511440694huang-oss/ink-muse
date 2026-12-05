package com.inkspire.muse.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.inkspire.muse.data.Repo

/**
 * 待办小组件。点击路径：PendingIntent → onReceive → Repo 改内存 → 立刻重绘该实例。
 * 广播接收器只有 10s 预算，所以这里不联网、不扫全库，只读已加载的内存数据。
 */
class TodoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            try {
                appWidgetManager.updateAppWidget(
                    id,
                    WidgetRender.todo(context, id, appWidgetManager.getAppWidgetOptions(id)),
                )
            } catch (t: Throwable) {
                Log.e("MuseWidget", "todo onUpdate failed id=$id", t)
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        try {
            appWidgetManager.updateAppWidget(
                appWidgetId,
                WidgetRender.todo(context, appWidgetId, newOptions),
            )
        } catch (t: Throwable) {
            Log.e("MuseWidget", "todo resize failed id=$appWidgetId", t)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetPrefs.clear(context, it) }
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        oldWidgetIds.zip(newWidgetIds).forEach { (oldId, newId) ->
            WidgetPrefs.migrate(context, oldId, newId)
        }
        WidgetSync.refreshTodos(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WidgetActions.TOGGLE_TODO,
            WidgetActions.TOGGLE_FILTER,
            WidgetActions.NEXT_PAGE,
            -> {
                val pending = goAsync()
                val app = context.applicationContext
                Thread({
                    try {
                        handle(app, intent)
                    } finally {
                        pending.finish()
                    }
                }, "muse-widget-action").start()
            }

            else -> super.onReceive(context, intent)
        }
    }

    private fun handle(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(WidgetActions.EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        when (intent.action) {
            WidgetActions.TOGGLE_TODO -> {
                val todoId = intent.getStringExtra(WidgetActions.EXTRA_TODO_ID) ?: return
                Repo.toggleTodo(todoId) ?: return
                // 广播接收器结束后进程可能被回收，先把内存态落盘再回绘
                Repo.flush()
                // 数据变了：同一份数据可能被多个组件实例展示（另一个清单 / 今天视图 / 不同尺寸），
                // 全部交给 WidgetSync 合并刷新，别再在这里单实例重绘一次（会双刷）。
                WidgetSync.refreshTodos(context)
            }

            WidgetActions.TOGGLE_FILTER -> {
                val next = if (WidgetPrefs.filter(context, widgetId) == "today") "all" else "today"
                WidgetPrefs.setFilter(context, widgetId, next)
                WidgetPrefs.setPage(context, widgetId, 0)
                // 只改了本实例的筛选，其它实例的偏好没变，单实例回绘
                WidgetSync.refreshTodo(context, widgetId)
            }

            WidgetActions.NEXT_PAGE -> {
                val delta = intent.getStringExtra(WidgetActions.EXTRA_DELTA)?.toIntOrNull() ?: 0
                val next = (WidgetPrefs.page(context, widgetId) + delta).coerceAtLeast(0)
                WidgetPrefs.setPage(context, widgetId, next)
                // 翻页同样是实例级状态，只刷自己
                WidgetSync.refreshTodo(context, widgetId)
            }
        }
    }

}

/** 笔记小组件：只读，点击打开笔记 / 搜索 / 新建。 */
class NoteWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            try {
                appWidgetManager.updateAppWidget(
                    id,
                    WidgetRender.note(context, id, appWidgetManager.getAppWidgetOptions(id)),
                )
            } catch (t: Throwable) {
                Log.e("MuseWidget", "note onUpdate failed id=$id", t)
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        try {
            appWidgetManager.updateAppWidget(
                appWidgetId,
                WidgetRender.note(context, appWidgetId, newOptions),
            )
        } catch (t: Throwable) {
            Log.e("MuseWidget", "note resize failed id=$appWidgetId", t)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetPrefs.clear(context, it) }
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        oldWidgetIds.zip(newWidgetIds).forEach { (oldId, newId) ->
            WidgetPrefs.migrate(context, oldId, newId)
        }
        WidgetSync.refreshNotes(context)
    }
}
