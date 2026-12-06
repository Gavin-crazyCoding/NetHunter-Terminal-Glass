package com.offsec.nhterm.tools

/**
 * Kali 服务项喵。
 *
 * 对应 NHLauncher 的 `models/KaliServicesModel`：
 *   - name / description：显示用
 *   - commandForStart / commandForStop：实际执行的 chroot 命令
 *   - runOnChrootStart：挂载后是否自动启动
 *   - status：当前运行状态（由退出码推导）
 */
data class KaliService(
  var id: Long = 0,
  var name: String,
  var description: String,
  var commandForStart: String,
  var commandForStop: String = "",
  var runOnChrootStart: Boolean = false,
  /** "" 未知 / "[+] running" / "[-] stopped" 喵 */
  var status: String = "",
) {
  val isRunning: Boolean get() = status.startsWith("[+]")
}

/**
 * 自定义命令项喵（NHLauncher 的 CustomCommandsModel）。
 *
 * sendTo 决定这条命令在哪执行：
 *   "kali"    → chroot 内执行
 *   "android" → 宿主执行
 */
data class CustomCommand(
  var id: Long = 0,
  var command: String,
  var sendTo: String = "kali",
  var runOnChrootStart: Boolean = false,
  var execAsRoot: Boolean = false,
  var status: String = "",
) {
  val isKali: Boolean get() = sendTo.equals("kali", true)
  val isRunning: Boolean get() = status.startsWith("[+]")
}

/**
 * 服务与自定义命令的预置集合喵。
 *
 * 取自 NetHunter 官方默认值（官方把这些存在 SQLite 里，
 * 首次启动时写入默认数据；这里直接用同样的默认清单）喵。
 */
object NhPresets {

  /** 官方默认 Kali 服务清单喵 */
  fun kaliservices(): MutableList<KaliService> = mutableListOf(
    KaliService(
      name = "PostgreSQL",
      description = "数据库服务，Metasploit 依赖",
      commandForStart = "/usr/bin/pg_ctlcluster 15 main start",
      commandForStop = "/usr/bin/pg_ctlcluster 15 main stop",
    ),
    KaliService(
      name = "SSH",
      description = "远程登录服务（端口 22）",
      commandForStart = "/etc/init.d/ssh start",
      commandForStop = "/etc/init.d/ssh stop",
    ),
    KaliService(
      name = "Apache2",
      description = "HTTP 服务（端口 80）",
      commandForStart = "/etc/init.d/apache2 start",
      commandForStop = "/etc/init.d/apache2 stop",
    ),
    KaliService(
      name = "Metasploit",
      description = "msfconsole 数据库连接",
      commandForStart = "service postgresql start",
      commandForStop = "service postgresql stop",
    ),
    KaliService(
      name = "BeEF",
      description = "浏览器攻击框架",
      commandForStart = "cd /usr/share/beef-xss && ./beef > /dev/null 2>&1 &",
      commandForStop = "pkill -f beef",
    ),
    KaliService(
      name = "Bettercap",
      description = "中间人攻击框架",
      commandForStart = "bettercap -iface eth0 > /dev/null 2>&1 &",
      commandForStop = "pkill -f bettercap",
    ),
    KaliService(
      name = "Inetsim",
      description = "仿真网络服务",
      commandForStart = "/etc/init.d/inetsim start",
      commandForStop = "/etc/init.d/inetsim stop",
    ),
    KaliService(
      name = "MySQL",
      description = "MariaDB 数据库服务",
      commandForStart = "/etc/init.d/mariadb start",
      commandForStop = "/etc/init.d/mariadb stop",
    ),
  )

  /** 官方默认自定义命令清单喵 */
  fun customCommands(): MutableList<CustomCommand> = mutableListOf(
    CustomCommand(
      command = "sysctl -w net.ipv4.ip_forward=1",
      sendTo = "kali",
      runOnChrootStart = true,
      execAsRoot = true,
    ),
    CustomCommand(
      command = "iptables -t nat -A POSTROUTING -o wlan0 -j MASQUERADE",
      sendTo = "android",
      runOnChrootStart = false,
      execAsRoot = true,
    ),
  )
}
