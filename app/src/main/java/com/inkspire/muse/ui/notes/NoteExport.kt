package com.inkspire.muse.ui.notes

import com.inkspire.muse.data.Folder
import com.inkspire.muse.data.Note
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Markdown 导出（纯 Kotlin，不碰 Android API，可直接单测）。
 *
 * 口径：
 * - 单篇：YAML front matter（title / created / updated / folder / tags）+ 一级标题 + 正文；
 *   正文为空留一行占位，标题为空用「无标题」。
 * - 全部：开头一段说明（导出时间 / 篇数 / 分类数），按分类分组（无分类归「未分类」），
 *   组内按更新时间倒序；每篇二级标题，篇间一行 `---`；不重复 front matter，
 *   只用一行斜体保留更新时间与标签。
 * - 文件名：去掉路径分隔符等非法字符与控制字符，截 40 个码点，空标题落「无标题.md」。
 *
 * 本对象只做渲染、不读 Repo：回收站笔记由调用方过滤（见 SettingsScreen）。
 */
object NoteExport {

    private const val UNTITLED = "无标题"
    private const val UNSORTED = "未分类"
    private const val EMPTY_BODY = "_（空白笔记）_"
    private const val MAX_NAME = 40
    private const val TIME_PATTERN = "yyyy-MM-dd HH:mm"
    private const val DAY_PATTERN = "yyyy-MM-dd"

    /** 各平台文件名里禁止出现的字符（Android / Windows / macOS 并集）。 */
    private val ILLEGAL_CHARS = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

    /** 整串命中这些词时 YAML 会解析成 null / bool，必须加引号（比较前先 lowercase）。 */
    private val YAML_RESERVED = setOf("null", "true", "false", "yes", "no", "on", "off", "~")

    /**
     * 单篇 Markdown。
     *
     * @param folderName 分类名；null / 空白时 front matter 里写「未分类」
     */
    fun one(note: Note, folderName: String?): String {
        val title = displayTitle(note.title)
        val folder = folderName?.trim().orEmpty().ifBlank { UNSORTED }
        return buildString {
            append("---\n")
            append("title: ").append(yaml(title)).append('\n')
            append("created: ").append(yaml(time(note.createdAt))).append('\n')
            append("updated: ").append(yaml(time(note.updatedAt))).append('\n')
            append("folder: ").append(yaml(folder)).append('\n')
            append(tagsYaml(note.tags))
            append("---\n\n")
            append("# ").append(title).append("\n\n")
            append(bodyText(note.content)).append('\n')
        }
    }

    /**
     * 全部笔记合成一篇 Markdown。
     *
     * 分组顺序跟随 [folders] 的 order（稳定排序），无分类 / 分类已删除的笔记归「未分类」并排在最后；
     * 组内按 updatedAt 倒序（同分再按 createdAt、id，保证输出稳定）。
     * 空库只返回开头那段说明。
     *
     * 全部拼成一个大 String，只适合小库 / 单测；大库走 [allTo] 流式写出。
     */
    fun all(notes: List<Note>, folders: List<Folder>): String = buildString { allTo(this, notes, folders) }

    /**
     * 边生成边写：结果与 `all(notes, folders)` 完全一致，但不在内存里攒整篇。
     *
     * 设置页在 IO 线程用 `OutputStreamWriter(openOutputStream(uri), UTF_8)` 传入本方法，
     * 一万篇的大库也只有一个笔记块的峰值内存（audit P1-5）。调用方负责 flush / close。
     */
    fun allTo(out: Appendable, notes: List<Note>, folders: List<Folder>) {
        val groups = groups(notes, folders)
        out.append("导出时间：").append(time(System.currentTimeMillis()))
        out.append(" · 共 ").append(notes.size.toString()).append(" 篇笔记")
        if (groups.isNotEmpty()) out.append(" · ").append(groups.size.toString()).append(" 个分类")
        out.append('\n')
        for ((name, list) in groups) {
            out.append("\n# ").append(name).append("\n\n")
            list.forEachIndexed { index, note ->
                if (index > 0) out.append("\n---\n\n")
                out.append(noteBlock(note)).append('\n')
            }
        }
    }

    /** 单篇的安全文件名（含 `.md`），标题为空时「无标题.md」。 */
    fun fileName(note: Note): String = safeName(note.title) + ".md"

    /** 全部导出的文件名：「墨语笔记-yyyy-MM-dd.md」。 */
    fun allFileName(): String = "墨语笔记-" + day(System.currentTimeMillis()) + ".md"

    /**
     * 写盘异常 → 一句人话。UI 两处（设置页 / 编辑器）共用，避免各写一份不同的说法。
     */
    fun errorText(e: Throwable): String {
        val message = e.message?.trim().orEmpty()
        return when {
            e is SecurityException -> "没有写入权限"
            message.contains("ENOSPC", ignoreCase = true) ||
                message.contains("No space", ignoreCase = true) -> "存储空间不足"
            message.isNotBlank() -> message
            else -> "未知错误（${e.javaClass.simpleName}）"
        }
    }

    // ------------------------------------------------------------ 内部实现

    /** 标题：去首尾空白、换行压成空格（标题里换行会把 `# ` 标题行拆断）。 */
    private fun displayTitle(raw: String): String {
        val flat = raw.replace('\n', ' ').replace('\r', ' ').trim()
        return flat.ifEmpty { UNTITLED }
    }

