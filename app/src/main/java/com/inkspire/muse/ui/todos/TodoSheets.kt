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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Ids
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SubTask
import com.inkspire.muse.data.Texts
import com.inkspire.muse.data.TodoItem
import com.inkspire.muse.data.TodoList
import com.inkspire.muse.llm.AiAssist
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCheckCircle
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/** 清单选择浮层：首页标题的 ▾ 与「移动清单」共用。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoListPickerSheet(
    lists: List<TodoList>,
    todos: List<TodoItem>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = palette()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = c.page,
        // 不吃主题的 extraLarge(100.dp)：100dp 圆顶会把「清单」标题压进缺口里，固定 24dp 容器圆角
        shape = RoundedCornerShape(topStart = MuseSize.ContainerRadius, topEnd = MuseSize.ContainerRadius),
    ) {
        Text(
            text = "清单",
            color = c.textPrimary,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Medium,
            // 清单名可能很长：标题给两行再省略
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
        )
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(lists, key = { it.id }) { list ->
                val done = todos.count { it.listId == list.id && it.done }
                val total = todos.count { it.listId == list.id }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MuseSize.Row)
                        .clickable { onPick(list.id) }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = list.name,
                        color = c.textPrimary,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        modifier = Modifier.weight(1f),
                        // 长清单名只在这里出现一次：先折行，两行再省略
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$done/$total",
                        color = c.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * 新建 / 编辑待办。todoId = null 为新建。
 * 不设「保存」按钮：标题非空即写，返回键/下滑关闭时若标题为空则丢弃。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TodoSheet(
    todoId: String?,
    listId: String,
    onDismiss: () -> Unit,
) {
    val c = palette()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val existing = remember(todoId) { todoId?.let { Repo.todo(it) } }
    val lists by Repo.lists.collectAsState()
    val todos by Repo.todos.collectAsState()

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var priority by remember { mutableStateOf(existing?.priority ?: 0) }
    var dueAt by remember { mutableStateOf(existing?.dueAt ?: 0L) }
    var targetList by remember { mutableStateOf(existing?.listId ?: listId) }
    var breakdownBusy by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("") }
    var subs by remember { mutableStateOf(existing?.subs?.toMutableList() ?: mutableListOf<SubTask>()) }
    var subInput by remember { mutableStateOf("") }
    /** 清单 chip 点开的清单浮层（以前是循环切清单）。 */
    var listPickerOpen by remember { mutableStateOf(false) }
    /** 正在播退场动画的子任务 id：动画放完再从列表里删，后面的行才会跟着上移。 */
    var leavingSubs by remember { mutableStateOf(emptySet<String>()) }

    fun commit() {
        val t = title.trim()
        if (t.isEmpty()) {
            onDismiss()
            return
        }
        // 退场动画中的子任务已经在 UI 上被删掉：关闭时别把它们又写回仓库
        val persistedSubs = subs.filterNot { it.id in leavingSubs }.toMutableList()
        if (existing == null) {
            val created = Repo.addTodo(targetList, t, dueAt, priority)
            if (note.isNotBlank() || persistedSubs.isNotEmpty()) {
                Repo.updateTodo(created.copy(note = note.trim(), subs = persistedSubs))
            }
        } else {
            Repo.updateTodo(
                existing.copy(
                    title = t,
                    note = note.trim(),
                    priority = priority,
                    dueAt = dueAt,
                    listId = targetList,
                    subs = persistedSubs,
                )
            )
        }
        onDismiss()
    }

    fun pickDate() {
        val cal = Calendar.getInstance()
        if (dueAt > 0) cal.timeInMillis = dueAt
        DatePickerDialog(
            ctx,
            { _, y, m, d ->
                val c2 = Calendar.getInstance()
                c2.set(y, m, d, 23, 59, 0)
                c2.set(Calendar.MILLISECOND, 0)
                dueAt = c2.timeInMillis
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    ModalBottomSheet(
        onDismissRequest = {
            commit()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = c.page,
        // 同清单浮层：显式 24dp 容器圆角，别让主题的 100dp 啃掉首行输入框
        shape = RoundedCornerShape(topStart = MuseSize.ContainerRadius, topEnd = MuseSize.ContainerRadius),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = false,
                    maxLines = 3,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commit() }),
                    decorationBox = { inner ->
                        Box {
                            if (title.isEmpty()) {
                                Text(
                                    text = "要做什么？",
                                    color = c.textSecondary,
                                    fontSize = 16.sp,
                                    lineHeight = 24.sp,
                                    maxLines = 2,
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                )
                Spacer(Modifier.width(8.dp))
                MuseButton(text = "完成", primary = false, onClick = { commit() })
            }

            Spacer(Modifier.height(12.dp))

            // 日期 / 优先级 / 清单 / 清除日期：单行会溢出（长清单名 + 清除日期挤爆），改 FlowRow 折行
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MuseFilterChip(
                    text = if (dueAt > 0) Texts.due(dueAt) else "日期",
                    selected = dueAt > 0,
                    onClick = { pickDate() },
                )
                MuseFilterChip(
                    text = when (priority) {
                        2 -> "紧急"
                        1 -> "重要"
                        else -> "优先级"
                    },
                    selected = priority > 0,
                    onClick = { priority = (priority + 1) % 3 },
                )
                MuseFilterChip(
                    text = lists.firstOrNull { it.id == targetList }?.name ?: "清单",
                    selected = false,
                    onClick = { listPickerOpen = true },
                    // 长清单名不把这一行撑爆；组件内文字单行 + 省略号
                    modifier = Modifier.widthIn(max = 140.dp),
                )
                if (dueAt > 0) {
                    // 原来是 20dp 的 MuseTag（点击区太小），换成和其他筛选 chip 同规格的按钮
                    MuseFilterChip(
                        text = "清除日期",
                        selected = false,
                        onClick = { dueAt = 0L },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            BasicTextField(
                value = note,
                onValueChange = { note = it },
                textStyle = TextStyle(color = c.textSecondary, fontSize = 16.sp, lineHeight = 24.sp),
                cursorBrush = SolidColor(c.accent),
                decorationBox = { inner ->
                    Box {
                        if (note.isEmpty()) {
                            Text(
                                text = "备注（可选）",
                                color = c.textSecondary.copy(alpha = 0.7f),
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                maxLines = 2,
                            )
                        }
                        inner()
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = MuseSize.Touch),
            )

            // 组外不画分隔线：靠 16dp 留白分节（原来这里是一条 0.7dp 的灰线）
            Spacer(Modifier.height(16.dp))

            // 子任务
            // 拆解中要多挂一个 16dp 进度圈：按钮只给宽度下限（不再固定 112dp），文案和圈都塞得下
            val breakdownLeading: (@Composable () -> Unit)? = if (breakdownBusy) {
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
                    text = if (breakdownBusy) "拆解中" else "AI 拆解",
                    primary = false,
                    enabled = !breakdownBusy && AiAssist.ready(),
                    // 只给下限：固定 112dp 在 320dp + 大字号下会把「拆解中」挤成省略号
                    modifier = Modifier.widthIn(min = 112.dp),
                    leading = breakdownLeading,
                    onClick = {
                        if (!AiAssist.ready()) {
                            hint = AiAssist.statusText()
                            return@MuseButton
                        }
                        breakdownBusy = true
                        scope.launch {
                            val r = AiAssist.breakdown(title.ifBlank { note })
                            breakdownBusy = false
                            r.onSuccess { steps ->
                                subs = (subs + steps.map { SubTask(Ids.new(), it) }).toMutableList()
                                hint = if (steps.isEmpty()) "没拆出步骤，可以直接手写" else "已拆出 ${steps.size} 步"
                            }.onFailure { e ->
                                hint = (e as? com.inkspire.muse.llm.LlmError)?.userMessage ?: "拆解失败，可以手写"
                            }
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
                            subs = subs.map { if (it.id == sub.id) it.copy(done = !it.done) else it }.toMutableList()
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
                                try {
                                    delay(SubTaskExitMs)
                                } finally {
                                    leavingSubs = leavingSubs - sub.id
                                    subs = subs.filterNot { it.id == sub.id }.toMutableList()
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
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (subInput.isNotBlank()) {
                            subs = (subs + SubTask(Ids.new(), subInput.trim())).toMutableList()
                            subInput = ""
                        }
                    }),
                    decorationBox = { inner ->
                        Box {
                            if (subInput.isEmpty()) {
                                Text(
                                    text = "加一步",
                                    color = c.textSecondary.copy(alpha = 0.7f),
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
                        subs = (subs + SubTask(Ids.new(), subInput.trim())).toMutableList()
                        subInput = ""
                    }
                }, contentDescription = "添加子任务") {
                    Text("+", color = c.accent, fontSize = 22.sp, maxLines = 1)
                }
            }

            if (existing != null) {
                Spacer(Modifier.height(16.dp))
                // 危险项走「操作行」形态：56 高、16sp、danger 色。
                // MuseButton 没有 danger 变体（主/次按钮只有 accent），红字按钮只能用行来表达。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable {
                            // 删完直接关浮层，撤销条由列表底部（TodoContent）统一提供
                            Repo.deleteTodo(existing.id)?.let { TodoUndo.offer(it) }
                            onDismiss()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "删除这条待办",
                        color = c.danger,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    // 点清单 chip 打开清单浮层挑一个，选中就写回 targetList（不再每点一次循环切）
    if (listPickerOpen) {
        TodoListPickerSheet(
            lists = lists,
            todos = todos,
            onPick = { picked ->
                targetList = picked
                listPickerOpen = false
            },
            onDismiss = { listPickerOpen = false },
        )
    }
}
