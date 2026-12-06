# NHLauncher → nhterm 移植说明喵

以 `com.offsec.nhterm`（NetHunter 官方终端）为**唯一基座**，把 NHLauncher 的
汉堡菜单 / 工具数据库 / 图形化入口移植进来，UI 走液态玻璃喵。

## 已实现（Phase 1 + 玻璃 + 本轮修复）

| 模块 | 文件 | 说明 |
|---|---|---|
| 工具数据 | `assets/tools.json` | NHLauncher DBHandler 的 272 条工具，13 分类，字段一一对应 |
| 数据层 | `tools/ToolRepository.kt` | 内存索引 + 搜索 + 收藏/最近（SharedPreferences） |
| 数据模型 | `tools/ToolEntry.kt` | `ToolEntry` + 13 分类表 `ToolCategories` |
| 多语言 | `tools/ToolI18n.kt` | 中/英分类名与面板文案切换，偏好持久化 |
| 执行链路 | `tools/ToolExecutor.kt` | 优先写入当前 `TerminalSession`，无会话退回 Bridge Intent |
| 面板控制器 | `tools/ToolPanelController.kt` | 分类横滑 chip + 工具列表 + 搜索 + 收藏 + 语言切换 |
| 玻璃背景 | `tools/GlassBackdrop.kt` + `tools/StackBlur.kt` + `tools/GlassRefraction.kt` | 抓画面→降采样→盒式模糊→**边缘光学折射(像素位移)**→**边缘色散(RGB错位)**→果冻倒角/顶高光/底阴影/高光斑→圆角裁剪 |
| 果冻质感 | `res/drawable/bg_tool_card.xml` 等 | 卡片/搜索框/chip 四层叠加：主体渐变 + 顶厚高光 + 底内阴影 + 玻璃切割描边 |
| 工具徽章 | `tools/ToolBadge.kt` | 分类色 + 首字母，替代 221 个 vector 图标 |
| 宿主接入 | `ui/term/NeoTermActivity.kt` | DrawerLayout 侧滑，锁定拖拽避免抢分类横滑 |
| 图形化功能 | `tools/GraphicTools.kt` + `tools/GraphicToolDialog.kt` | 8 个表单工具：WPS / 蓝牙 / 网络扫描 / MAC 修改 / 反向 Shell / 服务管理 / 端口扫描 / 自定义命令（汉堡菜单独立分类） |
| chroot 挂载 | `tools/ChrootManager.kt` | 启动时自动挂载 / 每次询问 / 不挂载，避免每次手动打开 NHLauncher 挂载 |
| 多语言 | `res/values-zh-rCN/strings.xml` + `tools/LocaleHelper.kt` | 终端本体 160 条中文化，App 内中英实时切换（AppCompat AppLocales） |
| 外观模式 | `tools/ThemeManager.kt` | 液态玻璃 / 经典 NetHunter 一键切换，终端字符区始终黑底 |
| 侧边栏外观调节 | `tools/PanelAppearance.kt` + `tools/PanelAppearanceDialog.kt` | 四组滑杆实时调：透明度 15~100% / 图标 18~48dp / 条目高度 56~112dp / 字号 11~20sp，带恢复默认 |
| 外观与背景设置 | `ui/settings/AppearanceSettingsActivity.kt` + `res/xml/settings_appearance.xml` | 挂在 NetHunter 自己的三点菜单 → 设置里：玻璃风格开关、背景类型、背景压暗、终端黑底透明度、侧边栏参数 |
| 背景引擎 | `tools/BackgroundManager.kt` + `tools/TerminalBackgroundView.kt` | 纯色 / 图片(centerCrop) / **视频(TextureView+MediaPlayer 循环静音)** 三种背景，终端黑底可调透明度透出背景 |
| 玻璃主题体系 | `res/values/styles.xml` (`AppTheme.Glass`) + `tools/GlassWindowBackdrop.kt` | 设置页/对话框统一液态玻璃：半透明窗口、透明标题栏、果冻描边对话框；`applyFlat()` 只铺背景不包裹内容（避免双标题栏） |
| 全局玻璃样式 | `tools/GlassStyle.kt` + `res/drawable/bg_glass_popup.xml` | 所有新增 UI 统一取样式：弹出菜单玻璃化、面板圆角描边、窗口底；**总开关在「设置 → 全局外观 → 液态玻璃界面」** |
| 图形化编辑器 | `ui/editor/EditorActivity.kt` + `res/layout/ui_editor.xml` | 多语言代码编辑器：行号、状态栏、语法高亮、语言切换条、运行(自动 chmod +x)、保存 |

