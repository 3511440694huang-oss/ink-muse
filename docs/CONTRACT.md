# 墨语 ink-muse · 施工契约（CONTRACT）

> 全队唯一事实来源。与个人偏好冲突时以本文件为准。本文件只由 lead 改。
> 重建于 2026-12-01 23:2x（原文件被外部进程删除，恢复核心条款）。

## 0. 一句话

**墨语（ink-muse）**：Android 笔记 + 待办 + 可交互桌面小组件 + 可自定义 LLM 供应商的 AI 写作助手，前端 Google(Chromium WebUI) 风格。
与墨笺 InkNote 区分：墨笺是墨水屏零联网本地 Markdown，墨语是日常主力、可联网、AI 增强、有桌面小组件。

- 包名 `com.inkspire.muse`，App 名「墨语」，项目根 `/storage/emulated/0/WORK/01-开发项目/墨语`
- 版本 `1.4.0`（versionCode 5），minSdk 23 / targetSdk 34 / compileSdk 36

## 1. 硬约束（违反即返工）

1. **禁止新增任何第三方依赖**。可用：Compose BOM 2024.02.00（material3 1.2.0 / foundation / material-icons-core）、activity-compose 1.8.2、core-ktx 1.15.0、lifecycle-runtime(-compose) 2.7.0、kotlinx-coroutines（随 Compose 传递）、`org.json`、`java.net.HttpURLConnection`、`javax.crypto`。
   不可用：Room、OkHttp、Retrofit、Gson、kotlinx.serialization、Koin/Hilt、WorkManager、Glance、Navigation-Compose、Accompanist、Coil、Lottie。
2. JSON 一律 `org.json`；网络一律 `HttpURLConnection`；持久化一律走 `Repo`/`JsonFileStore`/`SettingsStore`/`ProviderStore`。
3. **不要自行构建**（lead 独占 Gradle，本机内存小，并发会互踩）。不许改 `build.sh`/`local.properties`/`*.gradle.kts`/`AndroidManifest.xml`。
4. **不要改别人的文件**（见 §3）。需别人改就写进汇报的「依赖」。
5. **禁止占位实现**：不许 `TODO`、`TODO()`、空函数体、`throw NotImplementedError`。
6. Kotlin 2.0.21 / jvmTarget 17；中文注释；KDoc 不写 `\uXXXX`。
7. 数据订阅用 `Repo.notes.collectAsState()`，不要用 `remember { mutableStateOf(Repo.notes.value) }`。

## 2. 构建与验收

```bash
# 只允许在 Debian 运行时（linux_bash / linux_session）里跑，不要在 Termux 里跑
cd /storage/emulated/0/WORK/01-开发项目/墨语
bash build.sh :app:compileDebugKotlin     # 先过 Kotlin
bash build.sh :app:assembleRelease        # 出包
bash build.sh :app:testDebugUnitTest      # 单测（发布前 0 failures）
```
产物 `app/build/outputs/apk/release/app-release.apk`；日志 `/root/muse-build.log`。增量 30–60s。

## 3. 文件所有权

| 线 | owner | 只写这些路径 |
|---|---|---|
| 地基 | lead | `build.sh` `*.gradle.kts` `gradle.properties` `local.properties` `AndroidManifest.xml` `MainActivity.kt` `MuseApp.kt` `data/**` `ui/theme/**` `ui/Nav.kt` `ui/AppRoot.kt` `ui/components/**` `ui/Stubs.kt` `res/values/**` `res/drawable/ic_launcher*` `res/mipmap-*/**` `tools/**` `docs/CONTRACT.md` `docs/INTERFACES.md` |
| 笔记线 | w1 | `ui/notes/**` |
| 待办线 | w2 | `ui/todos/**` |
| AI 线 | w3 | `llm/**`、`ui/ai/**` |
| 小组件线 | w4 | `widget/**`、`res/layout/widget_*.xml`、`res/xml/*_widget_info.xml` |
| 设置线 | lead | `ui/settings/**` |

> 新建目录只许按上表前缀。

## 4. 已完成地基（直接用）

