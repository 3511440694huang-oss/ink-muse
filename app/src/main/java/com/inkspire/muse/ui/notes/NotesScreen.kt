package com.inkspire.muse.ui.notes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Folder
import com.inkspire.muse.data.Note
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.data.Texts
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.Screen
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCollapsibleHeader
import com.inkspire.muse.ui.components.MuseEmptyState
import com.inkspire.muse.ui.components.MuseFab
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.components.MuseGroupColumn
import com.inkspire.muse.ui.components.MuseGroupItem
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.components.MuseSectionHeader
import com.inkspire.muse.ui.components.SparkIcon
import com.inkspire.muse.ui.components.groupShape
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

/** 笔记首页的四种过滤视图 + 归档。 */
private enum class NoteScope { ALL, FOLDER, UNCATEGORIZED, FAVORITE, ARCHIVED }

private val STARTERS = listOf("今天要做的事", "读书笔记", "灵感速记")

/** 起手模板文字链的点击注解 tag。 */
private const val STARTER_TAG = "starter"

/**
 * 分类名太长会把 chips / 顶栏标题挤爆：按 code point 截断并补省略号。
 * （列表行里的名字交给 weight + ellipsis，这里只处理 chips 这种没有固定宽度的位置。）
 */
private fun shortenLabel(text: String, max: Int = 10): String {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return trimmed
    val points = trimmed.codePointCount(0, trimmed.length)
    if (points <= max) return trimmed
    return trimmed.substring(0, trimmed.offsetByCodePoints(0, max)) + "…"
}

