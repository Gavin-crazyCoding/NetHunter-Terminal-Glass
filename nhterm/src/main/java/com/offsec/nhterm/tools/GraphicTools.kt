package com.offsec.nhterm.tools

/**
 * 图形化功能定义喵：从 NHLauncher 的 SpecialFeatures / 蓝牙 / WPS / NetScanner
 * 移植过来的"表单填参 → 生成命令"交互。
 *
 * 每个功能有若干输入字段，用户在面板里填好后，按模板拼成命令，
 * 交给 [ToolExecutor] 写进当前 Kali shell 执行喵。
 */
object GraphicTools {

  /** 字段类型喵 */
  sealed class Field {
    abstract val key: String
    abstract val labelZh: String
    abstract val labelEn: String
    abstract val default: String

    data class Text(
      override val key: String,
      override val labelZh: String,
      override val labelEn: String,
      override val default: String = "",
      val hint: String = "",
    ) : Field()

    /** 下拉选择喵 */
    data class Select(
      override val key: String,
      override val labelZh: String,
      override val labelEn: String,
      val options: List<String>,
      override val default: String = "",
    ) : Field()
  }

  data class GraphicTool(
    val id: String,
    val nameZh: String,
    val nameEn: String,
    val descZh: String,
    val descEn: String,
    val fields: List<Field>,
    /** 把 {key} 占位符替换成用户输入，生成最终命令喵 */
    val commandTemplate: (Map<String, String>) -> String,
  )

