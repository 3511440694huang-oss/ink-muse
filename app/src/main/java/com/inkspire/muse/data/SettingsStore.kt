package com.inkspire.muse.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 应用设置（SharedPreferences 为真源，StateFlow 供 Compose 订阅）。 */
data class AppSettings(
    /** 0 跟随系统 / 1 浅色 / 2 深色 */
    val themeMode: Int = 0,
    /** 论文：0.9 小 / 1.0 标准 / 1.12 大 */
    val fontScale: Float = 1.0f,
    val autoSuggest: Boolean = true,
    val suggestDelayMs: Int = 1000,
    val aiEnabled: Boolean = true,
    /** AI 思考等级：0 自动（不干预）/ 1 快速 / 2 标准 / 3 深度，见 llm/Thinking.kt */
    val thinkingLevel: Int = 0,
    val defaultProviderId: String = "",
    val sortNotes: Int = 0,
    val notesGrid: Boolean = false,
    val lastVersion: Int = 0,
    val firstRunDone: Boolean = false,
    val consent: Boolean = false,
)

object SettingsStore {

    private const val PREF = "muse_settings"
    private const val KEY_TAG_VOCAB = "tagVocab"
    private lateinit var prefs: SharedPreferences

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        reload()
    }

    fun reload() {
        if (!::prefs.isInitialized) return
        _settings.value = AppSettings(
            themeMode = prefs.getInt("themeMode", 0),
            fontScale = prefs.getFloat("fontScale", 1.0f),
            autoSuggest = prefs.getBoolean("autoSuggest", true),
            suggestDelayMs = prefs.getInt("suggestDelayMs", 1000),
            aiEnabled = prefs.getBoolean("aiEnabled", true),
            thinkingLevel = prefs.getInt("thinkingLevel", 0),
            defaultProviderId = prefs.getString("defaultProviderId", "") ?: "",
            sortNotes = prefs.getInt("sortNotes", 0),
            notesGrid = prefs.getBoolean("notesGrid", false),
            lastVersion = prefs.getInt("lastVersion", 0),
            firstRunDone = prefs.getBoolean("firstRunDone", false),
            consent = prefs.getBoolean("consent", false),
        )
    }

    private fun update(block: (MutableSharedPreferences) -> Unit) {
        if (!::prefs.isInitialized) return
        val e = prefs.edit()
        block(MutableSharedPreferences(e))
        e.apply()
        reload()
    }

    var themeMode: Int
        get() = _settings.value.themeMode
        set(v) = update { it.putInt("themeMode", v) }

    var fontScale: Float
        get() = _settings.value.fontScale
        set(v) = update { it.putFloat("fontScale", v) }

    var autoSuggest: Boolean
        get() = _settings.value.autoSuggest
        set(v) = update { it.putBoolean("autoSuggest", v) }

    var suggestDelayMs: Int
        get() = _settings.value.suggestDelayMs
        set(v) = update { it.putInt("suggestDelayMs", v) }

    var aiEnabled: Boolean
        get() = _settings.value.aiEnabled
        set(v) = update { it.putBoolean("aiEnabled", v) }

    /**
     * 思考等级：0 自动 / 1 快速 / 2 标准 / 3 深度（取值见 `llm/Thinking.kt`）。
     *
     * 越界值一律收敛到 0~3：老版本残留的脏值不能进到请求体里（否则会打 400）。
     * 值本身只在 llm 层翻译成协议字段，UI 只负责传 0~3。
     */
    fun setThinkingLevel(v: Int) = update { it.putInt("thinkingLevel", v.coerceIn(0, 3)) }

    var defaultProviderId: String
        get() = _settings.value.defaultProviderId
        set(v) = update { it.putString("defaultProviderId", v) }

    /**
     * 标签词表：用户建过/用过的标签全路径（含暂时 0 篇的「空标签」）。
     *
     * 笔记里的 `tags` 仍是真源；词表只负责让「还没挂到任何笔记上的标签」也能在
     * 分类管理页/编辑器建议里显示并被选中。读出来是副本，调用方随便改。
     */
    fun tagVocab(): Set<String> {
        if (!::prefs.isInitialized) return emptySet()
        // getStringSet 返回 SharedPreferences 内部实例，直接改会污染缓存，必须复制
        return prefs.getStringSet(KEY_TAG_VOCAB, emptySet())?.toSet() ?: emptySet()
    }

    fun setTagVocab(v: Set<String>) {
        if (!::prefs.isInitialized) return
        update { it.putStringSet(KEY_TAG_VOCAB, v.filter { tag -> tag.isNotBlank() }.toSet()) }
    }

    var sortNotes: Int
        get() = _settings.value.sortNotes
        set(v) = update { it.putInt("sortNotes", v) }

    var notesGrid: Boolean
        get() = _settings.value.notesGrid
        set(v) = update { it.putBoolean("notesGrid", v) }

    var firstRunDone: Boolean
        get() = _settings.value.firstRunDone
        set(v) = update { it.putBoolean("firstRunDone", v) }

    var consent: Boolean
        get() = _settings.value.consent
        set(v) = update { it.putBoolean("consent", v) }
}

/** SharedPreferences.Editor 的薄包装，避免在 data 层散落 edit() 调用。 */
class MutableSharedPreferences(private val editor: SharedPreferences.Editor) {
    fun putInt(k: String, v: Int) { editor.putInt(k, v) }
    fun putFloat(k: String, v: Float) { editor.putFloat(k, v) }
    fun putBoolean(k: String, v: Boolean) { editor.putBoolean(k, v) }
    fun putString(k: String, v: String) { editor.putString(k, v) }
    fun putStringSet(k: String, v: Set<String>) { editor.putStringSet(k, v) }
}
