package com.inkspire.muse.widget

import android.content.Context
import android.content.res.Configuration
import com.inkspire.muse.data.SettingsStore

/**
 * 组件配色：跟随 App 内的主题设置（跟随系统 / 亮 / 暗），而不是只跟 values-night。
 * 原因：App 可以强制暗色，而桌面组件收不到 CONFIGURATION_CHANGED，只能每次渲染时按设置取色。
 */
data class WidgetColors(
    val dark: Boolean,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val ring: Int,
    val danger: Int,
)

object WidgetTheme {

    fun colors(context: Context): WidgetColors {
        val mode = runCatching { SettingsStore.settings.value.themeMode }.getOrDefault(0)
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = when (mode) {
            1 -> false
            2 -> true
            else -> systemDark
        }
        return if (dark) {
            WidgetColors(
                dark = true,
                textPrimary = 0xFFE3E3E3.toInt(),
                textSecondary = 0xFFC4C7C5.toInt(),
                accent = 0xFFA8C7FA.toInt(),
                ring = 0xFFC4C7C5.toInt(),
                danger = 0xFFF2B8B5.toInt(),
            )
        } else {
            WidgetColors(
                dark = false,
                textPrimary = 0xFF1F1F1F.toInt(),
                textSecondary = 0xFF444746.toInt(),
                accent = 0xFF0B57D0.toInt(),
                ring = 0xFF747775.toInt(),
                danger = 0xFFB3261E.toInt(),
            )
        }
    }
}
