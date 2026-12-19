# Dolphy 硬件能力

> 负责：`dolphy/`（页面层，View 体系重写）、`dolphy_core/`（从 Dolphy 移植的核心逻辑）、`dolphy/GlassUi.kt`（页面构建器）。

## 一、入口

`dolphy/DolphyCenterActivity` 把模块按类别收拢：
NFC/RFID、红外、蓝牙、网络、工具、插件与系统。
`dolphy/SplashActivity` + `dolphy/IconRainView` 提供图标雨开场动画。

## 二、NFC / RFID

### 页面

| 页面 | 作用 |
|---|---|
| `NfcToolsActivity` | 监听标签、解析并展示 UID/技术/NDEF/NTAG/EMV/卡库匹配 |
| `NfcCardDbActivity` | 卡数据库（assets/nfc/cards.json，90 张参考卡），可按名称/分类/ATQA/SAK/AID 搜索 |
| `NfcWriteActivity` | 写入 NDEF 文本/URI，或擦除标签；`enableForegroundDispatch` 前台优先 |
| `CardCatalog` | 卡数据模型与加载 |

### 核心

| 文件 | 作用 |
|---|---|
| `dolphy_core/nfc/NfcTagAnalyzer` | 标签分析（UID/技术/NDEF/NTAG/EMV/卡库） |
| `dolphy_core/nfc/NdefParsing.kt` | NDEF 解析 |
| `dolphy_core/nfc/NfcNdefWriter.kt` | NDEF 写入 |
| `dolphy_core/nfc/NfcNdefPayloads.kt` | 预置 NDEF 负载 |
| `dolphy_core/nfc/NfcType4HostApduService.kt` | Type 4 卡模拟（HostApduService） |
| `dolphy_core/nfc/NfcTagEmulationStore.kt` | 模拟标签存储 |
| `dolphy_core/nfc/NfcTrolls.kt` | NFC 小把戏/彩蛋负载 |
| `dolphy_core/nfc/RootNfcHelper.kt` | root 辅助（NFC 状态/超时） |
| `dolphy_core/nfc/NfcAudioSpoofState.kt` | 音频欺骗状态 |
| `dolphy_core/nfc/NfcHaptics.kt` | 成功震动反馈 |
| `dolphy_core/nfc/NfcHex.kt` | 十六进制转换 |
| `dolphy_core/nfc/db/NfcScanEntity.kt` | 扫描记录实体 |

> 注意：`NfcTagAnalyzer.kt` 原为 Windows-1251 俄文编码，已转 UTF-8（否则编译器按 UTF-8 读会报错）。

## 三、红外（IR）

| 页面/引擎 | 作用 |
|---|---|
| `IrRemoteActivity` | 红外遥控：NEC 格式输入（地址 2 字节 + 命令 1 字节）、发射 |
| `IrLibraryActivity` | 浏览 assets 里的 Flipper / tv_best_remotes / ir_jammer 码库 |
| `IrFavoritesActivity` | 收藏 |
| `IrStormActivity` / `IrStormEngine` | 连续发射 1100 条红外命令（8ms 间隔）干扰附近设备 |
| `dolphy_core/IrPackStore.kt` | 红外码库存储（避免整棵 Flipper-IRDB 打进 APK） |
| `dolphy_core/UsbIrManager.kt` | USB 红外设备管理（595 行） |

设备无红外硬件时页面会明确显示「硬件不可用」，但保留发射能力。

## 四、蓝牙 / BLE

| 页面 | 作用 |
|---|---|
| `BleScanActivity` + `BleScanner` | BLE 扫描：名称/地址/RSSI/可连接/Fast Pair |
| `SpamControlActivity` | 完整 BLE Spam 控制：各 Spammer 独立开始/停止 |
| `BleSpamActivity` + `BleSpamEngine` | 5 种模式：Fast Pair、Continuity、Swift Pair、Easy Setup、全部轮播 |
| `BtJammerActivity` | 蓝牙干扰器（RFCOMM/SDP/GATT 连接轰炸） |
| `AudioScanActivity` | 蓝牙音频（A2DP/HFP）连接与录音 |
| `BtAudioStressActivity` | 音频压力测试 |
| `OuiLookupActivity` | 输入 MAC 查厂商（`dolphy_core/ble/smarthome/BleVendorDb`，读 `ble/nmap-mac-prefixes.txt`） |
| `HidKeyboardActivity` | HID 键盘（走 NetHunter 的 hid-keyboard 工具） |

### 核心（`dolphy_core/`）

