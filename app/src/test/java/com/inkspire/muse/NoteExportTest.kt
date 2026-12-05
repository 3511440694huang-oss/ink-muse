package com.inkspire.muse

import com.inkspire.muse.data.Folder
import com.inkspire.muse.data.Note
import com.inkspire.muse.ui.notes.NoteExport
import java.io.IOException
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Markdown 导出的单测（纯 JVM：不碰 org.json / android，只 new Note / Folder）。
 *
 * 时间戳全部用固定值构造，断言里的时间字符串也用同一套格式化，跑测时区不同也能过。
 */
class NoteExportTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }.timeInMillis

    private fun fmt(ts: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(ts))

    /** 导出说明行含「现在」：两次调用可能跨分钟，比较前把时间戳抹平，避免 59 秒边界闪断。 */
    private fun normalizeStamp(text: String): String =
        text.replaceFirst(Regex("导出时间：\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}"), "导出时间：<ts>")

    private fun note(
        id: String = "n1",
        title: String = "",
        content: String = "",
        folderId: String = "",
        tags: List<String> = emptyList(),
        created: Long = 0L,
        updated: Long = 0L,
    ): Note = Note(
        id = id,
        title = title,
        content = content,
        folderId = folderId,
        tags = tags.toMutableList(),
        createdAt = created,
        updatedAt = updated,
    )

    // ---------------------------------------------------------- 单篇 front matter

    @Test
    fun oneWritesFrontMatterFieldsInContractOrder() {
        val created = at(2026, 12, 3, 9, 30)
        val updated = at(2026, 12, 3, 10, 15)
        val out = NoteExport.one(
            note(
                title = "晨间随笔",
                content = "第一行\n第二行",
                tags = listOf("灵感", "项目/墨语"),
                created = created,
                updated = updated,
            ),
            "工作",
        )
        val lines = out.lines()
        assertEquals("---", lines[0])
        assertEquals("title: 晨间随笔", lines[1])
        // 时间戳以数字开头：按 YAML 类型规则会被解析成 date，必须加双引号
        assertEquals("created: \"${fmt(created)}\"", lines[2])
        assertEquals("updated: \"${fmt(updated)}\"", lines[3])
        assertEquals("folder: 工作", lines[4])
        assertEquals("tags:", lines[5])
        assertEquals("  - 灵感", lines[6])
        assertEquals("  - 项目/墨语", lines[7])
        assertEquals("---", lines[8])
        assertEquals("", lines[9])
        assertEquals("# 晨间随笔", lines[10])
        assertEquals("", lines[11])
        assertEquals("第一行", lines[12])
        assertEquals("第二行", lines[13])
        // 文件以单个换行收尾，不堆空行
        assertTrue(out.endsWith("第二行\n"))
        assertEquals("", lines.last())
    }

    @Test
    fun oneUsesUntitledWhenTitleIsBlank() {
        val out = NoteExport.one(note(title = "   ", content = "正文"), null)
        assertTrue(out.contains("title: 无标题\n"))
        assertTrue(out.contains("# 无标题\n"))
        // 文件里没有 `# `（空标题）这种半截标题
        assertFalse(out.contains("# \n"))
    }

    @Test
    fun oneFlattensNewlineInTitle() {
        val out = NoteExport.one(note(title = "第一行\n第二行", content = "x"), "工作")
        assertTrue(out.contains("# 第一行 第二行\n"))
    }

    @Test
    fun oneFallsBackToUnsortedFolderWhenUnknown() {
        assertTrue(NoteExport.one(note(title = "a"), null).contains("folder: 未分类\n"))
        assertTrue(NoteExport.one(note(title = "a"), "   ").contains("folder: 未分类\n"))
    }

    @Test
    fun oneFallsBackToPlaceholderForBlankBody() {
        val out = NoteExport.one(note(title = "空笔记", content = "\n  \n\t"), "工作")
        assertTrue(out.endsWith("# 空笔记\n\n_（空白笔记）_\n"))
    }

    @Test
    fun oneKeepsLeadingIndentAndTrimsTrailingBlankLines() {
        val out = NoteExport.one(note(title = "代码", content = "  缩进一行\n\n\n"), "工作")
        assertTrue(out.endsWith("# 代码\n\n  缩进一行\n"))
    }

    @Test
    fun oneWritesTagsAsYamlListAndEmptyAsFlowSequence() {
        val two = NoteExport.one(note(title = "a", tags = listOf("灵感", "项目/墨语")), "工作")
        assertTrue(two.contains("tags:\n  - 灵感\n  - 项目/墨语\n"))

        val none = NoteExport.one(note(title = "a"), "工作")
        assertTrue(none.contains("tags: []\n"))
    }

    @Test
    fun oneQuotesYamlOnlyWhenNeeded() {
        val out = NoteExport.one(note(title = "时间: 备忘 #1"), "工作 #2")
        assertTrue(out.contains("title: \"时间: 备忘 #1\"\n"))
        assertTrue(out.contains("folder: \"工作 #2\"\n"))
        // 普通标题不加引号，导出文件保持干净
        val plain = NoteExport.one(note(title = "今天的想法"), "工作")
        assertTrue(plain.contains("title: 今天的想法\n"))
    }

    @Test
    fun oneQuotesScalarThatEndsWithColon() {
        // 行尾半角冒号：`title: 结论:` 会让整段 front matter 报 mapping values are not allowed here
        val out = NoteExport.one(note(title = "结论:"), "工作")
        assertTrue(out.contains("title: \"结论:\"\n"))
        assertFalse(out.contains("title: 结论:\n"))
        // folder / tags 同一规则
        val folder = NoteExport.one(note(title = "a"), "工作:")
        assertTrue(folder.contains("folder: \"工作:\"\n"))
        val tag = NoteExport.one(note(title = "a", tags = listOf("灵感:")), "工作")
        assertTrue(tag.contains("  - \"灵感:\"\n"))
    }

    @Test
    fun oneQuotesScalarsYamlWouldParseAsOtherTypes() {
        // 这些裸标量会被 YAML 解析成 date / int / 六十进制数 / bool / null，回读时标题就变了
        val risky = listOf("2026-12-03", "123", "12:30", "true", "YES", "null", "~", "off")
        risky.forEach { value ->
            val out = NoteExport.one(note(title = value), "工作")
            assertTrue("title<$value>", out.contains("title: \"$value\"\n"))
            assertTrue("folder<$value>", NoteExport.one(note(title = "a"), value).contains("folder: \"$value\"\n"))
            val tag = NoteExport.one(note(title = "a", tags = listOf(value)), "工作")
            assertTrue("tag<$value>", tag.contains("  - \"$value\"\n"))
        }
        // 数字开头但本身不是类型的标题也保守加引号，确保不会回读成日期 / 数字
        assertTrue(NoteExport.one(note(title = "2026年的计划"), "工作").contains("title: \"2026年的计划\"\n"))
        // 不含类型歧义的标题保持裸标量
        assertTrue(NoteExport.one(note(title = "第 2026 天"), "工作").contains("title: 第 2026 天\n"))
    }

    @Test
    fun oneWritesEmptyTimestampsForZeroValues() {
        val out = NoteExport.one(note(title = "无时间"), "工作")
        assertTrue(out.contains("created: \"\"\n"))
        assertTrue(out.contains("updated: \"\"\n"))
    }

    // ---------------------------------------------------------- 全部导出

    @Test
    fun allGroupsByFolderAndSortsByUpdatedDesc() {
        val folders = listOf(
            Folder("f1", "工作", order = 0),
            Folder("f2", "生活", order = 1),
        )
        val oldWork = note(id = "a", title = "旧工作", folderId = "f1", updated = at(2026, 12, 1, 8, 0))
        val newWork = note(id = "b", title = "新工作", folderId = "f1", updated = at(2026, 12, 3, 8, 0))
        val life = note(id = "c", title = "生活记", folderId = "f2", updated = at(2026, 12, 2, 8, 0))
        val loose = note(id = "d", title = "散记", folderId = "", updated = at(2026, 12, 2, 9, 0))

        // folders 故意倒序传入：分组顺序应跟着 order，而不是入参顺序
        val out = NoteExport.all(listOf(oldWork, newWork, life, loose), folders.reversed())

        assertTrue(out.startsWith("导出时间："))
        assertTrue(out.contains("共 4 篇笔记 · 3 个分类"))
        val work = out.indexOf("# 工作")
        val f2 = out.indexOf("# 生活")
        val unsorted = out.indexOf("# 未分类")
        assertTrue(work in 0 until f2)
        assertTrue(f2 < unsorted)
        // 组内更新时间倒序
        assertTrue(out.indexOf("## 新工作") < out.indexOf("## 旧工作"))
        // 无分类 / 已删分类的笔记归「未分类」且在最后
        assertTrue(out.indexOf("## 散记") > unsorted)
    }

    @Test
    fun allSeparatesNotesWithHorizontalRule() {
        val folders = listOf(Folder("f1", "工作", order = 0))
        val newer = note(id = "a", title = "新的", folderId = "f1", updated = at(2026, 12, 3, 8, 0))
        val older = note(id = "b", title = "旧的", folderId = "f1", updated = at(2026, 12, 1, 8, 0))
        val out = NoteExport.all(listOf(older, newer), folders)

        assertTrue(out.contains("\n---\n\n## 旧的"))
        // 第一组第一篇文章前不加分隔线
        assertFalse(out.contains("# 工作\n\n---"))
    }

    @Test
    fun allKeepsMetaLineWithUpdatedAndTags() {
        val folders = listOf(Folder("f1", "工作", order = 0))
        val n = note(
            title = "带标签",
            content = "正文",
            folderId = "f1",
            tags = listOf("灵感"),
            updated = at(2026, 12, 3, 10, 5),
        )
        val out = NoteExport.all(listOf(n), folders)
        assertTrue(out.contains("*更新于 ${fmt(at(2026, 12, 3, 10, 5))} · 标签：灵感*"))
        // 全部导出省略 YAML front matter，不出现 `title:` 行
        assertFalse(out.contains("\ntitle: "))
    }

    @Test
    fun allUsesPlaceholderForEmptyBody() {
        val folders = listOf(Folder("f1", "工作", order = 0))
        val out = NoteExport.all(listOf(note(title = "空", folderId = "f1", updated = 1L)), folders)
        assertTrue(out.contains("## 空"))
        assertTrue(out.contains("_（空白笔记）_"))
    }

    @Test
    fun allWithEmptyLibraryOnlyWritesTheIntro() {
        val out = NoteExport.all(emptyList(), emptyList())
        assertTrue(out.startsWith("导出时间："))
        assertTrue(out.contains("共 0 篇笔记"))
        assertFalse(out.contains("个分类"))
        assertFalse(out.contains("# "))
    }

    @Test
    fun allToMatchesAllAndWritesThroughWriter() {
        val folders = listOf(Folder("f1", "工作", order = 0), Folder("f2", "生活", order = 1))
        val notes = listOf(
            note(
                id = "a", title = "甲", content = "正文甲", folderId = "f1",
                tags = listOf("灵感"), updated = at(2026, 12, 3, 9, 0),
            ),
            note(id = "b", title = "", content = "", folderId = "f2", updated = at(2026, 12, 2, 9, 0)),
            note(id = "c", title = "散记", content = "没有分类", folderId = "", updated = at(2026, 12, 1, 9, 0)),
        )
        val expected = normalizeStamp(NoteExport.all(notes, folders))

        // 流式入口写进 StringBuilder：内容必须与一次性 all() 完全一致
        val viaStringBuilder = buildString { NoteExport.allTo(this, notes, folders) }
        assertEquals(expected, normalizeStamp(viaStringBuilder))

        // UI 实际走 Writer（OutputStreamWriter 的同一多态路径），这里用 StringWriter 覆盖
        val viaWriter = StringWriter()
        NoteExport.allTo(viaWriter, notes, folders)
        assertEquals(expected, normalizeStamp(viaWriter.toString()))

        // 空库也一致
        assertEquals(
            normalizeStamp(NoteExport.all(emptyList(), emptyList())),
            normalizeStamp(buildString { NoteExport.allTo(this, emptyList(), emptyList()) }),
        )
    }

    // ---------------------------------------------------------- 文件名

    @Test
    fun fileNameStripsIllegalChars() {
        val out = NoteExport.fileName(note(title = "a/b\\c:d*e?f\"g<h>i|j"))
        assertEquals("abcdefghij.md", out)
    }

    @Test
    fun fileNameStripsControlCharsAndSurroundingSpaces() {
        assertEquals("第一行第二行.md", NoteExport.fileName(note(title = "  第一行\n第二行\t ")))
    }

    @Test
    fun fileNameTruncatesToFortyCodePoints() {
        val out = NoteExport.fileName(note(title = "墨".repeat(60)))
        assertEquals("墨".repeat(40) + ".md", out)
    }

    @Test
    fun fileNameDoesNotSplitSurrogatePairs() {
        val out = NoteExport.fileName(note(title = "😀".repeat(45)))
        assertEquals("😀".repeat(40) + ".md", out)
    }

    @Test
    fun fileNameFallsBackToUntitledWhenNothingIsLeft() {
        assertEquals("无标题.md", NoteExport.fileName(note(title = "")))
        assertEquals("无标题.md", NoteExport.fileName(note(title = "   ")))
        assertEquals("无标题.md", NoteExport.fileName(note(title = "///")))
        assertEquals("无标题.md", NoteExport.fileName(note(title = "...")))
    }

    @Test
    fun fileNameTrimsTrailingDotsAndSpaces() {
        assertEquals("笔记.md", NoteExport.fileName(note(title = "笔记 . ")))
    }

    @Test
    fun allFileNameFollowsDatePattern() {
        val name = NoteExport.allFileName()
        assertTrue(name.matches(Regex("墨语笔记-\\d{4}-\\d{2}-\\d{2}\\.md")))
    }

    // ---------------------------------------------------------- 错误文案

    @Test
    fun errorTextMapsCommonWriteFailures() {
        assertEquals("没有写入权限", NoteExport.errorText(SecurityException("denied")))
        assertEquals("存储空间不足", NoteExport.errorText(IOException("ENOSPC: No space left on device")))
        assertEquals("boom", NoteExport.errorText(IOException("boom")))
        assertTrue(NoteExport.errorText(IOException()).startsWith("未知错误"))
    }
}
