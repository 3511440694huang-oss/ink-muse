package com.inkspire.muse.ui.notes

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Note
import com.inkspire.muse.ui.components.MuseSearchField
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.musePressScale
import com.inkspire.muse.ui.theme.palette

/**
 * 关联笔记的三块 UI：
 * - [RelatedSection]：编辑器正文下方的紧凑「关联」区（出链 chips + 被引用入口）；
 * - [RelationsSheet]：完整浮层，出链一段、反链一段；
 * - [InsertLinkSheet]：⋯菜单里「插入关联」用的笔记选择器。
 *
 * 逻辑全部在 Links.kt（纯 Kotlin，可单测）；这里只负责排版与点击。
 */

// ------------------------------------------------------------------ 编辑器内联区

/**
 * 无任何关联时整块不组合：没有出链、也没有反链的笔记应该是纯文本编辑器，
 * 不该在正文下方常驻一条空栏目占位置。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RelatedSection(
    related: Related,
    onOpenNote: (Note) -> Unit,
    onCreateNote: (String) -> Unit,
    onOpenSheet: () -> Unit,
) {
    if (related.isEmpty) return
    val c = palette()
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        // 标题行本身就是「查看全部」入口：只有出链没有反链时也能进浮层
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MuseSize.Touch)
                .clickable(onClick = onOpenSheet),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "关联",
                color = c.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "全部 ›",
                color = c.accent,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (related.outgoing.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                related.outgoing.forEach { (title, note) ->
                    LinkChip(
                        title = title,
                        exists = note != null,
                        onClick = {
                            if (note != null) onOpenNote(note) else onCreateNote(title)
                        },
                    )
                }
            }
        }
        if (related.backlinks.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MuseSize.Touch)
                    .clickable(onClick = onOpenSheet),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "被 ${related.backlinks.size} 篇引用",
                    color = c.accent,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 出链 chip：存在的笔记用 accent 容器色（可点进去），不存在的显示「+ 创建」。
 * 宽度上限 240dp、标题单行省略，长中文标题不会把 chip 撑成一整行。
 */
@Composable
private fun LinkChip(title: String, exists: Boolean, onClick: () -> Unit) {
    val c = palette()
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            // 命中区 48dp，视觉胶囊自己小一圈：小屏上 chips 也不会挤成一团
            .heightIn(min = MuseSize.Touch)
            .musePressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 240.dp)
                .clip(RoundedCornerShape(MuseSize.PillRadius))
                .background(if (exists) c.accentContainer else c.hover.copy(alpha = 0.5f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = if (exists) c.onAccentContainer else c.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!exists) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "+ 创建",
                    color = c.accent,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 关联浮层

/** 出链 / 反链两段列表。行 56dp 可点（文字 16sp）；每段都有标题与空态文案。 */
@Composable
fun RelationsSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    selfTitle: String,
    related: Related,
    onOpenNote: (Note) -> Unit,
    onCreateNote: (String) -> Unit,
) {
    MuseSheet(
        visible = visible,
        onDismiss = onDismiss,
        title = "关联笔记",
        subtitle = "「$selfTitle」",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            SheetSectionLabel("出链 · ${related.outgoing.size}")
            if (related.outgoing.isEmpty()) {
                SheetEmptyLine("还没有出链。正文里写 [[标题]] 就会关联到那篇笔记。")
            } else {
                related.outgoing.forEach { (title, note) ->
                    RelationRow(
                        title = title,
                        trailing = if (note == null) "创建" else "",
                        onClick = {
                            if (note != null) onOpenNote(note) else onCreateNote(title)
                        },
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            SheetSectionLabel("反链 · ${related.backlinks.size}")
            if (related.backlinks.isEmpty()) {
                SheetEmptyLine("还没有笔记引用这篇。在别的笔记里写 [[${selfTitle}]] 就会出现在这里。")
            } else {
                related.backlinks.forEach { note ->
                    RelationRow(
                        title = note.displayTitle,
                        trailing = "",
                        onClick = { onOpenNote(note) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun RelationRow(title: String, trailing: String, onClick: () -> Unit) {
    val c = palette()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.Row)
            .musePressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = c.textPrimary,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            // 唯一入口的标题给两行：长笔记名在 320dp 上单行会只剩几个字
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing.isNotEmpty()) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = trailing,
                color = c.accent,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SheetSectionLabel(text: String) {
    Text(
        text = text,
        color = palette().textSecondary,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 2.dp),
    )
}

@Composable
private fun SheetEmptyLine(text: String) {
    Text(
        text = text,
        color = palette().textSecondary,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    )
}

// ------------------------------------------------------------------ 插入关联

/**
 * ⋯菜单「插入关联」：最近 8 条（按更新时间）+ 搜索框。选中后由调用方把
 * `[[标题]]` 追加到正文末尾——这里只负责挑标题，不改正文。
 */
@Composable
fun InsertLinkSheet(
    visible: Boolean,
    notes: List<Note>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var query by remember(visible) { mutableStateOf("") }
    val live = remember(notes) { notes.filter { it.trashedAt == 0L && !it.archived } }
    val q = query.trim()
    val candidates = remember(live, q) {
        if (q.isEmpty()) {
            live.sortedByDescending { it.updatedAt }.take(8)
        } else {
            live.filter { it.title.contains(q, true) || it.content.contains(q, true) }
                .sortedByDescending { it.updatedAt }
                .take(8)
        }
    }
    val hasAnyNote = live.isNotEmpty()

    MuseSheet(visible = visible, onDismiss = onDismiss, title = "插入关联") {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                MuseSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索笔记标题或正文",
                )
            }
            if (candidates.isEmpty()) {
                SheetEmptyLine(
                    if (hasAnyNote) "没有匹配的笔记" else "还没有笔记。先在正文里写 [[标题]]，之后可以点「+ 创建」。",
                )
            } else {
                if (q.isEmpty()) {
                    SheetSectionLabel("最近编辑")
                }
                candidates.forEach { note ->
                    InsertLinkRow(
                        note = note,
                        onClick = {
                            onPick(note.title.trim().ifEmpty { UNTITLED_LINK })
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun InsertLinkRow(note: Note, onClick: () -> Unit) {
    val c = palette()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.Row)
            .musePressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = note.displayTitle,
                color = c.textPrimary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (note.title.isBlank()) {
                Spacer(Modifier.height(2.dp))
                // 空标题笔记统一按「无标题」匹配，先说清楚，免得插完发现链不到
                Text(
                    text = "空标题，插入后按「无标题」匹配",
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "插入",
            color = c.accent,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