| chroot 文件浏览器 | `ui/editor/ChrootBrowserActivity.kt` + `tools/ChrootFs.kt` | 默认落在 Kali `/root`；走 `su -c` 通道（不依赖 libsu 初始化）；快捷跳转 家目录/etc/opt/tmp/sdcard/；一次性脚本取名字+权限+大小；**列表顶部虚拟「⬆ ...」条目返回上一级**（path 用 `..` 作哨兵） |
| 果冻分段条 | `tools/JellySegmentedBar.kt` | 选中块**滑动**过渡：途中横向拉伸 + 经过的按钮膨胀 1.13 倍后回落，Overshoot 回弹 |
| 分块玻璃列表 | `tools/GlassListStyler.kt` + `res/drawable/bg_glass_section.xml` | **同组条目拼成一整块**（首项上圆角/末项下圆角/中间直角），组间 10dp 间隙；分类标题自动并进所在组；开关强制中性青灰 tint；对话框统一 `bg_glass_dialog` + `glass_pop_in` |
| 全局玻璃安装 | `GlassStyle.install()` | 一行调用给任意 Activity 装玻璃底+分块卡片；已接入 About / PackageManager / Customize |

| Q 弹交互 | `tools/JellyTouch.kt` | 按下缩到 0.88+压扁，抬起 Overshoot(3.2) 回弹过 1.08；分类 chip 选中时邻居被推挤再弹回；设置行整行轻微缩放 |
| 选中态玻璃 | `res/drawable/bg_chip_selected.xml` | 去掉淡蓝实色，改成"更亮的同材质玻璃"：极淡白 + 强顶部受光 + 1.2dp 亮描边，直接透出下层 |
| 面板头部 | `res/drawable/bg_panel_header_scrim.xml` | 顶部压暗带（B3→66→00 渐变），标题在透明玻璃上可读，往下逐渐全透 |
| 语法高亮 | `tools/SyntaxHighlighter.kt` + `tools/CodeLanguage.kt` | 24 种语言定义；按后缀识别，**无后缀/二进制一律当 Shell**；注释>字符串>数字>关键字>运算符 分层上色 |

## 背景被刷回不透明的三处根因（已修）

设置图片/视频背景后，键盘弹出或切标签时背景会"消失"变回纯色。根因有三层，都补上了：

1. **`NeoColorScheme.applyColorScheme()`** 直接 `view.setBackgroundColor(不透明背景色)`，
   而键盘弹出会触发 `update_colors()` → `updateColorScheme()` 走这条路径喵。
2. **`TerminalView.onDraw()`** 在 `mEmulator == null`（键盘弹出会重建 emulator）时
   硬编码 `canvas.drawColor(0XFF000000)`，把下层背景整个盖黑喵。
3. **Tab 重建**时背景视图没有重新 `apply()`，透明背景也没重新套喵。

修法：前两处都改成"有背景时用 `argb(termAlpha, 0,0,0)` 的半透明黑"，
第三处补了 `onShowTab` 与 `update_colors` 后的 `syncTerminalBackground()` 兜底喵。
| 主布局 | `res/layout/ui_main.xml` | 工具箱 FAB 在左侧中部，避开三点菜单 |

## 关键决策

1. **执行链路**：工具面板在 nhterm 进程内，优先取当前 TermTab 的 `TerminalSession`，
   把 `\u0015 + cmd + \r` 写进 pty（Ctrl-U 清行 + 回车），用户看到命令在 Kali shell 里执行；
   无活动会话时才发 `Bridge.createExecuteIntent` 走 `NeoTermRemoteInterface` 新建会话，
   与 NHLauncher 原行为一致喵。

2. **终端渲染零改动**：`TerminalView` / `TerminalRenderer` / `JNI` 一行未动，
   所有改造集中在 Activity 布局层 + 新增 `tools/` 模块喵。

3. **玻璃实现**：不用 Glasmio（Compose-only，会引入 40MB+ 依赖），
   用 `View.draw()` 抓背景 + 纯 Kotlin 盒式模糊，minSdk 21 全档可用；
   API<31 或窄屏自动降级为更大降采样 + 更小模糊半径喵。

4. **原生库**：设备是 arm64，SDK 自带 cmake/clang 是 x86-64 跑不动，
   改为用设备原生 clang(21)+NDK sysroot+ld.lld 预编译 `libneoterm.so`（3 ABI，静态链 libc++），
   放 `jniLibs/`，关闭 CMake 外部构建，JNI 5 个符号逐一核对过喵。

5. **上游不可构建修复**：bintray/jcenter 插件、wrdlbrnft/jitpack 死链、
   safs 无中央仓库产物、michael-rapp 死链、NDK 版本漂移、compileSdk35 的 aapt2 格式，
   都在 build.gradle 里就地修复并注释原因喵。

## 编译（Kali chroot，arm64 设备）

```bash
kali-exec '
cd /root/build/nhterm
export ANDROID_HOME=/tmp/sdk JAVA_HOME=/usr/lib/jvm/java-21-openjdk-arm64
/tmp/g811/gradle-8.11.1/bin/gradle --no-daemon \
  -Pandroid.aapt2FromMavenOverride=/usr/bin/aapt2 :nhterm:assembleDebug
'
```

产物：`nhterm/build/outputs/apk/debug/nhterm-debug.apk`喵。

## 待办（Phase 2/3）

- 顶部标题栏 / 工具卡片换成 Glasmio 真材质（当前是自绘玻璃底 + 半透明卡片）喵。
- NHLauncher 搜索/收藏/分类编辑的完整交互（长按编辑命令、自定义工具）喵。
- 低端设备降级策略的进一步细化（当前已有模糊档位降级）喵。

