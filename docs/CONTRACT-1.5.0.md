# 墨语 ink-muse · 1.5.0 施工契约

> 本文件是 1.5.0 全队唯一契约。所有 agent 动手前先读它；与它冲突的旧文档以本文件为准。
> 项目根：`/storage/emulated/0/WORK/01-开发项目/墨思`（**目录名仍是「墨思」，不重命名，避免构建缓存/路径失效**）

## 0. 版本与红线

- `versionCode = 6`，`versionName = "1.5.0"`（lead 已改好）。
- 应用显示名已改为 **墨语**（`res/values/strings.xml` 的 `app_name` / `widget_*_name`，全仓 `墨思→墨语` 已替换）。
- 包名 `com.inkspire.muse` **不变**（覆盖升级必须保持）。
- **零第三方依赖**：只能用 org.json / HttpURLConnection / 系统 API / Compose 现有依赖。禁止 Room / OkHttp / Gson / Glide / WorkManager / Glance / Coil / kotlinx-serialization 等。
- `minSdk 23`、`targetSdk 34`、Compose BOM 2024.02（foundation 1.6.1 / material3 1.2.0）、Kotlin 2.0.21。
  Compose 1.6 **没有** `Modifier.animateItem`（只有 `animateItemPlacement`），**没有** `TextAutoSize`。
- **不要跑 gradle / build.sh / 任何编译命令**：lead 统一构建。类型判断靠读代码，拿不准就问 lead。
- 只改自己写权范围内的文件；需要动别人的文件 → 写在报告里交给 lead，不要直接改。
- 代码注释用中文，风格对齐现有文件（说「为什么」，不复述代码）。
- 每个 agent 交付格式：①改了哪些文件（路径）②关键实现 3–6 条 ③自查过的边界 ④遗留风险/需要 lead 处理的点。

## 1. 名称

显示名 **墨语**；英文/仓库名 `ink-muse` 保留。已完成的替换：`app_name`、小组件名、`AboutScreen`、`SettingsScreen`、`Backup` 导出 `app` 字段、AI system prompt、README/docs。

## 2. 底部导航只留图标（owner: ui15）

`ui/components/MuseNav.kt` + `ui/theme/MuseMotion.kt` 的尺寸令牌：

- 去掉 `Text(label)` 与相关 `Spacer`；`Column` 改单个 `Icon`。
- tab 宽 88dp → **64dp**，高 48dp（`MuseSize.Touch`）；胶囊高度 60dp 不变，内边距 6dp 不变。
- 图标 23dp → **24dp**；选中态：共享滑动指示器（48dp 高、圆角 24dp）+ 图标颜色过渡 + 轻微 scale（现有 graphicsLayer 手段）。
- **无障碍不能丢**：整块 tab 仍要 `semantics { role = Role.Tab; selected = ...; contentDescription = item.label }`（图标 `contentDescription = null`）。
- 检查 `AppRoot` / 各屏底部留白是否按导航高度算（导航宽度变了不影响高度，但 FAB/撤销条的 12dp 间距要复核）。

## 3. AI 思考等级（owner: ai15 + ui15）

### 3.1 数据

`data/SettingsStore.kt`：

```kotlin
// AppSettings 新增
val thinkingLevel: Int = 0   // 0 自动 / 1 快速 / 2 标准 / 3 深度
// 新增方法
fun setThinkingLevel(v: Int)   // 写 prefs 并更新 StateFlow
```

### 3.2 新文件 `llm/Thinking.kt`（纯 Kotlin，可单测）

```kotlin
object Thinking {
    const val AUTO = 0; const val FAST = 1; const val NORMAL = 2; const val DEEP = 3
    val labels: List<String>      // 自动 / 快速 / 标准 / 深度
    val descriptions: List<String>
    fun plan(level: Int, protocol: Protocol, model: String): ThinkingPlan
}

data class ThinkingPlan(
    val openAiEffort: String? = null,     // low / medium / high
    val anthropicBudget: Int? = null,     // 1024 / 4096 / 12288
    val geminiBudget: Int? = null,        // 0 / 4096 / 12288（2.5 系）
    val geminiLevel: String? = null,      // low / medium / high（3.x 系）
) { val isEmpty: Boolean }
```

映射（`level == AUTO` 时永远返回空 plan，等于零行为变化）：

| 等级 | OpenAI 系（reasoning_effort） | Anthropic（thinking.budget_tokens） | Gemini 2.5（thinkingBudget） | Gemini 3.x（thinkingLevel） |
|---|---|---|---|---|
| 快速 | low | 1024 | 0 | low |
| 标准 | medium | 4096 | 4096 | medium |
| 深度 | high | 12288 | 12288 | high |

**支持判定（只发给认这个参数的模型，别把非推理模型打 400）**：