### 4.1 模型 `data/Models.kt`
`Note(id,title,content,folderId,tags:MutableList<String>,pinned,favorite,archived,trashedAt,createdAt,updatedAt,aiSummary)`（派生 `displayTitle/previewText/wordCount`）
`Folder(id,name,order,createdAt)`、`TodoList(id,name,order,createdAt)`（`DEFAULT_ID="inbox"`）
`TodoItem(id,listId,title,note,done,doneAt,priority(0普通/1重要/2紧急),dueAt,createdAt,updatedAt,sourceNoteId,order,subs)`（派生 `isOverdue/isToday`）
`SubTask(id,text,done)`、`Provider(id,name,protocol,baseUrl,apiKey,model,temperature:Float,maxTokens,headers:String,isDefault,createdAt)`（`maskedKey/isUsable`）、`Protocol(OPENAI|ANTHROPIC|GEMINI)`、`Ids`、`Texts(relative/due/preview/count)`
时间统一 epoch millis，`0` = 无。

### 4.2 仓库 `data/Repo.kt`
`notes/folders/lists/todos : StateFlow<List<T>>`；`createNote/updateNote/patchNote/trashNote/restoreNote/deleteNoteForever/emptyTrash/togglePin/toggleFavorite/toggleArchive/setNoteFolder/setNoteTags`；`addFolder/renameFolder/deleteFolder/reorderFolder`；`addList/renameList/deleteList`；`addTodo/addTodos/toggleTodo/updateTodo/deleteTodo/moveTodo/clearCompleted/addSubTask/toggleSubTask`；`searchNotes/searchTodos/todoStats`；`onDataChanged: (() -> Unit)?`。
内存立刻更新、磁盘 debounce 400ms；UI 不要自己保存。

### 4.3 设置 `data/SettingsStore.kt`
`settings: StateFlow<AppSettings>`：`themeMode(0跟随/1浅/2深)`、`fontScale`、`autoSuggest(默认 true)`、`suggestDelayMs`、`aiEnabled(true)`、`defaultProviderId`、`sortNotes`、`notesGrid`、`firstRunDone`、`consent`。

### 4.4 供应商 `data/ProviderStore.kt`
`providers: StateFlow<List<Provider>>`、`presets`（7 个内置）、`byId`、`defaultProvider()`、`save`、`delete`、`setDefault`。

### 4.5 主题 `ui/theme/` 
`MuseTheme(darkTheme){…}` 已包住 AppRoot；`palette(): MusePalette`（page/card/searchField/textPrimary/textSecondary/accent/onAccent/accentContainer/onAccentContainer/danger/separator/hover/selectedBg/selectedText/navBg/isDark）；`MuseMotion`（标准曲线 cubic-bezier(.2,0,0,1)、Toggle 80 / Page 220 / Move 320 / Collapse 460）；`MuseSize`（Touch 48、TopBar 56、Row 56、CardRadius 8、TileRadius 16、NavHeight 64、Fab 56、RootBottomPadding 104）。
**不许在页面里写 `Color(0xFF…)`**。

### 4.6 导航 `ui/Nav.kt`
`sealed interface Screen { Notes, Todos, Settings, Editor(noteId), TodoListDetail(listId), TodoDetail(todoId), Search, Folders, Trash, Providers, ProviderEdit(providerId?), About, AiChat }`
`MuseNavigator { current, stack, canPop, push/pop/replace/resetTo/switchTab }` + `rememberNavigator()`。
每屏签名：`@Composable fun XxxScreen(nav: MuseNavigator)`。

### 4.7 共享组件 `ui/components/`
`MuseTopBar / MuseCollapsibleHeader / MuseSectionHeader / MuseSearchField / MuseButton / MuseIconButton / MuseTag / MuseFab / MuseCheckCircle / MuseCard / MuseDivider / MuseRow / MuseSwitch(checked, onCheckedChange, modifier, enabled) / MuseFilterChip / MuseEmptyState / SparkIcon / MuseFloatingNav`。
缺组件就在自己目录加私有 @Composable，不许复制粘贴一套。

## 5. 视觉：Google / Chromium 风格

