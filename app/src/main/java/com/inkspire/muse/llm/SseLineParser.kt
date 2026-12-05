package com.inkspire.muse.llm

/**
 * 一个完整的 SSE 帧（空行才 dispatch）。
 *
 * @param event `event:` 字段，缺省 null（等价于 "message"）
 * @param data 多行 `data:` 已用 `\n` 拼接并去掉末尾换行
 */
data class SseFrame(
    val event: String?,
    val data: String,
    val id: String? = null,
    val retryMs: Long? = null,
)

/** 单帧 data 超过上限时抛出（防御异常服务器把整个文件塞进一条 data 行）。 */
class SseFrameOverflowException(message: String) : Exception(message)

/**
 * 纯 Kotlin 的 SSE 行解析器，零 Android / 零 org.json 依赖，JVM 单测直接跑。
 *
 * 口径（proposal-llm §2.2）：
 * - 行分隔符 `\n` / `\r\n` / `\r` 都接受：调用方按 `\n` 切分时，本类容忍行尾残留的 `\r`；
 *   直接喂 `"\r"` 这类「只有回车的行」也会被当作空行 dispatch；
 * - `field:value`，冒号后的**一个**空格被吃掉，其余空格保留；
 * - `:` 开头是注释（`ping` / keep-alive），直接丢弃；
 * - 多行 `data:` 用 `\n` 合并，dispatch 时去掉最后一个换行；
 * - 空行 dispatch；单帧 data 超过 [MAX_DATA_BYTES] 立刻抛 [SseFrameOverflowException]。
 */
class SseLineParser(private val maxDataBytes: Int = MAX_DATA_BYTES) {

    companion object {
        /** 单帧 data 上限 256KB。 */
        const val MAX_DATA_BYTES: Int = 256 * 1024
    }

    private val data = StringBuilder()
    private var event: String? = null
    private var id: String? = null
    private var retryMs: Long? = null

    /** 喂一行；只有空行才可能返回非 null。 */
    fun feed(rawLine: String): SseFrame? {
        var line = rawLine
        // 容忍 \r\n / 裸 \r：行尾的所有回车都吃掉（"data: x\r\r" 也当 "data: x"）
        while (line.isNotEmpty() && line[line.length - 1] == '\r') {
            line = line.substring(0, line.length - 1)
        }
        // 首行 BOM
        if (line.isNotEmpty() && line[0] == '\uFEFF') line = line.substring(1)

        if (line.isEmpty()) return dispatch()

        // 注释 / 心跳
        if (line[0] == ':') return null

        val colon = line.indexOf(':')
        val field: String
        val value: String
        if (colon < 0) {
            // 只有字段名，按 SSE 规范 value 视为空串
            field = line
            value = ""
        } else {
            field = line.substring(0, colon)
            var v = line.substring(colon + 1)
            if (v.startsWith(" ")) v = v.substring(1)
            value = v
        }

        when (field) {
            "data" -> {
                data.append(value).append('\n')
                if (data.length > maxDataBytes) {
                    reset()
                    throw SseFrameOverflowException("SSE 单帧数据超过 ${maxDataBytes} 字节，已中止")
                }
            }
            "event" -> event = value
            "id" -> id = value
            "retry" -> retryMs = value.trim().toLongOrNull()
            else -> Unit // 未知字段按规范忽略
        }
        return null
    }

    /** 清空未完成的帧（重连 / 取消时调用）。 */
    fun reset() {
        data.setLength(0)
        event = null
        id = null
        retryMs = null
    }

    private fun dispatch(): SseFrame? {
        val hasData = data.isNotEmpty()
        val ev = event
        val frameId = id
        val frameRetry = retryMs

        val payload = if (hasData && data[data.length - 1] == '\n') {
            data.substring(0, data.length - 1)
        } else {
            data.toString()
        }
        reset()

        // 只有注释后空行 / 纯空行：没有可派发的事件
        if (!hasData && ev == null) return null
        return SseFrame(event = ev, data = payload, id = frameId, retryMs = frameRetry)
    }
}
