package com.inkspire.muse.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 统一 ID 生成：时间戳 + 随机后缀，短、可读、无碰撞风险。 */
object Ids {
    fun new(): String =
        System.currentTimeMillis().toString(36) + "-" + UUID.randomUUID().toString().take(8)
}

/** 文本工具：摘要、字数、时间格式化（不引第三方库）。 */
object Texts {
    fun preview(raw: String, max: Int = 140): String {
        val flat = raw.replace(Regex("[\\r\\n]+"), " ").replace(Regex("\\s{2,}"), " ").trim()
        return if (flat.length > max) flat.take(max).trimEnd() + "…" else flat
    }

    fun count(raw: String): Int = raw.count { !it.isWhitespace() }

    /** 相对时间：刚刚 / 5 分钟前 / 今天 14:20 / 昨天 / 3月2日 */
    fun relative(ts: Long, now: Long = System.currentTimeMillis()): String {
        if (ts <= 0L) return ""
        val d = now - ts
        if (d < 60_000L) return "刚刚"
        if (d < 3_600_000L) return "${d / 60_000L} 分钟前"
        val cal = java.util.Calendar.getInstance()
        val cal2 = java.util.Calendar.getInstance().apply { timeInMillis = ts }
        val sameDay = cal.get(java.util.Calendar.YEAR) == cal2.get(java.util.Calendar.YEAR) &&
            cal.get(java.util.Calendar.DAY_OF_YEAR) == cal2.get(java.util.Calendar.DAY_OF_YEAR)
        if (sameDay) return String.format(
            "%02d:%02d",
            cal2.get(java.util.Calendar.HOUR_OF_DAY),
            cal2.get(java.util.Calendar.MINUTE),
        )
        cal2.add(java.util.Calendar.DAY_OF_YEAR, 1)
        if (cal2.get(java.util.Calendar.YEAR) == cal.get(java.util.Calendar.YEAR) &&
            cal2.get(java.util.Calendar.DAY_OF_YEAR) == cal.get(java.util.Calendar.DAY_OF_YEAR)
        ) return "昨天"
        return "${cal2.get(java.util.Calendar.MONTH) + 1}月${cal2.get(java.util.Calendar.DAY_OF_MONTH)}日"
    }

