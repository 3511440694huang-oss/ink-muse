package com.inkspire.muse

import com.inkspire.muse.data.Note
import com.inkspire.muse.ui.notes.MAX_LINK_TITLE
import com.inkspire.muse.ui.notes.backlinkIndex
import com.inkspire.muse.ui.notes.backlinksOf
import com.inkspire.muse.ui.notes.NoteLink
import com.inkspire.muse.ui.notes.normalizeLinkTitle
import com.inkspire.muse.ui.notes.outgoingTitles
import com.inkspire.muse.ui.notes.parseNoteLinks
import com.inkspire.muse.ui.notes.related
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 双链纯逻辑：解析、去重、标题归一化、正/反向匹配。纯 JVM，不碰 Android。 */
class LinksTest {

    private fun note(
        id: String,
        title: String,
        content: String = "",
        updatedAt: Long = 0L,
        trashedAt: Long = 0L,
        archived: Boolean = false,
    ): Note = Note(
        id = id,
        title = title,
        content = content,
        updatedAt = updatedAt,
        trashedAt = trashedAt,
        archived = archived,
    )

    // ---------------------------------------------------------------- 解析

    @Test
    fun parsesSingleLinkWithRange() {
        val text = "先读 [[深度工作]] 再说"
        val links = parseNoteLinks(text)
        assertEquals(1, links.size)
        assertEquals("深度工作", links[0].title)
        // range 是含方括号的原始区间，UI 做高亮/点击定位时直接用它切原文
        assertEquals("[[深度工作]]", text.substring(links[0].range))
    }

    @Test
    fun dedupesSameTitleKeepingFirstOrder() {
        val links = parseNoteLinks("[[A]] 中间 [[B]] 再来一次 [[A]]")
        assertEquals(listOf("A", "B"), links.map { it.title })
        // range 指向第一次出现的位置，不是最后一次
        assertEquals(0, links[0].range.first)
    }

    @Test
    fun handlesChineseAndEnglishMixed() {
        val text = "今天读 [[Deep Work 深度工作]]，再看 [[AI 笔记]]，最后补一条 [[todo]]"
        assertEquals(listOf("Deep Work 深度工作", "AI 笔记", "todo"), outgoingTitles(text))
    }

    @Test
    fun keepsSixtyCharTitleAndDropsLonger() {
        val sixty = "标".repeat(MAX_LINK_TITLE)
        val sixtyOne = "标".repeat(MAX_LINK_TITLE + 1)
        assertEquals(1, parseNoteLinks("[[$sixty]]").size)
        assertTrue(parseNoteLinks("[[$sixtyOne]]").isEmpty())
    }

    @Test
    fun dropsEmptyAndUnbalancedBrackets() {
        assertTrue(parseNoteLinks("[[]]").isEmpty())
        assertTrue(parseNoteLinks("[[   ]]").isEmpty())
        assertTrue(parseNoteLinks("[[没有闭合").isEmpty())
        assertTrue(parseNoteLinks("普通正文没有链接").isEmpty())
        // 标题里带换行视为跨行误配，不当成链接
        assertTrue(parseNoteLinks("[[第一行\n第二行]]").isEmpty())
    }

    @Test
    fun skipsUnclosedLinkAndParsesInnerOne() {
        // 外层漏了闭括号：不能把「附件 和 [[另一篇」吞成一条垃圾 chip，内层那篇才是真链接
        assertEquals(listOf("另一篇"), parseNoteLinks("见 [[附件 和 [[另一篇]]").map { it.title })
        // 括号正常嵌套时也只取最内层那一篇
        assertEquals(listOf("b"), parseNoteLinks("[[a [[b]] c]]").map { it.title })
        // 只剩半个括号（标题里残留方括号）也不拼成假标题
        assertTrue(parseNoteLinks("[[a [[b] c]]").isEmpty())
    }

    @Test
    fun trimsTitleWhitespace() {
        val links = parseNoteLinks("[[  周报  ]]")
        assertEquals(1, links.size)
        assertEquals("周报", links[0].title)
    }

    // ---------------------------------------------------------------- 匹配

    @Test
    fun relatedResolvesOutgoingIgnoringCaseAndSpace() {
        val target = note("n1", "周报", "本周见 [[B 计划]]，另外 [[还不存在]] 也记一下")
        val plan = note("n2", "b 计划", "内容")
        val rel = related(target, listOf(target, plan))
        assertEquals(2, rel.outgoing.size)
        assertEquals("B 计划", rel.outgoing[0].first)
        assertEquals("n2", rel.outgoing[0].second?.id)
        assertNull(rel.outgoing[1].second)
        assertTrue(rel.backlinks.isEmpty())
    }

