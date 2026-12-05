package com.inkspire.muse.ui.ai

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkspire.muse.data.Ids
import com.inkspire.muse.data.Provider
import com.inkspire.muse.data.ProviderStore
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.llm.SecretVault
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.Screen
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCard
import com.inkspire.muse.ui.components.MuseGroupItem
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.components.MuseSectionHeader
import com.inkspire.muse.ui.components.MuseTopBar
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette

/**
 * 模型供应商列表：已配置的排前面，未配置的预设排在「快速添加」。
 * 一个 App 只认一个默认供应商，其余保留但只有默认的那条参与 AI 调用。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProvidersScreen(nav: MuseNavigator) {
    val c = palette()
    val providers by ProviderStore.providers.collectAsState()
    val settings by SettingsStore.settings.collectAsState()

    // 按「接口地址 + 模型」判断预设是否已经加过，避免同名不同协议被误判。
    var addingPreset by remember { mutableStateOf(false) }
    val presets = remember(providers) {
        ProviderStore.presets.filter { preset ->
            providers.none { it.baseUrl.trimEnd('/') == preset.baseUrl.trimEnd('/') && it.protocol == preset.protocol }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.page)) {
        Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
        MuseTopBar(
            title = "模型供应商",
            subtitle = if (providers.isEmpty()) null else "默认：${providers.firstOrNull { it.isDefault }?.name ?: "未指定"}",
            onBack = { nav.pop() },
            trailing = if (providers.isEmpty()) {
                null
            } else {
                {
                    MuseIconButton(
                        onClick = { nav.push(Screen.ProviderEdit(null)) },
                        contentDescription = "添加供应商",
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(22.dp))
                    }
                }
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).windowInsetsPadding(WindowInsets.navigationBars),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
            // 组内 2dp 缝隙：行卡之间透出页面底色，不画分隔线
            verticalArrangement = Arrangement.spacedBy(MuseSize.GroupGap),
        ) {
            item {
                AiNotice(
                    text = "AI 建议、润色、续写、问答都由这里配置的模型完成。Key 只存在本机（系统密钥库加密），不会写进备份和日志。",
                    modifier = Modifier.padding(horizontal = MuseSize.PagePadding),
                )
            }

            if (!settings.aiEnabled) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = MuseSize.PagePadding, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "AI 总开关当前是关的",
                            color = c.textSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        MuseButton(
                            text = "打开",
                            primary = false,
                            onClick = { SettingsStore.aiEnabled = true },
                        )
                    }
                }
            }

            item { MuseSectionHeader("已配置") }

            if (providers.isEmpty()) {
                item {
                    MuseCard(modifier = Modifier.padding(horizontal = MuseSize.PagePadding)) {
                        Text(
                            text = "还没有添加供应商",
                            color = c.textPrimary,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "填一个你常用的模型服务（或本地 Ollama）就能用 AI。没有 Key 也可以先用下面的预设看看。",
                            color = c.textSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        MuseButton(
                            text = "添加供应商",
                            onClick = { nav.push(Screen.ProviderEdit(null)) },
                        )
                    }
                }
            } else {
                itemsIndexed(providers, key = { _, provider -> provider.id }) { index, provider ->
                    ProviderRow(
                        provider = provider,
                        index = index,
                        count = providers.size,
                        onClick = { nav.push(Screen.ProviderEdit(provider.id)) },
                        onSetDefault = { ProviderStore.setDefault(provider.id) },
                        // 供应商增删/排序时位置过渡，不要瞬移
                        modifier = Modifier.animateItemPlacement(MuseMotion.moveSpec()),
                    )
                }
            }

            if (presets.isNotEmpty()) {
                item { MuseSectionHeader("快速添加") }
                itemsIndexed(presets, key = { _, preset -> preset.id }) { index, preset ->
                    PresetRow(
                        preset = preset,
                        index = index,
                        count = presets.size,
                        onAdd = {
                            // 连点预设会在转场期间重复保存 + 重复压栈，只放行第一次
                            if (!addingPreset) {
                                addingPreset = true
                                val id = Ids.new()
                                ProviderStore.save(
                                    preset.copy(
                                        id = id,
                                        isDefault = providers.isEmpty(),
                                        createdAt = System.currentTimeMillis(),
                                    )
                                )
                                nav.push(Screen.ProviderEdit(id))
                            }
                        },
                        modifier = Modifier.animateItemPlacement(MuseMotion.moveSpec()),
                    )
                }
            }

            item {
                Text(
                    text = "支持三种协议：OpenAI 兼容（大多数中转站）、Anthropic、Google Gemini。",
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = MuseSize.PagePadding, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ProviderRow(
    provider: Provider,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onSetDefault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = palette()
    val key = SecretVault.get(provider.id).orEmpty().ifBlank { provider.apiKey }
    val configured = key.isNotBlank() && provider.model.isNotBlank() && provider.baseUrl.isNotBlank()
    MuseGroupItem(
        index = index,
        count = count,
        modifier = modifier.padding(horizontal = MuseSize.PagePadding),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // 两行结构：第一行名称，第二行「模型 · 协议」；右侧只留一个状态位（默认勾 / 设为默认）
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = provider.name.ifBlank { "未命名供应商" },
                    color = c.textPrimary,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    // 供应商名这一屏只出现一次：折行优先，两行后再省略
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = provider.model.ifBlank { "未填模型" } + " · " + provider.protocol.label,
                        color = c.textSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        // 模型 id 常常很长（anthropic/claude-…-20240620），只在这里显示：给两行
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!configured) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "未配置",
                            color = c.danger,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            // 默认状态只留一个标记：默认行右侧打勾，非默认行给「默认」动作，不再 Tag + Check 重复
            if (provider.isDefault) {
                Box(modifier = Modifier.size(MuseSize.Touch), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, contentDescription = "当前默认", tint = c.accent, modifier = Modifier.size(20.dp))
                }
            } else {
                MuseIconButton(onClick = onSetDefault, contentDescription = "设为默认") {
                    Text(text = "默认", color = c.accent, fontSize = 14.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PresetRow(
    preset: Provider,
    index: Int,
    count: Int,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = palette()
    // 整卡就是唯一入口：去掉行尾重复的「+」，一个动作只有一个点击区
    MuseGroupItem(
        index = index,
        count = count,
        modifier = modifier.padding(horizontal = MuseSize.PagePadding),
        onClick = onAdd,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = preset.name,
                color = c.textPrimary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                // 预设名 / 模型 id 都是唯一入口文本：允许两行
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = preset.model + " · " + preset.protocol.label,
                color = c.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
