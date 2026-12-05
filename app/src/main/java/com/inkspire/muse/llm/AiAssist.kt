package com.inkspire.muse.llm

import com.inkspire.muse.data.Provider
import com.inkspire.muse.data.ProviderStore
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.llm.prompts.AiTask
import com.inkspire.muse.llm.prompts.PromptBuilder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

/**
 * AI 能力门面：UI 只认这一个对象，协议与供应商差异全部在 llm 内部消化。
 *
 * 契约（docs/INTERFACES.md §2）：**所有方法都不抛异常**，失败返回 `Result.failure(LlmError)`；
 * 没配模型时 `ready() == false`，按钮置灰并显示 [statusText]。
 */
object AiAssist {

    // ------------------------------------------------------------ 数据结构

    data class Suggestion(val text: String, val kind: String)

    data class ExtractedTodo(val title: String, val dueAt: Long = 0L, val priority: Int = 0)

    data class ClassifySuggestion(val tags: List<String>, val folderName: String?)

    /** 这次结果是谁给的：AI，还是本地规则兜底（契约 §4.1）。 */
    enum class ExtractSource { AI, LOCAL }

    /**
     * 提取待办的统一返回。
     *
     * @param message 给 UI 的一句说明，例如「AI 没提炼出结果，已用本地规则」；成功走 AI 时为空
     */
    data class ExtractResult(
        val items: List<ExtractedTodo>,
        val source: ExtractSource,
        val message: String = "",
    )

    // ------------------------------------------------------------ 可用性

    /**
     * 选一条真正能用的供应商：默认优先（要有 Key），否则退到第一条有 Key 的。
     * 只在 ProviderStore.defaultProvider() 完全不可用时才用它。
     */
    private fun provider(): Provider? {
        val usable = ProviderStore.providers.value.filter { it.isUsable }
        if (usable.isEmpty()) return ProviderStore.defaultProvider()
        val def = usable.firstOrNull { it.isDefault || it.id == SettingsStore.defaultProviderId }
        if (def != null && keyOf(def).isNotBlank()) return def
        return usable.firstOrNull { keyOf(it).isNotBlank() } ?: def ?: usable.firstOrNull()
    }

    /** 上一次登记给 [Redactor] 的 key：UI 重组会反复走 keyOf，这里只登记一次。 */
    @Volatile
    private var lastRememberedKey: String = ""

    private fun keyOf(p: Provider): String {
        val vault = runCatching { SecretVault.get(p.id) }.getOrNull()
        val key = if (!vault.isNullOrBlank()) vault else p.apiKey
        if (key.isNotBlank() && key != lastRememberedKey) {
            lastRememberedKey = key
            runCatching { Redactor.remember(key) }
        }
        return key
    }

    fun ready(): Boolean {
        if (!SettingsStore.settings.value.aiEnabled) return false
        val p = provider() ?: return false
        if (!p.isUsable) return false
        return keyOf(p).isNotBlank()
    }

    fun statusText(): String {
        if (!SettingsStore.settings.value.aiEnabled) return "AI 已在设置里关闭"
        val p = provider() ?: return "还没有配置模型，去设置里加一个"
        if (p.model.isBlank()) return "供应商「${p.name}」还没填模型名"
        if (p.baseUrl.isBlank()) return "供应商「${p.name}」还没填接口地址"
        if (keyOf(p).isBlank()) return "供应商「${p.name}」还没填 API Key"
        return "AI 可用"
    }

    // ------------------------------------------------------------ 底层调用

    private suspend fun call(task: AiTask, request: com.inkspire.muse.llm.LlmRequest): Result<String> {
        val p = provider()
            ?: return Result.failure(LlmError(LlmErrorKind.NO_KEY, userMessage = statusText(), action = RecoveryAction.EDIT_PROVIDER))
        val key = keyOf(p)
        if (key.isBlank()) {
            return Result.failure(
                LlmError(LlmErrorKind.NO_KEY, providerId = p.id, userMessage = statusText(), action = RecoveryAction.EDIT_PROVIDER)
            )
        }
        // 思考参数在「真正发车」这里现算：提示词层不该知道用哪个模型，只有这里同时拿得到设置与协议
        val thinking = Thinking.plan(SettingsStore.settings.value.thinkingLevel, p.protocol, p.model)
        val req = request.copy(thinking = thinking)
        return when (
            val r = LlmClient.chat(
                provider = p,
                key = key,
                messages = req.messages,
                temperature = req.temperature,
                maxTokens = req.maxTokens,
                timeoutMs = 30_000,
                thinking = req.thinking,
            )
        ) {
            is LlmResult.Success -> Result.success(r.text)
            is LlmResult.Failure -> Result.failure(r.error)
        }
    }

