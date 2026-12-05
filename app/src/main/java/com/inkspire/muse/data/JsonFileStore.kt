package com.inkspire.muse.data

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 极简 JSON 文件存储：原子写 + 读取容错 + 单份 .bak。
 * 不引数据库（本机构建约束），笔记量在数千条量级内读写足够快。
 */
object JsonFileStore {

    /** .bak 的最短刷新间隔：每次保存都整库拷一份的话，写盘量会翻倍，对闪存也不友好。 */
    private const val BAK_INTERVAL_MS = 10 * 60 * 1000L

    /** 各文件上次成功写 .bak 的时刻（key = 文件名）。写盘可能来自不同线程，用并发 Map。 */
    private val bakAt = ConcurrentHashMap<String, Long>()

    fun readItems(file: File): List<String> {
        val text = readTextSafe(file) ?: return emptyList()
        return try {
            val root = org.json.JSONObject(text)
            val arr = root.optJSONArray("items") ?: return emptyList()
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) out.add(arr.getJSONObject(i).toString())
            out
        } catch (t: Throwable) {
            // 主文件损坏：退回 .bak
            val bak = File(file.parentFile, file.name + ".bak")
            val bakText = readTextSafe(bak) ?: return emptyList()
            try {
                val arr = org.json.JSONObject(bakText).optJSONArray("items") ?: return emptyList()
                val out = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) out.add(arr.getJSONObject(i).toString())
                out
            } catch (t2: Throwable) {
                emptyList()
            }
        }
    }

    /**
     * 写 `{"version":1,"items":[...]}`。
     *
     * items 进来时已经是每条各自序列化好的 JSON 文本（调用方都是 `xxx.toJson().toString()`），
     * 这里直接拼接即可，不再 `JSONObject(it)` 反解析 + `root.toString()` 整树重序列化——
     * 那样每次保存都在几 MB 数据上多做一遍解析和一遍序列化。
     */
    fun writeItems(file: File, items: List<String>) {
        val capacity = items.sumOf { it.length.toLong() + 1L }
            .coerceIn(64L, (8L shl 20))
            .toInt()
        val sb = StringBuilder(capacity)
        sb.append("{\"version\":1,\"items\":[")
        var first = true
        for (item in items) {
            if (!first) sb.append(',')
            first = false
            sb.append(item)
        }
        sb.append("]}")
        writeTextAtomic(file, sb.toString())
    }

    fun readTextSafe(file: File): String? = try {
        if (file.exists() && file.length() > 0) file.readText() else null
    } catch (t: Throwable) {
        null
    }

    /**
     * 先写 .tmp 再改名；改名失败时直接覆盖写，保证不丢最新数据。
     *
     * .bak 只在「还没有」或「距上次拷贝超过 10 分钟」时刷新：原子写已经保证主文件不会是半截，
     * .bak 只需要兜住逻辑层把数据写坏的情况，没必要每次保存都整库再拷一遍。
     */
    fun writeTextAtomic(file: File, text: String) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text)
            if (file.exists()) {
                val bak = File(file.parentFile, file.name + ".bak")
                val now = System.currentTimeMillis()
                val last = bakAt[file.name] ?: 0L
                if (!bak.exists() || now - last > BAK_INTERVAL_MS) {
                    try {
                        bak.delete()
                        file.copyTo(bak, overwrite = true)
                        bakAt[file.name] = now
                    } catch (_: Throwable) {
                    }
                }
            }
            if (!tmp.renameTo(file)) {
                file.writeText(text)
                tmp.delete()
            }
        } catch (t: Throwable) {
            // 磁盘满 / 权限异常：不崩溃，下一次保存会重试
        }
    }
}
