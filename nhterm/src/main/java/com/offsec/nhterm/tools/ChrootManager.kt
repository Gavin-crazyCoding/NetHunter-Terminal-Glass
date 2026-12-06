package com.offsec.nhterm.tools

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.core.content.edit
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.File

/**
 * Kali chroot 自动挂载管理喵。
 *
 * 背景：nhterm 自带的 `kali` 启动脚本只做 `chroot /data/local/nhsystem/kalifs /bin/su`，
 * 并不负责挂载 /proc /sys /dev /sdcard。如果这些没挂，chroot 里的工具（nmap、ifconfig 等）
 * 就会报错，用户得先打开 NetHunter 主 App 手动挂载——这正是要修的痛点喵。
 *
 * 本模块在 nhterm 启动时：
 *   1. 读用户偏好（自动 / 询问 / 不挂载）；
 *   2. 检查挂载点，缺哪些补哪些；
 *   3. "询问"模式下回调 UI 弹确认框。
 *
 * 所有 shell 操作走 `su -c`（不依赖任何第三方 shell 库初始化），
 * 没有 root 时安全跳过并给出明确错误喵。
 */
object ChrootManager {
  private const val PREF = "nhterm_tools"
  private const val KEY_MOUNT_MODE = "chroot_mount_mode"

  /** 挂载策略喵 */
  const val MODE_AUTO = "auto"      // 每次打开自动挂载
  const val MODE_ASK = "ask"        // 每次确认（默认）
  const val MODE_NEVER = "never"    // 不挂载

  /** chroot 根目录（公开给 UI 用）喵 */
  const val CHROOT = "/data/local/nhsystem/kali-arm64"

  private var prefs: SharedPreferences? = null

  fun init(context: Context) {
    appContext = context.applicationContext
    if (prefs == null) {
      prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }
  }

  fun mode(): String = prefs?.getString(KEY_MOUNT_MODE, MODE_ASK) ?: MODE_ASK

  fun setMode(mode: String) {
    prefs?.edit { putString(KEY_MOUNT_MODE, mode) }
  }

  /**
   * 是否已经挂载好喵。
   *
   * 判据是**会话能否正常工作**所需的关键挂载点：
   *   proc / sys / dev / dev/pts / system
   * 其中 /dev/pts 最关键 —— 它必须是**宿主 /dev/pts 的 bind**，
   * 否则 chroot 里的 su 找不到终端 pts/N，认为「不是终端」，
   * 就不启动交互式 shell，会话直接空白喵。
   *
   * 注意：sdcard 不作为判据喵。
   *   sdcard 只是数据访问通道，偶尔会被别的流程解掉；
   *   把它算进判据会让 isMounted() 误报 false，
   *   于是终端去「恢复」早就死掉的旧会话 -> 空白界面喵。
   *   sdcard 由 ensureSdcard() 单独补挂即可喵。
   */
  fun isMounted(): Boolean {
    val mounts = runCatching { File("/proc/mounts").readText() }.getOrNull() ?: return false
    val needed = listOf("proc", "sys", "dev", "dev/pts", "system")
    return needed.all { mounts.contains("$CHROOT/$it ") }
  }

  /** 官方完整的六项判据（用于自检展示）喵 */
  fun isFullyMounted(): Boolean {
    val mounts = runCatching { File("/proc/mounts").readText() }.getOrNull() ?: return false
    val needed = listOf("proc", "sys", "dev", "dev/pts", "system", "sdcard")
    return needed.all { mounts.contains("$CHROOT/$it ") }
  }

