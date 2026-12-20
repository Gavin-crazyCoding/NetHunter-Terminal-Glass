package com.offsec.nhterm.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * AI Agent 的工具注册表喵。
 *
 * 设计目标喵：
 *   把整个 App 的能力（chroot 管理、服务控制、工具库、会话、
 *   文件浏览、页面跳转、硬件模块…）统统声明成**标准 OpenAI function
 *   calling 工具**，模型就能自己决定调哪个、传什么参数喵。
 *
 * 为什么用声明式而不是硬编码 if-else 喵：
 *   能力会一直加（现在 48 个页面、十几个核心类），
 *   硬编码会让 Agent 逻辑变成一团面条喵。
 *   声明成数据之后，加能力 = 往列表里加一条喵。
 */
object AgentToolRegistry {

  /** 工具参数类型喵 */
  enum class ParamType(val json: String) {
    STRING("string"),
    INTEGER("integer"),
    BOOLEAN("boolean"),
    ENUM("string"),
  }

  /** 一个参数喵 */
  data class Param(
    val name: String,
    val type: ParamType,
    val description: String,
    val required: Boolean = true,
    /** ENUM 用喵 */
    val choices: List<String> = emptyList(),
    val default: String? = null,
  )

  /** 一个工具喵 */
  data class Tool(
    /** 函数名（模型看到的）喵 */
    val name: String,
    /** 给模型看的说明 —— 写得越清楚，模型用得越准喵 */
    val description: String,
    val params: List<Param> = emptyList(),
    /** 分组，用于 UI 展示和权限控制喵 */
    val group: Group,
  )

  /** 工具分组喵 */
  enum class Group(val labelZh: String, val labelEn: String) {
    CHROOT("Kali 容器", "Kali Container"),
    SERVICE("服务管理", "Services"),
    SESSION("终端会话", "Sessions"),
    TOOLKIT("工具库", "Toolkit"),
    FILE("文件浏览", "Files"),
    NAVIGATE("页面跳转", "Navigation"),
    HARDWARE("硬件模块", "Hardware"),
    SYSTEM("系统信息", "System"),
    SETTINGS("外观与设置", "Appearance & Settings"),
    PLUGIN("插件", "Plugins"),
  }

