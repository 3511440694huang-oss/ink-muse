# 墨语（ink-muse）

![version](https://img.shields.io/badge/version-1.7.0-0B57D0)
![platform](https://img.shields.io/badge/Android-6.0%2B-3DDC84)
![license](https://img.shields.io/badge/license-MIT-blue)
![dependencies](https://img.shields.io/badge/third--party%20dependencies-0-5F6368)
![tests](https://img.shields.io/badge/unit%20tests-190%20passed-188038)

> 本地优先的 Android AI 笔记与待办应用。数据留在本机，AI 能力由用户自备的模型供应商提供；
> 界面遵循 Android Chrome（Chromium）移动端设计规范，桌面小组件可直接操作待办。

## 简介

墨语是一款面向个人知识管理与轻量任务管理的 Android 应用，把「笔记」与「待办」放在同一套本地数据之上：

- **本地优先**：笔记、待办、分类以 JSON 存放在应用私有目录，不注册账号、不上传服务器、不收集使用统计。
- **AI 可插拔**：支持 OpenAI 兼容、Anthropic、Google Gemini 三类协议，接口地址与密钥均由用户填写；未配置时全部功能按本地规则运行。
- **可交互小组件**：待办小组件支持直接勾选、快速添加、按清单过滤与翻页，无需打开应用。
- **零第三方依赖**：不引入 Room、OkHttp、Gson、Navigation-Compose、WorkManager、Glance，全部能力以 Android 平台 API 实现。

| 项 | 值 |
|---|---|
| 包名 | `com.inkspire.muse` |
| 版本 | 1.7.0（versionCode 8） |
| 最低系统 | Android 6.0（API 23） |
| 目标系统 | Android 14（API 34），compileSdk 36 |
| 安装包 | 约 6.3 MB，固定签名，支持覆盖升级 |
| 语言 | 简体中文 |
| 许可 | MIT |

## 下载与安装

从 [Releases](https://github.com/3511440694huang-oss/ink-muse/releases) 下载 `ink-muse-*.apk`，直接安装
或覆盖安装旧版本（包名与签名保持不变）。首次启动即可使用全部本地功能；如需 AI 能力，见「模型供应商」一节。

## 功能

### 笔记

- 新建、编辑、搜索、分类、标签、收藏、置顶、归档与回收站（保留 30 天）。
- 写作过程中提供 AI 实时建议：停止输入约 1 秒后出现一条建议，可采纳或忽略，不抢占输入焦点。
- 一键润色、续写、总结要点、提取待办、生成标题；结果先预览，确认后再写入正文。
- 编辑页支持撤销 / 重做，以及按段落的安全改写（长文只优化当前段并标注字数，不做整篇覆盖）。
- **关联笔记（双链）**：正文中书写 `[[另一篇笔记的标题]]` 即可互相跳转，编辑器下方展示「关联」与「被 N 篇引用」。
- **多级标签**：以 `/` 分层（如 `项目/墨语`），最多 3 段、每段 8 字以内；首页支持一级 → 二级筛选，编辑器内可增删标签。
- **每日回顾**：首页每天从旧笔记中挑选 3 篇供重读，可「换一批」。
- **导出 Markdown**：单篇或全部（按分类分组、带 YAML front matter），经系统文件选择器写入，不申请存储权限。

### 待办

- 清单、子任务、优先级、截止时间；按「逾期 / 今天 / 未来 / 无日期」分组呈现。
- 自然语言快速添加：「明天下午 3 点开会」「下周一交报告」可直接解析出标题与时间。
- AI 拆解步骤、总结清单。
- **从笔记提取待办**：优先由 AI 提炼（散文、聊天式记录、相对日期均可识别），未配置模型或调用失败时自动回落本地规则；
  提取结果先进入预览浮层，逐条勾选、选择目标清单后再写入。
- 删除支持 8 秒内撤销，避免误触导致条目丢失。

### 桌面小组件

- **待办组件**：点击圆圈完成、`+` 快速添加、按清单过滤、今天 / 全部切换、翻页；行高 32dp、字号 12sp，
  2×2 尺寸由高度自动推算（2×2 显示 4 行，最高 8 行）。
- **笔记组件**：最近笔记列表，点开即进入编辑；提供 2×2 单卡与 4×2 / 4×4 列表形态。
- 选择器内置预览图；截止时间采用紧凑格式（今天 `15:00`、今年 `12/28`、跨年 `27/1/5`）。
- 跟随应用的深色 / 浅色设置；开机、应用升级、时区变化后自动刷新。

### 设置

- 主题（跟随系统 / 浅色 / 深色）、字号缩放、列表排序。
- 模型供应商管理：协议、Base URL、API Key、模型（可自动拉取列表并搜索点选）、温度、输出上限、自定义请求头、连接测试。
- 思考深度：自动 / 快速 / 标准 / 深度四档，按协议映射为 `reasoning_effort`、`thinking.budget_tokens`、
  `thinkingLevel` 等字段，不支持的模型自动省略。
- 数据备份导出、数据体检、关于页。

## 模型供应商

| 协议 | 端点 | 典型服务 |
|---|---|---|
| OpenAI 兼容 | `{base}/chat/completions` | OpenAI、DeepSeek、Moonshot、硅基流动、各类中转网关、Ollama |
| Anthropic | `{base}/messages` | Claude |
| Google Gemini | `{base}/models/{model}:generateContent` | Gemini |

Base URL 填写至 `/v1` 一级即可，应用自动拼接端点，编辑页会显示最终请求地址。
填写 Base URL 与 Key 后，点击「模型名」旁「获取」可拉取服务商模型列表并搜索点选；已保存的供应商进入编辑页会自动拉取一次
（Ollama 兼容层不提供列表时退回 `/api/tags`）。

API Key 经 Android Keystore 加密后保存在本机；设备密钥库不可用时会明确提示。
opencode.ai/zen 一类网关要求 `x-opencode-session` 路由头，应用自动补充进程内会话标识，无需手动配置。

> 应用不内置任何 API Key，也不会向用户配置的服务商之外的任何地址发送笔记内容。

## 设计规范

界面采用 Android Chrome（Chromium）移动端规范，可概括为以下约定：

| 维度 | 约定 |
|---|---|
| 字阶 | 22 / 16 / 14 / 12（16sp 正文，22 仅用于顶栏与浮层标题） |
| 列表 | 分组行卡：组外 16dp、组内 4dp 圆角，卡间 2dp 页面色缝隙，组内不画分隔线 |
| 分层 | 仅靠表面明度台阶，行卡不描边、不投影；容器卡 24dp |
| 强调色 | 亮色 `#0B57D0`，深色 `#A8C7FA`，全应用唯一强调色 |
| 表面 | 深色页面 `#1F1F1F` / 卡片 `#28282A`；亮色页面 `#FFFFFF` / 卡片 `#F2F2F2` |
| 控件 | 开关 52×32，按钮 40dp 视觉 + 48dp 热区，chip 与搜索框 48dp 全高圆角 |
| 触摸 | 可点元素热区不小于 48×48dp |
| 动效 | 按压 90ms、选中 180ms、顶栏收起 460ms、日夜主题渐变 220ms，均使用 `cubic-bezier(.2,0,0,1)` |

底部导航为悬浮胶囊，仅绘制图标，文字标签提供给 TalkBack 朗读。

## 技术架构

- **单 Activity + Jetpack Compose**：`MainActivity` 承载全部界面，深链进入笔记或待办详情。
- **自写栈式路由**：`MuseNavigator` 维护返回栈，根 tab 通过 `rememberSaveableStateHolder` 保留滚动位置与筛选。
- **单一真源**：所有数据经 `Repo` 单例（`StateFlow`）读写，列表采用 copy-on-write；磁盘写入 400ms 防抖并做原子替换。
- **AI 适配层**：`LlmClient` 统一三类协议与 SSE 流式解析，`Thinking` 负责思考参数映射，`NetworkPolicy` 负责地址与重定向校验，
  `SecretVault` 负责密钥加密；业务侧只调用 `AiAssist` 门面。
- **小组件**：`AppWidgetProvider` + `RemoteViews`，`WidgetDensity` 以纯函数计算行数与尺寸，`WidgetSync` 合并刷新请求。

## 构建

需要 JDK 17 及以上、Android SDK（compileSdk 36）。仓库自带 `build.sh`，固定工具链版本：

| 组件 | 版本 |
|---|---|
| JDK | 21 |
| Gradle | 8.11.1 |
| Android Gradle Plugin | 8.8.2 |
| Kotlin | 2.0.21 |
| Compose BOM | 2024.02.00 |

```bash
bash build.sh :app:assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

运行单元测试：

```bash
bash build.sh :app:testDebugUnitTest
```

当前 190 个单元测试，覆盖 URL 拼装、SSE 解析、JSON 提取、错误映射、明文 HTTP 白名单与重定向校验、
提示词预算、密钥脱敏、时间文案、自然语言日期解析、待办提取规则、标签分级、导出转义、双链解析、组件密度计算与每日回顾抽样。

## 项目结构

```
app/src/main/java/com/inkspire/muse/
├─ MainActivity.kt          单 Activity 壳与小组件深链
├─ MuseApp.kt               存储、密钥库、组件刷新初始化
├─ data/                    数据模型、Repo（StateFlow 单一真源）、JSON 持久化、设置与供应商
├─ llm/                     三类协议适配、SSE、错误映射、思考参数、提取规则、AiAssist 门面
├─ ui/                      AppRoot、栈式路由、notes / todos / ai / settings、主题与公共组件
└─ widget/                  AppWidgetProvider、RemoteViews 渲染、配置页、快速添加
app/src/main/res/
├─ layout/widget_*.xml      小组件布局
├─ xml/widget_*_info.xml    小组件声明
└─ drawable/, mipmap-*/     图标与组件底图
docs/                       版本契约、接口说明与设计提案
tools/                      图标渲染与静态检查脚本
```

## 隐私与安全

- 笔记、待办、分类保存在 `filesDir` 下的 JSON 文件；主题、字号、默认供应商等设置保存在 `SharedPreferences`。
  应用不收集统计信息，不与任何服务器同步。
- API Key 以 AES/GCM 加密后存入 `SharedPreferences`，主密钥位于 Android Keystore；导出备份时剔除密钥。
- 允许明文 HTTP，但仅限本机与局域网地址（`127.0.0.1`、`10.x`、`172.16–31.x`、`192.168.x`、`*.local`），
  用于连接自建 Ollama；公网地址强制要求 HTTPS，并在保存时拦截。
- HTTP 重定向逐跳校验，公网明文跳转直接中止；日志与错误信息中对密钥做脱敏处理。
- `allowBackup=false`，不参与系统云备份。

## 兼容性与已知限制

- 备份「导入」尚未提供，当前仅支持导出与数据体检。
- 分类为单层结构，标签为多级结构；两者互不替代。
- 思考深度仅对白名单内的模型族生效，其余模型会自动省略相关参数。
- 回收站保留 30 天，逾期条目在下次启动时清理。
- 最低支持 Android 6.0；部分小组件特性（如系统圆角）在 Android 12 及以上生效。

## 版本

当前版本 **1.7.0**（versionCode 8），完整变更记录见 [CHANGELOG.md](CHANGELOG.md)。

## 许可

本项目采用 MIT 许可证，详见 [LICENSE](LICENSE)。

Copyright (c) 2026 3511440694huang-oss