## 触控错位 / 三点菜单 / 残留蓝 三处修复

1. **侧边栏点A命中B**：根因是 `LOCK_MODE_LOCKED_OPEN`——DrawerLayout 在该模式下
   仍按"可滑动"计算子 View 触控坐标，面板已滑到位而坐标系停在滑动前。
   改为 `LOCK_MODE_UNLOCKED` + 内容区 `requestDisallowInterceptTouchEvent`，
   实测点 (391,600) 精确命中"图形化功能"chip 喵。
2. **系统三点菜单无法玻璃化**：framework 创建菜单窗口，`popupBackground` 改不动。
   方案：玻璃模式下把所有菜单项 `isVisible=false` 隐藏掉系统 overflow，
   改用自绘玻璃按钮 + `GlassMenuPopup`（自绘 PopupWindow）喵。
3. **残留淡蓝**：`glass_accent #7FD1FF` → `#9FC4D8`；styles.xml 里
   `61A3D7/8DB2D3/2255D3/2D55A3/547383/2449A8` 全部换成中性青灰喵。

## iOS 27 Liquid Glass 风格 + 标签划不动修复

1. **标签页划不动**：抽屉关闭时若为 `LOCK_MODE_UNLOCKED`，DrawerLayout 会持续
   尝试截获屏幕左缘横滑，把 TabSwitcher 的翻页手势抢走。
   改为关闭后 `LOCK_MODE_LOCKED_CLOSED`（完全不参与手势分发），
   `openToolPanel()` 里临时解锁再 `openDrawer` 喵。
2. **设置页/卡片不透明**：`applyFlat()` 的基底从 `#12161E` 改成 `#9912161E`（半透明），
   `GlassListStyler.sectionCard` 从 `#E8202A38` 改成 `#5C202A38`，
   卡片靠 0.8dp 亮边 + 顶部高光定义轮廓，而不是填充色喵。
3. **iOS 27 风格**：卡片/搜索框/chip 圆角提到 22~26dp，填充压到 3~15% 白，
   描边 0.8~1.2dp `#3D~#99FFFFFF`；选中 chip 不填色，只把玻璃"擦亮"喵。
4. **头部叠字**：面板头部加独立玻璃背板（`#F2131822` → `#E60C1119` + 底部渐隐），
   标题永远可读，下方列表继续通透喵。

## 全透明模糊（去掉所有非必要背景）

1. **玻璃菜单真模糊**：`GlassMenuPopup` 新增 `captureBackground()`，
   弹出前按最终位置从 decorView 抓一块像素 → 降采样 ÷6 → StackBlur(14)，
   展开回原尺寸做菜单底。菜单不再画深色实心块喵。
2. **对话框去多层框**：`bg_glass_dialog` 从 5 层（暗底+提亮+顶光+底影+描边）
   精简到 2 层（极淡玻璃体 + 细亮边）；`TerminalDialog.show()` 里把
   `window.setBackgroundDrawableResource(transparent)` + decorView 透明，
   去掉 Material 自带的内容区和标题条喵。
3. **浮窗终端透明**：`WindowTermView.init` 在玻璃模式下把 `TerminalView`
   背景设为透明；`TerminalView.fallbackBackgroundColor()` 在玻璃模式且无背景时
   返回 `0x66000000`（半透明黑），不再画不透明黑喵。
4. **窗口玻璃透**：`applyFlat` 基底 `#12161E` → `#6612161E`，
   设置卡片 `#E8202A38` → `#2E202A38`，层次全部交给背后模糊喵。

## 真正的"浮在终端之上"（系统实时模糊）

之前的做法是自己抓一张截图再糊 —— 但 Activity 是全屏不透明的，手下根本没有终端，
所以永远糊在一片纯色上，看起来就是"深灰板"而非玻璃喵。

**正解：交给系统做跨窗口模糊**
1. `AppTheme.Glass` 设 `android:windowIsTranslucent=true` +
   `windowBackground=transparent` + `windowDisablePreview=true`，
   让 Activity 不铺任何底，下层（终端）直接透上来；
2. `GlassStyle.enableBackgroundBlur()` 调 `window.setBackgroundBlurRadius(30)`
   （API 31+），系统实时模糊下层内容垫在窗口后面；
3. `BasePreferenceActivity` 里额外把 `window`、`decorView` 及其直接子 View 的
   背景全部清成透明 —— 留任何一层深色都会把背后的终端糊掉喵。

好处：滚动/切换时模糊是**实时跟随**的，不是一张过期截图喵。

## 两个顽固 bug 的根因

### A. 点 chip 却跳到别的分类
`JellyTouch.attach(view) { }` 传了空 lambda，导致 `onClick != null` 成立，
于是走 `onClick.invoke()` 而**不调 `performClick()`**，且触摸返回 `true` 消费事件。
RecyclerView 复用 ViewHolder 时，attach 里捕获的闭包**永远停留在第一次 bind 的那个 item**，
所以点任何 chip 都执行同一个逻辑 —— 这就是"点A跳B"喵。

