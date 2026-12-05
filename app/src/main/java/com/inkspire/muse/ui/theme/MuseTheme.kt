package com.inkspire.muse.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 墨语设计令牌 —— **Android Chrome 移动分支**（chrome://settings 真机 385dp 量测）。
 *
 * 与 1.6.0 的差别：1.6.0 套的是桌面 WebUI（13px 正文 / 8dp 卡 / elevation 分层），
 * 那是给 680px 宽桌面的；手机上要被认成「手机 Chrome」，必须换成本分支：
 * 16sp 正文 / 组外 16、组内 4 / 2dp 缝隙 / 无边框无阴影，层级只靠表面明度台阶。
 *
 * 铁律：一套页面只用一个 accent；行卡不加 border/shadow；字阶只有 22/16/14/12。
 */
object MuseTokens {
    // ---------------- 亮色（GM3 baseline neutral 阶梯，页面白 + 卡片一档灰）
    val PageBg = Color(0xFFFFFFFF)
    val CardBg = Color(0xFFF2F2F2)
    val ContainerBg = Color(0xFFF2F2F2)
    val ContainerLowBg = Color(0xFFF7F7F7)
    val SearchBg = Color(0xFFF2F2F2)
    val TextPrimary = Color(0xFF1F1F1F)
    val TextSecondary = Color(0xFF444746)
    val Primary = Color(0xFF0B57D0)
    val OnPrimary = Color(0xFFFFFFFF)
    val PrimaryContainer = Color(0xFFD3E3FD)
    val OnPrimaryContainer = Color(0xFF041E49)
    val Danger = Color(0xFFB3261E)
    val Separator = Color(0x0F000000)
    val Hover = Color(0x141F1F1F)
    val SelectedBg = PrimaryContainer
    val SelectedText = OnPrimaryContainer
    val NavBg = Color(0xFFFFFFFF)
    val SwitchTrack = Color(0xFF757575)
    val Thumb = Color(0xFFFFFFFF)

    // ---------------- 暗色（source: color_palette.xml baseline_neutral_10 /
    // semantic_colors_non_adaptive.xml default_bg_color_secondary_dark；不是 #202124/#292A2D）
    val PageBgDark = Color(0xFF1F1F1F)
    val CardBgDark = Color(0xFF28282A)
    val ContainerBgDark = Color(0xFF1E1F20)
    val ContainerLowBgDark = Color(0xFF1B1B1B)
    val SearchBgDark = Color(0xFF28282A)
    val TextPrimaryDark = Color(0xFFE3E3E3)
    val TextSecondaryDark = Color(0xFFC4C7C5)
    val PrimaryDark = Color(0xFFA8C7FA)
    val OnPrimaryDark = Color(0xFF062E6F)
    val PrimaryContainerDark = Color(0xFF0842A0)
    val OnPrimaryContainerDark = Color(0xFFD3E3FD)
    val DangerDark = Color(0xFFF2B8B5)
    val SeparatorDark = Color(0x1AFFFFFF)
    val HoverDark = Color(0x1AFDFCFB)
    val SelectedBgDark = PrimaryContainerDark
    val SelectedTextDark = OnPrimaryContainerDark
    val NavBgDark = Color(0xFF28282A)
    val SwitchTrackDark = Color(0xFF757575)
    val ThumbDark = Color(0xFFE3E3E3)
}

/** 语义色板：给业务层统一取色，避免各页面自己写 Color(0xFF...)。 */
data class MusePalette(
    val page: Color,
    val card: Color,
    val container: Color,
    val containerLow: Color,
    val searchField: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val danger: Color,
    val separator: Color,
    val hover: Color,
    val selectedBg: Color,
    val selectedText: Color,
    val navBg: Color,
    val switchTrack: Color,
    val thumb: Color,
    val isDark: Boolean,
)

private val LightPalette = MusePalette(
    page = MuseTokens.PageBg,
    card = MuseTokens.CardBg,
    container = MuseTokens.ContainerBg,
    containerLow = MuseTokens.ContainerLowBg,
    searchField = MuseTokens.SearchBg,
    textPrimary = MuseTokens.TextPrimary,
    textSecondary = MuseTokens.TextSecondary,
    accent = MuseTokens.Primary,
    onAccent = MuseTokens.OnPrimary,
    accentContainer = MuseTokens.PrimaryContainer,
    onAccentContainer = MuseTokens.OnPrimaryContainer,
    danger = MuseTokens.Danger,
    separator = MuseTokens.Separator,
    hover = MuseTokens.Hover,
    selectedBg = MuseTokens.SelectedBg,
    selectedText = MuseTokens.SelectedText,
    navBg = MuseTokens.NavBg,
    switchTrack = MuseTokens.SwitchTrack,
    thumb = MuseTokens.Thumb,
    isDark = false,
)

private val DarkPalette = MusePalette(
    page = MuseTokens.PageBgDark,
    card = MuseTokens.CardBgDark,
    container = MuseTokens.ContainerBgDark,
    containerLow = MuseTokens.ContainerLowBgDark,
    searchField = MuseTokens.SearchBgDark,
    textPrimary = MuseTokens.TextPrimaryDark,
    textSecondary = MuseTokens.TextSecondaryDark,
    accent = MuseTokens.PrimaryDark,
    onAccent = MuseTokens.OnPrimaryDark,
    accentContainer = MuseTokens.PrimaryContainerDark,
    onAccentContainer = MuseTokens.OnPrimaryContainerDark,
    danger = MuseTokens.DangerDark,
    separator = MuseTokens.SeparatorDark,
    hover = MuseTokens.HoverDark,
    selectedBg = MuseTokens.SelectedBgDark,
    selectedText = MuseTokens.SelectedTextDark,
    navBg = MuseTokens.NavBgDark,
    switchTrack = MuseTokens.SwitchTrackDark,
    thumb = MuseTokens.ThumbDark,
    isDark = true,
)

