package com.inkspire.muse.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * 全应用唯一数据源。内存态用 StateFlow 暴露给 Compose / 小组件，磁盘写入延迟合并（debounce 400ms）。
 *
 * 约定（全队必须遵守）：
 * - 所有写操作只能走本对象，UI 不直接改 List。
 * - StateFlow 里是「全部数据」，过滤（归档/回收站/清单）由 UI 决定，避免多份视图状态不同步。
 * - 写操作同步更新内存（StateFlow 立刻 emit），磁盘异步落盘。
 */
object Repo {

    private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var initialized = false

    private lateinit var notesFile: File
    private lateinit var foldersFile: File
    private lateinit var listsFile: File
    private lateinit var todosFile: File

    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    private val _folders = MutableStateFlow<List<Folder>>(emptyList())
    private val _lists = MutableStateFlow<List<TodoList>>(emptyList())
    private val _todos = MutableStateFlow<List<TodoItem>>(emptyList())

    val notes: StateFlow<List<Note>> = _notes.asStateFlow()
    val folders: StateFlow<List<Folder>> = _folders.asStateFlow()
    val lists: StateFlow<List<TodoList>> = _lists.asStateFlow()
    val todos: StateFlow<List<TodoItem>> = _todos.asStateFlow()

    private var saveNotesJob: Job? = null
    private var saveTodosJob: Job? = null
    private var saveFoldersJob: Job? = null
    private var saveListsJob: Job? = null

    /** 数据盘变化回调：小组件用它做刷新（App 进程内）。 */
    var onDataChanged: (() -> Unit)? = null

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        appContext = context.applicationContext
        val dir = File(context.filesDir, "data").apply { mkdirs() }
        notesFile = File(dir, "notes.json")
        foldersFile = File(dir, "folders.json")
        listsFile = File(dir, "lists.json")
        todosFile = File(dir, "todos.json")

        val loadedFolders = JsonFileStore.readItems(foldersFile).mapNotNull {
            runCatching { Folder.fromJson(org.json.JSONObject(it)) }.getOrNull()
        }.toMutableList()
        if (loadedFolders.isEmpty()) {
            loadedFolders.add(Folder(Ids.new(), "默认", 0, System.currentTimeMillis()))
        }
        _folders.value = loadedFolders.sortedBy { it.order }

        val loadedLists = JsonFileStore.readItems(listsFile).mapNotNull {
            runCatching { TodoList.fromJson(org.json.JSONObject(it)) }.getOrNull()
        }.toMutableList()
        if (loadedLists.isEmpty()) {
            loadedLists.add(TodoList(TodoList.DEFAULT_ID, "待办", 0, System.currentTimeMillis()))
        }
        _lists.value = loadedLists.sortedBy { it.order }

