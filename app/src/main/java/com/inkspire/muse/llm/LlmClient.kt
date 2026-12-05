package com.inkspire.muse.llm

import com.inkspire.muse.data.Protocol
import com.inkspire.muse.data.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

/**
 * 协议编排：URL / 请求头 / 请求体 → HTTP → SSE 帧 → [LlmResult]。
 *
 * 上层（[AiAssist]）只认这个入口，不再关心是 OpenAI 还是 Gemini。
 */
object LlmClient {

    /** 连接中途断掉时追加在已生成内容后面的一句话（不当成失败，避免 UI 清空重来）。 */
    private const val INTERRUPTED_SUFFIX = "\n\n（连接中断，已保留以上内容）"

    /** 400 自愈最多重发几次（先摘思考字段、再改写采样参数，各一次）。 */
    private const val MAX_HEAL_RESENDS = 2

    /** 服务端报错文本里出现这些词，说明它不认我们塞进去的思考参数（大小写不敏感）。 */
    private val THINKING_HINTS = listOf(
        "thinking",
        "thinkingbudget",
        "thinkinglevel",
        "thinking level",
        "budget_tokens",
        "reasoning_effort",
        "effort",
    )

    /**
     * 发一次对话，返回全文或失败。
     *
     * @param thinking 思考参数（由 [Thinking.plan] 按「等级 + 协议 + 模型」算好）；默认空 = 不干预
     * @param onDelta 每收到新内容回调一次**全文快照**（不是增量），UI 直接覆盖显示即可。
     */
    suspend fun chat(
        provider: Provider,
        key: String,
        messages: List<LlmMessage>,
        temperature: Float = 0.7f,
        maxTokens: Int = 1024,
        timeoutMs: Int = 20_000,
        thinking: ThinkingPlan = ThinkingPlan(),
        onDelta: (String) -> Unit = {},
    ): LlmResult {
        val adapter = Adapters.of(provider.protocol)
        val url = try {
            adapter.buildUrl(provider, true)
        } catch (t: Throwable) {
            ""
        }
        if (url.isBlank()) {
            return LlmResult.Failure(
                LlmError(
                    kind = LlmErrorKind.NOT_FOUND,
                    providerId = provider.id,
                    userMessage = "接口地址不对，检查一下 Base URL。",
                    action = RecoveryAction.EDIT_PROVIDER,
                )
            )
        }

        val req = LlmRequest(
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens,
            stream = true,
            thinking = thinking,
        )
        val body = try {
            adapter.buildBody(provider, req)
        } catch (t: Throwable) {
            return LlmResult.Failure(
                LlmError(
                    kind = LlmErrorKind.UNKNOWN,
                    providerId = provider.id,
                    userMessage = "请求拼装失败，检查一下模型名或自定义请求头。",
                    action = RecoveryAction.EDIT_PROVIDER,
                )
            )
        }
        val headers = try {
            GatewayHeaders.apply(adapter.buildHeaders(provider, key), provider.baseUrl)
        } catch (t: Throwable) {
            GatewayHeaders.apply(mapOf("Content-Type" to "application/json"), provider.baseUrl)
        }

        val text = StringBuilder()
        val parser = SseLineParser()
        var stopReason: String = ""
        var streamError: String = ""

        // 单次请求的行处理器：400 自愈重发时复用同一份，保证两条路径的解析完全一致
        val onLine: (String) -> Unit = { line ->
            val frame = try {
                parser.feed(line)
            } catch (t: Throwable) {
                null
            }
            if (frame != null) {
                when (val action = adapter.parseLine(frame.data)) {
                    is FrameAction.Text -> {
                        text.append(action.text)
                        runCatching { onDelta(text.toString()) }
                    }
                    is FrameAction.Finish -> stopReason = action.stopReason ?: ""
                    is FrameAction.Error -> streamError = action.message
                    FrameAction.Ignore -> Unit
                }
            }
        }

        var outcome = HttpTransport.execute(url, headers, body, timeoutMs, onLine = onLine)

        // 400 自愈（总最多重发两次，每次基于上一次的请求体）：
        //  ① 服务端不认思考参数 → 在**上一轮的 body 字符串**上删思考字段重发；
        //     第二轮绝不能重新 buildBody：那会把第一轮 healOpenAiBody 写进去的
        //     `max_completion_tokens` 和去掉的 temperature 一起丢掉，第三次请求又带
        //     `max_tokens`，于是三连 400。
        //  ② 还是 400 → 走 1.4.0 的老逻辑：o 系 / gpt-5 不认 max_tokens 与自定义温度，改 JSON 重发。
        // 只有真的改动了请求体才重发；两轮都命中不了就照常报错，绝不空转重试。
        var thinkingDropped = false
        var retriedBody = body
        var retries = 0
        while (outcome.status == 400 && retries < MAX_HEAL_RESENDS) {
            val errorBody = outcome.errorBody ?: ""
            var nextBody: String? = null

            if (!thinkingDropped && hitThinkingHint(errorBody)) {
                nextBody = stripThinkingFields(retriedBody)
                if (nextBody == null) {
                    // JSON 解析失败等极端情况才退回重拼（重拼会丢掉已 heal 的字段，所以是兜底）
                    nextBody = runCatching {
                        adapter.buildBody(provider, req.copy(thinking = ThinkingPlan()))
                    }.getOrNull()
                }
                if (nextBody != null) thinkingDropped = true
            }
            if (nextBody == null && provider.protocol == Protocol.OPENAI) {
                nextBody = healOpenAiBody(errorBody, retriedBody)
            }
            if (nextBody == null) break

            retriedBody = nextBody
            retries++
            text.setLength(0)
            parser.reset()
            stopReason = ""
            streamError = ""
            outcome = HttpTransport.execute(url, headers, retriedBody, timeoutMs, onLine = onLine)
        }

        if (outcome.status == 0) {
            interrupted(text)?.let { return it }
            return LlmResult.Failure(ErrorMapper.map(0, "", null, null, outcome.throwable).withProvider(provider.id))
        }
        if (outcome.status !in 200..299) {
            interrupted(text)?.let { return it }
            return LlmResult.Failure(
                ErrorMapper.map(outcome.status, outcome.errorBody ?: "", outcome.contentType, null, null)
                    .withProvider(provider.id)
            )
        }
        if (streamError.isNotEmpty()) {
            interrupted(text)?.let { return it }
            val kind = if (streamError.startsWith("blocked:")) LlmErrorKind.BLOCKED else LlmErrorKind.UNKNOWN
            val msg = if (kind == LlmErrorKind.BLOCKED) {
                "模型拒绝处理这段内容（触发了内容安全策略）。"
            } else {
                "模型服务报错：" + Redactor.scrub(streamError).take(120)
            }
            return LlmResult.Failure(
                LlmError(
                    kind = kind,
                    providerId = provider.id,
                    userMessage = msg,
                    action = if (kind == LlmErrorKind.BLOCKED) RecoveryAction.REWRITE_INPUT else RecoveryAction.RETRY,
                )
            )
        }
        if (!outcome.streamed) {
            val whole = runCatching { adapter.parseWhole(outcome.body ?: "") }.getOrDefault("")
            if (whole.isNotBlank()) {
                text.append(whole)
                runCatching { onDelta(text.toString()) }
            } else if (text.isEmpty()) {
                return LlmResult.Failure(
                    ErrorMapper.map(200, outcome.body ?: "", outcome.contentType, null, null).withProvider(provider.id)
                )
            }
        }

        val result = text.toString()
        if (result.isBlank()) {
            return LlmResult.Failure(
                LlmError(
                    kind = LlmErrorKind.EMPTY,
                    providerId = provider.id,
                    userMessage = "模型这次什么都没说，可以再试一次。",
                    action = RecoveryAction.RETRY,
                )
            )
        }
        val partial = stopReason.equals("length", true) || stopReason.equals("max_tokens", true) ||
            stopReason.equals("MAX_TOKENS", true)
        return LlmResult.Success(result, partial)
    }

