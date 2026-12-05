package com.inkspire.muse.ui.notes

import com.inkspire.muse.data.Note

/**
 * 笔记关联（双链）的纯逻辑：解析正文里的 `[[标题]]`，再把标题解析成真正的笔记。
 *
 * 这一层不 import 任何 Android 类型，单测直接跑 JVM；UI 只拿结果排版，
 * 不在这里读 Repo、不在这里判断导航——否则没法测。
 */

/** 正文里的一条出链。[range] 是含 `[[` `]]` 的原始区间，以后要做高亮/点击定位可以直接用。 */
data class NoteLink(val title: String, val range: IntRange)

/** 双链标题允许的最大长度（按 code point 数，emoji 也算 1 个字）。 */
const val MAX_LINK_TITLE: Int = 60

/** 空标题笔记参与匹配时统一用这个词（与 [parseNoteLinks] 里用户手写的 `[[无标题]]` 对齐）。 */
const val UNTITLED_LINK: String = "无标题"

/**
 * 扫描 `[[标题]]`。
 *
 * 规则（与契约 §5 一致）：
 * - 标题去首尾空格后 1..60 字；空标题、超长标题直接忽略（超长多半不是双链，是写错的括号）；
 * - 按出现顺序返回，同一个标题只留第一次（重复链不重复成 chip）；
 * - 括号不配对时直接停，不把后面的正文当成链接；外层漏写闭括号、里面又冒出 `[[` 时，
 *   判当前这对括号无效并把扫描点前移到内层，让真正的那篇正常解析；
 * - 标题里带换行（跨行配对）或多余方括号的不算链接，避免 `[[` 写在行尾时误吞半篇笔记。
 */
fun parseNoteLinks(text: String): List<NoteLink> {
    if (text.length < 4 || !text.contains("[[")) return emptyList()
    val out = ArrayList<NoteLink>()
    // 去重按「匹配时用的键」：忽略大小写，`[[Ai]]` 与 `[[ai]]` 是同一篇笔记
    val seen = HashSet<String>()
    var from = 0
    while (from < text.length) {
        val open = text.indexOf("[[", from)
        if (open < 0) break
        val close = text.indexOf("]]", open + 2)
        if (close < 0) break
        // 括号里又冒出 [[：这对括号不是链接，是漏写闭括号的正文。
        // 把扫描起点挪到内层那个 [[，让真正的那篇正常解析（否则会吞成「附件 和 [[另一篇」）。
        val nested = text.indexOf("[[", open + 2)
        if (nested in (open + 2) until close) {
            from = nested
            continue
        }
        val title = text.substring(open + 2, close).trim()
        val valid = title.isNotEmpty() &&
            title.codePointCount(0, title.length) <= MAX_LINK_TITLE &&
            title.indexOf('\n') < 0 && title.indexOf('\r') < 0 &&
            // 标题里不该再有方括号：半个括号漏写时别把它拼成一条假标题
            title.indexOf('[') < 0 && title.indexOf(']') < 0
        if (valid && seen.add(title.lowercase())) {
            out.add(NoteLink(title, open..(close + 1)))
        }
        from = close + 2
    }
    return out
}

/** 只要标题列表：给「出链 chips」这种不需要区间的地方用。 */
fun outgoingTitles(text: String): List<String> = parseNoteLinks(text).map { it.title }

/**
 * 标题归一化：去首尾空格、忽略大小写；空标题按 [UNTITLED_LINK] 处理。
 * 匹配只认这个键，展示仍然用用户写的原文。
 */
fun normalizeLinkTitle(raw: String): String =
    raw.trim().ifEmpty { UNTITLED_LINK }.lowercase()

/** 一篇笔记的匹配键。[Note.title] 为空时用「无标题」，与正文里写 `[[无标题]]` 能对上。 */
fun noteLinkKey(note: Note): String = normalizeLinkTitle(note.title)

/** 这篇笔记的出链 + 反链。 */
data class Related(
    /** 按正文出现顺序；第二个元素为 null 表示还没有这篇笔记（UI 显示「+ 创建」）。 */
    val outgoing: List<Pair<String, Note?>>,
    /** 引用了这篇笔记的其它笔记，最近更新的在前。 */
    val backlinks: List<Note>,
) {
    val isEmpty: Boolean get() = outgoing.isEmpty() && backlinks.isEmpty()
}

/**
 * 解析 [note] 的关联关系：
 * - 出链 = 正文 `[[标题]]` 按标题匹配现有笔记（忽略首尾空格/大小写，空标题=「无标题」）；
 * - 反链 = 其它笔记正文里写了 `[[本篇标题]]`。
 *
 * 已进回收站的笔记不参与匹配（它实际已经不在了，点进去也只会看到空态）；
 * 同名笔记取最近更新的那篇，保证同一次渲染里结果稳定。
 */
fun related(note: Note, all: List<Note>): Related {
    val index = linkedTitleIndex(all)
    val outgoing = outgoingTitles(note.content).map { title -> title to index[normalizeLinkTitle(title)] }
    return Related(outgoing = outgoing, backlinks = backlinksOf(note, all))
}

/**
 * 全库反链索引：被引用的标题键 → 引用它的笔记（不含回收站），组内最近更新在前。
 *
 * 编辑器按 [allNotes] 缓存这一份：之后标题每变一次只查一次表（O(1) 命中 + 过滤反链列表），
 * 不再把全库正文重新解析一遍——500+ 笔记时那是标题框每敲一个键的主线程开销。
 */
fun backlinkIndex(all: List<Note>): Map<String, List<Note>> {
    val map = HashMap<String, MutableList<Note>>()
    for (n in all) {
        // 只排回收站：归档笔记仍然「存在」，正文里的引用照常算反链（点进去能取消归档）
        if (n.trashedAt > 0L) continue
        if (!n.content.contains("[[")) continue
        // outgoingTitles 已经按标题去过重，同一篇里的重复引用不会重复计数
        for (title in outgoingTitles(n.content)) {
            map.getOrPut(normalizeLinkTitle(title)) { mutableListOf() }.add(n)
        }
    }
    return map.mapValues { (_, list) -> list.sortedByDescending { it.updatedAt } }
}

/**
 * 引用 [note] 的其它笔记（不含自己、不含回收站），最近更新的在前。
 * 单篇查询走 [backlinkIndex]；批量/编辑器场景请自己缓存索引，别每键重建一次。
 */
fun backlinksOf(note: Note, all: List<Note>): List<Note> =
    backlinkIndex(all)[noteLinkKey(note)].orEmpty().filter { it.id != note.id }

/**
 * 标题 → 笔记索引，给批量渲染用（编辑器每敲一个字都要重算关联，不能每次全表扫两遍）。
 * 只排回收站：归档笔记也算存在——出链要能点进去取消归档，否则正文里的 [[某归档笔记]]
 * 会变成「+ 创建」，一点就多出一条同名重复笔记。同名取最近更新的。
 */
fun linkedTitleIndex(all: List<Note>): Map<String, Note> {
    val best = HashMap<String, Note>()
    for (n in all) {
        if (n.trashedAt > 0L) continue
        val key = noteLinkKey(n)
        val cur = best[key]
        if (cur == null || n.updatedAt > cur.updatedAt) best[key] = n
    }
    return best
}
