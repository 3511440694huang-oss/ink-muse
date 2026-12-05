package com.inkspire.muse.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.Texts
import com.inkspire.muse.data.TodoItem
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.Screen
import com.inkspire.muse.ui.components.MuseEmptyState
import com.inkspire.muse.ui.components.MuseSearchField
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.components.MuseGroupItem
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.components.MuseSectionHeader
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

/**
 * 已选标签的 Saver：只把字符串列表写进 Bundle，恢复时转回 Set。
 * 不用 autoSaver，是因为 Set 的运行时实现类不保证能进 Bundle。
 */
private val TagsSaver = listSaver<Set<String>, String>(
    save = { tags -> tags.toList() },
    restore = { saved -> saved.toSet() },
)

/**
 * P5 全局搜索：一个输入框，结果分三段（笔记 / 待办 / 标签）。
 *
 * 空查询显示最近 8 条（本地 SharedPreferences），空结果只给一句人话 + 建议换词。
 * 归档默认不参与结果，顶部「含已归档」chip 可一键纳入（记住上次选择）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(nav: MuseNavigator) {
    val c = palette()
    val prefs = rememberNotePrefs()
    val notes by Repo.notes.collectAsState()
    val todos by Repo.todos.collectAsState()
    val lists by Repo.lists.collectAsState()

    // 搜索词与筛选用 rememberSaveable：至少能熬过旋转/进程重建；
    // 是否能在「进笔记再返回」后保留，取决于调用方是否用 SaveableStateProvider 包了搜索页。
    var query by rememberSaveable { mutableStateOf("") }
    var includeArchived by rememberSaveable { mutableStateOf(prefs.searchIncludeArchived) }
    var recent by remember { mutableStateOf(prefs.recentSearches()) }
    var activeTags by rememberSaveable(stateSaver = TagsSaver) { mutableStateOf(emptySet<String>()) }

    BackHandler(enabled = nav.canPop) { nav.pop() }

    val q = query.trim()

    // 换关键词要回到第一条：之前在结果里滚到下面，新结果却从中间开始，看起来像没搜。
    val listState = rememberLazyListState()
    LaunchedEffect(q) {
        if (q.isNotEmpty()) listState.scrollToItem(0)
    }

    fun rememberQuery() {
        if (q.isNotEmpty()) recent = prefs.pushRecentSearch(q)
    }

    val noteHits = remember(notes, q, includeArchived, activeTags) {
        if (q.isEmpty()) {
            emptyList()
        } else {
            notes.filter { note ->
                note.trashedAt == 0L &&
                    (includeArchived || !note.archived) &&
                    (activeTags.isEmpty() || note.tags.any { tag -> activeTags.any { filter -> Tags.matches(tag, filter) } }) &&
                    (
                        note.title.contains(q, true) ||
                            note.content.contains(q, true) ||
                            note.tags.any { it.contains(q, true) }
                        )
            }.sortedByDescending { it.updatedAt }
        }
    }
    val todoHits = remember(todos, q) {
        if (q.isEmpty()) {
            emptyList()
        } else {
            todos.filter { it.title.contains(q, true) || it.note.contains(q, true) }
                .sortedByDescending { it.updatedAt }
        }
    }
    val tagHits = remember(notes, q) {
        if (q.isEmpty()) {
            emptyList()
        } else {
            val counts = HashMap<String, Int>()
            notes.filter { it.trashedAt == 0L }.forEach { note ->
                note.tags.forEach { tag -> counts[tag] = (counts[tag] ?: 0) + 1 }
            }
            counts.filterKeys { it.contains(q, true) }
                .entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { it.key to it.value }
        }
    }

    val hasQuery = q.isNotEmpty()
    val noResult = hasQuery && noteHits.isEmpty() && todoHits.isEmpty() && tagHits.isEmpty()

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MuseSize.TopBar)
                .padding(start = 4.dp, end = MuseSize.PagePadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MuseIconButton(onClick = { nav.pop() }, contentDescription = "返回") {
                Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(4.dp))
            MuseSearchField(
                value = query,
                onValueChange = {
                    query = it
                    activeTags = emptySet()
                },
                modifier = Modifier.weight(1f),
                placeholder = "搜索笔记、待办、标签",
                autoFocus = true,
                onSearch = { rememberQuery() },
            )
        }

        // 最近搜索 ↔ 结果：同一块区域 240ms 淡入换页，不整页闪一下
        AnimatedContent(
            targetState = hasQuery,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                (
                    fadeIn(tween(240, easing = MuseMotion.Standard)) +
                        slideInVertically(tween(240, easing = MuseMotion.Standard)) { it / 16 }
                    ) togetherWith fadeOut(tween(140, easing = MuseMotion.Standard))
            },
            label = "searchBody",
        ) { searching ->
            if (!searching) {
                RecentSearches(
                    recent = recent,
                    onPick = { query = it },
                    onClear = {
                        prefs.clearRecentSearch()
                        recent = emptyList()
                    },
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // 组内结果行之间是 2dp 页面色缝隙（Android Chrome），不是 8dp margin
                    verticalArrangement = Arrangement.spacedBy(MuseSize.GroupGap),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                ) {
                    item(key = "search_head") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = MuseSize.PagePadding, end = MuseSize.PagePadding, top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (noResult) "没有匹配的内容" else "共 ${noteHits.size + todoHits.size} 条结果",
                                color = c.textSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            MuseFilterChip(
                                text = "含已归档",
                                selected = includeArchived,
                                onClick = {
                                    includeArchived = !includeArchived
                                    prefs.searchIncludeArchived = includeArchived
                                },
                            )
                        }
                    }

                    if (activeTags.isNotEmpty()) {
                        item(key = "active_tags") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = MuseSize.PagePadding, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                activeTags.forEach { tag ->
                                    MuseFilterChip(
                                        text = "$tag ×",
                                        selected = true,
                                        onClick = { activeTags = activeTags - tag },
                                    )
                                }
                            }
                        }
                    }

                    if (noResult) {
                        item(key = "no_result") {
                            MuseEmptyState(
                                title = "没有找到「$q」",
                                description = "换个词试试，或者只搜前半句；分类和标签也能搜到。",
                            )
                        }
                    }

                    if (noteHits.isNotEmpty()) {
                        item(key = "h_notes") { MuseSectionHeader("笔记 · ${noteHits.size}") }
                        // 结果同样按分组行卡排：index/count 决定组首组尾 16、组内 4 圆角
                        itemsIndexed(items = noteHits, key = { _, note -> "note_${note.id}" }) { index, note ->
                            NoteHitRow(
                                // 标题为空时 displayTitle 已经在显示正文开头，再给 snippet 就是同一段话
                                title = note.displayTitle,
                                snippet = if (note.title.isBlank()) "" else note.previewText,
                                query = q,
                                index = index,
                                count = noteHits.size,
                                onClick = {
                                    rememberQuery()
                                    nav.push(Screen.Editor(note.id))
                                },
                                modifier = Modifier
                                    .animateItemPlacement(MuseMotion.moveSpec())
                                    .padding(horizontal = MuseSize.PagePadding),
                            )
                        }
                    }

                    if (todoHits.isNotEmpty()) {
                        item(key = "h_todos") { MuseSectionHeader("待办 · ${todoHits.size}") }
                        itemsIndexed(items = todoHits, key = { _, todo -> "todo_${todo.id}" }) { index, todo ->
                            TodoHitRow(
                                todo = todo,
                                listName = lists.firstOrNull { it.id == todo.listId }?.name ?: "待办",
                                query = q,
                                index = index,
                                count = todoHits.size,
                                onClick = {
                                    rememberQuery()
                                    nav.push(Screen.TodoDetail(todo.id))
                                },
                                modifier = Modifier
                                    .animateItemPlacement(MuseMotion.moveSpec())
                                    .padding(horizontal = MuseSize.PagePadding),
                            )
                        }
                    }

                    if (tagHits.isNotEmpty()) {
                        item(key = "h_tags") { MuseSectionHeader("标签 · ${tagHits.size}") }
                        item(key = "tag_chips") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = MuseSize.PagePadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                tagHits.forEach { (tag, count) ->
                                    MuseFilterChip(
                                        text = "$tag · $count",
                                        selected = tag in activeTags,
                                        onClick = {
                                            activeTags = if (tag in activeTags) activeTags - tag else activeTags + tag
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSearches(recent: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) {
    val c = palette()
    if (recent.isEmpty()) {
        MuseEmptyState(
            title = "搜点什么",
            description = "笔记正文、待办标题、标签名都能搜；结果分笔记 / 待办 / 标签三段。",
            icon = Icons.Filled.Search,
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(MuseSize.GroupGap),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
    ) {
        item(key = "recent_header") {
            MuseSectionHeader(
                text = "最近搜索",
                action = {
                    // 48dp 热区的文字动作：不再是 13sp 的小字贴边点
                    MuseIconButton(onClick = onClear) {
                        Text(
                            text = "清空",
                            color = c.accent,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
            )
        }
        // 历史词同样走分组行卡：index/count 决定组首组尾 16、组内 4 圆角
        itemsIndexed(items = recent, key = { _, item -> "recent_$item" }) { index, item ->
            MuseGroupItem(
                index = index,
                count = recent.size,
                onClick = { onPick(item) },
                modifier = Modifier.padding(horizontal = MuseSize.PagePadding),
                contentPadding = PaddingValues(horizontal = MuseSize.PagePadding, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = item,
                        color = c.textPrimary,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteHitRow(
    title: String,
    snippet: String,
    query: String,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = palette()
    val titleText = highlightText(title, query, c.selectedText, c.accentContainer)
    // 摘要和标题是同一段文字时只显示一次（短笔记、无标题笔记最常见）
    val showSnippet = snippet.isNotBlank() && snippet.trim() != title.trim()
    val snippetText = highlightText(snippet, query, c.selectedText, c.accentContainer)
    MuseGroupItem(
        index = index,
        count = count,
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = MuseSize.PagePadding, vertical = 12.dp),
    ) {
        Text(
            text = titleText,
            color = c.textPrimary,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (showSnippet) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = snippetText,
                color = c.textSecondary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TodoHitRow(
    todo: TodoItem,
    listName: String,
    query: String,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = palette()
    MuseGroupItem(
        index = index,
        count = count,
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = MuseSize.PagePadding, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp, bottom = 6.dp, end = 10.dp)
                    .size(width = 3.dp, height = 28.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (todo.done) c.separator else c.accent),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = highlightText(todo.title, query, c.selectedText, c.accentContainer),
                    color = c.textPrimary,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildString {
                    append(listName)
                    val due = Texts.due(todo.dueAt)
                    if (due.isNotEmpty()) {
                        append(" · ")
                        append(due)
                    }
                    if (todo.done) {
                        append(" · 已完成")
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = meta,
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