    /** 正文：只去掉尾部空白（保住首行缩进和代码块），全空白时给一行占位。 */
    private fun bodyText(raw: String): String {
        val trimmed = raw.trimEnd()
        return if (trimmed.isBlank()) EMPTY_BODY else trimmed
    }

    private fun tagsYaml(tags: List<String>): String {
        val clean = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return "tags: []\n"
        return buildString {
            append("tags:\n")
            clean.forEach { append("  - ").append(yaml(it)).append('\n') }
        }
    }

    /** 全部导出里每篇的正文块（不含篇间分隔符，末尾不带换行）。 */
    private fun noteBlock(note: Note): String = buildString {
        append("## ").append(displayTitle(note.title)).append("\n\n")
        metaLine(note)?.let { append(it).append("\n\n") }
        append(bodyText(note.content))
    }

    /** 全部导出省略 front matter 后保留的元信息：一行斜体（更新时间 + 标签），都没有就不写。 */
    private fun metaLine(note: Note): String? {
        val parts = mutableListOf<String>()
        if (note.updatedAt > 0L) parts += "更新于 " + time(note.updatedAt)
        val tags = note.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (tags.isNotEmpty()) parts += "标签：" + tags.joinToString("、")
        return if (parts.isEmpty()) null else "*" + parts.joinToString(" · ") + "*"
    }

    /** 分组：分类按 folders 的 order 稳定排序，未分类排最后；每组按更新时间倒序。 */
    private fun groups(notes: List<Note>, folders: List<Folder>): List<Pair<String, List<Note>>> {
        val orderedFolders = folders.sortedBy { it.order }
        val known = orderedFolders.map { it.id }.toHashSet()
        val byFolder = notes.groupBy { it.folderId }
        val out = mutableListOf<Pair<String, List<Note>>>()
        for (folder in orderedFolders) {
            val list = byFolder[folder.id].orEmpty()
            if (list.isNotEmpty()) {
                out += folder.name.trim().ifBlank { UNSORTED } to sortNotes(list)
            }
        }
        val loose = notes.filter { it.folderId.isBlank() || it.folderId !in known }
        if (loose.isNotEmpty()) out += UNSORTED to sortNotes(loose)
        return out
    }

    private fun sortNotes(list: List<Note>): List<Note> = list.sortedWith(
        compareByDescending<Note> { it.updatedAt }
            .thenByDescending { it.createdAt }
            .thenBy { it.id }
    )

    /** 文件名安全化：去非法字符与控制字符、去首尾空白与结尾点号、按码点截 40，空则「无标题」。 */
    private fun safeName(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            // 控制字符含 \n \t \r，留着会把文件名拆成多行 / 被文件管理器截断
            if (ch.isISOControl() || ILLEGAL_CHARS.indexOf(ch) >= 0) continue
            sb.append(ch)
        }
        var name = sb.toString().trim()
        // 按码点截断：emoji / 生僻字是代理对，按 Char 截会切断成乱码
        if (name.codePointCount(0, name.length) > MAX_NAME) {
            name = name.substring(0, name.offsetByCodePoints(0, MAX_NAME))
        }
        name = name.trim().trimEnd('.', ' ')
        return name.ifEmpty { UNTITLED }
    }

    /** 需要时才加双引号，避免普通标题（如「今天的想法」）被引号糊满。 */
    private fun yaml(raw: String): String {
        if (isPlainSafe(raw)) return raw
        return buildString {
            append('"')
            for (ch in raw) {
                when {
                    ch == '\\' -> append("\\\\")
                    ch == '"' -> append("\\\"")
                    ch == '\n' -> append("\\n")
                    ch == '\r' -> append("\\r")
                    ch == '\t' -> append("\\t")
                    ch.isISOControl() -> append("\\u").append(String.format(Locale.ROOT, "%04x", ch.code))
                    else -> append(ch)
                }
            }
            append('"')
        }
    }

    /**
     * YAML 裸标量安全判定：
     * - 非空、无首尾空白；
     * - 首字符不能是 YAML 指示符 / 数字 / `+` `.` `~`（否则 `2026-12-03` 会变 date、`123` 会变 int、`.inf` 会变 float）；
     * - 整串不能是 `null/true/false/yes/no/on/off/~`（忽略大小写，否则会被解析成 null / bool）；
     * - `:` 后跟空格**或位于行尾**、` #`、引号 / 反斜杠 / 控制字符都要加引号。
     *   行尾冒号是重点：`title: 结论:` 会让整段 front matter 报 mapping values are not allowed here。
     */
    private fun isPlainSafe(raw: String): Boolean {
        if (raw.isEmpty() || raw != raw.trim()) return false
        val first = raw[0]
        if (first in "-?:,[]{}#&*!|>'\"%@`~+." || first == ' ' || first.isDigit()) return false
        if (raw.lowercase(Locale.ROOT) in YAML_RESERVED) return false
        for (i in raw.indices) {
            val ch = raw[i]
            if (ch.isISOControl() || ch == '"' || ch == '\\') return false
            if (ch == ':' && (i + 1 >= raw.length || raw[i + 1] == ' ')) return false
            if (ch == '#' && i > 0 && raw[i - 1] == ' ') return false
        }
        return true
    }

    private fun time(ts: Long): String = format(ts, TIME_PATTERN)

    private fun day(ts: Long): String = format(ts, DAY_PATTERN)

    /** 时间戳 0 视为「没有」：导出成空串而不是 1970-01-01。 */
    private fun format(ts: Long, pattern: String): String {
        if (ts <= 0L) return ""
        return SimpleDateFormat(pattern, Locale.ROOT).format(Date(ts))
    }
}
