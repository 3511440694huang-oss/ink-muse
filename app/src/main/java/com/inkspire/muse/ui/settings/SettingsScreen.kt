package com.inkspire.muse.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.BuildConfig
import com.inkspire.muse.data.ProviderStore
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.llm.Thinking
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.Screen
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.components.MuseGroupColumn
import com.inkspire.muse.ui.components.MuseGroupItem
import com.inkspire.muse.ui.components.MuseRow
import com.inkspire.muse.ui.components.MuseSectionHeader
import com.inkspire.muse.ui.components.MuseSwitch
import com.inkspire.muse.ui.components.MuseTag
import com.inkspire.muse.ui.components.MuseTopBar
import com.inkspire.muse.ui.notes.NoteExport
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Snackbar 抬升量 = 悬浮导航「离底 12dp + 高 60dp」+ 16dp 间距 = 88dp。
 * 系统导航栏 inset 另由 navigationBarsPadding() 补，不再写死 96dp（三键导航会压在导航条上）。
 */
private val SnackbarNavLift = MuseSize.NavHeight + MuseSize.NavInset + 16.dp

/**
 * 全 App 唯一配置面板。分组：外观与交互 / 笔记与待办 / AI 与模型 / 桌面小组件 / 数据 / 关于。
 * 铁律：不出现第二个「AI 设置」入口；不出现两个差不多的搜索/配置页。
 */
