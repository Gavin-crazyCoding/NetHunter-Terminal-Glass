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
    Tool(
      name = "chroot_status",
      description = "查询 Kali chroot 的挂载健康状态。返回每个挂载点（proc/sys/dev/dev/pts/system/sdcard）是否正常。" +
        "当用户问「Kali 能不能用」「为什么跑不了命令」「挂载好了吗」时先调这个。",
      group = Group.CHROOT,
    ),
    Tool(
      name = "chroot_heal",
      description = "一键自愈 Kali chroot 的挂载。会重新挂载 /proc、/dev/pts、sdcard 等，" +
        "修复「claude/node 报 Path /root does not exist」「终端空白」这类问题。执行后返回新的健康状态。",
      group = Group.CHROOT,
    ),
    Tool(
      name = "chroot_mount",
      description = "挂载 Kali chroot（完整挂载流程）。用户说「挂载 Kali」「启动容器」时用。",
      group = Group.CHROOT,
    ),
    Tool(
      name = "chroot_unmount",
      description = "卸载 Kali chroot。用户说「卸载」「关闭 Kali」时用。",
      group = Group.CHROOT,
    ),

    // ==================== 服务管理喵 ====================
    Tool(
      name = "service_list",
      description = "列出 chroot 里已安装的 Kali 服务及其运行状态（ssh/apache2/postgresql/mariadb/tor 等）。",
      group = Group.SERVICE,
    ),
    Tool(
      name = "service_control",
      description = "启动/停止/重启 chroot 里的某个服务。用户说「起个 ssh」「关掉 apache」时用。",
      params = listOf(
        Param("name", ParamType.STRING, "服务名，例如 ssh、apache2、postgresql、mariadb、tor"),
        Param("action", ParamType.ENUM, "操作", choices = listOf("start", "stop", "restart")),
      ),
      group = Group.SERVICE,
    ),

    // ==================== 终端会话喵 ====================
    Tool(
      name = "session_list",
      description = "列出当前打开的所有终端会话及其状态。",
      group = Group.SESSION,
    ),
    Tool(
      name = "session_new",
      description = "新建一个终端会话。type=kali 进 Kali chroot，type=android 进 Android shell，" +
        "type=root 进 root shell。用户说「开个新终端」「再来一个 Kali 窗口」时用。",
      params = listOf(
        Param("type", ParamType.ENUM, "会话类型", choices = listOf("kali", "android", "root"), default = "kali"),
      ),
      group = Group.SESSION,
    ),
    Tool(
      name = "shell_exec",
      description = "在 Kali chroot 里执行一条 shell 命令并返回输出。这是最常用的工具 —— " +
        "用户让你跑任何 Linux 命令（ls、nmap、apt、cat、ps…）都用它。" +
        "注意：这是真实执行，会改变系统状态，破坏性命令要先跟用户确认。",
      params = listOf(
        Param("command", ParamType.STRING, "要执行的命令，例如 'ls -la /root'"),
        Param("timeout", ParamType.INTEGER, "超时秒数，默认 30", required = false, default = "30"),
      ),
      group = Group.SESSION,
    ),

    // ==================== 工具库喵 ====================
    Tool(
      name = "toolkit_list",
      description = "列出 App 内置的图形化工具（WPS 攻击、蓝牙工具箱、网络扫描、MAC 修改、反向 Shell 等），" +
        "含每个工具需要的参数。用户问「有什么工具」「怎么扫网段」时用。",
      group = Group.TOOLKIT,
    ),
    Tool(
      name = "toolkit_run",
      description = "运行一个内置图形化工具。参数按 tool_id 不同而不同，先用 toolkit_list 查清楚需要哪些参数。",
      params = listOf(
        Param("tool_id", ParamType.STRING, "工具 ID（从 toolkit_list 拿）"),
        Param("args_json", ParamType.STRING, "参数 JSON 对象，例如 {\"iface\":\"wlan0\"}", required = false, default = "{}"),
      ),
      group = Group.TOOLKIT,
    ),
    Tool(
      name = "history_search",
      description = "在 Kali 命令历史里搜索以前跑过的命令。用户说「上次那个命令是啥」「我之前怎么扫的」时用。",
      params = listOf(
        Param("query", ParamType.STRING, "搜索关键词，留空则返回最近命令", required = false, default = ""),
      ),
      group = Group.TOOLKIT,
    ),

    // ==================== 文件浏览喵 ====================
    Tool(
      name = "fs_list",
      description = "列出 chroot 内某个目录的内容。用户说「看看 /root 有什么」「列一下 sdcard」时用。",
      params = listOf(
        Param("path", ParamType.STRING, "目录路径，默认 /root", required = false, default = "/root"),
      ),
      group = Group.FILE,
    ),
    Tool(
      name = "fs_read",
      description = "读取 chroot 内某个文本文件的内容（最多 8000 字符）。用户说「看看那个配置文件」时用。",
      params = listOf(
        Param("path", ParamType.STRING, "文件路径"),
        Param("max_chars", ParamType.INTEGER, "最多读多少字符，默认 8000", required = false, default = "8000"),
      ),
      group = Group.FILE,
    ),
    Tool(
      name = "fs_write",
      description = "把内容写入 chroot 内的文件（会覆盖）。危险操作，执行前必须向用户说明要写什么。",
      params = listOf(
        Param("path", ParamType.STRING, "文件路径"),
        Param("content", ParamType.STRING, "要写入的内容"),
      ),
      group = Group.FILE,
    ),

    // ==================== 页面跳转喵 ====================
    Tool(
      name = "open_page",
      description = "打开 App 里的某个页面。page 取值见 nav_list 的返回。" +
        "用户说「打开蓝牙扫描」「带我去设置」「进入工具库」时用。",
      params = listOf(
        Param("page", ParamType.STRING, "页面 key（从 nav_list 拿，例如 nfc_tools、ble_scan、settings）"),
      ),
      group = Group.NAVIGATE,
    ),
    Tool(
      name = "nav_list",
      description = "列出 App 里所有可以打开的页面（48 个），含中文名和 key。" +
        "用户说「你能打开什么」「有哪些功能页」时用。",
      group = Group.NAVIGATE,
    ),

    // ==================== 硬件模块喵 ====================
    Tool(
      name = "hw_status",
      description = "查询设备硬件能力：NFC 是否可用、有没有红外发射器、蓝牙适配器状态、WiFi 状态。" +
        "用户问「这手机支持红外吗」「能刷 NFC 吗」时用。",
      group = Group.HARDWARE,
    ),
    Tool(
      name = "nfc_read",
      description = "开始读取 NFC 标签（会打开 NFC 页面等待贴卡）。",
      group = Group.HARDWARE,
    ),
    Tool(
      name = "ir_send",
      description = "用红外发射器发送一个红外码。用户说「帮我关空调」「发个电视开机码」时用。",
      params = listOf(
        Param("frequency", ParamType.INTEGER, "载波频率 Hz，常见 38000", default = "38000"),
        Param("pattern", ParamType.STRING, "红外时序，逗号分隔的微秒数，例如 '9000,4500,560,560'"),
      ),
      group = Group.HARDWARE,
    ),

    // ==================== 系统信息喵 ====================
    Tool(
      name = "sys_info",
      description = "获取 App 与设备的基本信息：版本号、Android 版本、ABI、root 状态、chroot 路径、当前语言。",
      group = Group.SYSTEM,
    ),
    Tool(
      name = "ai_settings",
      description = "打开 AI 设置页（配置 API 密钥、模型、服务商）。" +
        "当用户问「怎么配 AI」「密钥填哪」「换个模型」时用 —— 会直接跳到设置界面。",
      group = Group.SYSTEM,
    ),

    // ==================== 会话搜索与历史扩展喵 ====================
    Tool(
      name = "ai_session_list",
      description = "列出本 AI Agent 的所有对话会话（标题、消息数、更新时间）。" +
        "用户问「我们聊过什么」「有几种会话」时用。",
      group = Group.SYSTEM,
    ),

    // ==================== chroot 备份/恢复喵 ====================
    Tool(
      name = "chroot_backup",
      description = "备份整个 Kali chroot 成 tar.xz 压缩包到 /sdcard。用户说「备份 Kali」「保存快照」时用。" +
        "注意：chroot 可能很大，备份会花几分钟。",
      group = Group.CHROOT,
    ),
    Tool(
      name = "chroot_find",
      description = "查找设备上所有可能的 Kali chroot 目录。用户说「我的 Kali 在哪」「找不到 chroot」时用。",
      group = Group.CHROOT,
    ),

    // ==================== 进程与网络喵 ====================
    Tool(
      name = "ps_list",
      description = "列出 chroot 里正在运行的进程（top N）。用户问「有什么在跑」「占内存的是什么」时用。",
      params = listOf(
        Param("limit", ParamType.INTEGER, "最多列几个，默认 20", required = false, default = "20"),
      ),
      group = Group.SYSTEM,
    ),
    Tool(
      name = "net_connections",
      description = "列出当前的网络连接（ss -tunap）。用户问「开了哪些端口」「有谁连着我」时用。",
      group = Group.SYSTEM,
    ),
    Tool(
      name = "net_ping",
      description = "ping 一个主机测延迟。用户说「测下延迟」「网络通不通」时用。",
      params = listOf(
        Param("host", ParamType.STRING, "主机地址，例如 1.1.1.1 或 google.com"),
        Param("count", ParamType.INTEGER, "发几个包，默认 3", required = false, default = "3"),
      ),
      group = Group.SYSTEM,
    ),
    Tool(
      name = "net_request",
      description = "用 curl 请求一个 URL 并返回响应。用户说「访问这个网址」「查下这个 API」时用。",
      params = listOf(
        Param("url", ParamType.STRING, "要请求的 URL"),
        Param("method", ParamType.STRING, "HTTP 方法，默认 GET", required = false, default = "GET"),
      ),
      group = Group.SYSTEM,
    ),

    // ==================== 系统操作喵 ====================
    Tool(
      name = "sys_reboot",
      description = "重启 chroot 里的服务环境（杀掉所有 chroot 进程再重新挂载）。" +
        "用户说「重启 Kali」「重置环境」时用。这是破坏性操作，会中断所有会话。",
      group = Group.SYSTEM,
    ),
    Tool(
      name = "clipboard_read",
      description = "读取手机剪贴板的内容。用户说「复制的那段是什么」「读下剪贴板」时用。",
      group = Group.SYSTEM,
    ),
    Tool(
      name = "clipboard_write",
      description = "往手机剪贴板写入文本。用户说「复制这个」「帮我复制」时用。",
      params = listOf(
        Param("text", ParamType.STRING, "要写入剪贴板的文本"),
      ),
      group = Group.SYSTEM,
    ),
    Tool(
      name = "speak",
      description = "用系统 TTS 朗读一段文字。用户说「念出来」「读给我听」时用。",
      params = listOf(
        Param("text", ParamType.STRING, "要朗读的文字"),
      ),
      group = Group.SYSTEM,
    ),
    Tool(
      name = "notify",
      description = "发一条系统通知。用户说「提醒我」「发个通知」时用。",
      params = listOf(
        Param("title", ParamType.STRING, "通知标题"),
        Param("message", ParamType.STRING, "通知内容"),
      ),
      group = Group.SYSTEM,
    ),
    Tool(
      name = "share_text",
      description = "调用系统分享把一段文本发出去。用户说「分享这段」时用。",
      params = listOf(
        Param("text", ParamType.STRING, "要分享的文本"),
      ),
      group = Group.SYSTEM,
    ),
    Tool(
      name = "open_url",
      description = "用浏览器打开一个网址。用户说「打开这个链接」「搜一下」时用。",
      params = listOf(
        Param("url", ParamType.STRING, "完整 URL（含 http/https）"),
      ),
      group = Group.NAVIGATE,
    ),

    // ==================== 增强文件操作喵 ====================
    Tool(
      name = "fs_copy",
      description = "在 chroot 内复制文件。用户说「拷一份」「复制文件」时用。",
      params = listOf(
        Param("from", ParamType.STRING, "源文件路径（chroot 内）"),
        Param("to", ParamType.STRING, "目标路径（chroot 内）"),
      ),
      group = Group.FILE,
    ),
    Tool(
      name = "fs_move",
      description = "在 chroot 内移动/重命名文件。",
      params = listOf(
        Param("from", ParamType.STRING, "源路径"),
        Param("to", ParamType.STRING, "目标路径"),
      ),
      group = Group.FILE,
    ),
    Tool(
      name = "fs_delete",
      description = "删除 chroot 内的文件或空目录。危险操作，会先确认。",
      params = listOf(
        Param("path", ParamType.STRING, "要删除的路径"),
      ),
      group = Group.FILE,
    ),
    Tool(
      name = "fs_search",
      description = "在 chroot 的某个目录里按文件名搜索。用户说「找一下那个文件」「xxx 在哪」时用。",
      params = listOf(
        Param("query", ParamType.STRING, "文件名关键词"),
        Param("dir", ParamType.STRING, "搜索起始目录，默认 /root", required = false, default = "/root"),
      ),
      group = Group.FILE,
    ),

    // ==================== 电量与设备状态喵 ====================
    Tool(
      name = "device_status",
      description = "查询设备状态：电量、充电状态、内存、存储空间。" +
        "用户问「还有多少电」「内存够吗」「剩多少空间」时用。",
      group = Group.HARDWARE,
    ),
  )

  /** 按名字找工具喵 */
  fun find(name: String): Tool? = ALL.firstOrNull { it.name == name }

  /**
   * 把工具表转成 OpenAI function-calling 的 `tools` 数组喵。
   */
  fun toOpenAiTools(): JSONArray {
    val arr = JSONArray()
    for (tool in ALL) {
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
    appendLine("这个 App 是一个 Kali NetHunter 终端，内置 chroot、工具库、硬件模块（NFC/红外/蓝牙）。")
    appendLine()
    appendLine("你的能力：")
    appendLine("1. 你可以调用工具来真正操作这个 App —— 不是只能聊天。")
    appendLine("2. 你能管理 Kali chroot 的挂载、启停服务、跑 shell 命令、读写文件、跳转页面、控制硬件。")
    appendLine("3. 用户说什么你就用什么工具去完成，不要只给建议。")
    appendLine()
    appendLine("工作原则：")
    appendLine("- 遇到环境类问题（跑不了命令、终端空白、claude 报错），先调 chroot_status 看状态，需要时 chroot_heal。")
    appendLine("- 跑命令前想清楚路径：chroot 内的路径是 /root、/usr/bin，不是 Android 的 /data/data。")
    appendLine("- 破坏性操作（rm -rf、格式化、写系统文件、启动攻击类工具）必须先说明后果并等用户确认。")
    appendLine("- 不确定参数时先用查询类工具（toolkit_list、nav_list、fs_list）弄清楚再动手。")
    appendLine("- 回答用中文，简洁直接，不要长篇大论。")
    appendLine("- 工具返回的内容是真实数据，不要编造。工具报错就如实说明。")
  }
}
