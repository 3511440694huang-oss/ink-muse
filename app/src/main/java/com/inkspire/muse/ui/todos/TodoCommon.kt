package com.inkspire.muse.ui.todos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.Texts
import com.inkspire.muse.data.TodoItem
import com.inkspire.muse.data.TodoList
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.Screen
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCard
import com.inkspire.muse.ui.components.MuseCheckCircle
import com.inkspire.muse.ui.components.MuseEmptyState
import com.inkspire.muse.ui.components.MuseFab
import com.inkspire.muse.ui.components.MuseGroupItem
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.components.MuseSectionHeader
import com.inkspire.muse.ui.notes.UndoBar
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * 待办列表的排序方式。只存在内存里（[TodoSortState]），不动 data/ 的数据结构。
 */
enum class TodoSort(val label: String) {
    SMART("智能排序"),
    PRIORITY("按优先级"),
    DUE("按日期"),
}

/** 排序偏好在进程内共享：首页 ↔ 单清单页来回切换不丢。 */
object TodoSortState {
    var mode by mutableStateOf(TodoSort.SMART)
}

/** 一条刚被删掉、还能撤销的待办，以及它的删除时刻。 */
class DeletedTodo(val item: TodoItem, val at: Long = System.currentTimeMillis())

/**
 * 待办删除的撤销位：详情页删完要 pop 回列表，撤销条却画在列表（[TodoContent]）底部，
 * 所以这份「最近一次删除」得放进程级。和 [TodoSortState] 一样只在内存里，不落盘。
 */
object TodoUndo {

    /** 撤销窗口，与 NotesKit.UndoBar 的 8s 保持一致。 */
    const val WINDOW_MS = 8_000L

    private val state = mutableStateOf<DeletedTodo?>(null)

    val pending: DeletedTodo?
        get() = state.value

    fun offer(item: TodoItem) {
        state.value = DeletedTodo(item)
    }

    fun clear() {
        state.value = null
    }

    /** 超窗的旧记录清掉，避免从别的页面回来时又冒出一条早就该消失的撤销条。 */
    fun dropIfExpired(now: Long = System.currentTimeMillis()) {
        val p = state.value ?: return
        if (now - p.at > WINDOW_MS) state.value = null
    }
}

/** 「更多」菜单里的自定义项（清单页用它挂「重命名清单 / 删除清单」）。 */
data class TodoMenuAction(val label: String, val onClick: () -> Unit)

// ------------------------------------------------------------------ 分组

/** 分组顺序固定：逾期 → 今天 → 未来 → 无日期 → 已完成。 */
private enum class Bucket(val label: String) {
    OVERDUE("逾期"),
    TODAY("今天"),
    FUTURE("未来"),
    NO_DATE("无日期"),
    DONE("已完成"),
}

private sealed class ListEntry {
    abstract val key: String

    class Header(val bucket: Bucket, val count: Int) : ListEntry() {
        override val key: String get() = "h-" + bucket.name
    }

    /**
     * 组内一行。[index]/[count] 是它在**所属分组**里的位置与组内条数：
     * 只用于算 16/4 圆角（MuseGroupItem），不参与排序，也不改任何数据。
     */
    class Item(val todo: TodoItem, val index: Int, val count: Int) : ListEntry() {
        override val key: String get() = "t-" + todo.id
    }
}

/**
 * 把待办摊平成「组头 + 行」的一维列表，交给 LazyColumn（带稳定 key，位置变化才有动画）。
 *
 * @param settling 刚勾选、还在 400ms 停留期内的 id：这些条目暂时留在原分组，不立刻沉底。
 */
