package com.inkspire.muse.ui.ai

import androidx.compose.animation.AnimatedContent
import com.inkspire.muse.ui.theme.musePressScale
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.ProviderStore
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.llm.AiAssist
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.Screen
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.components.MuseTopBar
import com.inkspire.muse.ui.components.SparkIcon
import com.inkspire.muse.ui.notes.MuseSheet
import com.inkspire.muse.ui.notes.SheetActionRow
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class ChatTurn(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    /** 末尾单行错误：正文保持正常色，只有这一行是红的。 */
    val errorLine: String? = null,
    /** 失败可重试（整条失败或回答断在中途）。 */
    val retryable: Boolean = false,
)

/**
 * 会话存在进程级对象里：退出聊天页再回来，历史还在（流式请求会随页面取消）。
 */
private object ChatSession {
    val turns = mutableStateListOf<ChatTurn>()
    private var seq = 0L

    fun nextId(): Long = ++seq

    fun add(turn: ChatTurn) {
        turns.add(turn)
    }

    fun update(id: Long, block: (ChatTurn) -> ChatTurn) {
        val i = turns.indexOfLast { it.id == id }
        if (i >= 0) turns[i] = block(turns[i])
    }
}

/**
 * AI 问答：流式回答（AiAssist 发全文快照，直接覆盖）。
 * 错误是单独的事件，不会伪装成模型回答；失败给「重试」。
 */
