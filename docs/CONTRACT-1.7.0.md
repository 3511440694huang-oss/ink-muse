# 墨语 1.7.0 契约 · 前端「谷歌风格」重制（Android Chrome 移动分支）

> 本文件是**全队唯一契约**。所有子 Agent 只读本文件 + 自己的写权文件，不要再读别的规范。
> Lead 独占构建与整合；子 Agent **不跑 gradle**。

## 0. 一句话目标

把现在的「桌面 WebUI（13px / 8dp 卡片 / 阴影分层）」换成 **Android Chrome 移动端**语言：
**16sp 正文 / 组外 16、组内 4 圆角 / 2dp 缝隙 / 无边框无阴影，只靠表面明度台阶 / 52×32 开关 / 22sp 顶栏**。
出处：chromium-webui-design + chromium-webui-components 的 Android 分支（真机 385dp 量测）。

铁律（违者打回）：
1. **两套不能混**：不要再出现 8dp 列表卡、1dp 分隔线、elevation 阴影、13px 正文。
2. **不动业务逻辑**：状态、协程、数据读写、导航、无障碍语义一律保持；只改视觉与容器结构。
3. **不改数据层**（data/、llm/、widget/），不新增依赖（依然零第三方）。
4. 所有可点元素热区 **≥48dp**；文字一律带 `maxLines` + `TextOverflow.Ellipsis`，不许新增硬切。
5. 一条 `fontSize` 只允许 `22 / 16 / 14 / 12`（例外：`MuseTag`/徽章 12、空态图标尺寸不是字号）。

## 1. 设计令牌（Lead 已写入 MuseTheme.kt / MuseMotion.kt，子 Agent 直接用，不要改）

### 1.1 颜色（MuseTokens，亮 / 暗）

| 语义 | 亮 | 暗 | 用在 |
|---|---|---|---|
| page | `#FFFFFF` | `#1F1F1F` | 页面底 |
| card | `#F2F2F2` | `#28282A` | 列表行卡、搜索框、chip 未选中底 |
| container | `#F2F2F2` | `#1E1F20` | 24dp 容器卡（原 MuseCard） |
| containerLow | `#F7F7F7` | `#1B1B1B` | 次级容器（内嵌块） |
| textPrimary | `#1F1F1F` | `#E3E3E3` | 主文字 |
| textSecondary | `#444746` | `#C4C7C5` | 次文字、分节标题、副标题 |
| accent | `#0B57D0` | `#A8C7FA` | 主按钮、选中、链接、开关开 |
| onAccent | `#FFFFFF` | `#062E6F` | accent 上的字 |
| accentContainer | `#D3E3FD` | `#0842A0` | 选中胶囊底、tonal 按钮底 |
| onAccentContainer | `#041E49` | `#D3E3FD` | 选中胶囊上的图标/字 |
| danger | `#B3261E` | `#F2B8B5` | 删除、错误 |
| separator | `#0F000000` | `#1AFFFFFF` | 只在必须画线处（组内不画） |
| hover | `#141F1F1F` | `#1AFDFCFB` | 按压/悬停叠色 |
| switchTrack | `#757575` | `#757575` | 开关未选中轨道 |
| thumb | `#FFFFFF` | `#E3E3E3` | 开关滑块（关） |
| navBg | `#FFFFFF` | `#28282A` | 悬浮导航胶囊底 |

层级只靠明度：page < containerLow < container/card。**不要再给行卡加 border 或 shadow。**

### 1.2 字阶（Android Chrome：22 / 16 / 14 / 12，字重只有 400/500）

| 角色 | 字号/行高/字重 |
|---|---|
| 顶栏标题、浮层标题、空态大标题 | **22/28 · 500** |
| 行标题、正文、笔记摘录、搜索输入、输入框 | **16/24 · 400** |
| 行副标题、分节标题、chip、按钮、说明文字 | **14/20**（分节/chip/按钮 · 500） |
| 时间、字数、徽章、快捷键提示 | **12/16 · 400** |

### 1.3 几何（MuseSize）

| 令牌 | 值 | 说明 |
|---|---|---|
| GroupRadius | 16.dp | 组首上、组尾下 |
| GroupInnerRadius | 4.dp | 组内相邻角 |
| GroupGap | 2.dp | 卡与卡之间的页面色缝隙 |
| ContainerRadius | 24.dp | 容器卡（原 MuseCard）、浮层顶部 |
| Row | 56.dp | 单行卡 |
| RowDouble | 69.dp | 双行卡（16sp/24 + 14sp/20 + 上下各 12） |
| RowFirst | 77.dp | 分节第一张（内容居中，不加 padding-top） |
| PagePadding | 16.dp | 页面左右边距，也是行内左右 padding |
| TopBar | 56.dp | 工具栏 |
| Touch | 48.dp | 一切热区下限 |
| PillRadius | 100.dp | 全圆 |
| NavHeight/NavTabWidth/NavIconSize | 60 / 64 / 24 | 悬浮胶囊导航保持 |