    private fun jsonOf(text: String): JSONObject? {
        val raw = runCatching { JsonExtract.firstJsonObject(text) }.getOrNull() ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun fail(message: String, kind: LlmErrorKind = LlmErrorKind.UNKNOWN): Result<Nothing> =
        Result.failure(LlmError(kind = kind, userMessage = message))

    // ------------------------------------------------------------ 九个能力

    suspend fun suggest(title: String, paragraph: String, previous: String = ""): Result<List<Suggestion>> {
        val req = PromptBuilder.build(AiTask.SUGGEST, title = title, paragraph = paragraph, previous = previous)
        val raw = call(AiTask.SUGGEST, req).getOrElse { return Result.failure(it) }
        val root = jsonOf(raw) ?: return Result.success(emptyList())
        val arr = root.optJSONArray("suggestions") ?: return Result.success(emptyList())
        val out = ArrayList<Suggestion>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optString("text").trim()
            if (t.isNotEmpty()) out.add(Suggestion(t, o.optString("kind", "detail")))
        }
        return Result.success(out.take(2))
    }

    suspend fun polish(text: String): Result<String> {
        if (text.isBlank()) return fail("没有可优化的内容", LlmErrorKind.EMPTY)
        val req = PromptBuilder.build(AiTask.POLISH, text = text)
        val raw = call(AiTask.POLISH, req).getOrElse { return Result.failure(it) }
        val out = jsonOf(raw)?.optString("text")?.trim().orEmpty()
        return if (out.isBlank()) fail("模型没有返回改写结果，可以再试一次") else Result.success(out)
    }

    suspend fun continueText(text: String): Result<String> {
        if (text.isBlank()) return fail("先写两句，再让 AI 续写", LlmErrorKind.EMPTY)
        val req = PromptBuilder.build(AiTask.CONTINUE, text = text)
        val raw = call(AiTask.CONTINUE, req).getOrElse { return Result.failure(it) }
        val out = jsonOf(raw)?.optString("text")?.trim().orEmpty()
        return if (out.isBlank()) fail("模型没有返回续写内容") else Result.success(out)
    }