private fun buildEntries(
    all: List<TodoItem>,
    listId: String?,
    settling: Set<String>,
    sort: TodoSort,
    doneExpanded: Boolean,
): List<ListEntry> {
    val scoped = if (listId == null) all else all.filter { it.listId == listId }
    if (scoped.isEmpty()) return emptyList()
    val now = System.currentTimeMillis()
    val buckets = LinkedHashMap<Bucket, MutableList<TodoItem>>()
    Bucket.entries.forEach { buckets[it] = mutableListOf() }
    scoped.forEach { todo ->
        val bucket = when {
            todo.done && todo.id !in settling -> Bucket.DONE
            todo.dueAt <= 0L -> Bucket.NO_DATE
            Texts.due(todo.dueAt, now) == "已逾期" -> Bucket.OVERDUE
            Texts.due(todo.dueAt, now) == "今天" -> Bucket.TODAY
            else -> Bucket.FUTURE
        }
        buckets.getValue(bucket).add(todo)
    }

    val byDate: (TodoItem) -> Long = { if (it.dueAt <= 0L) Long.MAX_VALUE else it.dueAt }
    val comparator: Comparator<TodoItem> = when (sort) {
        TodoSort.SMART -> compareByDescending<TodoItem> { it.priority }
            .thenBy(byDate)
            .thenBy { it.createdAt }

        TodoSort.PRIORITY -> compareByDescending<TodoItem> { it.priority }.thenBy(byDate)
        TodoSort.DUE -> compareBy(byDate).thenByDescending { it.priority }
    }

    val rows = mutableListOf<ListEntry>()
    listOf(Bucket.OVERDUE, Bucket.TODAY, Bucket.FUTURE, Bucket.NO_DATE).forEach { bucket ->
        val group = buckets.getValue(bucket).sortedWith(comparator)
        if (group.isNotEmpty()) {
            rows += ListEntry.Header(bucket, group.size)
            group.forEachIndexed { i, item -> rows += ListEntry.Item(item, i, group.size) }
        }
    }
    val done = buckets.getValue(Bucket.DONE).sortedByDescending { it.doneAt }
    if (done.isNotEmpty()) {
        rows += ListEntry.Header(Bucket.DONE, done.size)
        if (doneExpanded) done.forEachIndexed { i, item -> rows += ListEntry.Item(item, i, done.size) }
    }
    return rows
}

/** 今天的进度：返回 (已完成, 总数)，只统计到期日在今天的（含已完成）。 */
private fun todayProgress(todos: List<TodoItem>, now: Long): Pair<Int, Int> {
    val todays = todos.filter { it.dueAt > 0L && Texts.due(it.dueAt, now) == "今天" }
    return todays.count { it.done } to todays.size
}

/** 日期徽章文案：`Texts.due()` + 有时分时补上 HH:mm（全天件 23:59 不补）。 */
private fun dueBadge(dueAt: Long, now: Long): String {
    val label = Texts.due(dueAt, now)
    if (dueAt <= 0L || label == "已逾期") return label
    val cal = Calendar.getInstance().apply { timeInMillis = dueAt }
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val minute = cal.get(Calendar.MINUTE)
    if (hour == 23 && minute == 59) return label
    // 两位日号走「12/31 15:00」紧凑格式：96dp 槽在 320dp/1.12 下也放得下，不裁尾
    val compact = if (label.endsWith("日") && '月' in label) {
        val month = label.substringBefore("月")
        val day = label.substringAfter("月").removeSuffix("日")
        "$month/$day"
    } else {
        label
    }
    return String.format("%s %02d:%02d", compact, hour, minute)
}

// ------------------------------------------------------------------ 共享小件

/** 底部悬浮层（FAB / 撤销条）与快速添加底栏之间的间距。 */
private val BottomFloatGap = 12.dp

/** 子任务行退场时长：先收回这一行、再从数据里删掉，后面的行才会跟着平滑上移。 */
internal val SubTaskExitMs = MuseMotion.Move.toLong()

/**
 * 子任务行的位置动画容器。
 *
 * 详情页与编辑浮层的子任务都排在一个可滚动的 Column 里（不是 LazyColumn，
 * 拿不到 LazyItemScope.animateItemPlacement），所以这里用 AnimatedVisibility 把
 * 「这一行收回 → 后面的行跟着上移」做成连续动画：调用方先把 id 放进 leaving，
 * [SubTaskExitMs] 之后再真正从数据里删。
 */
