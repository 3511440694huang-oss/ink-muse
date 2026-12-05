package com.inkspire.muse.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.Texts
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.components.MuseEmptyState
import com.inkspire.muse.ui.components.MuseGroupItem
import com.inkspire.muse.ui.components.MuseTopBar
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

/**
 * P9 回收站：只放已删除笔记，按删除时间倒序，每行显示剩余天数（30 天）。
 *
 * 惰性清理：进入本页时顺手把超过 30 天的项彻底删掉（产品约定不用 WorkManager）。
 * 彻底删除 / 清空必须二次确认，文案写清不可恢复。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrashScreen(nav: MuseNavigator) {
    val c = palette()
    val notes by Repo.notes.collectAsState()

    var foreverTarget by remember { mutableStateOf<Note?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    var expiredCleaned by remember { mutableStateOf(0) }

    BackHandler(enabled = nav.canPop) { nav.pop() }

    LaunchedEffect(Unit) {
        val expired = notes.filter { isTrashExpired(it.trashedAt) }.take(200)
        expired.forEach { Repo.deleteNoteForever(it.id) }
        expiredCleaned = expired.size
    }

    val trashed = notes.filter { it.trashedAt > 0L }.sortedByDescending { it.trashedAt }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        MuseTopBar(title = "回收站", onBack = { nav.pop() })

        Text(
            text = "回收站保留 30 天，到期自动清理。还原后回到原分类。",
            color = c.textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = MuseSize.PagePadding, vertical = 6.dp),
        )
        if (expiredCleaned > 0) {
            GrayNote(
                text = "已自动清理 $expiredCleaned 条超过 30 天的笔记",
                modifier = Modifier.padding(horizontal = MuseSize.PagePadding, vertical = 2.dp),
            )
        }

        if (trashed.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                MuseEmptyState(
                    title = "回收站是空的",
                    description = "删除的笔记会先放到这里，30 天内都能还原。",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = MuseSize.PagePadding,
                    end = MuseSize.PagePadding,
                    top = 4.dp,
                    bottom = 12.dp,
                ),
                // 组内 2dp 页面色缝隙；行卡自带组首/组尾 16、组内 4 的圆角，不再画分隔线
                verticalArrangement = Arrangement.spacedBy(MuseSize.GroupGap),
            ) {
                itemsIndexed(items = trashed, key = { _, note -> note.id }) { index, note ->
                    // 还原/彻底删除后行位上移，用 animateItemPlacement 过渡，不瞬移
                    MuseGroupItem(
                        index = index,
                        count = trashed.size,
                        modifier = Modifier.animateItemPlacement(MuseMotion.moveSpec()),
                    ) {
                        TrashRow(
                            note = note,
                            onRestore = { Repo.restoreNote(note.id) },
                            onDelete = { foreverTarget = note },
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MuseSize.PagePadding, vertical = 8.dp)
                    .navigationBarsPadding(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MuseSize.Touch)
                        .clip(RoundedCornerShape(MuseSize.PillRadius))
                        .clickable { clearConfirm = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "清空回收站",
                        color = c.danger,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    ConfirmDialog(
        visible = foreverTarget != null,
        title = "彻底删除？",
        message = "「${foreverTarget?.displayTitle.orEmpty()}」将被永久删除，无法恢复。",
        confirmText = "彻底删除",
        danger = true,
        onConfirm = {
            foreverTarget?.let { Repo.deleteNoteForever(it.id) }
            foreverTarget = null
        },
        onDismiss = { foreverTarget = null },
    )

    ConfirmDialog(
        visible = clearConfirm,
        title = "清空回收站？",
        message = "回收站里的 ${trashed.size} 条笔记会被永久删除，无法恢复。",
        confirmText = "全部删除",
        danger = true,
        onConfirm = {
            Repo.emptyTrash()
            clearConfirm = false
        },
        onDismiss = { clearConfirm = false },
    )
}

@Composable
private fun TrashRow(note: Note, onRestore: () -> Unit, onDelete: () -> Unit) {
    val c = palette()
    val days = daysLeftInTrash(note.trashedAt)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.Row)
            .padding(start = MuseSize.PagePadding, end = 4.dp, top = 12.dp, bottom = 12.dp),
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
            Spacer(Modifier.height(2.dp))
            Text(
                text = "剩余 $days 天 · 删除于 ${Texts.relative(note.trashedAt)}",
                color = if (days <= 3) c.danger else c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                // 右侧两个 48dp 文字动作吃掉约一半宽度：320dp 上单行必然裁成「删…」，
                // 而删除时间是这一行唯一的信息，宁可折两行也不省略
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextAction(text = "还原", color = c.accent, onClick = onRestore)
        TextAction(text = "彻底删除", color = c.danger, onClick = onDelete)
    }
}

@Composable
private fun TextAction(text: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = MuseSize.Touch)
            .widthIn(min = MuseSize.Touch)
            .clip(RoundedCornerShape(MuseSize.PillRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
