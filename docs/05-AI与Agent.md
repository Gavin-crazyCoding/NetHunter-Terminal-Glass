# AI 与 Agent

> 负责：`ai/`、`utils/AIClient.java`。

## 一、配置（`AiConfig.kt`）

- 默认服务商：**WhiteGavin**（`https://pro.cowmc.net/v1`），默认模型 `auto`
- 密钥不内置，必须用户自己填；首次使用有注册引导（`SIGNUP_URL`）
- 模型预设：`auto`（智能路由）、`auto:fast`、`auto:smart`、`fusion`
- 其他预设见 `AiConfig.Preset`（OpenAI/DeepSeek 等）
- 存储键：`api_key`、`base_url`、`model`、`onboarded`、`agent_enabled`、`bubble_enabled`、`confirm_dangerous`

## 二、AI 客户端（`utils/AIClient.java`）

- 兼容 OpenAI 的聊天客户端（纯 HTTP，无第三方 SDK）
- 两种用法：
  1. `sendMessage(...)`：纯聊天（「询问 AI」解释终端输出）
  2. `chat(...)`：带工具调用的 Agent 用（模型返回 `tool_calls`）

## 三、Agent（`ai/AiAgent.kt` + `AgentToolExecutor.kt` + `AgentToolRegistry.kt`）

> 工具总数 **73**（注册表 `AgentToolRegistry.ALL`，执行器 `AgentToolExecutor.dispatch` 一一对应）。
>
> 新增工具：
> - 通用设置：`settings_get` / `settings_schema` / `settings_set` / `settings_reset`
>   —— 由 `ai/AppSettings.kt` 统一读写 38 项设置（终端、界面、外观、背景、容器、AI、工具箱）。
> - AI 配置：`ai_config_set` / `ai_api_key_set`（密钥只写不回显）。
> - 自定义服务：`service_custom_list` / `service_custom_edit` / `service_custom_delete`。
> - 自定义命令：`command_list` / `command_run` / `command_edit` / `command_delete`。
> - 工具收藏与反向 Shell：`toolkit_favourite` / `rrecv_control`。
>
> 工具数量动态取自 `ALL.size`，系统提示词里的清单随注册表更新。

### 循环

```
用户提问 → 模型（带工具表） → 模型要求调用某工具 → 真实执行 → 结果喂回模型 → …（最多 N 轮）→ 最终回答
```

`AiAgent.Listener` 回调：`onText` / `onToolStart` / `onToolEnd` / `onDone` / `onError` / `onNeedConfirm`。
`history` 是 JSONArray，`onHistoryChanged` 让 Overlay 自动持久化。

### 工具

- `AgentToolRegistry`：把整个 App 的能力声明成标准 OpenAI function calling 工具
- `AgentToolExecutor`（816 行）：把 `{name, arguments}` 落到各模块，结果压成短文本返回模型
- 原则：**永不抛异常**，失败返回 `{"error": "..."}`；危险操作走 `onNeedConfirm`
- `AgentNav.kt`：页面导航表（key → 类名 + 中文名），让模型能「打开某页面」
- `AgentNotifications.kt`：通知辅助
- `AgentSpeech.kt`：TTS 朗读

### 危险操作确认

`AiConfig.confirm_dangerous` 开关控制；`onNeedConfirm(question, onYes, onNo)` 由 UI 弹框。

## 四、会话存储（`AiSessionStore.kt`）

- 性能重点：**不再**把所有会话历史塞进一个 SharedPreferences 大字符串
- 按会话分文件/分条存储，切换会话不整体解析
- `AiTitleGenerator.kt`：首轮问答后让模型生成短标题

## 五、悬浮面板（`AiAssistantOverlay.kt` + `AiOverlayHost.kt`）

- 悬浮球贴在屏幕边缘，点开变底部聊天面板
- 挂在 WindowManager 上（不属于任何 Activity），可在任意页面唤起
- `AiOverlayHost`：进程级单例，持有 Overlay，切页面不消失
- 悬浮球可拖动，松手吸附到边缘；可在设置中隐藏（`PanelAppearance.showFab`）

## 六、设置页（`AiSettingsActivity.kt`）

- 选服务商、填 API 密钥（带注册引导）、选模型、测连通性
- Agent 开关、危险操作确认开关
- 入口：设置 → AI 设置；工具箱也有入口

## 七、系统提示词（可自定义）喵

- 默认提示词：`assets/ai_system_prompt_default.txt`（完整原文，构建时打包进 APK）
- 读取顺序：`AiConfig.systemPrompt(context)` → 自定义非空用自定义，否则用默认
  - 自定义存 `nhterm_ai` 的 `system_prompt_custom` 键
  - 默认资产读不到时回退 `AgentToolRegistry.systemPrompt()` 的内置版本
- 设置入口：AI 设置页 →「系统提示词」卡片
  - 状态行显示「自定义 / 默认」
  - 「编辑系统提示词」弹出全屏文本编辑对话框，预填当前生效文本
  - 「恢复默认」清除自定义（保存空白或与默认完全相同也会自动恢复默认）
- `AiAgent` 每次 `loadHistory` / `send` / 覆盖首条时都重新取当前提示词，
  旧会话也会自动切到最新提示词

## 八、入口注入（`AiEntry.kt`）

「所有地方都要有 AI 接口」：Activity 在 `onCreate` 末尾调 `AiEntry.attach` 即右下角浮出 AI 按钮。
> 注意：当前版本已改为**悬浮球常驻**（`AiOverlayHost`），固定每页按钮已移除，避免遮挡。

## 九、样式（`AiDesign.kt`）

设计 token：8px 栅格、中性灰阶层次、单一主色小面积；保留流体玻璃 + 果冻效果。

## 十、代码块渲染（`ai/AiCodeBlock.kt`）

AI 回复里的 ``` 代码围栏会被拆成独立片段：
- 深色底 + 细边框 + 圆角的代码框（等宽字体、横向滚动不折行）
- 顶栏显示语言标签 + **一键复制**按钮（点击写入剪贴板）
- 普通文字仍走气泡样式；流式输出时一旦出现 ``` 就整体重建为代码块布局

## 十一、已知注意点

- `AiAgent` 工具执行在主线程之外（网络/IO），UI 回调必须切主线程
- 会话切换时 `history` 整体替换，注意与 `onHistoryChanged` 的持久化顺序
- 工具结果长度要压缩，否则上下文很快爆掉
