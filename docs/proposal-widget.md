# 墨语 ink-muse · 桌面小组件技术提案（AppWidgetProvider + RemoteViews）

> w4 / 2026-12-01。产出：`com.inkspire.muse.widget` 包 + 新增 `res/xml|layout|drawable`。
> 约束：不新增依赖（无 Glance / Room / WorkManager）；minSdk 23 / targetSdk 34 / compileSdk 36。
> 事实基线：AOSP `RemoteViews`/`CompoundButton`（android-14 与 main）、`android-36/data/api-versions.xml`、`attrs.xml`、官方文档（§11）。
> 数据接口以 `docs/INTERFACES.md` + 现有 `data/Repo.kt` 为准。

**结论**：不做集合组件（ListView/GridView）→ 静态 8 行槽位 + 翻页；不用 CheckBox（minSdk 23 拿不到）→ ImageView + 两套 drawable；所有交互 = 点按 → PendingIntent 广播 → `Repo` 改内存 → 立刻 `updateAppWidget`；`updatePeriodMillis` 只当兜底。

## 1. 能力边界（先钉死）

| 类 | 最低 API | 说明 |
|---|---|---|
| TextView / ImageView / ImageButton / Button / ProgressBar / Chronometer / AnalogClock / TextClock / ViewFlipper | 1 | 主力，够用 |
| LinearLayout / FrameLayout / RelativeLayout | 1 | **布局只用这三种**（GridLayout / ViewStub 也在官方列表，用不到） |
| ListView / GridView / StackView / AdapterViewFlipper | 11 | 必须配 `RemoteViewsService` + `setRemoteAdapter`（API 35 起废弃），条目模板 PendingIntent 必须 `FLAG_MUTABLE` |
| CheckBox / RadioButton / RadioGroup / Switch | **31** | 官方：Android 12 起才支持，只有 `layout-v31` 能放 |
| 自定义 View / 上述类的子类 | — | 官方明确 "Descendants of these classes are not supported" |

**不能用**：RecyclerView、Compose、ConstraintLayout / CoordinatorLayout / Material 组件、ScrollView / NestedScrollView（非集合不能滚）、EditText（不能输入）、WebView / SurfaceView / ViewPager、`onTouch` / 手势 / 动画 / 长按菜单、`?attr/`（宿主主题不可控）。`<include>` 可用；圆角/描边/渐变只能靠 drawable XML。

### 1.1 这几个 API 在 minSdk 23 的可用性

| API | since | 结论 |
|---|---|---|
| `setTextViewText(Int, CharSequence)` | 1 | ✅ minSdk 23 直接用 |
| `setViewVisibility(Int, Int)` | 1 | ✅ 按尺寸裁行 / 空态切换 |
| `setOnClickPendingIntent(Int, PendingIntent)` | 3 | ✅ 唯一点击手段 |
| `setCheckBoxChecked` | **不存在** | ❌ 编译不过；API 31 的对应物是 `setCompoundButtonChecked(int, boolean)` |
| `setCompoundButtonChecked` / `setOnCheckedChangeResponse` | 31 | ⚠️ 要 `layout-v31` + CheckBox；广播带 `EXTRA_CHECKED`（`android.widget.extra.CHECKED`）；minSdk 23 不能依赖 |
| `setInt(id, "method", v)` | 3 | ⚠️ 目标方法必须带 `@RemotableViewMethod`，否则 apply 抛 `ActionException: ... can't use method with RemoteViews` |
| `setImageViewResource` / `setTextColor` | 1 / 3 | ✅ 换图标 / 代码注入主题色 |
| `setViewPadding` / `setContentDescription` | 16 / 15 | ✅ 命中区 / 无障碍 |

### 1.2 勾选待办怎么写（关键纠偏）

- `CompoundButton.setChecked(boolean)` **没有** `@RemotableViewMethod`（AOSP 14 与 main 一致）→ `setBoolean(id,"setChecked",true)` 在宿主 apply 时直接抛异常；`setCheckBoxChecked` 根本不存在。
- CheckBox 还有两坑：宿主 `AppWidgetHostView` 把触摸统一转成 PendingIntent，子 View 拿不到 `onCheckedChange`；CheckBox 自身可聚焦/可点击，抢"点整行打开"。
- 采用：**ImageView 当勾选圈**（View 48×48dp、视觉 24dp、padding 12dp）+ `setImageViewResource(widget_check_off/_on)` + `setOnClickPendingIntent`。题设的 TextView+两个 compound drawable 也能画圈，但圈会并进文字、没法把"点圈勾选"和"点整行打开"分成两个热区，所以不用。状态永远由 `Repo` 回写后重绘，组件不自己变。
- 完成态叠加：标题 `setTextColor(次要色)` + `setInt(titleId,"setPaintFlags", STRIKE_THRU_TEXT_FLAG or ANTI_ALIAS_FLAG or SUBPIXEL_TEXT_FLAG)`（`setPaintFlags` 有注解、可用；别把抗锯齿标志丢了）。

