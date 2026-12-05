# 墨语 ink-muse · 视觉与动效规范 v1.0

**「谷歌风格」的定义**：`chrome://settings` 那套 Chromium WebUI（设置页 / 管理界面）的视觉语言，不是 Gemini 营销风、不是 Material You 大圆角。数值来自 Chromium 源码与 Chrome 156 实测（`chromium-webui-design`、`chromium-webui-components`），标「适配」的为手机端换算值。
**基线设备**：392 × 844 dp（360 宽时边距不变，卡片宽 = 屏宽 − 32）。
**约束**：不推翻 `MuseTheme.kt` —— 色值改动 **0 处**，只加 7 个派生令牌（§10）。BOM 2024.02.00 / Material3 1.2.0 / foundation 1.6.1 / minSdk 23。

## 0. 十条铁律

| # | 铁律 |
|---|---|
| 1 | 亮色 = 白页面 `#FFFFFF` + 白卡片 `#FFFFFF`，只靠 elevation-2 阴影分层。灰底白卡是错的 |
| 2 | 圆角只有 4 档：2（复选）/ 4（输入）/ 8（卡片、浮层、弹窗）/ 100（胶囊）。禁 12/20/24dp；唯一例外是悬浮导航 16dp |
| 3 | 只有 1 个强调色 `#0B57D0`（暗 `#A8C7FA`）。绿/橙/紫不得表示「成功/提醒/AI」 |
| 4 | 状态只换底色：hover 8%、pressed 12%、选中 `#E8F0FE` + `#1967D2`；不位移、不加深阴影、不加粗 |
| 5 | 正文 14sp / 次要 13 / 辅助 12 / 标题上限 22sp·500。没有 700，没有负字距 |
| 6 | 行高 48 或 64dp 两档；分隔线 1dp；首行无线 |
| 7 | 全局只有 1 个搜索框（36dp 胶囊）。放大镜是 16dp 装饰，不是按钮 |
| 8 | 顶栏 56dp，随滚动**完全**隐藏：0 高度、不留线、不留影、不拦截触摸 |
| 9 | 任何位置变化都有过渡：控件 80–150ms、视图 180–300ms、主题 500ms |
| 10 | 不引图标大包：`material-icons-core` 有的用它，其余 24dp 画布 / 1.75dp 描边自绘 |

## 1. 垂直节奏与几何

### 1.1 列表页纵向骨架（基准 392×844）

```
 0– 24  状态栏 24               ← WindowInsets.statusBars，设计稿按 24
24– 80  顶栏 56                 ← 标题 22sp/500 + 右侧图标按钮 48×48
80–128  搜索行 48 = 6 + 36 + 6  ← 胶囊 360×36，左右 16
128–136 内容顶 padding 8
136–168 分节标题块 32 = 8 + 20 + 4
168–…   卡片（双行 64×n，行间 1dp 分隔线），卡与卡 8
    732 内容底界（可滚区 604dp）
732–744 内容↔导航安全距 12
744–808 悬浮导航 64（左右 12，radius 16）
808–844 距手势条 12 + 系统导航条 24
```

### 1.2 尺寸表

| 项 | 值 | 备注 |
|---|---|---|
| 状态栏 | 24dp | 一律读 `WindowInsets.statusBars`，不写死 |
| 顶部工具栏 | **56dp** | Chromium `--cr-toolbar-height`，全端一致 |
| 工具栏左右内边距 | 16dp | 有返回键时 8dp（图标按钮自带 8dp 内边距） |
| 工具栏标题 | 22sp/500，行高 28 | 单行，超长省略号；不设副标题 |
| 图标按钮 | 触摸 48×48，视觉 40dp 圆，图标 24dp | 无 ripple |
| 搜索行 | 48dp | 6 + 36 + 6 |
| 搜索框 | 高 **36dp**，宽 = 屏宽 − 32dp，radius 100dp | 内左边距 16，放大镜 16dp，清除 24dp（右 12）；最小宽 160dp |
| 内容左右边距 | 16dp | 卡片宽 360dp @392 |
| 分节标题块 | 32dp = paddingTop 8 + 行高 20 + paddingBottom 4 | 外距 上 **20** / 下 **12** |
| 卡片 | radius 8dp，无边框，shadow 2dp | `overflow: hidden` 由 `clip(shape)` 实现 |
| 卡片内边距 | **16dp**（内容卡）；行卡 0，行自带 16dp | |
| 卡片间距 | **8dp**（同组）；跨分节用 20+32+12 | |
| 行高 | **48dp** 单行 / **64dp** 双行 | +1dp 分隔线 = 视觉 49 / 65 |
| 行内边距 | `0 16dp` | 分隔线满卡宽，首行无线 |
| 行内间距 | 图标→文字 12dp，文字→右控件 16dp | 左图标 20dp |
| 悬浮导航 | 高 **64dp**，左右 12dp，距手势条 12dp，radius **16dp** | 底 12 + insets.bottom |
| 内容↔导航安全距 | **12dp** | `contentPadding.bottom = 64+12+12 = 88dp`（insets 之外再加） |
| 底部总占位 | 64 + 12 + 24 = **100dp** | |
| 弹窗 | 宽 `min(512, 屏−48)`，radius 8，内边距 24 | 遮罩 `rgba(0,0,0,.6)` |
| Snackbar | 高 48，radius 8，左右 16，底距导航上沿 12，停留 4s | |