| 项 | 值 |
|---|---|
| 主色 | `#0B57D0`（暗色 `#A8C7FA`），唯一强调色 |
| 页面/卡片 | 亮 `#FFFFFF`/`#FFFFFF`（elevation 2dp 分层）；暗 `#202124`/`#292A2D`（1dp 描边） |
| 字号 | 正文 14sp/21sp；次要 13sp；元信息 12sp；列表标题 15sp；页面标题 19–22sp；**不许 30sp 以上** |
| 圆角 | 卡片/输入 8dp、按钮 4dp、胶囊 100dp、悬浮导航 16dp；**禁止 24dp 大圆角** |
| 行高 | 工具栏 56dp、设置行 56dp、卡片内边距 16dp、卡片间距 8dp、页面左右 16dp |
| 点击区 | ≥48dp（视觉可小，外层透明 Box 撑够） |
| 动效 | hover 8%、按下 12%；selected `#E8F0FE`+`#1967D2`；列表重排 `animateItemPlacement` |
| 反例 | 渐变、玻璃、24dp 圆角、两个搜索入口、第二个品牌色、居中 hero |

用户硬指标：顶部栏随滚动消失（不许常驻，收起 460ms 宁慢勿快、要阈值不许一动就收）；位置变化要过渡不瞬移；日夜切换要有过渡；入口不重复；字号偏小一档；文字不挤不裁不溢出；底部导航是**悬浮磁贴**不是通栏吸底；功能默认开启。

## 6. 交互范式

- 新建：笔记页右下 FAB（56dp）；待办页底部固定快速添加行（56dp）+ FAB 详细编辑。
- 空态：居中图标 + 一句人话 + 一个主按钮。
- 多选/菜单：`ModalBottomSheet`，不用 Dialog。
- 删除：进回收站 + Snackbar「已移到回收站 · 撤销」。
- 加载：行内 2dp `LinearProgressIndicator`，不要全屏遮罩。
- 错误：Snackbar 一句人话 + 一个动作。
- 键盘：`adjustResize`，输入区不被底部导航遮住。

## 7. 当前待补（停止并行时的断点）

| 缺的文件 | 归属 | 说明 |
|---|---|---|
| `llm/Anthropic.kt` `Gemini.kt` `HttpTransport.kt` `LlmClient.kt` `prompts/PromptTexts.kt` `SuggestionGate.kt` `AppContext.kt` `SecretVault.kt` `AiAssist.kt` `ReplyParser.kt` | w3 | 已有 Types/SseLineParser/JsonExtract/UrlResolver/Redactor/ErrorMapper/SseFrames/OpenAiCompat 8 个 |
| `ui/ai/ProvidersScreen.kt` `ProviderEditScreen.kt` `AiChatScreen.kt` `SuggestionStrip.kt` | w3 | 未开始 |
| `ui/notes/NoteEditorScreen.kt` `FoldersScreen.kt` | w1 | 已有 NotesKit/NotesScreen/SearchScreen/TrashScreen |
| `ui/todos/TodosScreen.kt` `TodoListScreen.kt` `TodoDetailScreen.kt` `TodoSheet.kt` `QuickParse.kt` `TodoPickers.kt` | w2 | 已有 TodoCommon/TodoBits |
| `widget/**` + `res/layout/widget_*.xml` + `res/xml/*_widget_info.xml` | w4 | 方案在 `docs/proposal-widget.md` |
| 单测 | 各自 | `testDebugUnitTest` 必须 0 failures |

`ui/Stubs.kt` 里被真实实现的函数要删掉（否则重复定义）。骨架期允许用本文件放平 **但必须逐条核实归属**。

## 8. 防污染（新增红线）

本工作区在 2026-12-01 23:00–23:20 被另一套「认知偏差测试 App」的代码写过（`com.inkspire.muse.core.*`、`ui/screens/MuseFormat.kt`、`llm/AnalysisPrompt.kt`），还导致 `docs/CONTRACT.md` 被替换后删除。因此：
1. 任何新出现的 `core/`、`ui/screens/`、`ui/ai/Analysis*.kt` 都不是本项目，直接隔离到 `/tmp/qm-<ts>/`。
2. 改动前 `git status` 不可用（无仓库），所以每轮结束前用 `find app/src -name '*.kt' | sort` 对照 §3 所有权表核对一次。
3. 发现文件被挪走（如 `.legacy-*` 目录），先备份再复位，不要直接重写。

## 9. 汇报格式

```
状态：完成 / 部分完成 / 阻塞
新增文件：<路径逐条>（一句话职责）
未做/做不到：<原因 + 需要 lead 做什么>
依赖别人：<文件/签名，具体到函数名>
自测情况：<能验证的部分>
风险：<最没把握的一点>
```
一句话中文，不要客套。
