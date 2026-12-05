package com.inkspire.muse.ui.ai

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.inkspire.muse.data.Ids
import com.inkspire.muse.data.Protocol
import com.inkspire.muse.data.Provider
import com.inkspire.muse.data.ProviderStore
import com.inkspire.muse.data.Texts
import com.inkspire.muse.llm.LlmClient
import com.inkspire.muse.llm.LlmMessage
import com.inkspire.muse.llm.LlmResult
import com.inkspire.muse.llm.LlmRole
import com.inkspire.muse.llm.ModelCatalog
import com.inkspire.muse.llm.ModelListResult
import com.inkspire.muse.llm.ModelOption
import com.inkspire.muse.llm.NetworkPolicy
import com.inkspire.muse.llm.SecretVault
import com.inkspire.muse.llm.UrlResolver
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.components.MuseButton
import com.inkspire.muse.ui.components.MuseCard
import com.inkspire.muse.ui.components.MuseFilterChip
import com.inkspire.muse.ui.components.MuseGroupItem
import com.inkspire.muse.ui.components.MuseIconButton
import com.inkspire.muse.ui.components.MuseRow
import com.inkspire.muse.ui.components.MuseSearchField
import com.inkspire.muse.ui.components.MuseSwitch
import com.inkspire.muse.ui.components.MuseTopBar
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.palette
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 供应商编辑：名称 / 协议 / 地址 / Key / 模型 + 高级参数（温度、上限、请求头）。
 *
 * 细节：
 * - 本页加 FLAG_SECURE，Key 不会被截图或录屏带出去；
 * - 「将请求」一行直接显示拼装后的真实端点，排错时最有用；
 * - 测试连接用当前草稿发一次最小请求，失败给一句人话，不写日志。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProviderEditScreen(nav: MuseNavigator, providerId: String?) {
    val c = palette()
    val existing = remember(providerId) { providerId?.let { ProviderStore.byId(it) } }
    val scope = rememberCoroutineScope()

    val initialKey = remember(providerId) {
        val vault = providerId?.let { runCatching { SecretVault.get(it) }.getOrNull() }.orEmpty()
        if (vault.isNotBlank()) vault else existing?.apiKey.orEmpty()
    }

    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var protocol by remember { mutableStateOf(existing?.protocol ?: Protocol.OPENAI) }
    var baseUrl by remember { mutableStateOf(existing?.baseUrl.orEmpty()) }
    var apiKey by remember { mutableStateOf(initialKey) }
    var model by remember { mutableStateOf(existing?.model.orEmpty()) }
    var temperature by remember { mutableStateOf(existing?.temperature ?: 0.7f) }
    var maxTokens by remember { mutableIntStateOf(existing?.maxTokens ?: 1024) }
    var headers by remember { mutableStateOf(existing?.headers.orEmpty()) }
    var isDefault by remember {
        mutableStateOf(existing?.isDefault ?: ProviderStore.providers.value.isEmpty())
    }
    var advanced by remember { mutableStateOf(false) }
    var keyVisible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<ModelOption>>(emptyList()) }
    var modelHint by remember { mutableStateOf("") }
    var modelHintError by remember { mutableStateOf(false) }
    var fetchingModels by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }

    // Key 输入页禁止截图
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    val resolved = remember(protocol, baseUrl, model) {
        runCatching { UrlResolver.resolve(protocol, baseUrl, model, false) }.getOrDefault("")
    }
    // 改了任何参与请求的字段，上一次「连接正常」的结果就作废
    androidx.compose.runtime.LaunchedEffect(name, protocol, baseUrl, apiKey, model, temperature, maxTokens, headers) {
        testResult = null
    }
    val vaultReady = remember { SecretVault.isAvailable() }

    fun draft(): Provider = Provider(
        id = existing?.id ?: "draft",
        name = name.trim(),
        protocol = protocol,
        baseUrl = baseUrl.trim(),
        apiKey = "",
        model = model.trim(),
        temperature = temperature,
        maxTokens = maxTokens,
        headers = headers.trim(),
        isDefault = isDefault,
        createdAt = existing?.createdAt ?: 0L,
    )

    /**
     * 拉取供应商的模型列表。openPicker=true 是用户手动点「获取/刷新」，
     * 成功就直接弹选择器；进入已配置的供应商时静默预取一次，不打断编辑。
     */
    fun fetchModels(openPicker: Boolean) {
        if (fetchingModels) return
        val u = baseUrl.trim()
        val k = apiKey.trim()
        val p = protocol
        if (u.isBlank()) {
            modelHint = "先填接口地址，才知道去哪要列表"
            modelHintError = true
            return
        }
        if (k.isBlank()) {
            modelHint = "先填 API Key（本地服务随便填一个）"
            modelHintError = true
            return
        }
        NetworkPolicy.check(u)?.let {
            modelHint = it
            modelHintError = true
            return
        }
        modelHint = ""
        modelHintError = false
        fetchingModels = true
        scope.launch {
            val result = ModelCatalog.fetch(draft(), k, timeoutMs = if (openPicker) 15_000 else 10_000)
            fetchingModels = false
            // 请求期间用户改了地址或协议：这份结果已经不对了，丢掉
            if (baseUrl.trim() != u || protocol != p) return@launch
            when (result) {
                is ModelListResult.Success -> {
                    fetchedModels = result.options
                    modelHintError = false
                    if (model.isBlank() && result.options.size == 1) model = result.options.first().id
                    modelHint = "已获取 ${result.options.size} 个模型，点「选择」挑一个"
                    if (openPicker) pickerOpen = true
                }
                is ModelListResult.Failure -> {
                    // 自动预取失败不吓人：灰字提示，手动点「获取」才标红给原因
                    modelHint = if (openPicker) result.message else "没自动取到模型列表，可点「获取」重试或手动填写"
                    modelHintError = openPicker
                }
            }
        }
    }

    // 改了协议或地址，旧列表可能已经不对了，先清掉
    androidx.compose.runtime.LaunchedEffect(protocol, baseUrl) {
        fetchedModels = emptyList()
        modelHint = ""
        modelHintError = false
    }

    // 已配置的供应商（本地有 Key）进页面时自动取一次，列表随手可用
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (existing != null && apiKey.isNotBlank() && baseUrl.isNotBlank()) {
            fetchModels(openPicker = false)
        }
    }

    fun save() {
        val n = name.trim()
        val u = baseUrl.trim()
        val m = model.trim()
        error = when {
            n.isBlank() -> "给供应商起个名字"
            else -> NetworkPolicy.check(u) ?: ""
        }
        if (error.isEmpty() && m.isBlank()) error = "模型名不能为空"
        if (error.isEmpty() && apiKey.isBlank()) error = "API Key 不能为空（本地服务随便填一个）"
        if (error.isNotEmpty()) return
        val headerError = validateHeaders(headers)
        if (headerError != null) {
            error = headerError
            return
        }
        val id = existing?.id ?: Ids.new()
        val vaultReady = SecretVault.isAvailable()
        if (vaultReady && !SecretVault.put(id, apiKey.trim())) {
            // 密钥库这次写失败：宁可这次不保存，也不静默降级成明文
            error = "系统密钥库暂时不可用，Key 没有保存，稍后再试"
            return
        }
        val provider = Provider(
            id = id,
            name = n,
            protocol = protocol,
            baseUrl = u,
            apiKey = if (vaultReady) "" else apiKey.trim(),
            model = m,
            temperature = temperature,
            maxTokens = maxTokens,
            headers = headers.trim(),
            isDefault = isDefault,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
        )
        ProviderStore.save(provider)
        nav.pop()
    }

    fun test() {
        val u = baseUrl.trim()
        if (u.isBlank() || model.isBlank() || apiKey.isBlank()) {
            testResult = false to "先填接口地址、模型名和 Key"
            return
        }
        error = ""
        testing = true
        testResult = null
        scope.launch {
            val started = System.currentTimeMillis()
            val result = LlmClient.chat(
                provider = draft(),
                key = apiKey.trim(),
                messages = listOf(LlmMessage(LlmRole.USER, "只回复 ok 两个字母")),
                temperature = 0.2f,
                // 推理模型会先消耗 reasoning token，24 太小会出现「连接正常但空回复」
                maxTokens = 512,
                timeoutMs = 20_000,
            )
            val ms = System.currentTimeMillis() - started
            testResult = when (result) {
                is LlmResult.Success -> true to "连接正常 · ${ms}ms · ${Texts.preview(result.text.ifBlank { "(空回复)" }, 30)}"
                is LlmResult.Failure -> false to result.error.userMessage
            }
            testing = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.page)) {
        Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
        MuseTopBar(
            title = if (existing == null) "添加供应商" else "编辑供应商",
            subtitle = if (protocol == Protocol.OPENAI) null else protocol.label,
            onBack = { nav.pop() },
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = MuseSize.PagePadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                AiField(
                    label = "名称",
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "例如：公司中转站、本地 Ollama",
                )
            }

            item {
                Column {
                    Text(
                        text = "协议",
                        color = c.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    // 三个 chip 在 360dp / 大字体下会挤出屏幕，用 FlowRow 让它自动换行
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Protocol.entries.forEach { p ->
                            MuseFilterChip(
                                text = p.label,
                                selected = protocol == p,
                                onClick = { protocol = p },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when (protocol) {
                            Protocol.OPENAI -> "OpenAI /v1/chat/completions，绝大多数中转站与本地服务都兼容。"
                            Protocol.ANTHROPIC -> "Anthropic /v1/messages。"
                            Protocol.GEMINI -> "Gemini generateContent，模型名不带 models/ 前缀。"
                        },
                        color = c.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            item {
                AiField(
                    label = "接口地址（Base URL）",
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    placeholder = "https://api.openai.com/v1",
                    keyboardType = KeyboardType.Uri,
                    supporting = when {
                        resolved.isBlank() -> "填到 /v1 这一级即可，端点会自动拼接。"
                        baseUrl.contains("127.0.0.1") || baseUrl.contains("localhost") ->
                            "手机上的 127.0.0.1 是手机自己；连电脑上的 Ollama 请填电脑的局域网 IP（如 192.168.1.9）。"
                        else -> "将请求：POST $resolved"
                    },
                )
            }

            item {
                AiField(
                    label = "API Key",
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    placeholder = "sk-…",
                    singleLine = true,
                    keyboardType = KeyboardType.Password,
                    visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    supporting = if (vaultReady) {
                        "用系统密钥库加密后保存在应用私有目录，不写日志、不进备份。"
                    } else {
                        "这台设备没有可用的系统密钥库，Key 会明文存在应用私有目录（不会上传）。"
                    },
                    trailing = {
                        MuseIconButton(
                            onClick = { keyVisible = !keyVisible },
                            contentDescription = if (keyVisible) "隐藏 Key" else "显示 Key",
                        ) {
                            Text(
                                text = if (keyVisible) "隐藏" else "显示",
                                color = c.accent,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                maxLines = 1,
                            )
                        }
                    },
                )
            }

            item {
                AiField(
                    label = "模型名",
                    value = model,
                    onValueChange = { model = it },
                    placeholder = "gpt-4o-mini / deepseek-chat / qwen2.5:7b",
                    singleLine = true,
                    supporting = when {
                        fetchingModels -> "正在从服务器获取模型列表…"
                        modelHint.isNotBlank() -> modelHint
                        fetchedModels.isNotEmpty() -> "已获取 ${fetchedModels.size} 个模型，点「选择」挑一个，也可以直接改。"
                        else -> "要填供应商控制台里的模型 id，不是显示名。"
                    },
                    supportingColor = if (modelHintError) c.danger else null,
                    trailing = {
                        // AiField 给尾部动作留了固定 48dp 槽：获取 / 加载 / 选择切换时右侧不再左右跳。
                        // 加载中只放 16dp 进度，不放「获取中…」文字（文字宽窄会推着输入框动）。
                        when {
                            fetchingModels -> CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = c.accent,
                            )
                            fetchedModels.isNotEmpty() -> MuseIconButton(
                                onClick = { pickerOpen = true },
                                contentDescription = "从已获取的列表选择模型",
                            ) {
                                Text(text = "选择", color = c.accent, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 1)
                            }
                            else -> MuseIconButton(
                                onClick = { fetchModels(openPicker = true) },
                                contentDescription = "获取模型列表",
                            ) {
                                Text(text = "获取", color = c.accent, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 1)
                            }
                        }
                    },
                )
            }

            item {
                Column {
                    MuseGroupItem(index = 0, count = 1) {
                        MuseRow(
                            title = "高级参数",
                            summary = "温度、输出上限、自定义请求头",
                            onClick = { advanced = !advanced },
                            trailing = {
                                Text(
                                    text = if (advanced) "收起" else "展开",
                                    color = c.accent,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    maxLines = 1,
                                    modifier = Modifier.padding(end = 4.dp),
                                )
                            },
                        )
                    }
                    // 高级参数用高度 + 淡入淡出展开/收起，不再瞬移
                    AnimatedVisibility(
                        visible = advanced,
                        enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(160)) + shrinkVertically(tween(180)),
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "温度",
                                        color = c.textPrimary,
                                        fontSize = 16.sp,
                                        lineHeight = 24.sp,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.2f", temperature),
                                        color = c.textSecondary,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        maxLines = 1,
                                    )
                                }
                                Slider(
                                    value = temperature,
                                    onValueChange = { temperature = it },
                                    valueRange = 0f..1.5f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = c.accent,
                                        activeTrackColor = c.accent,
                                        inactiveTrackColor = c.searchField,
                                    ),
                                )
                                Text(
                                    text = "越低越稳定（整理、提取），越高越发散（起标题、续写）。0.7 适合日常。",
                                    color = c.textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "输出上限",
                                        color = c.textPrimary,
                                        fontSize = 16.sp,
                                        lineHeight = 24.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "单次回答最多多少 token",
                                        color = c.textSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                MuseIconButton(
                                    onClick = { maxTokens = (maxTokens - 256).coerceAtLeast(256) },
                                    contentDescription = "减少",
                                    enabled = maxTokens > 256,
                                ) {
                                    Text("−", color = if (maxTokens > 256) c.textPrimary else c.separator, fontSize = 22.sp, maxLines = 1)
                                }
                                Text(
                                    text = "$maxTokens",
                                    color = c.textPrimary,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    maxLines = 1,
                                    modifier = Modifier.widthIn(min = 52.dp),
                                )
                                MuseIconButton(
                                    onClick = { maxTokens = (maxTokens + 256).coerceAtMost(8192) },
                                    contentDescription = "增加",
                                    enabled = maxTokens < 8192,
                                ) {
                                    Text("+", color = if (maxTokens < 8192) c.textPrimary else c.separator, fontSize = 22.sp, maxLines = 1)
                                }
                            }
                            AiField(
                                label = "自定义请求头（可选）",
                                value = headers,
                                onValueChange = { headers = it },
                                placeholder = "HTTP-Referer: https://example.com\nX-Title: Muse",
                                singleLine = false,
                                minLines = 3,
                                supporting = "一行一个 Key: Value，中转站做来源校验时用。",
                            )
                        }
                    }
                }
            }

            item {
                MuseGroupItem(index = 0, count = 1) {
                    if (isDefault) {
                        MuseRow(
                            title = "当前默认",
                            summary = "AI 建议、问答默认用这个供应商；在列表里点其他供应商的「默认」即可切换",
                        )
                    } else {
                        MuseRow(
                            title = "设为默认",
                            summary = "AI 建议、问答默认用这个供应商",
                            onClick = { isDefault = true },
                            trailing = {
                                Text(
                                    text = "设默认",
                                    color = c.accent,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    maxLines = 1,
                                )
                            },
                        )
                    }
                }
            }

            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MuseButton(
                            text = if (testing) "测试中…" else "测试连接",
                            primary = false,
                            enabled = !testing,
                            onClick = { test() },
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "用当前填写的内容发一次最小请求",
                            color = c.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // 测试结果用高度 + 淡入淡出进出；退出时用上一次结果兜底，不先缩没再消失
                    var lastTest by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
                    SideEffect { if (testResult != null) lastTest = testResult }
                    AnimatedVisibility(
                        visible = testResult != null,
                        enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
                    ) {
                        val tr = testResult ?: lastTest
                        if (tr != null) {
                            Column {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = tr.second,
                                    color = if (tr.first) c.accent else c.danger,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(4.dp)) }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.page)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = MuseSize.PagePadding, vertical = 10.dp),
        ) {
            // 错误行用高度动画进出：保存失败是「多一行提示」，按钮不瞬移、列表不跳一下；
            // 退出时用上一条文案兜底，不会先缩成 0 再消失。
            var lastError by remember { mutableStateOf("") }
            SideEffect { if (error.isNotBlank()) lastError = error }
            AnimatedVisibility(
                visible = error.isNotBlank(),
                enter = fadeIn(tween(160)) + expandVertically(tween(220)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(180)),
            ) {
                Column {
                    Text(
                        text = error.ifBlank { lastError },
                        color = c.danger,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
            MuseButton(
                text = if (existing == null) "添加" else "保存",
                onClick = { save() },
                modifier = Modifier.fillMaxWidth(),
            )
            if (existing != null) {
                Spacer(Modifier.height(4.dp))
                AiTextAction(
                    text = "删除此供应商",
                    onClick = { confirmDelete = true },
                    color = c.danger,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (confirmDelete) {
        AiConfirmDialog(
            title = "删除「${existing?.name.orEmpty()}」？",
            message = "删除后它的 Key 也会一起清掉。如果它是默认供应商，AI 会切换到列表里的下一个。",
            confirmText = "删除",
            onConfirm = {
                existing?.let {
                    SecretVault.delete(it.id)
                    ProviderStore.delete(it.id)
                }
                confirmDelete = false
                nav.pop()
            },
            onDismiss = { confirmDelete = false },
        )
    }

    if (pickerOpen) {
        ModelPickerDialog(
            models = fetchedModels,
            current = model,
            fetching = fetchingModels,
            onPick = {
                model = it
                pickerOpen = false
            },
            onRefresh = { fetchModels(openPicker = true) },
            onDismiss = { pickerOpen = false },
        )
    }
}

/**
 * 模型选择器：搜索 + 单选列表，点一行直接填回「模型名」。
 * 用 Dialog 而不是下拉，是因为中转站一次可能回上百个 id，需要滚动和筛选。
 */
@Composable
private fun ModelPickerDialog(
    models: List<ModelOption>,
    current: String,
    fetching: Boolean,
    onPick: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = palette()
    var query by remember { mutableStateOf("") }
    // 列表高度按屏幕走，横屏或小屏也不会把弹窗顶出可视区
    val listMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.45f).dp.coerceAtLeast(180.dp)
    val filtered = remember(models, query) {
        val q = query.trim()
        if (q.isEmpty()) models
        else models.filter { it.id.contains(q, ignoreCase = true) || it.label.contains(q, ignoreCase = true) }
    }

    Dialog(onDismissRequest = onDismiss) {
        MuseCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "选择模型",
                        color = c.textPrimary,
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "共 ${models.size} 个，点一下填入",
                        color = c.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AiTextAction(
                    text = if (fetching) "刷新中…" else "刷新",
                    onClick = { if (!fetching) onRefresh() },
                    color = if (fetching) c.textSecondary else c.accent,
                )
            }
            Spacer(Modifier.height(10.dp))
            MuseSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "筛选模型 id",
            )
            Spacer(Modifier.height(6.dp))
            if (filtered.isEmpty()) {
                Text(
                    text = if (models.isEmpty()) "列表是空的，可以点右上角刷新或手动填写。" else "没有匹配的模型",
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = listMaxHeight),
                ) {
                    items(filtered, key = { it.id }) { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = MuseSize.Touch)
                                .clickable { onPick(option.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.id,
                                    color = if (option.id == current) c.accent else c.textPrimary,
                                    fontSize = 16.sp,
                                    lineHeight = 24.sp,
                                    // 模型 id 是这一行的唯一标识，长 id 也不能被一行切掉
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (option.label.isNotBlank()) {
                                    Text(
                                        text = option.label,
                                        color = c.textSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (option.id == current) {
                                Spacer(Modifier.width(10.dp))
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "当前模型",
                                    tint = c.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 请求头每行 `Key: Value`，空行忽略。返回错误文案或 null。 */
private fun validateHeaders(raw: String): String? {
    for (line in raw.lines()) {
        val t = line.trim()
        if (t.isEmpty()) continue
        val sep = t.indexOf(':')
        if (sep <= 0) return "自定义请求头格式是每行一个 Key: Value"
    }
    return null
}
