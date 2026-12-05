package com.inkspire.muse.ui.notes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Ids
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.Texts
import com.inkspire.muse.data.TodoItem
import com.inkspire.muse.data.TodoList
import com.inkspire.muse.llm.AiAssist
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCheckCircle
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette
import kotlinx.coroutines.launch

/**
 * 「提取待办」浮层。
 *
 * 两段式：打开时**同步**用本地规则算一版（瞬时出列表，永不空白），
 * 若 AI 可用再在后台跑 [AiAssist.extractTodosSmart]，回来后整体替换。
 * 用户只在一个列表上勾选，来源标签说明这一版是谁给的；AI 失败就保留本地版并给「再试一次」。
 */

/** 待办列表的一行。[selected] 默认全选，用户取消勾选后不参与提交。 */
internal data class ExtractedRow(
    val title: String,
    val dueAt: Long,
    val priority: Int,
    val selected: Boolean = true,
)

/**
 * 一次打开的会话：本地版在构造时就算好（所以第一帧就有内容），关掉即丢弃。
 * 下次打开重新按当前正文算，不会带着上一篇笔记的结果。
 */
internal class ExtractSession(val noteId: String, val noteTitle: String, val text: String) {
    var rows by mutableStateOf(localRows(text))
        private set
    var source by mutableStateOf(AiAssist.ExtractSource.LOCAL)
        private set
    var message by mutableStateOf("")
        private set
    var aiBusy by mutableStateOf(AiAssist.ready())
        private set
    var submitting by mutableStateOf(false)
        private set
    var targetListId by mutableStateOf(Repo.lists.value.firstOrNull()?.id ?: TodoList.DEFAULT_ID)
        private set

    val selectedCount: Int get() = rows.count { it.selected }
    val isWorking: Boolean get() = aiBusy || submitting

    fun toggle(index: Int) {
        val current = rows
        if (index !in current.indices) return
        rows = current.toMutableList().also { list ->
            list[index] = list[index].copy(selected = !list[index].selected)
        }
    }

    fun selectList(listId: String) {
        targetListId = listId
    }

    /** 「再试一次 AI」：递增版本号让 LaunchedEffect 重跑，失败提示先清掉。 */
    fun retryAi() {
        message = ""
        aiBusy = true
        attempt++
    }

    internal var attempt by mutableStateOf(0)
        private set

    internal fun applyAi(result: AiAssist.ExtractResult) {
        source = result.source
        message = result.message
        // AI 空结果且本地有内容时保留本地版：列表不清空，提示行已经说明为什么
        if (result.items.isNotEmpty() || rows.isEmpty()) {
            // 用户可能已经在本地版上取消过勾选：按标题把勾选状态带过去，
            // 只有 AI 新冒出来的条目才默认全选，否则替换一次就会把取消的条目又写进清单
            val previous = rows.associateBy { it.title.trim() }
            rows = extractRowsOf(result.items).map { row ->
                val kept = previous[row.title.trim()]
                if (kept != null) row.copy(selected = kept.selected) else row
            }
        }
        aiBusy = false
    }

    internal fun markSubmitting(value: Boolean) {
        submitting = value
    }

    internal fun startAiBusy() {
        aiBusy = true
    }

    internal fun stopAiBusy() {
        aiBusy = false
    }
}

/** 本地规则同步跑一版：只在构造会话时调用，几十毫秒内，不会卡住浮层动画。 */
private fun localRows(text: String): List<ExtractedRow> = extractRowsOf(AiAssist.extractTodosLocal(text))

/**
 * 统一把提取结果转成可选行：过滤空标题、按标题去重。
 * AI 偶尔会重复给同一条，[Repo.addTodos] 只跟已有待办查重，不拦批次内重复，所以在这里先收一次。
 */
private fun extractRowsOf(items: List<AiAssist.ExtractedTodo>): List<ExtractedRow> =
    items.asSequence()
        .map { ExtractedRow(it.title, it.dueAt, it.priority) }
        .filter { it.title.isNotBlank() }
        .distinctBy { it.title.trim() }
        .toList()

