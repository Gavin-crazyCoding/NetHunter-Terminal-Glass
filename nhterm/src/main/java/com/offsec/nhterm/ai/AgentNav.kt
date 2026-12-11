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

  /**
   * 页面别名表喵。
   *
   * 用户/模型说「背景设置」时，得能找到 appearance 页喵。
   * 这里把常见说法都映射到 key 上喵。
   */
  private val ALIASES: Map<String, String> = mapOf(
    // 外观类喵
    "背景" to "appearance", "背景设置" to "appearance", "背景图" to "appearance",
    "主题" to "appearance", "皮肤" to "appearance", "外观" to "appearance",
    "字体" to "appearance", "字号" to "appearance", "颜色" to "color_scheme",
    "配色" to "color_scheme", "配色方案" to "color_scheme",
    "玻璃" to "appearance", "透明" to "appearance", "透明度" to "appearance",
    "自定义" to "customize", "界面" to "ui_settings", "界面设置" to "ui_settings",
    // 设置类喵
    "设置" to "settings", "通用" to "general_settings", "通用设置" to "general_settings",
    "包管理" to "package_manager", "关于" to "about",
    // Kali 类喵
    "容器" to "chroot", "kali" to "chroot", "chroot" to "chroot", "挂载" to "chroot",
    "服务" to "services", "命令" to "commands",
    // 硬件类喵
    "蓝牙" to "ble_scan", "nfc" to "nfc_tools", "红外" to "ir_remote",
    "遥控" to "ir_remote", "二维码" to "qr_tools", "扫网" to "lan_scan",
    "网络" to "net_diag", "字典" to "wordlist",
    // 核心喵
    "终端" to "terminal", "首页" to "terminal", "主页" to "terminal",
    "编辑器" to "editor", "文件" to "chroot_browser",
  )

  /** 按 key 找页面喵 */
  fun find(key: String): Page? {
    val k = key.trim().lowercase()

    // 1) 直接 key 精确匹配喵
    ALL.firstOrNull { it.key == k }?.let { return it }
    // 2) 忽略下划线喵
    ALL.firstOrNull { it.key.replace("_", "") == k.replace("_", "") }?.let { return it }
    // 3) 中文/英文名匹配喵
    ALL.firstOrNull { it.labelZh == key.trim() || it.labelEn.equals(key.trim(), ignoreCase = true) }
      ?.let { return it }
    // 4) 别名表喵
    ALIASES[k]?.let { alias ->
      ALL.firstOrNull { it.key == alias }?.let { return it }
    }
    // 5) 模糊包含（别名）喵
    ALIASES.entries.firstOrNull { k.contains(it.key) || it.key.contains(k) }?.let { e ->
      ALL.firstOrNull { it.key == e.value }?.let { return it }
    }
    // 6) 模糊包含（页面名）喵
    return ALL.firstOrNull {
      it.labelZh.contains(key.trim()) || key.trim().contains(it.labelZh)
    }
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
