package com.inkspire.muse.ui.notes

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Folder
import com.inkspire.muse.data.Note
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.musePressScale
import com.inkspire.muse.ui.theme.palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * 笔记线私有基础设施（本包内共用，不外泄给其它线）。
 *
 * 这里只放「组件合同里没有、但笔记/搜索/回收站/分类四屏都要用」的东西：
 * 底部浮层、二次确认、撤销条、滚动收起判定、时间分组、重名归一化、命中高亮、行级 diff。
 * 团队约定：共享组件只能读 `ui.components`，不能改；缺的就在这里补私有实现，并在汇报里说明。
 */

// ------------------------------------------------------------------ 本地偏好

/**
 * 笔记线自己的用户偏好（不进 AppSettings：settings 由 lead 维护，我不改 data 层）。
 * 只存三件事：搜索最近 8 条、搜索结果是否含归档、提取待办后是否插入引用块。
 */
class NoteUiPrefs(private val prefs: SharedPreferences) {

    fun recentSearches(): List<String> =
        prefs.getString(KEY_RECENT, "").orEmpty()
            .split(SEP)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun pushRecentSearch(query: String): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return recentSearches()
        val next = (listOf(q) + recentSearches().filterNot { it.equals(q, ignoreCase = true) }).take(8)
        prefs.edit().putString(KEY_RECENT, next.joinToString(SEP)).apply()
        return next
    }

    fun clearRecentSearch() {
        prefs.edit().remove(KEY_RECENT).apply()
    }

    var searchIncludeArchived: Boolean
        get() = prefs.getBoolean(KEY_INCLUDE_ARCHIVED, false)
        set(value) = prefs.edit().putBoolean(KEY_INCLUDE_ARCHIVED, value).apply()

    var insertTodoQuote: Boolean
        get() = prefs.getBoolean(KEY_INSERT_QUOTE, true)
        set(value) = prefs.edit().putBoolean(KEY_INSERT_QUOTE, value).apply()

    private companion object {
        const val SEP = "\u0001"
        const val KEY_RECENT = "recentSearches"
        const val KEY_INCLUDE_ARCHIVED = "searchIncludeArchived"
        const val KEY_INSERT_QUOTE = "insertTodoQuote"
    }
}

@Composable
fun rememberNotePrefs(): NoteUiPrefs {
    val ctx: Context = LocalContext.current.applicationContext
    return remember(ctx) { NoteUiPrefs(ctx.getSharedPreferences("muse_notes_ui", Context.MODE_PRIVATE)) }
}

// ------------------------------------------------------------------ 时间与排序

enum class NoteTimeGroup(val label: String) {
    TODAY("今天"),
    YESTERDAY("昨天"),
    THIS_WEEK("本周"),
    EARLIER("更早"),
}

private fun startOfDay(ts: Long): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = ts
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

private fun startOfWeek(ts: Long): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = startOfDay(ts)
    val dow = c.get(Calendar.DAY_OF_WEEK)
    // Calendar: SUNDAY=1 … SATURDAY=7；中国习惯周一为一周起点
    val back = if (dow == Calendar.SUNDAY) 6 else dow - Calendar.MONDAY
    c.add(Calendar.DAY_OF_YEAR, -back)
    return c.timeInMillis
}

fun noteTimeGroup(ts: Long, now: Long = System.currentTimeMillis()): NoteTimeGroup {
    val day = startOfDay(now)
    val target = startOfDay(ts)
    return when {
        target >= day -> NoteTimeGroup.TODAY
        target >= day - 86_400_000L -> NoteTimeGroup.YESTERDAY
        target >= startOfWeek(now) -> NoteTimeGroup.THIS_WEEK
        else -> NoteTimeGroup.EARLIER
    }
}

/** 0 更新时间 / 1 创建时间 / 2 标题 —— 与 `SettingsStore.sortNotes` 对齐。 */
fun sortedNotes(list: List<Note>, mode: Int): List<Note> = when (mode) {
    1 -> list.sortedByDescending { it.createdAt }
    2 -> list.sortedBy { it.displayTitle.lowercase() }
    else -> list.sortedByDescending { it.updatedAt }
}

fun folderLabelOf(note: Note, folders: List<Folder>): String =
    folders.firstOrNull { it.id == note.folderId }?.name ?: "未分类"

/** 字数按千分位，列表元信息用。 */
fun formatWords(count: Int): String = when {
    count < 1000 -> "$count 字"
    count < 10_000 -> String.format("%.1f", count / 1000f).trimEnd('0').trimEnd('.') + "k 字"
    else -> "${count / 1000}k 字"
}

/** 30 天回收站：剩余天数（向上取整，最差也显示 1 天）。 */
fun daysLeftInTrash(trashedAt: Long, now: Long = System.currentTimeMillis()): Int {
    val passed = (now - trashedAt).coerceAtLeast(0L)
    val used = (passed / 86_400_000L).toInt()
    return (30 - used).coerceIn(0, 30)
}