@Composable
internal fun SubTaskRowSlot(
    itemKey: Any?,
    leaving: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // key 按子任务 id 固定：删除第 N 条后，第 N+1 条不会复用它的 AnimatedVisibility 状态
    // 再播一次展开，而是各自保持自己的显隐身份。
    androidx.compose.runtime.key(itemKey) {
        AnimatedVisibility(
            visible = !leaving,
            modifier = modifier.fillMaxWidth(),
            enter = expandVertically(animationSpec = tween(MuseMotion.Page, easing = MuseMotion.Standard)) +
                fadeIn(animationSpec = tween(MuseMotion.Micro)),
            exit = shrinkVertically(animationSpec = tween(MuseMotion.Move, easing = MuseMotion.Standard)) +
                fadeOut(animationSpec = tween(MuseMotion.Micro)),
        ) {
            content()
        }
    }
}

/**
 * 底部悬浮层（FAB / 撤销条）的显隐容器。
 *
 * 为什么不直接在列表那个 Box 里写 AnimatedVisibility：那个重载集合里还有 ColumnScope 版本，
 * 在 Column → Box 嵌套里会被解析到 ColumnScope 那个，LayoutScopeMarker 判定「隐式接收者」
 * 直接报错。抽到这个没有布局 scope 的函数里，只会命中顶层重载。
 */
@Composable
private fun FloatLayerSlot(
    visible: Boolean,
    modifier: Modifier = Modifier,
    enter: EnterTransition,
    exit: ExitTransition,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = enter,
        exit = exit,
    ) {
        content()
    }
}

// ------------------------------------------------------------------ 主体

