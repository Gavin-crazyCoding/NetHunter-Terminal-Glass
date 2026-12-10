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
    if (!needed.all { mounts.contains("$CHROOT/$it ") }) return false
    // /proc 必须真的有内容喵（空目录 = 挂载失败）喵
    return runCatching { File("$CHROOT/proc").list()?.isNotEmpty() == true }
      .getOrDefault(false)
  }

  /**
   * 单项挂载的健康状态喵。
   *
   * @param name      挂载点名（proc / sys / dev / dev/pts / system / sdcard）喵
   * @param mounted   内核挂载表里有没有它喵
   * @param healthy   不只是挂了，而且**真的能用**喵
   * @param detail    人话说明（给健康面板显示）喵
   */
  data class MountItem(
    val name: String,
    val mounted: Boolean,
    val healthy: Boolean,
    val detail: String,
  )

  /**
   * 逐项体检 chroot 喵。
   *
   * 为什么要逐项看喵：
   *   isMounted() 只回答「能不能用」，
   *   出问题时用户根本不知道是哪一项坏的。
   *   这个函数把每一项的状态和原因都摊开，
   *   配合「一键自愈」就能自己修好喵。
   */
  fun healthReport(): List<MountItem> {
    val mounts = runCatching { File("/proc/mounts").readText() }.getOrDefault("")
    fun lineOf(m: String) = mounts.lines().firstOrNull { it.contains(" $CHROOT/$m ") }

    return listOf(
      run {
        val line = lineOf("proc")
        val entries = runCatching { File("$CHROOT/proc").list()?.size ?: 0 }.getOrDefault(0)
        // /proc 挂了但里面是空的 = 挂载失败（Android 的 namespace 隔离会导致静默失败）喵
        val healthy = line != null && entries > 10
        MountItem(
          "proc", line != null, healthy,
          when {
            line == null -> "未挂载（claude/node 会找不到 /proc/self/cwd）"
            entries <= 10 -> "挂载了但是空的（$entries 项）—— 需要自愈"
            else -> "正常（$entries 项）"
          }
        )
      },
      run {
        val line = lineOf("sys")
        MountItem("sys", line != null, line != null, if (line != null) "正常" else "未挂载")
      },
      run {
        val line = lineOf("dev")
        val hasNull = File("$CHROOT/dev/null").exists()
        val healthy = line != null && hasNull
        MountItem(
          "dev", line != null, healthy,
          when {
            line == null -> "未挂载（设备节点全部缺失）"
            !hasNull -> "挂载了但没有 /dev/null"
            else -> "正常"
          }
        )
      },
      run {
        val line = lineOf("dev/pts")
        val ptsCount = runCatching { File("$CHROOT/dev/pts").list()?.size ?: 0 }.getOrDefault(0)
        val healthy = line != null
        MountItem(
          "dev/pts", line != null, healthy,
          when {
            line == null -> "未挂载（su 会认为不是终端，会话空白）"
            ptsCount == 0 -> "已挂载（当前无活动终端）"
            else -> "正常（$ptsCount 个 pts）"
          }
        )
      },
      run {
        val line = lineOf("system")
        MountItem("system", line != null, line != null, if (line != null) "正常" else "未挂载（部分工具找不到 Android 命令）")
      },
      run {
        val line = lineOf("sdcard")
        val canList = runCatching { File("$CHROOT/sdcard").list()?.isNotEmpty() == true }.getOrDefault(false)
        MountItem(
          "sdcard", line != null, line != null && canList,
          when {
            line == null -> "未挂载（chroot 内看不到 /sdcard）"
            !canList -> "已挂载但内容为空"
            else -> "正常"
          }
        )
      },
    )
  }

  /**
   * 一键自愈喵：把能修的挂载项都修一遍，再返回新的体检结果喵。
   */
  fun healAll(): Pair<Boolean, List<MountItem>> {
    // 顺序很重要喵：/proc 必须最先修，因为后面很多判断都依赖它喵
    runCatching { ensureProc() }
    runCatching { fixDevpts() }
    runCatching { ensureSdcard() }
    // 还缺的话走一次完整挂载喵
    if (!isMounted()) {
      runCatching { mount() }
    }
    val report = healthReport()
    return report.all { it.healthy } to report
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
    // 关键喵：挂载点存在不等于 /proc 真的能用喵。
    // 如果之前 mount -t proc 失败过，$MNT/proc 会是个**空目录**，
    // 于是 chroot 里没有 /proc/self、/proc/self/cwd，
    // 而 claude（Node SEA 单文件应用）正是靠 readlink("/proc/self/cwd")
    // 来定位工作目录的 —— 拿不到就报
    //   "Can't access working directory /root: Path /root does not exist" 喵。
    // 所以每次都先自愈 /proc 喵。
    ensureProc()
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
  /**
   * 确保 chroot 的 `/proc` 真的挂上了、而且**内容非空** 喵。
   *
   * 为什么这么较真喵：
   *   `mount -t proc proc $MNT/proc` 偶尔会因为旧挂载还在而失败，
   *   结果 $MNT/proc 只是个空目录 —— 挂载点"存在"，但里面什么都没有。
   *   chroot 里于是没有 /proc/self、/proc/self/cwd，
   *   而 claude（Node SEA）就是靠 readlink("/proc/self/cwd")
   *   来确定工作目录的，拿不到就直接报
   *     "Can't access working directory /root: Path /root does not exist" 喵。
   *   这也是「官方 Launcher 挂载后一切正常、我们挂载就报错」的最隐蔽差异喵。
   */
  /**
   * 找一个能用的 busybox 喵。
   *
   * 官方 bootkali_init 也是用 `$BUSYBOX mount ...` 来挂 chroot 的，
   * 它自带一个 busybox_nh（NetHunter 装 chroot 时会放到 /data/adb/ksu/bin）喵。
   */
  private fun busybox(): String {
    val candidates = listOf(
      "/data/adb/ksu/bin/busybox_nh",
      "/data/adb/ksu/bin/busybox",
      "/data/adb/magisk/busybox",
      "/system/xbin/busybox",
    )
    return candidates.firstOrNull { File(it).exists() } ?: "busybox"
  }

  fun ensureProc() {
    val c = CHROOT
    // 已经有内容就不用折腾了喵
    val hasContent = runCatching {
      File("$c/proc").list()?.isNotEmpty() == true
    }.getOrDefault(false)
    if (hasContent) return

    // 关键喵：必须用 **busybox 的 mount**，不能用系统的 mount 喵！
    // Android 12+ 对 mount 做了 namespace 隔离，
    // 用 toybox 的 mount 在 App 的上下文里会「静默失败」——
    // 命令返回 0，但挂载根本没发生，结果 $MNT/proc 就是个空目录喵。
    // busybox_nh（NetHunter 自带）走的是另一条路径，能挂成功喵。
    val bb = busybox()
    val umountOut = runCatching {
      su("$bb umount -l $c/proc 2>/dev/null; $bb umount $c/proc 2>/dev/null; true")
    }.getOrDefault(emptyList())
    val mountOut = runCatching {
      su("mkdir -p $c/proc; $bb mount -t proc proc $c/proc; echo __MOUNTED__")
    }.getOrDefault(emptyList())
    android.util.Log.i("ChrootManager", "ensureProc umount=$umountOut mount=$mountOut")
    // 同时写到 App 私有目录，方便用 /proc/<pid>/root 读喵
    runCatching {
      val ctx = appContext
      if (ctx != null) {
        java.io.File(ctx.filesDir, "proc_diag.log").appendText(
          "ensureProc umount=$umountOut mount=$mountOut\n"
        )
      }
    }
    // 还是空的就没辙了，至少记录下来喵
    val ok = runCatching {
      File("$c/proc").list()?.isNotEmpty() == true
    }.getOrDefault(false)
    if (!ok) {
      android.util.Log.w("ChrootManager", "ensureProc: $c/proc is still empty")
    }
  }

  /**
   * 确保 chroot 的 /dev/pts 是**独立的 devpts 实例**喵。
   *
   * 官方 bootkali_init 就是这么做的（mount -t devpts devpts $MNT/dev/pts），
   * 这样 chroot 里的 /dev 树是「自洽」的喵。
   * 如果它是宿主 /dev/pts 的 bind，路径解析会跨过 chroot 边界，
   * Node/claude 用 getcwd() 拿到的路径就解析不到，
   * 于是报 "Can't access working directory /root" 喵。
   */
  fun fixDevpts() {
    val c = CHROOT
    val current = runCatching { File("/proc/mounts").readText() }.getOrDefault("")
    val line = current.lines().firstOrNull { it.contains(" $c/dev/pts ") }
    // 已经是独立 devpts 就好了喵
    if (line != null && line.startsWith("devpts ")) return
    runCatching { su("umount -l $c/dev/pts 2>/dev/null; umount $c/dev/pts 2>/dev/null; true") }
    runCatching {
      su("mkdir -p $c/dev/pts; mount -t devpts devpts $c/dev/pts")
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
      // 关键喵：/dev 必须用 **tmpfs**（官方 bootkali_init 的做法），
      // 不能用 `bind /dev` 喵！
      //
      // 原因：bind /dev 时，chroot 里的 /dev/pts、/dev/net 等子挂载
      // 指向的是**宿主的 mount**，路径解析会跨过 chroot 边界，
      // 于是 Node/claude 这类程序用 getcwd()/readlink() 拿到的路径
      // 在自己的命名空间里对不上 ->
      //   "Can't access working directory /root: Path /root does not exist" 喵。
      //
      // 用 tmpfs 之后，chroot 里的 /dev 是「自洽」的，
      // getcwd() 返回的 /root 在 chroot 内能解析到，claude 就能正常工作喵。
      // 官方做法：bind 宿主的 /dev，然后在里面独立挂 devpts 喵。
      // 注意：之前试过用 tmpfs 挂 /dev，结果 claude 反而报
      // "Can't access working directory /root/projects" ——
      // 因为 tmpfs 会让 chroot 里的 /dev 与宿主的 /dev 脱节，
      // 设备节点(/dev/null 等)全没了，Node 初始化时就失败喵。
      // 所以必须照搬官方的 bind 做法喵。
      "mountpoint -q $c/dev || mount -o bind /dev $c/dev",
      "mountpoint -q $c/dev/pts || mount -t devpts devpts $c/dev/pts",
      "[ -e $c/dev/null ] || mknod -m 666 $c/dev/null c 1 3",
      "[ -e $c/dev/zero ] || mknod -m 666 $c/dev/zero c 1 5",
      "[ -e $c/dev/full ] || mknod -m 666 $c/dev/full c 1 7",
      "[ -e $c/dev/random ] || mknod -m 666 $c/dev/random c 1 8",
      "[ -e $c/dev/urandom ] || mknod -m 666 $c/dev/urandom c 1 9",
      "[ -e $c/dev/tty ] || mknod -m 666 $c/dev/tty c 5 0",
      "[ -e $c/dev/console ] || mknod -m 600 $c/dev/console c 5 1",
      "[ -e $c/dev/ptmx ] || ln -s /dev/pts/ptmx $c/dev/ptmx 2>/dev/null || true",
      "[ -e $c/dev/stdin ] || ln -s /proc/self/fd/0 $c/dev/stdin 2>/dev/null || true",
      "[ -e $c/dev/stdout ] || ln -s /proc/self/fd/1 $c/dev/stdout 2>/dev/null || true",
      "[ -e $c/dev/stderr ] || ln -s /proc/self/fd/2 $c/dev/stderr 2>/dev/null || true",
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