fun isTrashExpired(trashedAt: Long, now: Long = System.currentTimeMillis()): Boolean =
    trashedAt > 0L && now - trashedAt > 30L * 86_400_000L

// ------------------------------------------------------------------ 名称归一化

/** 保留名：任何分类/标签都不许占用，避免与系统视图撞名。 */
val RESERVED_NAMES: List<String> = listOf("全部", "未分类", "收藏", "归档", "回收站", "标签")

/**
 * 归一化：去首尾空格、全角转半角、连续空格合一、忽略大小写。
 * 判重用这个结果比较，落盘仍然存用户输入的原始（trim 后）文本。
 */
fun normalizeName(raw: String): String {
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        val code = ch.code
        val half = when {
            code == 0x3000 -> 0x20
            code in 0xFF01..0xFF5E -> code - 0xFEE0
            else -> code
        }
        sb.append(half.toChar())
    }
    return sb.toString().trim().replace(Regex("\\s+"), " ").lowercase()
}

/**
 * 校验分类/标签新名字。返回错误文案，null = 通过。
 * @param existing 现有名字（不含正在改名的那一项）
 */
fun validateName(raw: String, existing: List<String>, limit: Int): String? {
    val name = raw.trim()
    if (name.isEmpty()) return "名字不能为空"
    if (normalizeName(name).isEmpty()) return "名字不能为空"
    if (RESERVED_NAMES.any { normalizeName(it) == normalizeName(name) }) return "「$name」是系统保留名"
    if (existing.any { normalizeName(it) == normalizeName(name) }) return "已有同名项"
    if (existing.size >= limit) return "已达上限 $limit 个"
    return null
}

// ------------------------------------------------------------------ 命中高亮

/**
 * 搜索高亮：大小写不敏感地把命中片段涂成 accentContainer 底 + accent 字。
 * 未命中的部分不写颜色，由调用方的 `Text(color = …)` 决定（令牌统一）。
 */
fun highlightText(text: String, query: String, mark: Color, markBg: Color): AnnotatedString {
    val q = query.trim()
    if (q.isEmpty() || text.isEmpty()) return AnnotatedString(text)
    val builder = AnnotatedString.Builder(text)
    var from = 0
    var found = false
    while (from <= text.length - q.length) {
        val idx = text.indexOf(q, from, ignoreCase = true)
        if (idx < 0) break
        found = true
        builder.addStyle(SpanStyle(color = mark, background = markBg), idx, idx + q.length)
        from = idx + q.length.coerceAtLeast(1)
    }
    return if (found) builder.toAnnotatedString() else AnnotatedString(text)
}

// ------------------------------------------------------------------ 底部浮层

/**
 * 统一底部浮层：圆角只在上面两角、`ModalBottomSheet` 自带遮罩/回退/拖拽收起。
 * 顶圆角固定 24dp（与容器卡同档），不吃主题的 `extraLarge`。
 * 内容通常自己滚（内部用 verticalScroll 或 LazyColumn）；纯动作行列表可传 `scrollable = true` 交给容器滚。
 * 带 LazyColumn 的浮层不要传 true（高度无界会崩）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuseSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    /** 内容自己不会滚（纯 SheetActionRow 列表）时传 true，由容器统一加竖向滚动。 */
    scrollable: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = palette()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = c.page,
        // 顶部圆角固定 24dp（与 24dp 容器卡同档、MuseSize.ContainerRadius）；不直接吃主题的
        // extraLarge：material3 1.2.0 的 BottomSheetDefaults.ExpandedShape 就取它，档位一改浮层就跟着漂。
        // 24dp 圆角在标题左端（x=20dp）只会啃掉不到 1dp，不会压字。
        shape = RoundedCornerShape(topStart = MuseSize.ContainerRadius, topEnd = MuseSize.ContainerRadius),
        scrimColor = if (c.isDark) Color.Black.copy(alpha = 0.56f) else c.textPrimary.copy(alpha = 0.32f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 8.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(c.textSecondary.copy(alpha = 0.4f)),
            )
        },
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                color = c.textPrimary,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Medium,
                // 标题给两行：分类名/清单名这类用户输入经常超过一行，单行会直接截成省略号
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    // drag handle 上下各 8dp 后紧跟标题：这里再补 10dp，让标题和圆顶之间留出呼吸。
                    // 24dp 圆角在标题左端（x=20dp）只啃掉约 1dp，不会再压字。
                    .padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = if (subtitle.isNullOrBlank()) 6.dp else 2.dp),
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = c.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
        }
        // 只有纯动作行列表才走容器滚动；内部已有 LazyColumn 的浮层绝不能进来（高度无界会崩）
        val scrollModifier = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .then(scrollModifier)
                .padding(bottom = 10.dp),
            content = content,
        )
    }
}

