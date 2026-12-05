# 墨语 ink-muse · 1.6.0 施工契约

> 1.5.0 已交付（versionCode 6）。本轮 = 修一个真机缺陷 + 落地 1.6.0 的四个候选功能。
> 项目根：`/storage/emulated/0/WORK/01-开发项目/墨思`（目录名不改）。
> 红线同 1.5.0：**零第三方依赖**、minSdk 23、Compose BOM 2024.02（foundation 1.6.1 / material3 1.2.0）、
> **禁止跑 gradle / build.sh**（lead 统一构建）、只改自己写权范围内的文件、中文注释、交付格式（文件清单 / 关键实现 / 风险）。

## 0. 版本

`versionCode = 7`、`versionName = "1.6.0"`（lead 已改）。

## 1. 真机缺陷：底部浮层「字被吞」（owner: sheet16）

用户截图：笔记 ⋯ 菜单里，浮层标题「笔记操作」被顶部圆角裁掉半个字，笔记正文从浮层上沿「透出来」。

**根因（已定位）**：`MuseTheme.kt:225` 把 `Shapes.extraLarge = RoundedCornerShape(100.dp)`，而 material3 1.2.0 的
`BottomSheetDefaults.ExpandedShape` 取的就是 `MaterialTheme.shapes.extraLarge` → 浮层顶部是 100dp 的大圆顶，
标题（距顶约 20dp、距左 20dp）落在被裁掉的角里。

修法：
1. 四处 `ModalBottomSheet(`（`ui/notes/NotesKit.kt:262`、`:372`，`ui/todos/TodoSheets.kt:82`、`:201`）**显式**传
   `shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)`，不再吃主题的 100dp。
2. `MuseSheet` 头部：drag handle 保持 `top=8 / bottom=8`；标题加 `padding(top = 10.dp)`；副标题跟随。
3. `MuseSheet`（两个重载）新增参数 `scrollable: Boolean = false`：为 true 时内容列用
   `Modifier.verticalScroll(rememberScrollState())` 包裹（**只给纯 `SheetActionRow` 列表用**；
   内部已有 `LazyColumn` 的浮层绝不能传 true，否则无限高度崩）。笔记 ⋯ 菜单、待办 ⋯ 菜单传 true。
4. 深色 scrim `0.5f → 0.56f`，让上沿透出的正文更淡。
5. 检查 `AlertDialog`（M3 用 `shapes.extraLarge`）是不是也被 100dp 弄成「大圆顶」——是的话在 `MuseTheme` 把
   `extraLarge` 降到 28dp、`large` 24dp，并说明影响面（About/确认框）。

## 2. 每日回顾（owner: notes16）

新文件 `ui/notes/DailyReview.kt`（纯 Kotlin，可单测）：

```kotlin
object DailyReview {
    /** 稳定洗牌：同一天 + 同一批笔记 → 同一结果；[round] 用于「换一批」。 */
    fun pick(notes: List<Note>, dayKey: Int, round: Int = 0, count: Int = 3, minAgeDays: Int = 2): List<Note>
}
```

规则：排除 `trashedAt > 0`、`archived`；排除 `updatedAt` 距今 < `minAgeDays` 天；按 `(dayKey*31 + round*7919 + id.hashCode())` 排序后取 `count`；不足 3 篇就返回已有的（<1 篇返回空）。

UI（`NotesScreen`）：
- 顶栏下方、分类 chips 上方一条入口卡：「今日回顾」+ 副标题「N 篇旧笔记，花一分钟看看」+ 右侧箭头；`notes` 为空或 `pick` 结果为空时整块不显示。
- 点击用 `MuseSheet(visible=...)` 打开回顾浮层：3 张卡片（标题 2 行 + 摘要 2 行 + 相对时间 + 分类名），点卡 `nav.push(Screen.Editor(id))` 并关闭；底部「换一批」（round+1，内容 `AnimatedContent` 淡换）和「关掉」。
- 卡片高度自适应、48dp 命中、深色对比度 ≥4.5:1。

## 3. 多级标签（owner: notes16）

约定：标签里用 `/` 分层（`项目/墨语`），最多 3 段、每段 ≤8 字。数据仍是 `Note.tags: List<String>`，不动存储。

新文件 `ui/notes/Tags.kt`（纯 Kotlin，可单测 `TagsTest`）：