    /** 流式版本：边收边发全文快照，最后发一次 Done。失败发一次 Failure。 */
    fun stream(
        provider: Provider,
        key: String,
        messages: List<LlmMessage>,
        temperature: Float = 0.7f,
        maxTokens: Int = 1024,
        timeoutMs: Int = 60_000,
        thinking: ThinkingPlan = ThinkingPlan(),
    ): Flow<StreamEvent> = callbackFlow {
        val job = launch(Dispatchers.IO) {
            try {
                val result = chat(provider, key, messages, temperature, maxTokens, timeoutMs, thinking) { snapshot ->
                    trySend(StreamEvent.Delta(snapshot))
                }
                when (result) {
                    is LlmResult.Success -> {
                        trySend(StreamEvent.Delta(result.text))
                        trySend(StreamEvent.Done)
                    }
                    is LlmResult.Failure -> trySend(StreamEvent.Failure(result.error))
                }
            } catch (t: Throwable) {
                // chat() 内部已兜异常；这里只兜 OOM/协程取消之外的极端情况，保证 channel 一定关
                if (t !is kotlinx.coroutines.CancellationException) {
                    trySend(StreamEvent.Failure(ErrorMapper.fromThrowable(t)))
                } else {
                    throw t
                }
            } finally {
                close()
            }
        }
        awaitClose { job.cancel() }
    }