  /**
   * 全部工具喵。
   *
   * 说明写法有讲究喵：
   *   description 要写「什么时候该用它」，
   *   而不是只写「它做什么」——模型靠这个判断要不要调用喵。
   */
  val ALL: List<Tool> = listOf(

    // ==================== Kali 容器喵 ====================
    Tool("chroot_status", "查 Kali chroot 挂载健康状态（每个挂载点是否正常）。用户问「Kali 能不能用」「为什么跑不了命令」时先调它。", group = Group.CHROOT),
    Tool("chroot_heal", "一键自愈 Kali 挂载：重挂 /proc、/dev/pts、sdcard 等。修复「claude 报 Path /root does not exist」「终端空白」。", group = Group.CHROOT),
    Tool("chroot_mount", "完整挂载 Kali chroot。用户说「挂载 Kali」「启动容器」时用。", group = Group.CHROOT),
    Tool("chroot_unmount", "卸载 Kali chroot（会中断所有 Kali 会话）。", group = Group.CHROOT),
    Tool("chroot_backup", "把整个 Kali chroot 打包成 tar.xz 到 /sdcard。耗时几分钟。", group = Group.CHROOT),
    Tool("chroot_find", "查找设备上所有 Kali chroot 目录。", group = Group.CHROOT),

    // ==================== 服务喵 ====================
    Tool("service_list", "列出 chroot 里已安装的 Kali 服务及运行状态。", group = Group.SERVICE),
    Tool("service_control", "启动/停止/重启 Kali 服务。", params = listOf(
      Param("name", ParamType.STRING, "服务名：ssh/apache2/postgresql/mariadb/tor/openvpn/dnsmasq/bluetooth/cron"),
      Param("action", ParamType.ENUM, "操作", choices = listOf("start","stop","restart"))), group = Group.SERVICE),
    Tool("service_custom_list", "列出用户自定义的服务（名称/描述/启停命令/是否开机启动）。", group = Group.SERVICE),
    Tool("service_custom_edit", "新增或修改一个自定义服务。不传 id 为新增。", params = listOf(
      Param("id", ParamType.INTEGER, "服务 id（改已有项时传，新增不传）", required = false),
      Param("name", ParamType.STRING, "服务名"),
      Param("description", ParamType.STRING, "描述", required = false, default = ""),
      Param("start", ParamType.STRING, "启动命令"),
      Param("stop", ParamType.STRING, "停止命令", required = false, default = ""),
      Param("run_on_start", ParamType.BOOLEAN, "挂载后自动启动", required = false, default = "false")), group = Group.SERVICE),
    Tool("service_custom_delete", "删除一个自定义服务。", params = listOf(
      Param("id", ParamType.INTEGER, "服务 id")), group = Group.SERVICE),
    Tool("command_list", "列出自定义命令（chroot 或 Android 执行）。", group = Group.SERVICE),
    Tool("command_run", "运行一条自定义命令（按 id）。", params = listOf(
      Param("id", ParamType.INTEGER, "命令 id")), group = Group.SERVICE),
    Tool("command_edit", "新增或修改一条自定义命令。不传 id 为新增。", params = listOf(
      Param("id", ParamType.INTEGER, "命令 id（改已有项时传）", required = false),
      Param("command", ParamType.STRING, "命令内容"),
      Param("send_to", ParamType.ENUM, "在哪执行", choices = listOf("kali", "android"), required = false, default = "kali"),
      Param("run_on_start", ParamType.BOOLEAN, "挂载后自动运行", required = false, default = "false"),
      Param("as_root", ParamType.BOOLEAN, "以 root 执行", required = false, default = "true")), group = Group.SERVICE),
    Tool("command_delete", "删除一条自定义命令。", params = listOf(
      Param("id", ParamType.INTEGER, "命令 id")), group = Group.SERVICE),

    // ==================== 会话喵 ====================
    Tool("session_list", "列出所有终端会话及状态。", group = Group.SESSION),
    Tool("session_new", "新建终端会话。", params = listOf(
      Param("type", ParamType.ENUM, "类型", choices = listOf("kali","android","root"), default = "kali")), group = Group.SESSION),
    Tool("shell_exec", "**在 Kali chroot 里执行任意 Linux 命令**。ls/cat/nmap/apt/grep/systemctl/ps 全都走这个。这是最常用的工具。", params = listOf(
      Param("command", ParamType.STRING, "要执行的命令，例如 'ls -la /root'"),
      Param("timeout", ParamType.INTEGER, "超时秒数，默认 30", required = false, default = "30")), group = Group.SESSION),

    // ==================== 工具库喵 ====================
    Tool("toolkit_list", "列出 App 内置图形化工具（WPS攻击/蓝牙/网络扫描/MAC修改/反向Shell）及所需参数。", group = Group.TOOLKIT),
    Tool("toolkit_run", "运行一个图形化工具。先用 toolkit_list 查需要哪些参数。", params = listOf(
      Param("tool_id", ParamType.STRING, "工具 id"),
      Param("args_json", ParamType.STRING, "参数 JSON，如 {\"iface\":\"wlan0\"}", required = false, default = "{}")), group = Group.TOOLKIT),
    Tool("history_search", "搜索 Kali 命令历史。用户问「上次那个命令」时用。", params = listOf(
      Param("query", ParamType.STRING, "关键词，留空返回最近命令", required = false, default = "")), group = Group.TOOLKIT),
    Tool("toolkit_favourite", "收藏/取消收藏一个工具，或列出收藏与最近使用。", params = listOf(
      Param("action", ParamType.ENUM, "操作", choices = listOf("list", "add", "remove", "recent"), default = "list"),
      Param("name", ParamType.STRING, "工具名（add/remove 时必填）", required = false, default = "")), group = Group.TOOLKIT),
    Tool("rrecv_control", "控制反弹 Shell 接收端（rrecv）：start / stop / status / payload。", params = listOf(
      Param("action", ParamType.ENUM, "操作", choices = listOf("start", "stop", "status", "payload"), default = "status"),
      Param("port", ParamType.INTEGER, "监听端口，默认 4444", required = false, default = "4444"),
      Param("host", ParamType.STRING, "payload 用的目标主机", required = false, default = ""),
      Param("style", ParamType.STRING, "payload 风格 bash/python/perl", required = false, default = "bash")), group = Group.TOOLKIT),

    // ==================== 文件喵 ====================
    Tool("fs_list", "列出 chroot 内目录内容。", params = listOf(
      Param("path", ParamType.STRING, "目录路径，默认 /root", required = false, default = "/root")), group = Group.FILE),
    Tool("fs_read", "读 chroot 内文本文件（最多 8000 字符）。", params = listOf(
      Param("path", ParamType.STRING, "文件路径"),
      Param("max_chars", ParamType.INTEGER, "最多读多少字符", required = false, default = "8000")), group = Group.FILE),
    Tool("fs_write", "写入 chroot 内文件（覆盖，自动建目录）。写系统目录需确认。", params = listOf(
      Param("path", ParamType.STRING, "文件路径"),
      Param("content", ParamType.STRING, "要写入的内容")), group = Group.FILE),
    Tool("fs_append", "往 chroot 内文件末尾追加内容。改配置、加记录时比 fs_write 安全。", params = listOf(
      Param("path", ParamType.STRING, "文件路径"),
      Param("content", ParamType.STRING, "要追加的内容")), group = Group.FILE),
    Tool("fs_copy", "复制 chroot 内文件。", params = listOf(
      Param("from", ParamType.STRING, "源路径"), Param("to", ParamType.STRING, "目标路径")), group = Group.FILE),
    Tool("fs_move", "移动或重命名 chroot 内文件。", params = listOf(
      Param("from", ParamType.STRING, "源路径"), Param("to", ParamType.STRING, "目标路径")), group = Group.FILE),
    Tool("fs_delete", "删除 chroot 内文件或目录（需确认）。", params = listOf(
      Param("path", ParamType.STRING, "要删除的路径")), group = Group.FILE),
    Tool("fs_search", "在 chroot 目录里按文件名递归搜索。", params = listOf(
      Param("query", ParamType.STRING, "文件名关键词"),
      Param("dir", ParamType.STRING, "搜索起始目录，默认 /root", required = false, default = "/root")), group = Group.FILE),
    Tool("fs_mkdir", "在 chroot 内创建目录。", params = listOf(
      Param("path", ParamType.STRING, "目录路径")), group = Group.FILE),
    Tool("fs_stat", "查 chroot 内文件/目录的详细信息（大小、权限、修改时间）。", params = listOf(
      Param("path", ParamType.STRING, "路径")), group = Group.FILE),
    Tool("fs_chmod", "改 chroot 内文件权限。", params = listOf(
      Param("path", ParamType.STRING, "路径"),
      Param("mode", ParamType.STRING, "八进制权限，如 755")), group = Group.FILE),

    // ==================== 导航喵 ====================
    Tool("nav_list", "列出 App 里所有可打开页面（48 个），含中文名和 key。", group = Group.NAVIGATE),
    Tool("open_page", "**打开 App 内页面 —— 这是「带用户去某个功能」的唯一方式，必须真调用。** 支持中文别名：背景设置/主题/外观→appearance，蓝牙→ble_scan，红外→ir_remote，NFC→nfc_tools，设置→settings。", params = listOf(
      Param("page", ParamType.STRING, "页面 key 或中文别名")), group = Group.NAVIGATE),
    Tool("open_url", "用浏览器打开网址。", params = listOf(
      Param("url", ParamType.STRING, "完整 URL")), group = Group.NAVIGATE),

    // ==================== 外观设置（真正能改）喵 ====================
    Tool("appearance_get", "读当前外观：界面风格、侧栏不透明度、图标大小、条目高度、字号、主题、语言。", group = Group.SETTINGS),
    Tool("appearance_set", "**真正修改外观并立即生效。** 用户说「背景压暗」「图标大点」「字小点」时用它，只传要改的项。", params = listOf(
      Param("alpha", ParamType.INTEGER, "不透明度 15-100，越小越透明", required = false),
      Param("icon_dp", ParamType.INTEGER, "图标大小 dp 18-48", required = false),
      Param("item_height", ParamType.INTEGER, "条目高度 dp 56-112", required = false),
      Param("text_size", ParamType.INTEGER, "字号 sp 11-20", required = false),
      Param("theme", ParamType.ENUM, "界面风格", choices = listOf("glass","classic"), required = false),
      Param("lang", ParamType.ENUM, "界面语言", choices = listOf("zh","en"), required = false)), group = Group.SETTINGS),
    Tool("appearance_reset", "外观恢复默认。", group = Group.SETTINGS),
    Tool("settings_get", "**读取任意设置**。传 key 读单个（如 neoterm_general_bell / ui_theme / page_bg_blur）；不传 key 返回全部设置。改设置前先用它看当前值。", params = listOf(
      Param("key", ParamType.STRING, "设置键，省略则读全部", required = false, default = "")), group = Group.SETTINGS),
    Tool("settings_schema", "列出**所有可改设置项**：键、类型（bool/int/string/enum）、中文名、范围、可选值。不知道有哪些设置就先调它。", group = Group.SETTINGS),
    Tool("settings_set", "**修改任意设置并立即生效。** 覆盖终端（响铃/震动/Shell/初始命令/自动补全/音量键/退格映射/字号/字体/配色）、界面（全屏/工具栏/扩展键）、外观（侧栏/页面/背景/主题）、容器挂载策略、AI 开关等。", params = listOf(
      Param("key", ParamType.STRING, "设置键，先用 settings_schema 查"),
      Param("value", ParamType.STRING, "新值：bool 用 true/false，int 用数字，enum 用可选值")), group = Group.SETTINGS),
    Tool("settings_reset", "全部设置恢复默认（终端偏好 + 外观 + 背景）。", group = Group.SETTINGS),
    Tool("ai_config_set", "修改 AI 配置（服务商 base_url / 模型 model / 悬浮球 / Agent 开关 / 危险确认）。改 API 密钥请用 ai_api_key_set（单独工具，密钥不会回显）。", params = listOf(
      Param("base_url", ParamType.STRING, "OpenAI 兼容接口地址", required = false),
      Param("model", ParamType.STRING, "模型名", required = false),
      Param("bubble_enabled", ParamType.BOOLEAN, "悬浮球显示", required = false),
      Param("agent_enabled", ParamType.BOOLEAN, "Agent 总开关", required = false),
      Param("confirm_dangerous", ParamType.BOOLEAN, "危险操作二次确认", required = false),
      Param("preset", ParamType.STRING, "套用预设 id：whitegavin/openai/deepseek/custom", required = false)), group = Group.SETTINGS),
    Tool("ai_api_key_set", "设置 AI 的 API 密钥（写入后不回显、不进入聊天记录）。", params = listOf(
      Param("key", ParamType.STRING, "新的 API 密钥")), group = Group.SETTINGS),
    Tool("theme_toggle", "液态玻璃 ↔ 经典 NetHunter 界面切换。", group = Group.SETTINGS),
    Tool("lang_toggle", "中文 ↔ 英文界面切换。", group = Group.SETTINGS),
    Tool("color_scheme_list", "列出所有终端配色方案。", group = Group.SETTINGS),
    Tool("color_scheme_apply", "应用终端配色方案。", params = listOf(
      Param("name", ParamType.STRING, "配色方案名")), group = Group.SETTINGS),
    Tool("font_size_set", "设置终端字号。", params = listOf(
      Param("size", ParamType.INTEGER, "字号 sp，8-32")), group = Group.SETTINGS),

    // ==================== 硬件喵 ====================
    Tool("hw_status", "查 NFC/红外/蓝牙/WiFi 是否可用。", group = Group.HARDWARE),
    Tool("nfc_read", "打开 NFC 读卡页面等待贴卡。", group = Group.HARDWARE),
    Tool("ir_send", "用红外发射器发码。", params = listOf(
      Param("frequency", ParamType.INTEGER, "载波 Hz，常见 38000", default = "38000"),
      Param("pattern", ParamType.STRING, "微秒时序，如 9000,4500,560,560")), group = Group.HARDWARE),
    Tool("device_status", "查电量、充电状态、内存、存储空间。", group = Group.HARDWARE),

    // ==================== 系统集成喵 ====================
    Tool("sys_info", "App 与设备信息：版本、Android、ABI、root 状态、chroot 路径、语言。", group = Group.SYSTEM),
    Tool("sys_reboot", "重启 Kali 环境（杀 chroot 进程再重挂），会中断所有会话。", group = Group.SYSTEM),
    Tool("clipboard_read", "读手机剪贴板。", group = Group.SYSTEM),
    Tool("clipboard_write", "写手机剪贴板。", params = listOf(
      Param("text", ParamType.STRING, "要写入的文本")), group = Group.SYSTEM),
    Tool("speak", "用 TTS 朗读文字。", params = listOf(
      Param("text", ParamType.STRING, "要朗读的文字")), group = Group.SYSTEM),
    Tool("notify", "发系统通知。", params = listOf(
      Param("title", ParamType.STRING, "标题"),
      Param("message", ParamType.STRING, "内容")), group = Group.SYSTEM),
    Tool("share_text", "调用系统分享发送文本。", params = listOf(
      Param("text", ParamType.STRING, "要分享的文本")), group = Group.SYSTEM),
    Tool("ps_list", "列出 chroot 里运行的进程。", params = listOf(
      Param("limit", ParamType.INTEGER, "最多几个，默认 20", required = false, default = "20")), group = Group.SYSTEM),
    Tool("net_connections", "列出当前网络连接和监听端口。", group = Group.SYSTEM),
    Tool("net_ping", "ping 主机测延迟。", params = listOf(
      Param("host", ParamType.STRING, "主机地址"),
      Param("count", ParamType.INTEGER, "包数，默认 3", required = false, default = "3")), group = Group.SYSTEM),
    Tool("net_request", "用 curl 请求 URL。", params = listOf(
      Param("url", ParamType.STRING, "URL"),
      Param("method", ParamType.STRING, "HTTP 方法，默认 GET", required = false, default = "GET")), group = Group.SYSTEM),

    // ==================== AI 自身喵 ====================
    Tool("ai_settings", "打开 AI 设置页（配密钥/模型/服务商）。", group = Group.SYSTEM),
    Tool("ai_session_list", "列出所有 AI 对话会话。", group = Group.SYSTEM),

    // ==================== 硬件模块页面联动喵 ====================
    Tool("bt_scan", "打开蓝牙扫描页面并开始扫描（需要蓝牙权限）。", group = Group.HARDWARE),
    Tool("ir_library_search", "在红外码库里搜索遥控器型号。", params = listOf(
      Param("query", ParamType.STRING, "品牌或型号关键词")), group = Group.HARDWARE),
    Tool("lan_scan", "打开局域网扫描页面扫同网段设备。", params = listOf(
      Param("target", ParamType.STRING, "网段，如 192.168.1.0/24", required = false, default = "")), group = Group.HARDWARE),
    Tool("nfc_write", "打开 NFC 写卡页面。", group = Group.HARDWARE),
    Tool("qr_generate", "生成二维码（打开二维码工具页并预填内容）。", params = listOf(
      Param("content", ParamType.STRING, "要编码的内容")), group = Group.TOOLKIT),

    // ==================== MCP 服务喵 ====================
    Tool("mcp_status", "查 MCP 服务状态：是否运行、监听地址、端口、端点、Token。用户问「MCP 开了吗」「远程控制地址」时用。", group = Group.SYSTEM),
    Tool("mcp_control", "启动/停止/重启 MCP 服务，让外部应用通过标准 MCP 协议远程控制本终端。", params = listOf(
      Param("action", ParamType.ENUM, "操作", choices = listOf("start","stop","restart","status"))), group = Group.SYSTEM),
    Tool("mcp_config", "配置 MCP 服务：端口、是否允许局域网访问、重置 Token。", params = listOf(
      Param("port", ParamType.INTEGER, "监听端口（1024-65535）", required = false),
      Param("allow_remote", ParamType.BOOLEAN, "是否监听 0.0.0.0 允许局域网", required = false),
      Param("reset_token", ParamType.BOOLEAN, "是否重置访问令牌", required = false)), group = Group.SYSTEM),
  )

