# 工具箱与 NetHunter 功能

> 负责：`tools/` 中的工具箱部分、`ui/nh/`、`component/nethunter/`、`tools/ChrootManager.kt` 等。

## 一、工具箱（侧滑面板）

### 数据源

| 文件 | 作用 |
|---|---|
| `tools/ToolEntry.kt` | 一条工具记录（id/系统/分类/收藏/名称/中英描述/命令/图标/用法） |
| `tools/ToolRepository.kt` | 从 `assets/tools.json` 读取 272 条 NHLauncher 种子；内存分类索引 + SharedPreferences 收藏/最近 |
| `tools/ToolI18n.kt` | 面板自身的中英文文案切换（不改动 App 本体语言） |
| `tools/ToolBadge.kt` | 给每个工具生成确定性的「分类色 + 首字母」徽章 |
| `tools/ToolExecutor.kt` | 点击工具的执行链路：优先就地写入当前会话（`\u0015`+命令+`\r`），否则走 `Bridge` Intent 新建会话 |
| `tools/ToolPanelController.kt` (601 行) | 侧栏视图控制器：分类 chip、工具列表、搜索、收藏、图形化入口、外观/主题/AI 入口 |
| `tools/ChipScrollView.kt` | 可横滑且不被 DrawerLayout 抢手势的容器 |
| `tools/PanelAppearance.kt` / `PanelAppearanceDialog.kt` | 侧栏外观（透明度/图标大小/条目高度/字号）+ 页面透明度/模糊/悬浮球开关 |
| `tools/JellyTouch.kt` | 通用按压 Q 弹反馈（按压缩小压扁、抬起 Overshoot 回弹） |
| `tools/LiquidRippleDrawable.kt` | 按压点水波纹（双圈）+ 液体亮带流动 |
| `tools/JellySegmentedBar.kt` | 果冻分段选择条（滑块拉伸回弹） |

### 图形化表单

| 文件 | 作用 |
|---|---|
| `tools/GraphicTools.kt` | 图形化功能定义（WPS/蓝牙/NetScanner 等）：字段 + 命令模板 |
| `tools/GraphicToolDialog.kt` | 表单对话框：动态生成输入框，回调 onRun |

### 执行链路

```
点工具 → ToolPanelController.Callbacks.onToolInvoked(tool)
        → NeoTermActivity → ToolExecutor.run(context, session, tool)
             ├─ 有活动会话且运行中：session.write("\u0015" + cmd + "\r")
             └─ 否则：Bridge.createExecuteIntent(NEW_SESSION, kali可执行文件, cmd)
```

## 二、NetHunter 功能中心（`ui/nh/`）

| 页面 | 作用 |
|---|---|
| `NhCenterActivity` | 入口页，按类别分组：Chroot / 服务与命令 / 无线 / 扫描 / USB / 系统 |
| `NhChrootActivity` | chroot 状态、挂载/卸载、备份/恢复（含 `EXTRA_TAB` 直达备份页） |
| `NhServicesActivity` | Kali 服务列表：状态、胶囊开关、长按编辑/删除、右上角新增 |
| `NhCommandsActivity` | 自定义命令：选择在 chroot 还是 Android 执行，可设「挂载后自动运行」 |
| `NhToolActivity` | 通用「表单驱动」图形化工具页（按 `TOOL_*` 参数选择 WPS/EvilTwin/Nmap/SearchSploit 等） |

### 支持的后端对象

| 文件 | 作用 |
|---|---|
| `tools/ChrootManager.kt` | chroot 挂载策略（自动/询问/不挂载）、健康检查（proc/sys/dev/dev/pts/system）、挂载/卸载、su 封装 |
| `tools/NhScripts.kt` | 解压并执行 NetHunter 官方脚本（bootkali_init / killkali / chrootmgr） |
| `tools/NhStore.kt` | Kali 服务与自定义命令的 JSON 存储（字段对齐官方 SQLite 表） |
| `tools/NhModels.kt` | `KaliService` 等数据模型 |
| `tools/KaliServices.kt` | 服务启停（init.d 命令封装） |
| `tools/KaliSession.kt` | 让终端接管 Kali 会话（与官方 Launcher 同路径） |
| `tools/ChrootFs.kt` | chroot 文件系统访问（不依赖 libsu，直接 `su -c`） |
| `tools/Entry.kt` | chroot 文件/目录条目数据类 |
| `tools/KaliHistory.kt` | 读取 chroot 内 `.zsh_history` / `.bash_history` 供补全 |
| `tools/RrecvManager.kt` | 反弹 Shell 接收端（rrecv）部署与启动（assets/rrecv） |
| `tools/SessionDiagnostics.kt` | 会话退出诊断（退出码 + chroot 状态） |
| `tools/NhStore` / `KaliServices` 等 | 见上 |

### 相关资源

- `assets/tools.json`：272 条工具种子
- `assets/nhscripts/`：官方脚本
- `assets/bin_aarch64/`、`assets/bin_armv7l/`：各架构二进制
- `assets/rrecv/`：`rrecv` 可执行文件 + `receiver.rs` 源码

## 三、chroot 会话（工具链）

- `ChrootManager.isMounted()`：检查关键挂载点，其中 `/dev/pts` 必须是宿主 bind（否则 su 不认终端）
- `ChrootManager.mount()`：优先调 NetHunter 官方 `bootkali_init`；失败时自行补挂载
- `ensureSdcard()`：按官方 `f_mount_sdcard` 顺序 bind 存储目录
- `hasRoot()`：`su -c id` 探测（**不缓存失败**，下次可重新申请）
- `ChrootFs`：读写 chroot 文件，全部经 `su -c`，不初始化 libsu

## 四、编辑器与文件浏览器（`ui/editor/`）

| 页面 | 作用 |
|---|---|
| `ChrootBrowserActivity` | 基于 root shell 的 chroot 文件浏览器（SAF 看不到 `/data/local/nhsystem`） |
| `EditorActivity` | 多语言代码编辑器：自动识别语言、行号、状态栏、运行按钮（chmod +x 后进终端执行） |

相关：`tools/CodeLanguage.kt`（后缀 → 语言）、`tools/SyntaxHighlighter.kt`（正则分层高亮）。
