package com.inkspire.muse.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** 一次 HTTP 往返的结果。status = 0 表示没拿到响应（见 [throwable]）。 */
data class HttpOutcome(
    val status: Int,
    val contentType: String?,
    val body: String?,
    val errorBody: String?,
    val throwable: Throwable?,
    val streamed: Boolean,
)

/**
 * 全应用唯一的网络 I/O（proposal-llm §2）。
 *
 * 四条红线：
 * 1. 必须用 `InputStreamReader(UTF_8)` 逐行读——按字节块切 UTF-8 会把中文/emoji 切坏；
 * 2. 取消要能打断阻塞的 `readLine()`：`Job.invokeOnCompletion` 里 `disconnect()`；
 * 3. 非 2xx 读 `errorStream`（≤64KB）交给 [ErrorMapper]，不抛给上层；
 * 4. 3xx 不交给 HttpURLConnection 自动跟：每一跳都过 [NetworkPolicy.checkRedirect]，
 *    公网明文 http 直接中止。否则一个 https 网关只要回 3xx 到 `http://` 公网，
 *    带鉴权的请求就绕过了保存时的白名单。
 */
object HttpTransport {

    /** 最多跟随 3 跳重定向（含首跳最多 4 次请求），超过即中止。 */
    private const val MAX_REDIRECTS = 3

    /** 重定向被安全策略拒绝、Location 无法解析或跳数超限。 */
    class RedirectBlockedException(message: String) : IOException(message)

    suspend fun execute(
        url: String,
        headers: Map<String, String>,
        body: String,
        timeoutMs: Int,
        maxBytes: Int = 8 shl 20,
        /** GET 用于拉取模型列表；默认 POST，保持原有调用方不变。 */
        method: String = "POST",
        onLine: (String) -> Unit = {},
    ): HttpOutcome = withContext(Dispatchers.IO) {
        var currentUrl = url
        var currentMethod = method
        var currentBody = body
        var hops = 0
        // 取消钩子始终断开「当前这一次」连接
        var conn: HttpURLConnection? = null
        val cancelHook = coroutineContext[Job]?.invokeOnCompletion {
            runCatching { conn?.disconnect() }
        }
        try {
            while (true) {
                val bodyless = currentMethod == "GET" || currentMethod == "HEAD"
                val payload = if (bodyless) ByteArray(0) else currentBody.toByteArray(Charsets.UTF_8)
                val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = currentMethod
                    doOutput = !bodyless
                    useCaches = false
                    // 见类注释第 4 条：3xx 由本类手动跟，逐跳过安全策略
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = timeoutMs.coerceAtLeast(5_000)
                    if (!bodyless) setFixedLengthStreamingMode(payload.size)
                }
                conn = connection
                for ((k, v) in headers) {
                    runCatching { connection.setRequestProperty(k, v) }
                }
                if (!bodyless) {
                    connection.outputStream.use { out ->
                        out.write(payload)
                        out.flush()
                    }
                }

                val status = connection.responseCode
                val contentType = runCatching { connection.contentType }.getOrNull()

                if (isRedirect(status)) {
                    if (hops >= MAX_REDIRECTS) {
                        return@withContext blocked("重定向超过 $MAX_REDIRECTS 跳，已中止")
                    }
                    val location = runCatching { connection.getHeaderField("Location") }.getOrNull()
                    when (val decision = NetworkPolicy.checkRedirect(currentUrl, location.orEmpty())) {
                        is NetworkPolicy.RedirectDecision.Rejected ->
                            return@withContext blocked("跳转被拒绝：${decision.reason}")
                        is NetworkPolicy.RedirectDecision.Follow -> {
                            // 303（以及 301/302 上的非 GET/HEAD）按浏览器语义降级为 GET，不把请求体重放到新地址；
                            // 307/308 保留原方法和请求体。
                            if (status == 303 || status == 301 || status == 302) {
                                if (currentMethod != "GET" && currentMethod != "HEAD") {
                                    currentMethod = "GET"
                                    currentBody = ""
                                }
                            }
                            currentUrl = decision.url
                            hops++
                            runCatching { connection.disconnect() }
                            continue
                        }
                    }
                }

                if (status !in 200..299) {
                    val err = runCatching { readLimited(connection.errorStream, 64 shl 10) }.getOrNull() ?: ""
                    return@withContext HttpOutcome(status, contentType, null, err, null, false)
                }

                if (contentType?.contains("event-stream", ignoreCase = true) == true) {
                    val stream = connection.inputStream
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            onLine(line)
                        }
                    }
                    return@withContext HttpOutcome(status, contentType, null, null, null, true)
                }

                val whole = runCatching { readLimited(connection.inputStream, maxBytes) }.getOrNull() ?: ""
                return@withContext HttpOutcome(status, contentType, whole, null, null, false)
            }
            // while(true) 只在上面的 return 里退出；这行只为让 try 表达式收敛成 HttpOutcome
            return@withContext blocked("重定向流程异常")
        } catch (t: Throwable) {
            return@withContext HttpOutcome(0, null, null, null, t, false)
        } finally {
            runCatching { cancelHook?.dispose() }
            runCatching { conn?.disconnect() }
        }
    }

    private fun isRedirect(status: Int): Boolean =
        status == 301 || status == 302 || status == 303 || status == 307 || status == 308

    private fun blocked(reason: String): HttpOutcome =
        HttpOutcome(0, null, null, null, RedirectBlockedException(reason), false)

    private fun readLimited(stream: InputStream?, limit: Int): String {
        if (stream == null) return ""
        val buf = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        stream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                val take = minOf(n, limit - total)
                if (take > 0) out.write(buf, 0, take)
                total += take
                if (total >= limit) break
            }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}