@Composable
fun AiChatScreen(nav: MuseNavigator, noteId: String? = null) {
    val c = palette()
    val notes by Repo.notes.collectAsState()
    // 订阅一下，供应商/设置变化时重组（ready 直接算，vault 已有内存缓存）
    ProviderStore.providers.collectAsState()
    SettingsStore.settings.collectAsState()

    var contextId by remember(noteId) { mutableStateOf(noteId.orEmpty()) }
    val contextNote = remember(contextId, notes) {
        notes.firstOrNull { it.id == contextId && it.trashedAt == 0L && !it.archived }
    }
    val ready = AiAssist.ready()
    val statusText = AiAssist.statusText()

    val turns = ChatSession.turns
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    // 清空这类低频动作收进「⋯」，避免和「关联」挤在同一行
    var menuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun send(raw: String, replaceErrorId: Long? = null) {
        val q = raw.trim()
        if (q.isEmpty() || busy || !ready) return
        if (replaceErrorId != null) turns.removeAll { it.id == replaceErrorId }
        val answerId = ChatSession.nextId()
        ChatSession.add(ChatTurn(ChatSession.nextId(), true, q))
        ChatSession.add(ChatTurn(answerId, false, ""))
        input = ""
        busy = true
        job = scope.launch {
            try {
                AiAssist.askEvents(q, contextNote?.displayTitle.orEmpty(), contextNote?.content.orEmpty())
                    .collect { event ->
                        when (event) {
                            is AiAssist.AskEvent.Snapshot ->
                                ChatSession.update(answerId) { it.copy(text = event.text) }
                            is AiAssist.AskEvent.Error ->
                                ChatSession.update(answerId) {
                                    // 已经流出了内容就别整段覆盖成错误（长回答断在中途时最伤），
                                    // 错误只挂在末尾单独一行：正文仍是正常色，不会整段变红。
                                    it.copy(errorLine = event.message, retryable = true)
                                }
                        }
                    }
            } catch (e: CancellationException) {
                ChatSession.update(answerId) {
                    if (it.text.isBlank()) it.copy(text = "（已中断）") else it
                }
                throw e
            } catch (t: Throwable) {
                ChatSession.update(answerId) {
                    it.copy(errorLine = "请求失败，可以重试", retryable = true)
                }
            } finally {
                // 停止后再发新问题时旧请求还会走收尾：只有自己仍是当前 job 才复位 busy
                if (job === coroutineContext[Job] || job == null) busy = false
            }
        }
    }

    /**
     * 停止生成：取消请求但保留已经流式显示的内容，末尾标一句「已停止」。
     * 不清历史、不改上下文，用户可以接着问或复制已生成的部分。
     */
    fun stopGeneration() {
        if (!busy) return
        val running = job ?: return
        running.cancel()
        job = null
        busy = false
        val answerId = turns.lastOrNull()?.id ?: -1L
        ChatSession.update(answerId) { turn ->
            val body = turn.text.trimEnd()
            turn.copy(
                text = if (body.isBlank()) "（已停止）" else body + "\n\n（已停止）",
                errorLine = null,
                retryable = false,
            )
        }
    }

    // 新消息追加时贴底；流式增量不拽屏，用户上滑读旧内容时不打扰。
    // 旧实现拿「新 turns.lastIndex」比「旧可见项」，追加后条件永远不成立，发送后看不到自己的问题。
    LaunchedEffect(turns.size) {
        if (turns.isNotEmpty()) runCatching { listState.animateScrollToItem(turns.lastIndex) }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.page)) {
        Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
        MuseTopBar(
            title = "AI 问答",
            subtitle = contextNote?.displayTitle ?: "不关联笔记",
            onBack = { nav.pop() },
            trailing = {
                // 顶栏只留「关联」和低频的「⋯」：清空收进浮层，两个入口之间至少 8dp
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MuseIconButton(onClick = { picking = true }, contentDescription = "选择参考笔记") {
                        Text(text = "关联", color = c.accent, fontSize = 14.sp, maxLines = 1)
                    }
                    if (turns.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        MuseIconButton(onClick = { menuOpen = true }, contentDescription = "更多操作") {
                            Text(text = "⋯", color = c.textPrimary, fontSize = 22.sp, maxLines = 1)
                        }
                    }
                }
            },
        )

        if (!ready) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.accentContainer)
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = statusText,
                    color = c.onAccentContainer,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                MuseButton(text = "去配置", primary = true, onClick = { nav.push(Screen.Providers) })
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (turns.isEmpty()) {
                item {
                    EmptyChat(hasNote = contextNote != null, enabled = ready) { text ->
                        if (ready) send(text) else input = text
                    }
                }
            }
            items(turns, key = { it.id }) { turn ->
                if (turn.fromUser) {
                    UserBubble(turn.text)
                } else {
                    AiBubble(
                        turn = turn,
                        streaming = busy && turn.id == turns.lastOrNull()?.id,
                        canRetry = turn.retryable && !busy && ready,
                        onRetry = {
                            val index = turns.indexOfFirst { it.id == turn.id }
                            val question = if (index > 0) turns[index - 1].text else ""
                            if (question.isNotBlank()) send(question, replaceErrorId = turn.id)
                        },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.page)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(MuseSize.PillRadius))
                    .background(c.card)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (input.isEmpty()) {
                    Text(
                        text = when {
                            busy -> "生成中，可以先想下一个问题"
                            ready -> "问点什么…"
                            else -> "先配置一个模型"
                        },
                        color = c.textSecondary.copy(alpha = 0.6f),
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = { if (it.length <= 2000) input = it },
                    // 生成中禁用输入：避免边生成边改上下文，也避免误触发送
                    enabled = !busy,
                    maxLines = 4,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send(input) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            val canSend = input.isNotBlank() && !busy && ready
            val sendInteraction = remember { MutableInteractionSource() }
            val sendBg by animateColorAsState(
                if (busy || canSend) c.accent else c.searchField,
                tween(180, easing = com.inkspire.muse.ui.theme.MuseMotion.Standard),
                label = "sendBg",
            )
            // 发送 / 停止共用一个按钮：用 AnimatedContent 做 ↑ ↔ ■ 的渐变 morph，
            // 比硬切图标更容易看出「现在点它是停止」。
            Box(
                modifier = Modifier
                    .size(MuseSize.Touch)
                    .musePressScale(sendInteraction)
                    .clip(CircleShape)
                    .background(sendBg)
                    .clickable(
                        enabled = busy || canSend,
                        interactionSource = sendInteraction,
                        indication = LocalIndication.current,
                    ) {
                        if (busy) stopGeneration() else send(input)
                    }
                    .semantics { this.contentDescription = if (busy) "停止生成" else "发送" },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = busy,
                    transitionSpec = {
                        (fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.7f)) togetherWith
                            (fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.7f))
                    },
                    contentAlignment = Alignment.Center,
                    label = "sendStop",
                ) { stopping ->
                    if (stopping) {
                        Text(text = "■", color = c.onAccent, fontSize = 14.sp, maxLines = 1)
                    } else {
                        Text(
                            text = "↑",
                            color = if (canSend) c.onAccent else c.textSecondary,
                            fontSize = 22.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    run {
        // 浮层没开时也要组合这个块；候选列表按 notes 记忆，避免流式回答每帧全量排序
        val candidates = remember(notes) {
            notes.filter { it.trashedAt == 0L && !it.archived }
                .sortedByDescending { it.updatedAt }
        }
        MuseSheet(
            visible = picking,
            onDismiss = { picking = false },
            title = "参考哪篇笔记",
            subtitle = "选中的笔记作为回答上下文；很长的笔记只带前后约 600 字",
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                SheetActionRow(
                    text = "不关联笔记",
                    selected = contextNote == null,
                    onClick = {
                        contextId = ""
                        picking = false
                    },
                )
                candidates.take(40).forEach { note ->
                    SheetActionRow(
                        text = note.displayTitle,
                        selected = note.id == contextId,
                        onClick = {
                            contextId = note.id
                            picking = false
                        },
                    )
                }
            }
        }
    }

    run {
        // 低频动作收在「⋯」里：入口远离「关联」，不会误点清空
        MuseSheet(visible = menuOpen, onDismiss = { menuOpen = false }, title = "对话操作") {
            SheetActionRow(text = "清空对话", danger = true) {
                menuOpen = false
                confirmClear = true
            }
        }
    }

    if (confirmClear) {
        AiConfirmDialog(
            title = "清空这段对话？",
            message = "历史会从本机内存里清掉，不能撤销；正在生成的回答也会一起停掉。",
            confirmText = "清空",
            onConfirm = {
                job?.cancel()
                job = null
                busy = false
                turns.clear()
                confirmClear = false
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun EmptyChat(hasNote: Boolean, enabled: Boolean, onPick: (String) -> Unit) {
    val c = palette()
    val tips = if (hasNote) {
        listOf("总结这篇笔记", "列出能执行的待办", "把这段写得更清楚")
    } else {
        listOf("帮我列一个今日清单", "解释一下番茄工作法", "写一段周报开头")
    }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 36.dp)) {
        SparkIcon(tint = c.accent, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (hasNote) "关于这篇笔记，你想知道什么？" else "有什么可以帮你？",
            color = c.textPrimary,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (enabled) {
                "回答由你配置的模型生成，可能有错，重要结论自己核一遍。"
            } else {
                "还没有可用的模型，配置好之后就能直接问。"
            },
            color = c.textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(16.dp))
        tips.forEach { tip ->
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                MuseFilterChip(text = tip, selected = false, onClick = { onPick(tip) })
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    val c = palette()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(MuseSize.ContainerRadius))
                .background(c.accent)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = text,
                color = c.onAccent,
                fontSize = 16.sp,
                lineHeight = 24.sp,
            )
        }
    }
}

@Composable
private fun AiBubble(
    turn: ChatTurn,
    streaming: Boolean,
    canRetry: Boolean,
    onRetry: () -> Unit,
) {
    val c = palette()
    val clipboard = LocalClipboardManager.current
    val body = turn.text
    // 只有「整条没有正文、只剩错误」时才让图标变红；长回答中途断掉只红末尾一行
    val iconTint = if (body.isBlank() && turn.errorLine != null) c.danger else c.accent
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        SparkIcon(tint = iconTint, modifier = Modifier.padding(top = 14.dp).size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                // 回答是这一屏的主角：24dp 容器卡，靠明度差和用户蓝气泡区分，不靠边框/阴影
                .clip(RoundedCornerShape(MuseSize.ContainerRadius))
                .background(c.card)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (body.isNotBlank()) {
                Text(text = body, color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp)
            } else if (streaming) {
                Text(text = "正在思考…", color = c.textSecondary, fontSize = 16.sp, lineHeight = 24.sp)
            } else if (turn.errorLine == null) {
                Text(text = "没有返回内容，可以再问一次", color = c.textSecondary, fontSize = 16.sp, lineHeight = 24.sp)
            }
            if (turn.errorLine != null) {
                // 错误单独一行放在回答末尾：正文保持正常色，绝不整段染红
                AiStatusLine(
                    text = turn.errorLine,
                    tint = c.danger,
                    fontSize = 12,
                    modifier = Modifier.padding(top = if (body.isBlank()) 0.dp else 4.dp),
                )
            }
            if (turn.errorLine != null && canRetry) {
                AiTextAction(text = "重试", onClick = onRetry, color = c.accent, fontSize = 14)
            } else if (body.isNotBlank() && !streaming) {
                AiTextAction(
                    text = "复制",
                    onClick = { clipboard.setText(AnnotatedString(body)) },
                    color = c.textSecondary,
                    fontSize = 14,
                )
            }
        }
    }
}