- OpenAI 协议：仅当 `model` 命中 `^o[1-9]|gpt-5|reasoner|deepseek-r1|qwen3|glm-5|kimi-k2|grok-[3-9]`（小写、忽略大小写）才发 `reasoning_effort`；否则空 plan。
- Anthropic 协议：仅当 `claude-3-7|claude-4|claude-opus-4|claude-sonnet-4` 才发 thinking。
- Gemini：`gemini-3` → `thinkingLevel`；`gemini-2.5` → `thinkingBudget`；其它空 plan。
- 模型名匹配不到一律空 plan（宁可不发，不要猜）。

### 3.3 协议层

- `LlmRequest` 增 `val thinking: ThinkingPlan = ThinkingPlan()`（默认空 → 现有调用零改动）。
- `OpenAiCompat.buildBody`：`plan.openAiEffort != null` 时 `root.put("reasoning_effort", ...)`。
- `Anthropic.buildBody`：有 budget 时 `root.put("thinking", {"type":"enabled","budget_tokens":N})`，
  同时 **temperature 必须为 1**（Anthropic 硬要求），且 `max_tokens ≥ budget + 1024`。
- `Gemini.buildBody`：`generationConfig.thinkingConfig = {"thinkingBudget": N}` 或 `{"thinkingLevel": "low|medium|high"}`。
  注意 2.5 系 `thinkingBudget=0` 只有 flash 支持；pro 传 0 会 400 —— pro 模型（`gemini-2.5-pro`）快速档改传 1024。
- **400 自愈**：`LlmClient` 已有一次「400 → 改 max_tokens / 去 temperature」重发逻辑；扩展为：
  若首次 400 且响应体含 `thinking|reasoning_effort|thinkingBudget|Unknown parameter` → 把请求体里的思考字段**删掉**（含 anthropic `thinking`、gemini `thinkingConfig`、openai `reasoning_effort`）重发一次；第二次仍失败则正常报错。
- 思考字段一律可选，缺省不出现（保持 1.4.0 请求体字节级兼容）。

### 3.4 设置页 UI（owner: ui15）

`ui/settings/SettingsScreen.kt` 的「AI 与模型」分组内，加一行：

- 标题「思考深度」，副标题「仅部分模型支持；不支持时自动忽略」。
- 右侧/下方 4 个 `MuseFilterChip`（FlowRow 或横向滚动，每块 ≥48dp 命中）：自动 / 快速 / 标准 / 深度，选中即 `SettingsStore.setThinkingLevel`。
- 值从 `SettingsStore.settings.collectAsState()` 读，切换有 `animateColorAsState` 选中过渡（复用 chip 现有动效）。

## 4. 提取待办 AI 化（owner: ai15 + notes15）

### 4.1 API（ai15 实现，notes15 只调用）

`llm/AiAssist.kt`：

```kotlin
enum class ExtractSource { AI, LOCAL }

data class ExtractResult(
    val items: List<ExtractedTodo>,
    val source: ExtractSource,
    val message: String = "",   // 给 UI 的一句说明，例如「AI 没提取到，已用本地规则」
)

/** 永不抛异常：AI 可用先走 AI，AI 失败/空 → 本地规则；本地也没结果就返回空列表。 */
suspend fun extractTodosSmart(title: String, text: String): ExtractResult
```

### 4.2 本地规则必须补强（新文件 `llm/TodoRules.kt`，纯 Kotlin 可单测）

现状只认 `- [ ]`、`TODO:`、`1.`、少量关键词、单行 ≤80 字，长句/散文/无标记列表全漏。要求：

- **句子级切分**：一行里用 `，。；;、` 切句，命中动作词/日期/祈使语气的句子单独成条（如「今天先把第三章读完，然后整理笔记，最后写一段总结」→ 3 条）。
- **列表标记**：`- `、`* `、`+ `、`1.`/`1、`/`(1)`、`□`/`☐`、`- [ ]`/`- [x]`、`TODO:`/`待办：`（含全角冒号）。
- **动作词/祈使**：记得 / 别忘了 / 要 / 需要 / 应该 / 准备 / 安排 / 提交 / 发给 / 发送 / 预约 / 买 / 取 / 写 / 改 / 修 / 交 / 打电话 / 确认 / 回复 / 缴费 / 续费 / 整理 / 完成。
- **日期与时间**：`今天/明天/后天/大后天/今晚/明早`、`周X/星期X/下周X`、`M月D日`、`M/D`、`yyyy-MM-dd`、`HH:mm`、`下午三点`（可选）。
  解析成 `dueAt`（当天 23:59；有时刻用时刻），纯函数 `parseDue(text, now): Long`，可单测。
