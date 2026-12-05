package com.inkspire.muse.ui.settings

import android.content.Context
import com.inkspire.muse.data.ProviderStore
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.TodoList
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Calendar
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 备份包统计：条数 + 数据文件总字节。
 * 条数来自内存态（Repo / ProviderStore 是唯一真源），字节数来自落盘文件。
 */
data class BackupStats(
    val noteCount: Int,
    val todoCount: Int,
    val folderCount: Int,
    val listCount: Int,
    val trashCount: Int,
    val bytes: Long,
) {
    /** 一行概览，设置页直接用：「笔记 12 条 · 待办 8 条 · 数据 236 KB」 */
    val summary: String
        get() = "笔记 $noteCount 条 · 待办 $todoCount 条 · ${Backup.humanSize(bytes)}"

    /** 一行细节，点开后念给用户听 */
    val detail: String
        get() = "$folderCount 个分类 · $listCount 个清单 · 回收站 $trashCount 条 · 数据文件共 ${Backup.humanSize(bytes)}"
}

/**
 * 本地备份工具（不引任何依赖，纯 java.util.zip）。
 *
 * 口径：
 * - 导出的是「能重建整个 App 数据」的六份 JSON：notes / todos / folders / lists / providers / schema。
 * - providers.json **剔除 apiKey 字段**（Prompt 与 ProviderStore 注释都这么要求），导出包可以随便放。
 * - 写盘位置：`getExternalFilesDir(null)/backups/`（应用专属外部目录，不需要 WRITE_EXTERNAL_STORAGE）。
 * - 修复一致性只做一件事：把指向已删除分类 / 清单的悬空引用归位到默认，并返回处理条数。
 */
object Backup {

    /** 备份包内的 schema 版本号，将来改字段时靠它做迁移。 */
    const val SCHEMA = 1

    private const val DATA_DIR = "data"
    private const val BACKUP_DIR = "backups"
    private const val FILE_NOTES = "notes.json"
    private const val FILE_TODOS = "todos.json"
    private const val FILE_FOLDERS = "folders.json"
    private const val FILE_LISTS = "lists.json"
    private const val FILE_PROVIDERS = "providers.json"

    private val DATA_FILES = listOf(FILE_NOTES, FILE_TODOS, FILE_FOLDERS, FILE_LISTS, FILE_PROVIDERS)

    /**
     * 把当前数据打包成 zip，返回文件；失败返回 null（磁盘满 / 目录不可写）。
     * 纯同步，调用方负责放到 Dispatchers.IO。
     */
    fun export(ctx: Context): File? = runCatching {
        val stamp = System.currentTimeMillis()
        val outDir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, BACKUP_DIR)
        if (!outDir.exists() && !outDir.mkdirs() && !outDir.exists()) {
            throw IOException("备份目录不可写：${outDir.absolutePath}")
        }
        val target = File(outDir, "muse-backup-${stampText(stamp)}.zip")
        val dataDir = File(ctx.filesDir, DATA_DIR)

        val notes = arrayOfNotes()
        val todos = arrayOfTodos()
        val folders = arrayOfFolders()
        val lists = arrayOfLists()
        val providers = arrayOfProviders(File(dataDir, FILE_PROVIDERS))

