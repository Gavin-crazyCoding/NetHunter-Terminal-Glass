# NetHunter Terminal Glass — 开发者文档（汇总）

> 本文档是二次开发与 Fork 的**唯一入口**：先看这里，再按需跳转到分册。

## 一句话介绍

基于 NetHunter 官方终端 `com.offsec.nhterm` 的增强版安卓终端：
**Kali chroot 终端 + 272 工具工具箱 + Dolphy 硬件能力 + AI Agent + SSH/SFTP 双栏**，
界面是自绘的「液态玻璃」风格，可一键切回经典 NetHunter 风格。

## 文档地图

| 文档 | 内容 |
|---|---|
| [`01-架构总览.md`](01-架构总览.md) | 仓库地图、包结构、启动流程、线程模型、关键不变量 |
| [`02-终端核心.md`](02-终端核心.md) | 终端仿真、视图、会话界面、标签页、配色、背景 |
| [`03-工具箱与NetHunter.md`](03-工具箱与NetHunter.md) | 工具种子/面板/执行链路、NetHunter 功能中心、chroot 管理 |
| [`04-Dolphy硬件能力.md`](04-Dolphy硬件能力.md) | NFC/IR/蓝牙/HID/网络扫描/二维码/词表 |
| [`05-AI与Agent.md`](05-AI与Agent.md) | AI 配置、Agent 工具循环、悬浮面板、会话存储 |
| [`06-SSH与SFTP.md`](06-SSH与SFTP.md) | SSH 终端会话、密钥管理、主机密钥校验、双栏 SFTP |
| [`07-界面与玻璃样式.md`](07-界面与玻璃样式.md) | 主题、自绘高斯模糊、玻璃材质、动画与反馈 |
| [`08-设置与存储.md`](08-设置与存储.md) | 设置页、偏好键、存储路径、语言、更新 |
| [`09-构建与发布.md`](09-构建与发布.md) | 构建脚本、签名、版本、GitHub 发布 |
| [`10-文件索引.md`](10-文件索引.md) | 每个源文件一行说明（约 300 个） |
| [`11-插件系统.md`](11-插件系统.md) | 第三方插件开发：清单格式、dex/shell 两种 action、加载链路 |
| [`12-MCP服务.md`](12-MCP服务.md) | 标准 MCP 协议暴露全部工具，多端协作：协议、鉴权、示例 |

## 功能总览

### 1. 终端

- 真实 Kali chroot 会话（自动挂载 `/proc /sys /dev /system /sdcard`），`root@kali`
- 多标签（`chrome-tabs` TabSwitcher）、配色方案、字体、命令补全、历史补全
- 扩展键行（Esc/Ctrl/Tab/方向键…），横屏合并
- 长按选择菜单：复制/粘贴/询问 AI/更多
- 终端背景：纯色 / 图片 / 视频（`TerminalBackgroundView`），终端黑底可调透明度
- 浮动终端窗口（`TerminalDialog`）
- 其它会话：Android Shell、Root Shell、Emergency Shell、Xorg 会话

### 1.5 插件系统

- 第三方开发者可用 `plugin.json` + DEX jar 扩展 App 与 AI Agent 能力喵
- 插件工具自动进入 Agent 工具表，模型可直接调用喵
- 支持 dex（反射调用 execute）与 shell（命令模板）两种 action 喵
- AI 设置 → 插件管理：重载、查看、开关插件喵

### 2. 工具箱（侧滑面板）

- 272 个工具、14 个分类，来自 `assets/tools.json`（NHLauncher 种子）
- 搜索（名称/命令/描述）、收藏、最近使用
- 图形化表单：WPS、EvilTwin、Nmap、SearchSploit 等
- 点工具直接写入当前 Kali 会话（`\u0015` + 命令 + `\r`），无活动会话则走 Intent 新建
- 面板外观可调：透明度/图标大小/条目高度/字号

### 3. NetHunter 功能中心（`ui/nh/`）

- Chroot 管理（挂载/卸载/备份/恢复）
- Kali 服务（启停/新增/编辑/删除）
- 自定义命令（chroot 或 Android 执行，可设挂载后自动运行）
- 图形化工具页（表单驱动）

### 4. Dolphy 硬件能力（`dolphy/` + `dolphy_core/`）

- NFC：读/写/卡数据库（90 张）/标签分析/模拟
- 红外：遥控、码库、干扰
- 蓝牙：BLE 扫描、Spam（Fast Pair/Continuity/Swift Pair/Easy Setup/Vivo）、干扰、音频
- HID：键盘（root / USB Host）
- 网络：诊断、LAN 扫描、摄像头扫描、TV 投屏、NRF24、WiFi 打印、路由器凭证、密码强度测试
- 工具：二维码、词表生成、BadUSB、滑板车、系统信息