/**
 * 待办列表主体：首页（listId = null，全部清单）与单清单页共用同一份实现。
 *
 * @param listId null = 所有清单
 * @param root true = 底部要给悬浮导航留位
 * @param showListSwitcher 标题后面的 ▾（首页才有；点开清单浮层）
 * @param moreActions 「更多」菜单底部的自定义项（清单页：重命名 / 删除）
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun TodoContent(
    nav: MuseNavigator,
    listId: String?,
    title: String,
    modifier: Modifier = Modifier,
    root: Boolean = true,
    onBack: (() -> Unit)? = null,
    showListSwitcher: Boolean = false,
    topActions: @Composable () -> Unit = {},
    moreActions: List<TodoMenuAction> = emptyList(),
) {
    val c = palette()
    val todos by Repo.todos.collectAsState()
    val lists by Repo.lists.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    // 顶栏实测高度：清单名较长时标题折成两行、顶栏会比 56dp 高，
    // 列表首项 / 空态必须让出同样多的高度，否则第一张卡片的顶边被压在顶栏下面。
    // rememberSaveable：旋转 / 进程重建 / 从详情页返回恢复时保住实测值，否则会先按 56dp 兜底
    // 画一帧再跳到真实高度（列表 padding 与首项位置闪一下）。0 仍由下一行用 MuseSize.TopBar 兜底。
    val density = LocalDensity.current
    var headerPx by rememberSaveable { mutableStateOf(0) }
    val headerHeight = if (headerPx > 0) with(density) { headerPx.toDp() } else MuseSize.TopBar

    var moreOpen by remember { mutableStateOf(false) }
    var switcherOpen by remember { mutableStateOf(false) }
    var doneExpanded by rememberSaveable { mutableStateOf(false) }
    var sheetNew by remember { mutableStateOf(false) }
    var sheetEditingId by remember { mutableStateOf<String?>(null) }
    var confirmClearDone by remember { mutableStateOf(false) }
    /** 勾选后停留期的条目：400ms 内不沉底，避免「刚勾就消失」的心慌。 */
    val settling = remember { mutableStateMapOf<String, Boolean>() }
    /** 刚删除、还在 8s 撤销窗口里的那条（详情页 / 编辑浮层删的都记在这里）。 */
    val deleted = TodoUndo.pending?.takeIf { System.currentTimeMillis() - it.at <= TodoUndo.WINDOW_MS }
    LaunchedEffect(Unit) { TodoUndo.dropIfExpired() }
    /** 撤销条退场时 TodoUndo 已清空，留一份快照撑住文案与撤销动作（否则退场时文字先空掉）。 */
    var undoSnapshot by remember { mutableStateOf<DeletedTodo?>(null) }
    val undoShown = deleted ?: undoSnapshot
    LaunchedEffect(deleted) { if (deleted != null) undoSnapshot = deleted }
    /** 键盘是否弹起：弹起时底栏给悬浮导航预留的 84dp 要归零，否则键盘上会空一大截。 */
    val imeOpen = WindowInsets.isImeVisible
    /** 刚从快速添加里新增的那条：不在视口里就滚过去（否则回车存完像什么都没发生）。 */
    var jumpTo by remember { mutableStateOf<String?>(null) }

    // 新增行要等一帧量好后才有位置：这里让出两帧再滚，避免滚到上一条
    LaunchedEffect(jumpTo) {
        val id = jumpTo ?: return@LaunchedEffect
        jumpTo = null
        delay(32)
        val key = "t-" + id
        if (listState.layoutInfo.visibleItemsInfo.any { it.key == key }) return@LaunchedEffect
        val index = buildEntries(Repo.todos.value, listId, settling.keys, TodoSortState.mode, doneExpanded)
            .indexOfFirst { it.key == key }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    val scoped = remember(todos, listId) {
        if (listId == null) todos else todos.filter { it.listId == listId }
    }
    val entries = buildEntries(todos, listId, settling.keys, TodoSortState.mode, doneExpanded)
    val now = System.currentTimeMillis()
    val (todayDone, todayTotal) = todayProgress(scoped, now)
    val listNameOf: (String) -> String = { id -> lists.firstOrNull { it.id == id }?.name ?: "" }

    fun toggle(todo: TodoItem) {
        Repo.toggleTodo(todo.id)
        if (!todo.done) {
            settling[todo.id] = true
            scope.launch {
                delay(400)
                settling.remove(todo.id)
            }
        } else {
            settling.remove(todo.id)
        }
    }

    fun clearCompleted() {
        if (listId != null) {
            Repo.clearCompleted(listId)
        } else {
            lists.forEach { Repo.clearCompleted(it.id) }
        }
    }

    if (confirmClearDone) {
        TodoConfirmDialog(
            title = "清除已完成？",
            body = "${scoped.count { it.done }} 条已完成待办会被永久删除，不能恢复。",
            confirmText = "删除",
            onConfirm = {
                clearCompleted()
                confirmClearDone = false
            },
            onDismiss = { confirmClearDone = false },
        )
    }

    fun addQuick(raw: String) {
        val parsed = QuickParse.parse(raw)
        val target = listId ?: lists.firstOrNull()?.id ?: TodoList.DEFAULT_ID
        val created = Repo.addTodo(target, parsed.title, parsed.dueAt)
        // 新条目会按日期/优先级排进某个分组，可能落在视口外：记下来，等列表量好后滚过去
        jumpTo = created.id
    }

    // 顶栏随滚动收起：滚过 24dp 收、回到 24dp 内展开（滞回，不动一下就没）
    val hideThreshold = with(LocalDensity.current) { 24.dp.toPx() }
    // 恢复列表位置时按当前 offset 直接进入收起态，避免「先展开再收」的一帧
    var headerHidden by remember {
        mutableStateOf(listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > hideThreshold)
    }
    LaunchedEffect(listState, hideThreshold) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val position = if (index > 0) (hideThreshold * 2).toInt() else offset
                if (!headerHidden && position > hideThreshold) {
                    headerHidden = true
                } else if (headerHidden && position < hideThreshold / 2) {
                    headerHidden = false
                }
            }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (entries.isEmpty()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Spacer(modifier = Modifier.height(headerHeight))
                    MuseEmptyState(
                        title = "今天想完成点什么？",
                        description = "右下角新建一件事，或在下面直接打一行字——试试「明天下午三点 交材料」。",
                        action = {
                            MuseButton(text = "新建待办", onClick = { sheetNew = true })
                        },
                        modifier = Modifier.padding(top = 40.dp),
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // 行卡之间的 2dp 页面色缝隙（不是 1px 分隔线，也不是 8dp 卡间距）
                    verticalArrangement = Arrangement.spacedBy(MuseSize.GroupGap),
                    contentPadding = PaddingValues(
                        top = headerHeight,
                        bottom = if (root) MuseSize.RootBottomPadding else 88.dp,
                    ),
                ) {
                    item(key = "progress") {
                        ProgressCard(
                            doneCount = todayDone,
                            total = todayTotal,
                            modifier = Modifier.padding(
                                start = MuseSize.PagePadding,
                                end = MuseSize.PagePadding,
                                top = 8.dp,
                                bottom = 8.dp,
                            ),
                        )
                    }
                    items(entries, key = { it.key }) { entry ->
                        Box(modifier = Modifier.animateItemPlacement(MuseMotion.moveSpec())) {
                            when (entry) {
                                is ListEntry.Header -> SectionRow(
                                    bucket = entry.bucket,
                                    count = entry.count,
                                    expanded = doneExpanded,
                                    onToggleDone = { doneExpanded = !doneExpanded },
                                )

                                // 组内一行卡：组首/组尾 16、组内 4 圆角，组内不画分隔线
                                is ListEntry.Item -> MuseGroupItem(
                                    index = entry.index,
                                    count = entry.count,
                                    modifier = Modifier.padding(horizontal = MuseSize.PagePadding),
                                ) {
                                    TodoRow(
                                        todo = entry.todo,
                                        listName = if (listId == null) listNameOf(entry.todo.listId) else null,
                                        onClick = { nav.push(Screen.TodoDetail(entry.todo.id)) },
                                        onLongClick = { sheetEditingId = entry.todo.id },
                                        onToggle = { toggle(entry.todo) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // FAB 与撤销条都在「底栏之上的 Box」里，坐标就贴底栏上沿 12dp：
            // 以前这里还写 88dp，实际离屏底 ~230dp（底栏自己已经为悬浮导航留过位，不该再叠一次）
            FloatLayerSlot(
                visible = deleted == null,
                enter = fadeIn(tween(MuseMotion.Micro)) +
                    scaleIn(tween(MuseMotion.Enter, easing = MuseMotion.Standard), initialScale = 0.86f),
                exit = fadeOut(tween(MuseMotion.Micro)) +
                    scaleOut(tween(MuseMotion.Micro, easing = MuseMotion.Standard), targetScale = 0.86f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = MuseSize.PagePadding, bottom = BottomFloatGap),
            ) {
                MuseFab(
                    onClick = { sheetNew = true },
                    contentDescription = "新建待办",
                )
            }

            // 删除后的撤销条：8s 自动过期，撤销把条目按原字段插回去（FAB 暂时让位，避免压住）
            FloatLayerSlot(
                visible = deleted != null,
                enter = fadeIn(tween(MuseMotion.Page)) +
                    slideInVertically(tween(MuseMotion.Page, easing = MuseMotion.Standard)) { it / 2 },
                exit = fadeOut(tween(MuseMotion.Micro)) +
                    slideOutVertically(tween(MuseMotion.Micro, easing = MuseMotion.Standard)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = MuseSize.PagePadding,
                        end = MuseSize.PagePadding,
                        bottom = BottomFloatGap,
                    ),
            ) {
                undoShown?.let { d ->
                    UndoBar(
                        text = "已删除「${d.item.title.ifBlank { "未命名待办" }}」",
                        onAction = {
                            val item = d.item
                            TodoUndo.clear()
                            Repo.restoreTodo(item)
                        },
                        onExpire = { TodoUndo.clear() },
                    )
                }
            }

            TodoHeader(
                title = title,
                hidden = headerHidden,
                onBack = onBack,
                onTitleTap = if (showListSwitcher) {
                    { switcherOpen = true }
                } else {
                    null
                },
                modifier = Modifier.align(Alignment.TopCenter),
                onHeight = { headerPx = it },
            ) {
                topActions()
                Box {
                    MuseIconButton(
                        onClick = { moreOpen = true },
                        contentDescription = "更多",
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "更多",
                            tint = c.textPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                        val finished = scoped.count { it.done }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (finished > 0) "清除已完成（$finished）" else "清除已完成",
                                    fontSize = 16.sp,
                                    color = if (finished > 0) c.textPrimary else c.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            enabled = finished > 0,
                            onClick = {
                                moreOpen = false
                                confirmClearDone = true
                            },
                        )
                        Text(
                            text = "排序",
                            color = c.textSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp),
                        )
                        TodoSort.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = mode.label,
                                        fontSize = 16.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingIcon = {
                                    if (TodoSortState.mode == mode) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "当前排序",
                                            tint = c.accent,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                },
                                onClick = {
                                    TodoSortState.mode = mode
                                    moreOpen = false
                                },
                            )
                        }
                        if (moreActions.isNotEmpty()) {
                            moreActions.forEach { action ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = action.label,
                                            fontSize = 16.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    onClick = {
                                        moreOpen = false
                                        action.onClick()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        QuickAddBar(
            hint = "添加一件事，回车即存",
            onAdd = { addQuick(it) },
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                // 键盘弹起时底栏已经贴着键盘，再留悬浮导航的 84dp 会空出一大截
                .padding(bottom = when { imeOpen -> 0.dp; root -> 84.dp; else -> 8.dp }),
        )
    }

    if (switcherOpen) {
        TodoListPickerSheet(
            lists = lists,
            todos = todos,
            onPick = { picked ->
                switcherOpen = false
                nav.push(Screen.TodoListDetail(picked))
            },
            onDismiss = { switcherOpen = false },
        )
    }

    if (sheetNew || sheetEditingId != null) {
        TodoSheet(
            todoId = sheetEditingId,
            listId = listId ?: lists.firstOrNull()?.id ?: TodoList.DEFAULT_ID,
            onDismiss = {
                sheetNew = false
                sheetEditingId = null
            },
        )
    }
}

// ------------------------------------------------------------------ 顶栏

/**
 * 56dp 起高的顶栏：标题（可点开清单浮层）+ 右侧动作；随滚动上移收起。
 *
 * 高度只给下限：自定义清单名可能很长，标题折成两行时整条顶栏跟着长高（不像原来写死 56dp 把第二行切掉），
 * 收起位移用实测高度算，整条仍能完整移出屏幕；[onHeight] 把实测 px 回报给列表，让首项让出同样多的高度。
 */
@Composable
private fun TodoHeader(
    title: String,
    hidden: Boolean,
    onBack: (() -> Unit)?,
    onTitleTap: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onHeight: (Int) -> Unit = {},
    trailing: @Composable RowScope.() -> Unit,
) {
    val c = palette()
    // 动画留在 Header 内部，只把 Boolean 传进来：460ms 收起期间 TodoContent / 列表不会每帧重组。
    val hideFraction = animateFloatAsState(
        targetValue = if (hidden) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (hidden) MuseMotion.Collapse else MuseMotion.Page,
            easing = MuseMotion.Standard,
        ),
        label = "header",
    )
    // 实测高度（px）：标题换行后 56dp 不够用，收起位移不能再用固定 token
    var barPx by remember { mutableStateOf(0) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.TopBar)
            .onSizeChanged {
                barPx = it.height
                onHeight(it.height)
            }
            .graphicsLayer {
                val f = hideFraction.value
                // 用自己量到的高度平移：换行变高之后也整条移出去，不会在顶部留一条边。
                // 首帧还没量到（barPx=0，例如从滚动位置恢复、一进来就是收起态）时退回设计值。
                translationY = -f * (if (barPx > 0) barPx.toFloat() else MuseSize.TopBar.toPx())
                alpha = 1f - f
            }
            .background(c.page),
        // 外框只给下限后，内容行按自身高度（48dp 触摸区）居中，视觉位置与固定 56dp 时一致
        contentAlignment = Alignment.Center,
    ) {
        Row(
            // fillMaxWidth 而不是 fillMaxSize：外框现在是 heightIn(min) 而不是固定高度，
            // 再来一个 fillMaxSize 会把这行撑到父级给的整个高度（顶栏盖住整屏）
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                MuseIconButton(onClick = onBack, contentDescription = "返回") {
                    Icon(
                        imageVector = Icons.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = c.textPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                // 标题左缘 = 4 + 48 + 8 = 60，与 MuseTopBar 同一基线
                Spacer(modifier = Modifier.width(8.dp))
            } else {
                Spacer(modifier = Modifier.width(12.dp))
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = MuseSize.Touch)
                    .then(if (onTitleTap != null) Modifier.clickable(onClick = onTitleTap) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    color = c.textPrimary,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Medium,
                    // 清单名只在这里显示一次：允许两行，不在一行里切掉后半截
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (onTitleTap != null) {
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = "切换清单",
                        tint = c.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            trailing()
        }
    }
}

// ------------------------------------------------------------------ 进度

/** 顶部一行进度：MuseCard + 「今天 N 件事 · 已完成 M」+ 2dp 细进度条。 */
@Composable
private fun ProgressCard(doneCount: Int, total: Int, modifier: Modifier = Modifier) {
    val c = palette()
    val fraction = if (total <= 0) 0f else doneCount.toFloat() / total
    MuseCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (total == 0) "今天没有到期的事" else "今天 $total 件事 · 已完成 $doneCount",
                color = c.textPrimary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                // 和右侧「3/12」并排：行内文本给 weight + 允许两行，窄屏不把这句话截成半句
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (total > 0) {
                Text(
                    text = "$doneCount/$total",
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        ThinProgress(fraction = fraction)
    }
}

/** 2dp 细进度条。 */
@Composable
private fun ThinProgress(fraction: Float, modifier: Modifier = Modifier) {
    val c = palette()
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(MuseMotion.Move, easing = MuseMotion.Standard),
        label = "progress",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(c.separator),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animated)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(c.accent),
        )
    }
}

// ------------------------------------------------------------------ 组头 / 行

/** 组头：逾期带红点，已完成可点开折叠。 */
@Composable
private fun SectionRow(
    bucket: Bucket,
    count: Int,
    expanded: Boolean,
    onToggleDone: () -> Unit,
) {
    val c = palette()
    val isDone = bucket == Bucket.DONE
    // 数量做过场：清空已完成 / 勾选沉底时数字不再硬跳
    val shownCount by animateIntAsState(
        targetValue = count,
        animationSpec = tween(MuseMotion.Move, easing = MuseMotion.Standard),
        label = "sectionCount",
    )
    // 箭头只画一个，靠旋转表示展开/收起（以前是两套 icon 瞬切）
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(MuseMotion.Move, easing = MuseMotion.Standard),
        label = "doneArrow",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isDone) Modifier.heightIn(min = MuseSize.Touch) else Modifier)
            .then(if (isDone) Modifier.clickable(onClick = onToggleDone) else Modifier),
    ) {
        MuseSectionHeader(
            text = bucket.label,
            action = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (bucket == Bucket.OVERDUE) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(c.danger),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = "$shownCount",
                        color = c.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isDone) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = if (expanded) "收起已完成" else "展开已完成",
                            tint = c.textSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = arrowRotation },
                        )
                    }
                }
            },
        )
    }
}