## 2. 字号阶梯

| 角色 | Compose 槽位 | sp | 行高 | 字重 | 字距 | 用途 |
|---|---|---|---|---|---|---|
| 页面标题 | `headlineSmall` | 22 | 28 | 500 | 0 | 顶栏标题（中文不加字距） |
| 文档标题 | 同上 | 22 | 30 | 500 | 0 | 编辑页笔记标题，≤2 行 |
| 弹窗标题 | — | 18 | 26 | 500 | 0 | `MuseDialog` |
| 卡片/行主标题 | `titleMedium` | 15 | 21 | 500 | 0.1 | 笔记卡标题、设置行主文 |
| 正文 | `bodyMedium` | 14 | 21 | 400 | 0.05 | 笔记正文、说明、输入内容 |
| 次要 | `bodySmall` | 13 | 20 | 400 | 0.05 | 摘要、备注、时间 |
| 辅助 | `labelMedium` | 12 | 17 | 400 | 0.1 | 字数、路径、空状态说明 |
| 微字 | `labelSmall` | 11 | 15 | 500 | 0.2 | 底栏标签、AI 标记 |
| 分节标题 | `titleSmall` | 14 | 20 | 500 | 0.1 | 在 32dp 块内 |
| 按钮 | `labelLarge` | 13 | 20 | 500 | 0.1 | |
| 数字强调 | — | 20 | 24 | 500 | 0 | 待办计数、统计（不用 28+） |

**为什么整体抬一档**：汉字字面接近满框、笔画密度是拉丁的 2–3 倍，13sp 下 1/3 的横画在 3x 屏上会糊在一起；14sp 是 Android 中文「耐看」的下限。
**落地三条**：① 正文 +1（13→14）、次要 +1（12→13）、辅助 11→12；② 行高统一 1.5×（14→21、13→20、12→17），中文不要套 `154%` 的西方比例；③ 标题 30→**22 封顶**、500 字重，中文 `letterSpacing = 0.sp`（`.25px` 是 Chromium 拉丁标题值，汉字加了会散）。
**与 lead 的对应**：`bodyMedium 14/21`、`titleMedium 15/21`、`headlineSmall 22/28` 已对齐；使用处 `headlineSmall.copy(fontWeight = FontWeight.Medium)` 即可补齐 500，不必改主题。

## 3. 控件规格（Compose 落地口径）

**3.1 开关 `MuseSwitch`** —— 视觉 **34×20dp**，触摸 **48dp**（整行可点）
轨道 radius 100；关：底 `#E1E3E1` + 1dp `#747775` 描边；开：底 `#0B57D0`、无描边。圆点：关 12dp（`#747775`）、开 14dp（`#FFFFFF`），中心距轨道边 10dp，位移 14dp。按下圆点 +2dp（14/16）。**过渡 80ms `LinearEasing`**，底色/描边/位移/直径同相位。禁用用换色不用 opacity（半透明会让开/关看不出）。
→ **不要用 M3 `Switch`**：它是 52×32 + 200ms + stateLayer，尺寸和节奏都差一代。用 `Canvas` + `animateFloatAsState(tween(80, LinearEasing))` 自绘。

**3.2 复选框** —— 方 **16dp**，radius 2，描边 2dp `#747775`；选中填充 `#0B57D0` + 白色对勾 12dp（2dp 圆头描边）。对勾 `scale 0→1`，**140ms** `CubicBezierEasing(0,0,.58,1)`；按下光环 32dp 圆 12%；触摸 48dp；部分选中 = 蓝底 8dp 白横线。
→ 自绘（M3 `Checkbox` 是 18dp，每行差 2dp 会累积成「列表发虚」）。

