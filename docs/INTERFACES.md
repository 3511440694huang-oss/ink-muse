# 跨线接口契约（INTERFACES）

> lead 定的跨线签名。**实现方按此签名写，调用方按此签名用**，谁都不许擅自改。要改先找 lead。
> 现状（1.4.0）：所有屏幕均已实现，`ui/Stubs.kt` 已删除；`widget` 包按 §3 落地。

## 1. 屏幕函数（AppRoot 已按这些签名挂载）

```kotlin
@Composable fun NotesScreen(nav: MuseNavigator)                       // w1
@Composable fun NoteEditorScreen(nav: MuseNavigator, noteId: String)  // w1
@Composable fun SearchScreen(nav: MuseNavigator)                      // w1
@Composable fun TrashScreen(nav: MuseNavigator)                       // w1
@Composable fun FoldersScreen(nav: MuseNavigator)                     // w1
@Composable fun TodosScreen(nav: MuseNavigator)                       // w2
@Composable fun TodoListScreen(nav: MuseNavigator, listId: String)    // w2
@Composable fun TodoDetailScreen(nav: MuseNavigator, todoId: String)  // w2
@Composable fun SettingsScreen(nav: MuseNavigator)                    // w5
@Composable fun ProvidersScreen(nav: MuseNavigator)                   // w3
@Composable fun ProviderEditScreen(nav: MuseNavigator, providerId: String?) // w3
@Composable fun AiChatScreen(nav: MuseNavigator, noteId: String? = null) // w3（从笔记进来带上下文）
@Composable fun AboutScreen(nav: MuseNavigator)                       // w5
```

`MuseNavigator`：`push/pop/replace/resetTo/switchTab/current/stack/canPop`。
`Screen.AiChat(noteId: String? = null)`；小组件深链用 `MainActivity.EXTRA_WIDGET_ROUTE`（`note/todo/todos/notes/search`）+ `EXTRA_WIDGET_TARGET_ID`。

## 2. AI 能力门面（w3 实现，w1/w2 调用）

包 `com.inkspire.muse.llm`，对象 `AiAssist`。**所有方法都不抛异常**，失败返回 `Result.failure(LlmError...)` 或空；UI 不允许被异常打断。

```kotlin
object AiAssist {
    /** 是否有可用供应商（有 Key + 有模型 + aiEnabled）。 */
    fun ready(): Boolean
    /** 未就绪原因，用于 UI 一行提示（“还没配置模型，去设置”）。 */
    fun statusText(): String

    data class Suggestion(val text: String, val kind: String)  // kind = fact|detail|question
    data class ExtractedTodo(val title: String, val dueAt: Long = 0L, val priority: Int = 0)
    data class ClassifySuggestion(val tags: List<String>, val folderName: String?)

    suspend fun suggest(title: String, paragraph: String, previous: String = ""): Result<List<Suggestion>>
    suspend fun polish(text: String): Result<String>
    suspend fun continueText(text: String): Result<String>
    suspend fun summarize(text: String): Result<Pair<String, List<String>>>
    suspend fun extractTodos(title: String, text: String): Result<List<ExtractedTodo>>
    suspend fun suggestTitle(text: String): Result<String>
    suspend fun classify(title: String, text: String, folders: List<String>, tags: List<String>): Result<ClassifySuggestion>
    suspend fun breakdown(title: String): Result<List<String>>
    /** 流式问答：边收边发全文快照（最后一个是完整回答）。 */
    fun ask(question: String, noteTitle: String, noteText: String): kotlinx.coroutines.flow.Flow<String>
    /** 本地规则兜底：不联网也能提取待办。 */
    fun extractTodosLocal(text: String): List<ExtractedTodo>
    /** 本地兜底标题：首行前 20 字。 */
    fun titleLocal(text: String): String
}
```

### 2.1 模型列表（w3，供应商编辑页用）