修法（最终版）：**JellyTouch 彻底只做视觉**，不再处理点击。
`attach(view)` 只挂 OnTouchListener 改 scale，且**返回 false** 不消费事件；
点击一律由 `view.setOnClickListener` 承担，每次 bind 都重设 ——
闭包永远是最新 item，`performClick` 也不会被吞喵。

实测：点 (712,600) 精确命中「信息收集 54」，列表切到 p0f/spiderfoot/nmap… 共 54 条喵。

### B. 玻璃一闪就变全黑
两个原因叠加：
1. `ListView.cacheColorHint` 默认是**纯黑**，滚动/重绘时整块刷黑，把背后玻璃糊掉；
   → 设 `cacheColorHint = Color.TRANSPARENT` + `overScrollMode = NEVER`喵。
2. `decorateChildren` 靠 `view.tag` 去重，ListView 复用行时新行没被装饰，
   露出 ListView 底色（黑）；→ 改成幂等 `decorateOne()`，
   并挂 `OnHierarchyChangeListener`，每次行加入都补装饰喵。

## 设置页仍全黑 —— 递归清背景

经典 `PreferenceActivity` 内部嵌套很深：
`decorView → FrameLayout → LinearLayout → ListView → 行`，
任意一层带不透明背景都会把背后糊成黑块喵。

修法：`clearBackgrounds()` **递归遍历整棵 View 树**把背景设透明
（跳过 tag=="glass" 的自绘卡片），并在 `post` / `+120ms` / `+400ms`
跑三次，覆盖列表后加载出来的层喵。

实测：设置页卡片已能透出背后终端的内容喵。

## 挂载失败的三次错误 + 最终正解

前几轮我一直在自己拼 mount 命令，反复失败。**最终改为完全照搬 NetHunter 官方
`assets/scripts/bootkali_init`**，一次通过。

官方做法的三个关键差异（都是我漏掉的）：

| 项 | 我原来的做法（错） | 官方做法（对） |
|---|---|---|
| `/dev` | 自己 `mount -t tmpfs` + 手搓 mknod | **`mount -o bind /dev $MNT/dev`** 绑定宿主 /dev，设备节点全都有 |
| `system` | **完全没挂** | `mount -o bind /system $MNT/system` —— 官方判据必需项 |
| 挂载完成判据 | 只查 proc + dev/pts | **proc sys dev dev/pts system sdcard 六项全齐** |

另外还补上了官方的这些细节喵：
- `/dev/shm` 用 `mode=1777` 的 tmpfs
- `/dev/net/tun`（VPN/代理必需，没有就 mknod c 10 200）
- `/dev/fd` 符号链接
- 把设备当前 DNS 写进 chroot 的 `/etc/resolv.conf`
- `/etc/hosts` 与 `proc/sys/kernel/hostname`
- `net.ipv4.ip_forward=1`（内网渗透/代理要用）

实测：六项判据全部 OK，`grep kali-arm64 /proc/mounts` 返回 7 条挂载记录喵。

## 设置页"重影"的真正原因

不是布局问题，也不是系统模糊问题 —— 是**代码里反复调用 `setBackgroundColor()`
触发多次重绘，而 Android 不会自动清画布**，于是多帧叠在一起，
看起来就是"好多层文字重叠"，跑一会儿饱和成一片惨白喵。

修法（三层保险）：
1. 窗口背景改成**纯 XML 静态 drawable** `bg_window_glass.xml`，主题里设一次，代码不再碰；
2. `stylePreferenceList()` 加 `WeakHashMap` 幂等守卫，**只跑一次**；
3. 删掉 `addOnLayoutChangeListener`（它是循环的开关）与反复 `clearBackgrounds` 递归。

## 挂载失败的最终根因（真机验证通过）

前面几轮我一直在猜，这次用官方源码 + 真机实测把整条链路走通了喵。
**失败不是 mount 命令写错，而是三处前置条件不满足：**

### ① `busybox_nh` 不存在 —— 真正的元凶
`bootkali_init` 第一行就检查 `BUSYBOX`，找不到就直接 `exit 1`，
**后面的 mount 一行都没执行**喵。而系统里只有 KernelSU 自带的 `busybox`
（名字不叫 `busybox_nh`），所以永远失败喵。

### ② `/system/bin` 只读，链接写不进去
Android 10+ 的 `/system` 是只读挂载，`ln -sf ... /system/bin/busybox_nh`
直接报 `Read-only file system`喵。

### ③ `bootkali_env` 会覆盖 PATH
脚本自己 `export PATH=/usr/local/sbin:...:sbin:bin`，
把调用方设的 PATH 整个顶掉，所以 `which busybox_nh` 依然找不到喵。

### 正解（三层都修）
1. 把官方 `busybox_nh-arm64` 一起放进 assets，运行时释放到私有目录；
2. **实体 `cp`** 到 `/data/adb/ksu/bin/`（KernelSU 的可写目录），
   **不用符号链接** —— 链接指向的 files 目录在某些 ROM 上不可达，
   实测报 `inaccessible or not found`喵；