/**
 * 一行待办（组内行卡，由 [MuseGroupItem] 提供 16/4 圆角与 2dp 缝隙）：
 * 勾选圈（视觉 22 / 热区 48）+ 优先级 3dp 竖条 + 标题 16/24 + 右侧日期徽章。
 * 勾选立刻换样式（颜色 220ms 过渡 + 划线），400ms 后才由父级沉入「已完成」。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TodoRow(
    todo: TodoItem,
    listName: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggle: () -> Unit,
) {
    val c = palette()
    val struck by animateFloatAsState(
        targetValue = if (todo.done) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = MuseMotion.Standard),
        label = "strike",
    )
    val titleColor by animateColorAsState(
        targetValue = if (todo.done) c.textSecondary else c.textPrimary,
        animationSpec = tween(durationMillis = 220, easing = MuseMotion.Standard),
        label = "titleColor",
    )
    val meta = buildList {
        if (todo.subs.isNotEmpty()) add("子任务 ${todo.subs.count { it.done }}/${todo.subs.size}")
        if (!listName.isNullOrBlank()) add(listName)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 整行 48dp 起（MuseGroupItem 还给 56 的下限）：点击区覆盖勾选圈以外的全部文字区
            .heightIn(min = MuseSize.Row)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            // 勾选圈是 48dp 热区、圈本身只有 22：内侧补 4dp 让圈心落在行内 ~16dp 的视觉位上，
            // 右端留 16dp 给日期徽章，别贴到卡片圆角上
            .padding(start = 4.dp, end = MuseSize.PagePadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MuseCheckCircle(checked = todo.done, onToggle = onToggle)
        if (todo.priority > 0) {
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .width(3.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (todo.priority >= 2) c.danger else c.accent),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 12.dp)
                .padding(end = 4.dp),
        ) {
            Text(
                text = todo.title.ifBlank { "未命名" },
                color = titleColor,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (struck > 0.5f) TextDecoration.LineThrough else TextDecoration.None,
            )
            if (meta.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = meta.joinToString(" · "),
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    // 「子任务 1/3 · 某个很长的清单名」在聚合页里是清单名的唯一展示位：两行再省略
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (todo.dueAt > 0L) {
            val label = Texts.due(todo.dueAt)
            DueBadgeSlot(
                text = dueBadge(todo.dueAt, System.currentTimeMillis()),
                color = when {
                    todo.done -> c.textSecondary
                    label == "已逾期" -> c.danger
                    label == "今天" -> c.accent
                    else -> c.textSecondary
                },
            )
        } else {
            // 无日期也占同样宽的槽：以前是 16dp 的 spacer，行尾宽度会在 48–105dp 之间跳
            DueBadgeSlot(text = null, color = c.textSecondary)
        }
    }
}

/**
 * 行尾日期槽：固定 64–96dp。
 *
 * 有日期写字（单行 + 省略号），无日期留同宽空槽；宽度不再随「今天 09:30 / 已逾期」在
 * 48–105dp 之间跳，列表右边缘因此是齐的。
 */