## 2. 待办小组件

**取数与排序**：只取未完成；逾期 → 今天 → 未来 → 无日期，组内 `priority`↓ → `dueAt`↑ → `createdAt`↑（复用产品规则）。排序放 `Repo`，组件不自己排：`Repo.widgetTodos(target, filter, limit)`、`Repo.widgetTodayProgress(target)`。`target = all | listId`，`filter = today | all`。

**布局**：单布局 + 8 行槽位；行 48dp、header 48dp、根 padding 12dp。可见行数按实际高度算：`rows = ((h - 24 - 48) / 48).coerceIn(1, 8)`（`h` 取 `AppWidgetManager.getAppWidgetOptions` 的 `OPTION_APPWIDGET_MIN_HEIGHT`，API 31+ 还可用 `OPTION_APPWIDGET_SIZES`）；`h < 160` 时连 header 一起隐藏，保 1 行。

| 尺寸档 | 估算可用（`73n-16 × 118m-16`，Pixel 4） | 显示 |
|---|---|---|
| 2x2 | ≈130×220dp（minHeight 110dp 兜底） | header + 3 行，隐藏 due / 翻页 / 筛选 |
| 4x2 | ≈276×220dp | header + 3 行 + due + 筛选 |
| 4x4 | ≈276×456dp | header + 8 行 + 翻页 + 筛选 |

| 点哪里 | 动作 | 结果 |
|---|---|---|
| 勾选圈 `check_i` | `WIDGET_TOGGLE_TODO`（广播） | 立即 `Repo.toggleTodo` → 内存 emit（App 列表同帧变）→ `updateAppWidget(该实例)` |
| 行 `row_i` | `WIDGET_OPEN_TODO`（Activity） | 打开对应清单并滚动到该条 |
| `btn_add` | `WIDGET_QUICK_ADD`（Activity） | `QuickAddActivity` 输入，保存回桌面 |
| 标题 / 空白 | `WIDGET_OPEN_APP`（Activity） | 打开待办 tab |
| `btn_prev/next` | `WIDGET_NEXT_PAGE`（广播） | 改 page 只刷该实例 |
| `btn_filter` | `WIDGET_TOGGLE_FILTER`（广播） | 今天/全部切换 |

- 翻页越界收敛：`page.coerceIn(0, maxPage)`；已删条目不留在页内。
- 局部优先：点击后先按已完成样式重绘一次（≤150ms 视觉反馈），落盘（400ms debounce）后再全量刷一次。
- 多实例：`widget_cfg` SharedPreferences 按 `todo:<widgetId>:target|filter|page` 存（尺寸走 `getAppWidgetOptions`，业务配置不塞 options）；`onDeleted` 清键，`onRestored` 迁移键。

**笔记组件**：`Repo.widgetNotes(scope, limit)`，`scope = all | fav | folder:<id>`；排序 置顶 → `updatedAt`↓，排除 `archived` / `trashedAt>0`。2x2 单条卡（标题 15sp 2 行 + 摘要 12sp 2 行 + 时间 11sp）；4x2/4x4 为 4/8 行（标题 13sp 1 行 + 右侧 11sp 时间）。点击 `WIDGET_OPEN_NOTE` → `MainActivity` + extras；`+` 新建；`搜索` 打开 App 搜索。两个 layout：`widget_note_single.xml`（2x2）与 `widget_note_list.xml`（h≥160 时用）。

## 3. 资源清单

### 3.1 `res/xml/widget_todo_info.xml`（完整示意）

```xml
<appwidget-provider xmlns:android="http://schemas.android.com/apk/res/android"
    android:initialLayout="@layout/widget_todo"
    android:minWidth="110dp"
    android:minHeight="110dp"
    android:minResizeWidth="110dp"
    android:minResizeHeight="110dp"
    android:targetCellWidth="2"
    android:targetCellHeight="2"
    android:resizeMode="horizontal|vertical"
    android:updatePeriodMillis="1800000"
    android:previewLayout="@layout/widget_todo_preview"
    android:previewImage="@drawable/widget_todo_preview_img"
    android:description="@string/widget_todo_desc"
    android:configure="com.inkspire.muse.widget.WidgetConfigActivity"
    android:widgetCategory="home_screen"
    android:widgetFeatures="reconfigurable" />
```