/**
 * 带显隐的 MuseSheet 重载：调用方把 boolean 状态传进来，而不是 `if (state)` 包一层。
 * 这样 close 时还能留在组合里跑 `sheetState.hide()`，不会出现「点选项 → 浮层瞬消」。
 *
 * @param snapClose 关闭时立即移出组合、不播下滑动画。给「菜单里紧接着打开另一张浮层」用：
 *   两张 ModalBottomSheet 同时播进出场会叠两层遮罩、看起来像闪一下/重影，菜单先瞬间退场更稳。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuseSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    snapClose: Boolean = false,
    /** 内容自己不会滚（纯 SheetActionRow 列表）时传 true，由容器统一加竖向滚动。 */
    scrollable: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = palette()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(visible) }
    // visible 变 false 时不立刻移出组合：先 hide 播完下滑，再真正移除
    LaunchedEffect(visible) {
        if (visible) {
            // 上一次 hide 被取消（下滑到一半又点开）时 sheet 会停在半路没人收尾：
            // 这里补一次 show 拉回完全展开。第一次打开不抢跑，交给 ModalBottomSheet 自己的入场动画。
            // 不按 state.isVisible 判断：hide 到一半被取消时 currentValue 可能还算 Expanded，
            // 光看它会把「停在半路」的 sheet 当成已展开，所以只要是从已显示状态重开就拉一次。
            val reopening = shown
            shown = true
            if (reopening) {
                try {
                    state.show()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 极端情况（锚点还没算出来）不在这里补救，交给 ModalBottomSheet 自己的入场动画
                }
            }
        } else if (shown) {
            // hide 是可取消的挂起动画：如果下滑期间又被点开，别把 CancellationException
            // 当成普通异常吞掉后又把 shown 置 false（会吞掉这次打开）
            if (snapClose) {
                // 立即移出组合，不播下滑。material3 1.2.0 的 SheetState.snapTo 是 internal，
                // 拿不到「快照到 Hidden」；这个分支只用于「关菜单的同帧打开另一张浮层」，
                // 用户看到的是新浮层入场，不是菜单瞬消，所以不补位移动画。
                shown = false
            } else {
                try {
                    state.hide()
                } catch (e: CancellationException) {
                    throw e
                }
                if (!visible) shown = false
            }
        }
    }
    if (!shown) return
    ModalBottomSheet(
        onDismissRequest = {
            scope.launch {
                runCatching { state.hide() }
                shown = false
                onDismiss()
            }
        },
        sheetState = state,
        containerColor = c.page,
        // 同上面的重载：浮层顶圆角固定 24dp（容器同档），不依赖主题 extraLarge
        shape = RoundedCornerShape(topStart = MuseSize.ContainerRadius, topEnd = MuseSize.ContainerRadius),
        scrimColor = if (c.isDark) Color.Black.copy(alpha = 0.56f) else c.textPrimary.copy(alpha = 0.32f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 8.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(c.textSecondary.copy(alpha = 0.4f)),
            )
        },
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                color = c.textPrimary,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    // drag handle 上下各 8dp 后紧跟标题：这里再补 10dp，让标题和圆顶之间留出呼吸。
                    // 24dp 圆角在标题左端（x=20dp）只啃掉约 1dp，不会再压字。
                    .padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = if (subtitle.isNullOrBlank()) 6.dp else 2.dp),
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = c.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
        }
        // 只有纯动作行列表才走容器滚动；内部已有 LazyColumn 的浮层绝不能进来（高度无界会崩）
        val scrollModifier = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .then(scrollModifier)
                .padding(bottom = 10.dp),
            content = content,
        )
    }
}

/** 位置参数便捷版：SheetActionRow("标题", { ... }, selected = x)。 */
@Composable
fun SheetActionRow(
    text: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    danger: Boolean = false,
) {
    SheetActionRow(
        text = text,
        modifier = Modifier,
        danger = danger,
        selected = selected,
        leading = null,
        onClick = onClick,
    )
}

/** 浮层里的 56dp 动作行（16/24 文字）。danger 走错误色，selected 右侧打勾。 */
@Composable
fun SheetActionRow(
    text: String,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    selected: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val c = palette()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.Row)
            .musePressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = text,
            color = when {
                danger -> c.danger
                selected -> c.selectedText
                else -> c.textPrimary
            },
            fontSize = 16.sp,
            lineHeight = 24.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.Check, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
        }
    }
}

// ------------------------------------------------------------------ 二次确认