@Composable
fun SettingsScreen(nav: MuseNavigator) {
    val c = palette()
    val ctx = LocalContext.current
    val settings by SettingsStore.settings.collectAsState()
    val providers by ProviderStore.providers.collectAsState()
    val notes by Repo.notes.collectAsState()
    val todos by Repo.todos.collectAsState()
    val trashCount = notes.count { it.trashedAt > 0 }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // 导出 Markdown：走系统文件选择器（SAF），不需要存储权限。
    // 回调在主线程，拼文本 + 写盘全部丢到 IO；失败只弹一句人话，不动任何数据。
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                // 回收站不导出；归档笔记仍算「全部」里的一部分
                val snapshot = Repo.notes.value.filter { it.trashedAt == 0L }
                val folders = Repo.folders.value
                val error = withContext(Dispatchers.IO) {
                    runCatching {
                        val out = ctx.contentResolver.openOutputStream(uri) ?: error("无法打开目标文件")
                        // 流式逐段写出：大库不把整篇 Markdown 攒在内存里；writer.use 负责 flush + close
                        out.writer(Charsets.UTF_8).use { NoteExport.allTo(it, snapshot, folders) }
                    }.exceptionOrNull()
                }
                snackbar.showSnackbar(
                    if (error == null) "已导出 ${snapshot.size} 篇笔记"
                    else "导出失败：${NoteExport.errorText(error)}"
                )
            }
        }
    }
    var statsText by remember { mutableStateOf("") }
    // 字号预览：整棵树随 fontScale 瞬变，这里在卡片里插一条 ~1.6s 的样本，
    // 让用户在当前页先看清新档位，不用等下次进编辑器才发现字变了。
    var fontPreviewTick by remember { mutableStateOf(0) }
    var fontPreviewOn by remember { mutableStateOf(false) }
    // 样本字号 = 14sp × previewScale / 当前 fontScale：除法抵消 density 的 fontScale，
    // 否则「档位跳变」和「预览动画」会叠成双倍字号。静止时 previewScale == fontScale，等于标准 14sp。
    val previewScale by animateFloatAsState(
        targetValue = settings.fontScale,
        animationSpec = tween(180, easing = MuseMotion.Standard),
        label = "settings.fontPreview",
    )
    LaunchedEffect(fontPreviewTick) {
        if (fontPreviewTick == 0) return@LaunchedEffect
        fontPreviewOn = true
        delay(1600)
        fontPreviewOn = false
    }

    Box(modifier = Modifier.fillMaxSize().background(c.page)) {
        LazyColumn(
            // 顶栏是 statusBar+56 的浮层，内容自己补 statusBar inset，否则第一行被顶栏压住；
            // 底部同理补 navigationBars：RootBottomPadding 只算了悬浮导航，没算系统导航条。
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = MuseSize.TopBar + 8.dp,
                bottom = MuseSize.RootBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            item { MuseSectionHeader("外观与交互") }
            item {
                MuseGroupColumn(modifier = Modifier.padding(horizontal = MuseSize.PagePadding)) {
                    // 分段控件自带 48dp 命中，行高原样交给 MuseRow（56dp 下限），不再自己撑到 76dp
                    MuseGroupItem(index = 0, count = 3) {
                        // 分段控件 48dp 命中；上下各 4dp 让行高仍落在 56dp，和同组其他行齐平
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "主题",
                                color = c.textPrimary,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            ThreeWay(
                                options = listOf("跟随系统", "浅色", "深色"),
                                selected = settings.themeMode.coerceIn(0, 2),
                                onSelect = { SettingsStore.themeMode = it },
                            )
                        }
                    }
                    MuseGroupItem(index = 1, count = 3) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "字号",
                                    color = c.textPrimary,
                                    fontSize = 16.sp,
                                    lineHeight = 24.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(12.dp))
                                ThreeWay(
                                    options = listOf("小", "标准", "大"),
                                    selected = when {
                                        settings.fontScale < 0.95f -> 0
                                        settings.fontScale > 1.05f -> 2
                                        else -> 1
                                    },
                                    onSelect = {
                                        SettingsStore.fontScale = when (it) { 0 -> 0.9f; 2 -> 1.12f; else -> 1.0f }
                                        // 每次切档都重新计时，连点也是「最后一次为准」
                                        fontPreviewTick++
                                    },
                                )
                            }
                            // 字号预览：切档后 1.6s 内在这张卡里插一条正文样本，进出一个 180ms 的展开/收起，不硬跳。
                            // 整棵树仍会随 density.fontScale 立即变化（根治要在 AppRoot 对 fontScale 做动画，
                            // 属于 core 的文件），这里只保证「当前页能马上看清档位差别」。
                            AnimatedVisibility(
                                visible = fontPreviewOn,
                                enter = expandVertically(tween(180, easing = MuseMotion.Standard)) +
                                    fadeIn(tween(120, easing = MuseMotion.Standard)),
                                exit = shrinkVertically(tween(180, easing = MuseMotion.Standard)) +
                                    fadeOut(tween(120, easing = MuseMotion.Standard)),
                            ) {
                                Text(
                                    text = "字号预览：写下一句，感受一下正文大小。",
                                    color = c.textSecondary,
                                    // 除以当前 fontScale：预览只表达「新旧档位之差」，不和密度缩放叠成双倍
                                    fontSize = (16f * previewScale / settings.fontScale.coerceAtLeast(0.01f)).sp,
                                    lineHeight = (24f * previewScale / settings.fontScale.coerceAtLeast(0.01f)).sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                )
                            }
                        }
                    }
                    MuseGroupItem(index = 2, count = 3) {
                        MuseRow(
                            title = "AI 建议触发时机",
                            // 秒数只在右侧步进器显示，摘要不再重复同一个数字（窄屏两处同值白占宽度）
                            summary = "停下输入多久后给出建议",
                            trailing = {
                                // 上限 140dp：320dp 窄屏下标题仍能留 ~130dp，不会被 trailing 挤到省略
                                Row(
                                    modifier = Modifier.widthIn(max = 140.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    StepButton("-") {
                                        SettingsStore.suggestDelayMs = (settings.suggestDelayMs - 500).coerceAtLeast(500)
                                    }
                                    Text(
                                        // Locale.ROOT：避免阿拉伯语等区域把小数点换成其他符号，步进器宽度固定
                                        text = String.format(Locale.ROOT, "%.1f", settings.suggestDelayMs / 1000f),
                                        color = c.textSecondary,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center,
                                        // 固定 34dp：1.0 ↔ 1.5 切换时两侧 +/- 不左右跳
                                        modifier = Modifier.widthIn(min = 34.dp),
                                    )
                                    StepButton("+") {
                                        SettingsStore.suggestDelayMs = (settings.suggestDelayMs + 500).coerceAtMost(3000)
                                    }
                                }
                            },
                        )
                    }
                }
            }

            item { MuseSectionHeader("笔记与待办") }
            item {
                MuseGroupColumn(modifier = Modifier.padding(horizontal = MuseSize.PagePadding)) {
                    MuseGroupItem(index = 0, count = 3) {
                        MuseRow(
                            title = "笔记排序",
                            summary = when (settings.sortNotes) {
                                1 -> "按创建时间"
                                2 -> "按标题"
                                else -> "按更新时间"
                            },
                            onClick = { SettingsStore.sortNotes = (settings.sortNotes + 1) % 3 },
                            trailing = { ArrowIcon() },
                        )
                    }
                    MuseGroupItem(index = 1, count = 3) {
                        MuseRow(
                            title = "分类与标签",
                            summary = "整理笔记的分组与标签",
                            onClick = { nav.push(Screen.Folders) },
                            trailing = { ArrowIcon() },
                        )
                    }
                    MuseGroupItem(index = 2, count = 3) {
                        MuseRow(
                            title = "归档与回收站",
                            summary = if (trashCount > 0) "回收站有 $trashCount 条" else "删除的笔记在这里保留 30 天",
                            onClick = { nav.push(Screen.Trash) },
                            trailing = { ArrowIcon() },
                        )
                    }
                }
            }

            item { MuseSectionHeader("AI 与模型") }
            item {
                // 开关行整行可点：两条路径（行点击 / 开关点击）都落到同一个「目标值」上，
                // 即使嵌套点击同时触发也只生效一次，不会出现「取反两次等于没点」。
                val aiOn = settings.aiEnabled
                val toggleAi: () -> Unit = { SettingsStore.aiEnabled = !settings.aiEnabled }
                val toggleAutoSuggest: () -> Unit = { SettingsStore.autoSuggest = !settings.autoSuggest }
                MuseGroupColumn(modifier = Modifier.padding(horizontal = MuseSize.PagePadding)) {
                    MuseGroupItem(index = 0, count = 4) {
                        MuseRow(
                            title = "启用 AI",
                            summary = "关闭后所有联网请求停止，笔记与待办照常使用",
                            onClick = toggleAi,
                            trailing = {
                                MuseSwitch(
                                    checked = aiOn,
                                    onCheckedChange = { SettingsStore.aiEnabled = it },
                                )
                            },
                        )
                    }
                    MuseGroupItem(index = 1, count = 4) {
                        MuseRow(
                            title = "写作时自动给建议",
                            summary = "在你停下来时，右侧给一条可采纳的补充",
                            // AI 关着时整行也不可点，避免把 autoSuggest 悄悄打开
                            onClick = if (aiOn) toggleAutoSuggest else null,
                            trailing = {
                                MuseSwitch(
                                    checked = settings.autoSuggest && aiOn,
                                    onCheckedChange = { SettingsStore.autoSuggest = it },
                                    enabled = aiOn,
                                )
                            },
                        )
                    }
                    MuseGroupItem(index = 2, count = 4) {
                        MuseRow(
                            title = "模型供应商",
                            summary = providers.firstOrNull { it.isDefault }?.let {
                                "${it.name} · ${it.model}"
                            } ?: "未配置（AI 功能会提示去配置）",
                            onClick = { nav.push(Screen.Providers) },
                            trailing = { ArrowIcon() },
                        )
                    }
                    MuseGroupItem(index = 3, count = 4) {
                        // 思考深度：AI 关着时这一行仍然显示（用户得知道有这个开关），但整行置灰不可点
                        ThinkingLevelRow(
                            current = settings.thinkingLevel,
                            enabled = aiOn,
                            onSelect = { SettingsStore.setThinkingLevel(it) },
                        )
                    }
                }
            }
            item {
                Text(
                    text = "AI 建议只发送当前段落与标题，整篇笔记不会上传；API Key 只保存在本机。",
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        start = MuseSize.SectionInset,
                        end = MuseSize.PagePadding,
                        top = 8.dp,
                        bottom = 4.dp,
                    ),
                )
            }

            item { MuseSectionHeader("桌面小组件") }
            item {
                MuseGroupColumn(modifier = Modifier.padding(horizontal = MuseSize.PagePadding)) {
                    MuseGroupItem(index = 0, count = 2) {
                        MuseRow(
                            title = "待办小组件",
                            summary = "在桌面勾掉任务，不用打开 App",
                            onClick = { pinWidget(ctx, "com.inkspire.muse.widget.TodoWidget", scope, snackbar) },
                            trailing = { MuseTag("添加") },
                        )
                    }
                    MuseGroupItem(index = 1, count = 2) {
                        MuseRow(
                            title = "笔记小组件",
                            summary = "把最近写的几条放到桌面",
                            onClick = { pinWidget(ctx, "com.inkspire.muse.widget.NoteWidget", scope, snackbar) },
                            trailing = { MuseTag("添加") },
                        )
                    }
                }
            }

            item { MuseSectionHeader("数据") }
            item {
                MuseGroupColumn(modifier = Modifier.padding(horizontal = MuseSize.PagePadding)) {
                    MuseGroupItem(index = 0, count = 4) {
                        MuseRow(
                            title = "导出备份",
                            summary = "全部笔记与待办打包成 zip（不含 API Key）",
                            onClick = {
                                scope.launch {
                                    val f = withContext(Dispatchers.IO) { Backup.export(ctx) }
                                    snackbar.showSnackbar(
                                        if (f == null) "导出失败，请检查存储空间" else "已导出到 ${f.absolutePath}"
                                    )
                                }
                            },
                            trailing = { ArrowIcon() },
                        )
                    }
                    MuseGroupItem(index = 1, count = 4) {
                        MuseRow(
                            title = "导出 Markdown",
                            summary = "${notes.count { it.trashedAt == 0L }} 篇笔记 · 含分类与标签",
                            onClick = { exportLauncher.launch(NoteExport.allFileName()) },
                            trailing = { ArrowIcon() },
                        )
                    }
                    MuseGroupItem(index = 2, count = 4) {
                        MuseRow(
                            title = "存储占用",
                            summary = statsText.ifBlank { "点击查看" },
                            onClick = {
                                scope.launch {
                                    statsText = withContext(Dispatchers.IO) { Backup.stats(ctx).summary }
                                    snackbar.showSnackbar(statsText)
                                }
                            },
                            trailing = { ArrowIcon() },
                        )
                    }
                    MuseGroupItem(index = 3, count = 4) {
                        MuseRow(
                            title = "修复一致性",
                            summary = "检查分类与清单引用是否悬空",
                            onClick = {
                                scope.launch {
                                    val n = withContext(Dispatchers.IO) { Backup.repair(ctx) }
                                    snackbar.showSnackbar(if (n == 0) "一切正常，没有发现悬空引用" else "已修复 $n 处引用")
                                }
                            },
                            trailing = { ArrowIcon() },
                        )
                    }
                }
            }

            item { MuseSectionHeader("关于") }
            item {
                MuseGroupColumn(modifier = Modifier.padding(horizontal = MuseSize.PagePadding)) {
                    MuseGroupItem(index = 0, count = 1) {
                        MuseRow(
                            title = "墨语 ink-muse",
                            summary = "版本 ${BuildConfig.VERSION_NAME}",
                            onClick = { nav.push(Screen.About) },
                            trailing = { ArrowIcon() },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }

        // 顶栏浮在内容上：列表已补 statusBar inset + TopBar+8 的 contentPadding，滚动内容不会被压字
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.page)
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            MuseTopBar(title = "设置")
        }

        // 抬到悬浮导航上沿：系统导航栏 inset + 88dp（离底 12 + 高 60 + 间距 16）。
        // 原来写死 96dp，三键导航（48dp）时正好被导航条压住半条。
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = SnackbarNavLift),
        )
    }
}