        _notes.value = JsonFileStore.readItems(notesFile).mapNotNull {
            runCatching { Note.fromJson(org.json.JSONObject(it)) }.getOrNull()
        }
        _todos.value = JsonFileStore.readItems(todosFile).mapNotNull {
            runCatching { TodoItem.fromJson(org.json.JSONObject(it)) }.getOrNull()
        }
    }

    // ------------------------------------------------------------ 磁盘

    /**
     * 序列化 + 落盘统一在这里做容错：写盘失败（磁盘满 / 权限 / 数据里出现非法值）只丢这一次保存，
     * 不把异常抛到 IO 协程上——那会走默认异常处理器直接崩掉进程。
     */
    private fun persist(file: File, items: () -> List<String>) {
        runCatching { JsonFileStore.writeItems(file, items()) }
        runCatching { onDataChanged?.invoke() }
    }

    private fun scheduleSaveNotes() {
        saveNotesJob?.cancel()
        val snapshot = _notes.value
        saveNotesJob = scope.launch {
            delay(400)
            persist(notesFile) { snapshot.map { it.toJson().toString() } }
        }
    }

    private fun scheduleSaveTodos() {
        saveTodosJob?.cancel()
        val snapshot = _todos.value
        saveTodosJob = scope.launch {
            delay(400)
            persist(todosFile) { snapshot.map { it.toJson().toString() } }
        }
    }

    private fun scheduleSaveFolders() {
        saveFoldersJob?.cancel()
        val snapshot = _folders.value
        saveFoldersJob = scope.launch {
            delay(400)
            persist(foldersFile) { snapshot.map { it.toJson().toString() } }
        }
    }

    private fun scheduleSaveLists() {
        saveListsJob?.cancel()
        val snapshot = _lists.value
        saveListsJob = scope.launch {
            delay(400)
            persist(listsFile) { snapshot.map { it.toJson().toString() } }
        }
    }

    /**
     * 立即落盘：小组件广播路径专用（接收器结束后进程随时可能被杀，不能等 400ms debounce）。
     * 同步写文件，只允许在后台线程调用。
     */
    fun flush() {
        if (!initialized) return
        saveNotesJob?.cancel()
        saveTodosJob?.cancel()
        saveFoldersJob?.cancel()
        saveListsJob?.cancel()
        runCatching { JsonFileStore.writeItems(notesFile, _notes.value.map { it.toJson().toString() }) }
        runCatching { JsonFileStore.writeItems(foldersFile, _folders.value.map { it.toJson().toString() }) }
        runCatching { JsonFileStore.writeItems(listsFile, _lists.value.map { it.toJson().toString() }) }
        runCatching { JsonFileStore.writeItems(todosFile, _todos.value.map { it.toJson().toString() }) }
    }

    // ------------------------------------------------------------ 笔记

    fun note(id: String): Note? = _notes.value.firstOrNull { it.id == id }

    fun createNote(title: String = "", content: String = "", folderId: String = ""): Note {
        val now = System.currentTimeMillis()
        val note = Note(
            id = Ids.new(),
            title = title,
            content = content,
            folderId = folderId.ifBlank { _folders.value.firstOrNull()?.id ?: "" },
            createdAt = now,
            updatedAt = now,
        )
        _notes.value = listOf(note) + _notes.value
        scheduleSaveNotes()
        return note
    }

    /** 整体覆盖（编辑器按需调用；不改 createdAt）。 */
    fun updateNote(note: Note) {
        val next = _notes.value.map { if (it.id == note.id) note.copy(updatedAt = System.currentTimeMillis()) else it }
        _notes.value = next
        scheduleSaveNotes()
    }

    /**
     * 局部更新一篇笔记：**copy-on-write**。
     *
     * 不能就地改传入的 Note：那样新旧两个 List 里的元素还是同一批对象，`Note` 又是 data class，
     * 两个 List 的 equals 恒成立，`_notes.value = next` 会被 StateFlow 的等值去重吃掉、根本不发射，
     * 订阅者（回收站还原、置顶/收藏等）看不到变化。同时写盘协程在 IO 线程遍历这批对象做序列化，
     * 主线程再改它们（尤其 tags 的 clear/addAll）会抛 ConcurrentModificationException。
     * 换成新实例后，已发布的 Note 事实上不可变，订阅与后台序列化都安全。
     */
    fun patchNote(id: String, touch: Boolean = true, block: (Note) -> Unit) {
        var changed = false
        val next = _notes.value.map {
            if (it.id == id) {
                val copy = it.copy(tags = it.tags.toMutableList())
                block(copy)
                // touch=false：批量改标签这类「不改正文」的写入不该刷新更新时间，
                // 否则列表排序会整体跳动，每日回顾的「近 2 天」池子也会被清空。
                if (touch) copy.updatedAt = System.currentTimeMillis()
                changed = true
                copy
            } else {
                it
            }
        }
        if (changed) {
            _notes.value = next
            scheduleSaveNotes()
        }
    }

    fun trashNote(id: String) = patchNote(id) { it.trashedAt = System.currentTimeMillis() }

    fun restoreNote(id: String) = patchNote(id) { it.trashedAt = 0L }

    fun deleteNoteForever(id: String) {
        _notes.value = _notes.value.filterNot { it.id == id }
        scheduleSaveNotes()
    }

    fun emptyTrash(): Int {
        val removed = _notes.value.count { it.trashedAt > 0 }
        _notes.value = _notes.value.filterNot { it.trashedAt > 0 }
        scheduleSaveNotes()
        return removed
    }

    fun togglePin(id: String) = patchNote(id) { it.pinned = !it.pinned }
    fun toggleFavorite(id: String) = patchNote(id) { it.favorite = !it.favorite }
    fun toggleArchive(id: String) = patchNote(id) { it.archived = !it.archived }
    fun setNoteFolder(id: String, folderId: String) = patchNote(id) { it.folderId = folderId }

    fun setNoteTags(id: String, tags: List<String>, touch: Boolean = true) = patchNote(id, touch) { n ->
        // 整体换新 list，不 clear/addAll：原地改会被后台序列化线程同时遍历到
        n.tags = tags.filter { it.isNotBlank() }.distinct().toMutableList()
    }

    // ------------------------------------------------------------ 分类

    fun folder(id: String): Folder? = _folders.value.firstOrNull { it.id == id }

    fun addFolder(name: String): Folder {
        val f = Folder(Ids.new(), name.trim(), (_folders.value.maxOfOrNull { it.order } ?: -1) + 1, System.currentTimeMillis())
        _folders.value = _folders.value + f
        scheduleSaveFolders()
        return f
    }

    fun renameFolder(id: String, name: String) {
        _folders.value = _folders.value.map { if (it.id == id) it.copy(name = name.trim()) else it }
        scheduleSaveFolders()
    }

    /** 删除分类：其下笔记回到第一个分类（不删笔记）。 */
    fun deleteFolder(id: String) {
        if (_folders.value.size <= 1) return
        val fallback = _folders.value.firstOrNull { it.id != id }?.id ?: return
        _folders.value = _folders.value.filterNot { it.id == id }
        _notes.value = _notes.value.map { if (it.folderId == id) it.copy(folderId = fallback) else it }
        scheduleSaveFolders()
        scheduleSaveNotes()
    }

    fun reorderFolder(id: String, newOrder: Int) {
        _folders.value = _folders.value.map { if (it.id == id) it.copy(order = newOrder) else it }
        scheduleSaveFolders()
    }

    // ------------------------------------------------------------ 待办清单

    fun list(id: String): TodoList? = _lists.value.firstOrNull { it.id == id }

    fun addList(name: String): TodoList {
        val l = TodoList(Ids.new(), name.trim(), (_lists.value.maxOfOrNull { it.order } ?: -1) + 1, System.currentTimeMillis())
        _lists.value = _lists.value + l
        scheduleSaveLists()
        return l
    }

    fun renameList(id: String, name: String) {
        _lists.value = _lists.value.map { if (it.id == id) it.copy(name = name.trim()) else it }
        scheduleSaveLists()
    }

    /** 删除清单：连同其待办一起删（调用方需二次确认）。 */
    fun deleteList(id: String) {
        if (_lists.value.size <= 1) return
        _lists.value = _lists.value.filterNot { it.id == id }
        _todos.value = _todos.value.filterNot { it.listId == id }
        scheduleSaveLists()
        scheduleSaveTodos()
    }

    // ------------------------------------------------------------ 待办

    fun todo(id: String): TodoItem? = _todos.value.firstOrNull { it.id == id }

    fun addTodo(
        listId: String,
        title: String,
        dueAt: Long = 0L,
        priority: Int = 0,
        sourceNoteId: String = "",
    ): TodoItem {
        val now = System.currentTimeMillis()
        val todo = TodoItem(
            id = Ids.new(),
            listId = listId.ifBlank { _lists.value.firstOrNull()?.id ?: TodoList.DEFAULT_ID },
            title = title.trim(),
            priority = priority,
            dueAt = dueAt,
            createdAt = now,
            updatedAt = now,
            sourceNoteId = sourceNoteId,
            order = (_todos.value.maxOfOrNull { it.order } ?: -1) + 1,
        )
        _todos.value = _todos.value + todo
        scheduleSaveTodos()
        return todo
    }

    /** 批量添加（AI 提取待办 / 备份导入）。返回真正新增的条数。 */
    fun addTodos(items: List<TodoItem>): Int {
        if (items.isEmpty()) return 0
        val existing = _todos.value.toMutableList()
        val titles = existing.map { it.title.trim() to it.listId }.toSet()
        var added = 0
        var order = (existing.maxOfOrNull { it.order } ?: -1)
        items.forEach { t ->
            if ((t.title.trim() to t.listId) !in titles) {
                order += 1
                existing.add(t.copy(order = order))
                added++
            }
        }
        if (added > 0) {
            _todos.value = existing
            scheduleSaveTodos()
        }
        return added
    }

    fun toggleTodo(id: String): TodoItem? {
        var result: TodoItem? = null
        _todos.value = _todos.value.map {
            if (it.id == id) {
                val next = it.copy(done = !it.done, doneAt = if (!it.done) System.currentTimeMillis() else 0L)
                result = next
                next
            } else it
        }
        if (result != null) scheduleSaveTodos()
        return result
    }

    fun updateTodo(todo: TodoItem) {
        _todos.value = _todos.value.map {
            if (it.id == todo.id) todo.copy(updatedAt = System.currentTimeMillis()) else it
        }
        scheduleSaveTodos()
    }

    /**
     * 删除待办并返回被删的那条（供 8s 撤销用）；id 不存在时返回 null。
     * 调用点可以忽略返回值，行为与原来的 Unit 版一致。
     */
    fun deleteTodo(id: String): TodoItem? {
        val removed = _todos.value.firstOrNull { it.id == id } ?: return null
        _todos.value = _todos.value.filterNot { it.id == id }
        scheduleSaveTodos()
        return removed
    }

    /**
     * 撤销删除：按原字段插回（保留 id / order / 时间戳 / 子任务）。
     * 列表展示按懒分组 + 排序算，不依赖数组位置，所以直接追加即可回到原来的位置。
     */
    fun restoreTodo(todo: TodoItem) {
        if (_todos.value.any { it.id == todo.id }) return
        _todos.value = _todos.value + todo
        scheduleSaveTodos()
    }

    fun moveTodo(id: String, listId: String) {
        _todos.value = _todos.value.map {
            if (it.id == id) it.copy(listId = listId, updatedAt = System.currentTimeMillis()) else it
        }
        scheduleSaveTodos()
    }

    fun clearCompleted(listId: String): Int {
        val n = _todos.value.count { it.listId == listId && it.done }
        _todos.value = _todos.value.filterNot { it.listId == listId && it.done }
        scheduleSaveTodos()
        return n
    }

    fun addSubTask(todoId: String, text: String) {
        val t = todo(todoId) ?: return
        // 换新 subs list 再整体写回：原地 add 会让后台序列化线程同时遍历到
        updateTodo(t.copy(subs = (t.subs + SubTask(Ids.new(), text.trim())).toMutableList()))
    }

    fun toggleSubTask(todoId: String, subId: String) {
        val t = todo(todoId) ?: return
        val next = t.subs.map { if (it.id == subId) it.copy(done = !it.done) else it }.toMutableList()
        updateTodo(t.copy(subs = next))
    }

    // ------------------------------------------------------------ 统计/查询

    fun activeNotes(): List<Note> = _notes.value.filter { it.trashedAt == 0L && !it.archived }

    fun searchNotes(query: String): List<Note> {
        if (query.isBlank()) return emptyList()
        val q = query.trim()
        return _notes.value.filter {
            it.trashedAt == 0L && (it.title.contains(q, true) || it.content.contains(q, true) ||
                it.tags.any { tag -> tag.contains(q, true) })
        }
    }

    fun searchTodos(query: String): List<TodoItem> {
        if (query.isBlank()) return emptyList()
        val q = query.trim()
        return _todos.value.filter { it.title.contains(q, true) || it.note.contains(q, true) }
    }

    fun todoStats(listId: String?): Pair<Int, Int> {
        val scope = if (listId == null) _todos.value else _todos.value.filter { it.listId == listId }
        return scope.count { it.done } to scope.size
    }

    // ------------------------------------------------------------ 桌面小组件取数

    /**
     * 待办小组件的数据源：只取未完成，按「逾期 → 今天 → 未来 → 无日期」分组，
     * 组内 priority 降序、dueAt 升序、createdAt 升序。排序放这里，组件不自己排。
     *
     * @param target "all" 或某个 listId
     * @param filter "today" 只含今天之前到期的（含逾期），"all" 全部未完成
     */
    fun widgetTodos(target: String, filter: String, limit: Int = 8): List<TodoItem> {
        val now = System.currentTimeMillis()
        val end = widgetEndOfToday()
        val open = _todos.value.filter { todo ->
            !todo.done &&
                (target == "all" || todo.listId == target) &&
                (filter != "today" || (todo.dueAt in 1 until end))
        }
        fun bucket(todo: TodoItem): Int = when {
            todo.dueAt in 1 until now -> 0
            todo.dueAt in 1 until end -> 1
            todo.dueAt >= end -> 2
            else -> 3
        }
        return open.sortedWith(
            compareBy<TodoItem> { bucket(it) }
                .thenByDescending { it.priority }
                .thenBy { if (it.dueAt <= 0L) Long.MAX_VALUE else it.dueAt }
                .thenBy { it.createdAt }
        ).take(limit)
    }

    /** 今天（含逾期）的完成进度：done / total。 */
    fun widgetTodayProgress(target: String): Pair<Int, Int> {
        val end = widgetEndOfToday()
        val today = _todos.value.filter {
            (target == "all" || it.listId == target) && it.dueAt in 1 until end
        }
        return today.count { it.done } to today.size
    }

    /** 笔记小组件的数据源：置顶优先，其余按更新时间倒序；排除归档与回收站。 */
    fun widgetNotes(scope: String, limit: Int = 8): List<Note> {
        val live = _notes.value.filter { it.trashedAt == 0L && !it.archived }
            .filter {
                when {
                    scope == "fav" -> it.favorite
                    scope.startsWith("folder:") -> it.folderId == scope.removePrefix("folder:")
                    else -> true
                }
            }
        return live.sortedWith(
            compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt }
        ).take(limit)
    }

    private fun widgetEndOfToday(): Long {
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.HOUR_OF_DAY, 23)
        cal.set(java.util.Calendar.MINUTE, 59)
        cal.set(java.util.Calendar.SECOND, 59)
        cal.set(java.util.Calendar.MILLISECOND, 999)
        return cal.timeInMillis + 1
    }

    /** 清空内存（测试用）。 */
    fun resetForTest() {
        _notes.value = emptyList()
        _folders.value = emptyList()
        _lists.value = emptyList()
        _todos.value = emptyList()
    }
}
