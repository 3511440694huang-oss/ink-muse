package com.inkspire.muse.ui.ai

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCard
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

/**
 * AI 三屏共用的小件：单行/多行表单输入、确认对话框。
 * 与 Android Chrome 口径一致：标签 12sp 在上，输入底 24dp 容器、无描边，单行 48dp 触摸高，正文 16/24。
 */
@Composable
fun AiField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    supporting: String? = null,
    supportingColor: androidx.compose.ui.graphics.Color? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** 尾部动作槽宽度：固定后「获取 / 加载 / 选择」切换时输入框不会左右跳。 */
    trailingWidth: androidx.compose.ui.unit.Dp = MuseSize.Touch,
) {
    val c = palette()
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = c.textSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MuseSize.ContainerRadius))
                .background(c.card)
                // 单行固定 48dp：正文 16/24 在 48 里垂直居中（尾槽本身也是 48dp 热区）
                .heightIn(min = MuseSize.Touch)
                .padding(horizontal = 16.dp, vertical = if (singleLine) 0.dp else 12.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = c.textSecondary.copy(alpha = 0.55f),
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        maxLines = if (singleLine) 1 else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    minLines = minLines,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    visualTransformation = visualTransformation,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(4.dp))
                // 固定宽度尾槽：右侧内容（文字动作 / 16dp 进度）多宽都不改变输入区宽度
                Box(
                    modifier = Modifier
                        .width(trailingWidth)
                        .heightIn(min = MuseSize.Touch),
                    contentAlignment = Alignment.Center,
                ) {
                    trailing()
                }
            }
        }
        if (!supporting.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = supporting,
                color = supportingColor ?: c.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 48dp 文字的次要动作（对话框左侧取消、回答下方复制）。 */
@Composable
fun AiTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color? = null,
    fontSize: Int = 14,
) {
    val c = palette()
    Box(
        modifier = modifier
            .heightIn(min = MuseSize.Touch)
            .clip(RoundedCornerShape(MuseSize.PillRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color ?: c.accent,
            fontSize = fontSize.sp,
            lineHeight = if (fontSize <= 12) 16.sp else 20.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 破坏性操作前的确认（删除供应商等）。 */
@Composable
fun AiConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = palette()
    Dialog(onDismissRequest = onDismiss) {
        MuseCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                color = c.textPrimary,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                color = c.textSecondary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AiTextAction(text = "取消", onClick = onDismiss, color = c.textSecondary)
                Spacer(Modifier.width(8.dp))
                MuseButton(text = confirmText, onClick = onConfirm)
            }
        }
    }
}

/** 一行灰底说明（AI 未就绪、安全提示）。 */
@Composable
fun AiNotice(text: String, modifier: Modifier = Modifier, tint: androidx.compose.ui.graphics.Color? = null) {
    val c = palette()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MuseSize.GroupRadius))
            .background(c.card)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = tint ?: c.textSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 一行状态文案（编辑器底部 hint、对话末尾的错误行共用）：
 * 12sp 短句、不抢焦点；传 background 时自带 16dp 圆角底，用于浮在正文上的提示条。
 */
@Composable
fun AiStatusLine(
    text: String,
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color? = null,
    background: androidx.compose.ui.graphics.Color? = null,
    fontSize: Int = 12,
) {
    val c = palette()
    val hasBg = background != null
    Text(
        text = text,
        color = tint ?: c.textSecondary,
        fontSize = fontSize.sp,
        lineHeight = if (fontSize <= 12) 16.sp else 20.sp,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MuseSize.GroupRadius))
            .then(if (background != null) Modifier.background(background) else Modifier)
            .padding(
                horizontal = if (hasBg) 16.dp else 0.dp,
                vertical = if (hasBg) 12.dp else 0.dp,
            ),
    )
}
