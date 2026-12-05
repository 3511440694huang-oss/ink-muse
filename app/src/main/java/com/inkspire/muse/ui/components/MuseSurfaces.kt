package com.inkspire.muse.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.musePressScale
import com.inkspire.muse.ui.theme.palette

/** 24dp 容器卡：底 `container`，**无阴影无描边**，圆角 24，内边距默认 16（Android Chrome）。 */
@Composable
fun MuseCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: androidx.compose.ui.unit.Dp = MuseSize.CardPadding,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = palette()
    Column(
        modifier = modifier
            .fillMaxWidth()
            // 层级只靠页面 ←→ 容器那一档明度差：不再 shadow，也不再画 1dp 描边
            .clip(RoundedCornerShape(MuseSize.ContainerRadius))
            .background(c.container)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/** 一像素分隔线：只留给组外（浮层内部、编辑页），组内用 2dp 缝隙。 */
@Composable
fun MuseDivider(modifier: Modifier = Modifier, insetStart: androidx.compose.ui.unit.Dp = 0.dp) {
    val c = palette()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = insetStart)
            .height(1.dp)
            .background(c.separator),
    )
}

/**
 * 设置行 / 列表行：最小 56dp，左右 16 / 上下 12，左图标 20 + 间距 16，右侧控件。整行可点。
 */
@Composable
fun MuseRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    titleColor: Color? = null,
) {
    val c = palette()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MuseSize.Row)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = MuseSize.PagePadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = title,
                color = titleColor ?: c.textPrimary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                // 设置项标题 / 清单名 / 待办标题在这里都是唯一展示位：两行再省略，不要一行切掉
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/**
 * Android Chrome 开关：轨道 52×32、滑块直径 24、行程 20（左边缘 4 → 右 24），120ms 过渡；
 * 关 = switchTrack 轨道 + thumb 滑块，开 = accent 轨道 + onAccent 滑块；外层 48dp toggleable 热区。
 */
@Composable
fun MuseSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = palette()
    val t by animateFloatAsState(if (checked) 1f else 0f, tween(MuseMotion.Toggle, easing = MuseMotion.Standard), label = "switch")
    val trackColor by animateColorAsState(
        if (checked) c.accent else c.switchTrack,
        tween(MuseMotion.Toggle),
        label = "track",
    )
    val thumbColor by animateColorAsState(
        if (checked) c.onAccent else c.thumb,
        tween(MuseMotion.Toggle),
        label = "thumb",
    )
    Box(
        modifier = modifier
            // 命中区不小于 48dp；视觉轨道 52×32 比热区宽，宽度靠 widthIn 下限放开
            .widthIn(min = MuseSize.Touch)
            .heightIn(min = MuseSize.Touch)
            // 禁用态整体变淡（包括滑块与轨道），而不是只改一个颜色，读起来一眼就知道点不动
            .alpha(if (enabled) 1f else 0.38f)
            // toggleable 而不是 clickable：TalkBack 会读成「开关，开/关」，点按语义也对
            .toggleable(
                value = checked,
                role = Role.Switch,
                enabled = enabled,
            ) { onCheckedChange(it) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(width = 52.dp, height = 32.dp)) {
            val r = size.height / 2
            drawRoundRect(
                color = trackColor,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                size = Size(size.width, size.height),
            )
            // 滑块 24：左缘 4 → 右缘 24，圆心 16 → 36，行程 20
            val thumbR = 12.dp.toPx()
            val travel = 20.dp.toPx()
            val cx = 16.dp.toPx() + travel * t
            drawCircle(color = thumbColor, radius = thumbR, center = Offset(cx, r))
        }
    }
}

/**
 * 筛选胶囊：视觉 48dp 高全圆 + 48dp 热区，左右 16，文字 14/20 Medium，图标 18（leading 槽）。
 * 选中 = accentContainer 底 + onAccentContainer 字；未选中 = card 底 + 次色字。
 */
@Composable
fun MuseFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    /** 置灰且不可点（例如 AI 关闭时的「思考深度」）。文案不变，只降透明度和命中。 */
    enabled: Boolean = true,
) {
    val c = palette()
    val interaction = remember { MutableInteractionSource() }
    val isSelected = selected
    // 选中/取消统一走 Select(180ms)：比原来的 160ms 稍慢一点，颜色变化能看清
    val bg by animateColorAsState(
        if (selected) c.accentContainer else c.card,
        tween(MuseMotion.Select, easing = MuseMotion.Standard),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        if (selected) c.onAccentContainer else c.textSecondary,
        tween(MuseMotion.Select, easing = MuseMotion.Standard),
        label = "chipFg",
    )
    Box(
        modifier = modifier
            // 命中区按 48dp 算；视觉胶囊同样 48dp 高
            .heightIn(min = MuseSize.Touch)
            .alpha(if (enabled) 1f else 0.45f)
            .musePressScale(interaction)
            .clip(RoundedCornerShape(MuseSize.PillRadius))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            // 选中态要有语义：否则 TalkBack 只念「自动，按钮」，读不出单选里选中的是哪一档。
            // 只补 selected，不换成 selectable（会和上面的 clickable 重复注册点击，读两遍「点按」）。
            // 用别名赋值，避免 lambda 里同名标识符在「接收者属性 / 函数参数」之间产生歧义
            .semantics { this.selected = isSelected },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                // 长分类名不把一行撑爆：chip 最宽 240dp，两行后再省略
                .widthIn(max = 240.dp)
                .heightIn(min = MuseSize.Touch)
                .clip(RoundedCornerShape(MuseSize.PillRadius))
                .background(bg)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = fg,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 空态：居中图标 + 一句人话 + 可选主按钮。 */
@Composable
fun MuseEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val c = palette()
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = c.textSecondary.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(14.dp))
        }
        Text(
            text = title,
            color = c.textPrimary,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Medium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = description,
                color = c.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            action()
        }
    }
}

/** 极简 AI 星标（自绘，不依赖图标库）：注意与「一键优化」按钮共用。 */
@Composable
fun SparkIcon(tint: Color, modifier: Modifier = Modifier, filled: Boolean = true) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.5f, h * 0.03f)
            cubicTo(w * 0.56f, h * 0.34f, w * 0.66f, h * 0.44f, w * 0.97f, h * 0.5f)
            cubicTo(w * 0.66f, h * 0.56f, w * 0.56f, h * 0.66f, w * 0.5f, h * 0.97f)
            cubicTo(w * 0.44f, h * 0.66f, w * 0.34f, h * 0.56f, w * 0.03f, h * 0.5f)
            cubicTo(w * 0.34f, h * 0.44f, w * 0.44f, h * 0.34f, w * 0.5f, h * 0.03f)
            close()
        }
        if (filled) drawPath(p, tint) else drawPath(p, tint, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