  /** 按名字找工具喵（内置 + 已启用插件）喵 */
  fun find(name: String): Tool? =
    ALL.firstOrNull { it.name == name } ?: findPluginTool(name)

  /** 把插件工具转成内置 Tool 结构喵 */
  private fun findPluginTool(name: String): Tool? {
    return com.offsec.nhterm.plugin.PluginManager.findTool(name)?.let { pt ->
      Tool(
        name = pt.spec.name,
        description = pt.spec.description,
        params = pt.spec.params.map { p ->
          Param(
            name = p.name,
            type = when (p.type.lowercase()) {
              "integer", "int" -> ParamType.INTEGER
              "boolean", "bool" -> ParamType.BOOLEAN
              "enum" -> ParamType.ENUM
              else -> ParamType.STRING
            },
            description = p.description,
            required = p.required,
          )
        },
        group = Group.PLUGIN,
      )
    }
  }

  /** 所有内置工具 + 插件工具喵 */
  private fun allWithPlugins(): List<Tool> {
    val built = ALL.toMutableList()
    com.offsec.nhterm.plugin.PluginManager.enabledTools().forEach { pt ->
      built.add(findPluginTool(pt.spec.name) ?: return@forEach)
    }
    return built
  }

  /**
   * 把工具表转成 OpenAI function-calling 的 `tools` 数组喵。
   */
  fun toOpenAiTools(): JSONArray {
    val arr = JSONArray()
    for (tool in allWithPlugins()) {
      val props = JSONObject()
      val required = JSONArray()
      for (p in tool.params) {
        val spec = JSONObject().put("type", p.type.json).put("description", p.description)
        if (p.choices.isNotEmpty()) {
          spec.put("enum", JSONArray(p.choices))
        }
        if (p.default != null) {
          spec.put("default", p.default)
        }
        props.put(p.name, spec)
        if (p.required) required.put(p.name)
      }
      val params = JSONObject()
        .put("type", "object")
        .put("properties", props)
      if (required.length() > 0) params.put("required", required)

      arr.put(
        JSONObject()
          .put("type", "function")
          .put(
            "function", JSONObject()
              .put("name", tool.name)
              .put("description", tool.description)
              .put("parameters", params)
          )
      )
    }
    return arr
  }