**3.3 按钮 `MuseButton`** —— 高 **36dp**，radius 100dp，padding `8/16`，minWidth **68dp**（13sp）。
主：底 `#0B57D0` + `#FFFFFF` 字，**一屏最多 1 个**；次：透明底 + 1dp `#A8C7FA` 描边 + `#0B57D0` 字（暗：描边 `#047DB7`、字 `#A8C7FA`）；文字按钮：透明底无描边、padding 12、字 `#0B57D0`。
按下：主按钮叠 **32% `#7CACF8`**（提亮，不是加深）；次/文字叠 12%。禁用：底 `rgba(31,31,31,.12)`、字 38%。触摸高 ≥44dp（视觉 36 + 上下 4）。
→ `Button(shape=CircleShape, modifier=height(36.dp))` + `ButtonDefaults.buttonElevation(0.dp)` + `indication = null` 自绘叠加。

**3.4 胶囊 chip `MuseFilterChip`** —— 高 **32dp**，radius 100，padding `0 12`，字 13/500。未选：底 `#F1F3F4`（暗 `#3C4043`）+ 字 `#444746`；选中：底 `#E8F0FE`（暗 `#8AB4F8`）+ 字 `#1967D2`（暗 `#202124`）。**无描边**（状态用底色，这是 Chromium 的硬规矩），触摸高 40dp。

**3.5 输入框** —— **推荐填充式**：高 40dp（视觉 36），底 `#ECEFF7`（暗 `#282828`），radius 4，无描边，内左 12，字 14sp。聚焦：底部 2dp `#0B57D0` 内嵌线（`drawBehind` 画，不改 padding，否则 1px 抖动）；错误：底部 2dp `#B3261E` + 11sp 说明（间距 4）。
**多行笔记正文**：无容器，纯文本区，左右 16，行高 26sp。
**为什么不选下划线**：Material 1/2 的下划线输入在 2022 年后的 Google 产品里已退役，Chromium 现行是「填充 或 1dp 描边 + 4dp 圆角」；选填充式因为卡片本身无边框，再叠一道 1dp 描边会多出第二套层级线。搜索框不走这套规格：它固定 36dp 胶囊 + `#ECEFF7`（§1.2）。

**3.6 悬浮磁贴导航 `MuseFloatingNav`** —— 外框高 **64dp**、左右 12dp、底 12dp（+ insets.bottom）、**radius 16dp**、底 `#FFFFFF`（暗 `#292A2D`）、shadow **6dp**。
> 16dp 是本规范唯一的圆角例外：它是「磁贴」浮层，不是内容表面，且 16 < 高/2 = 32 仍成立。**禁止外推到卡片、弹窗、输入框**。

4 项等分（每项 ≥88×64dp），图标 24dp，标签 11sp/500，图标↔标签 2dp。选中：**40dp 高胶囊**（宽 = 项宽 − 8，radius 100），底 `#E8F0FE`（暗 `#8AB4F8`）+ 图标/文字 `#1967D2`（暗 `#202124`）；未选：`#444746`（暗 `#C4C7C5`）。切换：胶囊 **180ms `Standard`**，颜色 150ms `CssEase`；整条导航不做位移。

## 4. 动效

**4.1 曲线字典（可直接贴）**

```kotlin
object MuseEase {
  val Standard   = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f) // cubic-bezier(.2,0,0,1) 默认：视图/浮层/move
  val Toolbar    = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f) // (.4,0,.2,1) 顶栏吸附
  val Emphasized = CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f) // (.4,0,1,1) 展开
  val Decelerate = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f) // (0,0,.2,1) 收起/退出
  val CssEase    = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f) // ease：颜色专用
  val EaseOut    = CubicBezierEasing(0.0f, 0.0f, 0.58f, 1.0f) // 对勾
}
```
禁用 `FastOutSlowInEasing`、任何 `spring`/overshoot（回弹会立刻变成「Material 演示稿」）、任何 `300ms` 一刀切。

**4.2 总表**