| 文件 | 作用 |
|---|---|
| `Spammer.kt` | 攻击接口（start/stop） |
| `FastPairSpam.kt` / `FastPairSingleSpam.kt` | Fast Pair 广播包轰炸 |
| `ContinuitySpam.kt` / `ContinuitySingleSpam.kt` | Apple Continuity 广播 |
| `SwiftPairSpam.kt` / `SwiftPairSingleSpam.kt` | Microsoft Swift Pair |
| `EasySetupSpam.kt` / `EasySetupSingleSpam.kt` | 设备配网广播 |
| `VivoSpam.kt` / `VivoSingleSpam.kt` | vivo 快连 |
| `XiaomiQuickConnect.kt` | 小米快连 |
| `BluetoothPhantomSpammer.kt` | 幽灵设备广播 |
| `BluetoothAdvertiser.kt` | 广播发送器 |
| `BluetoothJammerEngine.kt` | 干扰引擎 |
| `BleSpamRuntime.kt` | 运行时统计桩 |
| `bluetooth/whisperpair/FastPairExploit.kt` (1801 行) | Fast Pair 漏洞利用 |
| `bluetooth/whisperpair/DolphyPairExploit.kt` | 配对利用 |
| `bluetooth/whisperpair/TwsHijackEngine.kt` | TWS 劫持 |
| `bluetooth/whisperpair/Scanner.kt` | WhisperPair 扫描 |
| `bluetooth/whisperpair/VulnerabilityTester.kt` | 漏洞测试 |
| `bluetooth/whisperpair/BluetoothAudioManager.kt` (1049 行) | 蓝牙音频管理 |

## 五、HID

| 文件 | 作用 |
|---|---|
| `hid/HidController.kt` | HID 控制器接口 |
| `hid/RootHidController.kt` | root 方式（NetHunter hid 工具） |
| `hid/UsbHostHidController.kt` | USB Host 方式 |
| `hid/Connection.kt` | 连接封装 |
| `hid/DuckyUtils.kt` | Ducky 脚本解析（`Delay` 等指令） |
| `hid/ComboDescriptor.kt` | 组合键描述符 |
| `hid/HidUsageActions.kt` | HID 用法动作 |
| `hid/KeyCodes.kt` | 键码表 |

## 六、网络

| 页面 | 作用 |
|---|---|
| `NetDiagActivity` | Ping / 端口探测 / DNS / traceroute |
| `LanScanActivity` | 网段识别 + 并发 ping 存活主机 + 常见摄像头端口 |
| `CamScanActivity` + `CameraNetworkScanner` | ONVIF WS-Discovery + 端口探测 |
| `MyCamEngine` | 摄像头 HTTP 接口登录（admin/admin 等）与 MJPEG 流抓取 |
| `TvCastActivity` | SSDP 发现 Chromecast / Smart TV / UPnP |
| `NrfScanActivity` + `NrfScannerViewModel` | NRF24 扫描（需 USB 串口 + nrf 工具） |
| `WifiPrintActivity` | TCP 9100 向网络打印机发送文本 |
| `RouterToolsActivity` | 路由器默认凭证（`assets/routers/*.json`，缺失时内置兜底） |
| `BruteForceActivity` | 在 Kali 里调用 aircrack-ng / hydra 做密码强度测试 |
| `dolphy_core/network/WordlistGenerator.kt` | 掩码生成候选词表 |

## 七、工具与其它

| 页面/文件 | 作用 |
|---|---|
| `QrCode.kt` (433 行) | 零依赖 QR 生成器（Byte 模式，版本 1–10） |
| `QrToolsActivity` | 生成二维码并保存 |
| `QrSpoofActivity` | 二维码伪装 |
| `WordlistActivity` + `WordlistGenerator` | 词表配方生成、预览前 50 条、保存到 /sdcard |
| `BadUsbActivity` | BadUSB 脚本库（assets/bad_usb_scripts） |
| `ScooterHackActivity` + `scooter/` | 滑板车 GATT 协议与破解 |
| `SysInfoActivity` | 系统信息 |
| `DolphyCenterActivity` / `GlassUi` | 入口页与通用玻璃页面构建器 |
| `dolphy/plugin/` | 插件中心（.dolphyplugin zip 导入） |
| `dolphy/chat/` / `dolphy/ai/` | 聊天/AI 模块占位页 |
| `dolphy_core/Dolphy.kt` | 状态统计（计数、连续天数、海豚名等） |
| `dolphy_core/RootUtils.kt` | root 方式枚举与检测 |
| `dolphy_core/Helper.kt` / `HexUtils.kt` | 工具函数 |

## 八、资源目录

| 目录 | 内容 |
|---|---|
| `assets/nfc/cards.json` | NFC 卡数据库（90 张） |
| `assets/ir_jammer/IRjammer.ir` | 红外干扰码 |
| `assets/tv_best_remotes/` | 电视遥控码库（14MB，页面按需读目录） |
| `assets/bad_usb_scripts/` | BadUSB 脚本 |
| `assets/qr_spoofer/` | 二维码伪装音频/素材 |
| `assets/routers/` | 路由器默认凭证 JSON |
| `assets/ble/nmap-mac-prefixes.txt` | OUI → 厂商库 |
| `assets/flipperzero-firmware-dev/`、`assets/flipper_icons/`、`assets/dolphin/` | **已删除**：无任何代码引用（v2026.7.9 后清理，省 7MB） |