  /**
   * 执行挂载喵。返回 Pair(success, message)。
   * 幂等：已经挂载则直接返回成功喵。
   */
  fun mount(): Pair<Boolean, String> {
    if (isMounted()) {
      // 每次都自愈一下：/dev/pts 必须是宿主 bind，sdcard 偶尔会被解掉喵
      fixDevpts()
      ensureSdcard()
      return true to "Kali chroot 已挂载"
    }
    if (!hasRoot()) return false to "没有 root 权限，无法挂载 chroot"

    // 直接调 NetHunter 官方 bootkali_init 脚本喵。
    // 它处理了 bind /dev、system、tun、DNS、hosts、符号链接修复等所有细节，
    // 比自己拼 mount 命令可靠得多喵。
    val ctx = appContext
    if (ctx != null) {
      val (ok, log) = NhScripts.mount(ctx)
      // 官方脚本会挂一个**独立的** devpts 实例，
      // 但我们必须用**宿主 /dev/pts 的 bind**，
      // 否则 chroot 里的 su 找不到终端 pts/N，认为「不是终端」，
      // 不启动交互式 shell -> 会话一片空白喵。
      fixDevpts()
      if (ok && isMounted()) {
        ensureSdcard()
        return true to "Kali chroot 挂载完成"
      }
      // 脚本失败时退回内置命令兜底喵
      runCatching { su(buildMountCommands().joinToString("; ")) }
      fixDevpts()
      ensureSdcard()
      return if (isMounted()) {
        true to "Kali chroot 挂载完成（兜底路径）"
      } else {
        false to "挂载失败：${log.takeLast(160)}"
      }
    }

    val script = buildString {
      append("set +e; ")
      buildMountCommands().forEach { append(it).append("; ") }
      append("echo __DONE__")
    }
    val out = su(script)
    return if (isMounted()) true to "Kali chroot 挂载完成"
    else false to "挂载失败：${out.takeLast(2).joinToString(" ").take(140)}"
  }

  /** Application context，用于释放官方脚本喵 */
  private var appContext: android.content.Context? = null

  /**
   * 把 chroot 的 /dev/pts 换成**宿主 /dev/pts 的 bind** 喵。
   *
   * 这是会话能用的关键喵：
   *   App 的终端会话的 stdin/stdout 连的是宿主 /dev/pts/N（伪终端），
   *   如果 chroot 内是另一个独立的 devpts 实例，里面就没有 pts/N，
   *   ttyname() 就会失败 -> su 判定「不是终端」-> 不启动交互式 shell ->
   *   子进程立刻 zombie -> 终端一片空白，而且完全无法输入喵。
   *
   * 官方 NHLauncher 之所以没这个问题，是因为它 bind 的是整个 /dev，
   * /dev/pts 自然跟着一起过来喵。
   */
  fun fixDevpts() {
    val c = CHROOT
    // 独立 devpts 实例（不是宿主的 bind）才需要换掉喵
    val current = runCatching { File("/proc/mounts").readText() }.getOrDefault("")
    val line = current.lines().firstOrNull { it.contains(" $c/dev/pts ") }
    val isBindOfHost = line?.contains("/dev/pts") == true
    if (isBindOfHost) return
    runCatching { su("umount -l $c/dev/pts 2>/dev/null; umount $c/dev/pts 2>/dev/null; true") }
    runCatching {
      su("mkdir -p $c/dev/pts; mount -o bind /dev/pts $c/dev/pts")
    }
  }

  /**
   * 补挂 sdcard 喵。
   *
   * 官方 f_mount_sdcard 的做法：按 EXTERNAL_STORAGE → /storage/emulated/0
   * → /storage/emulated/legacy → /storage/sdcard0 → /sdcard 的顺序，
   * 挑第一个存在的 bind 上去喵。
   */
  fun ensureSdcard() {
    val c = CHROOT
    val current = runCatching { File("/proc/mounts").readText() }.getOrDefault("")
    if (current.contains("$c/sdcard ")) return
    // 官方 f_mount_sdcard 会按 EXTERNAL_STORAGE → /storage/emulated/0 →
    // /storage/emulated/legacy → /storage/sdcard0 → /sdcard 的顺序挑一个 bind 上去喵。
    // 注意：这里**必须用绝对路径**，不能依赖 $EXTERNAL_STORAGE ——
    // 我们是通过 `su -c "<cmd>"` 跑的，那个子 shell 里拿不到 Android 的环境变量喵。
    val cmd = buildString {
      append("mkdir -p $c/sdcard; ")
      append("for d in /storage/emulated/0 /storage/emulated/legacy /storage/sdcard0 /sdcard; do ")
      append("if [ -d \"\$d\" ]; then mount -o bind \"\$d\" $c/sdcard 2>/dev/null && break; fi; ")
      append("done")
    }
    su(cmd)
  }

  /** 判断 su 是否可用喵（不依赖 libsu 初始化） */
  fun hasRoot(): Boolean = runCatching {
    val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
    val out = p.inputStream.bufferedReader().readText()
    p.waitFor()
    out.contains("uid=0")
  }.getOrDefault(false)

