package com.inkspire.muse.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * 动效令牌。用户口径：任何位置变化都要「过渡过去」不要瞬移；收起动画宁慢勿快（460ms 起）；
 * 不要「一动就收」（需要滚动阈值滞回）。1.7.0 不改节奏，只改外形。
 */
object MuseMotion {
    /** Chromium 标准曲线 cubic-bezier(.2, 0, 0, 1) */
    val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Decelerate: Easing = CubicBezierEasing(0f, 0f, 0f, 1f)
    val Accelerate: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    /** 开关/勾选：Android Chrome 开关 120ms；80ms 短到看不出中间态。 */
    const val Toggle = 120
    /** 按压回弹：按下缩小的第一段要快，松手回弹同一规格，手感才「跟手」。 */
    const val Press = 90
    /** 选中/取消选中：chip 底色、文字色、tab 强调色，180ms 内收尾。 */
    const val Select = 180
    /** 内容出现/退场：浮层内容、列表项、局部面板的进出。 */
    const val Content = 240
    /** 轻量状态变化（勾、进度这类不涉及位置的小过渡） */
    const val Micro = 120
    /** 页面切换、弹层 */
    const val Page = 220
    /** 列表项进入 */
    const val Enter = 260
    /** 位置变化（重排、排序切换、标签选中） */
    const val Move = 320
    /** 顶栏收起 */
    const val Collapse = 460

    fun <T> spec(duration: Int = Page): androidx.compose.animation.core.TweenSpec<T> =
        tween(durationMillis = duration, easing = Standard)

    /** 列表重排动画规格：与全局曲线统一，重排和别的位置过渡看起来是同一套语言。 */
    fun moveSpec(): androidx.compose.animation.core.FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        tween(durationMillis = Move, easing = Standard)
}

/**
 * 通用按压反馈：按下缩到 [pressedScale]，松手回 1，[MuseMotion.Press] 内跑完。
 *
 * 用法：和 clickable/toggleable 共用同一个 [interactionSource]，否则收不到按压事件。
 *
 * 为什么这么写：
 * - `scale` 在 graphicsLayer 的 lambda 里读，缩放只让绘制图层失效，不触发重组、不触发测量；
 * - 缩放是图层变换，不参与 measure/layout，兄弟节点位置不变（列表不会因为按压抖一下）；
 * - 代价：图层会把指针坐标一起反向变换，按住缩到 0.97 时 48dp 热区约缩到 46.6dp，
 *   手指落在最外圈约 0.7dp 内松手会被判成「出界」而取消点击。实际感知不到；
 *   若某处热区本来就紧张，把 musePressScale 放到 clickable 内层即可换回全尺寸命中。
 */
@Composable
fun Modifier.musePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.97f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = tween(durationMillis = MuseMotion.Press, easing = MuseMotion.Standard),
        label = "musePressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 统一尺寸 —— Android Chrome 移动分支（385dp 量测）。
 *
 * 相对 1.6.0 的关键变化：
 * - 圆角从「全部 8dp」拆成四档：**组外 16 / 组内 4 / 容器 24 / 全圆**；
 * - 卡与卡之间是 **2dp 页面色缝隙**，不是 8dp margin，也不是 1px 分隔线；
 * - 行高 56（单行）/ 69（双行）/ 77（分节首行）；
 * - 热区下限仍然是 48dp（视觉再小也不许小）。
 */
object MuseSize {
    val Touch = 48.dp
    val TopBar = 56.dp

    /** 单行卡（Android Chrome：隐私与安全这类实测 56.3） */
    val Row = 56.dp
    /** 双行卡（16sp/24 + 14sp/20 + 上下各 12） */
    val RowDouble = 69.dp
    /** 分节第一张（69 + 8，内容仍居中） */
    val RowFirst = 77.dp
    val RowAccount = 80.dp
    val RowIcon = 58.dp

    /** 列表组四档圆角：组首/组尾 16，内部 4 */
    val GroupRadius = 16.dp
    val GroupInnerRadius = 4.dp
    /** 组内缝隙：页面底色透出来，不是分隔线 */
    val GroupGap = 2.dp
    /** 24dp 容器卡（原 MuseCard）、浮层顶圆角 */
    val ContainerRadius = 24.dp

    /** 兼容旧调用：8dp 圆角只留给 Material 内部件（对话框内部行等），列表卡一律用 GroupRadius */
    val CardRadius = 8.dp
    val PillRadius = 100.dp
    val TileRadius = ContainerRadius

    val CardPadding = 16.dp
    /** 非分组场景的卡间距（chip 行、卡片堆叠）；分组列表用 GroupGap */
    val CardGap = 8.dp
    val PagePadding = 16.dp
    /** 分节标题左缘 = 页面 16 + 行内 16，与行文字对齐 */
    val SectionInset = PagePadding + 16.dp
    val SectionTop = 26.dp
    val SectionBottom = 16.dp

    /** 悬浮导航高度：48dp 触摸区 + 上下各 6dp 内边距，外形为全胶囊 */
    val NavHeight = 60.dp
    val NavInset = 12.dp
    /**
     * 导航 tab 统一宽度。只留图标后不再需要挤下 2 字标签，88dp 收到 64dp：
     * 三个 tab 的胶囊总宽 = 64×3 + 左右内边距 12 = 204dp，320dp 窄屏仍居中不溢出。
     */
    val NavTabWidth = 64.dp
    /** 导航图标视觉尺寸：24dp 是 Material 图标在 48dp 触摸区里的标准观感 */
    val NavIconSize = 24.dp
    /** 选中指示器圆角：48dp 高时正好是 24dp 半高的胶囊 */
    val NavItemRadius = 24.dp
    val Fab = 56.dp
    /** root 屏列表底部预留（悬浮导航 + 安全区） */
    val RootBottomPadding = 104.dp
}
