package com.inkspire.muse.ui.todos

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import com.inkspire.muse.data.SubTask
import com.inkspire.muse.data.Texts
import com.inkspire.muse.ui.components.MuseCheckCircle
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette
import java.util.Calendar
import java.util.TimeZone

// ------------------------------------------------------------------ 日期工具（只用 Calendar）

/** 某天的 23:59（offsetDays 相对今天），全天事项统一落在这里。 */
internal fun todoEndOfDay(offsetDays: Int, from: Long = System.currentTimeMillis()): Long =
    Calendar.getInstance().apply {
        timeInMillis = from
        add(Calendar.DAY_OF_YEAR, offsetDays)
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

/** 把某天换成指定时分。 */
internal fun todoAtTime(dayTs: Long, hour: Int, minute: Int): Long =
    Calendar.getInstance().apply {
        timeInMillis = dayTs
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

/** (时, 分)。 */
internal fun todoTimeOfDay(ts: Long): Pair<Int, Int> {
    val cal = Calendar.getInstance().apply { timeInMillis = ts }
    return cal.get(Calendar.HOUR_OF_DAY) to cal.get(Calendar.MINUTE)
}

/** 是否是全天件（23:59）。 */
internal fun todoIsAllDay(ts: Long): Boolean {
    val (hour, minute) = todoTimeOfDay(ts)
    return hour == 23 && minute == 59
}

/** 本地时间戳 → DatePicker 需要的 UTC 当天 0 点。 */
internal fun todoToPickerMillis(ts: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = ts }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            local.get(Calendar.YEAR),
            local.get(Calendar.MONTH),
            local.get(Calendar.DAY_OF_MONTH),
            0,
            0,
            0,
        )
    }.timeInMillis
}

