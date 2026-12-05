package com.inkspire.muse.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.musePressScale
import com.inkspire.muse.ui.theme.palette

// ------------------------------------------------------------------ 顶栏

/**
 * 56dp 顶栏：左返回（可选）+ 标题 + 右侧动作。Android Chrome 口径：
 * 标题 22/28 Medium、非居中、左对齐；左返回与右动作 48dp 热区、图标 24dp；
 * 标题左缘固定 60dp（容器 4 + 返回 48 + 间距 8）。
 *
 * 高度只给下限：标题/副标题在 320dp + 大字号下换到第二行时，让整条顶栏长高，
 * 而不是把字裁掉（原来写死 56dp，副标题两行时会被切一半）。
 */
@Composable
fun MuseTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val c = palette()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.TopBar)
            // 容器左右 4dp：返回热区 48dp 贴边，标题左缘 = 4 + 48 + 8 = 60
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            MuseIconButton(onClick = onBack, contentDescription = "返回") {
                Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(8.dp))
        } else {
            // 无返回时不放 48dp 空热区：标题左缘落在 16dp，与页面正文对齐
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = c.textPrimary,
                style = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
                // 标题是这一屏的唯一入口文字，最多两行再省略，不在一行里硬切
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    // 副标题常是「默认：某个很长的供应商名」「关联笔记的标题」——只在这里出现一次
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing() else Spacer(Modifier.width(8.dp))
    }
}

/**
 * 可随滚动收起的头部容器。收起 460ms（用户口径：宁慢勿快），展开 300ms。
 * 用法：由列表页把 [collapsed] 交给顶栏 wrapper，滚动阈值见 [rememberCollapseState]。
 */
@Composable
fun MuseCollapsibleHeader(
    collapsed: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = !collapsed,
        enter = expandVertically(animationSpec = tween(300, easing = MuseMotion.Standard)) +
            slideInVertically(animationSpec = tween(300, easing = MuseMotion.Standard)) { -it / 3 } +
            fadeIn(animationSpec = tween(200)),
        exit = shrinkVertically(animationSpec = tween(MuseMotion.Collapse, easing = MuseMotion.Standard)) +
            slideOutVertically(animationSpec = tween(MuseMotion.Collapse, easing = MuseMotion.Standard)) { -it / 3 } +
            fadeOut(animationSpec = tween(320)),
        modifier = modifier,
    ) {
        content()
    }
}