| # | 场景 | 触发 | 时长 | 曲线 | Compose 落地 |
|---|---|---|---|---|---|
| 1 | 顶栏跟手隐藏 | 滚动中累加 delta | **1:1 无动画** | 无 | `Modifier.offset { IntOffset(0, offsetPx) }`，offset ∈ [−104dp, 0] |
| 2 | 顶栏吸隐藏 | 上滑累计 >24dp 且仍在滚 | **240ms** | `Toolbar` | `Animatable.animateTo(-104f, tween(240, MuseEase.Toolbar))` |
| 3 | 顶栏回显 | 下滑任意 delta >4dp / 到顶 | **240ms** | `Toolbar` | 同上反向 |
| 4 | 搜索行 | 与顶栏同一个 offset | 跟随 | 无 | 不写独立动画（两个动画会错位 12ms，肉眼可见） |
| 5 | 列表项 move | 排序、插入、删除 | **210ms** | `Standard` | `Modifier.animateItemPlacement(tween(210, MuseEase.Standard))` |
| 6 | 排序整体切换 | 位移项 >50% | **160ms** | `Standard` | 外层 `Crossfade(targetState = sortKey, tween(160))`，内部关 move |
| 7 | 页面切换 | 底部导航 / 进子页 | **180ms**（旧页 90ms 淡出） | `Standard` | `Crossfade(180)` + `graphicsLayer { translationY = 4.dp.toPx() * (1-t) }` |
| 8 | 底部导航选中 | 点 tab | **180ms** | `Standard` | 胶囊 `animateDpAsState`/`animateFloatAsState`；图标色 150ms `CssEase` |
| 9 | 日夜切换 | 系统/手动（§4.4） | **500ms** | `CssEase` | 单 `animateFloatAsState` 驱动 `Color.lerp` |
| 10 | AI 建议卡出现 | 新建议 | **200ms** | `Standard` | alpha 0→1 + `translationY` 8dp→0 + `animateContentSize(tween(200))` |
| 11 | AI 建议卡消失 | 采纳/忽略 | **140ms** | `Decelerate` | alpha 先走，height 后收；比出现快 |
| 12 | 开关 | 点按 | **80ms** | `Linear` | 轨道色 / 圆点位移 / 直径 |
| 13 | 复选对勾 | 勾选 | **140ms** | `EaseOut` | 对勾 `scale` 0→1 |
| 14 | 按压/状态淡出 | 按下 → 抬起 | 进 **0ms** / 出 **120ms** | `CssEase`(出) | 12% 进用 `snap`、8%→0 出用 tween；**不用 ripple** |
| 15 | 折叠区展开 | 「高级」类开关 | **460ms** | `Standard` | `animateContentSize` + chevron 旋转 180° |
| 16 | 弹窗 | 打开 / 关闭 | 进 **200ms** / 出 **150ms** | `Standard` | 缩放 0.96→1（仅弹窗允许，其余不缩放） |
| 17 | BottomSheet | AI 侧栏 | 进 **300ms** / 出 **200ms** | `Standard` | scrim 200ms `Linear` |
| 18 | Snackbar | 保存/删除撤销 | 进 **300ms** / 出 **200ms** | `Standard` | 自下 8dp 上移 + alpha |
| 19 | reduced-motion | 系统开启 | **1ms** | — | 全局 `if (reduceMotion) 1 else n`；不要用 0（Compose 也会丢完播回调） |

**4.3 顶栏状态机（硬指标：不许常驻）**

```
offsetY ∈ [−104dp, 0]，104 = TopBar 56 + SearchRow 48（编辑页只有 56）
滚 → 跟手 1:1 累加，clamp；向上滚 → 立即回 0
滚 → 停手时：若 offsetY < −24dp → 240ms 吸附到 −104dp；否则 240ms 回 0
滚 → 任意下滑 > 4dp → 240ms 回 0（不等停手）；到顶 overscroll 强制 0
隐藏态：不画 1dp 底线、不画阴影、不占位、不拦截触摸；内容直上到状态栏下方 0dp
编辑页阈值放宽到 12dp（避免打字时误触隐藏）
实现：NestedScrollConnection 累加 + Animatable + offset，不要用 TopAppBar/enterAlwaysScrollBehavior
```
**不能用 `TopAppBar` + `enterAlwaysScrollBehavior()` 的原因**：它把「已隐藏」表达成负 elevation 的常驻条，滚停后仍留 56dp 占位与一条阴影线——正是用户否掉的「常驻」。

**4.4 日夜切换做法（不许硬切）**

不用 `Crossfade`：它同时挂两套主题，中间帧是两个页面叠影、且整棵树重组两次。用**单值 lerp**：`val t by animateFloatAsState(if (dark) 1f else 0f, tween(500, easing = MuseEase.CssEase), label = "theme")`，palette 每个色 `Color.lerp(light, dark, t)`；`MaterialTheme.colorScheme` 用 lerp 后的值构造（`lightColorScheme(primary = lerpApp(...), …)` 或 `colorScheme.copy(...)`）。
**为什么不是 16 个 `animateColorAsState`**：16 条独立动画各自重组、相位不同，会出现「文字先变蓝、背景后变灰」的脏帧；单 `t` 只触发 1 次重组，全部颜色严格同步。系统 `isSystemInDarkTheme()` 与手动三档走同一条路径；500ms 期间不做任何位移动画。

**4.5 与已存在的 `MuseMotion.kt` 冲突（需 lead 裁决）**：该文件已写死 Page 220 / Move 320+`FastOutSlowIn` / Collapse 460 / Row 56dp / Fab 56dp / `Decelerate` `(0,0,0,1)`；本规范按 Chromium 取 Page **180**、Move **210+Standard**、顶栏吸附 **240**（460 只给折叠区）、行 **48/64**、**无 Fab**、`Decelerate` **`(0,0,.2,1)`**。建议以本节为准，就地改这 6 个常量，不要让两套时长并存。