/** DatePicker 的 UTC 0 点 → 本地某天的 23:59。 */
internal fun todoFromPickerMillis(picked: Long): Long {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = picked }
    return Calendar.getInstance().apply {
        set(
            utc.get(Calendar.YEAR),
            utc.get(Calendar.MONTH),
            utc.get(Calendar.DAY_OF_MONTH),
            23,
            59,
            0,
        )
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** 详情/Sheet 里显示的日期文案：今天 / 明天 / 3月5日（全天）/ 今天 15:00。 */
internal fun todoDueText(ts: Long): String {
    if (ts <= 0L) return "无日期"
    val base = Texts.due(ts)
    if (base == "已逾期") return base
    val (hour, minute) = todoTimeOfDay(ts)
    return if (hour == 23 && minute == 59) "$base（全天）" else "$base ${two(hour)}:${two(minute)}"
}

private fun two(value: Int): String = if (value < 10) "0$value" else "$value"

// ------------------------------------------------------------------ 日期胶囊

/**
 * 日期选择胶囊：今天 / 明天 / 自定义（系统 DatePickerDialog）/ 清除。
 * 每颗都按 48dp 热区兜底（MuseFilterChip 自身已是 48，这里写死下限防回退）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodoDateChips(
    dueAt: Long,
    onPick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickerOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MuseFilterChip(
            text = "今天",
            selected = dueAt > 0L && Texts.due(dueAt) == "今天",
            onClick = { onPick(todoEndOfDay(0)) },
            modifier = Modifier.heightIn(min = MuseSize.Touch),
        )
        MuseFilterChip(
            text = "明天",
            selected = dueAt > 0L && Texts.due(dueAt) == "明天",
            onClick = { onPick(todoEndOfDay(1)) },
            modifier = Modifier.heightIn(min = MuseSize.Touch),
        )
        MuseFilterChip(
            text = "自定义",
            selected = dueAt > 0L && Texts.due(dueAt) != "今天" && Texts.due(dueAt) != "明天",
            onClick = { pickerOpen = true },
            modifier = Modifier.heightIn(min = MuseSize.Touch),
        )
        if (dueAt > 0L) {
            MuseFilterChip(
                text = "清除",
                selected = false,
                onClick = { onPick(0L) },
                modifier = Modifier.heightIn(min = MuseSize.Touch),
            )
        }
    }

    if (pickerOpen) {
        val initial = remember { todoToPickerMillis(if (dueAt > 0L) dueAt else System.currentTimeMillis()) }
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { pickerOpen = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = state.selectedDateMillis
                        if (picked != null) {
                            val keepTime = dueAt > 0L && !todoIsAllDay(dueAt)
                            val target = todoFromPickerMillis(picked)
                            onPick(
                                if (keepTime) {
                                    val (hour, minute) = todoTimeOfDay(dueAt)
                                    todoAtTime(target, hour, minute)
                                } else {
                                    target
                                },
                            )
                        }
                        pickerOpen = false
                    },
                ) { Text("确定", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
            dismissButton = {
                TextButton(onClick = { pickerOpen = false }) {
                    Text("取消", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
        ) {
            DatePicker(state = state)
        }
    }
}

// ------------------------------------------------------------------ 优先级分段

/** 优先级三选（分段控件）：0 普通 / 1 重要 / 2 紧急。段高 48dp。 */
@Composable
internal fun TodoPrioritySegments(
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = palette()
    val labels = listOf("普通", "重要", "紧急")
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 轨道 52 = 段内容 48（热区下限）+ 上下各 2dp 内边距，段本身仍是 48dp 可点
            .height(MuseSize.Touch + 4.dp)
            .clip(RoundedCornerShape(MuseSize.GroupRadius))
            .background(c.card)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val selected = value == index
            val bg by animateColorAsState(
                targetValue = if (selected) c.accentContainer else Color.Transparent,
                animationSpec = tween(160, easing = MuseMotion.Standard),
                label = "segment",
            )
            val fg by animateColorAsState(
                targetValue = when {
                    !selected -> c.textSecondary
                    index >= 2 -> c.danger
                    index == 1 -> c.accent
                    else -> c.onAccentContainer
                },
                animationSpec = tween(160, easing = MuseMotion.Standard),
                label = "segmentText",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    // 每段自己就是 48dp 热区（轨道 52 − 上下内边距 2×2）
                    .height(MuseSize.Touch)
                    // 与 16dp 外框同心的内圆角：外 16 − 内边距 2 = 14
                    .clip(RoundedCornerShape(MuseSize.GroupRadius - 2.dp))
                    .background(bg)
                    .clickable { onChange(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 子任务编辑器

/**
 * 子任务列表：勾选 / 删除 / 末尾加一条。
 * 数据由调用方持有（Sheet 用本地临时列表，详情页直接走 Repo），这里只负责画和回调。
 */
@Composable
internal fun TodoSubtaskEditor(
    subs: List<SubTask>,
    onToggle: (SubTask) -> Unit,
    onDelete: (SubTask) -> Unit,
    onAdd: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = palette()
    var input by remember { mutableStateOf("") }
    fun commit() {
        val text = input.trim()
        if (text.isEmpty()) return
        onAdd(text)
        input = ""
    }
    Column(modifier = modifier.fillMaxWidth()) {
        subs.forEach { sub ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MuseSize.Row),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MuseCheckCircle(checked = sub.done, onToggle = { onToggle(sub) })
                Text(
                    text = sub.text,
                    color = if (sub.done) c.textSecondary else c.textPrimary,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (sub.done) TextDecoration.LineThrough else TextDecoration.None,
                    modifier = Modifier.weight(1f),
                )
                MuseIconButton(onClick = { onDelete(sub) }, contentDescription = "删除子任务") {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "删除子任务",
                        tint = c.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MuseSize.Row),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(MuseSize.Touch))
            Box(modifier = Modifier.weight(1f)) {
                if (input.isEmpty()) {
                    Text(
                        text = "加一个子任务",
                        color = c.textSecondary,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            MuseIconButton(onClick = { commit() }, contentDescription = "添加子任务", enabled = input.isNotBlank()) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "添加子任务",
                    tint = if (input.isNotBlank()) c.accent else c.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** 小标题（详情页 / sheet 的分段标题）。 */
@Composable
internal fun TodoFieldLabel(text: String, modifier: Modifier = Modifier) {
    val c = palette()
    Text(
        text = text,
        color = c.textSecondary,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        // 分段小标题也是唯一展示位：允许两行，别一行切掉
        maxLines = 2,
        modifier = modifier.padding(top = 2.dp, bottom = 6.dp),
    )
}