/** 分节标题：14/20 Medium 次色字；左缘 32（= 页面 16 + 行内 16）、上 26 / 下 16。 */
@Composable
fun MuseSectionHeader(text: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    val c = palette()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = MuseSize.SectionInset,
                end = MuseSize.PagePadding,
                top = MuseSize.SectionTop,
                bottom = MuseSize.SectionBottom,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = c.textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

// ------------------------------------------------------------------ 搜索框

/** 胶囊搜索框：单入口（不放独立搜索按钮），48dp 高全圆，底 `card`，图标 20，输入 16/24。 */
@Composable
fun MuseSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索笔记、待办",
    autoFocus: Boolean = false,
    onSearch: (() -> Unit)? = null,
) {
    val c = palette()
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            // 等页面转场（300ms）稳定后再弹键盘，避免首帧 IME resize 和进场动画打架
            kotlinx.coroutines.delay(320)
            runCatching { focus.requestFocus() }
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 固定 48dp 而不是 heightIn(min)：清除按钮/输入内容出现时，
            // 行高不再 44 ↔ 56 来回跳（清空按钮命中区 48dp，正好落在行内）
            .height(MuseSize.Touch)
            .clip(RoundedCornerShape(MuseSize.PillRadius))
            .background(c.card)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, color = c.textSecondary, fontSize = 16.sp, lineHeight = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        }
        if (value.isNotEmpty()) {
            MuseIconButton(onClick = { onValueChange("") }, contentDescription = "清空", size = MuseSize.Touch) {
                Icon(Icons.Filled.Clear, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ 按钮

/**
 * Android Chrome 按钮：视觉 40dp 全圆（胶囊），命中区 48dp（上下各 4dp 透明外扩）。
 * primary = accent / onAccent；次级 = tonal（accentContainer / onAccentContainer，**无描边**）；
 * 禁用 = separator 底 + 38% 次色字。文案 14/20 Medium，最多两行。
 */
@Composable
fun MuseButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val c = palette()
    val interaction = remember { MutableInteractionSource() }
    val bg = when {
        !enabled -> c.separator
        primary -> c.accent
        else -> c.accentContainer
    }
    val fg = when {
        !enabled -> c.textSecondary.copy(alpha = 0.38f)
        primary -> c.onAccent
        else -> c.onAccentContainer
    }
    Row(
        modifier = modifier
            // 命中区 48dp；视觉胶囊 40dp = 48 - 上下各 4dp 透明外扩
            .heightIn(min = MuseSize.Touch)
            .musePressScale(interaction)
            .clip(RoundedCornerShape(MuseSize.PillRadius))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(vertical = 4.dp)
            .background(bg, RoundedCornerShape(MuseSize.PillRadius))
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = fg,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            // 按钮文案只在这里出现一次：窄屏（320dp）+ 大字号时折成两行，不要一行省略掉后半句
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 图标按钮：命中区不小于 48dp，视觉图标由 content 自己决定（20dp 左右）。 */
@Composable
fun MuseIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    size: androidx.compose.ui.unit.Dp = MuseSize.Touch,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val label = contentDescription
    // 命中区至少 48dp：调用方传 32/40dp 时只放大可点区域，图标本身仍由 content 决定大小
    val hitSize = size.coerceAtLeast(MuseSize.Touch)
    Box(
        modifier = modifier
            // 宽度只给下限而不是固定 size：图标按钮里塞文字（「默认」「关联」「删除」）时
            // 外框要能跟着文字变宽，大字号下才不会把最后一个字裁掉
            .widthIn(min = hitSize)
            .heightIn(min = hitSize)
            .musePressScale(interaction)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                // 恢复默认 ripple：之前 indication=null，图标按钮按下去毫无反馈
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                if (!label.isNullOrBlank()) this.contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

// ------------------------------------------------------------------ 其它

/** 短标签（分类/日期/字数）：12/16 胶囊，`card` 底 + 次色字；48dp 触摸外框由调用方按需包。 */
@Composable
fun MuseTag(text: String, modifier: Modifier = Modifier, tint: Color? = null) {
    val c = palette()
    Text(
        text = text,
        color = tint ?: c.textSecondary,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        // 分类名可能很长，但它是这条标签唯一的展示位：允许折两行，不在一行里切掉
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(MuseSize.PillRadius))
            // 行卡底就是 c.card：chip 再用 card 会「同色不可见」。用页面色挖一个浅槽，
            // 亮色是白胶囊、暗色是深胶囊，两种主题都能看出这是一枚标签。
            .background(c.page)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** 56dp 底座：新建入口。 */
@Composable
fun MuseFab(onClick: () -> Unit, modifier: Modifier = Modifier, contentDescription: String = "新建") {
    val c = palette()
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(MuseSize.Fab)
            // 压在 shadow 之前：阴影一起缩，不会出现「按钮缩了、投影还在原位」
            .musePressScale(interaction)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(c.accent)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Add, contentDescription = contentDescription, tint = c.onAccent, modifier = Modifier.size(26.dp))
    }
}

/** 空心勾选圈：待办条目左侧，视觉 22dp、触摸 48dp。 */
@Composable
fun MuseCheckCircle(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = palette()
    val progress by animateFloatAsState(if (checked) 1f else 0f, tween(MuseMotion.Toggle, easing = MuseMotion.Standard), label = "check")
    Box(
        modifier = modifier
            .size(MuseSize.Touch)
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(22.dp)) {
            val stroke = 1.8.dp.toPx()
            if (progress < 0.02f) {
                drawCircle(color = c.textSecondary.copy(alpha = 0.55f), radius = size.minDimension / 2 - stroke / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            } else {
                drawCircle(color = c.accent, radius = size.minDimension / 2, alpha = progress)
                val p = androidx.compose.ui.graphics.Path()
                val w = size.width
                val h = size.height
                p.moveTo(w * 0.28f, h * 0.52f)
                p.lineTo(w * 0.44f, h * 0.68f)
                p.lineTo(w * 0.74f, h * 0.34f)
                drawPath(
                    path = p,
                    color = c.onAccent,
                    alpha = progress,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round),
                )
            }
        }
    }
}