    /** 截止日期：今天 / 明天 / 3月5日 / 已逾期 */
    fun due(ts: Long, now: Long = System.currentTimeMillis()): String {
        if (ts <= 0L) return ""
        val start = java.util.Calendar.getInstance().apply {
            timeInMillis = now
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val startOfToday = start.timeInMillis
        start.add(java.util.Calendar.DAY_OF_YEAR, 1)
        val startOfTomorrow = start.timeInMillis
        start.add(java.util.Calendar.DAY_OF_YEAR, 1)
        val startOfDayAfter = start.timeInMillis
        return when {
            ts < startOfToday -> "已逾期"
            ts < startOfTomorrow -> "今天"
            ts < startOfDayAfter -> "明天"
            else -> {
                val c = java.util.Calendar.getInstance().apply { timeInMillis = ts }
                "${c.get(java.util.Calendar.MONTH) + 1}月${c.get(java.util.Calendar.DAY_OF_MONTH)}日"
            }
        }
    }

    /**
     * 截止日期的紧凑格式（小组件 due 槽只有 56dp，[due] 的「今天 / 3月5日」在 10sp 下会被 ellipsize 吃掉后半截）：
     * 今天 → `15:00`；今年内其它日期 → `12/28`；跨年 → `27/1/5`。
     *
     * 逾期不再用文字表达：调用方按 `ts < now` 给红色（见 WidgetRender），省下的字宽全给标题。
     * 纯 JVM、只用 Calendar；数字固定用 Locale.ROOT 输出，避免某些地区的本地化数字（٠١٢）污染组件宽度。
     */
    fun dueCompact(ts: Long, now: Long = System.currentTimeMillis()): String {
        if (ts <= 0L) return ""
        val then = java.util.Calendar.getInstance().apply { timeInMillis = ts }
        val base = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val sameYear = then.get(java.util.Calendar.YEAR) == base.get(java.util.Calendar.YEAR)
        val sameDay = sameYear && then.get(java.util.Calendar.DAY_OF_YEAR) == base.get(java.util.Calendar.DAY_OF_YEAR)
        return when {
            sameDay -> String.format(
                java.util.Locale.ROOT,
                "%02d:%02d",
                then.get(java.util.Calendar.HOUR_OF_DAY),
                then.get(java.util.Calendar.MINUTE),
            )
            sameYear -> "${then.get(java.util.Calendar.MONTH) + 1}/${then.get(java.util.Calendar.DAY_OF_MONTH)}"
            else -> String.format(
                java.util.Locale.ROOT,
                "%02d/%d/%d",
                then.get(java.util.Calendar.YEAR) % 100,
                then.get(java.util.Calendar.MONTH) + 1,
                then.get(java.util.Calendar.DAY_OF_MONTH),
            )
        }
    }
}

fun JSONArray.toStringList(): MutableList<String> {
    val out = mutableListOf<String>()
    for (i in 0 until length()) out.add(optString(i))
    return out
}

fun MutableList<String>.toJsonArray(): JSONArray {
    val arr = JSONArray()
    forEach { arr.put(it) }
    return arr
}

// ---------------------------------------------------------------- 笔记

data class Note(
    val id: String,
    var title: String = "",
    var content: String = "",
    var folderId: String = "",
    var tags: MutableList<String> = mutableListOf(),
    var pinned: Boolean = false,
    var favorite: Boolean = false,
    var archived: Boolean = false,
    var trashedAt: Long = 0L,
    var createdAt: Long = 0L,
    var updatedAt: Long = 0L,
    var aiSummary: String = "",
) {
    val displayTitle: String
        get() = if (title.isNotBlank()) title else Texts.preview(content, 40).ifBlank { "无标题" }

    val previewText: String
        get() = Texts.preview(content, 160)

    val wordCount: Int get() = Texts.count(content)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("content", content)
        put("folderId", folderId)
        put("tags", tags.toJsonArray())
        put("pinned", pinned)
        put("favorite", favorite)
        put("archived", archived)
        put("trashedAt", trashedAt)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("aiSummary", aiSummary)
    }

    companion object {
        fun fromJson(o: JSONObject): Note = Note(
            id = o.optString("id").ifBlank { Ids.new() },
            title = o.optString("title"),
            content = o.optString("content"),
            folderId = o.optString("folderId"),
            tags = o.optJSONArray("tags")?.toStringList() ?: mutableListOf(),
            pinned = o.optBoolean("pinned"),
            favorite = o.optBoolean("favorite"),
            archived = o.optBoolean("archived"),
            trashedAt = o.optLong("trashedAt"),
            createdAt = o.optLong("createdAt"),
            updatedAt = o.optLong("updatedAt"),
            aiSummary = o.optString("aiSummary"),
        )
    }
}

// ---------------------------------------------------------------- 分类

data class Folder(
    val id: String,
    var name: String,
    var order: Int = 0,
    var createdAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("order", order); put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject): Folder = Folder(
            id = o.optString("id").ifBlank { Ids.new() },
            name = o.optString("name"),
            order = o.optInt("order"),
            createdAt = o.optLong("createdAt"),
        )
    }
}

// ---------------------------------------------------------------- 待办

data class SubTask(
    val id: String,
    var text: String,
    var done: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply { put("id", id); put("text", text); put("done", done) }
    companion object {
        fun fromJson(o: JSONObject): SubTask =
            SubTask(o.optString("id").ifBlank { Ids.new() }, o.optString("text"), o.optBoolean("done"))
    }
}

data class TodoList(
    val id: String,
    var name: String,
    var order: Int = 0,
    var createdAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("order", order); put("createdAt", createdAt)
    }

    companion object {
        const val DEFAULT_ID = "inbox"

        fun fromJson(o: JSONObject): TodoList = TodoList(
            id = o.optString("id").ifBlank { Ids.new() },
            name = o.optString("name"),
            order = o.optInt("order"),
            createdAt = o.optLong("createdAt"),
        )
    }
}