## 5. 图标

**通用参数**：24dp 画布 / 视觉 20dp（留 2dp 安全边距）/ **描边 1.75dp**（Chromium 1.6–2dp 的中间值）/ `StrokeCap.Round` + `StrokeJoin.Round` / 无填充色块（对勾、开关圆点除外）。tint：默认 `#444746`（暗 `#C4C7C5`），选中 `#1967D2`，禁用 38%。
**来源纪律**：`material-icons-core` 只有 **Filled** 一套（`Icons.Outlined` 全集在 `material-icons-extended` ≈ 34MB，禁引）。所以 core 里有的直接用，其余自绘：`ImageVector.Builder(24.dp)` + `path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f, strokeLineCap/Join = Round)`，使用时 `tint(...)`。

| 名称 | 语义 | 来源 | 画法要点 |
|---|---|---|---|
| `MuseIcons.Note` | 笔记 | 自绘 | 圆角方框 + 3 横线（M9 9h7 / M9 13h7 / M9 17h4） |
| `MuseIcons.Todo` | 待办 | 自绘 | 3 个 4dp 勾 + 3 条线，勾左、线右 |
| `MuseIcons.Sparkle` | AI | 自绘 | 四角星单线（M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9z），**每屏只许出现 1 处** |
| `MuseIcons.Sidebar` | AI 侧栏开关 | 自绘 | 圆角方框 + 右侧竖线（x=15），表示面板 |
| `MuseIcons.Pin` | 置顶 | 自绘 | 钉形：M9 4h6l-1 6 3 3v2H7v-2l3-3z + 竖杆 M12 15v5 |
| `MuseIcons.Sort` | 排序 | 自绘 | 3 条渐短横线 + 右侧下降箭头；与 `FilterList` 区分（不做漏斗） |
| `MuseIcons.ThemeContrast` | 外观 | 自绘 | 圆 + 右半实心（表示浅/深） |
| `Icons.Filled.Search` | 搜索 | core | 16dp 显示（工具栏内），不要换成按钮 |
| `Icons.Filled.Add` | 新建 | core | 24dp，顶栏右上 |
| `Icons.Filled.Close` | 关闭/清除 | core | 清除按钮 24dp，有文本才出现 |
| `Icons.Filled.Check` | 完成 | core | 复选内 12dp |
| `Icons.Filled.ArrowBack` | 返回 | core | 40dp 视觉圆、48dp 触摸 |
| `Icons.Filled.MoreVert` | 更多 | core | 24dp |
| `Icons.Filled.Settings` | 设置 | core | 分节行左图标 20dp |
| `Icons.Filled.Delete` | 删除 | core | 危险色 `#B3261E`（暗 `#F2B8B5`） |
| `Icons.Filled.DateRange` | 日期/截止 | core | 12sp 时间前的 16dp 小图标 |

禁止：彩色插画风图标、双色图标、把 sparkle 做成发光渐变、把图标描边加到 2.5dp（会像 M3 的粗描边体系）。

## 6. 暗色模式

| 项 | 亮色 | 暗色 |
|---|---|---|
| 页面 | `#FFFFFF` | `#202124` |
| 卡片 | `#FFFFFF` | `#292A2D`（= 页面 + 4% 白叠层） |
| **卡片凭什么分层** | elevation-2 阴影 | **色阶差（#202124 → #292A2D）+ 同一条阴影只当卡片边缘暗边**；阴影在暗色几乎不可见，**不要靠加深阴影**，也不要加描边 |
| 分隔线 | `rgba(0,0,0,.06)` | `rgba(255,255,255,.10)` |
| hairline（输入/表格） | `rgba(0,0,0,.14)` | `rgba(255,255,255,.14)` |
| 主色（文字/图标/描边/焦点环） | `#0B57D0` | **`#A8C7FA`** |
| 主按钮 | 底 `#0B57D0` / 字 `#FFF` | 底 `#A8C7FA` / 字 `#062E6F` |
| 选中胶囊 | 底 `#E8F0FE` / 字 `#1967D2` | **底 `#8AB4F8` / 字 `#202124`（反色，不是加深）** |
| 正文 / 次要 | `#1F1F1F` / `#444746` | `#E3E3E3` / `#C4C7C5` |

