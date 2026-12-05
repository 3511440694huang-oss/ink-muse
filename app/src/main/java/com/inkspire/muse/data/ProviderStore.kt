package com.inkspire.muse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * 模型供应商仓库：JSON 文件持久化（files/providers.json）。
 *
 * 安全口径：API Key 存在应用私有目录，不进日志、不进崩溃上报、UI 一律掩码显示。
 * 导出备份时默认剔除 apiKey 字段（见 Backup.kt）。
 */
object ProviderStore {

    private lateinit var file: File
    private val _providers = MutableStateFlow<List<Provider>>(emptyList())
    val providers: StateFlow<List<Provider>> = _providers.asStateFlow()

    /** 内置预设：用户点一下就能填好常见的服务商（不预置 Key）。 */
    val presets: List<Provider> = listOf(
        Provider(id = "preset-openai", name = "OpenAI", protocol = Protocol.OPENAI,
            baseUrl = "https://api.openai.com/v1", model = "gpt-4o-mini"),
        Provider(id = "preset-deepseek", name = "DeepSeek", protocol = Protocol.OPENAI,
            baseUrl = "https://api.deepseek.com/v1", model = "deepseek-chat"),
        Provider(id = "preset-siliconflow", name = "硅基流动", protocol = Protocol.OPENAI,
            baseUrl = "https://api.siliconflow.cn/v1", model = "Qwen/Qwen2.5-7B-Instruct"),
        Provider(id = "preset-moonshot", name = "月之暗面 Kimi", protocol = Protocol.OPENAI,
            baseUrl = "https://api.moonshot.cn/v1", model = "moonshot-v1-8k"),
        Provider(id = "preset-ollama", name = "Ollama（局域网）", protocol = Protocol.OPENAI,
            baseUrl = "http://192.168.1.9:11434/v1", model = "qwen2.5:7b", apiKey = "ollama"),
        Provider(id = "preset-anthropic", name = "Anthropic Claude", protocol = Protocol.ANTHROPIC,
            baseUrl = "https://api.anthropic.com", model = "claude-3-5-sonnet-latest"),
        Provider(id = "preset-gemini", name = "Google Gemini", protocol = Protocol.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com", model = "gemini-2.0-flash"),
    )

    fun init(context: Context) {
        val dir = File(context.filesDir, "data").apply { mkdirs() }
        file = File(dir, "providers.json")
        val loaded = JsonFileStore.readItems(file).mapNotNull {
            runCatching { Provider.fromJson(org.json.JSONObject(it)) }.getOrNull()
        }
        _providers.value = normalize(loaded)
        syncDefault(_providers.value)
    }

    private fun normalize(list: List<Provider>): List<Provider> {
        if (list.isEmpty()) return emptyList()
        val hasDefault = list.count { it.isDefault } == 1
        return if (hasDefault) list else list.mapIndexed { i, p -> p.copy(isDefault = i == 0) }
    }

    private fun save() {
        JsonFileStore.writeItems(file, _providers.value.map { it.toJson().toString() })
    }

    fun byId(id: String): Provider? = _providers.value.firstOrNull { it.id == id }

    fun defaultProvider(): Provider? =
        _providers.value.firstOrNull { it.isDefault && it.isUsable }
            ?: _providers.value.firstOrNull { it.isUsable }

    /** 新增或整体覆盖。 */
    fun save(provider: Provider) {
        val exists = _providers.value.any { it.id == provider.id }
        var next = if (exists) _providers.value.map { if (it.id == provider.id) provider else it }
        else _providers.value + provider
        if (next.count { it.isDefault } > 1) {
            next = next.map { if (it.id == provider.id) it else it.copy(isDefault = false) }
        }
        if (next.none { it.isDefault }) next = next.mapIndexed { i, p -> p.copy(isDefault = i == 0) }
        _providers.value = next
        syncDefault(next)
        save()
    }

    fun delete(id: String) {
        val next = _providers.value.filterNot { it.id == id }
        _providers.value = if (next.isEmpty()) next else normalize(next)
        syncDefault(_providers.value)
        save()
    }

    fun setDefault(id: String) {
        _providers.value = _providers.value.map { it.copy(isDefault = it.id == id) }
        syncDefault(_providers.value)
        save()
    }

    /** 默认供应商只认 Provider 里的 isDefault，Settings 那份只是镜像。 */
    private fun syncDefault(list: List<Provider>) {
        SettingsStore.defaultProviderId = list.firstOrNull { it.isDefault }?.id ?: ""
    }
}