    /**
     * 已经收到过内容、后面才断（超时 / 断网 / 流里报错）：
     * 保留已生成的文本并标 partial，上层据此显示「继续」而不是清空重来。
     * 一个字都没收到时返回 null，调用方继续走原来的失败分支。
     */
    private fun interrupted(text: StringBuilder): LlmResult.Success? =
        if (text.isBlank()) null else LlmResult.Success(text.toString() + INTERRUPTED_SUFFIX, partial = true)

    /**
     * 400 自愈之一：报错文本是否在说「我不认这个思考参数」。
     *
     * 只做关键词判定、不猜模型名；命中后调用方会删掉请求体里的思考字段再发一次，
     * 所以这里几乎不可能误伤请求（真误伤了也只是少了思考，不会少内容）。
     */
    private fun hitThinkingHint(errorBody: String): Boolean {
        val lower = errorBody.lowercase()
        return THINKING_HINTS.any { lower.contains(it) }
    }

    /**
     * 在已经拼好的请求体字符串上删掉思考字段（三家协议各一处）：
     * OpenAI 顶层 `reasoning_effort`、Anthropic 顶层 `thinking`、Gemini `generationConfig.thinkingConfig`。
     *
     * 刻意用「改字符串」而不是「重新 buildBody」：第一轮可能已被 [healOpenAiBody] 改成了
     * `max_completion_tokens` 并去掉了 temperature，重新拼会把这两处修复一起抹掉。
     * Anthropic 删掉 `thinking` 后留着 `temperature = 1` 与抬高的 `max_tokens` 都是合法值，不用动。
     *
     * @return 删过字段的新 body；没有任何可删的字段时返回 null（调用方据此不重发）
     */
    private fun stripThinkingFields(body: String): String? {
        val root = runCatching { org.json.JSONObject(body) }.getOrNull() ?: return null
        var changed = false
        if (root.has("reasoning_effort")) {
            root.remove("reasoning_effort")
            changed = true
        }
        if (root.has("thinking")) {
            root.remove("thinking")
            changed = true
        }
        val gen = root.optJSONObject("generationConfig")
        if (gen != null && gen.has("thinkingConfig")) {
            gen.remove("thinkingConfig")
            changed = true
        }
        return if (changed) root.toString() else null
    }

    /**
     * 把 400 的请求体改成推理模型认的写法：`max_tokens` → `max_completion_tokens`，去掉 `temperature`。
     * 只依据服务端报错里的参数名触发，不猜模型名；没有可改的字段时返回 null（不重发）。
     */
    private fun healOpenAiBody(errorBody: String, body: String): String? {
        val lower = errorBody.lowercase()
        val paramIssue = lower.contains("max_tokens") ||
            lower.contains("max_completion_tokens") ||
            lower.contains("temperature")
        if (!paramIssue) return null

        val root = runCatching { org.json.JSONObject(body) }.getOrNull() ?: return null
        var changed = false
        if (root.has("max_tokens")) {
            root.put("max_completion_tokens", root.optInt("max_tokens"))
            root.remove("max_tokens")
            changed = true
        }
        if (root.has("temperature")) {
            root.remove("temperature")
            changed = true
        }
        return if (changed) root.toString() else null
    }

    private fun LlmError.withProvider(id: String): LlmError =
        if (providerId.isBlank()) copy(providerId = id) else this
}
