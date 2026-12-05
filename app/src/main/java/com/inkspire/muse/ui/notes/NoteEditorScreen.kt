package com.inkspire.muse.ui.notes

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Repo
import com.inkspire.muse.llm.AiAssist
import com.inkspire.muse.llm.LlmError
import com.inkspire.muse.llm.SuggestionGate
import com.inkspire.muse.llm.SuggestionHistory
import com.inkspire.muse.llm.EditorSnapshot
import com.inkspire.muse.llm.prompts.PromptBudget
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.Screen
import com.inkspire.muse.ui.ai.AiStatusLine
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCard
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.components.MuseTag
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 需要展示的 AI 结果（统一走底部 sheet 预览，用户确认后才写回）。 */
private data class AiPreview(
    val title: String,
    val body: String,
    val applyLabel: String,
    val onApply: () -> Unit,
)

/**
 * 笔记编辑器：标题 + 正文，停输自动保存；右侧 AI 菜单给出可采纳的改写 / 续写 / 总结 / 提取待办。
 * AI 失败只在本区域显示一行灰字，不弹窗、不改正文。
 */
@Composable
fun NoteEditorScreen(nav: MuseNavigator, noteId: String) {
    val c = palette()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val initial = remember(noteId) { Repo.note(noteId) }

    if (initial == null) {
        Column(modifier = Modifier.fillMaxSize().background(c.page)) {
            Spacer(Modifier.height(56.dp))
            com.inkspire.muse.ui.components.MuseEmptyState(
                title = "这条笔记已经不在了",
                description = "可能刚被删除，回列表看看。",
                action = {
                    MuseButton(text = "返回", primary = false, onClick = { nav.pop() })
                },
            )
        }
        return
    }

    var title by remember(noteId) { mutableStateOf(initial.title) }
    var body by remember(noteId) { mutableStateOf(initial.content) }
    var menuOpen by remember { mutableStateOf(false) }
    // 菜单里接着要开另一张浮层时先瞬间收起菜单，避免两张 ModalBottomSheet 的遮罩叠在一起
    var menuSnapClose by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<AiPreview?>(null) }
    var aiBusy by remember { mutableStateOf(false) }
    var aiHint by remember { mutableStateOf("") }
    var suggestion by remember { mutableStateOf<String?>(null) }
    var suggestionKind by remember { mutableStateOf("detail") }
    val history = remember(noteId) { SuggestionHistory() }
    var focused by remember { mutableStateOf(false) }
    // aiHint 的计时器版本号：每次新提示都 +1，让 5 秒自动清除重新计时
    var hintSeq by remember { mutableStateOf(0) }
    // 关联笔记：浮层开关 + 一次提取待办会话（本地版在构造时就算好，浮层第一帧就有内容）
    var relatedSheetOpen by remember { mutableStateOf(false) }
    var insertSheetOpen by remember { mutableStateOf(false) }
    var tagSheetOpen by remember { mutableStateOf(false) }
    var extractSession by remember { mutableStateOf<ExtractSession?>(null) }
    var extractOpen by remember { mutableStateOf(false) }
    // 笔记库整体变化（新建/改名）要立刻反映到出链匹配上，不能只看进入时的快照
    val allNotes by Repo.notes.collectAsState()
    // 菜单文案「标签（N）」用实时标签数：TagSheet 里改完，initial 快照不会跟着变
    val liveTagCount = (allNotes.firstOrNull { it.id == noteId }?.tags ?: initial.tags).size
    // 出链只跟正文有关、反链只跟标题有关：两边各自缓存一份全库索引，
    // 打字时只做 O(1) 查表，不会每敲一个字就把全部笔记正文重新解析一遍（500+ 笔记会卡）
    val linkIndex = remember(allNotes) { linkedTitleIndex(allNotes) }
    val backlinkMap = remember(allNotes) { backlinkIndex(allNotes) }
    val outgoingLinks = remember(body, linkIndex) {
        outgoingTitles(body).map { linkedTitle -> linkedTitle to linkIndex[normalizeLinkTitle(linkedTitle)] }
    }
    val selfKey = normalizeLinkTitle(title)
    val backlinksNow = remember(noteId, selfKey, backlinkMap) {
        backlinkMap[selfKey].orEmpty().filter { it.id != noteId }
    }
    val relatedNow = remember(outgoingLinks, backlinksNow) {
        Related(outgoing = outgoingLinks, backlinks = backlinksNow)
    }
    // 关联区收起时要先把上一帧的内容留在组合里播退场，否则内容先变空、收缩动画看不见
    var lastRelated by remember { mutableStateOf(relatedNow) }
    SideEffect { if (!relatedNow.isEmpty) lastRelated = relatedNow }
    // 「插入关联」的选择器列表：排序也一起缓存，否则编辑器每敲一键都要过滤+排序全库
    val pickableNotes = remember(allNotes, noteId) {
        allNotes.filter { it.id != noteId }.sortedByDescending { it.updatedAt }
    }
    val editorScroll = rememberScrollState()
    var scrollTick by remember { mutableStateOf(0) }

    /** 统一出口：写一条底部提示。新操作会顶掉旧提示，并在 5 秒后自动消失。 */
    fun showHint(text: String) {
        // 新提示优先：清掉旧建议，避免底部同时排两条、hint 被建议条永久挡住
        suggestion = null
        aiHint = text
        hintSeq++
    }

    /**
     * 新一次 AI 操作前调用：清掉旧提示；如果上一次请求还没结束就直接拦下，
     * 保证同一个菜单里不会并发发第二个请求（浮层收起动画期间连点也拦得住）。
     */
    fun beginAi(): Boolean {
        if (aiBusy) {
            menuOpen = false
            showHint("上一个 AI 请求还没结束，稍等")
            return false
        }
        aiHint = ""
        return true
    }

    // aiHint 5 秒自动清；hintSeq 变化会取消旧计时、重新计时
    LaunchedEffect(hintSeq) {
        if (aiHint.isBlank()) return@LaunchedEffect
        delay(5_000)
        aiHint = ""
    }

    // 导出这一篇：系统文件选择器（SAF）+ IO 线程写 UTF-8，不申请存储权限。
    // 取的是 Repo 里的快照（点导出前已 save()），不直接读编辑器里的 String。
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val error = withContext(Dispatchers.IO) {
                    runCatching {
                        val note = Repo.note(noteId) ?: error("笔记已不存在")
                        val text = NoteExport.one(note, Repo.folder(note.folderId)?.name)
                        val out = ctx.contentResolver.openOutputStream(uri) ?: error("无法打开目标文件")
                        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    }.exceptionOrNull()
                }
                showHint(if (error == null) "已导出" else "导出失败：${NoteExport.errorText(error)}")
            }
        }
    }

    fun save() {
        val latest = Repo.note(noteId) ?: return
        // 打开看一眼就写库会把 updatedAt 刷成现在：列表重排、笔记被踢出每日回顾池。
        // 内容没变（首帧自动保存、进 AI/返回时的补存）直接跳过。
        if (latest.title == title && latest.content == body) return
        Repo.patchNote(noteId) {
            it.title = title
            it.content = body
        }
    }

    /** 跳到关联笔记前先落一次盘：转场期间 debounce 还没跑，别让目标页看到半截内容。 */
    fun openLinkedNote(id: String) {
        save()
        nav.push(Screen.Editor(id))
    }

    /**
     * 出链指到一篇不存在的笔记：按标题建一条再进去（标题就是用户写在 [[ ]] 里的原文）。
     * 建之前按最新笔记库再查一遍（含归档、只排回收站）：chip 可能还是上一帧的旧状态，
     * 同名笔记已经存在就直接打开，避免手一快建出重复笔记。
     */
    fun createLinkedNote(linkedTitle: String) {
        val clean = linkedTitle.trim()
        if (clean.isEmpty()) return
        save()
        val existing = linkedTitleIndex(Repo.notes.value)[normalizeLinkTitle(clean)]
        if (existing != null) {
            nav.push(Screen.Editor(existing.id))
            return
        }
        val created = Repo.createNote(title = clean)
        nav.push(Screen.Editor(created.id))
    }

    /** ⋯菜单「插入关联」：只往正文 String 末尾追加，不为此引入 TextFieldValue。 */
    fun insertLink(linkedTitle: String) {
        val clean = linkedTitle.trim().ifEmpty { UNTITLED_LINK }
        // 解析规则限制 1..60 字、不允许换行：超限就明确拒绝，别插一条永远匹配不上的链
        if (clean.codePointCount(0, clean.length) > MAX_LINK_TITLE) {
            showHint("标题超过 $MAX_LINK_TITLE 字，不能作为双链")
            return
        }
        if (clean.indexOf('\n') >= 0 || clean.indexOf('\r') >= 0) {
            showHint("标题里有换行，不能作为双链")
            return
        }
        val link = "[[$clean]]"
        body = if (body.isBlank()) link else body.trimEnd() + "\n" + link
        insertSheetOpen = false
        showHint("已插入关联")
        // 新的一行在正文末尾，可能落在视口外：不滚过去等于没反馈
        scrollTick++
    }

    // 插入关联后滚到底；等这一帧重排完成，ScrollState.maxValue 才是插入后的高度
    LaunchedEffect(scrollTick) {
        if (scrollTick == 0) return@LaunchedEffect
        withFrameNanos { }
        editorScroll.animateScrollTo(editorScroll.maxValue)
    }

    fun currentParagraph(): String {
        if (body.isBlank()) return ""
        val parts = body.split("\n\n", "\n")
        return parts.lastOrNull { it.isNotBlank() } ?: ""
    }

    /** 采纳建议：写回正文，并按当前段落记一笔，同一段之后不再重复推荐。 */
    fun adoptSuggestion(text: String) {
        body = (body.trimEnd() + " " + text).trim()
        history.adopt(SuggestionGate.hashOf(currentParagraph()).toString(), System.currentTimeMillis())
        suggestion = null
    }

    /** 忽略建议：只记历史，本轮不再打扰；不清正文。 */
    fun dismissSuggestion() {
        history.dismiss(SuggestionGate.hashOf(currentParagraph()).toString(), System.currentTimeMillis())
        suggestion = null
    }

    // 自动保存：停输 500ms
    LaunchedEffect(title, body) {
        delay(500)
        save()
    }

    // 离开页面（进 AI 问答 / 归档 / 返回）时补存一次，避免 debounce 窗口内丢字
    val latestSave = androidx.compose.runtime.rememberUpdatedState<() -> Unit> { save() }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { latestSave.value() }
    }

    BackHandler {
        save()
        nav.pop()
    }

    // 实时建议：停输后过一次闸门，再请求；AI 正忙时不发第二个请求
    LaunchedEffect(body, focused, aiBusy) {
        if (!focused || aiBusy) return@LaunchedEffect
        val para = currentParagraph()
        delay(com.inkspire.muse.data.SettingsStore.settings.value.suggestDelayMs.toLong())
        val snap = EditorSnapshot(
            paragraph = para,
            hasSelection = false,
            composing = false,
            charCount = body.count { !it.isWhitespace() },
            focused = true,
        )
        val gate = SuggestionGate.decide(
            snap = snap,
            now = System.currentTimeMillis(),
            hist = history,
            enabled = com.inkspire.muse.data.SettingsStore.settings.value.autoSuggest,
        )
        if (!gate.allow) return@LaunchedEffect
        if (!AiAssist.ready()) return@LaunchedEffect
        SuggestionGate.markRequested(history, para, System.currentTimeMillis())
        AiAssist.suggest(title, para, body.takeLast(400)).onSuccess { list ->
            val first = list.firstOrNull() ?: return@onSuccess
            suggestion = first.text
            suggestionKind = first.kind
            // 建议优先于 hint：建议一出现就把旧提示清掉，避免两条挤在底部
            aiHint = ""
        }
    }

    // 底部单列（建议或 hint）是否显示；显示时正文底部多留一块，浮层不会盖住最后一行
    val bottomVisible = suggestion != null || aiHint.isNotBlank()
    val contentBottom by animateDpAsState(
        targetValue = if (bottomVisible) 176.dp else 120.dp,
        animationSpec = tween(MuseMotion.Page),
        label = "editorBottomPadding",
    )

    Box(modifier = Modifier.fillMaxSize().background(c.page)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 浮层顶栏自带状态栏内边距，正文漏算会钻到顶栏下面：这里补上状态栏
                .statusBarsPadding()
                .imePadding()
                .verticalScroll(editorScroll)
                .padding(
                    top = MuseSize.TopBar + 8.dp,
                    start = MuseSize.PagePadding,
                    end = MuseSize.PagePadding,
                    bottom = contentBottom,
                ),
        ) {
            BasicTextField(
                value = title,
                onValueChange = { title = it },
                // 标题输入 22/28/500（与顶栏标题同一字阶）
                textStyle = TextStyle(
                    color = c.textPrimary,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(c.accent),
                decorationBox = { inner ->
                    Box {
                        if (title.isEmpty()) {
                            Text(
                                text = "标题",
                                color = c.textSecondary.copy(alpha = 0.6f),
                                fontSize = 22.sp,
                                lineHeight = 28.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            BasicTextField(
                value = body,
                onValueChange = { body = it },
                // 正文 16/24：段落间距靠空行（8–12 的视觉呼吸），不再用 15sp 的密集排版
                textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                cursorBrush = SolidColor(c.accent),
                decorationBox = { inner ->
                    Box {
                        if (body.isEmpty()) {
                            Text(
                                text = "开始写…",
                                color = c.textSecondary.copy(alpha = 0.6f),
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                maxLines = 2,
                            )
                        }
                        inner()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 320.dp)
                    .focusRequester(remember { FocusRequester() })
                    .onFocusChanged { focused = it.isFocused },
            )
            // 出链 chips + 被引用入口；没有关联时整块收起来（展开/收起 240ms，不硬切）
            AnimatedVisibility(
                visible = !relatedNow.isEmpty,
                enter = expandVertically(tween(MuseMotion.Content, easing = MuseMotion.Standard)) +
                    fadeIn(tween(MuseMotion.Content, easing = MuseMotion.Standard)),
                exit = shrinkVertically(tween(MuseMotion.Content, easing = MuseMotion.Standard)) +
                    fadeOut(tween(160, easing = MuseMotion.Standard)),
            ) {
                Column {
                    RelatedSection(
                        // 收起途中 relatedNow 已经空了，用最后一次非空内容播完退场
                        related = if (relatedNow.isEmpty) lastRelated else relatedNow,
                        onOpenNote = { note -> openLinkedNote(note.id) },
                        onCreateNote = { linkedTitle -> createLinkedNote(linkedTitle) },
                        onOpenSheet = { relatedSheetOpen = true },
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        // 顶栏（浮层，滚动不吃字）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.page)
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(MuseSize.TopBar).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MuseIconButton(onClick = {
                    save()
                    nav.pop()
                }, contentDescription = "返回") {
                    androidx.compose.material3.Icon(
                        Icons.Filled.ArrowBack,
                        contentDescription = null,
                        tint = c.textPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (initial.favorite) {
                    MuseTag("收藏")
                    Spacer(Modifier.width(8.dp))
                }
                // 只留一个「⋯」入口：AI 操作、归档、删除、问 AI 全在同一个菜单里。
                // 忙时按钮禁用并换成 16dp 进度，避免「AI 与 ⋯ 撞脸」和重复入口。
                MuseIconButton(
                    onClick = {
                        menuSnapClose = false
                        menuOpen = true
                    },
                    contentDescription = if (aiBusy) "AI 正在处理" else "更多操作",
                    enabled = !aiBusy,
                ) {
                    if (aiBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = c.textSecondary,
                        )
                    } else {
                        Text("⋯", color = c.textPrimary, fontSize = 22.sp, maxLines = 1)
                    }
                }
            }
        }

        // 底部单列：建议优先，没有建议才显示 hint；两者共用一条 fade + slide 进出动画。
        // 退出时子内容已经变空，用最后一次显示过的那条兜底，避免「先缩没再滑走」或闪回旧内容。
        var lastSuggestion by remember { mutableStateOf("") }
        var lastHint by remember { mutableStateOf("") }
        var lastWasSuggestion by remember { mutableStateOf(false) }
        SideEffect {
            val s = suggestion
            if (s != null) {
                lastSuggestion = s
                lastWasSuggestion = true
            }
            if (aiHint.isNotBlank()) {
                lastHint = aiHint
                lastWasSuggestion = false
            }
        }
        AnimatedVisibility(
            visible = bottomVisible,
            enter = fadeIn(tween(MuseMotion.Page, easing = MuseMotion.Standard)) +
                slideInVertically(tween(MuseMotion.Page, easing = MuseMotion.Standard)) { it / 2 },
            exit = fadeOut(tween(MuseMotion.Page, easing = MuseMotion.Standard)) +
                slideOutVertically(tween(MuseMotion.Page, easing = MuseMotion.Standard)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = MuseSize.PagePadding, vertical = 10.dp),
        ) {
            val item: Pair<String, String>? = when {
                suggestion != null -> "s" to suggestion!!
                aiHint.isNotBlank() -> "h" to aiHint
                lastWasSuggestion && lastSuggestion.isNotBlank() -> "s" to lastSuggestion
                lastHint.isNotBlank() -> "h" to lastHint
                else -> null
            }
            // 建议 ↔ 提示在同一层里换内容时也走交叉淡化，别硬切
            Crossfade(
                targetState = item,
                animationSpec = tween(160, easing = MuseMotion.Standard),
                label = "bottomContent",
            ) { current ->
                when (current?.first) {
                    "s" -> SuggestionBar(
                        text = current.second,
                        onAdopt = { if (bottomVisible) adoptSuggestion(current.second) },
                        onDismiss = { if (bottomVisible) dismissSuggestion() },
                        interactive = bottomVisible,
                    )
                    else -> AiStatusLine(
                        text = current?.second.orEmpty(),
                        background = c.card,
                        tint = c.textSecondary,
                    )
                }
            }
        }
    }

    MuseSheet(
        visible = menuOpen,
        onDismiss = { menuOpen = false },
        title = "笔记操作",
        // 菜单里点完会立刻打开另一张浮层：这里直接收，别让两张浮层的遮罩叠在一起闪一下
        snapClose = menuSnapClose,
        // 纯 SheetActionRow 列表（没有内部滚动）：大字号/小屏时交给浮层容器滚，避免最后一行被裁掉
        scrollable = true,
    ) {
            // 长文止血：正文超过优化预算时只改最后一段，绝不把整篇覆盖成「只见过 600 字」的结果。
            // 输出上限 1600 token：全文改写按 1500 字封顶，超过就只优化最后一段，
            // 否则输出被截断会变成半截 JSON，既不写回也浪费一次请求。
            val wholeNote = body.length <= 1500
            SheetActionRow(text = if (wholeNote) "一键优化全文" else "优化最后一段") {
                if (!beginAi()) return@SheetActionRow
                menuOpen = false
                if (!AiAssist.ready()) {
                    showHint(AiAssist.statusText())
                    return@SheetActionRow
                }
                val originalLength = body.length
                val para = if (wholeNote) body else currentParagraph()
                if (para.isBlank()) {
                    showHint("先写点内容再优化")
                    return@SheetActionRow
                }
                // 最后一段本身太长时也会输出截断（1600 token 装不下），直接拒绝而不是发一次必失败的请求。
                if (para.length > 1500) {
                    showHint("这一段有 ${para.length} 字，先拆成几段再优化")
                    return@SheetActionRow
                }
                aiBusy = true
                scope.launch {
                    AiAssist.polish(para).onSuccess { rewritten ->
                        preview = if (wholeNote) {
                            AiPreview(
                                title = "优化结果（原文 $originalLength 字，本次 ${para.length} 字）",
                                body = rewritten,
                                applyLabel = "替换原文",
                                onApply = { body = rewritten },
                            )
                        } else {
                            AiPreview(
                                title = "优化最后一段（原文 $originalLength 字，本次 ${para.length} 字）",
                                body = rewritten,
                                applyLabel = "替换这一段",
                                onApply = {
                                    // 只替换这一段的最后一次出现；段落已被改掉就追加到文末，避免误删其他内容。
                                    val at = body.lastIndexOf(para)
                                    body = if (at >= 0) {
                                        body.replaceRange(at, at + para.length, rewritten)
                                    } else {
                                        body.trimEnd() + "\n\n" + rewritten
                                    }
                                },
                            )
                        }
                    }.onFailure { e ->
                        showHint((e as? LlmError)?.userMessage ?: "优化失败，稍后再试")
                    }
                    aiBusy = false
                }
            }
            SheetActionRow(text = "续写") {
                if (!beginAi()) return@SheetActionRow
                menuOpen = false
                if (!AiAssist.ready()) {
                    showHint(AiAssist.statusText())
                    return@SheetActionRow
                }
                aiBusy = true
                scope.launch {
                    AiAssist.continueText(body).onSuccess { more ->
                        preview = AiPreview(
                            title = "续写结果",
                            body = more,
                            applyLabel = "加到文末",
                            onApply = { body = body.trimEnd() + "\n\n" + more },
                        )
                    }.onFailure { e ->
                        showHint((e as? LlmError)?.userMessage ?: "续写失败")
                    }
                    aiBusy = false
                }
            }
            SheetActionRow(text = "总结要点") {
                if (!beginAi()) return@SheetActionRow
                menuOpen = false
                if (!AiAssist.ready()) {
                    showHint(AiAssist.statusText())
                    return@SheetActionRow
                }
                aiBusy = true
                scope.launch {
                    AiAssist.summarize(body).onSuccess { (summary, bullets) ->
                        val text = buildString {
                            if (summary.isNotBlank()) append(summary).append("\n\n")
                            bullets.forEach { append("· ").append(it).append('\n') }
                        }
                        preview = AiPreview(
                            title = "摘要",
                            body = text.trim(),
                            applyLabel = "插到开头",
                            onApply = { body = text.trim() + "\n\n" + body },
                        )
                    }.onFailure { e ->
                        showHint((e as? LlmError)?.userMessage ?: "总结失败")
                    }
                    aiBusy = false
                }
            }
            SheetActionRow(text = "提取待办") {
                // 不在菜单里直接写库了：先出浮层让人勾选/改目标清单，
                // 本地规则瞬时给第一版，AI 结果回来再替换（见 ExtractSheet）
                menuSnapClose = true
                menuOpen = false
                extractSession = ExtractSession(noteId = noteId, noteTitle = title, text = body)
                extractOpen = true
            }
            SheetActionRow(text = if (liveTagCount == 0) "标签" else "标签（$liveTagCount）") {
                menuSnapClose = true
                menuOpen = false
                tagSheetOpen = true
            }
            SheetActionRow(text = "插入关联") {
                menuSnapClose = true
                menuOpen = false
                insertSheetOpen = true
            }
            SheetActionRow(text = "生成标题") {
                if (!beginAi()) return@SheetActionRow
                menuOpen = false
                val local = AiAssist.titleLocal(body)
                if (!AiAssist.ready()) {
                    if (local.isNotBlank()) title = local
                    showHint(AiAssist.statusText())
                    return@SheetActionRow
                }
                aiBusy = true
                scope.launch {
                    AiAssist.suggestTitle(body).onSuccess { title = it }
                        .onFailure { if (local.isNotBlank()) title = local }
                    aiBusy = false
                }
            }
            SheetActionRow(text = "问 AI（带这篇笔记）") {
                menuOpen = false
                nav.push(Screen.AiChat(noteId))
            }
            SheetActionRow(text = "导出这篇 Markdown") {
                // 自动保存有 500ms debounce：先落盘再取快照，别把最后几个字漏在编辑器里
                save()
                menuOpen = false
                exportLauncher.launch(NoteExport.fileName(Repo.note(noteId) ?: initial))
            }
            SheetActionRow(
                text = if (initial.archived) "取消归档" else "归档",
                selected = initial.archived,
            ) {
                Repo.toggleArchive(noteId)
                menuOpen = false
                nav.pop()
            }
            SheetActionRow(text = "删除", danger = true) {
                Repo.trashNote(noteId)
                menuOpen = false
                nav.pop()
            }
        }

    preview?.let { p ->
        // 标题自己画：MuseSheet 自带标题固定单行，带字数统计的长标题会被截掉，这里允许两行
        MuseSheet(onDismiss = { preview = null }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = p.title,
                    color = c.textPrimary,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                // 标题和正文共用一个滚动区（卡片内部不再嵌 240dp 的二次滚动）；
                // 最多占屏幕 46%，下面的按钮始终留在可视区
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.46f).dp.coerceAtLeast(180.dp))
                        .verticalScroll(rememberScrollState()),
                ) {
                    MuseCard {
                        // 唯一不设 maxLines 的 Text：这里是外层可滚动容器里的 AI 全文预览，
                        // 加 maxLines 会直接吞掉结果尾巴（比「行内 Text 必须带上限」更糟）。
                        Text(
                            text = p.body,
                            color = c.textPrimary,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MuseButton(text = "放弃", primary = false, onClick = { preview = null }, modifier = Modifier.weight(1f))
                    MuseButton(
                        text = p.applyLabel,
                        onClick = {
                            p.onApply()
                            preview = null
                            save()
                            // 应用后给一句反馈，写回成功不再靠猜（5 秒后自动消失）
                            showHint("已应用到正文，可继续编辑")
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    // ---------------------------------------------------------------- 关联浮层
    RelationsSheet(
        visible = relatedSheetOpen,
        onDismiss = { relatedSheetOpen = false },
        selfTitle = title.trim().ifBlank { UNTITLED_LINK },
        related = relatedNow,
        onOpenNote = { note ->
            relatedSheetOpen = false
            openLinkedNote(note.id)
        },
        onCreateNote = { linkedTitle ->
            relatedSheetOpen = false
            createLinkedNote(linkedTitle)
        },
    )

    InsertLinkSheet(
        visible = insertSheetOpen,
        // 不给自己插入自己：列表里出现本篇没有意义；过滤+排序一起留在 remember 里，别每次重组重算
        notes = pickableNotes,
        onDismiss = { insertSheetOpen = false },
        onPick = { insertLink(it) },
    )

    // 提取待办：session 保留到下一次打开，关闭时让 MuseSheet 自己播完 hide 动画，不闪空
    ExtractSheet(
        session = extractSession,
        visible = extractOpen,
        onDismiss = { extractOpen = false },
        onAdded = { added, listName ->
            extractOpen = false
            showHint(
                if (added == 0) "清单里已有这些待办"
                else "已添加 $added 条到「$listName」"
            )
        },
    )

    // 标签编辑：每次增删立刻写库（Repo.setNoteTags），关闭不额外提交
    TagSheet(
        visible = tagSheetOpen,
        noteId = noteId,
        onDismiss = { tagSheetOpen = false },
    )
}

/** 底部建议条：深色底、两行以内，采纳/忽略都是 48dp 热区（小字也好点）。 */
@Composable
private fun SuggestionBar(
    text: String,
    onAdopt: () -> Unit,
    onDismiss: () -> Unit,
    interactive: Boolean = true,
) {
    val c = palette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.textPrimary, RoundedCornerShape(MuseSize.GroupRadius))
            .padding(start = MuseSize.PagePadding, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = c.page,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        SuggestionAction(text = "采纳", color = c.accentContainer, enabled = interactive, onClick = onAdopt)
        SuggestionAction(text = "忽略", color = c.page.copy(alpha = 0.7f), enabled = interactive, onClick = onDismiss)
    }
}

/** 建议条上的文字动作：命中区固定 48dp 高，不再靠 12sp 小字硬点。 */
@Composable
private fun SuggestionAction(text: String, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = MuseSize.Touch)
            .then(if (enabled) Modifier.clickableNoRipple(onClick) else Modifier)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = color, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 无涟漪点击（建议条上的小动作，避免灰底上出现方框涟漪）。 */
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.then(
        Modifier.clickable(
            indication = null,
            interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(),
            onClick = onClick,
        )
    )