@Composable
private fun ArrowIcon() {
    val c = palette()
    Icon(
        Icons.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = c.textSecondary.copy(alpha = 0.7f),
        modifier = Modifier.size(20.dp),
    )
}

/**
 * 「思考深度」设置行。
 *
 * 横向塞不进一行 trailing（320dp 窄屏 + 四档 chip 会互相挤），所以标题/副标题在上、chip 在下的
 * FlowRow 里折行；不用横向滚动，避免把「深度」藏到屏幕外。
 * AI 关闭时 chip 置灰禁点，但整行仍可见、文案不变。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThinkingLevelRow(
    current: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val c = palette()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 上下 8dp：chip 自带 48dp 命中区，行高落在 56dp 以上，和同组其他行齐平
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = "思考深度",
            color = c.textPrimary.copy(alpha = if (enabled) 1f else 0.5f),
            fontSize = 16.sp,
            lineHeight = 24.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "仅部分模型支持；不支持时自动忽略",
            color = c.textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // 标签与协议层共用一份（Thinking.labels：自动 / 快速 / 标准 / 深度），避免两处文案走样
            Thinking.labels.forEachIndexed { level, label ->
                MuseFilterChip(
                    text = label,
                    selected = current.coerceIn(0, Thinking.labels.lastIndex) == level,
                    onClick = { onSelect(level) },
                    enabled = enabled,
                )
            }
        }
    }
}

/** 步进按钮：视觉 40dp 小胶囊，外面 48dp 命中区，命中达标但不变胖。 */
@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    val c = palette()
    Box(
        modifier = Modifier
            .size(MuseSize.Touch)                     // 命中区 48dp
            .clip(RoundedCornerShape(MuseSize.PillRadius))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(40.dp)                        // 视觉 40dp（= 48 - 上下各 4dp）
                .widthIn(min = 48.dp)
                .clip(RoundedCornerShape(MuseSize.PillRadius))
                .background(c.page)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = c.accent, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 1)
        }
    }
}

