package com.inkspire.muse.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 系统级广播：开机、应用升级、改时间/时区、切语言时重推所有组件。
 * 这些都在广播豁免名单里，可以 manifest 静态接收（CONFIGURATION_CHANGED 不在，收不到）。
 */
class WidgetSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            -> WidgetSync.refreshAll(context)
        }
    }
}