3. 改 `bootkali_env` 的 PATH，把 `/data/adb/ksu/bin` 放最前面喵。

### 成功判据也与官方对齐
之前我用**输出文本匹配**判断成功（"has been started" 之类），
脚本明明失败了也报成功 —— 这就是主人说的"显示挂载成功其实没挂载"喵。
现在和官方 `ChrootManagerFragment` 一致：**看脚本退出码 `code == 0`**喵。

### 真机验证结果
```
[+] mounted /dev        [+] mounted /dev/pts
[+] mounted /dev/shm    [+] mounted /proc
[+] mounted /sys        [+] mounted /system
[+] mounted /dev/binderfs  [+] mounted sdcard
[+] The Kali chroot has been started.
挂载数 = 8    退出码 = 0
```
chroot 实跑：`uid=0(root)`，`uname -a` 正常输出内核版本喵。

### 安装纪律（主人明确要求）
**只用 `pm install -r` 升级安装，绝不卸载重装** ——
卸载会丢掉手动授予的 root 权限，每次都要主人重新授权喵。

## NetHunter 图形化功能完整移植（自带验证）

从 NHLauncher 38 个界面里，把**所有图形化能力**收拢成 4 个玻璃风格页面喵。

### 新增页面

| 页面 | 对应官方 | 能力 |
|---|---|---|
| `NhCenterActivity` | AppNavHome | 功能总入口，6 大分组 |
| `NhChrootActivity` | ChrootManagerFragment | 挂载/卸载/备份/恢复 + 实时日志 |
| `NhServicesActivity` | KaliServicesFragment | 服务启停、状态、增删改 |
| `NhCommandsActivity` | CustomCommandsFragment | 自定义命令，kali/android 双位置 |
| `NhToolActivity` | 19 个工具页 | 表单驱动，一套 UI 覆盖全部工具 |

### 工具清单（19 个，全在 NhToolActivity）
WPS · Evil Twin · MAC 修改 · WiFi-Pumpkin · BadUSB · HID · DuckHunter ·
CARsenal · Nmap · SearchSploit · SET · Pineapple · 流量监听 · 蓝牙 · NFC ·
GPS · VNC · 内核信息 · 内核模块

### 关键实现
- **表单驱动**：每个工具只需在 `defs()` 里加一条 `ToolDef`
  （标题/说明/字段/命令模板），UI 自动生成 —— 不用为每个工具写 Activity喵。
- **可选字段智能处理**：字段留空时连同它的 `-p`/`-e` 参数名一起删掉，
  避免拼出 `nmap -sV 1.2.3.4 -p ` 这种非法命令喵。
- **服务开关自绘**：不用 Material Switch，自己画胶囊 + 弹跳动画，
  保证和整体流体玻璃风格统一喵。
- **持久化**：`NhStore` 用 JSON 存在 SharedPreferences，
  字段结构与官方 SQLite 表对齐，便于以后迁移喵。

### 真机验证结果（逐项实测）

| 项目 | 结果 |
|---|---|
| NetHunter 功能中心打开 | 通过（6 分组渲染正常） |
| 进入 Kali 容器页 | 通过 |
| **点「挂载」真实挂载** | **通过** —— 状态变绿 `✓ 已挂载`，`/proc/mounts` 挂载数 0 → 7 |
| 进入 Kali 服务页 | 通过（8 个服务正确列出） |
| **点 SSH 开关启动服务** | **通过** —— 开关点亮 `[+] running`，`sshd` 真的监听 `0.0.0.0:22` |
| 进入 Nmap 页 | 通过 |
| **执行真实 nmap 扫描** | **通过** —— 日志出现 `Starting Nmap 7.991` |
| 工具面板入口 | 通过（「NetHunter 功能中心」置顶） |

### 环境注意
chroot 被 killkali 卸载后 `/sdcard` 也会断，
重新 `mount -o bind /sdcard $CHROOT/sdcard` 即可恢复编译通道喵。

## Dolphy Enhanced 移植（进行中）

### 技术路线
Dolphy 是 Compose 项目（195 文件 / 3.3 万行），nhterm 是纯 View 架构。
按主人选择：**只搬逻辑，UI 用现有流体玻璃 View 体系重写**，不引入 Compose喵。

### 已完成的 10 个页面

| 页面 | 能力 | 验证 |
|---|---|---|
| `DolphyCenterActivity` | 功能总入口，5 大分组 | ✅ 截图确认 |
| `NfcCardDbActivity` | 90 张 NFC/RFID 卡库，搜索+分类 | ✅ 截图确认 |
| `NfcToolsActivity` | 读标签、解析 NDEF、NTAG/EMV 识别 | 已编译 |
| `BleScanActivity` | BLE 扫描，FastPair 识别 | 已编译 |
| `NetDiagActivity` | Ping / 端口 / DNS / 路由追踪 | 已编译 |
| `LanScanActivity` | /24 网段扫描 + 摄像头端口探测 | ✅ 截图确认 |
| `WordlistActivity` | 4 种配方生成密码候选 | ✅ 截图确认 |
| `IrRemoteActivity` | NEC 码发射 + 原始时序 + 6 个预设 | ✅ 截图确认（本机有红外硬件） |
| `HidKeyboardActivity` | 调 chroot 的 hid-keyboard | 已编译 |
| `QrToolsActivity` | 自研 QR 编码器（含 RS 纠错） | 已编译 |