@Composable
private fun DueBadgeSlot(text: String?, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .heightIn(min = MuseSize.Touch)
            .widthIn(min = 64.dp, max = 96.dp)
            .padding(start = 8.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        if (!text.isNullOrEmpty()) {
            Text(
                text = text,
                color = color,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ------------------------------------------------------------------ 快速添加

/** 底部快速添加行：48dp 全圆输入框（16sp），输入回车即建（本地解析日期，不依赖 AI）。 */
@Composable
private fun QuickAddBar(
    hint: String,
    onAdd: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = palette()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var text by remember { mutableStateOf("") }
    fun commit() {
        val raw = text.trim()
        if (raw.isEmpty()) return
        onAdd(raw)
        text = ""
        // 回车即存后收键盘：否则键盘一直盖着底下刚新增的那一行
        keyboard?.hide()
        focus.clearFocus()
    }
    Column(modifier = modifier.fillMaxWidth()) {
        // 底栏不再画 1px 分隔线：用一个 48dp 全圆输入框（card 底）和列表拉开层级，
        // 与 MuseSearchField 同一套形态（16sp 输入、48 热区、无描边无阴影）。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.page)
                .padding(horizontal = MuseSize.PagePadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(MuseSize.Touch)
                    .clip(RoundedCornerShape(MuseSize.PillRadius))
                    .background(c.card)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (text.isEmpty()) {
                        Text(
                            text = hint,
                            color = c.textSecondary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { commit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                MuseIconButton(
                    onClick = { commit() },
                    contentDescription = "添加待办",
                    enabled = text.isNotBlank(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "添加待办",
                        tint = if (text.isNotBlank()) c.accent else c.textSecondary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}