    @Test
    fun relatedFindsBacklinksAndExcludesSelf() {
        val target = note("n1", "周报", "正文")
        val a = note("n2", "日记", "参考 [[周报]] 的格式", updatedAt = 100L)
        val b = note("n3", "会议", "见 [[ 周报 ]] 第二节", updatedAt = 200L)
        val rel = related(target, listOf(target, a, b))
        // 反链按最近更新倒序
        assertEquals(listOf("n3", "n2"), rel.backlinks.map { it.id })
        // 编辑器单独用的是 backlinksOf，结果必须和 related() 里的反链一致
        assertEquals(listOf("n3", "n2"), backlinksOf(target, listOf(target, a, b)).map { it.id })
    }

    @Test
    fun relatedTreatsBlankTitleAsUntitled() {
        val blank = note("n1", "", "随手写")
        val linker = note("n2", "索引", "回看 [[无标题]] 那条")
        val rel = related(blank, listOf(blank, linker))
        assertEquals(1, rel.backlinks.size)
        assertEquals("n2", rel.backlinks[0].id)
        // 反向：空标题笔记也能通过 [[无标题]] 指回另一条空标题笔记
        val other = note("n3", "", "<- 这里用 [[无标题]] 指到上面")
        val rel2 = related(other, listOf(blank, other))
        assertEquals("n1", rel2.outgoing[0].second?.id)
    }

    @Test
    fun relatedSkipsTrashedNotes() {
        val target = note("n1", "周报", "见 [[旧稿]]")
        val trashed = note("n2", "旧稿", "被删了", trashedAt = 123L)
        val rel = related(target, listOf(target, trashed))
        assertNull(rel.outgoing[0].second)
        assertEquals(0, rel.backlinks.size)
    }

    @Test
    fun relatedMatchesArchivedNotesButSkipsTrash() {
        // 归档笔记仍然算存在：[[旧稿]] 要能命中它（chip 可点、点进去编辑器能取消归档），
        // 否则会显示「+ 创建」，一按就建出同名重复笔记
        val target = note("n1", "周报", "见 [[旧稿]]")
        val archived = note("n2", "旧稿", "旧稿正文", archived = true)
        val rel = related(target, listOf(target, archived))
        assertEquals("n2", rel.outgoing[0].second?.id)
        // 归档笔记正文里的引用也照常算反链（只排回收站）
        val archivedRef = note("n3", "归档日记", "见 [[周报]]", archived = true)
        assertEquals(listOf("n3"), related(target, listOf(target, archivedRef)).backlinks.map { it.id })
    }

    @Test
    fun backlinkIndexGroupsByTitleOncePerNote() {
        val a = note("n1", "周报", "正文")
        val b = note("n2", "日记", "见 [[周报]]，再看 [[周报]]", updatedAt = 10L)
        val c = note("n3", "会议", "[[ 周报 ]]", updatedAt = 20L)
        val trashed = note("n4", "旧的", "[[周报]]", trashedAt = 1L)
        val archived = note("n5", "归档", "[[周报]]", archived = true)
        val all = listOf(a, b, c, trashed, archived)
        val idx = backlinkIndex(all)
        // 同一篇里的重复引用只记一次；组内按最近更新倒序；回收站不参与、归档照常参与
        assertEquals(listOf("n3", "n2", "n5"), idx["周报"]?.map { it.id })
        assertEquals(2, backlinkIndex(listOf(a, b, c))["周报"]?.size)
        // 编辑器缓存索引后查表的结果，必须和单篇 backlinksOf 一致
        assertEquals(backlinksOf(a, all).map { it.id }, idx["周报"]?.map { it.id })
    }

    @Test
    fun relatedPicksMostRecentlyUpdatedDuplicateTitle() {
        val target = note("n1", "周报", "见 [[同名]]")
        val old = note("n2", "同名", "", updatedAt = 10L)
        val fresh = note("n3", "同名", "", updatedAt = 99L)
        val rel = related(target, listOf(target, old, fresh))
        assertEquals("n3", rel.outgoing[0].second?.id)
    }

    @Test
    fun normalizeLinkTitleFallsBackToUntitled() {
        assertEquals("无标题", normalizeLinkTitle("   "))
        assertEquals("周报", normalizeLinkTitle(" 周报 "))
        assertEquals("b plan", normalizeLinkTitle(" B Plan "))
    }

    @Test
    fun emptyNoteHasNoRelations() {
        val rel = related(note("n1", "空"), listOf(note("n1", "空")))
        assertTrue(rel.isEmpty)
        assertEquals(emptyList<NoteLink>(), parseNoteLinks(""))
    }
}