属性要点：`minWidth/minHeight`=2 格（70n−30=110dp），API 31+ 宿主优先用 `targetCellWidth/Height`；`updatePeriodMillis` 只有「≥1800000（30 分钟）」或「0=关」两种合法语义；`previewLayout`(31+，优先) / `previewImage`(11+，需位图) / `description`(31+) / `widgetFeatures="reconfigurable"`(28+)。`res/xml/widget_note_info.xml` 与上**同构**，只改：`initialLayout=@layout/widget_note_list`、`previewLayout=@layout/widget_note_preview`、`previewImage=@drawable/widget_note_preview_img`、`description=@string/widget_note_desc`。两张 previewImage 需 D 资产组出 PNG（400×400，`drawable-nodpi`）；`previewLayout` 必须是**静态假数据布局**，不能复用真实布局（真实布局靠运行时填充，预览会空白）。

### 3.2 `res/layout/widget_todo.xml` 结构骨架

```
LinearLayout @id/widget_root vertical padding=12dp background=@drawable/widget_bg_light
├─ LinearLayout @id/header_row h=48dp gravity=center_vertical
│   ├─ ImageView @id/btn_prev  48x48 padding=12dp src=@drawable/widget_ic_prev   (仅 4x4)
│   ├─ TextView  @id/header_title 13sp maxLines=1 ellipsize=end layout_weight=1
│   ├─ ImageView @id/btn_next  48x48 padding=12dp src=@drawable/widget_ic_next   (仅 4x4)
│   ├─ TextView  @id/btn_filter 13sp minWidth=48dp gravity=center "今天"
│   └─ ImageView @id/btn_add   48x48 padding=12dp src=@drawable/widget_ic_add
├─ row_0 .. row_7（8 份）：LinearLayout h=48dp gravity=center_vertical
│   ├─ ImageView @id/check_i 48x48 padding=12dp src=@drawable/widget_check_off
│   ├─ TextView  @id/title_i 13sp maxLines=1 ellipsize=end layout_weight=1
│   └─ TextView  @id/due_i   12sp maxLines=1（宽 <200dp 时 GONE）
└─ LinearLayout @id/empty_row h=48dp（默认 GONE）→ TextView @id/empty_hint 13sp "今天没有待办"
```

`widget_note_list.xml`：`header_row`（标题 + `+` + 搜索）+ `note_0..note_7`（`title_i` 13sp 1 行 + `time_i` 11sp）；`widget_note_single.xml`：`title` 15sp 2 行 + `snippet` 12sp 2 行 + `time` 11sp。全部尺寸写死 dp/sp：不用 `?attr/`、不用百分比、不用 ConstraintLayout；根节点别 `wrap_content`（宿主会强拉）。

### 3.3 主题与 drawable

```xml
<!-- res/drawable/widget_bg_light.xml；dark 版同构换色 -->
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
  <solid android:color="#FFFFFFFF" />
  <corners android:radius="20dp" />
  <stroke android:width="1dp" android:color="#0F000000" />
</shape>
```

- `widget_check_off.xml`：24dp 圆环（stroke shape，环宽 1.5dp，`#747775`）；`widget_check_on.xml`：主色实心圆 + 白色对勾。
- 可选 `res/drawable-v31/widget_bg_*.xml`：用 `@android:dimen/system_app_widget_background_radius`（框架值 28dp）；**必须放 v31**，<31 该资源不存在会崩。
- 壳 20dp 圆角 + 内部 chip 8dp；外层再留 12dp padding——Android 12+ 宿主要按系统圆角再裁一次，不留边会切字。

## 4. Provider、action 与广播

| 类 | 职责 |
|---|---|
| `TodoWidgetProvider` / `NoteWidgetProvider` | `onUpdate` / `onAppWidgetOptionsChanged` / `onReceive`(自定义) / `onDeleted` / `onRestored` / `onEnabled` / `onDisabled` |
| `BaseWidgetProvider` | 共用：解析尺寸、读配置、`goAsync` + 协程分发、异常兜底 |
| `WidgetSync` | 签名固定（§9），主线程合并批量 `updateAppWidget` |
| `WidgetRender` / `WidgetPrefs` / `WidgetTheme` | 纯函数出 RemoteViews / 按 widgetId 存配置 / 读色板 |
| `WidgetConfigActivity` / `QuickAddActivity` | 添加时选清单或范围 / 透明单行输入 |