- **不用纯黑**：`#000000` 会让「4% 白叠层」的卡片变成亮斑、层级反转，OLED 省电不是理由；页面最暗就是 `#202124`。
- 正文不用纯白 `#FFFFFF`（过曝，12sp 说明会反客为主）；暗色下不加描边「看清卡片」（命中反例「每个块都描边」）；图片/封面不加半透明遮罩，禁用态才 38%。

## 7. 反例清单（命中 2 条以上就不像 Google）

| 反例 | 为什么一眼不像 | 正确改法 |
|---|---|---|
| 卡片 24dp / 20dp 大圆角 | Chromium 全仓没有 `border-radius:24px`；大圆角会裁掉首尾行，48dp 密集列表失去直线节奏 | 卡片 8dp；只有悬浮导航例外 16dp |
| 蓝紫渐变、玻璃拟态 `backdrop-filter` | WebUI 全是平涂色，全仓无 `backdrop-filter` | 平涂 `#FFFFFF`/`#292A2D` + elevation 分层；遮罩纯 `rgba(0,0,0,.6)` |
| 居中 hero + slogan + 插画，设置项在折线以下 | 设置页没有 hero，首像素就是 56dp 工具栏 | 顶栏后 20+32+12 直接进卡片；只有空状态可居中 |
| 两个搜索入口（输入框 + 放大镜按钮 / 页内再一个搜索框） | 用户第一硬要求；会让人不知道哪个是全局 | 唯一 36dp 胶囊，放大镜是 16dp 装饰，有文本才出清除 |
| 第二个品牌色（绿=完成、紫=AI、橙=提醒） | 强调色只有一个 `#0B57D0` | 完成用对勾 + 13sp 删除线；AI 用 `#D3E3FD` 底 + `#041E49` 字；提醒用正文加粗 |
| 直接用 M3 开关 52×32 / 200ms | 比 Chromium 大 2 倍、慢 2.5 倍，一屏 6 个开关立刻「Material 味」 | 34×20 + 80ms `Linear` + 48dp 触摸 |
| 每个块都描边（卡片 1dp、行再 1dp、弹窗也 1dp） | 卡片 `border:0` + elevation-2 是唯一分层手段，描边会和阴影打架 | 卡片删边框；行只留 `1px rgba(0,0,0,.06)` 且首行无 |
| hover 位移 `translateY(-2dp)` / `scale(1.02)` | 源内 `transform` 只用在开关圆点、对勾、chevron 三处 | 只换底色 8% / 12%，不加位移缩放 |
| ripple 波纹 + hover 阴影加深 | Chrome 状态是单层底色 tint，没有扩散、没有第二层阴影 | `indication = null` + 0ms 叠 12%，抬起 120ms 淡出 |
| 标题 28–32sp / 700 + 副标题 | 工具栏 h1 是 22sp/500、字距 0 | 22/500；副标题删掉，说明放 12sp 行内 |
| 底部 5 tab + 中央凸起 FAB | Google 的创建入口在顶栏 `+`；FAB 会把悬浮导航挤成「音乐 App」 | 4 tab 等分；新建走顶栏 `+` |
| 页面切换横向滑入 / 共享轴放大 | 这是 iOS/M3 语法，Chromium 是淡入 + 4dp 上移 | 180ms `Crossfade` + `translationY` 4dp→0 |

## 8. 组件清单（给 UI 小组直接实现）

| 组件 | 形态与尺寸 | 关键约束 |
|---|---|---|
| `MuseTopBar` | 56dp：左 16 标题 22/500 或返回 48，右图标按钮 48×48 | 可整体 offset 隐藏；不画底线/阴影 |
| `MuseSearchField` | 360×36dp 胶囊（radius 100），底 `#ECEFF7`/`#282828`，左 16 放大镜 16dp，清除 24dp | 全局唯一；聚焦不换边框，只出 2dp 焦点环 |
| `MuseCard` | 白/`#292A2D`，radius 8，无边框，shadow 2dp，`clip(shape)` | 内容卡 padding 16；行卡 padding 0 |
| `MuseRow` | 高 48（单行）/ 64（双行），padding `0 16`，1dp 分隔线（首行无） | 左图标 20 + 12 间距；右控件；pressed 12% |
| `MuseSectionHeader` | 32dp 块（8+20+4），14/500，外距 20/12 | 不居中、不带副标题 |
| `MuseSwitch` | 轨道 34×20，圆点 12→14，80ms linear | 触摸 48；禁用换色不降透明 |
| `MuseFilterChip` | 高 32dp 胶囊，13/500，选中 `#E8F0FE`+`#1967D2` | 无描边；触摸 40 |
| `MuseSegmentedTabs` | 外框 44dp（内 padding 2），选中 40dp 胶囊 `#0B57D0`+白字，13/500 | 2–3 段；等宽；不滑动指示器 |
| `MuseButton` | 36dp 胶囊，minWidth 68，主/次/文字三态 | 一屏 1 个主按钮 |
| `MuseTextField` | 填充式 40dp（视觉 36），radius 4，底 `#ECEFF7` | 聚焦用底部内嵌 2dp 线，不改高度 |
| `MuseFloatingNav` | 64dp，边距 12，radius 16，shadow 6dp，选中 40dp 胶囊 | 4 项等分；底部留 insets |
| `MuseAiChip` | 高 32dp 胶囊，底 `#D3E3FD` / 字 `#041E49`，左 sparkle 16dp | 每屏 ≤3 个，不带动画光环 |
| `MuseEmptyState` | 图标 48 灰 + 标题 16/500 + 说明 14 两行内，maxWidth 280 | 唯一允许居中的场景 |
| `MuseSnackbar` | 高 48，radius 8，底 `#303030`/`#E3E3E3`，字 13，左右 16 | 停留在导航上方 12dp；一个动作按钮 |
| `MuseDialog` | 宽 `min(512, 屏−48)`，radius 8，padding 24，标题 18/500，按钮 36 右对齐 | 遮罩 .6；进出 200/150ms |
| `MuseBottomSheet` | 满宽，高 60%，顶部 radius 8，拖柄 32×4，scrim .6 | AI 侧栏手机态；300/200ms |
| `MuseIconButton` | 触摸 48，视觉 40dp 圆，图标 24 | 无 ripple，按下叠 12% |