/**
 * 三档分段控件。
 * 选中态：底色/文字走 Select(180ms) Standard 过渡（原来硬切）；
 * 配色用语义色 selectedBg/selectedText —— 暗色下是「浅蓝底 + 近黑字」（~8:1）。
 * 命中：每段 48dp 高，视觉胶囊内缩到 40dp，所以设置行按 56dp 排。
 */
@Composable
private fun ThreeWay(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = palette()
    val spec = tween<Color>(durationMillis = MuseMotion.Select, easing = MuseMotion.Standard)
    val pill = RoundedCornerShape(MuseSize.PillRadius)
    Row(
        modifier = Modifier
            .height(MuseSize.Touch)
            .clip(pill)
            // 轨道用页面色：行卡是 card 色，同色轨道会看不见；改成 page 色等于在卡上凿一条槽
            .background(c.page)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val bg by animateColorAsState(
                if (on) c.selectedBg else Color.Transparent,
                spec,
                label = "segBg$i",
            )
            val fg by animateColorAsState(
                if (on) c.selectedText else c.textSecondary,
                spec,
                label = "segFg$i",
            )
            Box(
                modifier = Modifier
                    .height(MuseSize.Touch)                 // 48dp 命中
                    .clip(pill)
                    .clickable(role = Role.RadioButton, onClick = { onSelect(i) })
                    .padding(vertical = 4.dp)               // 视觉内缩到 40dp
                    .background(bg, pill)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** 请求系统固定小组件；组件类还没注册时给一句人话，不崩。 */
private fun pinWidget(
    ctx: android.content.Context,
    className: String,
    scope: kotlinx.coroutines.CoroutineScope,
    snackbar: SnackbarHostState,
) {
    scope.launch {
        if (Build.VERSION.SDK_INT < 26) {
            snackbar.showSnackbar("系统版本较低，请在桌面长按空白处添加小组件")
            return@launch
        }
        val mgr = AppWidgetManager.getInstance(ctx)
        val comp = ComponentName(ctx.packageName, className)
        val ok = runCatching { mgr.requestPinAppWidget(comp, null, null) }.getOrDefault(false)
        if (!ok) snackbar.showSnackbar("请在桌面长按空白处，选择「墨语」小组件添加")
    }
}