### 关键技术决策

**① 零依赖 QR 编码器**
构建环境无网络，拉不到 zxing。自己实现 `QrCode.kt`：
Byte 模式 + 版本 1-10 + L/M/Q/H 纠错 + 完整 **Reed-Solomon 纠错码生成**
+ 分块交织 + 8 种掩码自动选优喵。

**② 蓝牙/网络全部系统 API**
不用任何第三方库，只用 `BluetoothLeScanner` / `Socket` / `InetAddress`喵。

**③ 红外 NEC 协议自实现**
`Nec.build()` 生成 9000/4500 引导码 + 每 bit 560/1690 时序喵。
实测本机**有红外硬件**（页面显示"✓ 红外发射器可用"）喵。

### 尚未移植的模块（6 个）
- 音频扫描、电视投屏、AI 模块、Dolphy 聊天、插件系统、漏洞测试
- 原版 Dolphy App 已装在本机，可直接使用这些功能喵

## Dolphy 完整逻辑照搬（按主人要求：完整、不精简）

主人明确要求：**逻辑不精简、全部照搬、不考虑体积和难度**喵。

### 做法
不是重写简化版，而是**原样复制 Dolphy 的纯逻辑 Kotlin 文件**，
只改包名（`com.droid.dolphy` → `com.offsec.nhterm.dolphy_core`），
逻辑代码一行不动喵。

### 照搬成果
- **75 个核心逻辑文件，14843 行代码**原样编译通过喵
- 覆盖模块：
  - BLE Spammer 全套（FastPair / Continuity / SwiftPair / Vivo / Xiaomi / EasySetup / Phantom，
    含单发与连发两种）喵
  - BluetoothAdvertiser / Helper / 各 Device 模型喵
  - NFC（NfcTagAnalyzer / NdefParsing / NfcTrolls / NfcNdefWriter / 卡库实体…）喵
  - HID（HidController / RootHidController / UsbHostHidController / DuckyUtils / KeyCodes…）喵
  - Bluetooth WhisperPair（FastPairExploit / BluetoothAudioManager / TwsHijackEngine /
    VulnerabilityTester / Scanner…）喵
  - Scooter（滑板车破解）、NRF 扫描、智能家居 BLE 协议喵

### 依赖处理（没法整模块并入的真实原因）
Dolphy 是 Compose 项目，依赖 Rhino JS 引擎、Chaquopy Python、Ktor、
kotlinx.serialization、Shizuku、Room —— 这些库本地 gradle 缓存都没有，
且构建环境**无网络**，无法下载喵。所以：
1. 依赖这些库的文件无法照搬（JS/Python 插件系统、Ktor 服务、Room DAO 等）喵
2. 用 **coroutines 1.9.0**（本地缓存有）支撑异步逻辑喵
3. 对少数胶水层做最小 stub：
   - `PluginBluetoothHooks` / `PluginBleModeRegistry`：透传空实现喵
   - `BleSpamRuntime`：只保留 `trackSentPackets` 统计喵
   - `NfcScanEntity`：去掉 Room 注解改纯数据类喵
4. 从 MainActivity 抽出 `SpamType` / `BleSection` 到 `CoreTypes.kt`喵

### 开机动画
`SplashActivity` + `IconRainView` 照搬 Dolphy 的 Matrix 图标雨思路：
120 个图标 14 列循环下落（4.2s），换成 NetHunter 图标
（终端/骷髅/WiFi/天线/NFC/USB/漏洞/芯片），中央大字发光，2.2s 后跳主界面喵。
已设为 LAUNCHER 启动页喵。

## Dolphy 全模块集成最终状态（35 页面）

主人要求"从每个 UI 去找、所有功能全部搬完"，最终完成喵。

### 完整清单（35 个 Activity，全部在功能中心有入口）

**NFC/RFID**：NFC 工具、卡数据库(90张)、NFC 写入、标签模拟、历史、Troll
**红外**：NEC 遥控、码库浏览、收藏、通用遥控、IR Storm/Jammer
**蓝牙**：BLE 扫描、Spam 控制台、BLE Spam、蓝牙干扰器、音频、音频压力、OUI 厂商查询、BLE 攻击、HID 键盘
**网络**：网络诊断、局域网扫描、摄像头扫描、电视投屏、NRF 扫描、WiFi 打印、路由器工具、密码强度测试
**工具**：词表生成、QR 工具、QR 素材库、BadUSB 脚本、滑板车、系统信息
**AI/聊天/插件**：AI 模块、Dolphy 聊天、插件中心、插件安全