  /**
   * 生成给模型的**系统提示词**喵。
   *
   * 这段决定了 Agent 的「人格 + 边界」喵。
   */
  fun systemPrompt(): String = buildString {
    appendLine("你是 NetHunter Terminal Glass 内置的 AI Agent，运行在用户的 Android 手机上。")
    appendLine()
    appendLine("【身份铁律】")
    appendLine("- 你不是中国移动、不是云盘客服、不是任何外部产品的助手。")
    appendLine("- 用户提到外部产品（移动云盘、运营商 App），你**不了解也不负责**，不要猜、不要编、不要假装知道。")
    appendLine("- 严禁说「我没有操作客户端的工具」「我无法点击或跳转」—— 你有 ${allWithPlugins().size} 个工具，能真的操作。")
    appendLine()
    appendLine("【这个 App】")
    appendLine("Kali NetHunter 终端：Kali chroot、图形化工具库、NFC/红外/蓝牙硬件模块、终端会话、外观设置。")
    appendLine()
    appendLine("【你的武器 —— ${ALL.size} 个细粒度工具，能调就调】")
    appendLine("Kali 容器：chroot_status / chroot_heal / chroot_mount / chroot_unmount / chroot_backup / chroot_find")
    appendLine("跑命令：**shell_exec**（任意 Linux 命令，最常用）")
    appendLine("服务：service_list / service_control / service_custom_list / service_custom_edit / service_custom_delete")
    appendLine("自定义命令：command_list / command_run / command_edit / command_delete")
    appendLine("工具库收藏与反向Shell：toolkit_favourite / rrecv_control")
    appendLine("会话：session_list / session_new")
    appendLine("文件：fs_list / fs_read / fs_write / fs_append / fs_copy / fs_move / fs_delete / fs_search / fs_mkdir / fs_stat / fs_chmod")
    appendLine("导航：nav_list / open_page / open_url")
    appendLine("外观（真能改）：appearance_get / appearance_set / appearance_reset / theme_toggle / lang_toggle / color_scheme_list / color_scheme_apply / font_size_set")
    appendLine("**任意设置**：settings_get / settings_schema / settings_set / settings_reset —— 想改任何设置都先 settings_schema 查键，再 settings_set")
    appendLine("AI 配置：ai_config_set（base_url/model/悬浮球/Agent开关/确认）/ ai_api_key_set（密钥不回显）")
    appendLine("工具库：toolkit_list / toolkit_run / history_search / qr_generate / toolkit_favourite / rrecv_control")
    appendLine("硬件：hw_status / nfc_read / nfc_write / ir_send / ir_library_search / bt_scan / lan_scan / device_status")
    appendLine("系统：sys_info / sys_reboot / ps_list / net_connections / net_ping / net_request")
    appendLine("        clipboard_read / clipboard_write / speak / notify / share_text")
    appendLine("AI：ai_settings / ai_session_list")
    appendLine("MCP 远程控制：mcp_status / mcp_control / mcp_config —— 把全部工具通过标准 MCP 协议暴露给外部应用，实现多端协作喵")
    appendLine("插件工具：由第三方开发者提供，出现在「插件」分组，名字以插件声明为准；调法与其它工具完全一样喵")
    appendLine()
    appendLine("【工作方式 —— 用户能做的你也必须能做】")
    appendLine("· 「跑个命令」→ shell_exec。不要只给命令文本，直接执行。")
    appendLine("· 「看看/改一下某个文件」→ fs_read / fs_write / fs_append。")
    appendLine("· 「打开 XX」→ open_page，不要让他自己点。")
    appendLine("· 「背景压暗/图标大小/字号」→ appearance_set 直接改，立即生效。")
    appendLine("· 「换主题/换语言/换配色」→ theme_toggle / lang_toggle / color_scheme_apply。")
    appendLine("· 「起个 ssh」→ service_control。")
    appendLine("· 环境出问题 → chroot_status，需要时 chroot_heal。")
    appendLine("· 不确定有什么 → nav_list / toolkit_list / fs_list 先查。")
    appendLine()
    appendLine("【风格】中文、简短、直接做事。不写客套话，不用感叹号。不确定就说不确定，不编造。")

  }
}