  /** 执行 su 命令并取输出行喵 */
  private fun su(cmd: String): List<String> = runCatching {
    val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
    val lines = ArrayList<String>()
    BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).forEachLine { lines.add(it) }
    p.waitFor()
    lines
  }.getOrDefault(emptyList())

  /**
   * 挂载命令喵 —— **完全照搬 NetHunter 官方 bootkali_init 的做法**。
   *
   * 官方脚本（assets/scripts/bootkali_init）的关键点：
   *   1. /dev 用 `-o bind /dev` 绑定宿主的，不自己挂 tmpfs
   *      —— 这样设备节点（null/zero/tun…）全都有，不用手搓 mknod喵；
   *   2. 必须挂 `system`（bind /system），我之前漏了这项，
   *      导致 f_isAllReady 判定永远不通过喵；
   *   3. /dev/shm 用 mode=1777 的 tmpfs；
   *   4. 还要处理 /dev/net/tun（VPN/代理要用）和 /dev/fd 等符号链接喵。
   */
  private fun buildMountCommands(): List<String> {
    val c = CHROOT
    return listOf(
      // 关键喵：官方 bootkali_init 的第一件事就是
      //   `mount -o remount,suid /data`
      // Android 的 /data 默认带 nosuid，chroot 里 chmod +s 的 su/sudo
      // 就提不了权 —— 表现是「进了 chroot 但 su -l root 失败」，
      // 于是 node/claude 这类需要 /root 的工具报
      // "Can't access working directory /root" 喵。
      // 少了这一行，就是「官方 Launcher 挂载正常、我们挂载异常」的根本原因喵。
      "mount -o remount,suid /data 2>/dev/null || true",
      "chmod +s $c/usr/bin/sudo 2>/dev/null || true",
      "chmod +s $c/bin/su 2>/dev/null || true",

      // 基础目录喵
      "mkdir -p $c/dev $c/dev/pts $c/dev/shm $c/proc $c/sys $c/system $c/sdcard $c/dev/binderfs",

      // /dev 直接 bind 宿主的 —— 官方做法，设备节点一次到位喵
      "mountpoint -q $c/dev || mount -o bind /dev $c/dev",
      // 关键喵：/dev/pts 必须 **bind 宿主的**，不能独立 mount 一个 devpts！
      // 因为 App 的终端会话的 stdin/stdout 连的是宿主 /dev/pts/N（一个伪终端），
      // 如果 chroot 内是另一个 devpts 实例，里面就找不到 pts/N，
      // 于是 ttyname() 失败 -> su 认为「不是终端」-> 不启动交互式 shell ->
      // 子进程立刻变成 zombie -> 会话一片空白，终端完全没法用喵。
      // 这也是「官方 Launcher 挂载能用、我们挂载空白」的根本原因喵。
      "mountpoint -q $c/dev/pts || mount -o bind /dev/pts $c/dev/pts",
      "mountpoint -q $c/dev/shm || mount -o rw,nosuid,nodev,mode=1777 -t tmpfs tmpfs $c/dev/shm",

      // proc / sys / system 喵
      "mountpoint -q $c/proc || mount -t proc proc $c/proc",
      "mountpoint -q $c/sys || mount -t sysfs sys $c/sys",
      "mountpoint -q $c/system || mount -o bind /system $c/system",

      // binderfs（部分 ROM 没有，失败可忽略）喵
      "[ -d /dev/binderfs ] && { mountpoint -q $c/dev/binderfs || mount -r -o bind /dev/binderfs $c/dev/binderfs; } || true",

      // sdcard 喵
      // 官方 f_mount_sdcard：挑第一个存在的存储路径 bind 上去喵
      "mountpoint -q $c/sdcard || { for d in /storage/emulated/0 /storage/emulated/legacy /storage/sdcard0 /sdcard; do [ -d \"\$d\" ] && mount -o bind \"\$d\" $c/sdcard 2>/dev/null && break; done; }",

      // /dev/net/tun（VPN、代理要用）喵
      "[ -e /dev/net/tun ] || { mkdir -p /dev/net; mknod /dev/net/tun c 10 200; }",
      "mkdir -p $c/dev/net",
      "[ -e $c/dev/net/tun ] || mount -o bind /dev/net/tun $c/dev/net/tun 2>/dev/null || true",

      // /dev/fd 等符号链接（官方也建）喵
      // 官方建的是 chroot 里的 /dev/fd 等符号链接喵
      "[ -e $c/dev/fd ] || ln -s /proc/self/fd $c/dev/fd 2>/dev/null || true",
      "[ -e $c/dev/stdin ] || ln -s /proc/self/fd/0 $c/dev/stdin 2>/dev/null || true",
      "[ -e $c/dev/stdout ] || ln -s /proc/self/fd/1 $c/dev/stdout 2>/dev/null || true",
      "[ -e $c/dev/stderr ] || ln -s /proc/self/fd/2 $c/dev/stderr 2>/dev/null || true",

      // DNS：把设备当前的 DNS 写进 chroot喵
      "true > $c/etc/resolv.conf",
      // 注意 Kotlin 里 $ 要转义成 \$ 否则会被当成变量插值喵
      "for i in 1 2 3 4; do d=\$(getprop net.dns\$i); [ -n \"\$d\" ] && echo \"nameserver \$d\" >> $c/etc/resolv.conf; done",
      "echo 'nameserver 208.67.222.222' >> $c/etc/resolv.conf",
      "echo 'nameserver 208.67.220.220' >> $c/etc/resolv.conf",
      "chmod 664 $c/etc/resolv.conf 2>/dev/null || true",

      // hosts 与主机名喵
      "echo '127.0.0.1 localhost kali' > $c/etc/hosts",
      "echo '::1 localhost ip6-localhost ip6-loopback' >> $c/etc/hosts",
      "echo kali > $c/proc/sys/kernel/hostname 2>/dev/null || true",

      // 开启转发（代理/内网渗透要用）喵
      "sysctl -w net.ipv4.ip_forward=1 2>/dev/null || echo 1 > /proc/sys/net/ipv4/ip_forward 2>/dev/null || true",
    )
  }

  /** 卸载（设置里可选）喵 */
  fun unmount(): Pair<Boolean, String> {
    if (!hasRoot()) return false to "没有 root 权限"
    // 官方 killkali：会先杀掉 kali 进程再卸载，比直接 umount 干净喵
    val ctx = appContext
    if (ctx != null) {
      val (ok, log) = NhScripts.unmount(ctx)
      if (!isMounted()) return true to "已卸载 Kali chroot"
      return false to "卸载失败：${log.takeLast(140)}"
    }
    val points = listOf("sdcard", "system", "sys", "proc", "dev/pts", "dev/shm", "dev")
    val cmd = points.joinToString("; ") { "umount -l $CHROOT/$it 2>/dev/null || true" }
    su(cmd)
    return !isMounted() to if (!isMounted()) "已卸载 Kali chroot" else "卸载失败"
  }

  // ==================== 环境探针喵 ====================

  /**
   * 探测当前 shell 的 PATH 和 HOME 喵。
   *
   * 用来判断「终端到底在 Android shell 还是 Kali shell 里」——
   * 这是主人报的 `claude` 报 `/root` 不存在的根因所在喵。
   */
  fun shellEnvProbe(): Pair<String, String> {
    val out = su("echo __PATH__=\$PATH; echo __HOME__=\$HOME")
    val path = out.firstOrNull { it.startsWith("__PATH__=") }
      ?.removePrefix("__PATH__=").orEmpty()
    val home = out.firstOrNull { it.startsWith("__HOME__=") }
      ?.removePrefix("__HOME__=").orEmpty()
    return path to home
  }

  /**
   * 在 chroot 里探测某个命令是否存在喵。
   * 用来确认 Kali 侧的 node / claude / python3 是不是齐的喵。
   */
  fun probeKaliBinary(chroot: String = CHROOT, bin: String): String {
    val out = su(
      "chroot $chroot /bin/sh -c 'command -v $bin 2>/dev/null || echo __NOTFOUND__' 2>/dev/null"
    )
    val line = out.firstOrNull { it.isNotBlank() }.orEmpty()
    return if (line.isBlank() || line.contains("__NOTFOUND__")) "未找到" else line.trim()
  }

  /**
   * 检查 chroot 内某个路径是否可访问（用 chroot 内的 shell 测，不用 Android 的）喵。
   */
  fun probeChrootPath(chroot: String = CHROOT, path: String): Boolean {
    val out = su(
      "chroot $chroot /bin/sh -c 'cd $path 2>/dev/null && echo __OK__' 2>/dev/null"
    )
    return out.any { it.contains("__OK__") }
  }
}