### 5. AI

- 服务商预设（默认 WhiteGavin `https://pro.cowmc.net/v1`），密钥用户自填
- Agent 多轮工具调用循环（真实查、真实做）
- 工具注册表覆盖 chroot/服务/工具库/会话/文件/页面跳转/硬件
- 全局悬浮球 + 底部聊天面板（不属于任何 Activity）
- 会话按条存储、自动生成标题

### 6. SSH / SFTP

- SSH 终端会话（JSch），多密钥尝试、断线自动重连（1.5s×N，4 次）
- 主机密钥校验：首次显示 SHA256 指纹确认，指纹变化默认拒绝
- SSH 密钥管理：生成/导入/公钥/指纹/删除
- 密码与私钥用 Android Keystore AES-GCM 封存
- 双栏 SFTP：双窗口、同步、多选、书签、过滤、路径跳转、归档
- 传输进度 + 取消 + 同名替换/跳过；符号链接不跟随

### 7. 界面

- 液态玻璃 / 经典 NetHunter 两种主题（`ThemeManager`）
- 全机型自绘高斯模糊（`FloatingBlur` + `StackBlur.gaussian`）
- 页面背景透明度 / 模糊强度可调（`PanelAppearance`）
- 透明悬浮页面（manifest `windowIsTranslucent` + 主题先于 `super.onCreate`）
- 果冻按压（`JellyTouch`）、水波纹 + 液体亮带（`LiquidRippleDrawable`）、果冻分段条
- 中文按词断行（`TextWrapping`）

### 8. 设置与系统

- 通用/界面/外观与背景/个性化/AI/SSH/关于
- 自动更新：官网 JSON + GitHub Releases
- 崩溃处理、诊断日志、语言切换（中/英）

## 快速上手（Fork 后）

1. 读 [`01-架构总览.md`](01-架构总览.md) 的「关键不变量」
2. 构建：`su -c 'sh build_nhterm.sh'`（见 [`09-构建与发布.md`](09-构建与发布.md)）
3. 改功能前先查 [`10-文件索引.md`](10-文件索引.md) 找文件
4. 改界面必读 [`07-界面与玻璃样式.md`](07-界面与玻璃样式.md) 的主题时机/透明页面规则
5. 改 SSH 必读 [`06-SSH与SFTP.md`](06-SSH与SFTP.md) 的线程规则

## 2026.7.10 更新

- AI 系统提示词可自定义：AI 设置 →「系统提示词」，可编辑/恢复默认；默认文本在
  `assets/ai_system_prompt_default.txt`，自定义存 `nhterm_ai` 的 `system_prompt_custom`
- AI Agent 工具 58 → 73：通用设置读写（`settings_get/schema/set/reset`，覆盖 38 项设置）、
  `ai_config_set` / `ai_api_key_set`、自定义服务与命令增删改查、工具收藏、rrecv 控制
- AI 回复代码块特殊框 + 一键复制（`ai/AiCodeBlock.kt`）
- 修复高斯模糊背景被 `decorView.setBackgroundColor` 覆盖的问题

## 本次复盘顺手做的优化（2026.7.9 → 文档轮）

| 优化 | 说明 |
|---|---|
| 编码修复 | `NfcTagAnalyzer.kt` 的 Windows-1251 俄文串转 UTF-8（否则编译报错） |
| API 兼容 | `java.util.Base64`（API 26+）→ `android.util.Base64`：`MyCamEngine`、`SshKeyManager` |
| API 兼容 | `java.time.LocalDate`（API 26+）→ `Calendar`：`Dolphy.kt` |
| 资源清理 | 删除无引用的 `assets/dolphin`、`flipperzero-firmware-dev`、`flipper_icons`（约 7MB） |
| 中文文案 | `values-zh-rCN` 补齐 419 条（此前回退英文） |
| 文档 | 新增 `docs/` 10 篇 + 本汇总 |

> 更早的优化（v2026.7.9）：SSH 输入三线程修复、主机密钥校验、密钥管理、
> 断线重连、Keystore 封存、SFTP 进度/取消/冲突、符号链接安全、中文按词断行。

## 已知待办 / 后续可优化

- 无单元测试（`junit` 依赖在但无用例）
- 439 → 20 条未翻译（剩余均为专有名词/示例，可不译）
- 若继续用 `java.time`，需启用 core library desugaring
- `res/drawable/bg_window_glass.xml` 已不再引用，可删
- 一些占位页（`dolphy/chat`、`dolphy/ai`、部分 `dolphy/tools`）仍是空壳
- `SshKeyManager` 的 ed25519 生成依赖 BouncyCastle（当前 APK 未打包，已给出明确报错）
- `ChrootManager.hasRoot()` 每次都会执行 `su -c id`（有意不缓存失败）