val LocalMusePalette = staticCompositionLocalOf { LightPalette }

private val LightColors = lightColorScheme(
    primary = MuseTokens.Primary,
    onPrimary = MuseTokens.OnPrimary,
    primaryContainer = MuseTokens.PrimaryContainer,
    onPrimaryContainer = MuseTokens.OnPrimaryContainer,
    background = MuseTokens.PageBg,
    onBackground = MuseTokens.TextPrimary,
    surface = MuseTokens.CardBg,
    onSurface = MuseTokens.TextPrimary,
    surfaceVariant = MuseTokens.SearchBg,
    onSurfaceVariant = MuseTokens.TextSecondary,
    outline = Color(0xFF747775),
    outlineVariant = MuseTokens.Separator,
    error = MuseTokens.Danger,
)

private val DarkColors = darkColorScheme(
    primary = MuseTokens.PrimaryDark,
    onPrimary = MuseTokens.OnPrimaryDark,
    primaryContainer = MuseTokens.PrimaryContainerDark,
    onPrimaryContainer = MuseTokens.OnPrimaryContainerDark,
    background = MuseTokens.PageBgDark,
    onBackground = MuseTokens.TextPrimaryDark,
    surface = MuseTokens.CardBgDark,
    onSurface = MuseTokens.TextPrimaryDark,
    surfaceVariant = MuseTokens.SearchBgDark,
    onSurfaceVariant = MuseTokens.TextSecondaryDark,
    outline = Color(0xFF8E918F),
    outlineVariant = MuseTokens.SeparatorDark,
    error = MuseTokens.DangerDark,
)

/**
 * Android Chrome 字阶：**22 / 16 / 14 / 12**，字重只有 400 与 500。
 * 22 只给顶栏/浮层标题；16 是正文（1.6.0 的 13–14sp 在 385dp 宽下会被认成网页缩略）。
 */
private val MuseTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.2.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.2.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
)

private val MuseShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    // material3 1.2.0 的 AlertDialog（DialogTokens.ContainerShape）与 BottomSheetDefaults.ExpandedShape
    // 都直接取 extraLarge。Android Chrome 的容器圆角是 24dp：再大就会把浮层标题啃进圆角缺口。
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun MuseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val target = if (darkTheme) DarkPalette else LightPalette
    // 语义色统一 220ms 过渡：日夜切换时整棵树是渐变，不是硬切。
    val spec = tween<Color>(durationMillis = MuseMotion.Page, easing = MuseMotion.Standard)
    val page by animateColorAsState(target.page, spec, label = "palette.page")
    val card by animateColorAsState(target.card, spec, label = "palette.card")
    val container by animateColorAsState(target.container, spec, label = "palette.container")
    val containerLow by animateColorAsState(target.containerLow, spec, label = "palette.containerLow")
    val searchField by animateColorAsState(target.searchField, spec, label = "palette.searchField")
    val textPrimary by animateColorAsState(target.textPrimary, spec, label = "palette.textPrimary")
    val textSecondary by animateColorAsState(target.textSecondary, spec, label = "palette.textSecondary")
    val accent by animateColorAsState(target.accent, spec, label = "palette.accent")
    val onAccent by animateColorAsState(target.onAccent, spec, label = "palette.onAccent")
    val accentContainer by animateColorAsState(target.accentContainer, spec, label = "palette.accentContainer")
    val onAccentContainer by animateColorAsState(target.onAccentContainer, spec, label = "palette.onAccentContainer")
    val danger by animateColorAsState(target.danger, spec, label = "palette.danger")
    val separator by animateColorAsState(target.separator, spec, label = "palette.separator")
    val hover by animateColorAsState(target.hover, spec, label = "palette.hover")
    val selectedBg by animateColorAsState(target.selectedBg, spec, label = "palette.selectedBg")
    val selectedText by animateColorAsState(target.selectedText, spec, label = "palette.selectedText")
    val navBg by animateColorAsState(target.navBg, spec, label = "palette.navBg")
    val switchTrack by animateColorAsState(target.switchTrack, spec, label = "palette.switchTrack")
    val thumb by animateColorAsState(target.thumb, spec, label = "palette.thumb")

    // isDark 不过渡：页面分支、状态栏图标靠它判断，必须立即生效；渐变的只有颜色本身。
    val palette = MusePalette(
        page = page,
        card = card,
        container = container,
        containerLow = containerLow,
        searchField = searchField,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        accent = accent,
        onAccent = onAccent,
        accentContainer = accentContainer,
        onAccentContainer = onAccentContainer,
        danger = danger,
        separator = separator,
        hover = hover,
        selectedBg = selectedBg,
        selectedText = selectedText,
        navBg = navBg,
        switchTrack = switchTrack,
        thumb = thumb,
        isDark = darkTheme,
    )
    CompositionLocalProvider(LocalMusePalette provides palette) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = MuseTypography,
            shapes = MuseShapes,
            content = content,
        )
    }
}

/** 便捷取色：`palette().accent`。 */
@Composable
fun palette(): MusePalette = LocalMusePalette.current
