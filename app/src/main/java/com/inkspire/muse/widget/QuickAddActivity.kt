package com.inkspire.muse.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.data.TodoList
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCard
import com.inkspire.muse.ui.theme.MuseTheme
import com.inkspire.muse.ui.theme.palette

/**
 * 小组件「+」用的透明页：一行输入，保存回桌面立刻出现（不跳主 App）。
 * kind = todo 加到第一个清单；kind = note 新建一条同名笔记。
 */
class QuickAddActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var kindState by mutableStateOf(WidgetActions.KIND_TODO)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readIntent(intent)
        setContent {
            val settings by SettingsStore.settings.collectAsState()
            val dark = when (settings.themeMode) {
                1 -> false
                2 -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            MuseTheme(darkTheme = dark) {
                QuickAddScreen(
                    kind = kindState,
                    onCancel = { finish() },
                    onConfirm = { text ->
                        commit(kindState, text)
                        finish()
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        widgetId = intent?.getIntExtra(WidgetActions.EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        kindState = intent?.getStringExtra(WidgetActions.EXTRA_KIND) ?: WidgetActions.KIND_TODO
    }

    private fun commit(kind: String, raw: String) {
        val title = raw.trim()
        if (title.isEmpty()) return
        if (kind == WidgetActions.KIND_NOTE) {
            Repo.createNote(title = title)
        } else {
            // 从「今天」视图添加时补一个今天的截止时间，否则新条目会立刻从组件里消失
            val dueAt = if (
                widgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
                WidgetPrefs.filter(this, widgetId) == "today"
            ) {
                todayEnd()
            } else {
                0L
            }
            // 组件绑定了某份清单时，新条目必须落到那份清单，否则保存后组件里看不到
            val target = WidgetPrefs.target(this, widgetId)
            val listId = if (
                widgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
                target != "all" &&
                Repo.list(target) != null
            ) {
                target
            } else {
                Repo.lists.value.firstOrNull()?.id ?: TodoList.DEFAULT_ID
            }
            Repo.addTodo(listId = listId, title = title, dueAt = dueAt)
        }
        // flush 是同步写盘，别卡主线程；Activity 结束后线程仍然会把数据落盘并触发组件刷新
        val app = applicationContext
        Thread {
            Repo.flush()
            WidgetSync.refreshAll(app)
        }.start()
    }

    private fun todayEnd(): Long {
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.HOUR_OF_DAY, 23)
        cal.set(java.util.Calendar.MINUTE, 59)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}

@Composable
private fun QuickAddScreen(kind: String, onCancel: () -> Unit, onConfirm: (String) -> Unit) {
    val c = palette()
    val isNote = kind == WidgetActions.KIND_NOTE
    var text by remember(kind) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
    }
    val swallow = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onCancel() }
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        MuseCard(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .clickable(indication = null, interactionSource = swallow) { },
        ) {
            Text(
                text = if (isNote) "新建笔记" else "添加待办",
                color = c.textPrimary,
                fontSize = 16.sp,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.searchField)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = if (isNote) "标题" else "要做什么？",
                        color = c.textSecondary.copy(alpha = 0.6f),
                        fontSize = 14.sp,
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onConfirm(text) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MuseButton(text = "取消", primary = false, onClick = onCancel)
                Spacer(Modifier.height(0.dp))
                Box(modifier = Modifier.padding(start = 8.dp)) {
                    MuseButton(
                        text = if (isNote) "新建" else "添加",
                        enabled = text.isNotBlank(),
                        onClick = { onConfirm(text) },
                    )
                }
            }
        }
    }
}