**action 清单**（全部显式 Intent；前 3 个广播到本包 receiver，中间 4 个走 `getActivity`，最后 1 个一般不用，`exported=false` 也能收）：

```
com.inkspire.muse.action.WIDGET_TOGGLE_TODO      // widgetId, todoId, rowIndex
com.inkspire.muse.action.WIDGET_NEXT_PAGE        // widgetId, delta(±1)
com.inkspire.muse.action.WIDGET_TOGGLE_FILTER    // widgetId
com.inkspire.muse.action.WIDGET_OPEN_TODO        // 走 getActivity，不是广播
com.inkspire.muse.action.WIDGET_OPEN_NOTE        // 同上
com.inkspire.muse.action.WIDGET_QUICK_ADD        // 同上（QuickAddActivity）
com.inkspire.muse.action.WIDGET_OPEN_APP         // 同上（MainActivity 根）
com.inkspire.muse.action.WIDGET_REFRESH          // App 内推；一般直接调 WidgetSync
```

`onReceive` 收自定义 action：`val pr = goAsync()` → `CoroutineScope(Dispatchers.IO).launch { try { … } finally { pr.finish() } }`。广播接收器 10s 视为无响应，必须 `finish()`；**不许**在 `onUpdate` 里联网或扫全库。

## 5. 刷新策略

`updatePeriodMillis` 官方硬事实：**小于 30 分钟无效**（不会比 30 分钟更频繁），`0` = 关闭。写 `1800000` 只作兜底（主题变化、漏推、时区变化最终一致）；产品稿 §5.3 写的是 `0`，若坚持 0，代价是深色/时区变化只能等下次点击或下次 App 启动才同步。不要用 `AlarmManager`/`Handler` 做分钟级自刷（被限流、耗电）。

| 时机 | 触发 | 说明 |
|---|---|---|
| 勾选 / 翻页 / 切筛选 | 广播 | 立即刷**该实例**，不等落盘 |
| App 内写操作 | `Repo.onDataChanged`（lead 接 `WidgetSync.refreshAll`） | 在 `delay(400)` 落盘后触发，比 UI 慢 400ms+，可接受 |
| 尺寸变化 | `onAppWidgetOptionsChanged` | 重算行数后 update 该 id |
| 首个/最后实例、系统周期、重绑 | `onEnabled` / `onDisabled` / `onUpdate` | 初始化默认配置 / 清理 / 兜底全量 |
| 开机 | `BOOT_COMPLETED`（豁免名单，manifest 可收，需 `RECEIVE_BOOT_COMPLETED`） | 重推全部实例 |
| 改时间/时区 | `ACTION_TIME_SET` / `ACTION_TIMEZONE_CHANGED`（豁免名单） | "今天/逾期"分组会变 |
| 语言切换 / 应用升级 | `ACTION_LOCALE_CHANGED`（豁免名单）/ `ACTION_MY_PACKAGE_REPLACED` | 文案与日期格式；升级后补推，收不到由 30 分钟兜底 |
| 夜间切换 | ❌ 收不到 `CONFIGURATION_CHANGED`（registered-only，不在豁免名单） | 靠 `Application.onConfigurationChanged`（进程活着）+ 30 分钟兜底 + 任意一次点击 |

```
【勾选】launcher 触摸 → PendingIntent(IMMUTABLE) → TodoWidgetProvider.onReceive
  → goAsync()（10s 预算）→ Repo.toggleTodo(id)   // 内存 StateFlow 立即 emit
       └→ App 内 Compose 同帧 recompose（同进程、同一 Repo 单例）
  → WidgetSync.refreshTodos(ctx) → updateAppWidget(widgetId, rv)   // ≤100ms
  → launcher 重绘（Pixel 50–150ms；MIUI/ColorOS 200–800ms）
  → 400ms debounce 落盘 → onDataChanged → refreshAll（幂等，不闪）→ pr.finish()

【App 内编辑】Compose → Repo.xxx() → StateFlow emit（UI 立即）→ 400ms 落盘 → onDataChanged
  → WidgetSync.refreshAll（全部实例，含尺寸重算）

【冷启动勾选】Application.onCreate → Repo.init 读 JSON（主线程，见 §8-1）→ onReceive → 同上，目标 ≤2s
```

