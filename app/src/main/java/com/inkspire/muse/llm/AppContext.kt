package com.inkspire.muse.llm

import android.content.Context

/** 应用上下文持有者：数据层与 AI 层需要 Context 时的唯一入口（由 MuseApp 安装）。 */
object AppContext {

    private var app: Context? = null

    fun install(context: Context) {
        app = context.applicationContext
    }

    fun get(): Context? = app

    fun require(): Context = app ?: throw IllegalStateException("AppContext 未安装")
}
