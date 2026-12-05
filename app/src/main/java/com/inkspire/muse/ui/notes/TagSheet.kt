package com.inkspire.muse.ui.notes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

/**
 * 笔记标签编辑浮层：编辑器 ⋯ 菜单「标签（N）」打开。
 *
 * - 当前标签点一下 × 立即移除；
 * - 输入框走 [Tags.sanitize]（非法给红字），加进这篇；
 * - 下方「已有标签」= 词表 ∪ 全库标签，按一级分组，点一下加进这篇；
 * - 每次增删立刻 [Repo.setNoteTags] 写库，关闭浮层不额外提交。
 */
@Composable
fun TagSheet(visible: Boolean, noteId: String, onDismiss: () -> Unit) {
    val c = palette()
    val notes by Repo.notes.collectAsState()
    val note = notes.firstOrNull { it.id == noteId } ?: return

    var draft by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    // 词表本地副本：手动建的标签要立刻出现在「已有标签」里，不能等下次进页面
    var vocab by remember { mutableStateOf(SettingsStore.tagVocab()) }

    // 每次打开：清掉上次的草稿/错误，并刷新词表（可能刚在分类管理页改过）
    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        draft = ""
        error = ""
        vocab = SettingsStore.tagVocab()
    }

    val currentTags = note.tags
    val currentClean = remember(currentTags) {
        currentTags.map { Tags.normalize(it) }.filter { it.isNotEmpty() }
    }

    // 建议标签：词表 ∪ 全库标签，按一级分组；组内按使用次数倒序，0 篇的排最后
    val suggestionGroups: List<Pair<String, List<String>>> = remember(notes, vocab) {
        val counts = HashMap<String, Int>()
        notes.filter { it.trashedAt == 0L }.forEach { n ->
            n.tags.forEach { raw ->
                val tag = Tags.normalize(raw)
                if (tag.isNotEmpty()) counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        vocab.forEach { raw ->
            val tag = Tags.normalize(raw)
            if (tag.isNotEmpty() && tag !in counts) counts[tag] = 0
        }
        val grouped = LinkedHashMap<String, MutableList<String>>()
        counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .forEach { (tag, _) ->
                val top = Tags.topLevel(tag)
                if (top.isNotEmpty()) grouped.getOrPut(top) { mutableListOf() }.add(tag)
            }
        grouped.entries.map { (top, tags) -> top to tags }
    }

    // 写库前重新取一次实时标签：连点两个 × 时，第二次不能拿组合里的旧快照把第一次的删除覆盖掉
    fun latestTags(): List<String> = Repo.note(noteId)?.tags ?: note.tags

    fun addTag(raw: String) {
        val tag = Tags.sanitize(raw)
        if (tag.isEmpty()) {
            error = "最多 ${Tags.MAX_DEPTH} 层，每层不超过 ${Tags.MAX_SEGMENT} 个字"
            return
        }
        val latest = latestTags()
        // 已存在就忽略，不重复加（也不报错）
        if (latest.any { Tags.normalize(it) == tag }) {
            draft = ""
            error = ""
            return
        }
        // 同一篇里的等价写法（" a / b "）先换掉，避免加出一个视觉上重复的标签
        Repo.setNoteTags(noteId, latest.filterNot { Tags.normalize(it) == tag } + tag)
        // 手动输入的标签也进词表：换一篇笔记时还能在建议里看到
        val nextVocab = vocab + tag
        if (nextVocab != vocab) {
            SettingsStore.setTagVocab(nextVocab)
            vocab = nextVocab
        }
        draft = ""
        error = ""
    }

    MuseSheet(
        visible = visible,
        onDismiss = onDismiss,
        title = "标签",
        subtitle = "点已有标签加进这篇；也可以自己输入，用 / 分层（如 项目/墨语）",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Text(
                text = "这篇的标签",
                color = c.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (currentTags.isEmpty()) {
                Text(
                    text = "还没有标签",
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    items(items = currentTags, key = { "current_$it" }) { raw ->
                        MuseFilterChip(
                            // 显示完整路径：两个不同父级下同名的标签（项目/设计、工作/设计）不会混
                            text = "${Tags.normalize(raw).ifEmpty { raw }} ×",
                            selected = true,
                            // 立即写库：点一下就从这篇移除
                            onClick = { Repo.setNoteTags(noteId, latestTags().filterNot { it == raw }) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                        value = draft,
                        onValueChange = {
                            draft = it
                            error = when {
                                it.isBlank() -> ""
                                Tags.sanitize(it).isEmpty() ->
                                    "最多 ${Tags.MAX_DEPTH} 层，每层不超过 ${Tags.MAX_SEGMENT} 个字"
                                else -> ""
                            }
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                        cursorBrush = SolidColor(c.accent),
                        decorationBox = { inner ->
                            Box {
                                if (draft.isEmpty()) {
                                    Text(
                                        text = "新标签，如 项目/墨语",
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
                    enabled = draft.isNotBlank() && Tags.sanitize(draft).isNotEmpty(),
                    onClick = { addTag(draft) },
                )
            }
            AnimatedVisibility(
                visible = error.isNotEmpty(),
                enter = expandVertically(tween(120)) + fadeIn(tween(120)),
                exit = shrinkVertically(tween(120)) + fadeOut(tween(120)),
            ) {
                Text(
                    text = error,
                    color = c.danger,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "已有标签",
                color = c.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (suggestionGroups.isEmpty()) {
                Text(
                    text = "还没有可选的标签，先在上面输入一个。",
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            suggestionGroups.forEach { (top, tags) ->
                Text(
                    text = top,
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp),
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    items(items = tags, key = { "suggest_$it" }) { tag ->
                        val already = tag in currentClean
                        MuseFilterChip(
                            text = Tags.leaf(tag),
                            selected = already,
                            onClick = { if (!already) addTag(tag) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            MuseButton(text = "完成", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
        }
    }
}
