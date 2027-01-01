# 更新日志（CHANGELOG）

> 记录本 Fork 相对上游 NetHunter Terminal 的增强喵。

## v2026.7.20

### 修复：适配 Kali 默认 ZSH

- 终端启动 wrapper 不再强制 `/bin/bash`，改为优先用 Kali 默认 ZSH（`su -l root` 自动 cd /root），zsh 不存在时才退回 bash 喵
- `KaliSetupManager` 的 `cd ~` 与 Claude Code 环境变量同时写入 `~/.zshrc` 与 `~/.bashrc`，ZSH 下也生效喵
- 修复初始化报 `/bin/bash: /data/local/tmp/.nhterm_setup_cmd.sh: No such file or directory`：临时脚本改写进 chroot 自己的 `/tmp` 喵
- 每个步骤改为按退出码判断成功/失败，失败不再误显示 ✓ 喵

## v2026.7.19

### 新增：Kali 新手初始化中心

- 图形界面一键完成新手初始化：换 APT 源（中科大/清华/阿里云/官方）、默认工作目录 cd ~、基础工具、Node.js+npm（淘宝源）、Claude Code 国内环境变量（ANTHROPIC_BASE_URL/AUTH_TOKEN/MODEL）
- 每个 Agent 独立勾选，默认不勾：Claude Code / Codex CLI / Gemini CLI / OpenCode / Claude Code Router，可只装需要的那个
- 按钮改为「执行选中的项目」，只跑勾选项；日志实时输出；所有 Agent 安装命令可点击复制
- Kali 终端启动脚本强制 cd /root，默认工作目录不再停在 /
- 新增入口：NetHunter 中心 → ✨ Kali 新手初始化

## v2026.7.18

### 修复：Kali chroot 备份失败

- `chrootmgr` 不再 `unset MNT` 抹掉 `bootkali_env` 算好的路径，读不到官方 prefs 时兜底到 `$NHSYSTEM_PATH/kali-arm64` 喵
- 修复 `cat: .../com.offsec.nhterm.xml: No such file or directory` 与 `The $MNT variable is not defined` 导致备份失败的问题喵
- 同时兼容本 App 的 `com.offsec.nhterm_preferences.xml` 喵
- 脚本内部 `chrootmgr`/`killkali` 自调用改为绝对路径喵
- `NhScripts.ensure()` 升级后自动刷新内容变化的脚本，旧安装包无需清数据喵

## v2026.7.17

- 内置 AI Agent 默认系统提示词更新；`PROMPT_VERSION` 升至 3 自动清理旧会话

## v2026.7.16

- 面板内「历史对话」列表、输入法/导航栏高度适配、`AiAgent.reset()` 会话缓存修复、更新镜像地址

## v2026.7.15

### 优化：MCP 错误处理符合规范

- 工具执行失败时按 MCP 规范标记 `isError: true`，正常返回 `isError: false`喵
- 实测：未知工具 / 缺参数正确标记错误；正常工具不受影响喵

## v2026.7.15 初始发布

### 新增：MCP 服务（多端协作）

- 内嵌标准 MCP（Model Context Protocol）服务，把全部 76 个工具暴露给外部应用 / 其它设备喵
- 纯 `ServerSocket` 手写 HTTP + JSON-RPC 2.0，零第三方依赖（Android 无 com.sun.net.httpserver）喵
- 支持 `initialize` / `ping` / `tools/list` / `tools/call` / `notifications/*` 喵
- Bearer Token 鉴权，默认只监听 127.0.0.1:8765，可开启局域网访问喵
- 前台服务保活；App 启动按配置自动拉起喵
- 新增 3 个 MCP 工具（mcp_status / mcp_control / mcp_config），内置 Agent 自己也能管理 MCP 喵
- 实测：initialize 握手、tools/list 返回 76 工具、tools/call device_status 执行成功、未授权 401 喵
- 文档：`docs/12-MCP服务.md`；kali-chroot-exec skill 升级 2.0 匹配 MCP 状态喵

## v2026.7.14

### 修复：shell_exec 输出噪声

- `AgentToolExecutor` 里所有 `sh -lc`（login shell）改为 `sh -c` + 显式 `export PATH` 喵
- 根因：`sh -lc` 会 source Kali 的 `/etc/profile`，其中的脚本在 PATH 就绪前调用 `id`、用 `[` 比较非法数字，导致每条命令都冒出 `id: not found` 和 `[: Illegal number:` 两行噪声喵
- 影响范围：`shell_exec`、`command_run`、`ps_list`、`net_connections`、`fs_chmod` 等所有 chroot 命令执行喵
- 端到端实测：Agent 跑 `echo hello` 输出干净，只剩 `hello` 喵

## v2026.7.13

### 新增：插件系统

- 第三方开发者可通过 `plugin.json` + DEX jar 扩展 App 与 AI Agent 能力喵
- 支持 `dex`（反射调用入口类 `execute(action, argsJson)`）与 `shell`（命令模板）两种 action 喵
- 插件工具自动进入 Agent 工具表（分组「插件」），模型可直接调用喵
- AI 设置 →「插件管理」：重载插件、查看列表、开关启用状态喵
- 稳定性：插件崩溃被隔离返回 `{"error":...}`，禁用时回调 `onUnload()` 并释放 classloader 喵
- 端到端实测：测试插件 `test_hello` 被模型成功调用并返回结果喵
- 文档：`docs/11-插件系统.md`（完整开发指南）喵

## v2026.7.12

### AI 面板流体玻璃化

- AI 面板改用与侧边栏同一套 `GlassBackdrop` 材质（抓背景 → 高斯模糊 → 边缘折射/色散 → 冷色 tint → 顶部厚高光 + 底部内阴影 + 双线边缘 + 左上反光点）喵
- 标题栏按钮、输入框、操作 chip 换成侧边栏的极薄玻璃样式喵
- 气泡与步骤卡在玻璃模式下改为半透明喵
- 悬浮球换成与工具箱按钮同款 56dp 果冻玻璃圆角方块喵
- 面板打开时自动隐藏悬浮球，收起后恢复并保留原位置喵

## v2026.7.11

### AI Agent 流式输出与过程可视化

- `AIClient.chatStream()`：SSE 流式输出，逐字回调 `onDelta`，工具调用增量按 index 拼接喵
- 文本增量实时渲染到 UI，不再等整段生成完喵
- `AiStepsCard`：每轮 / 每个工具一行，显示「运行中 → 完成/失败」喵
- 输入草稿实时存 SharedPreferences，收起/重开/被杀进程都能恢复喵
- 面板收起再打开走 `reopenWhileBusy()`，不再掐断正在进行的流式请求喵
- 发送按钮生成中变「停止」，点击即中断请求喵

### 稳定性：修复 ANR 崩溃

- 工具执行（`shell_exec` / `chroot_*` / 扫描）移到后台 worker 线程，主线程不再卡死喵
- UI 回调统一通过 `mainListener()` 切回主线程喵
- `cancel()` 置位 + 断网络句柄 + `NhScripts.cancelActive()` 强杀阻塞中的 `su` 子进程喵
- 流式容错：`Connection: close` 避免 keep-alive 复用导致的 `unexpected end of stream`；已收到内容时按部分结果收尾喵

## v2026.7.10

- 完整开发者文档（`docs/`）喵
- AI 系统提示词可自定义（默认原文为内置资产）喵
- Agent 工具补到 73 个，全部有执行分支喵
- 代码块渲染 + 一键复制按钮喵

## v2026.7.9

- 合并 ZeroTermux-Next 的安全与 UX 逻辑喵
- 修复 SSH 输入问题喵
