package com.inkspire.muse.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.inkspire.muse.ui.Screen
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.musePressScale
import com.inkspire.muse.ui.theme.palette

/**
 * 悬浮胶囊导航：离底 12dp、高 60dp，外形用 50% 圆角（CircleShape），任何高度下都是全胶囊。
 * 选中态是一块共享的滑动指示器（宽 = 一个 tab、高 48dp、圆角 24dp），随选中 index 平移
 * （320ms / MuseMotion.Move / MuseMotion.Standard）；三个 tab 固定等宽 64dp，图标颜色同曲线过渡。
 *
 * 1.5.0 起 tab 内只留图标：文字交给无障碍语义（role=Tab + selected + contentDescription），
 * 视觉上不再排标签，胶囊因此从 276dp 缩到 204dp，320dp 窄屏也不再贴边。
 */
@Composable
fun MuseFloatingNav(
    current: Screen,
    onSelect: (Screen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = palette()
    val items = remember {
        listOf(
            NavSpec(Screen.Notes, "笔记", Icons.Filled.Create),
            NavSpec(Screen.Todos, "待办", Icons.Filled.CheckCircle),
            NavSpec(Screen.Settings, "设置", Icons.Filled.Settings),
        )
    }
    // 导航只在三个根屏出现；万一其他屏传进来，指示器兜底停在第一个 tab，避免负偏移
    val selectedIndex = items.indexOfFirst { it.screen == current }.coerceAtLeast(0)
    // 共享指示器位移 = 第几个 tab × 统一 tab 宽；和页面 220ms 淡入区分，位置变化用 Move(320ms)
    val indicatorOffset by animateDpAsState(
        targetValue = MuseSize.NavTabWidth * selectedIndex,
        animationSpec = tween(MuseMotion.Move, easing = MuseMotion.Standard),
        label = "navIndicator",
    )
    Box(
        modifier = modifier
            // 浮在内容上的唯一允许阴影：6dp
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(c.navBg)
            .heightIn(min = MuseSize.NavHeight)
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        // 先画指示器再画 tab：指示器在下层，滑到哪个 tab 都垫在它下面
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { androidx.compose.ui.unit.IntOffset(indicatorOffset.roundToPx(), 0) }
                .width(MuseSize.NavTabWidth)
                .height(MuseSize.Touch)
                .clip(RoundedCornerShape(MuseSize.NavItemRadius))
                .background(c.accentContainer),
        )
        Row(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                NavTab(
                    item = item,
                    selected = current == item.screen,
                    onClick = { onSelect(item.screen) },
                )
            }
        }
    }
}

/** 单个 tab：64×48dp 固定触摸区，只画图标；颜色与指示器共用一条 320ms Standard 过渡。 */
@Composable
private fun NavTab(
    item: NavSpec,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = palette()
    val fg by animateColorAsState(
        // 选中图标落在 accentContainer 胶囊上，用 onAccentContainer；未选中次色
        if (selected) c.onAccentContainer else c.textSecondary,
        tween(MuseMotion.Move, easing = MuseMotion.Standard),
        label = "navFg",
    )
    // 选中时微微抬起，和指示器同一时长，滑动到位时刚好收尾
    val emphasis = animateFloatAsState(
        if (selected) 1f else 0f,
        tween(MuseMotion.Move, easing = MuseMotion.Standard),
        label = "navEmphasis",
    )
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .width(MuseSize.NavTabWidth)
            .heightIn(min = MuseSize.Touch)
            .musePressScale(interaction)
            .clickable(
                interactionSource = interaction,
                // 导航反馈交给 press 缩放 + 指示器滑动；这里不再叠一层方形 ripple
                indication = null,
                onClick = onClick,
            )
            .semantics {
                // 整块 tab 当一个无障碍节点：文字不画了，标签只能靠这里的 contentDescription 读出来，
                // 否则 TalkBack 只会念「按钮」。图标自己的 contentDescription 必须为 null，避免读两遍。
                this.role = Role.Tab
                this.selected = selected
                this.contentDescription = item.label
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = fg,
            // 选中放大改走图层：以前动画 fontSize 每帧都要重新排版文本；现在只动绘制层，
            // 不触发重组、不触发测量（emphasis.value 在 lambda 里读，组合期不订阅）。
            modifier = Modifier
                .size(MuseSize.NavIconSize)
                .graphicsLayer {
                    val scale = 1f + 0.04f * emphasis.value
                    scaleX = scale
                    scaleY = scale
                },
        )
    }
}

private data class NavSpec(val screen: Screen, val label: String, val icon: ImageVector)
