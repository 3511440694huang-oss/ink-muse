package com.inkspire.muse.ui.notes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Folder
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseGroupColumn
import com.inkspire.muse.ui.components.MuseGroupItem
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.components.MuseSectionHeader
import com.inkspire.muse.ui.components.MuseTag
import com.inkspire.muse.ui.components.MuseTopBar
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

/**
 * 分类与标签管理：改名不影响引用（id 不变）、重名拦截、删除前告知影响条数。
 */
@Composable
fun FoldersScreen(nav: MuseNavigator) {
    val c = palette()
    val folders by Repo.folders.collectAsState()
    val notes by Repo.notes.collectAsState()

    var newFolder by remember { mutableStateOf("") }
    var folderError by remember { mutableStateOf("") }
    var renamingId by remember { mutableStateOf<String?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    var confirmDeleteTag by remember { mutableStateOf<String?>(null) }

    var newTag by remember { mutableStateOf("") }
    var tagError by remember { mutableStateOf("") }
    var renamingTag by remember { mutableStateOf<String?>(null) }
    // 标签词表（SettingsStore 持久化）：新建的 0 篇空标签也要立刻出现在分组里
    var vocab by remember { mutableStateOf(SettingsStore.tagVocab()) }

    // 标签按一级分组：组头 = 一级名，行 = 它下面的完整路径（含一级自己）。
    // 统计口径：回收站不计；组头「N 篇」按 note.id 去重（一篇同时挂「项目」和「项目/墨语」只算一次）。
    // 词表 ∪ 笔记里实际出现的标签：老版本笔记没进过词表也能显示。
    val tagGroups: List<TagGroup> = remember(notes, vocab) {
        val counts = LinkedHashMap<String, Int>()
        val topNotes = LinkedHashMap<String, MutableSet<String>>()
        notes.filter { it.trashedAt == 0L }.forEach { note ->
            // 同一篇里的等价标签先归一化再去重，别让 " a / b " 和 "a/b" 各算一次
            val used = note.tags
                .mapNotNull { raw -> Tags.normalize(raw).takeIf { clean -> clean.isNotEmpty() } }
                .distinct()
            used.forEach { tag -> counts[tag] = (counts[tag] ?: 0) + 1 }
            used.forEach { tag ->
                val top = Tags.topLevel(tag)
                if (top.isNotEmpty()) topNotes.getOrPut(top) { mutableSetOf() }.add(note.id)
            }
        }
        val allTags = LinkedHashSet<String>()
        allTags.addAll(counts.keys)
        vocab.forEach { raw ->
            val tag = Tags.normalize(raw)
            if (tag.isNotEmpty()) allTags.add(tag)
        }
        val grouped = LinkedHashMap<String, MutableList<TagEntry>>()
        allTags.forEach { tag ->
            val top = Tags.topLevel(tag)
            if (top.isNotEmpty()) {
                grouped.getOrPut(top) { mutableListOf() }.add(TagEntry(tag = tag, notes = counts[tag] ?: 0))
            }
        }
        grouped.entries.map { (top, rows) ->
            TagGroup(
                top = top,
                // 组头按笔记去重；只有空标签的组是 0 篇
                total = topNotes[top]?.size ?: 0,
                // 一级自己排最前（它是这组的「根」），其余按末段字典序
                rows = rows.sortedWith(
                    compareBy<TagEntry> { if (it.tag == top) 0 else 1 }.thenBy { Tags.leaf(it.tag) },
                ),
            )
        }.sortedWith(compareByDescending<TagGroup> { it.total }.thenBy { it.top })
    }
    val allTagNames: List<String> = tagGroups.flatMap { group -> group.rows.map { it.tag } }

    /**
     * 级联改名的每个结果都必须仍满足「≤3 段、每段 ≤8 字」，否则弹窗里直接报错不写入。
     * 只检查命中 old 前缀的标签：没被改到的历史标签不参与判断，也不该挡住这次改名。
     * @return 第一个非法结果，null = 全部可用
     */
    fun cascadeRenameInvalid(old: String, new: String): String? {
        fun renamedOf(tag: String): String =
            Tags.renamePrefix(listOf(tag), old, new).firstOrNull().orEmpty()

        for (note in notes) {
            for (tag in note.tags) {
                if (!Tags.matches(tag, old)) continue
                val renamed = renamedOf(tag)
                if (renamed.isEmpty() || Tags.sanitize(renamed).isEmpty()) return renamed
            }
        }
        // 词表里的 0 篇空标签也可能被改深（例如把 a 改成 工作/项目）
        for (tag in vocab) {
            if (!Tags.matches(tag, old)) continue
            val renamed = renamedOf(tag)
            if (renamed.isEmpty() || Tags.sanitize(renamed).isEmpty()) return renamed
        }
        return null
    }

    /** 新建标签校验：null = 可用，否则是错误文案（与分类的 validateName 同一套口径）。 */
    fun validateNewTag(raw: String): String? {
        if (raw.isBlank()) return "标签不能为空"
        val clean = Tags.sanitize(raw)
        if (clean.isEmpty()) return "最多 ${Tags.MAX_DEPTH} 层，每层不超过 ${Tags.MAX_SEGMENT} 个字"
        if (RESERVED_NAMES.any { normalizeName(it) == normalizeName(clean) }) return "「$clean」是系统保留名"
        if (allTagNames.any { normalizeName(it) == normalizeName(clean) }) return "已有同名标签"
        if (allTagNames.size >= 50) return "已达上限 50 个"
        return null
    }

    /** 重命名校验：允许「改成自己」（等于没改），其余同名项仍然拦，级联结果超限也拦。 */
    fun validateRenamedTag(raw: String, old: String): String? {
        if (raw.isBlank()) return "标签不能为空"
        val clean = Tags.sanitize(raw)
        if (clean.isEmpty()) return "最多 ${Tags.MAX_DEPTH} 层，每层不超过 ${Tags.MAX_SEGMENT} 个字"
        if (clean == old) return null
        if (RESERVED_NAMES.any { normalizeName(it) == normalizeName(clean) }) return "「$clean」是系统保留名"
        if (allTagNames.any { it != old && normalizeName(it) == normalizeName(clean) }) return "已有同名标签"
        val bad = cascadeRenameInvalid(old, clean)
        if (bad != null) return "改名后「$bad」会超过 ${Tags.MAX_DEPTH} 层或每层 ${Tags.MAX_SEGMENT} 字"
        return null
    }

    fun countOf(folderId: String): Int = notes.count { it.folderId == folderId && it.trashedAt == 0L }

    // statusBar inset 只在这一层吃一次：之前顶栏自己吃 inset、列表却从屏幕顶开始排版，
    // 于是「分类」这段标题会钻到顶栏（56dp）下面。现在顶栏和列表共用同一原点。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.page)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = MuseSize.TopBar + 8.dp,
                bottom = 40.dp,
            ),
        ) {
            item { MuseSectionHeader("分类") }
            item {
                Column(modifier = Modifier.padding(horizontal = MuseSize.PagePadding)) {
                    // 分组行卡：组首/组尾 16dp、组内 4dp 角、2dp 缝隙；组内不再画分隔线
                    MuseGroupColumn {
                        folders.sortedBy { it.order }.forEachIndexed { index, folder ->
                            MuseGroupItem(index = index, count = folders.size) {
                                FolderRow(
                                    name = folder.name,
                                    count = countOf(folder.id),
                                    canUp = index > 0,
                                    canDown = index < folders.size - 1,
                                    onUp = {
                                        val prev = folders.sortedBy { it.order }[index - 1]
                                        Repo.reorderFolder(folder.id, prev.order)
                                        Repo.reorderFolder(prev.id, folder.order)
                                    },
                                    onDown = {
                                        val next = folders.sortedBy { it.order }[index + 1]
                                        Repo.reorderFolder(folder.id, next.order)
                                        Repo.reorderFolder(next.id, folder.order)
                                    },
                                    onRename = {
                                        renamingId = folder.id
                                        renameDraft = folder.name
                                    },
                                    onDelete = { confirmDeleteId = folder.id },
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(MuseSize.Touch)
                                .clip(RoundedCornerShape(MuseSize.PillRadius))
                                .background(c.searchField)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                value = newFolder,
                                onValueChange = {
                                    newFolder = it
                                    folderError = validateName(it, folders.map { f -> f.name }, 30) ?: ""
                                },
                                singleLine = true,
                                textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                                cursorBrush = SolidColor(c.accent),
                                decorationBox = { inner ->
                                    Box {
                                        if (newFolder.isEmpty()) {
                                            Text(
                                                text = "新建分类",
                                                color = c.textSecondary.copy(alpha = 0.6f),
                                                fontSize = 16.sp,
                                                lineHeight = 24.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        MuseButton(
                            text = "添加",
                            enabled = newFolder.isNotBlank() && folderError.isEmpty(),
                            onClick = {
                                Repo.addFolder(newFolder)
                                newFolder = ""
                                folderError = ""
                            },
                        )
                    }
                    // 错误行做成展开/收起，输入过程中不会因为多一行字把下面的按钮顶跳
                    AnimatedVisibility(
                        visible = folderError.isNotEmpty(),
                        enter = expandVertically(tween(120)) + fadeIn(tween(120)),
                        exit = shrinkVertically(tween(120)) + fadeOut(tween(120)),
                    ) {
                        Text(
                            text = folderError,
                            color = c.danger,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            item { MuseSectionHeader("标签（按一级分组）") }
            item {
                Column(modifier = Modifier.padding(horizontal = MuseSize.PagePadding)) {
                    if (tagGroups.isEmpty()) {
                        Text(
                            text = "还没有标签。可以在笔记的 ⋯ 菜单里加，或在这里直接新建（可以直接写「项目/墨语」）。",
                            color = c.textSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = MuseSize.PagePadding),
                        )
                    }
                    tagGroups.forEach { group ->
                        TagGroupHeader(top = group.top, total = group.total)
                        // 每个一级标签各成一组：组首/组尾 16dp、组内 4dp 角、2dp 缝隙
                        MuseGroupColumn {
                            group.rows.forEachIndexed { index, row ->
                                MuseGroupItem(index = index, count = group.rows.size) {
                                    TagRow(
                                        tag = row.tag,
                                        count = row.notes,
                                        onRename = { renamingTag = row.tag },
                                        onDelete = { confirmDeleteTag = row.tag },
                                    )
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(MuseSize.Touch)
                                .clip(RoundedCornerShape(MuseSize.PillRadius))
                                .background(c.searchField)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                value = newTag,
                                onValueChange = {
                                    newTag = it
                                    // 与分类输入一致：删空后给「不能为空」，还没输入过不红（初值 tagError 为空）
                                    tagError = validateNewTag(it).orEmpty()
                                },
                                singleLine = true,
                                textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                                cursorBrush = SolidColor(c.accent),
                                decorationBox = { inner ->
                                    Box {
                                        if (newTag.isEmpty()) {
                                            Text(
                                                text = "新建标签，如 项目/墨语",
                                                color = c.textSecondary.copy(alpha = 0.6f),
                                                fontSize = 16.sp,
                                                lineHeight = 24.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        MuseButton(
                            text = "添加",
                            enabled = newTag.isNotBlank() && tagError.isEmpty() && Tags.sanitize(newTag).isNotEmpty(),
                            onClick = {
                                val tag = Tags.sanitize(newTag)
                                if (tag.isNotEmpty()) {
                                    // 标签没有独立存储：词表就是它的家（0 篇也能在分组/筛选里看到）
                                    val next = vocab + tag
                                    SettingsStore.setTagVocab(next)
                                    vocab = next
                                    newTag = ""
                                    tagError = ""
                                }
                            },
                        )
                    }
                    AnimatedVisibility(
                        visible = tagError.isNotEmpty(),
                        enter = expandVertically(tween(120)) + fadeIn(tween(120)),
                        exit = shrinkVertically(tween(120)) + fadeOut(tween(120)),
                    ) {
                        Text(
                            text = tagError,
                            color = c.danger,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }

        // 这里不再加 statusBars inset：外层已经吃过，再加一次顶栏会被推下去一截（双重 inset）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.page),
        ) {
            MuseTopBar(title = "分类与标签", onBack = { nav.pop() })
        }
    }

    renamingId?.let { id ->
        RenameDialog(
            initial = renameDraft,
            onDismiss = { renamingId = null },
            onConfirm = { value ->
                Repo.renameFolder(id, value)
                renamingId = null
            },
        )
    }

    // 标签重命名：改的是完整路径，级联到所有以它开头的标签（项目/墨语 -> 领域/墨语）
    renamingTag?.let { old ->
        RenameDialog(
            initial = old,
            title = "重命名标签",
            validate = { raw -> validateRenamedTag(raw, old) },
            onDismiss = { renamingTag = null },
            onConfirm = { raw ->
                val target = Tags.sanitize(raw)
                if (target.isNotEmpty() && target != old && validateRenamedTag(target, old) == null) {
                    // 1) 词表里同步替换（含 0 篇空标签）；只保留能通过 sanitize 的结果
                    val nextVocab = vocab.mapNotNull { tag ->
                        if (Tags.matches(tag, old)) Tags.renamePrefix(listOf(tag), old, target).firstOrNull() else tag
                    }.filter { it.isNotEmpty() }.toSet()
                    if (nextVocab != vocab) {
                        SettingsStore.setTagVocab(nextVocab)
                        vocab = nextVocab
                    }
                    // 2) 笔记逐篇级联。touch=false：不改正文的批量写入不该刷新 updatedAt，
                    //    否则列表排序跳动、这些笔记还会被踢出「每日回顾」池。
                    Repo.notes.value
                        .filter { note -> note.tags.any { Tags.matches(it, old) } }
                        .forEach { note ->
                            Repo.setNoteTags(note.id, Tags.renamePrefix(note.tags, old, target), touch = false)
                        }
                }
                renamingTag = null
            },
        )
    }

    confirmDeleteTag?.let { tag ->
        // 只删这个完整路径，不连带子标签（组头由现存标签派生，删完自然消失）
        val used = notes.count { note -> note.trashedAt == 0L && note.tags.any { Tags.normalize(it) == tag } }
        ConfirmDialog(
            visible = true,
            title = "删除标签「$tag」？",
            message = if (used == 0) {
                "还没有笔记在用这个标签，删除后从标签列表里移除。"
            } else {
                "会从 $used 条笔记上移除这个标签（不连带子标签），笔记本身不会删除。"
            },
            confirmText = "删除",
            danger = true,
            onConfirm = {
                // 词表与笔记两边一起删；touch=false 避免批量写标签刷新更新时间
                val nextVocab = vocab - tag
                SettingsStore.setTagVocab(nextVocab)
                vocab = nextVocab
                Repo.notes.value
                    .filter { note -> note.tags.any { Tags.normalize(it) == tag } }
                    .forEach { note ->
                        Repo.setNoteTags(
                            note.id,
                            note.tags.filterNot { Tags.normalize(it) == tag },
                            touch = false,
                        )
                    }
                confirmDeleteTag = null
            },
            onDismiss = { confirmDeleteTag = null },
        )
    }

    confirmDeleteId?.let { id ->
        val folder = folders.firstOrNull { it.id == id }
        ConfirmDialog(
            visible = true,
            title = "删除分类「${folder?.name ?: ""}」？",
            message = "${countOf(id)} 条笔记会移到未分类，笔记不会被删除。",
            confirmText = "删除",
            onConfirm = {
                Repo.deleteFolder(id)
                confirmDeleteId = null
            },
            onDismiss = { confirmDeleteId = null },
        )
    }
}

@Composable
private fun FolderRow(
    name: String,
    count: Int,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = palette()
    // 原来上移/下移/改名/删除四个常驻按钮各占 40dp，分类名只剩 6 个汉字左右的宽度。
    // 现在右侧只留一个 48dp「⋮」，四个动作收进菜单（删除 danger 放最后）。
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.Row)
            .padding(horizontal = MuseSize.PagePadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            color = c.textPrimary,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            // 分类名只有这里能改/看全，单行在窄屏上会截成省略号，给两行
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        MuseTag("$count 篇")
        Box {
            MuseIconButton(
                onClick = { menuOpen = true },
                contentDescription = "分类操作",
                size = MuseSize.Touch,
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = null,
                    tint = c.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                FolderMenuItem(text = "上移", enabled = canUp) {
                    menuOpen = false
                    onUp()
                }
                FolderMenuItem(text = "下移", enabled = canDown) {
                    menuOpen = false
                    onDown()
                }
                FolderMenuItem(text = "改名") {
                    menuOpen = false
                    onRename()
                }
                FolderMenuItem(text = "删除", danger = true) {
                    menuOpen = false
                    onDelete()
                }
            }
        }
    }
}

/** 分类菜单项：48dp 行高、danger 走错误色。 */
@Composable
private fun FolderMenuItem(
    text: String,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val c = palette()
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                color = when {
                    !enabled -> c.textSecondary.copy(alpha = 0.38f)
                    danger -> c.danger
                    else -> c.textPrimary
                },
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.heightIn(min = MuseSize.Touch),
    )
}

/** 标签分组：组头是一级标签，[rows] 是它下面所有完整路径（含一级自己）。 */
private data class TagEntry(val tag: String, val notes: Int)

private data class TagGroup(val top: String, val total: Int, val rows: List<TagEntry>)

/**
 * 一级标签组头：只读，不可点（筛选在笔记页做；这里只做管理）。
 * 合计篇数是组内所有标签使用次数之和，和笔记页 chips 的排序口径一致。
 */
@Composable
private fun TagGroupHeader(top: String, total: Int) {
    val c = palette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(start = MuseSize.PagePadding, end = MuseSize.PagePadding, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = top,
            color = c.textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$total 篇",
            color = c.textSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
        )
    }
}

/**
 * 一个标签行：主文字是末段（[Tags.leaf]），下面一行浅色小字是父路径，
 * 右侧「N 篇」+ 48dp ⋯ 菜单（重命名 / 删除）。
 */
@Composable
private fun TagRow(
    tag: String,
    count: Int,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = palette()
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.Row)
            .padding(horizontal = MuseSize.PagePadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = Tags.leaf(tag),
                color = c.textPrimary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                // 标签唯一入口，长名折两行再省略
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val parent = Tags.parentPath(tag)
            if (parent.isNotEmpty()) {
                Text(
                    text = parent,
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$count 篇",
            color = c.textSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
        )
        Box {
            MuseIconButton(
                onClick = { menuOpen = true },
                contentDescription = "标签操作",
                size = MuseSize.Touch,
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = null,
                    tint = c.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                FolderMenuItem(text = "重命名") {
                    menuOpen = false
                    onRename()
                }
                FolderMenuItem(text = "删除", danger = true) {
                    menuOpen = false
                    onDelete()
                }
            }
        }
    }
}

/**
 * 单行改名对话框（分类/标签共用）。
 * [validate] 返回 null = 可保存；返回文案则显示错误行并禁用保存（标签要校验层级/长度/重名）。
 */
@Composable
private fun RenameDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    title: String = "改名",
    validate: (String) -> String? = { null },
) {
    val c = palette()
    var text by remember(initial) { mutableStateOf(initial) }
    val error = validate(text)
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MuseSize.ContainerRadius))
                .background(c.card)
                .padding(20.dp),
        ) {
            Text(
                text = title,
                color = c.textPrimary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MuseSize.Touch)
                    .clip(RoundedCornerShape(MuseSize.PillRadius))
                    .background(c.searchField)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                    cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            AnimatedVisibility(
                visible = error != null,
                enter = expandVertically(tween(120)) + fadeIn(tween(120)),
                exit = shrinkVertically(tween(120)) + fadeOut(tween(120)),
            ) {
                Text(
                    text = error.orEmpty(),
                    color = c.danger,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MuseButton(text = "取消", primary = false, onClick = onDismiss, modifier = Modifier.weight(1f))
                MuseButton(
                    text = "保存",
                    enabled = text.isNotBlank() && error == null,
                    onClick = { onConfirm(text.trim()) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
