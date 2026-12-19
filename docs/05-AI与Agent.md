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
- 三种用法：
  1. `sendMessage(...)`：纯聊天（「询问 AI」解释终端输出）
  2. `chat(...)`：带工具调用的 Agent 用（非流式，返回 `tool_calls`；标题生成/测试连通性在用）
  3. `chatStream(...)`：**流式 Agent**（`stream: true`），逐字回调 `onDelta`，工具调用增量按 index 拼接
- `ChatStreamCallback`：`onDelta` / `onReasoning` / `onSuccess` / `onError` / `onCancelled`
- `ChatHandle.cancel()` 可中途断开连接（`disconnect()`）实现「停止生成」
- `ChatResult.streamed` 标记本轮内容是否已通过 `onDelta` 吐过，避免 UI 重复追加
- 流式健壮性：
  - 请求带 `Accept: text/event-stream`、`Connection: close`，避免复用已被服务端关闭的 keep-alive 连接（`unexpected end of stream`）
  - 兼容层无视 `stream=true`、直接回整包 `application/json` 时走 `parseMessage` 兜底
  - 流中途断掉但已收到内容/工具调用时按「部分结果」收尾，不把已显示的回答打成报错
- 线程池用 `newCachedThreadPool`，慢流不会堵死标题生成等其它请求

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

`AiAgent.Listener` 回调：`onText` / `onReasoning` / `onRound` / `onToolStart` / `onToolEnd` / `onDone` / `onError` / `onNeedConfirm`。
`history` 是 JSONArray，`onHistoryChanged` 让 Overlay 自动持久化。

**线程模型（重要，2026.7.11 修复 ANR）**：
- `AIClient` 的网络请求在自己的线程池；`AiAgent` 另有一个单线程 `worker` 跑**工具执行**
- `runRound()` 在收到模型结果（主线程回调）后，把 `handleRoundSuccess` 整段丢到 `worker`
  —— 因为 `shell_exec` / `chroot_*` / 扫描类工具是**阻塞**的 `su` 子进程，
  以前在主线程同步跑，主线程卡在 `BufferedReader.readLine()` 上，超过 8 秒直接 ANR 被杀
- 所有 UI 回调经 `mainListener()` 包装统一 `Handler(Looper.getMainLooper()).post` 切回主线程
- `cancel()`：置 `cancelled` + 断网络句柄 + 调用 `NhScripts.cancelActive()` 强杀阻塞中的 `su` 子进程
- `NhScripts.activeProc` 记录当前子进程，`suWithCode` 的 finally 里复位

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

### 流式与过程可视化（2026.7.11）

- 正文：`onText` 每来一块就 `sb.append` 并刷新同一个气泡的 TextView，**逐字实时可见**；
  出现 ``` 后整体重建为代码块布局
- `onReasoning`：只累计、不把整段英文思维链倒进气泡；状态行显示「… 思考中」
- 步骤卡 `AiStepsCard`：每轮 / 每个工具一行，直接画在对话流里，而不是只在顶部状态行闪一下
  - 轮次：`■ 第 N 轮`
  - 工具：`▌ 工具名  参数摘要  运行中…` → 完成后原地改成 `■ 工具名  完成/失败`
  - 收尾：`■ 回答完成` / `■ 已停止` / `■ 出错：…`
- 发送按钮在生成中切换为「停止」，取消后由 `onDone` 统一收尾（避免 busy 状态竞态）
- 面板收起再打开：
  - 请求进行中走 `reopenWhileBusy()` —— **只重建界面，绝不走 `loadSession()`**
    （它会 `stopBusy()` + `generation++`，把正在流式的回调全掐断，表现为「收起再打开就没了」）
  - 用 `busyText` / `liveTools` 还原步骤卡与正文气泡，接着继续流式
  - `generation++` 仅用于真正的会话切换；切换时先 `agent.cancel()` 防止孤儿流

### 输入草稿

- 输入框 `TextWatcher` 实时存 `nhterm_ai` 的 `chat_draft` 键，收起/重开/被杀进程都能恢复
- `restoringDraft` 标志避免程序回填触发 watcher
- 成功发送后才清空草稿；`closePanel()` 也会存一次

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

## 十一、插件系统（`plugin/PluginManager.kt` + `PluginApi.kt`）

让第三方开发者**不改源码**就能给 App 与 Agent 增加能力喵。

### 加载流程

```
App.onCreate → PluginManager.scan()
  扫描 files/plugins/<id>/plugin.json
  → 校验字段 → 建 DexClassLoader → 反射入口类
  → onLoad(appContext) → 工具并入 AgentToolRegistry
  → 模型可调用喵
```

AI 设置 →「插件管理」卡片可**重载插件**、查看插件列表、开关启用状态喵。

### 接入点

- `AgentToolRegistry.allWithPlugins()`：内置工具 + 插件工具一起进 `tools` 数组喵
- `AgentToolRegistry.find(name)`：先查内置，再查插件喵
- `AgentToolExecutor.dispatch()`：内置工具匹配不到时交给 `PluginManager.execute()` 喵
- `Group.PLUGIN`：系统提示词里的「插件」分组喵
- 系统提示词工具数量动态含插件工具喵

### action 类型

- `dex`：调入口类 `execute(action, argsJson)`，返回 JSON 字符串喵
- `shell`：直接执行 shell 命令，`{参数名}` 用模型参数替换喵

### 稳定性

- 插件崩溃被 catch 住返回 `{"error":...}`，不带崩主 App 喵
- 禁用/卸载调 `onUnload()` 并释放 classloader 喵
- 只从 App 私有目录加载 jar 喵
- 已实测 dex 插件 `test_hello` 被 Agent 成功调用喵

> 完整开发指南见 [`11-插件系统.md`](11-插件系统.md) 喵。

## 十二、已知注意点

- `AiAgent` 工具执行必须在 `worker` 线程，绝不能在主线程同步跑 `su`/扫描（会 ANR）
- `onSuccess` 里的工具执行整段在后台线程；UI 回调通过 `mainListener` 切主线程
- 会话切换时 `history` 整体替换，注意与 `onHistoryChanged` 的持久化顺序
- 工具结果长度要压缩，否则上下文很快爆掉
