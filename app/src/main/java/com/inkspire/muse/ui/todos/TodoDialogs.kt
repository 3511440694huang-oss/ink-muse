package com.inkspire.muse.ui.todos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

/** 单行重命名对话框（清单 / 分类共用形态）。 */
@Composable
fun TodoRenameDialog(
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = palette()
    var text by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MuseSize.ContainerRadius))
                .background(c.card)
                // 内容可滚动：长清单名 + 大字体会把对话框顶出屏幕
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(
                text = "重命名",
                color = c.textPrimary,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MuseSize.Touch)
                    .clip(RoundedCornerShape(MuseSize.GroupRadius))
                    // 对话框底是 card，输入框用 page 才有那一档明度差（无描边无阴影）
                    .background(c.page)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                    cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.width(0.dp))
                MuseButton(text = "取消", primary = false, onClick = onDismiss, modifier = Modifier.weight(1f))
                MuseButton(
                    text = "保存",
                    onClick = {
                        if (text.isNotBlank()) onConfirm(text.trim()) else onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 二次确认对话框（删除类操作用）。 */
@Composable
fun TodoConfirmDialog(
    title: String,
    body: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = palette()
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MuseSize.ContainerRadius))
                .background(c.card)
                // 正文可滚动：长清单名/长提示不再把确认按钮顶出屏幕
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(
                text = title,
                color = c.textPrimary,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = body,
                color = c.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                MuseButton(text = "取消", primary = false, onClick = onDismiss, modifier = Modifier.weight(1f))
                MuseButton(
                    text = confirmText,
                    onClick = onConfirm,
                    // 这里原来还挂了 Modifier.clickable { }（空 lambda），会抢走确认按钮的点击
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
