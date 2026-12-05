package com.inkspire.muse.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.inkspire.muse.llm.AppContext

/**
 * 小组件刷新入口（契约见 docs/INTERFACES.md §3）。
 *
 * 所有刷新都投递到主线程并合并：400ms debounce 的 onDataChanged 可能连发多次，
 * 这里用 16ms 的窗口把同一批合并成一次 updateAppWidget（幂等，不闪）。
 */
object WidgetSync {

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var todoPending = false
    private var notePending = false
    private var lastContext: Context? = null

    private val flush = Runnable {
        val ctx = AppContext.get() ?: lastContext ?: return@Runnable
        if (todoPending) {
            todoPending = false
            updateTodos(ctx)
        }
        if (notePending) {
            notePending = false
            updateNotes(ctx)
        }
    }

    fun refreshAll(context: Context) {
        lastContext = context.applicationContext
        todoPending = true
        notePending = true
        schedule()
    }

    fun refreshTodos(context: Context) {
        lastContext = context.applicationContext
        todoPending = true
        schedule()
    }

    fun refreshNotes(context: Context) {
        lastContext = context.applicationContext
        notePending = true
        schedule()
    }

    /** 单实例回绘：勾选/翻页/改尺寸后用，不等全量。 */
    fun refreshTodo(context: Context, widgetId: Int) {
        val app = context.applicationContext
        val mgr = AppWidgetManager.getInstance(app)
        handler.post {
            runCatching {
                mgr.updateAppWidget(widgetId, WidgetRender.todo(app, widgetId, mgr.getAppWidgetOptions(widgetId)))
            }
        }
    }

    fun refreshNote(context: Context, widgetId: Int) {
        val app = context.applicationContext
        val mgr = AppWidgetManager.getInstance(app)
        handler.post {
            runCatching {
                mgr.updateAppWidget(widgetId, WidgetRender.note(app, widgetId, mgr.getAppWidgetOptions(widgetId)))
            }
        }
    }

    fun hasWidgets(context: Context): Boolean {
        val app = context.applicationContext
        val mgr = AppWidgetManager.getInstance(app)
        val todo = mgr.getAppWidgetIds(ComponentName(app, TodoWidgetProvider::class.java))
        if (todo.isNotEmpty()) return true
        val note = mgr.getAppWidgetIds(ComponentName(app, NoteWidgetProvider::class.java))
        return note.isNotEmpty()
    }

    private fun schedule() {
        handler.removeCallbacks(flush)
        handler.postDelayed(flush, 16)
    }

    private fun updateTodos(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, TodoWidgetProvider::class.java))
        ids.forEach { id ->
            runCatching {
                mgr.updateAppWidget(id, WidgetRender.todo(context, id, mgr.getAppWidgetOptions(id)))
            }
        }
    }

    private fun updateNotes(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, NoteWidgetProvider::class.java))
        ids.forEach { id ->
            runCatching {
                mgr.updateAppWidget(id, WidgetRender.note(context, id, mgr.getAppWidgetOptions(id)))
            }
        }
    }
}