行内边距统一 `horizontal = 16.dp, vertical = 12.dp`；分节标题 `start = 32.dp`（= 页面 16 + 行内 16，与行文字左缘对齐）、`top = 26.dp`、`bottom = 16.dp`。

### 1.4 组件形态

| 组件 | 规格 |
|---|---|
| MuseTopBar | 高 ≥56；标题 22/28/500；副标题 14/20；左返回与右动作 48dp 热区、图标 24；标题左缘 60（4 + 48 + 8） |
| MuseSearchField | 48 高全圆；底 `card`；图标 20；输入 16/24；无边框无阴影；单入口 |
| MuseButton | **视觉 40 高全圆 + 48 热区**（外层上下各 4dp 透明）；主 = accent/onAccent；次 = tonal（accentContainer/onAccentContainer，无描边）；文案 14/500 |
| MuseIconButton | 48dp 圆热区，图标 20–24 |
| MuseRow | `heightIn(min = 56)` + `padding(16, 12)`；标题 16/24；副标题 14/20；图标 20 + 间距 16 |
| MuseSwitch | 轨道 **52×32**、滑块 24、行程 20；关 = switchTrack/thumb，开 = accent/onAccent；120ms |
| MuseFilterChip | 视觉 **48 高全圆** + 热区 48；文字 14/500；图标 18；左右 16；未选中 `card` 底/次色字，选中 `accentContainer` 底/`onAccentContainer` 字 |
| MuseCard | **24dp 容器卡**，底 `container`，无阴影无描边；内边距 16 |
| MuseDivider | 仅用于组外（如浮层内部分隔、编辑页），`separator` 色；**组内一律不画线**（用 2dp 缝隙） |
| MuseTag | 12/16 胶囊，`card` 底，次色字 |
| MuseFab | 56 圆，accent 底 |
| MuseNav | 悬浮胶囊、底 navBg、选中指示器 = `accentContainer` 胶囊 + 图标 `onAccentContainer`；未选中图标 `textSecondary`；阴影 6dp（浮在内容上的唯一允许阴影） |
| MuseSheet（NotesKit.kt） | 顶部圆角 **24**（原 28），标题 22/28/500，关闭后先 hide 再移出组合的既有语义不变 |
| MuseSectionHeader | 14/20/500 次色字，`start=32`、`top=26`、`bottom=16` |

## 2. 新文件 `ui/components/MuseGroups.kt`（Lead 已写，作者只调用）

```kotlin
fun groupShape(index: Int, count: Int): Shape       // 组首 16/16/4/4、组尾 4/4/16/16、中间与单个 4 或 16

@Composable
fun MuseGroupItem(                                  // 组内一行卡（list 场景）
    index: Int, count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = MuseSize.Row,
    contentPadding: PaddingValues = PaddingValues(0.dp),   // MuseRow 自带 16/12，自定义行请显式传
    content: @Composable ColumnScope.() -> Unit,
)

@Composable
fun MuseGroupColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit)  // Column + spacedBy(2dp)

@Composable
fun MuseCard(...)                                   // 已改成 24dp 容器卡（原签名不变）
```

### 迁移对照（照抄）

```kotlin
// ❌ 旧（桌面 WebUI）
MuseCard(contentPadding = 0.dp) {
    MuseRow(title = "主题", summary = "跟随系统", onClick = { … })
    MuseDivider(insetStart = 16.dp)
    MuseRow(title = "深色", trailing = { MuseSwitch(dark, onDark) })
}

// ✅ 新（Android Chrome 分组行卡）
MuseGroupColumn {
    MuseGroupItem(index = 0, count = 2) { MuseRow(title = "主题", summary = "跟随系统", onClick = { … }) }
    MuseGroupItem(index = 1, count = 2) { MuseRow(title = "深色", trailing = { MuseSwitch(dark, onDark) }) }
}
```

```kotlin
// 长列表：LazyColumn 用 index/count 直接算角
LazyColumn(verticalArrangement = Arrangement.spacedBy(MuseSize.GroupGap)) {
    itemsIndexed(items) { i, item -> MuseGroupItem(i, items.size) { …row… } }
}
```