/**
 * P1 笔记首页。
 *
 * 结构：常驻 56dp 标题栏（随滚动收起，收起后列表不跳）+ 分类 chips + 分组列表 + 右下 FAB。
 * chips 现在是列表的第一个 item，跟着列表一起滚——之前它固定在容器的顶栏占位下面，
 * 顶栏一收起就留出 56dp 空白，而且列表永远够不到最上面。
 * 悬浮磁贴由 AppRoot 统一画，这里不再画底部条，只在列表尾部给 FAB 与导航让位。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NotesScreen(nav: MuseNavigator) {
    val c = palette()
    val notes by Repo.notes.collectAsState()
    val folders by Repo.folders.collectAsState()
    val settings by SettingsStore.settings.collectAsState()

    // 进编辑器再返回时要停在原分类、原位置：这两个状态跟着根 tab 的 SaveableStateProvider 一起存。
    // NoteScope 是 enum（自身 Serializable），Bundle 能直接保存，不需要额外 Saver。
    var scope by rememberSaveable { mutableStateOf(NoteScope.ALL) }
    var scopeFolderId by rememberSaveable { mutableStateOf("") }
    // 标签筛选：存完整路径（一级或二级），空 = 不限；叠加在分类/归档之上
    var tagFilter by rememberSaveable { mutableStateOf("") }
    var scopeSheet by remember { mutableStateOf(false) }
    var actionNoteId by remember { mutableStateOf<String?>(null) }
    // 长按动作浮层里的第二页「移动到分类」：同一张 sheet 内翻页，取消只关一次，不会把动作浮层弹回来
    var movePage by remember { mutableStateOf(false) }
    var undoText by remember { mutableStateOf<String?>(null) }
    var undoAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    // 每日回顾：round 是「第几批」，点「换一批」+1；打开时回到第一批
    var reviewOpen by remember { mutableStateOf(false) }
    var reviewRound by rememberSaveable { mutableStateOf(0) }

    val listState = rememberLazyListState()
    // chips 现在是列表首个 item，滚出屏幕再回来时 LazyRow 会重建；状态提到这里，横向位置不丢
    val chipsState = rememberLazyListState()
    // 两级标签各一条 LazyRow：横向滚动位置分开存
    val tagTopState = rememberLazyListState()
    val tagChildState = rememberLazyListState()
    val scrollCollapsed = rememberCollapseOnScroll {
        if (listState.firstVisibleItemIndex > 0) 4000 else listState.firstVisibleItemScrollOffset
    }

    val live = notes.filter { it.trashedAt == 0L }
    val scoped = when (scope) {
        NoteScope.ALL -> live.filter { !it.archived }
        NoteScope.FOLDER -> live.filter { !it.archived && it.folderId == scopeFolderId }
        NoteScope.UNCATEGORIZED -> live.filter { !it.archived && it.folderId.isBlank() }
        NoteScope.FAVORITE -> live.filter { !it.archived && it.favorite }
        NoteScope.ARCHIVED -> live.filter { it.archived }
    }
    // 标签筛选叠加在分类/归档之上：一级/二级都走同一条 "/" 前缀匹配
    val tagged = if (tagFilter.isBlank()) {
        scoped
    } else {
        scoped.filter { note -> note.tags.any { tag -> Tags.matches(tag, tagFilter) } }
    }
    val sorted = sortedNotes(tagged, settings.sortNotes)
    val pinned = sorted.filter { it.pinned }
    val grouped = NoteTimeGroup.entries
        .map { group -> group to sorted.filterNot { it.pinned }.filter { noteTimeGroup(it.updatedAt) == group } }
        .filter { it.second.isNotEmpty() }
    val scopeLabel = when (scope) {
        NoteScope.ALL -> ""
        NoteScope.FOLDER -> folders.firstOrNull { it.id == scopeFolderId }?.name ?: "分类已删除"
        NoteScope.UNCATEGORIZED -> "未分类"
        NoteScope.FAVORITE -> "收藏"
        NoteScope.ARCHIVED -> "归档"
    }

    // 标签词表：SettingsStore 持久化的标签 ∪ 笔记里实际出现的标签。
    // 一级标签按「它下面所有标签的使用次数之和」倒序，二级按字典序；0 篇的空标签也进 chips（排最后）。
    // 统计口径与分类管理页一致：回收站不计，归档计（归档也能被标签筛到）。
    val tagVocab = SettingsStore.tagVocab()
    val tagCounts: Map<String, Int> = remember(notes, tagVocab) {
        val counts = HashMap<String, Int>()
        notes.filter { it.trashedAt == 0L }.forEach { note ->
            note.tags.forEach { raw ->
                val tag = Tags.normalize(raw)
                if (tag.isNotEmpty()) counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        // 只建过、还没挂到任何笔记上的标签：count = 0，但也要能选中/管理
        tagVocab.forEach { raw ->
            val tag = Tags.normalize(raw)
            if (tag.isNotEmpty() && tag !in counts) counts[tag] = 0
        }
        counts
    }
    val topTags: List<Pair<String, Int>> = remember(tagCounts) {
        val totals = HashMap<String, Int>()
        tagCounts.forEach { (tag, used) ->
            val top = Tags.topLevel(tag)
            if (top.isNotEmpty()) totals[top] = (totals[top] ?: 0) + used
        }
        totals.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }
    }
    val selectedTop = Tags.topLevel(tagFilter)
    val childTags: List<String> = remember(tagCounts, selectedTop) {
        if (selectedTop.isEmpty()) {
            emptyList()
        } else {
            Tags.children(tagCounts.keys, selectedTop).map { child -> "$selectedTop/${child}" }
        }
    }

    // 标签被改名/删除后，rememberSaveable 里的旧 tagFilter 可能已经失效：
    // 自动回退到现存的最长上级前缀（或清空），否则列表空、chips 没有选中项，看起来像卡死。
    LaunchedEffect(tagCounts) {
        if (tagFilter.isEmpty()) return@LaunchedEffect
        if (tagCounts.keys.any { Tags.matches(it, tagFilter) }) return@LaunchedEffect
        val parts = Tags.split(tagFilter)
        val fallback = (parts.size downTo 1)
            .map { size -> parts.take(size).joinToString(Tags.SEPARATOR) }
            .firstOrNull { candidate -> tagCounts.keys.any { Tags.matches(it, candidate) } }
        tagFilter = fallback ?: ""
    }

    // 每日回顾：now 跟数据一起刷新（跨零点后有新数据即换天）；池子为空时入口卡整块不占位
    val reviewNow = remember(notes) { System.currentTimeMillis() }
    val reviewDayKey = remember(reviewNow) { DailyReview.dayKey(reviewNow) }
    val reviewPool = remember(notes, reviewNow) { DailyReview.eligible(notes, now = reviewNow) }
    // 池子不够一批时「换一批」没有意义（round 只能重播同一批）：置灰按钮
    val reviewCanShuffle = remember(notes, reviewNow) { DailyReview.canShuffle(notes, now = reviewNow) }

    // 首屏（一条都没写过）的空态和「筛选后为空」分开：前者才是真正的起手引导
    val hasAnyNote = live.any { !it.archived }
    val firstRunEmpty = scope == NoteScope.ALL && !hasAnyNote
    val listEmpty = sorted.isEmpty()
    // 空态不滚动，顶栏不能停在「收起」状态
    val collapsed = scrollCollapsed && !listEmpty

    // 列表底部让位：FAB 底距 88 + FAB 高 56 + 8 余量，再叠系统导航条高度
    val density = LocalDensity.current
    val navBarInset = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }

    fun clearUndo() {
        undoText = null
        undoAction = null
    }

    // 转场期间旧屏仍会参与命中，连点 FAB 会建出两条空笔记；这里加一次创建闸门
    var creatingNote by remember { mutableStateOf(false) }
    fun createStarter(title: String = "") {
        if (creatingNote) return
        creatingNote = true
        val note = Repo.createNote(title = title)
        nav.push(Screen.Editor(note.id))
    }

    val chips = buildList {
        add(ChipItem("scope_all", "全部", scope == NoteScope.ALL) { scope = NoteScope.ALL })
        add(ChipItem("scope_uncategorized", "未分类", scope == NoteScope.UNCATEGORIZED) { scope = NoteScope.UNCATEGORIZED })
        folders.sortedBy { it.order }.forEach { folder ->
            add(
                ChipItem(
                    key = "folder_${folder.id}",
                    label = shortenLabel(folder.name),
                    selected = scope == NoteScope.FOLDER && scopeFolderId == folder.id,
                ) {
                    scope = NoteScope.FOLDER
                    scopeFolderId = folder.id
                },
            )
        }
        add(ChipItem("scope_favorite", "收藏", scope == NoteScope.FAVORITE) { scope = NoteScope.FAVORITE })
    }

    Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        // 空态 ↔ 列表：240ms 淡入换页，不整块瞬切
        AnimatedContent(
            targetState = listEmpty,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                fadeIn(tween(240, easing = MuseMotion.Standard)) togetherWith
                    fadeOut(tween(160, easing = MuseMotion.Standard))
            },
            label = "notesBody",
        ) { empty ->
            if (empty) {
                // 空态单独处理：没有滚动，顶栏常驻，所以用固定占位而不是 contentPadding
                Column(modifier = Modifier.fillMaxSize()) {
                    // 与列表分支一致留 TopBar + 8：切筛选/回列表时首行不跳 8dp
                    Spacer(Modifier.height(MuseSize.TopBar + 8.dp))
                    if (!firstRunEmpty) {
                        // 有笔记但当前筛选为空时，chips 还得留着让用户切回去
                        DailyReviewSlot(
                            visible = reviewPool.isNotEmpty(),
                            count = reviewPool.size,
                            onClick = {
                                reviewRound = 0
                                reviewOpen = true
                            },
                        )
                        ScopeChips(chips, chipsState)
                        TagFilterRows(
                            tops = topTags,
                            selected = tagFilter,
                            childTags = childTags,
                            topState = tagTopState,
                            childState = tagChildState,
                            onSelect = { tagFilter = it },
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (firstRunEmpty) {
                                MuseEmptyState(
                                    title = "还没有笔记",
                                    description = "从一句话开始就够了。不用先建分类，也不用先配置 AI。",
                                    action = {
                                        MuseButton(text = "写第一篇笔记", onClick = { createStarter() })
                                    },
                                )
                                Spacer(Modifier.height(6.dp))
                                // 模板不再做成 chips（看起来像筛选），改成主按钮下方一行文字链
                                StarterTextChain(onPick = { starter -> createStarter(starter) })
                            } else {
                                MuseEmptyState(
                                    title = "这里还没有笔记",
                                    description = "换个分类或标签看看，或者点右下角写一条。",
                                )
                            }
                        }
                    }
                }
            } else {
                // chips 是列表的第一个 item：跟着列表一起滚，顶栏收起后不会留下 56dp 空白
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // 组内行卡之间是 2dp 页面色缝隙（Android Chrome），不是 8dp margin 也不是分隔线
                    verticalArrangement = Arrangement.spacedBy(MuseSize.GroupGap),
                    contentPadding = PaddingValues(
                        top = MuseSize.TopBar + 8.dp,
                        // RootBottomPadding 已含悬浮导航让位；再让 FAB（56 高 + 88 底距）与 8 余量
                        bottom = MuseSize.RootBottomPadding + 48.dp + navBarInset,
                    ),
                ) {
                    // 每日回顾入口：池子为空时整块不占位（item 高度 0，不留下空隙）
                    item(key = "daily_review") {
                        DailyReviewSlot(
                            visible = reviewPool.isNotEmpty(),
                            count = reviewPool.size,
                            onClick = {
                                reviewRound = 0
                                reviewOpen = true
                            },
                        )
                    }
                    item(key = "scope_chips") { ScopeChips(chips, chipsState) }
                    // 两级标签筛选：一级 → 二级，都走 "/" 前缀匹配
                    item(key = "tag_chips") {
                        TagFilterRows(
                            tops = topTags,
                            selected = tagFilter,
                            childTags = childTags,
                            topState = tagTopState,
                            childState = tagChildState,
                            onSelect = { tagFilter = it },
                        )
                    }

                    if (pinned.isNotEmpty()) {
                        item(key = "section_pinned") { MuseSectionHeader("置顶") }
                        // 置顶单独成组：index/count 按组内条数算，组首组尾 16 圆角、组内 4
                        itemsIndexed(items = pinned, key = { _, note -> note.id }) { index, note ->
                            NoteCardRow(
                                note = note,
                                folders = folders,
                                index = index,
                                count = pinned.size,
                                modifier = Modifier
                                    .animateItemPlacement(MuseMotion.moveSpec())
                                    .padding(horizontal = MuseSize.PagePadding),
                                onClick = { nav.push(Screen.Editor(note.id)) },
                                onLongClick = { actionNoteId = note.id },
                            )
                        }
                    }
                    grouped.forEach { (group, groupNotes) ->
                        item(key = "section_${group.name}") { MuseSectionHeader(group.label) }
                        // 时间分组各自成组：上一组组尾 16 圆角，下一组组首 16 圆角，中间靠分节标题隔开
                        itemsIndexed(items = groupNotes, key = { _, note -> note.id }) { index, note ->
                            NoteCardRow(
                                note = note,
                                folders = folders,
                                index = index,
                                count = groupNotes.size,
                                modifier = Modifier
                                    .animateItemPlacement(MuseMotion.moveSpec())
                                    .padding(horizontal = MuseSize.PagePadding),
                                onClick = { nav.push(Screen.Editor(note.id)) },
                                onLongClick = { actionNoteId = note.id },
                            )
                        }
                    }
                }
            }
        }

        // 顶栏覆盖层：收起 460ms，展开 300ms，列表位置不动
        Box(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            MuseCollapsibleHeader(collapsed = collapsed) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MuseSize.TopBar)
                        .background(c.page)
                        .padding(start = MuseSize.PagePadding, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(MuseSize.Touch)
                            .combinedClickable(onClick = { scopeSheet = true }, onLongClick = { scopeSheet = true }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "笔记",
                            color = c.textPrimary,
                            fontSize = 22.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (scopeLabel.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = shortenLabel(scopeLabel),
                                color = c.textSecondary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                // 位置不够时先压分类名；chips 里也是同一份截断
                                modifier = Modifier.weight(1f, fill = false).widthIn(max = 110.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        // ▾ 单独一个 48dp 热区：之前和标题共用一个可点区，点箭头经常变成点空白
                        Box(
                            modifier = Modifier
                                .size(MuseSize.Touch)
                                .clip(CircleShape)
                                .combinedClickable(onClick = { scopeSheet = true }, onLongClick = { scopeSheet = true }),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = "切换分类",
                                tint = c.textSecondary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    MuseIconButton(onClick = { nav.push(Screen.AiChat(null)) }, contentDescription = "AI 问答") {
                        SparkIcon(tint = c.accent, modifier = Modifier.size(24.dp))
                    }
                    MuseIconButton(onClick = { nav.push(Screen.Search) }, contentDescription = "搜索") {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }

        // FAB 与撤销条二选一：FAB 走 scale，撤销条走 slide+fade，不再「整块出现/消失」
        val showFab = !firstRunEmpty && undoText == null
        AnimatedVisibility(
            visible = showFab,
            enter = scaleIn(tween(200, easing = MuseMotion.Decelerate), initialScale = 0.6f) + fadeIn(tween(160)),
            exit = scaleOut(tween(160, easing = MuseMotion.Accelerate), targetScale = 0.6f) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                // 先吃系统导航条 inset 再让 88dp（悬浮导航让位）；顺序反了会压到手势条上
                .navigationBarsPadding()
                .padding(end = MuseSize.PagePadding, bottom = 88.dp),
        ) {
            MuseFab(onClick = { createStarter() }, contentDescription = "新建笔记")
        }

        AnimatedContent(
            targetState = undoText,
            transitionSpec = {
                (
                    slideInVertically(tween(240, easing = MuseMotion.Decelerate)) { it } +
                        fadeIn(tween(200, easing = MuseMotion.Standard))
                    ) togetherWith (
                    slideOutVertically(tween(200, easing = MuseMotion.Accelerate)) { it } +
                        fadeOut(tween(160))
                    )
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = MuseSize.PagePadding, end = MuseSize.PagePadding, bottom = 88.dp),
            contentAlignment = Alignment.BottomCenter,
            label = "undoBar",
        ) { undo ->
            // AnimatedContent 留着退场的那一份文案，淡出时不会先变成空串
            if (undo != null) {
                UndoBar(
                    text = undo,
                    onAction = {
                        val action = undoAction
                        clearUndo()
                        action?.invoke()
                    },
                    onExpire = { clearUndo() },
                )
            } else {
                Spacer(Modifier.height(0.dp))
            }
        }
    }

    // ---------------------------------------------------------------- 分类浮层
    MuseSheet(visible = scopeSheet, onDismiss = { scopeSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                SheetGroupLabel("查看")
                SheetActionRow("全部笔记", {
                    scope = NoteScope.ALL
                    scopeSheet = false
                }, selected = scope == NoteScope.ALL)
                SheetActionRow("未分类", {
                    scope = NoteScope.UNCATEGORIZED
                    scopeSheet = false
                }, selected = scope == NoteScope.UNCATEGORIZED)
                folders.sortedBy { it.order }.forEach { folder ->
                    SheetActionRow(folder.name, {
                        scope = NoteScope.FOLDER
                        scopeFolderId = folder.id
                        scopeSheet = false
                    }, selected = scope == NoteScope.FOLDER && scopeFolderId == folder.id)
                }
                SheetActionRow("收藏", {
                    scope = NoteScope.FAVORITE
                    scopeSheet = false
                }, selected = scope == NoteScope.FAVORITE)
                SheetActionRow("归档", {
                    scope = NoteScope.ARCHIVED
                    scopeSheet = false
                }, selected = scope == NoteScope.ARCHIVED)

                Spacer(Modifier.height(8.dp))
                SheetGroupLabel("排序")
                SheetActionRow("按更新时间", {
                    SettingsStore.sortNotes = 0
                    scopeSheet = false
                }, selected = settings.sortNotes == 0)
                SheetActionRow("按创建时间", {
                    SettingsStore.sortNotes = 1
                    scopeSheet = false
                }, selected = settings.sortNotes == 1)
                SheetActionRow("按标题", {
                    SettingsStore.sortNotes = 2
                    scopeSheet = false
                }, selected = settings.sortNotes == 2)

                Spacer(Modifier.height(8.dp))
                SheetActionRow("管理分类与标签", {
                    scopeSheet = false
                    nav.push(Screen.Folders)
                })
            }
        }

    // ---------------------------------------------------------------- 长按动作
    // 动作页与「移动分类」页在同一张 sheet 里切换：之前是两张 sheet 互相顶替，
    // 取消移动时动作页又被条件重新组合出来，看起来像弹回去。
    val actionNote = actionNoteId?.let { id -> notes.firstOrNull { it.id == id } }
    if (actionNote != null) {
        MuseSheet(
            onDismiss = {
                actionNoteId = null
                movePage = false
            },
            title = if (movePage) "移动到分类" else actionNote.displayTitle,
            subtitle = if (movePage) {
                null
            } else {
                "${folderLabelOf(actionNote, folders)} · ${formatWords(actionNote.wordCount)}"
            },
        ) {
            if (movePage) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    SheetActionRow("未分类", {
                        Repo.setNoteFolder(actionNote.id, "")
                        movePage = false
                        actionNoteId = null
                    }, selected = actionNote.folderId.isBlank())
                    folders.sortedBy { it.order }.forEach { folder ->
                        SheetActionRow(folder.name, {
                            Repo.setNoteFolder(actionNote.id, folder.id)
                            movePage = false
                            actionNoteId = null
                        }, selected = actionNote.folderId == folder.id)
                    }
                }
            } else {
                SheetActionRow(
                    text = if (actionNote.pinned) "取消置顶" else "置顶",
                    selected = actionNote.pinned,
                ) {
                    Repo.togglePin(actionNote.id)
                    actionNoteId = null
                }
                SheetActionRow(
                    text = if (actionNote.favorite) "取消收藏" else "收藏",
                    selected = actionNote.favorite,
                ) {
                    Repo.toggleFavorite(actionNote.id)
                    actionNoteId = null
                }
                SheetActionRow(
                    text = if (actionNote.archived) "取消归档" else "归档",
                    selected = actionNote.archived,
                ) {
                    val id = actionNote.id
                    val wasArchived = actionNote.archived
                    Repo.toggleArchive(id)
                    actionNoteId = null
                    undoText = if (wasArchived) "已取消归档" else "已归档「${actionNote.displayTitle}」"
                    undoAction = { Repo.toggleArchive(id) }
                }
                SheetActionRow(text = "移动分类") { movePage = true }
                // 危险动作单独一组：8dp 留白隔开，不再画 1px 分隔线（1.7.0 组内不画线）
                Spacer(Modifier.height(8.dp))
                SheetActionRow(text = "删除", danger = true) {
                    val id = actionNote.id
                    Repo.trashNote(id)
                    actionNoteId = null
                    undoText = "已移到回收站，30 天内可还原"
                    undoAction = { Repo.restoreNote(id) }
                }
            }
        }
    }

    // ---------------------------------------------------------------- 每日回顾浮层
    // snapClose 不需要：这里不紧接着开另一张浮层，走正常的 hide 动画
    MuseSheet(
        visible = reviewOpen,
        onDismiss = { reviewOpen = false },
        title = "今日回顾",
        subtitle = if (reviewPool.isEmpty()) null else "挑几篇旧笔记，花一分钟看看",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MuseSize.PagePadding),
        ) {
            // 换一批：同一批卡片淡出、新一批淡入；内容高度变化交给 AnimatedContent 自带的 size 过渡
            AnimatedContent(
                targetState = reviewRound,
                transitionSpec = {
                    fadeIn(tween(220, easing = MuseMotion.Standard)) togetherWith
                        fadeOut(tween(160, easing = MuseMotion.Standard))
                },
                label = "reviewBatch",
            ) { batch ->
                val cards = DailyReview.pick(
                    notes = notes,
                    dayKey = reviewDayKey,
                    round = batch,
                    count = DailyReview.DEFAULT_COUNT,
                    minAgeDays = DailyReview.DEFAULT_MIN_AGE_DAYS,
                    now = reviewNow,
                )
                MuseGroupColumn {
                    cards.forEachIndexed { index, note ->
                        ReviewCard(
                            note = note,
                            folders = folders,
                            index = index,
                            count = cards.size,
                            onClick = {
                                reviewOpen = false
                                nav.push(Screen.Editor(note.id))
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MuseButton(
                    text = "换一批",
                    primary = false,
                    enabled = reviewCanShuffle,
                    onClick = { reviewRound += 1 },
                    modifier = Modifier.weight(1f),
                )
                MuseButton(
                    text = "关掉",
                    onClick = { reviewOpen = false },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 分类过滤 chips。
 * key 用固定语义 key（不是下标）：分类顺序一变，下标 key 会让所有 chip 重建成新 item，
 * 横向滚动位置和选中动画都会抖。名字在这里截断，避免长分类名把 chip 撑成一条。
 */
