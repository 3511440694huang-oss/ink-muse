package com.inkspire.muse.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.R
import com.inkspire.muse.data.Folder
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.data.TodoList
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseRow
import com.inkspire.muse.ui.components.MuseSectionHeader
import com.inkspire.muse.ui.components.MuseSwitch
import com.inkspire.muse.ui.components.MuseTopBar
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.MuseTheme
import com.inkspire.muse.ui.theme.palette

/** 待办组件的添加配置：选清单 + 是否只看今天。 */
class TodoWidgetConfigActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(RESULT_CANCELED)
        widgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        applyWindowBackground(this)
        setContent {
            val settings by SettingsStore.settings.collectAsState()
            val dark = when (settings.themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            MuseTheme(darkTheme = dark) {
                TodoConfigScreen(
                    lists = Repo.lists.collectAsState().value,
                    initialTarget = WidgetPrefs.target(this, widgetId),
                    initialToday = WidgetPrefs.filter(this, widgetId) == "today",
                    onCancel = { finish() },
                    onConfirm = { target, today ->
                        WidgetPrefs.setTarget(this, widgetId, target)
                        WidgetPrefs.setFilter(this, widgetId, if (today) "today" else "all")
                        WidgetPrefs.setPage(this, widgetId, 0)
                        val mgr = AppWidgetManager.getInstance(this)
                        runCatching {
                            mgr.updateAppWidget(
                                widgetId,
                                WidgetRender.todo(this, widgetId, mgr.getAppWidgetOptions(widgetId)),
                            )
                        }
                        setResult(
                            RESULT_OK,
                            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
                        )
                        finish()
                    },
                )
            }
        }
    }
}

/** 笔记组件的添加配置：全部 / 收藏 / 某个分类。 */
class NoteWidgetConfigActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(RESULT_CANCELED)
        widgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        applyWindowBackground(this)
        setContent {
            val settings by SettingsStore.settings.collectAsState()
            val dark = when (settings.themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            MuseTheme(darkTheme = dark) {
                NoteConfigScreen(
                    folders = Repo.folders.collectAsState().value,
                    initialScope = WidgetPrefs.scope(this, widgetId),
                    onCancel = { finish() },
                    onConfirm = { scope ->
                        WidgetPrefs.setScope(this, widgetId, scope)
                        val mgr = AppWidgetManager.getInstance(this)
                        runCatching {
                            mgr.updateAppWidget(
                                widgetId,
                                WidgetRender.note(this, widgetId, mgr.getAppWidgetOptions(widgetId)),
                            )
                        }
                        setResult(
                            RESULT_OK,
                            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
                        )
                        finish()
                    },
                )
            }
        }
    }
}

/**
 * App 内「强制暗色」而系统是浅色时，窗口底色仍来自 values/ 的白，进页面会先闪一下白。
 * 配置页从桌面拉起、曝光时间全在首帧，所以在 setContent 前按 App 实际主题换掉窗口底色。
 * （跟随系统时 values-night 已经处理，这里只是补齐强制档。）
 */
private fun applyWindowBackground(activity: ComponentActivity) {
    val color = activity.getColor(
        if (WidgetTheme.colors(activity).dark) R.color.muse_page_bg_dark else R.color.muse_page_bg,
    )
    activity.window.setBackgroundDrawable(ColorDrawable(color))
}

@Composable
private fun TodoConfigScreen(
    lists: List<TodoList>,
    initialTarget: String,
    initialToday: Boolean,
    onCancel: () -> Unit,
    onConfirm: (String, Boolean) -> Unit,
) {
    val c = palette()
    var target by remember { mutableStateOf(initialTarget) }
    var today by remember { mutableStateOf(initialToday) }

    Column(modifier = Modifier.fillMaxSize().background(c.page)) {
        Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
        MuseTopBar(title = "待办小组件", onBack = onCancel)
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            item { MuseSectionHeader("显示哪份清单") }
            item { OptionRow("全部待办", target == "all") { target = "all" } }
            items(lists.sortedBy { it.order }, key = { it.id }) { list ->
                OptionRow(list.name, target == list.id) { target = list.id }
            }
            item { MuseSectionHeader("范围") }
            item {
                MuseRow(
                    title = "只显示今天",
                    summary = "包含已逾期；关掉则显示全部未完成",
                    trailing = { MuseSwitch(checked = today, onCheckedChange = { today = it }) },
                    onClick = { today = !today },
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = MuseSize.PagePadding, vertical = 10.dp),
        ) {
            MuseButton(
                text = "完成",
                onClick = { onConfirm(target, today) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NoteConfigScreen(
    folders: List<Folder>,
    initialScope: String,
    onCancel: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val c = palette()
    var scope by remember { mutableStateOf(initialScope) }

    Column(modifier = Modifier.fillMaxSize().background(c.page)) {
        Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
        MuseTopBar(title = "笔记小组件", onBack = onCancel)
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            item { MuseSectionHeader("显示哪些笔记") }
            item { OptionRow("全部笔记", scope == "all") { scope = "all" } }
            item { OptionRow("收藏", scope == "fav") { scope = "fav" } }
            items(folders.sortedBy { it.order }, key = { it.id }) { folder ->
                val value = "folder:${folder.id}"
                OptionRow(folder.name, scope == value) { scope = value }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = MuseSize.PagePadding, vertical = 10.dp),
        ) {
            MuseButton(
                text = "完成",
                onClick = { onConfirm(scope) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun OptionRow(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = palette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.Row)
            .clickable(onClick = onClick)
            .padding(horizontal = MuseSize.PagePadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = if (selected) c.selectedText else c.textPrimary,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = "已选中", tint = c.accent, modifier = Modifier.size(20.dp))
        } else {
            Spacer(Modifier.size(20.dp))
        }
    }
}
