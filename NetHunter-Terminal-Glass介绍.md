# 把 272 个安全工具塞进一部手机：NetHunter Terminal Glass 介绍

> 一个基于 NeoTerm 的安卓终端，长着"液态玻璃"的脸，干的却是 Kali NetHunter 的活。

如果你用过 Kali NetHunter，一定熟悉这种割裂感：终端是一个 App，工具管理是另一个 App，NFC、红外、蓝牙、HID 攻击又散落在别处。想跑一条 nmap，先得回忆参数；想挂载 chroot，先得翻三层面板。

**NetHunter Terminal Glass**（下称 Glass 终端）想解决的就是这件事——以 NetHunter 官方终端 `com.offsec.nhterm` 为底座，把 NHLauncher 的工具库、NetHunter 的图形化能力、Dolphy 的硬件玩法，全部收进一个终端里，再套上一层 iOS 27 风格的液态玻璃界面。

![Kali 终端与文本选择菜单](NetHunter-Terminal-Glass-main/imagis/1.jpg)

## 一、终端本体：玻璃之下，仍是那个硬核 Kali

打开 App，图标雨开场动画结束后直接落在 Kali shell——`root@kali:/`。它不是一个"装样子"的终端：

- **真实的 Kali chroot 会话**：自动识别并挂载 `/proc /sys /dev /system /sdcard` 等六项，进入后 `whoami` 就是 root，`node`、`claude`、`nmap` 这些工具直接可用；
- **标准终端能力一个不少**：多标签会话、配色方案、字体切换、命令补全、浮动窗口、TermHere 快捷入口；
- **专用扩展键行**：`Esc` `Alt` `PgUp` `Home` `End` / `Ctrl` `Tab` `PgDn` 与方向键常驻，手机上敲 Vim、跑 top 不再痛苦；
- **长按选中即出菜单**：复制、粘贴、**询问 AI**、更多——这就是 Glass 终端最"顺手"的一处细节，选中一段看不懂的输出，直接让 AI 解释。

## 二、272 个工具，一个侧滑面板

从屏幕左侧滑出，就是整个 App 的核心：**工具箱**。

![工具箱：272 个工具、14 个分类](NetHunter-Terminal-Glass-main/imagis/2.jpg)

顶部写明规模：**272 个工具 · 14 个分类**。分类覆盖渗透测试的标准流程：

| 分类 | 说明 |
|---|---|
| 图形化功能 | 表单填参、点按钮执行，不用记命令 |
| 信息收集 | nmap、masscan、whatweb 等 54 项 |
| 漏洞分析 | 扫描器与漏洞库检索 |
| Web 应用 | Burp 生态、目录爆破、注入检测 |
| 数据库评估 | sqlmap 等 |
| 口令攻击 | hydra、john、hashcat |
| 无线攻击 | aircrack-ng、reaver、WPS |
| 逆向工程 | radare2、Ghidra 相关 |
| 漏洞利用 | Metasploit 模块与本地 Exploit-DB |
| 嗅探与欺骗 | 中间人、ARP/DNS 欺骗 |
| 后渗透 | 提权、横向、持久化 |
| 数字取证 | 镜像与日志分析 |
| 报告工具 | 结果整理与输出 |
| 社会工程 | SET 等钓鱼框架 |

面板支持**搜索**（工具名、命令、描述都能搜）、**收藏**、**最近使用**，底部一行小字写得很清楚：*点执行 · 长按收藏 · 当前 9 条*。点一下工具，命令直接写进当前 Kali 会话；长按就收进收藏夹。

右上角还有两个小按钮：**外观调节**和 **EN/中** 语言切换——侧边栏的透明度、图标大小、条目高度、字号都能用滑杆实时调整，中英文也是即时生效。

## 三、NetHunter 功能中心：把 19 个官方工具做成表单

工具箱最上面两条固定入口，是 Glass 终端对官方能力的"图形化重制"。

![NetHunter 功能：USB/HID 攻击与扫描利用](NetHunter-Terminal-Glass-main/imagis/4.jpg)

**NetHunter 功能中心**把官方 NHLauncher 里 38 个界面里的能力，收敛成几个玻璃风格页面：

- **容器（Kali chroot）**：一键挂载/卸载、备份/恢复，带实时日志；
- **Kali 服务**：SSH、Apache、PostgreSQL 等服务的启停与状态，自绘胶囊开关；
- **无线与网络**：MAC 地址修改（随机/指定）、Wi-Fi 钓鱼框架 WiFi-Pumpkin、WPS 攻击、WiFi Pineapple；
- **USB / HID 攻击**：BadUSB（Ducky 脚本键盘注入）、HID 键盘、DuckHunter 脚本预览转换、CARsenal（CAN 总线）；
- **扫描与利用**：Nmap、SearchSploit 本地漏洞库、SET 社会工程框架。

每个工具都是一张**表单**：填目标、选参数、点执行，App 负责拼出合法命令（留空的参数会连参数名一起删掉，不会拼出 `nmap -sV 1.2.3.4 -p` 这种半截命令），然后丢进 Kali 会话执行，日志实时回显。官方需要记忆的二十多个工具，在这里变成了"填空 + 按钮"。

