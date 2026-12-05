package com.inkspire.muse.widget

import android.content.Context

/**
 * 桌面组件实例的业务配置（尺寸不在这里，走 AppWidgetManager.getAppWidgetOptions）。
 * key 形如 `todo:<widgetId>:target`，删实例时整组清掉。
 */
object WidgetPrefs {

    private const val FILE = "widget_cfg"

    private fun sp(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---- 待办组件

    fun target(context: Context, widgetId: Int): String =
        sp(context).getString("todo:$widgetId:target", "all") ?: "all"

    fun setTarget(context: Context, widgetId: Int, value: String) {
        sp(context).edit().putString("todo:$widgetId:target", value).apply()
    }

    fun filter(context: Context, widgetId: Int): String =
        sp(context).getString("todo:$widgetId:filter", "all") ?: "all"

    fun setFilter(context: Context, widgetId: Int, value: String) {
        sp(context).edit().putString("todo:$widgetId:filter", value).apply()
    }

    fun page(context: Context, widgetId: Int): Int =
        sp(context).getInt("todo:$widgetId:page", 0)

    fun setPage(context: Context, widgetId: Int, value: Int) {
        sp(context).edit().putInt("todo:$widgetId:page", value).apply()
    }

    // ---- 笔记组件

    fun scope(context: Context, widgetId: Int): String =
        sp(context).getString("note:$widgetId:scope", "all") ?: "all"

    fun setScope(context: Context, widgetId: Int, value: String) {
        sp(context).edit().putString("note:$widgetId:scope", value).apply()
    }

    // ---- 生命周期

    fun clear(context: Context, widgetId: Int) {
        val editor = sp(context).edit()
        listOf("target", "filter", "page", "scope").forEach { key ->
            editor.remove("todo:$widgetId:$key")
            editor.remove("note:$widgetId:$key")
        }
        editor.apply()
    }

    fun migrate(context: Context, oldId: Int, newId: Int) {
        val prefs = sp(context)
        val editor = prefs.edit()
        for (kind in listOf("todo", "note")) {
            for (key in listOf("target", "filter", "page", "scope")) {
                val from = "$kind:$oldId:$key"
                if (!prefs.contains(from)) continue
                when (val value = prefs.all[from]) {
                    is String -> editor.putString("$kind:$newId:$key", value)
                    is Int -> editor.putInt("$kind:$newId:$key", value)
                    is Boolean -> editor.putBoolean("$kind:$newId:$key", value)
                    is Float -> editor.putFloat("$kind:$newId:$key", value)
                    is Long -> editor.putLong("$kind:$newId:$key", value)
                }
                editor.remove(from)
            }
        }
        editor.apply()
    }
}
