package com.inkspire.muse

import com.inkspire.muse.ui.notes.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 多级标签纯逻辑：分段、前缀边界、子标签、重命名级联、输入校验。
 * 纯 JVM，不碰 Android（Tags 本身也不 import Android）。
 */
class TagsTest {

    // ---------------------------------------------------------------- 分段 / 取段

    @Test
    fun splitsMultiLevelPath() {
        assertEquals(listOf("a", "b", "c"), Tags.split("a/b/c"))
        assertEquals(listOf("项目", "墨语"), Tags.split("项目/墨语"))
    }

    @Test
    fun splitTrimsSegmentsAndDropsBlankPieces() {
        assertEquals(listOf("a", "b"), Tags.split(" a // b "))
        assertEquals(listOf("项目", "墨语"), Tags.split("项目/  墨语/"))
        assertEquals(emptyList<String>(), Tags.split("///"))
        assertEquals(emptyList<String>(), Tags.split(""))
    }

    @Test
    fun topLevelAndLeaf() {
        assertEquals("项目", Tags.topLevel("项目/墨语/子项"))
        assertEquals("子项", Tags.leaf("项目/墨语/子项"))
        // 一级标签：一级和末段都是自己
        assertEquals("项目", Tags.topLevel("项目"))
        assertEquals("项目", Tags.leaf("项目"))
        // 非法/空输入不抛异常，返回空串
        assertEquals("", Tags.topLevel(""))
        assertEquals("", Tags.leaf("///"))
    }

    @Test
    fun normalizeAndParentPath() {
        assertEquals("项目/墨语", Tags.normalize(" 项目 // 墨语 "))
        assertEquals("项目/墨语", Tags.parentPath("项目/墨语/子项"))
        assertEquals("", Tags.parentPath("项目"))
    }

    // ---------------------------------------------------------------- 前缀匹配

    @Test
    fun matchesRespectsSegmentBoundary() {
        // 一级命中它的子标签
        assertTrue(Tags.matches("项目/墨语", "项目"))
        assertTrue(Tags.matches("项目", "项目"))
        // 关键边界：项目 不能命中 项目X
        assertFalse(Tags.matches("项目X", "项目"))
        assertFalse(Tags.matches("项目X/子", "项目"))
        // 同段但不同文字的也不命中
        assertFalse(Tags.matches("项目/墨语", "项目/墨"))
        assertTrue(Tags.matches("项目/墨语", "项目/墨语"))
        // 反向（tag 比 filter 短）不命中
        assertFalse(Tags.matches("项目", "项目/墨语"))
        // 空 filter 不当作「全部命中」，避免调用方漏判
        assertFalse(Tags.matches("项目", ""))
        assertFalse(Tags.matches("", "项目"))
        // 空格容错
        assertTrue(Tags.matches(" 项目 / 墨语 ", "项目"))
    }

    // ---------------------------------------------------------------- 子标签

    @Test
    fun childrenReturnsDirectNextSegmentDedupedAndSorted() {
        val tags = listOf(
            "项目",
            "项目/设计",
            "项目/开发",
            "项目/开发/后端",
            "项目/设计",
            "其他",
            "项目X",
        )
        // 只返回直接下一段，孙子段不出现；去重、排序
        assertEquals(listOf("开发", "设计"), Tags.children(tags, "项目"))
        assertEquals(listOf("后端"), Tags.children(tags, "项目/开发"))
        // parent 空串 = 全部一级标签
        assertEquals(listOf("其他", "项目", "项目X"), Tags.children(tags, ""))
        assertEquals(emptyList<String>(), Tags.children(tags, "不存在"))
        // parent 自己不算自己的子标签
        assertEquals(emptyList<String>(), Tags.children(listOf("项目"), "项目"))
    }

    // ---------------------------------------------------------------- 重命名级联

    @Test
    fun renamePrefixCascadesToChildren() {
        val tags = listOf("项目", "项目/设计", "其他")
        assertEquals(listOf("领域", "领域/设计", "其他"), Tags.renamePrefix(tags, "项目", "领域"))
    }

    @Test
    fun renamePrefixReplacesOnlyWholeSegments() {
        // 项目X 不是 项目 的子标签，必须原样保留
        assertEquals(
            listOf("项目X/子", "领域/子"),
            Tags.renamePrefix(listOf("项目X/子", "项目/子"), "项目", "领域"),
        )
    }

    @Test
    fun renamePrefixDedupesAfterMerge() {
        // 改名后两篇笔记的标签会撞在一起：结果里只留一个
        assertEquals(
            listOf("项目/x"),
            Tags.renamePrefix(listOf("归档/x", "项目/x"), "归档", "项目"),
        )
        // 大小写不同也算不同标签（这里只测完全相同才去重）
        assertEquals(
            listOf("项目/x", "项目/X"),
            Tags.renamePrefix(listOf("归档/x", "项目/x", "项目/X"), "归档", "项目"),
        )
    }

    @Test
    fun renamePrefixCanInsertDeeperPathAndDropEmpty() {
        // 新路径可以比旧路径更深
        assertEquals(
            listOf("工作/项目/墨语"),
            Tags.renamePrefix(listOf("项目/墨语"), "项目", "工作/项目"),
        )
        // new 为空 = 去掉这层前缀；只由前缀组成的标签会被丢掉
        assertEquals(
            listOf("墨语"),
            Tags.renamePrefix(listOf("项目/墨语", "项目"), "项目", ""),
        )
        // old 无效时原样返回
        assertEquals(listOf("a/b"), Tags.renamePrefix(listOf("a/b"), "", "x"))
    }

    // ---------------------------------------------------------------- 新输入校验

    @Test
    fun sanitizeMergesSlashesAndTrims() {
        assertEquals("a/b", Tags.sanitize(" a // b "))
        assertEquals("项目/墨语", Tags.sanitize("项目/  墨语 "))
        assertEquals("项目", Tags.sanitize("//项目//"))
        assertEquals("项目/墨语/子项", Tags.sanitize("项目/墨语/子项"))
    }

    @Test
    fun sanitizeRejectsTooManyLevels() {
        // 3 段是上限，第 4 段非法（不静默截断，交给 UI 报错）
        assertEquals("ab/cd/ef", Tags.sanitize("ab/cd/ef"))
        assertEquals("", Tags.sanitize("a/b/c/d"))
    }

    @Test
    fun sanitizeRejectsTooLongSegment() {
        assertEquals("一二三四五六七八", Tags.sanitize("一二三四五六七八"))
        assertEquals("", Tags.sanitize("一二三四五六七八九"))
        assertEquals("", Tags.sanitize("项目/一二三四五六七八九"))
        // 「字」按 code point 算：8 个 emoji 是 16 个 UTF-16 单元，但仍是 8 个字
        assertEquals("😀😀😀😀😀😀😀😀", Tags.sanitize("😀😀😀😀😀😀😀😀"))
        assertEquals("", Tags.sanitize("😀😀😀😀😀😀😀😀😀"))
    }

    @Test
    fun sanitizeRejectsBlankInput() {
        assertEquals("", Tags.sanitize(""))
        assertEquals("", Tags.sanitize("   "))
        assertEquals("", Tags.sanitize("///"))
        assertEquals("", Tags.sanitize(" / / "))
    }

    @Test
    fun sanitizeCollapsesInnerWhitespaceWithoutSplittingSegments() {
        assertEquals("a b", Tags.sanitize("a \n b"))
    }
}