### 照搬的 Dolphy 核心逻辑（75 文件 / 14804 行，只改包名）
全部 Spammer（FastPair/Continuity/SwiftPair/Vivo/Xiaomi/EasySetup/Phantom，
含单发连发）、BluetoothAdvertiser、Helper、NFC 全套、HID 全套、
WhisperPair 攻击（FastPairExploit/BluetoothAudioManager/TwsHijack/
VulnerabilityTester）、Scooter、NRF、智能家居协议等喵。

### 资源：35MB 全量拷入
Flipper IR 码库、tv_best_remotes(14MB)、dolphin、OUI 库(1.4MB)、
bad_usb_scripts、qr_spoofer、ir_jammer、wordlists、routers 等喵。

### 依赖处理（无网络环境下的取舍）
- 加了 coroutines 1.9.0（本地缓存有）
- 无法照搬的：Rhino JS 引擎（插件运行时）、Chaquopy Python、Ktor 服务、
  kotlinx.serialization、Shizuku、Room DAO —— 这些库本地无缓存且无法联网
- 对胶水层做最小 stub：PluginBluetoothHooks 透传、BleSpamRuntime 统计桩、
  NfcScanEntity 去 Room 注解、CoreTypes 抽出 enum 喵

### 开机动画
SplashActivity + IconRainView：照搬 Dolphy Matrix 图标雨（120 图标/14 列/4.2s），
换成 NetHunter 图标，已设为 LAUNCHER 启动页喵。

### 编译中修掉的两个典型 bug
1. `assets/routers/*.json` 出现在 KDoc 里，`*/` 提前闭合块注释 —— 改成 `//` 单行注释喵
2. `assets.list()` 返回 `Array<String>?`，用 `emptyArray()` 导致类型推断失败 —— 改成显式 `List<String>` 喵

## 修复：原生挂载后终端仍在 Android shell（主人实测 `claude` 报 `/root` 不存在）

### 现象
```
─(root㉿kali)-[~]
└─# claude
Error: Can't access working directory /root: Path "/root" does not exist
```
官方 Launcher 挂载就没这问题喵。

### 根因
官方 NHLauncher 的挂载是**两步**，我原来只做了第一步喵：
1. `bootkali_init` —— 挂载 /proc /sys /dev /system /sdcard（已实现）喵
2. `assets/bin_aarch64/kali` —— **作为终端的「初始命令」**，先 unset Android 的
   PATH/HOME/LD_*，再 `chroot` 进 Kali（**原来漏了**）喵

漏掉第 2 步的后果喵：
- 终端进程的 PATH 是 Android 的（`/system/bin` 在最前）喵
- `node` / `claude` 解析不到 Kali 版本，或解析到 Android 的 bionic 版喵
- Android 的 bionic 程序去 stat `/root` —— Android 根目录没这个路径 → 报 "does not exist" 喵

实测证据喵：
```
chroot 内：command -v node   → /usr/bin/node       ✓
chroot 内：command -v claude → /usr/local/bin/claude ✓
chroot 内：cd /root && pwd   → /root                ✓
```

### 修复
新增 `tools/KaliSession.kt` 喵：
- `buildInitialCommand()` 生成切进 Kali 的初始命令：
  ```
  export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/data/adb/ksu/bin:/data/adb/magisk:$PATH;
  export HOME=/root; export TMP=/tmp; export TMPDIR=/tmp; export USER=root; export LOGNAME=root;
  export TERM=xterm-256color; export LANG=en_US.UTF-8;
  exec su -c '/system/bin/chroot /data/local/nhsystem/kali-arm64 /bin/su -l root'
  ```
- 写进 nhterm 的偏好键 `neoterm_general_initial_command`
  （即 `NeoPreference.getInitialCommand()` 读的那个）喵
- 与官方的差别：官方 `unset PATH` 后 chroot（Android 工具全没了），
  我们是 **Kali PATH 前置 + chroot**，两边工具都能用，更实用喵

接入点喵：
- `NeoTermActivity.maybeMountChroot()` —— 挂载成功后自动切换，
  新建会话直接是 `root@kali:~` 喵
- `NhChrootActivity` —— 新增「切换到 Kali 终端」和「自检终端环境」两个按钮喵
- `ChrootManager` —— 新增 `shellEnvProbe()` / `probeKaliBinary()` / `probeChrootPath()` 探针喵

### 构建脚本
新增 `build_nhterm.sh`（工作区根）：同步 → chroot 内编译 → 取回 APK，
避免每次手写长命令出错喵。

## 深度修复：原生挂载 vs 官方 Launcher（对照官方源码定位）

主人实测：终端原生挂载后 `claude` 报
`Can't access working directory /root/projects`，而用官方 Launcher 挂载就没问题喵。

### 定位方法
用主人提供的官方源码 `kali-nethunter-term-main` / `kali-nethunter-app-main`
逐项对比挂载脚本和会话创建方式喵。

### 找到的 4 处真实差异

**① `/data` 带 nosuid（最关键）喵**
官方 `bootkali_init` 第一件事就是：
```sh
mount -o remount,suid /data
chmod +s "$MNT/usr/bin/sudo"
```
Android 的 `/data` 默认 `nosuid`，少了这一行，chroot 里 setuid 的 su/sudo
**提不了权** → `su -l root` 失败 → 一切需要真 /root 的工具全崩喵。