@Composable
internal fun ExtractSheet(
    session: ExtractSession?,
    visible: Boolean,
    onDismiss: () -> Unit,
    onAdded: (count: Int, listName: String) -> Unit,
) {
    val scope = rememberCoroutineScope()

    // AI 第二阶段：本地版已经渲染过了，这里失败/空都不影响用户已经看到的内容。
    // key 用 session + attempt + visible：重开浮层换 session 会重跑，「再试一次 AI」递增 attempt
    // 也会重跑；关掉浮层则取消在途请求（结果不会再展示）。
    LaunchedEffect(session, session?.attempt, visible) {
        // 关掉浮层就取消在途请求：结果不会再被展示，留着只是白烧一次额度
        if (!visible) return@LaunchedEffect
        val s = session ?: return@LaunchedEffect
        // 空正文没有可提取的东西，别发一次注定空回来的请求
        if (s.text.isBlank()) {
            s.stopAiBusy()
            return@LaunchedEffect
        }
        if (!AiAssist.ready()) {
            // 打开后 AI 被关掉/供应商失效：别让「AI 提炼中」永远转下去
            s.stopAiBusy()
            return@LaunchedEffect
        }
        s.startAiBusy()
        val result = AiAssist.extractTodosSmart(s.noteTitle, s.text)
        s.applyAi(result)
    }

    MuseSheet(visible = visible, onDismiss = onDismiss, title = "提取待办") {
        val s = session ?: return@MuseSheet
        SourceRow(session = s)

        if (s.message.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GrayNote(text = s.message, modifier = Modifier.weight(1f))
                if (!s.aiBusy && AiAssist.ready() && s.source == AiAssist.ExtractSource.LOCAL) {
                    SheetTextAction(text = "再试一次 AI", onClick = { s.retryAi() })
                }
            }
        }

        // 本地版 → AI 版换列表时交叉淡化一下，不硬切；勾选变化不走这里（source 没变）
        AnimatedContent(
            targetState = s.source,
            transitionSpec = {
                fadeIn(tween(MuseMotion.Content, easing = MuseMotion.Standard)) togetherWith
                    fadeOut(tween(150, easing = MuseMotion.Standard))
            },
            label = "extractList",
        ) { _ ->
            ExtractedList(session = s)
        }

        Spacer(Modifier.height(4.dp))
        TargetListRow(session = s)
        Spacer(Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MuseButton(
                text = if (s.selectedCount > 0) "添加 ${s.selectedCount} 条" else "添加 0 条",
                enabled = s.selectedCount > 0 && !s.isWorking,
                onClick = {
                    if (s.isWorking || s.selectedCount == 0) return@MuseButton
                    val listId = s.targetListId.ifBlank {
                        Repo.lists.value.firstOrNull()?.id ?: TodoList.DEFAULT_ID
                    }
                    val listName = Repo.list(listId)?.name ?: "待办"
                    val now = System.currentTimeMillis()
                    val items = s.rows.filter { it.selected }.map { row ->
                        TodoItem(
                            id = Ids.new(),
                            listId = listId,
                            title = row.title,
                            dueAt = row.dueAt,
                            priority = row.priority,
                            createdAt = now,
                            updatedAt = now,
                            sourceNoteId = s.noteId,
                        )
                    }
                    s.markSubmitting(true)
                    scope.launch {
                        val added = Repo.addTodos(items)
                        s.markSubmitting(false)
                        onAdded(added, listName)
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 来源标签 + AI 提炼中的小进度。 */
@Composable
private fun SourceRow(session: ExtractSession) {
    val c = palette()
    val isAi = session.source == AiAssist.ExtractSource.AI
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (isAi) "AI 提取" else "本地规则",
            color = if (isAi) c.onAccentContainer else c.textSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(RoundedCornerShape(MuseSize.PillRadius))
                .background(if (isAi) c.accentContainer else c.hover.copy(alpha = 0.5f))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
        Spacer(Modifier.weight(1f))
        if (session.isWorking) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = c.textSecondary,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (session.aiBusy) "AI 提炼中" else "正在添加",
                color = c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 勾选列表：最多占屏幕 42%（至少 160dp、最多 360dp），超出的部分自己滚。 */
@Composable
private fun ExtractedList(session: ExtractSession) {
    val rows = session.rows
    if (rows.isEmpty()) {
        Text(
            text = "没找到可执行的事",
            color = palette().textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
        )
        return
    }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.42f).dp
        .coerceAtLeast(160.dp)
        .coerceAtMost(360.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState()),
    ) {
        rows.forEachIndexed { index, row ->
            ExtractedRowItem(row = row, onToggle = { session.toggle(index) })
        }
    }
}

@Composable
private fun ExtractedRowItem(row: ExtractedRow, onToggle: () -> Unit) {
    val c = palette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 整行都是热区：行内任意位置点按都走同一个勾选语义（读屏念「复选框，已选中/未选中」）
            .heightIn(min = MuseSize.Row)
            .toggleable(
                value = row.selected,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .padding(start = 8.dp, top = 4.dp, end = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MuseCheckCircle(checked = row.selected, onToggle = onToggle)
        Text(
            text = row.title,
            color = c.textPrimary,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
        )
        if (row.dueAt > 0L) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = Texts.due(row.dueAt),
                color = if (row.dueAt < System.currentTimeMillis()) c.danger else c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(MuseSize.PillRadius))
                    .background(c.hover.copy(alpha = 0.5f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/** 目标清单 chips：默认第一个清单，横向滚动，长清单名不把一行撑爆。 */
@Composable
private fun TargetListRow(session: ExtractSession) {
    val c = palette()
    val lists = Repo.lists.value
    if (lists.isEmpty()) return
    Text(
        text = "添加到",
        color = c.textSecondary,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 2.dp),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        lists.forEach { list ->
            MuseFilterChip(
                text = list.name,
                selected = list.id == session.targetListId,
                onClick = { session.selectList(list.id) },
            )
        }
    }
}

/** 浮层里的小文字动作：48dp 命中，不用小字硬点。 */
@Composable
private fun SheetTextAction(text: String, onClick: () -> Unit) {
    val c = palette()
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .heightIn(min = MuseSize.Touch)
            .clip(RoundedCornerShape(MuseSize.PillRadius))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = c.accent,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