## 9. 四屏草图（数值化，实现者不用再问）

### 9.1 笔记列表页（392×844）
| 区块 | 高 | 起止 |
|---|---|---|
| 状态栏 | 24 | 0–24 |
| 顶栏：标题「墨语」22/500 左 16；`+`、`⋮` 各 48×48（末个距右 4） | 56 | 24–80 |
| 搜索行：6 + 胶囊 360×36 + 6 | 48 | 80–128 |
| 内容顶 padding | 8 | 128–136 |
| 分节标题「置顶」 | 32 | 136–168 |
| 卡片：双行 64 × n，行内 16，卡间 8 | 64n+(n−1) | 168–… |
| 内容底界（可滚区 **604**） | — | 732 |
| 安全距 12 → 导航 64 → 12 → 系统导航 24 | 112 | 732–844 |

> 无分节时首卡直接 136 起；每行结构：标题 15/500/21 + 4 间距 + 摘要 13/20 单行 + 行右时间 12/17。顶栏+搜索行作为一个整体隐藏（§4.3）。

### 9.2 笔记编辑页（含 AI 侧栏）
| 区块 | 高 | 起止 |
|---|---|---|
| 状态栏 | 24 | 0–24 |
| 顶栏：返回 48（左 4）+ 标题 16/500 单行省略 + AI 48 + `⋮` 48 | 56 | 24–80 |
| padding 8 + 笔记标题 22/30/500（≤2 行） | 68 | 80–148 |
| 间距 | 12 | 148–160 |
| 正文 15sp/26，左右 16（宽 360），段间 12 | 至 732 | 160–732 |
| 底部：IME inset；**无悬浮导航** | — | — |

> 滚动时顶栏 −56dp 隐藏（阈值 12dp）；AI 入口只有顶栏 1 处。
> **AI 侧栏（手机）**：`MuseBottomSheet` 高 **60% = 506dp**（338 起），顶部 radius 8，拖柄 32×4 距顶 8；内部：标题行 48（「AI 建议」15/500 + 关闭 48）+ 1dp 分隔 + 列表（左右 16，卡间距 8，卡内 16，动作按钮 36）。scrim `rgba(0,0,0,.6)`。进 300ms / 出 200ms。
> **平板 ≥600dp**：侧栏从右侧滑入，宽 **360dp**、全高、左侧 1dp 分隔线、无圆角、无 scrim 变暗（内容仍可见）。

### 9.3 待办页
| 区块 | 高 | 起止 |
|---|---|---|
| 状态栏 24 + 顶栏：「待办」+ 排序 48 + `⋮` 48 | 80 | 0–80 |
| 分段区：4 + `MuseSegmentedTabs` 44 + 8（左右 16） | 56 | 80–136 |
| 内容 padding | 8 | 136–144 |
| 分组卡：行 48（复选 16 + 文字 14 + 右时间 12）或双行 64（含备注），首行无分隔线 | — | 144–… |
| 内容底界（可滚区 **588**） | — | 732 |
| 导航区 | 100 | 744–844 |

> 本页不放搜索框（搜索在列表页，避免「两个入口」）；新建待办走顶栏 `+`，不做底部输入条。