```kotlin
object ModelCatalog {
    data class ModelOption(val id: String, val label: String = "")
    sealed class ModelListResult {
        data class Success(val options: List<ModelOption>) : ModelListResult()
        data class Failure(val message: String) : ModelListResult()  // 已是人话，可直接显示
    }
    suspend fun fetch(provider: Provider, key: String, headersRaw: String = provider.headers, timeoutMs: Int = 15_000): ModelListResult
}
```

- 三家协议都走 `GET {base}/models`；Anthropic 补 `limit=1000`、Gemini 补 `pageSize=1000`；
- OpenAI 兼容分支在 404 / 空列表时退回 Ollama 原生 `GET /api/tags`；
- 解析与去重是纯函数（`ModelCatalog.parse` / `parseOllamaTags`），Key 只出现在请求头，不落日志。

w1/w2 的用法约定：
- 先用 `AiAssist.ready()` 决定按钮是否可点（不可点时点了给一句 `statusText()` 的 Snackbar 并跳设置）。
- 调用协程里 `runCatching`，失败只在自己区域显示一行灰字，**不要弹窗、不要改正文**。
- 所有 AI 结果先预览再写入。

## 3. 小组件同步（w4 实现，w1/w2 用）

包 `com.inkspire.muse.widget`（已实现：`TodoWidgetProvider` / `NoteWidgetProvider` / `WidgetSystemReceiver` / `TodoWidgetConfigActivity` / `NoteWidgetConfigActivity` / `QuickAddActivity`）：

```kotlin
object WidgetSync {
    /** App 内任意数据变化后调用：刷新全部已添加的小组件（内部在主线程 updateAppWidget）。 */
    fun refreshAll(context: android.content.Context)
    fun refreshTodos(context: android.content.Context)
    fun refreshNotes(context: android.content.Context)
    /** 快速添加用的透明页（小组件「+」入口）。 */
    // QuickAddActivity 在 widget 包内，manifest 由 lead 加
}
```

`Repo.onDataChanged` 的接线由 lead 在 `MuseApp` 做（`Repo.onDataChanged = { WidgetSync.refreshAll(this) }`），w1/w2 **不需要**手动调用刷新；但要保证所有写操作都走 `Repo`（不要直接改 List）。

## 4. 共享 UI 组件（lead 已实现，直接 import）

`com.inkspire.muse.ui.components.*`
`MuseTopBar / MuseCollapsibleHeader / MuseSectionHeader / MuseSearchField / MuseButton / MuseIconButton / MuseTag / MuseFab / MuseCheckCircle / MuseCard / MuseDivider / MuseRow / MuseSwitch / MuseFilterChip / MuseEmptyState / SparkIcon / MuseFloatingNav`
主题：`palette()`（颜色）、`MaterialTheme.typography`、`MuseMotion.*`（动效时长）、`MuseSize.*`（尺寸）。
**不要再自己画一套按钮/卡片**；缺组件就在自己的 ui 目录里加私有 @Composable，并在汇报里说明。

## 5. 状态与协程

- 数据：`Repo.notes.collectAsState()` 等（`androidx.compose.runtime.collectAsState`）。
- 设置：`SettingsStore.settings.collectAsState()`。
- 供应商：`ProviderStore.providers.collectAsState()`。
- 协程作用域：页面内 `rememberCoroutineScope()`；长任务用 `LaunchedEffect`。
- 输入防抖：`LaunchedEffect(text) { delay(x); ... }` 或 `snapshotFlow`。
- **禁止** `GlobalScope`、`runBlocking`（除非在测试）。

## 6. 屏幕何时算「完成」

1. 能编译（你自己推演 Kotlin 语法，别留未定义符号）。
2. 空态、加载态、错误态都有。
3. 所有可点区域 ≥48dp。
4. 列表用 `LazyColumn` + `key = { it.id }`，不用 `Column + forEach` 渲染长列表。
5. 顶栏随滚动收起（root 屏），页面切换/列表重排有动画。
6. 不留 `TODO`。
