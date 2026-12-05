package com.inkspire.muse.ui.todos

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Ids
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SubTask
import com.inkspire.muse.data.Texts
import com.inkspire.muse.llm.AiAssist
import com.inkspire.muse.llm.LlmError
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.Screen
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCard
import com.inkspire.muse.ui.components.MuseCheckCircle
import com.inkspire.muse.ui.components.MuseEmptyState
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.components.MuseTopBar
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/** 待办详情：标题、备注、子任务、日期、优先级、清单、来源笔记。改动即时保存。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodoDetailScreen(nav: MuseNavigator, todoId: String) {
    val c = palette()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val todos by Repo.todos.collectAsState()
    val lists by Repo.lists.collectAsState()
    val todo = todos.firstOrNull { it.id == todoId }
    // 自己删的：pop 的退场动画里 todo 已经没了，别闪一下「已经被删了」的空态
    var deleting by remember(todoId) { mutableStateOf(false) }

    if (todo == null) {
        if (deleting) {
            Box(modifier = Modifier.fillMaxSize().background(c.page))
            return
        }
        Column(modifier = Modifier.fillMaxSize().background(c.page)) {
            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                MuseTopBar(title = "待办", onBack = { nav.pop() })
            }
            MuseEmptyState(title = "这条待办已经被删了", description = "返回列表看看吧。")
        }
        return
    }

    var subs by remember(todo.id) { mutableStateOf(todo.subs.toMutableList()) }
    var subInput by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    /** 清单 chip 点开的清单浮层（以前是每点一次循环切到下一个清单）。 */
    var listPickerOpen by remember(todo.id) { mutableStateOf(false) }
    /** 正在播退场动画的子任务 id：动画放完再从数据里删，后面的行才会跟着上移。 */
    var leavingSubs by remember(todo.id) { mutableStateOf(emptySet<String>()) }

    fun save(block: (com.inkspire.muse.data.TodoItem) -> com.inkspire.muse.data.TodoItem) {
        val latest = Repo.todo(todoId) ?: return
        Repo.updateTodo(block(latest))
    }

    fun pickDate() {
        val cal = Calendar.getInstance()
        if (todo.dueAt > 0) cal.timeInMillis = todo.dueAt
        DatePickerDialog(
            ctx,
            { _, y, m, d ->
                val c2 = Calendar.getInstance()
                c2.set(y, m, d, 23, 59, 0)
                c2.set(Calendar.MILLISECOND, 0)
                save { it.copy(dueAt = c2.timeInMillis) }
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    /** 删除后回列表：撤销条由列表底部统一提供（8s 内可还原）。 */
    fun delete(id: String) {
        deleting = true
        Repo.deleteTodo(id)?.let { TodoUndo.offer(it) }
        nav.pop()
    }

    Box(modifier = Modifier.fillMaxSize().background(c.page)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 顶栏实际是 statusBar + 56dp，内容这里必须同步让位，否则首行被顶栏切掉。
                // 顶栏那份 inset 在下面的 TopBar 容器里，两处各管各的，不叠加。
                .statusBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    top = MuseSize.TopBar + 8.dp,
                    start = MuseSize.PagePadding,
                    end = MuseSize.PagePadding,
                    bottom = 40.dp,
                ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MuseCheckCircle(checked = todo.done, onToggle = { Repo.toggleTodo(todo.id) })
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = todo.title,
                    onValueChange = { v -> save { it.copy(title = v) } },
                    textStyle = TextStyle(
                        color = if (todo.done) c.textSecondary else c.textPrimary,
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = if (todo.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    ),
                    cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(10.dp))

            // 日期 / 优先级 / 清单 / 清除日期：单行放不下（长日期 + 长清单名会溢出），改 FlowRow 自动折行
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MuseFilterChip(
                    text = if (todo.dueAt > 0) Texts.due(todo.dueAt) else "日期",
                    selected = todo.dueAt > 0,
                    onClick = { pickDate() },
                )
                MuseFilterChip(
                    text = when (todo.priority) {
                        2 -> "紧急"
                        1 -> "重要"
                        else -> "优先级"
                    },
                    selected = todo.priority > 0,
                    onClick = { save { it.copy(priority = (it.priority + 1) % 3) } },
                )
                MuseFilterChip(
                    text = lists.firstOrNull { it.id == todo.listId }?.name ?: "清单",
                    selected = false,
                    onClick = { listPickerOpen = true },
                    // 长清单名不把这一行撑爆；组件内文字单行 + 省略号
                    modifier = Modifier.widthIn(max = 140.dp),
                )
                if (todo.dueAt > 0) {
                    // 原来是 20dp 的 MuseTag，点击区太小；换成和其他筛选 chip 同规格、48dp 命中的按钮
                    MuseFilterChip(
                        text = "清除日期",
                        selected = false,
                        onClick = { save { it.copy(dueAt = 0L) } },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(text = "备注", color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(MuseSize.GroupRadius))
                    .background(c.card)
                    .padding(16.dp),
            ) {
                BasicTextField(
                    value = todo.note,
                    onValueChange = { v -> save { it.copy(note = v) } },
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                    cursorBrush = SolidColor(c.accent),
                    decorationBox = { inner ->
                        Box {
                            if (todo.note.isEmpty()) {
                                Text(
                                    text = "补充一点背景",
                                    color = c.textSecondary.copy(alpha = 0.6f),
                                    fontSize = 16.sp,
                                    lineHeight = 24.sp,
                                    maxLines = 2,
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                )
            }

            Spacer(Modifier.height(18.dp))
            // 拆解中要多挂一个 16dp 进度圈：按钮只给宽度下限（不再固定 112dp），文案和圈都塞得下
            val breakdownLeading: (@Composable () -> Unit)? = if (busy) {
                { CircularProgressIndicator(modifier = Modifier.size(16.dp), color = c.accent, strokeWidth = 2.dp) }
            } else {
                null
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "子任务",
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                MuseButton(
                    text = if (busy) "拆解中" else "AI 拆解",
                    primary = false,
                    enabled = !busy,
                    // 只给下限：固定 112dp 会卡住「拆解中」的文案（大字号下被省略号吃掉）
                    modifier = Modifier.widthIn(min = 112.dp),
                    leading = breakdownLeading,
                    onClick = {
                        if (!AiAssist.ready()) {
                            hint = AiAssist.statusText()
                            return@MuseButton
                        }
                        busy = true
                        scope.launch {
                            AiAssist.breakdown(todo.title).onSuccess { steps ->
                                val next = subs.toMutableList()
                                steps.forEach { next.add(SubTask(Ids.new(), it)) }
                                subs = next
                                save { it.copy(subs = next.toMutableList()) }
                                hint = if (steps.isEmpty()) "没拆出步骤，可以手动加" else "已拆出 ${steps.size} 步"
                            }.onFailure { e ->
                                hint = (e as? LlmError)?.userMessage ?: "拆解失败"
                            }
                            busy = false
                        }
                    },
                )
            }
            if (hint.isNotBlank()) {
                Text(
                    text = hint,
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            subs.forEach { sub ->
                // 子任务排在普通 Column 里（拿不到 LazyItemScope.animateItemPlacement），
                // 用 SubTaskRowSlot：先收回这一行、再删数据，后面的行才会跟着平滑上移
                SubTaskRowSlot(itemKey = sub.id, leaving = sub.id in leavingSubs) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        MuseCheckCircle(checked = sub.done, onToggle = {
                            val next = subs.map { if (it.id == sub.id) it.copy(done = !it.done) else it }
                            subs = next.toMutableList()
                            save { it.copy(subs = next.toMutableList()) }
                        })
                        Text(
                            text = sub.text,
                            color = if (sub.done) c.textSecondary else c.textPrimary,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textDecoration = if (sub.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                            modifier = Modifier.weight(1f),
                        )
                        MuseIconButton(onClick = {
                            // 先播退场、再删；连点不会叠出两条协程
                            if (sub.id in leavingSubs) return@MuseIconButton
                            leavingSubs = leavingSubs + sub.id
                            scope.launch {
                                // finally：页面在下滑/删除动画期间被关掉时，协程会被取消，
                                // 但数据必须照样删掉，否则「行缩没了、重开又回来」
                                try {
                                    delay(SubTaskExitMs)
                                } finally {
                                    leavingSubs = leavingSubs - sub.id
                                    val next = subs.filterNot { it.id == sub.id }
                                    subs = next.toMutableList()
                                    save { it.copy(subs = next.toMutableList()) }
                                }
                            }
                        }, contentDescription = "删除子任务", size = 40.dp) {
                            Text("×", color = c.textSecondary, fontSize = 22.sp, maxLines = 1)
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = subInput,
                    onValueChange = { subInput = it },
                    singleLine = true,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp),
                    cursorBrush = SolidColor(c.accent),
                    decorationBox = { inner ->
                        Box {
                            if (subInput.isEmpty()) {
                                Text(
                                    text = "加一步",
                                    color = c.textSecondary.copy(alpha = 0.6f),
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = MuseSize.Touch),
                )
                MuseIconButton(onClick = {
                    if (subInput.isNotBlank()) {
                        val next = subs.toMutableList()
                        next.add(SubTask(Ids.new(), subInput.trim()))
                        subs = next
                        subInput = ""
                        save { it.copy(subs = next.toMutableList()) }
                    }
                }, contentDescription = "添加子任务") {
                    Text("+", color = c.accent, fontSize = 22.sp, maxLines = 1)
                }
            }

            if (todo.sourceNoteId.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                val note = Repo.note(todo.sourceNoteId)
                if (note != null) {
                    MuseCard(onClick = { nav.push(Screen.Editor(note.id)) }) {
                        Text(
                            text = "来自笔记",
                            color = c.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = note.displayTitle,
                            color = c.accent,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.page)
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            MuseTopBar(
                title = "待办详情",
                onBack = { nav.pop() },
                trailing = {
                    MuseIconButton(onClick = { delete(todo.id) }, contentDescription = "删除") {
                        Text(
                            text = "删除",
                            color = c.danger,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
            )
        }
    }

    // 点清单 chip 打开清单浮层挑一个，选中就写回去（不再每点一次循环切）
    if (listPickerOpen) {
        TodoListPickerSheet(
            lists = lists,
            todos = todos,
            onPick = { picked ->
                listPickerOpen = false
                save { it.copy(listId = picked) }
            },
            onDismiss = { listPickerOpen = false },
        )
    }
}