```kotlin
object Tags {
    fun topLevel(tag: String): String            // "项目/墨语" -> "项目"
    fun leaf(tag: String): String                // -> "墨语"
    fun split(tag: String): List<String>
    fun matches(tag: String, filter: String): Boolean   // filter 是 tag 或其前缀（按 "/" 边界）即命中
    fun children(tags: Collection<String>, parent: String): List<String>  // 直接下一段，去重排序
    fun renamePrefix(tags: Collection<String>, old: String, new: String): List<String>
    fun sanitize(raw: String): String            // 去空白、合并斜杠、限制段数/长度，非法返回空串
}
```

UI：
- `NotesScreen` 标签筛选：chips 只显示**一级**标签（`topLevel` 去重，按使用次数倒序）；选中一级后，其下再出现一行二级 chips；点二级收窄；再点已选的取消。筛选条件改 `note.tags.any { Tags.matches(it, selected) }`；两级 chips 都要 `AnimatedVisibility`。
- `SearchScreen` 的标签过滤同样用 `Tags.matches`。
- `FoldersScreen` 标签管理：按一级分组（组头 + 子标签行，行内显示 `leaf`，父路径用浅色小字）；新建输入走 `sanitize`，支持直接输 `父/子`；标签行的 ⋯ 菜单加「重命名」（改的是该标签全路径，级联替换所有笔记里以它开头的标签：`Tags.renamePrefix` + `Repo.setNoteTags` 逐篇）。
- 所有标签 chip/行 48dp 命中、长名省略、深色可读。

## 4. Markdown 导出（owner: export16）

新文件 `ui/notes/NoteExport.kt`（纯 Kotlin，可单测 `NoteExportTest`）：

```kotlin
object NoteExport {
    fun one(note: Note, folderName: String?): String    // YAML front matter(title/created/updated/folder/tags) + "# 标题" + 正文
    fun all(notes: List<Note>, folders: List<Folder>): String  // 按分类分组，每篇 "## 标题"，篇间一行 "---"
    fun fileName(note: Note): String                    // 安全文件名（去 / \ : * ? " < > |，截 40 字）+ ".md"
    fun allFileName(): String                           // "墨语笔记-2026-12-03.md"
}
```

UI：
- `SettingsScreen`「数据」区新增「导出 Markdown」行（summary 显示「N 篇笔记」），点击 → `rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown"))` → `contentResolver.openOutputStream(uri)` 在 `Dispatchers.IO` 写入 → Snackbar「已导出 N 篇」/失败原因。
- `NoteEditorScreen` ⋯ 菜单新增「导出这篇 Markdown」（放在「归档」之前），同样走文件选择器，默认文件名 `NoteExport.fileName(note)`。
- activity-compose 1.8.2 已带 `CreateDocument(mime)`；若编译报错退回 `CreateDocument()` + `intent.type`。

## 5. 小组件预览图（owner: widget16）

- 新脚本 `tools/render_widget_preview.py`（Debian PIL 11.1.0）生成
  `res/drawable-nodpi/widget_todo_preview.png`：按 2×2 尺寸 220×220dp × 2x = 440×440px，画蓝底圆角卡片 + 4 行待办 + 勾选圈 + 标题「今天 2/4」+ ＋，字体用 DejaVuSans（`fc-list` 找路径），没有中文字体就用纯几何/拼音占位并在注释说明。
- `res/xml/widget_todo_info.xml` 加 `android:previewImage="@drawable/widget_todo_preview"`（保留 previewLayout）。
- 顺带修两个已记录的小问题：①`WidgetRender` 的 due 在 48dp 内会截断 → 改用紧凑格式（`12/28`、今天 `15:00`），`maxWidth` 48→56dp；②`TodoCommon` 顶栏 `headerPx` 首帧为 0 → 用 `rememberSaveable` 初始 56dp，避免首帧跳动。

## 6. 不做什么

R8 / GitHub Release / 小组件交互重构 / 表格视图（Obsidian Bases 式）/ 富文本渲染 / 云同步。

## 7. 验收

- lead 跑 `:app:testDebugUnitTest :app:assembleRelease`，单测全绿（1.5.0 是 137 项，本轮再加 Tags/NoteExport/DailyReview）。
- 出包后只读自审：浮层圆角与标题、导出文件内容、两级标签筛选一致性、回顾卡片数量与去重。
