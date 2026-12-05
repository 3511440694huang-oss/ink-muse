package com.inkspire.muse.llm

/**
 * 实时建议的触发闸门（proposal-llm §5.1）。纯逻辑、可单测，把「骚扰控制」变成可验证的函数。
 *
 * 判定顺序：开关 → 焦点 → IME 组合中 → 有选区 → 字数 → 停顿/节流 → 同段去重 → 熔断。
 */
data class EditorSnapshot(
    val paragraph: String,
    val hasSelection: Boolean,
    /** 输入法正在组词（拼音候选未上屏）。此时发请求等于白花钱且建议会错位。 */
    val composing: Boolean,
    val charCount: Int,
    val focused: Boolean,
)

data class GateDecision(val allow: Boolean, val reason: String) {
    companion object {
        val YES = GateDecision(true, "ok")
    }
}

/** 每个文档一份的建议历史（内存态，进程内有效）。 */
class SuggestionHistory {
    var lastRequestAt: Long = 0L
    var lastHash: String = ""
    var lastAdoptedAt: Long = 0L
    var consecutiveDismissed: Int = 0
    var muteUntil: Long = 0L
    val dismissedHashes: MutableSet<String> = mutableSetOf()

    fun dismiss(hash: String, now: Long) {
        dismissedHashes.add(hash)
        consecutiveDismissed += 1
        // 连忽略 3 条 → 本段静音 10 分钟
        if (consecutiveDismissed >= 3) muteUntil = now + 10 * 60_000L
    }

    fun adopt(hash: String, now: Long) {
        lastHash = hash
        lastAdoptedAt = now
        consecutiveDismissed = 0
    }

    fun reset() {
        dismissedHashes.clear()
        consecutiveDismissed = 0
        muteUntil = 0L
        lastHash = ""
    }
}

object SuggestionGate {

    /** 段落最短 20 字、全文最短 40 字才给建议（空文档打扰 = 最差体验）。 */
    const val MIN_PARAGRAPH = 20
    const val MIN_DOC = 40
    /** 两次请求至少间隔 12 秒。 */
    const val MIN_INTERVAL_MS = 12_000L

    fun hashOf(paragraph: String): Int {
        val normalized = paragraph.replace(Regex("\\s+"), "").trim()
        var h = 17
        for (ch in normalized) h = h * 31 + ch.code
        return h
    }

    fun decide(
        snap: EditorSnapshot,
        now: Long,
        hist: SuggestionHistory,
        enabled: Boolean,
    ): GateDecision {
        if (!enabled) return GateDecision(false, "disabled")
        if (!snap.focused) return GateDecision(false, "unfocused")
        if (snap.composing) return GateDecision(false, "composing")
        if (snap.hasSelection) return GateDecision(false, "selection")
        if (now < hist.muteUntil) return GateDecision(false, "muted")

        val para = snap.paragraph.trim()
        if (para.length < MIN_PARAGRAPH) return GateDecision(false, "paragraph_short")
        if (snap.charCount < MIN_DOC) return GateDecision(false, "doc_short")
        if (hist.lastRequestAt > 0 && now - hist.lastRequestAt < MIN_INTERVAL_MS) {
            return GateDecision(false, "throttled")
        }

        val h = hashOf(para).toString()
        if (h == hist.lastHash) return GateDecision(false, "same_paragraph")
        if (h in hist.dismissedHashes) return GateDecision(false, "dismissed_before")

        return GateDecision.YES
    }

    /** 允许发请求前调用，记录时间点。 */
    fun markRequested(hist: SuggestionHistory, paragraph: String, now: Long) {
        hist.lastRequestAt = now
        hist.lastHash = hashOf(paragraph).toString()
    }
}
