package com.offsec.nhterm.tools

import java.io.File

/**
 * Kali 服务管理喵。
 *
 * 为什么需要喵：
 *   chroot 里装了一堆服务（ssh / apache2 / postgresql / mariadb / tor…），
 *   但在手机上没人愿意每次都敲
 *     `su -c "chroot ... /etc/init.d/ssh start"`
 *   这一长串喵。这里把「启动 / 停止 / 查状态」包成一句话喵。
 *
 * 实现方式喵：
 *   直接调 `/etc/init.d/<name> start|stop|status`，
 *   和 `service <name> start` 等价，但不需要 sysv-rc 那一套喵。
 */
object KaliServices {

  /** 一个服务喵 */
  data class Service(
    /** 服务名（= /etc/init.d 下的文件名）喵 */
    val name: String,
    /** 中文显示名喵 */
    val labelZh: String,
    /** 英文显示名喵 */
    val labelEn: String,
    /** 一句话说明喵 */
    val descZh: String,
    /** 端口（用于提示）喵 */
    val port: Int? = null,
  ) {
    fun label(zh: Boolean) = if (zh) labelZh else labelEn
  }

  /**
   * 我们主动推荐的服务清单喵。
   *
   * 只挑手机上真正用得上的，不把 40 多个 init.d 全列出来 ——
   * 那样面板会长到没法看喵。
   */
  val RECOMMENDED = listOf(
    Service("ssh", "SSH 服务", "SSH", "远程登录到这台手机上的 Kali", 22),
    Service("apache2", "Apache Web", "Apache", "起一个本地 Web 服务（放钓鱼页/托管文件）", 80),
    Service("postgresql", "PostgreSQL", "PostgreSQL", "Metasploit 默认用的数据库", 5432),
    Service("mariadb", "MariaDB", "MariaDB", "MySQL 兼容数据库", 3306),
    Service("tor", "Tor 代理", "Tor", "匿名代理，socks5 9050", 9050),
    Service("openvpn", "OpenVPN", "OpenVPN", "连 VPN 用", 1194),
    Service("dnsmasq", "dnsmasq", "dnsmasq", "DNS/DHCP，做热点劫持常用", 53),
    Service("bluetooth", "蓝牙服务", "Bluetooth", "蓝牙协议栈（配合蓝牙工具）", null),
    Service("cron", "定时任务", "cron", "跑 crontab 里的计划任务", null),
  )

  /** 服务当前状态喵 */
  enum class State { RUNNING, STOPPED, NOT_INSTALLED, UNKNOWN }

  /**
   * 列出 chroot 里**实际装了**的推荐服务喵。
   */
  fun installed(chroot: String = ChrootManager.CHROOT): List<Service> =
    RECOMMENDED.filter { File("$chroot/etc/init.d/${it.name}").isFile }

  /**
   * 查某个服务的运行状态喵。
   *
   * 判定方式喵：
   *   1. init.d 脚本不存在 → NOT_INSTALLED 喵
   *   2. `status` 返回 0 → RUNNING 喵
   *   3. 否则看进程表里有没有同名进程喵
   */
  fun state(name: String, chroot: String = ChrootManager.CHROOT): State {
    if (!File("$chroot/etc/init.d/$name").isFile) return State.NOT_INSTALLED
    // 有 pidfile 的先看 pidfile，最快喵
    val pidFile = File("$chroot/run/$name.pid")
    if (pidFile.isFile) {
      val pid = runCatching { pidFile.readText().trim().toInt() }.getOrNull()
      if (pid != null && pid > 0 && File("/proc/$pid").exists()) return State.RUNNING
    }
    // 退回进程名匹配喵
    val running = runCatching {
      File("/proc").listFiles()
        ?.filter { it.name.all(Char::isDigit) }
        ?.any { p ->
          val cmd = runCatching {
            File("${p.path}/cmdline").readBytes().toString(Charsets.UTF_8)
          }.getOrDefault("")
          cmd.contains(name) || cmd.contains(daemonName(name))
        } == true
    }.getOrDefault(false)
    return if (running) State.RUNNING else State.STOPPED
  }

  /** 服务名到进程名的粗略映射喵 */
  private fun daemonName(name: String): String = when (name) {
    "apache2" -> "apache2"
    "postgresql" -> "postgres"
    "mariadb" -> "mysqld"
    "ssh" -> "sshd"
    else -> name
  }

  /**
   * 启停服务喵。
   *
   * @param action start / stop / restart 喵
   * @return (是否成功, 输出摘要) 喵
   */
  fun control(
    name: String,
    action: String,
    chroot: String = ChrootManager.CHROOT,
  ): Pair<Boolean, String> {
    if (!File("$chroot/etc/init.d/$name").isFile) {
      return false to "服务 $name 未安装"
    }
    if (!ChrootManager.isMounted()) {
      return false to "chroot 未挂载，先点「一键自愈」"
    }
    val bb = busybox()
    val cmd = "$bb chroot $chroot /bin/sh -c " +
      "'export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; " +
      "/etc/init.d/$name $action 2>&1'"
    val (code, out) = NhScripts.suRaw(cmd)
    val ok = code == 0
    val summary = out.trim().lines().lastOrNull { it.isNotBlank() } ?: ""
    return ok to summary
  }

  /** 找 busybox 喵（和 ChrootManager 里同一个逻辑）喵 */
  private fun busybox(): String {
    val candidates = listOf(
      "/data/adb/ksu/bin/busybox_nh",
      "/data/adb/ksu/bin/busybox",
      "/data/adb/magisk/busybox",
      "/system/xbin/busybox",
    )
    return candidates.firstOrNull { File(it).exists() } ?: "busybox"
  }
}