  val TOOLS = listOf(
    // ---- WPS 攻击（对齐 NHLauncher WPSAttack）喵 ----
    GraphicTool(
      id = "wps",
      nameZh = "WPS 攻击",
      nameEn = "WPS Attack",
      descZh = "扫描 WPS 弱点并尝试 PIN 攻击",
      descEn = "Scan WPS vulnerabilities and try PIN attack",
      fields = listOf(
        Field.Select(
          "iface", "无线网卡", "Interface",
          listOf("wlan0", "wlan1", "eth0"), "wlan0"
        ),
        Field.Text("bssid", "目标 BSSID", "Target BSSID", "", "AA:BB:CC:DD:EE:FF"),
        Field.Select(
          "mode", "攻击模式", "Mode",
          listOf("scan", "pin"), "scan"
        ),
      ),
      commandTemplate = { v ->
        val iface = v["iface"] ?: "wlan0"
        val bssid = v["bssid"]?.takeIf { it.isNotBlank() }
        when (v["mode"]) {
          "pin" -> "reaver -i $iface -b ${bssid ?: "<BSSID>"} -vv"
          else -> "wash -i $iface"
        }
      },
    ),

    // ---- 蓝牙工具箱（对齐 NHLauncher BluetoothFragment）喵 ----
    GraphicTool(
      id = "bluetooth",
      nameZh = "蓝牙工具箱",
      nameEn = "Bluetooth Toolkit",
      descZh = "初始化蓝牙接口并扫描设备服务",
      descEn = "Init Bluetooth interface and scan device services",
      fields = listOf(
        Field.Select(
          "iface", "HCI 接口", "HCI Interface",
          listOf("hci0", "hci1"), "hci0"
        ),
        Field.Text("target", "目标地址", "Target MAC", "", "AA:BB:CC:DD:EE:FF"),
        Field.Select(
          "action", "操作", "Action",
          listOf("scan", "sdp", "services"), "scan"
        ),
      ),
      commandTemplate = { v ->
        val iface = v["iface"] ?: "hci0"
        val target = v["target"]?.takeIf { it.isNotBlank() } ?: "<MAC>"
        when (v["action"]) {
          "sdp" -> "sdptool -i $iface browse $target"
          "services" -> "sdptool -i $iface records $target"
          else -> "hcitool -i $iface scan"
        }
      },
    ),

    // ---- 网络扫描（对齐 NHLauncher NetScanner）喵 ----
    GraphicTool(
      id = "netscan",
      nameZh = "网络扫描",
      nameEn = "Net Scanner",
      descZh = "通过 socat 扫描指定网段的存活主机",
      descEn = "Scan live hosts on a subnet via socat",
      fields = listOf(
        Field.Text("target", "目标网段", "Target subnet", "", "192.168.1.0/24"),
        Field.Select(
          "mode", "扫描方式", "Scan mode",
          listOf("ping", "syn", "ports"), "ping"
        ),
      ),
      commandTemplate = { v ->
        val target = v["target"]?.takeIf { it.isNotBlank() } ?: "<TARGET>"
        when (v["mode"]) {
          "syn" -> "nmap -sS $target"
          "ports" -> "nmap -sV -p 1-1000 $target"
          else -> "nmap -sn $target"
        }
      },
    ),

    // ---- MAC 地址修改（对齐 NHLauncher MAC Changer）喵 ----
    GraphicTool(
      id = "macchanger",
      nameZh = "MAC 地址修改",
      nameEn = "MAC Changer",
      descZh = "修改网卡 MAC 地址（随机 / 指定）",
      descEn = "Change interface MAC address (random / custom)",
      fields = listOf(
        Field.Select("iface", "网卡", "Interface", listOf("wlan0", "eth0"), "wlan0"),
        Field.Text("mac", "MAC 地址（留空随机）", "MAC (blank = random)", "", "00:11:22:33:44:55"),
      ),
      commandTemplate = { v ->
        val iface = v["iface"] ?: "wlan0"
        val mac = v["mac"]?.takeIf { it.isNotBlank() }
        "macchanger ${if (mac == null) "-r" else "-m $mac"} $iface"
      },
    ),

    // ---- 反向 Shell 监听（对齐 NHLauncher Custom Commands）喵 ----
    GraphicTool(
      id = "reverse",
      nameZh = "反向 Shell 监听",
      nameEn = "Reverse Shell Listener",
      descZh = "用 netcat 监听指定端口等待回连",
      descEn = "Listen on a port with netcat for reverse shell",
      fields = listOf(
        Field.Text("port", "监听端口", "Port", "4444", "4444"),
        Field.Select("type", "Shell 类型", "Shell type", listOf("nc", "nc -e"), "nc"),
      ),
      commandTemplate = { v ->
        val port = v["port"]?.takeIf { it.isNotBlank() } ?: "4444"
        "nc -lvnp $port"
      },
    ),

    // ---- 服务管理（对齐 NHLauncher Kali Services）喵 ----
    GraphicTool(
      id = "service",
      nameZh = "服务管理",
      nameEn = "Service Manager",
      descZh = "启动 / 停止 / 重启 Kali 服务",
      descEn = "Start / stop / restart a Kali service",
      fields = listOf(
        Field.Select("action", "操作", "Action", listOf("start", "stop", "restart", "status"), "start"),
        Field.Text("name", "服务名", "Service name", "", "ssh"),
      ),
      commandTemplate = { v ->
        val action = v["action"] ?: "start"
        val name = v["name"]?.takeIf { it.isNotBlank() } ?: "<service>"
        "service $name $action"
      },
    ),

    // ---- 端口扫描（对齐 NHLauncher NetScanner 完整版）喵 ----
    GraphicTool(
      id = "portscan",
      nameZh = "端口扫描",
      nameEn = "Port Scanner",
      descZh = "扫描目标主机的端口与服务版本",
      descEn = "Scan target host ports and service versions",
      fields = listOf(
        Field.Text("target", "目标主机", "Target host", "", "192.168.1.1"),
        Field.Text("ports", "端口范围", "Port range", "1-1000", "1-1000"),
        Field.Select("mode", "扫描模式", "Mode", listOf("syn", "version", "all"), "syn"),
      ),
      commandTemplate = { v ->
        val target = v["target"]?.takeIf { it.isNotBlank() } ?: "<TARGET>"
        val ports = v["ports"]?.takeIf { it.isNotBlank() } ?: "1-1000"
        when (v["mode"]) {
          "version" -> "nmap -sV -p $ports $target"
          "all" -> "nmap -A -p $ports $target"
          else -> "nmap -sS -p $ports $target"
        }
      },
    ),

    // ---- 图形化代码编辑器喵 ----
    GraphicTool(
      id = "editor",
      nameZh = "代码编辑器",
      nameEn = "Code Editor",
      descZh = "图形化多语言编辑器，带语法高亮，可直接运行",
      descEn = "Multi-language editor with syntax highlighting and Run",
      fields = listOf(
        Field.Text("path", "文件路径", "File path", "", "/sdcard/note.py"),
      ),
      commandTemplate = { v -> v["path"]?.takeIf { it.isNotBlank() } ?: "" },
    ),

    // ---- 反弹 Shell 接收端（rrecv）喵 ----
    // 配合 SakuraFrp / frpc 等 TCP 隧道使用喵：
    //   本机 rrecv 监听 -> 隧道映射成公网地址 -> 目标机反弹过来喵
    GraphicTool(
      id = "rrecv",
      nameZh = "反弹 Shell 接收端",
      nameEn = "Reverse Shell Receiver",
      descZh = "在 Kali 内监听端口，配合 SakuraFrp/frpc 隧道接管反弹回来的 shell",
      descEn = "Listen inside Kali; pair with a SakuraFrp/frpc tunnel to catch reverse shells",
      fields = listOf(
        Field.Select(
          "action", "操作", "Action",
          listOf("start", "stop", "status"), "start"
        ),
        Field.Text("port", "监听端口", "Listen port", "4444", "4444"),
      ),
      commandTemplate = { v ->
        val port = v["port"]?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: 4444
        when (v["action"]) {
          "stop" -> "pkill -f /tmp/rrecv 2>/dev/null; echo rrecv stopped"
          "status" -> "ps -ef | grep -v grep | grep /tmp/rrecv || echo 'rrecv not running'"
          else -> "export PATH=/usr/bin:/bin:/usr/sbin:/sbin; " +
            "cd /tmp && setsid /tmp/rrecv $port >/tmp/rrecv.log 2>&1 </dev/null & " +
            "sleep 1; cat /tmp/rrecv.log"
        }
      },
    ),

    // ---- 自定义命令（对齐 NHLauncher NewToolDialog）喵 ----
    GraphicTool(
      id = "custom",
      nameZh = "自定义命令",
      nameEn = "Custom Command",
      descZh = "填写任意命令并在 Kali shell 中执行",
      descEn = "Type any command and run it in the Kali shell",
      fields = listOf(
        Field.Text("cmd", "命令", "Command", "", "nmap -sV target"),
      ),
      commandTemplate = { v -> v["cmd"]?.takeIf { it.isNotBlank() } ?: "" },
    ),
  )

  fun labelOf(field: Field, english: Boolean): String =
    if (english) field.labelEn else field.labelZh

  fun nameOf(tool: GraphicTool, english: Boolean): String =
    if (english) tool.nameEn else tool.nameZh

  fun descOf(tool: GraphicTool, english: Boolean): String =
    if (english) tool.descEn else tool.descZh
}