- **清洗**：去掉列表符号、序号、`TODO:` 前缀、首尾标点、「记得」「别忘了」这类引导词也保留在标题里没问题（但不要以标点开头）。
- 标题 ≤ 40 字，去重（按标题），最多 12 条；`priority` 认「紧急/重要/尽快/ASAP」=2，「尽量/有空」=1，其余 0。
- `AiAssist.extractTodosLocal(text)` 改为委托 `TodoRules.extract(text, now)`，签名不变。

### 4.3 编辑器 UI（owner: notes15）

`ui/notes/NoteEditorScreen.kt` ⋯ 菜单的「提取待办」改为打开新浮层 `ExtractSheet`（放 `ui/notes/` 新文件，可复用 `MuseSheet(visible=...)`）：

- 打开即：本地规则**同步**先算一版并渲染（瞬时反馈）；若 `AiAssist.ready()` 则后台并发 `extractTodosSmart`，回来后替换列表（`AnimatedContent` 或简单淡入，不要闪）。
- 列表：每条一个勾选圈（默认全选，可取消）+ 标题 + due 徽章；来源标签「AI 提取 / 本地规则」；AI 失败时一行浅色说明 + 「再试一次 AI」按钮。
- 底部：目标清单 chips（`Repo.lists`，默认第一个）+ 主按钮「添加 N 条」；空态「没找到可执行的事」。
- 提交：`Repo.addTodos(...)`，每条带 `sourceNoteId = noteId`，成功后 `showHint("已添加 N 条到「清单名」")` 并关闭浮层。
- 加载中禁用主按钮、显示 16dp 进度；浮层关闭走 `MuseSheet` 的 hide 动画。

## 5. 笔记新功能：关联笔记（双链）（owner: notes15）

零依赖、纯本地。新文件 `ui/notes/Links.kt`（纯 Kotlin，可单测）：

```kotlin
data class NoteLink(val title: String, val range: IntRange)
fun parseNoteLinks(text: String): List<NoteLink>       // [[标题]]，标题 1..60 字，去重
fun outgoingTitles(text: String): List<String>

data class Related(val outgoing: List<Pair<String, Note?>>, val backlinks: List<Note>)
fun related(note: Note, all: List<Note>): Related      // 出链解析 + 谁引用了我
```

- 语法：`[[标题]]`（中英文括号都行？只认 `[[ ]]`）；`Note.title` 为空用「无标题」，匹配时忽略首尾空格与大小写。
- 编辑器底部（标签行下方）加「关联」区：出链 chips（存在的笔记高亮可点、不存在显示「+ 创建」）+ 「被 N 篇引用」入口；无关联时不占位。
- 点 chip → `nav.push(Screen.Note(id))`；「+ 创建」→ 新建标题为该词的笔记并 push。
- ⋯ 菜单加「插入关联」：弹出笔记选择浮层（复用搜索式列表，最多 8 条最近笔记 + 搜索框可省），选中后把 `[[标题]]` 插到正文**末尾另起一行**（编辑器是 String 状态，不要为此改 TextFieldValue 架构）；插完 `showHint("已插入关联")`。
- 「关联笔记」浮层：出链 + 反链两段列表，每段有标题与空态文案。
- 列表页（`NotesScreen`）可选：卡片右下角显示「3 关联」小字，仅在 >0 时显示（时间紧可跳过，不算未完成）。

## 6. 待办小组件密度（owner: widget15）

用户口径：2×2 只显示 2 行，字大。方案：**压扁到 32dp 行**，靠尺寸自动算行数，字号 13sp→12sp。

- `res/layout/widget_todo.xml`：根 `padding` 12dp → **8dp**；`header_row` 48dp → **32dp**；
  `row_0..7` 48dp → **32dp**；`check_*` 48dp → **32dp**（padding 6dp，图标视觉 20dp）；
  `btn_prev/next/add` 48dp → **32dp**；`btn_filter` minWidth 48 → 32；字号：header 13sp、标题 12sp、due 10sp。
- `WidgetRender`：`ROOT_PAD_DP`/`ROOT_PAD_BOTTOM_DP` 8、header 32、行高 32、`HEADER_FIXED_WIDTH_DP` 192 → **128**；`withHeader` 阈值 160 → **150**。
- 新增纯函数 `widget/WidgetDensity.kt`：

```kotlin
object WidgetDensity {
    const val ROW_DP = 32; const val HEADER_DP = 32; const val PAD_DP = 8
    fun showHeader(heightDp: Int): Boolean            // heightDp >= 150
    fun rows(heightDp: Int, padDp: Int = PAD_DP): Int // 1..8，扣除上下 padding 与 header
    fun rowsForTodo(heightDp: Int, padBottomDp: Int, hasHeader: Boolean): Int
}
```

- 单测 `WidgetDensityTest`：高度 120/130/150/170/180/200/230/280/320 下行数断言；
  **硬要求：170dp 与 180dp ≥ 4 行；130dp ≥ 2 行且不越界；任何高度 rows ∈ 1..8**。