### 9.4 设置页
| 区块 | 高 | 起止 |
|---|---|---|
| 状态栏 24 + 顶栏：「设置」22/500 | 80 | 0–80 |
| 分节上距 / 标题「显示」32 / 下距 12 | 20+32+12 | 80–144 |
| 卡 A：行 64（外观 + 右侧 44dp 分段）+ 1dp + 行 48（跟随系统 开关 34×20） | 113 | 144–257 |
| 分节上距 / 标题「编辑」32 / 下距 12 | 64 | 257–321 |
| 卡 B：行 48 ×3（2 条分隔线）：默认字号、自动保存、AI 建议 | 146 | 321–467 |
| 分节上距 / 标题「数据」32 / 下距 12 | 64 | 467–531 |
| 卡 C：行 48 ×2（导出、清空） | 97 | 531–628 |
| 628–732 空白 → 732 安全距 12 → 导航 100 | — | 628–844 |

> 卡 A 的 64dp 行：左标题 15/500 垂直居中，右侧分段 44dp（宽 168 = 3×56），分段内 2dp padding、选中 40dp 胶囊。

## 10. 令牌增量 / API 可用性 / 验收

**10.1 新增令牌（改 lead 色值 0 处；全部落在 Chromium 调色板内，不引入第二强调色）**

| 令牌 | 亮 | 暗 | 用途 |
|---|---|---|---|
| `SecondaryBorder` | `#A8C7FA` | `#047DB7` | 次按钮描边 |
| `SwitchTrackOff` | `#E1E3E1` | `#444746` | 关闭态轨道（`--surface-variant`） |
| `InverseSurface` | `#303030` | `#E3E3E3` | Snackbar 底 |
| `InverseOnSurface` | `#F2F2F2` | `#1F1F1F` | Snackbar 字 |
| `Scrim` | `0x99000000` | 同 | 弹窗/抽屉遮罩 |
| `ShadowKey` | `0x4D000000` | 同 | `Modifier.shadow(spotColor=…)` |
| `ShadowAmbient` | `0x26000000` | 同 | `Modifier.shadow(ambientColor=…)` |

阴影落地：卡 `shadow(2.dp)`、浮层 `shadow(6.dp)`、弹窗 `shadow(24.dp)`，后两者带上面两个色。**建议（非必须）**：`headlineSmall` 字重 Normal→Medium、`bodySmall` 行高 19→20。

**10.2 Compose 版本可用性（已对 1.2.0 / 1.6.1 产物核对）**
- `Modifier.animateItemPlacement()`：foundation 1.6.1 的 `LazyItemScope` **只有这个方法**；`animateItem()` 是 1.7 才改的名，写它会编译失败。若报实验性 API，加 `@OptIn(ExperimentalFoundationApi::class)`。
- `SegmentedButton`/`SingleChoiceSegmentedButtonRow`：1.2.0 有，但需 `@OptIn(ExperimentalMaterial3Api::class)`，且默认 40dp 高 + 胶囊；要 44dp 外框 + 2dp 内边距得覆盖 `height`。推荐自绘 `MuseSegmentedTabs`。
- `Switch`：1.2.0 有，52×32 + 200ms，**不用**。
- `TopAppBar` + `enterAlwaysScrollBehavior()`：有，但表达不出「0 高度」，**不用**（§4.3）。
- `Crossfade` 在 `androidx.compose.animation`；若未解析，显式加 `implementation("androidx.compose.animation:animation")`（BOM 管版本）。
- `CubicBezierEasing` / `animateColorAsState` / `Color.lerp` 均在 `animation-core` 与 `ui-graphics`，无需新依赖。
- 波纹：M3 1.2.0 用 `indication = null` 自绘叠加；`ripple()` 是 1.3 的 API，`rememberRipple` 已废弃，都别用。

**10.3 验收（交付前逐条打勾）**
1. 六个尺寸对：顶栏 56、搜索 36 高胶囊、卡片 8dp 圆角、卡内 16、卡间 8、行 48/64。
2. 顶栏能完全消失：滚到底后截图里没有任何 56dp 条、没有 1dp 线。
3. 只用 1 个搜索框，且全屏 `TextBox`/`BasicTextField` 计数为 1。
4. 暗色下卡片不靠阴影也能分层（截灰度图仍能分辨 #202124 与 #292A2D）。
5. 开关切换 ≤80ms 完成、无回弹；复选对勾无位移。
6. 日夜切换录屏 500ms，中间帧无「文字先变、背景后变」。
7. 无障碍：可点行 ≥48dp、开关有 `role=Switch`、图标按钮有 `contentDescription`。
8. 全页 grep 无 `Color(0xFF…)` 字面量（只允许 `palette()` 取色），无 12/20/24dp 圆角。