## 6. 点击热区与 PendingIntent

- 命中 ≥48dp：行 48dp；勾选圈视觉 24dp 但 View 48×48；`+ / ← / → / 筛选` 全 48×48；`setContentDescription("完成：交材料")`。
- 覆盖顺序：子 View 的 `setOnClickPendingIntent` 优先；根 `widget_root` 挂 `OPEN_APP` 只吃空白；**不要**在 root 挂与子 View 相同 action（重叠区域派发不确定）。
- `FLAG_IMMUTABLE` 必须（API 23 起有，正好等于 minSdk；targetSdk 34 不带 mutability flag 直接崩）；用 `FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT`。
- **`filterEquals` 不比较 extras**：两个目标必须让 `requestCode` 或 `Intent.data` 不同——`requestCode = widgetId*16 + row`，`data = Uri.parse("muse://widget/todo/$widgetId/$todoId")`。
- 只有集合组件模板才需要 `FLAG_MUTABLE`（fill-in）；我们不用集合 → 全 IMMUTABLE。
- Activity 型：`Intent(ctx, MainActivity::class.java).addFlags(FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_SINGLE_TOP)`，extras 带 `route`/`targetId`（MainActivity 是 `singleTop`，已存在实例走 `onNewIntent`）。

## 7. 主题 / 圆角 / 深浅色

**推荐：一套 layout + 代码注入颜色**（不是两套 layout，也不是纯 `values-night`）。理由：
1. App 有 `SettingsStore.darkMode`（0 跟随系统 / 1 亮 / 2 暗），`values-night` 只跟系统，会和"App 内强制暗色"打架；
2. `CONFIGURATION_CHANGED` 无法 manifest 接收，宿主也不保证 uiMode 变化时重绘 → 只会出现"App 黑了组件还白"；
3. 两套 layout 的 8 个 row id 双份维护，容易漂移，且仍依赖宿主重绘。

落地：`WidgetTheme.colors(ctx)` 按 `darkMode` + `Configuration.UI_MODE_NIGHT_MASK` 出 `bg/textPrimary/textSecondary/accent/ring`（取 `MuseTokens`：亮 #FFFFFF/#1F1F1F/#444746/#0B57D0，暗 #292A2D/#E3E3E3/#C4C7C5/#A8C7FA）。文本 `setTextColor(id, colorInt)`；背景/勾选圈 `setInt(id,"setBackgroundResource", R.drawable.widget_bg_light|dark)`（`View.setBackgroundResource` 有注解）。**`setColorFilter` 只用于单色图标**——`ImageView.setColorFilter(int)` 确实有 `@RemotableViewMethod`（API 8 起），但给圆角背景上色会丢 shape。layout 里仍写 `values/values-night` 默认色作首帧兜底。

## 8. 已知坑（按翻车概率）

1. **冷启动主线程解析**：`MuseApp.onCreate → Repo.init` 同步读 `notes.json`（含正文）。库大时点勾选 >1s，逼近 10s 红线。缓解：组件只读轻量索引（产品 §3.3 的 `notes.index.json`/`todos.index.json`），`Repo.widget*` 走已加载内存。
2. **`setInt` 乱用**：任何无 `@RemotableViewMethod` 的方法都会让整块组件变 "Problem loading widget"；白名单：`setBackgroundColor` / `setBackgroundResource` / `setTextColor` / `setPaintFlags` / `setColorFilter(int)`。
3. **PendingIntent 复用**：只改 extras 不改 requestCode/data → 八个圈全指向同一条。
4. **MIUI / ColorOS**：重绘慢、`partialUpdate` 不生效、圆角被再裁。策略：只用全量 `updateAppWidget`；每次保持可见行数稳定，避免跳顶。
5. **深色 / drawable 缓存**：别指望宿主重绘；颜色必须随每次 RemoteViews 推。drawable 按资源 id 缓存，颜色若写死在同一个 drawable 里切主题不会变——必须 day/night 两套 drawable 用 `setBackgroundResource` 换 id。
6. **dimen/字体**：不用 `?attr/`、`@android:dimen/system_*`（<31 崩）；字号 sp（1.3 倍系统字体留余量），间距 dp。
7. **图片内存**：`updateAppWidget` 走 Binder（1MB），位图受 `6×w×h` 字节预算（Android 17 起强制）；v1.0 不放封面图，只用 vector 图标。
8. **更新风暴**：`onDataChanged` 可能每 400ms 来一次；`WidgetSync` 主线程 `Handler.removeCallbacks` 合并一次刷完。
9. **配置 Activity 陷阱**：声明 `android:configure` 后添加时**不会**自动调 `onUpdate`，必须自己 `updateAppWidget` + `setResult(RESULT_OK, data.putExtra(EXTRA_APPWIDGET_ID, id))`；**重启后空白**是因为 RemoteViews 不持久化，`BOOT_COMPLETED` 没注册就白等 30 分钟。