- `widget_todo_preview.xml` 文案/字号同步（不用精确到 dp）。
- `res/xml/widget_todo_info.xml`：`minWidth/minHeight` 保持 110dp（不要为了塞内容强行放大，用户要的是 2×2 里更多行）；`targetCellWidth/Height` 保持 2×2。
- 笔记小组件本轮不动（避免连带回归）。
- 32dp 行是「密度换可点区」的有意取舍：整行点击仍可打开详情，勾选盘 32dp，符合用户「调小字号/多显示」的口径。

## 7. 启动图标（owner: icon15）

用户反馈：图标中间的文件偏左上，不居中。

- **根因**：`drawable/ic_launcher_foreground.xml` 与 `drawable-nodpi/ic_launcher_foreground.png` 同名同资源、解析到哪份不确定；两份几何不同，且 PNG 主体光学中心偏左上。必须**只保留一份**。
- 目标几何（108dp 画布）：**笔记纸 bbox 中心 = (54,54)**（误差 ≤1dp，用户要的是「文件在中心」），纸 34×46dp；灵感星是右上装饰，允许整体 bbox 偏右上；**全部不透明像素到中心 ≤35.5dp**（圆形蒙版 r=36 不裁星尖）；星与纸之间留 ≥1.5dp 透明缺口（纸路径 evenOdd 挖空，monochrome 也成立）。
- 产出：
  1. 重画 `drawable/ic_launcher_foreground.xml`（108dp，用 `<group android:translateX/Y>` 做居中补偿，路径参数写清楚）。
  2. `drawable/ic_launcher_background.xml` 纯色 #0B57D0 保留。
  3. `mipmap-anydpi/ic_launcher.xml`、`ic_launcher_round.xml`（API 23–25 的合成图标）与新几何一致。
  4. 删掉 `drawable-nodpi/ic_launcher_foreground.png` 与 `ic_launcher_background.png`（消歧义）。
  5. `tools/render_icon.py`：用 PIL 以同一套几何参数渲染 432px 前景 → 断言 bbox 中心误差 ≤1px、bbox ≤ 60% 画布 → 输出 5 档 `mipmap-*/ic_launcher.png`（含圆角方形）与 `ic_launcher_round.png`（圆形）+ `tools/icon-preview.png`（预览：蓝底方形/圆角/圆形/monochrome 四格 + 48dp 小尺寸）。
  6. 脚本里生成 XML 的 path 数据（或把几何参数写死并与 XML 保持一致，注释注明「改几何要同步改 XML」）。
- 验收：`python3 tools/render_icon.py` 在 Debian 运行时一键跑通（PIL 11.1.0 已装），打印的 bbox 中心必须是 `(216,216)`；`tools/icon-preview.png` 肉眼看图标居中、48dp 下仍可辨认。

## 8. 文字显示不全（owner: ui15 + notes15 按域）

现状：多处 1 行省略 + 固定高度，在 320dp 窄屏 / 字号 1.12 / 深色下被裁。规则：

- 只有**唯一入口**的文本（模型名、端点、清单名、标签、设置项副标题、错误说明）不得只给 1 行省略：给 2 行或 `wrapContent` + `heightIn(min)`。
- 固定 `height(xx.dp)` 且内含文字的容器 → `heightIn(min = xx.dp)`；`Row` 内文本给 `weight(1f)`（必要时 `fill = false`）+ `overflow = TextOverflow.Ellipsis`。
- 文本不能占满整行时禁止 `Modifier.width(fixed)`，改 `widthIn(max = ...)`。
- 检查点：`MuseRow` / 设置行 trailing、Provider 两行行、`TodoRow` 标题+日期、chips、顶栏标题、`ConfirmDialog`、`Snackbar`、空态、`About` 标签行。
- 每个 agent 报告里列出「改了哪些可能裁切的位置 + 原因」。

## 9. 不做什么（本版排除）

R8/shrinkResources、GitHub Release、笔记 Markdown 渲染、导出/分享、`previewImage`、列表增删淡入（BOM 1.6 无 `animateItem`）、自定义确认框入场、主题切换每帧重组、笔记目录改名。

## 10. 验收

- lead 统一 `bash build.sh :app:testDebugUnitTest :app:assembleRelease`，单测全绿（现有 63 + 新增）。
- 新增单测：`ThinkingTest`、`TodoRulesTest`、`WidgetDensityTest`、`LinksTest`（都在 `app/src/test/java/com/inkspire/muse/`，纯 JVM、不碰 org.json/Android）。
- 自审：只读 agent 复核「文字裁切 / 导航无障碍 / 思考参数不误发 / 提取不丢条 / 图标居中」。
