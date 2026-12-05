package com.inkspire.muse.ui.notes

/**
 * 多级标签工具（纯 Kotlin，不依赖 Android，可直接单测）。
 *
 * 约定：标签用 "/" 分层（`项目/墨语`），最多 [MAX_DEPTH] 段、每段最多 [MAX_SEGMENT] 个字。
 * 数据层不变，仍是 `Note.tags: List<String>`；层级只体现在显示与筛选上，不动存储格式。
 *
 * 「字」按 code point 数：中文一个字、emoji 一个字，不会因为代理对被截半。
 * 所有查询函数对历史数据都尽量宽容（`a//b`、` a / b ` 这种能解析就解析），
 * 只有 [sanitize]（新输入的唯一入口）才做层数/长度校验。
 */
object Tags {

    const val SEPARATOR = "/"

    /** 最多 3 段：再深费眼睛，也让 chips 放不下。 */
    const val MAX_DEPTH = 3

    /** 每段最多 8 个字：一级 chips 一行能放下。 */
    const val MAX_SEGMENT = 8

    private val SPACES = Regex("\\s+")

    /**
     * 按 "/" 分段：去首尾空白、连续空白合成一个空格、丢弃空段。
     * 不做层数/长度校验——历史数据（可能超过 3 段）也要能显示。
     */
    fun split(tag: String): List<String> =
        tag.split(SEPARATOR)
            .map { it.trim().replace(SPACES, " ") }
            .filter { it.isNotEmpty() }

    /** 规范形态：`" 项目 // 墨语 "` -> `"项目/墨语"`；没有有效段时返回空串。 */
    fun normalize(tag: String): String = split(tag).joinToString(SEPARATOR)

    /** 一级标签：`"项目/墨语"` -> `"项目"`；空标签返回空串。 */
    fun topLevel(tag: String): String = split(tag).firstOrNull().orEmpty()

    /** 末段：`"项目/墨语"` -> `"墨语"`；一级标签返回自己。 */
    fun leaf(tag: String): String = split(tag).lastOrNull().orEmpty()

    /** 父路径（去掉末段）：一级标签返回空串，管理页的浅色小字用。 */
    fun parentPath(tag: String): String = split(tag).dropLast(1).joinToString(SEPARATOR)

    /**
     * [filter] 是 [tag] 本身或它的 "/" 前缀时命中。
     * 必须按段比较：`项目` 命中 `项目/墨语`，**不**命中 `项目X`（否则两个不相干的标签会串台）。
     */
    fun matches(tag: String, filter: String): Boolean {
        val parts = split(tag)
        val prefix = split(filter)
        if (prefix.isEmpty() || parts.size < prefix.size) return false
        for (i in prefix.indices) {
            if (parts[i] != prefix[i]) return false
        }
        return true
    }

    /**
     * [parent] 下的直接子段（不是完整路径）：去重、按字典序。
     * [parent] 传空串 = 全部一级标签；`parent` 本身不会出现在结果里。
     */
    fun children(tags: Collection<String>, parent: String): List<String> {
        val prefix = split(parent)
        val out = LinkedHashSet<String>()
        for (tag in tags) {
            val parts = split(tag)
            if (parts.size <= prefix.size) continue
            var samePrefix = true
            for (i in prefix.indices) {
                if (parts[i] != prefix[i]) {
                    samePrefix = false
                    break
                }
            }
            if (samePrefix) out.add(parts[prefix.size])
        }
        return out.sorted()
    }

    /**
     * 把 [old] 及其所有子标签的前缀替换成 [new]，按段重建后去重。
     *
     * 例：old=`项目`、new=`领域`：`项目/墨语` -> `领域/墨语`，`项目` -> `领域`。
     * [new] 为空 = 去掉这层前缀（命中的标签如果因此变空就被丢弃）。
     * [old] 无效时原样返回。
     */
    fun renamePrefix(tags: Collection<String>, old: String, new: String): List<String> {
        val oldParts = split(old)
        if (oldParts.isEmpty()) return tags.toList()
        val newParts = split(new)
        val out = LinkedHashSet<String>()
        for (tag in tags) {
            val parts = split(tag)
            var matched = parts.size >= oldParts.size
            if (matched) {
                for (i in oldParts.indices) {
                    if (parts[i] != oldParts[i]) {
                        matched = false
                        break
                    }
                }
            }
            val rebuilt = if (matched) newParts + parts.drop(oldParts.size) else parts
            val joined = rebuilt.joinToString(SEPARATOR)
            if (joined.isNotEmpty()) out.add(joined)
        }
        return out.toList()
    }

    /**
     * 新输入的唯一入口：去空白、合并连续 "/"、丢弃空段、按段重建。
     *
     * 超过 [MAX_DEPTH] 段、任一段超过 [MAX_SEGMENT] 个字、或没有任何有效字符时返回空串，
     * 由调用方给错误提示。**不做静默截断**：标签是用户数据，砍掉字比报错更糟。
     */
    fun sanitize(raw: String): String {
        val parts = split(raw)
        if (parts.isEmpty() || parts.size > MAX_DEPTH) return ""
        if (parts.any { codePointCount(it) > MAX_SEGMENT }) return ""
        return parts.joinToString(SEPARATOR)
    }

    private fun codePointCount(text: String): Int = text.codePointCount(0, text.length)
}
