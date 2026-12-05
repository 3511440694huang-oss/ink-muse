package com.inkspire.muse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

/**
 * 列表组 —— Android Chrome 的核心形态：一列行卡，**组外 16 / 组内 4 圆角**，
 * 卡与卡之间是 **2dp 页面色缝隙**（不是 1px 分隔线，也不是 8dp margin），
 * 组内不画 border、不加 shadow，层级只靠页面 ←→ 卡片那一档明度差。
 *
 * 为什么不用「一个大卡包住若干行 + 分隔线」：那是桌面 WebUI 的做法（680px 宽、1px 线）。
 * 手机上每行各自成卡、缝隙透出页底，才和系统设置页并排看是同一个东西。
 */

/**
 * 按位置算圆角：第一个只圆上面两角，最后一个只圆下面两角，中间与单个只有 4 / 16。
 * 由调用方给出 index 与 count（LazyColumn 里就是 `itemsIndexed` 的下标和 size）。
 */
fun groupShape(index: Int, count: Int): Shape {
    val outer = MuseSize.GroupRadius
    val inner = MuseSize.GroupInnerRadius
    if (count <= 1) return RoundedCornerShape(outer)
    return when (index.coerceIn(0, count - 1)) {
        0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

/**
 * 组内一行卡。
 *
 * 用法（长列表）：
 * ```
 * LazyColumn(verticalArrangement = Arrangement.spacedBy(MuseSize.GroupGap)) {
 *     itemsIndexed(notes) { i, note -> MuseGroupItem(i, notes.size) { NoteRow(note) } }
 * }
 * ```
 * 用法（静态组）：`MuseGroupColumn { MuseGroupItem(0, 2) { … }; MuseGroupItem(1, 2) { … } }`
 *
 * 注意：默认不给内边距 —— [MuseRow] 自己带 `padding(horizontal = 16, vertical = 12)`，
 * 自定义行请显式传 `contentPadding`，别再套一层 [MuseCard]。
 */
@Composable
fun MuseGroupItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = MuseSize.Row,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = palette()
    val shape = groupShape(index, count)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .background(c.card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/** 组内行之间的 2dp 缝隙容器：静态分组用它包 [MuseGroupItem]。 */
@Composable
fun MuseGroupColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MuseSize.GroupGap),
        content = content,
    )
}