    suspend fun summarize(text: String): Result<Pair<String, List<String>>> {
        if (text.isBlank()) return fail("没有可总结的内容", LlmErrorKind.EMPTY)
        val req = PromptBuilder.build(AiTask.SUMMARIZE, text = text)
        val raw = call(AiTask.SUMMARIZE, req).getOrElse { return Result.failure(it) }
        val root = jsonOf(raw) ?: return fail("返回内容不是有效 JSON，可以再试一次")
        val summary = root.optString("summary").trim()
        val bullets = mutableListOf<String>()
        val arr = root.optJSONArray("bullets")
        if (arr != null) for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty()) bullets.add(s)
        }
        if (summary.isBlank() && bullets.isEmpty()) return fail("模型没有给出摘要")
        return Result.success(summary to bullets)
    }

    suspend fun extractTodos(title: String, text: String): Result<List<ExtractedTodo>> {
        if (text.isBlank()) return fail("正文为空，没法提取待办", LlmErrorKind.EMPTY)
        // 提示词允许相对日期（「周五」「明天」），只有给了今天才换算得出来
        val today = java.text.SimpleDateFormat("yyyy-MM-dd EEEE", java.util.Locale.CHINA)
            .format(java.util.Date())
        val req = PromptBuilder.build(
            AiTask.EXTRACT_TODOS,
            title = title,
            text = text,
            extra = "今天是 $today。相对日期请基于今天换算成 yyyy-MM-dd。",
        )
        val raw = call(AiTask.EXTRACT_TODOS, req).getOrElse { return Result.failure(it) }
        val root = jsonOf(raw) ?: return fail("返回内容不是有效 JSON，可以再试一次")
        val arr = root.optJSONArray("todos") ?: return Result.success(emptyList())
        val out = ArrayList<ExtractedTodo>(arr.length())
        val seen = HashSet<String>()
        val now = System.currentTimeMillis()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            // 标题与本地路径走同一套清洗 + 40 字截断，空标题与重复标题直接丢掉
            val t = TodoRules.normalizeTitle(o.optString("title"))
            if (t.length < 2 || !seen.add(t)) continue
            val rawDue = o.optString("due").trim()
            // 模型偶尔会把相对日期原样吐回来，正规解析失败时再用本地规则兜一次
            val due = parseDate(rawDue).let { if (it > 0L) it else TodoRules.parseDue(rawDue, now) }
            val priority = when (o.optString("priority").lowercase()) {
                "high" -> 2
                "med", "medium" -> 1
                else -> 0
            }
            out.add(ExtractedTodo(t, due, priority))
        }
        // 与本地路径同为 12 条上限：开了 AI 不该比本地规则少给 4 条
        return Result.success(out.take(12))
    }

    suspend fun suggestTitle(text: String): Result<String> {
        if (text.isBlank()) return fail("先写点内容再起标题", LlmErrorKind.EMPTY)
        val req = PromptBuilder.build(AiTask.TITLE, text = text)
        val raw = call(AiTask.TITLE, req).getOrElse { return Result.failure(it) }
        val out = jsonOf(raw)?.optString("title")?.trim().orEmpty().ifBlank { titleLocal(text) }
        return if (out.isBlank()) fail("模型没有给出标题") else Result.success(out)
    }

    suspend fun classify(
        title: String,
        text: String,
        folders: List<String>,
        tags: List<String>,
    ): Result<ClassifySuggestion> {
        val extra = buildString {
            append("候选文件夹：").append(if (folders.isEmpty()) "（无）" else folders.joinToString("、")).append('\n')
            append("候选标签：").append(if (tags.isEmpty()) "（无）" else tags.joinToString("、"))
        }
        val req = PromptBuilder.build(AiTask.CLASSIFY, title = title, text = text, extra = extra)
        val raw = call(AiTask.CLASSIFY, req).getOrElse { return Result.failure(it) }
        val root = jsonOf(raw) ?: return fail("返回内容不是有效 JSON")
        val outTags = mutableListOf<String>()
        val arr = root.optJSONArray("tags")
        if (arr != null) for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty()) outTags.add(s.take(8))
        }
        val folder = root.optString("folder").trim().ifBlank { null }
        return Result.success(ClassifySuggestion(outTags.take(3), folder))
    }

    suspend fun breakdown(title: String): Result<List<String>> {
        if (title.isBlank()) return fail("先填个标题", LlmErrorKind.EMPTY)
        val req = PromptBuilder.build(AiTask.BREAKDOWN, text = title)
        val raw = call(AiTask.BREAKDOWN, req).getOrElse { return Result.failure(it) }
        val root = jsonOf(raw) ?: return fail("返回内容不是有效 JSON")
        val arr = root.optJSONArray("subtasks") ?: return Result.success(emptyList())
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optString("title").trim()
            if (t.isNotEmpty()) out.add(t.take(40))
        }
        return Result.success(out.take(7))
    }

    /** 流式问答事件：快照与错误分开，UI 才不会把报错当成模型回答。 */
    sealed interface AskEvent {
        data class Snapshot(val text: String) : AskEvent
        data class Error(val message: String, val retryable: Boolean = true) : AskEvent
    }

    /** 流式问答：每帧是全文快照，最后一个是完整回答；失败单独发 Error。 */
    fun askEvents(question: String, noteTitle: String, noteText: String): Flow<AskEvent> = flow {
        val p = provider()
        if (p == null || keyOf(p).isBlank() || !SettingsStore.settings.value.aiEnabled) {
            emit(AskEvent.Error(statusText(), retryable = false))
            return@flow
        }
        val req = PromptBuilder.build(
            AiTask.ASK,
            title = noteTitle,
            text = noteText,
            extra = "问题：" + question,
        )
        // 流式问答同样按设置带思考参数（这里拿不到 call() 的封装，单独算一次）
        val thinking = Thinking.plan(SettingsStore.settings.value.thinkingLevel, p.protocol, p.model)
        LlmClient.stream(
            provider = p,
            key = keyOf(p),
            messages = req.messages,
            temperature = req.temperature,
            maxTokens = req.maxTokens,
            timeoutMs = 60_000,
            thinking = thinking,
        ).collect { ev ->
            when (ev) {
                is StreamEvent.Delta -> emit(AskEvent.Snapshot(ev.text))
                is StreamEvent.Failure -> emit(
                    AskEvent.Error(
                        message = ev.error.userMessage,
                        retryable = ev.error.action == RecoveryAction.RETRY ||
                            ev.error.action == RecoveryAction.RETRY_NON_STREAM,
                    )
                )
                StreamEvent.Done -> Unit
            }
        }
    }

    /** 兼容入口：把错误也当文本发出去（旧调用方用）。 */
    fun ask(question: String, noteTitle: String, noteText: String): Flow<String> =
        askEvents(question, noteTitle, noteText).map {
            when (it) {
                is AskEvent.Snapshot -> it.text
                is AskEvent.Error -> it.message
            }
        }

    // ------------------------------------------------------------ 本地兜底（不联网）

    /**
     * 本地规则兜底：纯规则、不联网、毫秒级返回（浮层打开即可先渲染这一份）。
     * 规则本体在 [TodoRules]，这里只做类型转换，签名保持不变。
     */
    fun extractTodosLocal(text: String): List<ExtractedTodo> =
        TodoRules.extract(text, System.currentTimeMillis())
            .map { ExtractedTodo(it.title, it.dueAt, it.priority) }

    /**
     * AI 优先、本地兜底的提取入口（契约 §4.1）。**永不抛异常**。
     *
     * 顺序：没配 AI → 本地；AI 成功且非空 → AI；AI 失败或返回空 → 本地 + 一句说明；
     * 两边都没结果 → 空列表 + 说明（浮层据此显示空态）。
     */
    suspend fun extractTodosSmart(title: String, text: String): ExtractResult {
        if (text.isBlank()) {
            return ExtractResult(emptyList(), ExtractSource.LOCAL, "正文为空，没找到可执行的事")
        }
        val local = runCatching { extractTodosLocal(text) }.getOrDefault(emptyList())
        if (!ready()) {
            return ExtractResult(
                local,
                ExtractSource.LOCAL,
                if (local.isEmpty()) "没配置 AI，本地规则也没找到可执行的事" else "没配置 AI，已用本地规则",
            )
        }

        val ai: Result<List<ExtractedTodo>> = try {
            extractTodos(title, text)
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c // 协程取消不是「AI 失败」，必须原样抛出，否则浮层关闭后还在跑
        } catch (t: Throwable) {
            Result.failure(LlmError(kind = LlmErrorKind.UNKNOWN, userMessage = t.message ?: "AI 调用失败"))
        }

        val items = ai.getOrNull()
        if (!items.isNullOrEmpty()) return ExtractResult(items, ExtractSource.AI)

        val reason = ai.exceptionOrNull()?.let { (it as? LlmError)?.userMessage ?: it.message.orEmpty() }.orEmpty()
        return ExtractResult(
            local,
            ExtractSource.LOCAL,
            when {
                local.isEmpty() -> "AI 和本地规则都没找到可执行的事"
                reason.isBlank() -> "AI 没提炼出结果，已用本地规则"
                else -> "AI 没成功（${reason.take(40)}），已用本地规则"
            },
        )
    }

    fun titleLocal(text: String): String {
        val first = text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return ""
        val cleaned = first.replace(Regex("^[#>*\\-\\s]+"), "").replace(Regex("[\\s]+"), " ").trim()
        return if (cleaned.length > 20) cleaned.take(20) else cleaned
    }

    // ------------------------------------------------------------ 日期解析

    private fun parseDate(raw: String): Long {
        val s = raw.trim()
        if (s.isEmpty() || s == "null" || s == "None") return 0L
        val m = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""").find(s) ?: return 0L
        val y = m.groupValues[1].toIntOrNull() ?: return 0L
        val mo = m.groupValues[2].toIntOrNull() ?: return 0L
        val d = m.groupValues[3].toIntOrNull() ?: return 0L
        val cal = java.util.Calendar.getInstance()
        cal.set(y, mo - 1, d, 23, 59, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}

/*
 * 兼容别名：契约 §4.1 把这两个类型写在 AiAssist.kt 里，但没规定嵌套还是顶层，
 * 调用方可能写 `AiAssist.ExtractResult` 也可能写 `ExtractResult` —— 指向同一个类型，两种都认。
 */
typealias ExtractSource = AiAssist.ExtractSource
typealias ExtractResult = AiAssist.ExtractResult