**② `/dev/fd` 符号链接建错地方喵**
我们原来建在**宿主**的 `/dev/fd`，官方建在 **chroot 内**的 `$MNT/dev/fd` 喵。
这是原实现里的真 bug 喵。

**③ sdcard 绑定路径喵**
官方 `f_mount_sdcard` 按 `$EXTERNAL_STORAGE` → `/storage/emulated/0` →
`/storage/emulated/legacy` → `/storage/sdcard0` → `/sdcard` 顺序挑第一个存在
的 bind 上去喵。我们只用一条路径，还依赖 `$EXTERNAL_STORAGE` ——
而它在我们 `su -c` 的子 shell 里**是空的**喵。

**④ 早期版本遗留的「初始命令」偏好喵**
里面写着 `exec su -c '/system/bin/chroot ... /bin/su -l root'`，
但这台 ROM 的 `/system/bin/chroot` 只是 toybox 软链接、applet 实际不存在，
于是终端直接报 `no such file or directory` 并以**代码 127**退出，
之后整个终端无法输入喵。
官方走的是 `executablePath` + `assets/bin_<arch>/kali`，**初始命令必须为空**喵。

### 关键认知：getcwd 语义

Node / claude（SEA 二进制）用 `process.cwd()` → `getcwd()` syscall。
在 chroot 里如果 cwd 解析成**宿主绝对路径**，Node 再去 stat 就"不存在"喵。
实测（官方挂载后）：
```
pwd  = /root/projects
node = /root/projects      ← getcwd 正确
claude = 2.1.337 (Claude Code)
```
所以**只要挂载方式对（suid + 正确路径），getcwd 就会返回 chroot 内路径**，
不需要 pivot_root / unshare 这类 namespace 技巧喵。

### 最终状态
`assets/bin_<arch>/kali` 与官方**逐字节一致**（diff 验证）喵；
挂载六项齐全、`/data` 无 nosuid、su 可提权、claude 正常喵。

## 最终根因：mount namespace（这才是 claude 报错的真凶）

前面几轮修的都是表层症状，真正的根因在最后才暴露出来喵。

### 症状回顾
```
(claude) Error: Can't access working directory /root/projects:
              Path "/root/projects" does not exist
```

### 完整因果链

**① KernelSU 的 `su -M -p` 会创建新的 mount namespace 喵**
```
su -c        -> mnt:[4026535495]   同一 ns ✓
su -M -c     -> mnt:[4026532631]   新 ns ✗
su -M -p -c  -> mnt:[4026532631]   新 ns ✗
```
官方 `assets/bin_<arch>/kali` 在 KernelSU 上正好走 `K_SU` 分支
（`su -M -p -c`），于是 chroot 活在**另一个 namespace** 里，
**看不到 App 侧挂的 `/proc`** 喵。

**② 没有 `/proc` 就没有 `/proc/self/cwd` 喵**
`claude` 是 Node SEA 单文件应用，它用
`readlink("/proc/self/cwd")` 来定位工作目录喵。拿不到就直接 abort 喵。

**③ Android 12+ 的 mount namespace 隔离让"静默失败"喵**
- toybox 的 `mount -t proc` 在 App 上下文里**返回 0 但根本没挂上**
- `mountpoint` 检查也会误判"已挂载"
- 结果 `$MNT/proc` 是个**空目录** —— 看起来挂了，其实什么都没有喵

**④ 官方 Launcher 为什么没问题喵**
它是在**自己的 namespace** 里挂的 `/proc`，而终端 App 在**另一个 namespace** ——
两边天然隔离，所以终端侧看到的是"没挂载"，需要自己再挂一次喵。

### 修复清单

| 位置 | 改动 |
|---|---|
| `assets/bin_<arch>/kali` | KernelSU 分支 `SU2="$SU1 -c"`（不切 ns，保留 `-c`） |
| `ChrootManager.ensureProc()` | 用 **busybox_nh** 挂 `/proc`（toybox 会静默失败） |
| `ChrootManager.isMounted()` | 额外要求 `/proc` 里**真的有条目** |
| `NeoTermActivity.maybeMountChroot()` | `ensureProc()` 必须**先于** `isMounted()` 判断（否则死循环） |

### 验证
```
App ns 内 /proc 条目: 1080
claude = [Error: Input must be provided ...]   ← 真正启动了，等输入 ✓
```
对比修改前：
```
claude = [Error: Can't access working directory /root/projects ...] ✗
```

### Release 构建
`buildTypes.release` 现在用 NetHunter 官方 keystore 签名
（`nethunter-debug.jks` / `nethunter`），`minifyEnabled = false`
（反射路径不能混淆）喵。
`build_nhterm.sh` 同时产出 debug + release 两个 APK 喵。

GitHub Release：https://github.com/Gavin-crazyCoding/NetHunter-Terminal-Glass/releases/tag/v1.0.0-glass