两条硬规则：
- `MuseGroupItem` 里**不要再套 MuseCard、不要再画 MuseDivider**。
- 19 个 `fontSize = 13.sp` / 21 个 `15.sp` / 48 个 `13.sp` 全部按 §1.2 归位（13→14 或 16，15→16）。

## 3. 写权划分（只改自己名下的文件，跨文件先报 Lead）

| 角色 | 文件 |
|---|---|
| **lead** | `ui/theme/MuseTheme.kt`、`ui/theme/MuseMotion.kt`、`ui/components/MuseGroups.kt`、`app/build.gradle.kts`、README、构建 |
| **primitives** | `ui/components/MusePrimitives.kt`、`ui/components/MuseSurfaces.kt`、`ui/components/MuseNav.kt`、`ui/notes/NotesKit.kt` |
| **notes-list** | `ui/notes/NotesScreen.kt`、`ui/notes/SearchScreen.kt` |
| **notes-side** | `ui/notes/FoldersScreen.kt`、`ui/notes/TrashScreen.kt`、`ui/notes/TagSheet.kt`、`ui/notes/ExtractSheet.kt`、`ui/notes/NoteLinksUi.kt`、`ui/notes/DailyReview.kt` |
| **editor-todos** | `ui/notes/NoteEditorScreen.kt`、`ui/todos/*.kt`（全部） |
| **settings-ai** | `ui/settings/*.kt`、`ui/ai/*.kt`、`ui/AppRoot.kt` |
| **auditor-a / b** | 只读，不改文件 |

## 4. 常见改法（每个 Agent 都会碰到）

1. **顶栏**：`MuseTopBar` 已内置规格，调用方不要再自己写 `fontSize`。
2. **列表**：把「一卡一条」的 `MuseCard` 换成 `MuseGroupItem(index, count)`；列表容器改 `spacedBy(2.dp)`；原来卡内 `MuseDivider` 全部删除。
3. **分组标题**：`MuseSectionHeader` 自带间距，调用方删掉额外的 `Spacer/padding(top=…)`。
4. **输入框 / 搜索**：48 高、全圆、16sp；占位文字用次色。
5. **弹层（MuseSheet）**：标题 22/500，操作行 56 高、文字 16，危险项 danger 色。
6. **按钮**：`MuseButton` 已改为 40 视觉 + 48 热区；不要再给按钮写 `padding(vertical = 9.dp)` 之类。
7. **chip 行**：`MuseFilterChip` 已 48 高；横向滚动行保留，行内 `spacedBy(8.dp)`。
8. **徽章/时间**：12sp，次色；不要再用 11sp。
9. **编辑器正文**：16sp/24，段落间距 8–12；工具条按钮 48dp。
10. **不要新增动画**；已有动画令牌不动（Press90 / Select180 / Content240 / Move320 / Collapse460）。

## 5. 验收（Lead + 两名只读审计执行，作者先自检）

作者自查（提交前必须做）：
- `grep -n "fontSize = 1[135]\.sp"`、`grep -n "fontSize = 1[79]\.sp"` 自己名下文件 → 应为 0。
- `grep -n "MuseDivider"` 自己名下文件 → 只允许出现在浮层/编辑器内部，不得出现在 `MuseGroupItem` 里。
- `grep -n "MuseCard"` → 只允许用作 24dp 容器，不得再当列表行卡（带 `contentPadding = 0.dp` 的都要改）。
- 每个 `MuseGroupItem` 的 `count` 与组内实际条数一致，`index` 从 0 连续。
- 320dp + fontScale 1.12 下：Row 里的 Text 必须有 `weight(1f)` 或 `widthIn(max)`，chips 单行不换行要靠横向滚动。

审计断言（只读 Agent）：
1. 目录内无 `RoundedCornerShape(8.dp)`、无 `shadow(2.dp`、无 `border(1.dp`（除 MuseNav 的 6dp 与 MuseSheet）。
2. 字号只出现 22/16/14/12（含 `lineHeight` 对 28/24/20/16）。
3. 所有 `clickable` 元素外层 `heightIn(min = 48.dp)` 或 `size(48.dp)`。
4. `MuseSwitch` 只有一处实现（52×32），页面里没有自绘开关。
5. 没有把 `MusePalette` 构造函数写进业务文件。

## 6. 版本与交付

- `versionCode = 8`、`versionName = "1.7.0"`（Lead 改）。
- 交付：`/storage/emulated/0/Download/DSH-Go/墨语-1.7.0.apk`，附 sha256。
- README 增补 1.7.0 变更段（Lead）。