@Composable
private fun ScopeChips(chips: List<ChipItem>, state: LazyListState) {
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = MuseSize.PagePadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items = chips, key = { it.key }) { chip ->
            Box(modifier = Modifier.height(MuseSize.Touch), contentAlignment = Alignment.Center) {
                MuseFilterChip(text = chip.label, selected = chip.selected, onClick = chip.onClick)
            }
        }
    }
}

/**
 * 每日回顾入口的显隐壳：池子为空时不占位。
 * 单独抽出来是因为列表分支（LazyColumn 里的 item）和空态分支（Column）都要用它。
 */
@Composable
private fun DailyReviewSlot(visible: Boolean, count: Int, onClick: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(MuseMotion.Content, easing = MuseMotion.Standard)) + fadeIn(tween(160)),
        exit = shrinkVertically(tween(160, easing = MuseMotion.Standard)) + fadeOut(tween(120)),
    ) {
        DailyReviewEntry(count = count, onClick = onClick)
    }
}

/** 「今日回顾」入口卡：单行分组卡（16 圆角），左侧两行文案，右侧箭头，整卡可点（≥48dp）。 */
@Composable
private fun DailyReviewEntry(count: Int, onClick: () -> Unit) {
    val c = palette()
    MuseGroupItem(
        index = 0,
        count = 1,
        onClick = onClick,
        minHeight = 64.dp,
        modifier = Modifier.padding(start = MuseSize.PagePadding, end = MuseSize.PagePadding, top = 4.dp),
        contentPadding = PaddingValues(horizontal = MuseSize.PagePadding, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "今日回顾",
                    color = c.textPrimary,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                // 池子可能几百篇，浮层只给 3 篇：文案别让人以为里面全都有
                Text(
                    text = if (count > DailyReview.DEFAULT_COUNT) {
                        "从 $count 篇旧笔记里挑 ${DailyReview.DEFAULT_COUNT} 篇"
                    } else {
                        "有 $count 篇旧笔记，花一分钟看看"
                    },
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = c.textSecondary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/**
 * 两级标签筛选：第一行一级标签，选中一级后下面展开第二行（它的直接子标签）。
 *
 * - 两行都走 AnimatedVisibility：一级标签没了（全删）整行收起，二级只在一级选中时出现；
 * - key 用标签路径而不是下标：改名/新增时横向位置不跳；
 * - 一级和二级 chip 的选中样式共用 MuseFilterChip（48dp 命中）。
 */
@Composable
private fun TagFilterRows(
    tops: List<Pair<String, Int>>,
    selected: String,
    childTags: List<String>,
    topState: LazyListState,
    childState: LazyListState,
    onSelect: (String) -> Unit,
) {
    val selectedTop = Tags.topLevel(selected)
    Column(modifier = Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = tops.isNotEmpty(),
            enter = expandVertically(tween(MuseMotion.Content, easing = MuseMotion.Standard)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(160, easing = MuseMotion.Standard)) + fadeOut(tween(120)),
        ) {
            LazyRow(
                state = topState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = MuseSize.PagePadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = tops, key = { "tag_top_${it.first}" }) { chip ->
                    MuseFilterChip(
                        text = shortenLabel(chip.first),
                        selected = selectedTop == chip.first,
                        onClick = {
                            // 已选中的一级再点一次 = 取消筛选；二级选中时点一级 = 收回到一级
                            onSelect(if (selected == chip.first) "" else chip.first)
                        },
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = childTags.isNotEmpty(),
            enter = expandVertically(tween(MuseMotion.Content, easing = MuseMotion.Standard)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(160, easing = MuseMotion.Standard)) + fadeOut(tween(120)),
        ) {
            LazyRow(
                state = childState,
                modifier = Modifier.fillMaxWidth(),
                // 起点缩进 20dp，视觉上从属于上一行
                contentPadding = PaddingValues(start = MuseSize.PagePadding + 20.dp, end = MuseSize.PagePadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = childTags, key = { "tag_child_$it" }) { fullPath ->
                    MuseFilterChip(
                        text = shortenLabel(Tags.leaf(fullPath)),
                        selected = selected == fullPath,
                        onClick = {
                            // 再点已选中的二级 = 取消收窄，回到一级
                            onSelect(if (selected == fullPath) selectedTop else fullPath)
                        },
                    )
                }
            }
        }
    }
}

/**
 * 回顾浮层里的一张卡：标题 2 行 + 摘要 2 行 + 分类 · 相对时间。
 * 摘要和标题重复时（无标题笔记）不重复显示同一段文字。
 * 形态与列表一致：组内行卡（16/4 圆角、2dp 缝隙），不再套 24dp 容器卡。
 */
@Composable
private fun ReviewCard(note: Note, folders: List<Folder>, index: Int, count: Int, onClick: () -> Unit) {
    val c = palette()
    MuseGroupItem(
        index = index,
        count = count,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = MuseSize.PagePadding, vertical = 12.dp),
    ) {
        Text(
            text = note.displayTitle,
            color = c.textPrimary,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val preview = note.previewText
        val showPreview = note.title.isNotBlank() && preview.isNotBlank() && preview.trim() != note.displayTitle.trim()
        if (showPreview) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = preview,
                color = c.textSecondary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = folderLabelOf(note, folders),
                color = c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 96.dp),
            )
            MetaDot()
            Text(
                text = Texts.relative(note.updatedAt),
                color = c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** 起手模板文字链：主按钮下方一行 12sp，点击其中一段直接建对应标题的笔记。 */
@Composable
private fun StarterTextChain(onPick: (String) -> Unit) {
    val c = palette()
    val text = buildAnnotatedString {
        append("或者从模板开始：")
        STARTERS.forEachIndexed { index, starter ->
            if (index > 0) append(" · ")
            pushStringAnnotation(tag = STARTER_TAG, annotation = starter)
            withStyle(SpanStyle(color = c.accent)) { append(starter) }
            pop()
        }
    }
    ClickableText(
        text = text,
        style = TextStyle(
            color = c.textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
        ),
        // 320dp + 大字号下最多折到 4 行；再长才省略，不会把模板选项整段吃掉
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        onClick = { offset ->
            text.getStringAnnotations(tag = STARTER_TAG, start = offset, end = offset)
                .firstOrNull()
                ?.let { onPick(it.item) }
        },
    )
}

private class ChipItem(
    val key: String,
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/**
 * 列表行卡：标题 16/24 + 摘录 16/24 + 元信息 12/16（分类 · 相对时间 · 标签点 · 字数）。
 * 组内一卡一行，圆角由 [groupShape] 按 index/count 算；长按走父级传入的 combinedClickable。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteCardRow(
    note: Note,
    folders: List<Folder>,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val c = palette()
    // 先 clip 再绑长按：水波被圆角裁住，不会在 2dp 缝隙里画出方块
    MuseGroupItem(
        index = index,
        count = count,
        modifier = modifier
            .clip(groupShape(index, count))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentPadding = PaddingValues(horizontal = MuseSize.PagePadding, vertical = 12.dp),
    ) {
        val headTitle = note.displayTitle
        Text(
            text = headTitle,
            color = c.textPrimary,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Medium,
            // 唯一入口的标题：320dp + fontScale 1.12 下长中文标题单行只剩几个字，给两行
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val preview = note.previewText
        // 标题为空时 displayTitle 本身就是正文开头，再显示摘要就是同一段话写两遍
        val showPreview = note.title.isNotBlank() && preview.isNotBlank() && preview.trim() != headTitle.trim()
        if (showPreview) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = preview,
                color = c.textSecondary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        // 元信息一行：分类名先吃满自己的宽度再让时间缩，右侧字数永远可见（不再把行撑出卡片）
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = folderLabelOf(note, folders),
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 88.dp),
                )
                MetaDot()
                Text(
                    text = Texts.relative(note.updatedAt),
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                note.tags.take(3).forEach { _ ->
                    Box(
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(c.accent.copy(alpha = 0.55f)),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = formatWords(note.wordCount),
                color = c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // 元信息行最右侧：给个上限，长字数文案也不会把整行挤出去
                modifier = Modifier.widthIn(max = 88.dp),
            )
        }
    }
}

@Composable
private fun MetaDot() {
    val c = palette()
    Box(
        modifier = Modifier
            .padding(horizontal = 6.dp)
            .size(2.dp)
            .clip(CircleShape)
            .background(c.textSecondary.copy(alpha = 0.6f)),
    )
}

/** 浮层里的分组标签：14/20/500 次色字，左缘与动作行（20dp）对齐；组间靠 8dp 留白，不画分隔线。 */
@Composable
private fun SheetGroupLabel(text: String) {
    val c = palette()
    Text(
        text = text,
        color = c.textSecondary,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 4.dp),
    )
}