/** 二次确认弹窗。危险操作 confirm 走错误色，文案里必须写清后果。 */
@Composable
fun ConfirmDialog(
    visible: Boolean,
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmText: String = "确定",
    danger: Boolean = false,
) {
    if (!visible) return
    val c = palette()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        title = {
            Text(text = title, color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 24.sp)
        },
        text = {
            Text(text = message, color = c.textSecondary, fontSize = 14.sp, lineHeight = 20.sp)
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = confirmText, color = if (danger) c.danger else c.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "取消", color = c.textSecondary, fontSize = 14.sp)
            }
        },
    )
}

// ------------------------------------------------------------------ 撤销条

/**
 * 底部撤销条：反色胶囊，8 秒后自动消失（`onExpire`）。
 * 只在「删除 / 归档 / AI 改写」这类可撤销动作后出现，不做 toast。
 */
@Composable
fun UndoBar(
    text: String,
    onAction: () -> Unit,
    onExpire: () -> Unit,
    modifier: Modifier = Modifier,
    actionText: String = "撤销",
) {
    val c = palette()
    LaunchedEffect(text) {
        delay(8_000L)
        onExpire()
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 反色提示条：全圆胶囊（原来是 8dp 卡片圆，属于桌面 WebUI 那一套）
            .clip(RoundedCornerShape(MuseSize.PillRadius))
            .background(c.textPrimary)
            .padding(start = 16.dp, end = 8.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = c.page,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            // 待办标题常常接近 40 字，单行在 320dp + 1.12 下会切半；高度本来就走 heightIn 自适应
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        // 撤销是这条提示上唯一的动作：热区 48dp，不能只点中那几个字
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp)
                .clickable(onClick = onAction),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = actionText,
                color = c.page,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                textDecoration = TextDecoration.Underline,
                maxLines = 1,
            )
        }
    }
}

/** 一行灰字：AI 失败、保存失败这类「不打断人」的提示，只用它，不弹窗。 */
@Composable
fun GrayNote(text: String, modifier: Modifier = Modifier, danger: Boolean = false) {
    val c = palette()
    Text(
        text = text,
        color = if (danger) c.danger else c.textSecondary,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth(),
    )
}

// ------------------------------------------------------------------ 滚动收起

/**
 * 顶栏收起判定：越过 48dp 收起、回到 8dp 以内展开，中间地带滞回——不做「一动就收」。
 */
@Composable
fun rememberCollapseOnScroll(scrollPx: () -> Int): Boolean {
    val density = LocalDensity.current
    val collapseAt = with(density) { 48.dp.roundToPx() }
    val expandAt = with(density) { 8.dp.roundToPx() }
    // 初值按当前滚动位置算：从编辑器返回并恢复列表位置时，顶栏不会先展开一帧再收起。
    var collapsed by remember { mutableStateOf(scrollPx() > collapseAt) }
    LaunchedEffect(Unit) {
        snapshotFlow { scrollPx() }.collect { value ->
            if (!collapsed && value > collapseAt) {
                collapsed = true
            } else if (collapsed && value <= expandAt) {
                collapsed = false
            }
        }
    }
    return collapsed
}

// ------------------------------------------------------------------ 行级 diff

enum class DiffKind { SAME, ADDED, REMOVED }

data class DiffLine(val kind: DiffKind, val text: String)

/**
 * 一键优化的预览用行级 diff（LCS）。行数过多时退化成「改动行清单」，避免卡主线程。
 * 纯函数，不依赖任何 UI。
 */
fun diffLines(old: String, new: String): List<DiffLine> {
    val a = old.lines()
    val b = new.lines()
    if (a.size.toLong() * b.size.toLong() > 200_000L) {
        val inOld = a.toHashSet()
        val inNew = b.toHashSet()
        val out = mutableListOf<DiffLine>()
        b.forEach { if (it !in inOld) out.add(DiffLine(DiffKind.ADDED, it)) }
        a.forEach { if (it !in inNew) out.add(DiffLine(DiffKind.REMOVED, it)) }
        return out
    }
    val n = a.size
    val m = b.size
    val dp = Array(n + 1) { IntArray(m + 1) }
    for (i in n - 1 downTo 0) {
        for (j in m - 1 downTo 0) {
            dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        }
    }
    val out = ArrayList<DiffLine>(n + m)
    var i = 0
    var j = 0
    while (i < n && j < m) {
        when {
            a[i] == b[j] -> {
                out.add(DiffLine(DiffKind.SAME, a[i]))
                i++
                j++
            }

            dp[i + 1][j] >= dp[i][j + 1] -> {
                out.add(DiffLine(DiffKind.REMOVED, a[i]))
                i++
            }

            else -> {
                out.add(DiffLine(DiffKind.ADDED, b[j]))
                j++
            }
        }
    }
    while (i < n) {
        out.add(DiffLine(DiffKind.REMOVED, a[i]))
        i++
    }
    while (j < m) {
        out.add(DiffLine(DiffKind.ADDED, b[j]))
        j++
    }
    return out
}