data class TodoItem(
    val id: String,
    var listId: String,
    var title: String = "",
    var note: String = "",
    var done: Boolean = false,
    var doneAt: Long = 0L,
    /** 0 普通 / 1 重要 / 2 紧急 */
    var priority: Int = 0,
    var dueAt: Long = 0L,
    var createdAt: Long = 0L,
    var updatedAt: Long = 0L,
    var sourceNoteId: String = "",
    var order: Int = 0,
    var subs: MutableList<SubTask> = mutableListOf(),
) {
    val isOverdue: Boolean
        get() = !done && dueAt > 0L && dueAt < System.currentTimeMillis()
    val isToday: Boolean
        get() = !done && dueAt > 0L && Texts.due(dueAt) == "今天"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("listId", listId)
        put("title", title)
        put("note", note)
        put("done", done)
        put("doneAt", doneAt)
        put("priority", priority)
        put("dueAt", dueAt)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("sourceNoteId", sourceNoteId)
        put("order", order)
        val arr = JSONArray()
        subs.forEach { arr.put(it.toJson()) }
        put("subs", arr)
    }

    companion object {
        fun fromJson(o: JSONObject): TodoItem {
            val subs = mutableListOf<SubTask>()
            val arr = o.optJSONArray("subs")
            if (arr != null) for (i in 0 until arr.length()) subs.add(SubTask.fromJson(arr.getJSONObject(i)))
            return TodoItem(
                id = o.optString("id").ifBlank { Ids.new() },
                listId = o.optString("listId", TodoList.DEFAULT_ID),
                title = o.optString("title"),
                note = o.optString("note"),
                done = o.optBoolean("done"),
                doneAt = o.optLong("doneAt"),
                priority = o.optInt("priority"),
                dueAt = o.optLong("dueAt"),
                createdAt = o.optLong("createdAt"),
                updatedAt = o.optLong("updatedAt"),
                sourceNoteId = o.optString("sourceNoteId"),
                order = o.optInt("order"),
                subs = subs,
            )
        }
    }
}

// ---------------------------------------------------------------- LLM

enum class Protocol(val label: String) {
    OPENAI("OpenAI 兼容"),
    ANTHROPIC("Anthropic"),
    GEMINI("Google Gemini");

    companion object {
        fun from(s: String?): Protocol = entries.firstOrNull { it.name == s } ?: OPENAI
    }
}

data class Provider(
    val id: String,
    var name: String = "",
    var protocol: Protocol = Protocol.OPENAI,
    var baseUrl: String = "",
    var apiKey: String = "",
    var model: String = "",
    var temperature: Float = 0.7f,
    var maxTokens: Int = 1024,
    /** 额外请求头，一行一个 `Key: Value`（自定义中转站常用） */
    var headers: String = "",
    var isDefault: Boolean = false,
    var createdAt: Long = 0L,
) {
    val maskedKey: String
        get() = when {
            apiKey.isBlank() -> "未填写"
            apiKey.length <= 8 -> "••••••••"
            else -> apiKey.take(4) + "••••••••" + apiKey.takeLast(4)
        }

    /** 结构完整即可选中；Key 是否存在由 AiAssist/SecretVault 单独判断（加密存储时 apiKey 为空）。 */
    val isUsable: Boolean
        get() = model.isNotBlank() && baseUrl.isNotBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("protocol", protocol.name)
        put("baseUrl", baseUrl)
        put("apiKey", apiKey)
        put("model", model)
        put("temperature", temperature.toDouble())
        put("maxTokens", maxTokens)
        put("headers", headers)
        put("isDefault", isDefault)
        put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject): Provider = Provider(
            id = o.optString("id").ifBlank { Ids.new() },
            name = o.optString("name"),
            protocol = Protocol.from(o.optString("protocol")),
            baseUrl = o.optString("baseUrl"),
            apiKey = o.optString("apiKey"),
            model = o.optString("model"),
            temperature = o.optDouble("temperature", 0.7).toFloat(),
            maxTokens = o.optInt("maxTokens", 1024),
            headers = o.optString("headers"),
            isDefault = o.optBoolean("isDefault"),
            createdAt = o.optLong("createdAt"),
        )
    }
}