## 四、Dolphy 功能中心：硬件层面的玩法

如果说 NetHunter 部分偏"网络渗透"，那 Dolphy 部分就是"无线电与近场"。

![Dolphy 功能：红外遥控与蓝牙工具箱](NetHunter-Terminal-Glass-main/imagis/3.jpg)

- **红外**：收藏遥控、NEC 码发射、原始时序、IR Storm/Jammer（连续发射 1100 条红外指令，每条间隔 8ms）；
- **蓝牙**：BLE 扫描、BLE Spam 控制台、BLE 广播攻击（Fast Pair / Apple / Windows 弹窗）、RFCOMM 蓝牙干扰器、蓝牙音频压力测试、BLE 智能家居识别、HID 键盘；
- **NFC/RFID**：标签读写、NDEF 解析、90 张卡库、标签模拟、NFC Troll；
- **网络与工具**：局域网扫描、摄像头扫描、电视投屏、WiFi 打印、路由器工具、NRF 扫描、词表生成、QR 工具、BadUSB 脚本、滑板车破解、系统信息、插件中心等。

这部分不是"换皮"，而是把 Dolphy 的 75 个核心逻辑文件（约 1.5 万行 Kotlin）原样搬入，只改了包名；UI 全部按 Glass 的玻璃风格用 View 重写，共 35 个页面，全部在功能中心有入口。红外、BLE 这些能力依赖手机硬件，页面会自动检测并给出可用状态。

![工具面板中的功能中心入口](NetHunter-Terminal-Glass-main/imagis/5.jpg)

## 五、AI 不是噱头，是终端的一部分

Glass 终端内置了 AI 能力，而且做在了"最需要的地方"：

- 终端里选中任意输出 → **询问 AI** → 流式返回解释，边生成边显示；
- 支持 **OpenAI / DeepSeek** 预设，也可填任意 OpenAI 兼容的 Base URL、API Key、模型名；
- 兼容推理型模型的流式返回（思考阶段的空内容不会污染正文）；
- 另有独立的 AI 模块页与 Dolphy 聊天页，可测试接口连通性。

对安全从业者来说，这比"开个网页问 ChatGPT"实用得多——命令、报错、配置片段都在眼前，选中就能问。

## 六、这层"玻璃"是认真做的

Glass 的视觉不是贴一张半透明背景了事：

- **系统级实时模糊**（API 31+ `setBackgroundBlurRadius`），滚动、切页时模糊实时跟随，而不是过期截图；
- 没有系统模糊时退回自绘方案：抓屏 → 降采样 → 盒式模糊 → 边缘光学折射（像素位移）+ 边缘色散（RGB 错位）+ 果冻倒角/顶高光/底阴影；
- **分块玻璃列表**：同组条目拼成一整块，首项上圆角、末项下圆角，组间留 10dp 缝隙；
- **Q 弹交互**：按下缩到 0.88 并压扁，抬起 Overshoot 回弹过 1.08；
- **背景引擎**：纯色 / 图片 / 视频（TextureView 循环静音）三种背景，终端黑底透明度可调，键盘弹出也不会被刷回不透明；
- **主题可切换**：液态玻璃 / 经典 NetHunter 一键切换，终端字符区始终保持黑底，保证可读性。

外观参数（透明度、图标尺寸、条目高度、字号）都能在侧边栏里用滑杆边看边调，不合适的直接"恢复默认"。

## 七、写在最后的工程细节

这个项目有意思的地方，往往在看不见的地方：

- **chroot 挂载完全对齐官方 `bootkali_init`**：`/dev` 用 bind、补 `/system`、六项判据齐全，`/data` 重新挂回 suid 让 sudo 能提权；
- **修掉了 KernelSU 的 mount namespace 坑**：`su -M -p` 会切新命名空间导致 chroot 看不到 `/proc`，Node 类工具（如 claude）会报 `getcwd` 失败，现已修正；
- **终端渲染层零改动**：`TerminalView` / JNI 一行没动，所有增强集中在 Activity 布局层与新增模块，稳定性优先；
- **中文化**：终端本体 160 余条文案汉化，App 内中英实时切换；
- 版本 **2026.5**，Release 使用 NetHunter 官方 keystore 签名，可直接覆盖升级。

---

## 适合谁用

- 想在手机上随时开一个**真正可用的 Kali 终端**的人；
- 记不住 272 个工具参数、需要"点两下就执行"的人；
- 需要 NFC / 红外 / BLE / HID 这类**手机独有硬件**做测试的人；
- 喜欢折腾 UI，又不想牺牲终端可读性的人。

> **安全声明**：本文介绍的工具仅用于**已获授权的安全测试、CTF 与自有设备研究**。未经授权对他人网络、设备、无线信号进行扫描或攻击属于违法行为，风险与责任由使用者自行承担。

*汉化与增强：X黑手汉化 增加 AI · X黑手官网：xheishou.com*
