package com.offsec.nhterm.ai

/**
 * App 页面导航表喵。
 *
 * 为什么单独一张表喵：
 *   AI Agent 要能「打开某个页面」，
 *   但模型不可能自己知道 `com.offsec.nhterm.dolphy.bt.BleScanActivity`
 *   这种东西喵。所以这里维护一份 key → 类名 + 中文名 的映射，
 *   Agent 只看到 key 和中文名，由我们负责解析成真实 Intent 喵。
 *
 * 加新页面时只改这里一处喵。
 */
object AgentNav {

  /** 一个可打开的页面喵 */
  data class Page(
    /** 稳定的 key（模型用这个）喵 */
    val key: String,
    /** 中文名喵 */
    val labelZh: String,
    /** 英文名喵 */
    val labelEn: String,
    /** 全限定类名喵 */
    val className: String,
    /** 分组，方便模型按类找喵 */
    val group: String,
  )

  /**
   * 全部页面喵（48 个）喵。
   */
  val ALL: List<Page> = listOf(
    // ---- 终端本体喵 ----
    Page("terminal", "终端", "Terminal", "com.offsec.nhterm.ui.term.NeoTermActivity", "核心"),
    Page("splash", "启动动画", "Splash", "com.offsec.nhterm.dolphy.SplashActivity", "核心"),

    // ---- Kali / NetHunter 喵 ----
    Page("nh_center", "NetHunter 中心", "NetHunter Center", "com.offsec.nhterm.ui.nh.NhCenterActivity", "Kali"),
    Page("chroot", "Kali 容器", "Kali Container", "com.offsec.nhterm.ui.nh.NhChrootActivity", "Kali"),
    Page("services", "Kali 服务", "Kali Services", "com.offsec.nhterm.ui.nh.NhServicesActivity", "Kali"),
    Page("commands", "自定义命令", "Custom Commands", "com.offsec.nhterm.ui.nh.NhCommandsActivity", "Kali"),
    Page("nh_tool", "NetHunter 工具", "NetHunter Tools", "com.offsec.nhterm.ui.nh.NhToolActivity", "Kali"),

    // ---- Dolphy 硬件喵 ----
    Page("dolphy_center", "Dolphy 中心", "Dolphy Center", "com.offsec.nhterm.dolphy.DolphyCenterActivity", "Dolphy"),
    Page("nfc_tools", "NFC 工具", "NFC Tools", "com.offsec.nhterm.dolphy.nfc.NfcToolsActivity", "NFC"),
    Page("nfc_card_db", "NFC 卡片库", "NFC Card DB", "com.offsec.nhterm.dolphy.nfc.NfcCardDbActivity", "NFC"),
    Page("nfc_write", "NFC 写卡", "NFC Write", "com.offsec.nhterm.dolphy.nfc.NfcWriteActivity", "NFC"),

    Page("ble_scan", "蓝牙扫描", "BLE Scan", "com.offsec.nhterm.dolphy.bt.BleScanActivity", "蓝牙"),
    Page("ble_spam", "蓝牙广播洪泛", "BLE Spam", "com.offsec.nhterm.dolphy.bt.BleSpamActivity", "蓝牙"),
    Page("spam_control", "广播控制", "Spam Control", "com.offsec.nhterm.dolphy.bt.SpamControlActivity", "蓝牙"),
    Page("bt_jammer", "蓝牙干扰", "BT Jammer", "com.offsec.nhterm.dolphy.bt.BtJammerActivity", "蓝牙"),
    Page("oui_lookup", "OUI 查询", "OUI Lookup", "com.offsec.nhterm.dolphy.bt.OuiLookupActivity", "蓝牙"),
    Page("audio_scan", "音频扫描", "Audio Scan", "com.offsec.nhterm.dolphy.bt.AudioScanActivity", "蓝牙"),
    Page("bt_audio_stress", "蓝牙音频压测", "BT Audio Stress", "com.offsec.nhterm.dolphy.bt.BtAudioStressActivity", "蓝牙"),

    Page("ir_remote", "红外遥控", "IR Remote", "com.offsec.nhterm.dolphy.ir.IrRemoteActivity", "红外"),
    Page("ir_library", "红外码库", "IR Library", "com.offsec.nhterm.dolphy.ir.IrLibraryActivity", "红外"),
    Page("ir_favorites", "红外收藏", "IR Favorites", "com.offsec.nhterm.dolphy.ir.IrFavoritesActivity", "红外"),
    Page("ir_storm", "红外洪泛", "IR Storm", "com.offsec.nhterm.dolphy.ir.IrStormActivity", "红外"),

    Page("net_diag", "网络诊断", "Net Diag", "com.offsec.nhterm.dolphy.net.NetDiagActivity", "网络"),
    Page("lan_scan", "局域网扫描", "LAN Scan", "com.offsec.nhterm.dolphy.net.LanScanActivity", "网络"),
    Page("cam_scan", "摄像头扫描", "Cam Scan", "com.offsec.nhterm.dolphy.net.CamScanActivity", "网络"),
    Page("tv_cast", "投屏检测", "TV Cast", "com.offsec.nhterm.dolphy.net.TvCastActivity", "网络"),
    Page("brute_force", "弱口令爆破", "Brute Force", "com.offsec.nhterm.dolphy.net.BruteForceActivity", "网络"),
    Page("nrf_scan", "2.4G 扫描", "NRF Scan", "com.offsec.nhterm.dolphy.net.NrfScanActivity", "网络"),
    Page("router_tools", "路由器工具", "Router Tools", "com.offsec.nhterm.dolphy.net.RouterToolsActivity", "网络"),
    Page("wifi_print", "WiFi 打印机", "WiFi Print", "com.offsec.nhterm.dolphy.net.WifiPrintActivity", "网络"),

    Page("qr_tools", "二维码工具", "QR Tools", "com.offsec.nhterm.dolphy.qr.QrToolsActivity", "工具"),
    Page("qr_spoof", "二维码伪装", "QR Spoof", "com.offsec.nhterm.dolphy.tools.QrSpoofActivity", "工具"),
    Page("wordlist", "字典生成", "Wordlist", "com.offsec.nhterm.dolphy.wordlist.WordlistActivity", "工具"),
    Page("hid_keyboard", "HID 键盘", "HID Keyboard", "com.offsec.nhterm.dolphy.hid.HidKeyboardActivity", "工具"),
    Page("bad_usb", "BadUSB", "BadUSB", "com.offsec.nhterm.dolphy.tools.BadUsbActivity", "工具"),
    Page("sys_info", "系统信息", "Sys Info", "com.offsec.nhterm.dolphy.tools.SysInfoActivity", "工具"),
    Page("scooter_hack", "滑板车破解", "Scooter Hack", "com.offsec.nhterm.dolphy.tools.ScooterHackActivity", "工具"),
    Page("plugin_hub", "插件中心", "Plugin Hub", "com.offsec.nhterm.dolphy.plugin.PluginHubActivity", "工具"),
    Page("plugin_security", "插件安全", "Plugin Security", "com.offsec.nhterm.dolphy.plugin.PluginSecurityActivity", "工具"),

    Page("ai_module", "AI 模块", "AI Module", "com.offsec.nhterm.dolphy.ai.AiModuleActivity", "AI"),
    Page("dolphy_chat", "Dolphy 对话", "Dolphy Chat", "com.offsec.nhterm.dolphy.chat.DolphyChatActivity", "AI"),

    // ---- 设置与外观喵 ----
    Page("settings", "设置", "Settings", "com.offsec.nhterm.ui.settings.SettingActivity", "设置"),
    Page("general_settings", "通用设置", "General Settings", "com.offsec.nhterm.ui.settings.GeneralSettingsActivity", "设置"),
    Page("ui_settings", "界面设置", "UI Settings", "com.offsec.nhterm.ui.settings.UISettingsActivity", "设置"),
    Page("appearance", "外观设置", "Appearance", "com.offsec.nhterm.ui.settings.AppearanceSettingsActivity", "设置"),
    Page("customize", "自定义", "Customize", "com.offsec.nhterm.ui.customize.CustomizeActivity", "设置"),
    Page("color_scheme", "配色方案", "Color Scheme", "com.offsec.nhterm.ui.customize.ColorSchemeActivity", "设置"),
    Page("package_manager", "包管理", "Package Manager", "com.offsec.nhterm.ui.pm.PackageManagerActivity", "设置"),
    Page("about", "关于", "About", "com.offsec.nhterm.ui.other.AboutActivity", "设置"),
    Page("editor", "代码编辑器", "Editor", "com.offsec.nhterm.ui.editor.EditorActivity", "设置"),
    Page("chroot_browser", "chroot 文件浏览", "Chroot Browser", "com.offsec.nhterm.ui.editor.ChrootBrowserActivity", "设置"),
  )

  /** 按 key 找页面喵 */
  fun find(key: String): Page? {
    val k = key.trim().lowercase()
    return ALL.firstOrNull { it.key == k }
      ?: ALL.firstOrNull { it.key.replace("_", "") == k.replace("_", "") }
  }

  /** 给模型看的页面清单喵 */
  fun describe(): String = buildString {
    appendLine("可用页面（key — 中文名）：")
    ALL.groupBy { it.group }.forEach { (group, pages) ->
      appendLine("[$group]")
      pages.forEach { appendLine("  ${it.key} — ${it.labelZh}") }
    }
  }
}
