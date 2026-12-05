package com.inkspire.muse.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.BuildConfig
import com.inkspire.muse.R
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.components.MuseCard
import com.inkspire.muse.ui.components.MuseTag
import com.inkspire.muse.ui.components.MuseTopBar
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(nav: MuseNavigator) {
    val c = palette()
    Box(modifier = Modifier.fillMaxSize().background(c.page)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 顶栏是 statusBar+56 的浮层（overlay），内容自己补 statusBar inset，否则首行被压住；
                // 底部补导航栏 inset，最后一张卡片不会贴到手势条/三键导航下面。
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    top = MuseSize.TopBar + 8.dp,
                    start = MuseSize.PagePadding,
                    end = MuseSize.PagePadding,
                    bottom = 40.dp,
                ),
        ) {
            // 顶部品牌块：24dp 容器卡，靠明度差和页面分开，不加阴影/描边
            MuseCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.mipmap.ic_launcher),
                        contentDescription = null,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(MuseSize.GroupRadius)),
                    )
                    // weight：320dp + 大字号时「ink-muse · 版本 x.y.z」宁可折行，也不被 56dp 图标顶出屏幕
                    Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(
                            text = "墨语",
                            color = c.textPrimary,
                            fontSize = 22.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "ink-muse · 版本 ${BuildConfig.VERSION_NAME}",
                            color = c.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            MuseCard {
                Text(
                    text = "一个会陪你一起想、也会把事情推到桌面上的笔记应用。写的时候旁边有建议，勾一件事不用打开 App。",
                    color = c.textPrimary,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            MuseCard {
                // 4 个标签在 320dp / 1.12 字号下总宽超过卡片内宽，Row 会把「多模型 AI」裁掉字；
                // 改 FlowRow 按需换行（不用横向滚动，避免把内容藏到屏幕外）。
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MuseTag("笔记")
                    MuseTag("待办")
                    MuseTag("桌面小组件")
                    MuseTag("多模型 AI")
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "数据都在这台手机上。笔记、待办、分类都存在应用私有目录，卸载即删除；" +
                        "导出的备份不含 API Key。",
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            MuseCard {
                Text("AI 说明", color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "AI 是增强，不是必需。你可以接入任意 OpenAI 兼容服务、Anthropic 或 Gemini，" +
                        "也可以填本地 Ollama。写作建议只发送当前段落与标题；一键优化只发送你选中的文本或整篇（会提前告诉你）。" +
                        "没配模型时，笔记、待办、搜索、小组件全部照常可用。",
                    color = c.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            MuseCard {
                Text("开源许可", color = c.textPrimary, fontSize = 16.sp, lineHeight = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "本应用基于 Kotlin、Jetpack Compose（Apache License 2.0）构建，未引入其他第三方运行时依赖。",
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.page)
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            MuseTopBar(title = "关于", onBack = { nav.pop() })
        }
    }
}