## 9. 与主 App 的数据契约

```kotlin
// 1) Repo（lead 写，w4 只调用）。现有 Repo.todos/notes StateFlow + toggleTodo(id): TodoItem? 已够用，以下保证「排序单一真源」
fun widgetTodos(target: String, filter: String, limit: Int = 8): List<TodoItem>
fun widgetTodayProgress(target: String): Pair<Int, Int>     // 今天 done / total
fun widgetNotes(scope: String, limit: Int = 8): List<Note>
fun hasWidgets(context: Context): Boolean                   // 无实例时跳过渲染
fun flush()                                                 // 立即落盘（组件点击路径可选）

// 2) 小组件侧（INTERFACES 已定，签名不变）
object WidgetSync {
    fun refreshAll(context: Context)   // 待办 + 笔记，全部实例；主线程合并、幂等
    fun refreshTodos(context: Context)
    fun refreshNotes(context: Context)
}

// 3) MainActivity 深链（lead 接线）
// extras: EXTRA_WIDGET_ROUTE = "note" | "todo" | "todos" | "search"；EXTRA_WIDGET_TARGET_ID = id
// 目标不存在（删除/归档）→ 落到对应列表 + toast「该条目已被删除」，不留白屏

// 4) manifest（lead 加；w4 给完整片段）
// receiver TodoWidgetProvider / NoteWidgetProvider：exported=false + APPWIDGET_UPDATE filter + meta-data
// receiver WidgetSystemReceiver：exported=false + BOOT_COMPLETED / MY_PACKAGE_REPLACED / TIME_SET / TIMEZONE_CHANGED / LOCALE_CHANGED
// activity WidgetConfigActivity：exported=true + APPWIDGET_CONFIGURE filter（系统从桌面拉起）
// activity QuickAddActivity：exported=false + 透明主题 + excludeFromRecents
// uses-permission RECEIVE_BOOT_COMPLETED
```

## 10. 验收清单（可勾选）

- [ ] 勾选后 **≤1s** 组件与 App 内列表都变；冷启动（杀进程）≤2s。
- [ ] 同一桌面加两个待办组件分别绑定"全部 / 某清单"，互不干扰；删一个另一个正常。
- [ ] 重启手机后组件内容正确（`BOOT_COMPLETED` 生效，不是空白等 30 分钟）。
- [ ] 系统深色 + App 内强制暗色两场景，组件与 App 配色一致，无白底黑字。
- [ ] 2x2 / 4x2 / 4x4 + 系统字体 1.3 倍：无裁切、无横向溢出、点击区 ≥48dp。
- [ ] 4x2/4x4 翻页与筛选正确；删条目后页码收敛不越界。
- [ ] 笔记组件点条目打开对应笔记；条目已删则落到列表并提示，不白屏。
- [ ] App 内增删改后 ≤1.5s 组件同步（400ms debounce + 渲染）。
- [ ] 「+」快速添加保存回桌面后条目立刻出现且不丢（`flush` 生效）。
- [ ] logcat 无 `can't use method with RemoteViews` / "Problem loading widget"；`onUpdate` 10s 内返回。
- [ ] 时区/语言切换、应用升级后文案与分组正确（或最迟 30 分钟内自愈）。
- [ ] 删除实例后 SharedPreferences 无残留键，无 listener 泄漏。

## 11. 参考

- RemoteViews 支持类与 `@RemotableViewMethod` 校验：AOSP `core/java/android/widget/RemoteViews.java`；`setChecked` 未注解见 `CompoundButton.java`（android-14 / main）。
- API 级别：`platforms/android-36/data/api-versions.xml`；属性定义：`data/res/values/attrs.xml`。
- 30 分钟刷新 / 10s 限制 / 尺寸档 / 状态型组件 / 广播豁免：<https://developer.android.com/develop/ui/views/appwidgets/advanced> · <https://developer.android.com/develop/ui/views/appwidgets/layouts> · <https://developer.android.com/develop/ui/views/appwidgets> · <https://developer.android.com/develop/background-work/background-tasks/broadcasts/broadcast-exceptions>