        val zipBytes = BufferedOutputStream(FileOutputStream(target))
        ZipOutputStream(zipBytes).use { zip ->
            zip.putText(FILE_NOTES, wrapper(notes, stamp).toString())
            zip.putText(FILE_TODOS, wrapper(todos, stamp).toString())
            zip.putText(FILE_FOLDERS, wrapper(folders, stamp).toString())
            zip.putText(FILE_LISTS, wrapper(lists, stamp).toString())
            zip.putText(FILE_PROVIDERS, wrapper(providers, stamp).toString())
            zip.putText("schema.json", schema(stamp, notes.length(), todos.length(), folders.length(), lists.length(), providers.length()).toString(2))
        }
        target
    }.getOrNull()

    /** 存储占用：条数给 UI 用，字节数把六个数据文件累加。 */
    fun stats(ctx: Context): BackupStats {
        val dataDir = File(ctx.filesDir, DATA_DIR)
        var bytes = 0L
        DATA_FILES.forEach { name -> bytes += File(dataDir, name).length() }
        val notes = Repo.notes.value
        val trashed = notes.count { it.trashedAt > 0L }
        return BackupStats(
            noteCount = notes.size - trashed,
            todoCount = Repo.todos.value.size,
            folderCount = Repo.folders.value.size,
            listCount = Repo.lists.value.size,
            trashCount = trashed,
            bytes = bytes,
        )
    }

    /**
     * 修复一致性：笔记的 folderId 指向不存在的分类、待办的 listId 指向不存在的清单，
     * 都归到默认（第一个）分类 / 清单。返回被修复的条数。
     */
    fun repair(ctx: Context): Int {
        val folders = Repo.folders.value
        val lists = Repo.lists.value
        val folderIds = folders.map { it.id }.toSet()
        val listIds = lists.map { it.id }.toSet()
        val defaultFolder = folders.minByOrNull { it.order }?.id ?: ""
        val defaultList = lists.firstOrNull { it.id == TodoList.DEFAULT_ID }?.id
            ?: lists.minByOrNull { it.order }?.id
            ?: ""

        var fixed = 0
        Repo.notes.value.forEach { note ->
            val dangling = note.folderId.isBlank() || note.folderId !in folderIds
            if (dangling && defaultFolder.isNotBlank() && note.folderId != defaultFolder) {
                Repo.setNoteFolder(note.id, defaultFolder)
                fixed++
            }
        }
        Repo.todos.value.forEach { todo ->
            val dangling = todo.listId.isBlank() || todo.listId !in listIds
            if (dangling && defaultList.isNotBlank() && todo.listId != defaultList) {
                Repo.moveTodo(todo.id, defaultList)
                fixed++
            }
        }
        return fixed
    }

    // ------------------------------------------------------------ 序列化

    private fun arrayOfNotes(): JSONArray = JSONArray().apply {
        Repo.notes.value.forEach { put(it.toJson()) }
    }

    private fun arrayOfTodos(): JSONArray = JSONArray().apply {
        Repo.todos.value.forEach { put(it.toJson()) }
    }

    private fun arrayOfFolders(): JSONArray = JSONArray().apply {
        Repo.folders.value.forEach { put(it.toJson()) }
    }

    private fun arrayOfLists(): JSONArray = JSONArray().apply {
        Repo.lists.value.forEach { put(it.toJson()) }
    }

    /** 供应商导出：内存态优先，落盘文件兜底；两种来源都剔除 apiKey。 */
    private fun arrayOfProviders(diskFile: File): JSONArray {
        val out = JSONArray()
        val memory = ProviderStore.providers.value
        if (memory.isNotEmpty()) {
            memory.forEach { provider ->
                out.put(provider.toJson().apply { remove("apiKey") })
            }
            return out
        }
        readDiskItems(diskFile).forEach { raw ->
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@forEach
            obj.remove("apiKey")
            out.put(obj)
        }
        return out
    }

    private fun wrapper(items: JSONArray, stamp: Long): JSONObject = JSONObject().apply {
        // schema 给未来迁移用；version/items 与 JsonFileStore 的落盘格式保持一致，导入可直接复用。
        put("schema", SCHEMA)
        put("version", 1)
        put("exportedAt", stamp)
        put("items", items)
    }

    private fun schema(
        stamp: Long,
        notes: Int,
        todos: Int,
        folders: Int,
        lists: Int,
        providers: Int,
    ): JSONObject = JSONObject().apply {
        put("schema", SCHEMA)
        put("format", "muse-backup")
        put("app", "墨语 ink-muse")
        put("exportedAt", stamp)
        put(
            "note",
            "providers.json 已剔除 apiKey 字段，恢复后需要重新填写密钥；其余文件可直接回灌 JsonFileStore。",
        )
        put(
            "counts",
            JSONObject().apply {
                put("notes", notes)
                put("todos", todos)
                put("folders", folders)
                put("lists", lists)
                put("providers", providers)
            },
        )
        put("files", JSONArray(DATA_FILES + "schema.json"))
    }

    private fun readDiskItems(file: File): List<String> {
        val text = runCatching { if (file.exists() && file.length() > 0L) file.readText() else null }
            .getOrNull() ?: return emptyList()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            out.add(obj.toString())
        }
        return out
    }

    // ------------------------------------------------------------ 小工具

    /** 人类可读体积：B / KB / MB。 */
    fun humanSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }

    /** 文件名时间戳：20261201-2312（不引 java.time，minSdk 23 只有 Calendar）。 */
    private fun stampText(stamp: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = stamp }
        return String.format(
            Locale.US,
            "%04d%02d%02d-%02d%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH),
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
        )
    }

    /** 写一个 UTF-8 文本条目并收尾。 */
    private fun ZipOutputStream.putText(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }
}
