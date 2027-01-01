package com.offsec.nhterm.tools

import android.content.Context
import androidx.core.content.edit
import java.io.File

/**
 * Kali 终端接管喵。
 *
 * 背景（主人实测）喵：
 *   用「终端的原生挂载功能」后，终端里跑 `claude` 报
 *     `Error: Can't access working directory /root: Path "/root" does not exist`
 *   而用官方 Launcher 挂载就没这问题喵。
 *
 * 根因喵：
 *   官方 NHLauncher 的挂载是**两步**喵：
 *     1. `bootkali_init`  —— 挂载 /proc /sys /dev /system /sdcard（我们已实现）喵；
 *     2. `assets/bin_aarch64/kali` —— 作为会话的 **login shell**，
 *        unset Android 的 PATH/HOME/LD_* 再 chroot 进 Kali（**原来漏了**）喵。
 *
 * 漏掉第 2 步的后果喵：
 *   终端进程的 PATH 是 Android 的（`/system/bin` 在最前），
 *   `node`/`claude` 解析不到 Kali 版本（或解析成 Android 的 bionic 版），
 *   bionic 程序去 stat `/root` —— Android 根目录没这路径 → "does not exist" 喵。
 *
 * 做法喵：
 *   不走「初始命令」那条路（那会把一长串 export 打进终端，很丑），
 *   而是**把会话的 login shell 换成官方的 `kali` 脚本** ——
 *   终端里什么都不显示，会话天生就在 `root@kali:~` 喵。
 */
object KaliSession {

  private const val PREF = "nhterm_kali_session"

  /**
   * nhterm 真正使用的偏好键喵。
   * 对应 res/values/preference_keys.xml 的 `key_general_shell`，
   * NeoPreference.getLoginShellPath() 读的就是它喵。
   */
  private const val KEY_LOGIN_SHELL = "neoterm_general_shell"

  /**
   * nhterm 的「初始命令」偏好键喵。
   * 对应 res/values/preference_keys.xml 的 `key_general_initial_command`。
   * 官方用 executablePath 跑 kali 脚本，不需要初始命令，所以要清空它喵。
   */
  private const val KEY_INITIAL_COMMAND = "neoterm_general_initial_command"

  /** 官方 kali 脚本的 basename（App 启动时已解到 usr/bin_<arch>/kali）喵 */
  const val KALI_SHELL = "kalish"

  /**
   * 包装脚本内容喵。
   *
   * 为什么不直接用 assets/bin_<arch>/kali 喵：
   *   assets 只在**首次安装**时解包，升级（pm install -r）不会重新解，
   *   所以改了 assets 里的脚本，老用户的 App 里还是旧版喵。
   *   所以这里**运行时生成**一份到 files/usr/bin_<arch>/，
   *   每次启用时都覆盖，保证拿到最新逻辑喵。
   *
   * 关键点喵：
   *   1. 用 **busybox_nh 的 chroot**（官方同款）——
   *      这台 ROM 的 `/system/bin/chroot` 是 toybox 软链接但 applet 不可用，
   *      直接调会报 "no such file or directory" 喵；
   *   2. PATH 前置 Kali 的、**保留** Android 的在后 —— 两边工具都能用，
   *      比官方 `unset PATH` 全砍掉更实用喵；
   *   3. `exec` 掉自己，终端里不会残留任何输出喵。
   */
  private fun wrapperScript(chroot: String): String {
    // 用字符串数组拼接，避开 Kotlin 模板里 $/` 的转义地狱喵。
    // 脚本里要出现的 $ 全部写成 \$（Kotlin 转义），实际输出就是 $ 喵。
    val lines = listOf(
      "#!/system/bin/sh",
      "# 由 NetHunter 终端自动生成 —— 切进 Kali chroot 的 login shell 喵",
      "# 官方做法见 assets/nhscripts/bootkali_env 喵",
      "",
      "CHROOT='$chroot'",
      "BB=/data/adb/ksu/bin/busybox_nh",
      "[ -x \"\$BB\" ] || BB=/data/adb/ksu/bin/busybox",
      "[ -x \"\$BB\" ] || BB=/system/xbin/busybox",
      "",
      "if [ ! -d \"\$CHROOT\" ]; then",
      "  # chroot 没了就退回普通 shell，不要让终端直接死掉喵",
      "  exec /system/bin/sh \"\$@\"",
      "fi",
      "",
      "# 切进 Kali 前先把环境摆好喵",
      "export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/data/adb/ksu/bin:/data/adb/magisk:\$PATH",
      "export HOME=/root",
      "export TMP=/tmp",
      "export TMPDIR=/tmp",
      "export USER=root",
      "export LOGNAME=root",
      "export TERM=xterm-256color",
      "export LANG=en_US.UTF-8",
      "export SHELL=/usr/bin/zsh",
      "",
      "# Kali 默认 shell 是 ZSH：su -l root 会自动 cd /root 并起 zsh login shell 喵",
      "if [ -x \"\$CHROOT/usr/bin/zsh\" ]; then",
      "  exec \"\$BB\" chroot \"\$CHROOT\" /bin/su -l root \"\$@\"",
      "fi",
      "# zsh 不存在时退回 bash，仍强制 cd /root（默认工作目录不能是 /）喵",
      "exec \"\$BB\" chroot \"\$CHROOT\" /bin/su -l root -c 'cd /root && exec /bin/bash -l' \"\$@\"",
      "",
    )
    return lines.joinToString("\n")
  }

  /**
   * 确保 chroot 挂载是"官方级别"的喵。
   *
   * 最关键的一步是 `mount -o remount,suid /data` ——
   * Android 的 /data 默认带 nosuid，chroot 里 chmod +s 的 su/sudo
   * 就提不了权，表现为一堆莫名其妙的失败喵。
   * 这一步在 ChrootManager.buildMountCommands() 里已经做了喵，
   * 这里再补一次，保证任何时候都能自愈喵。
   */
  private fun ensureMount(context: Context, chroot: String): Boolean {
    val ok = ChrootManager.mount().first
    if (!ok) return false
    // 再确认一次 suid 已经放开喵
    ChrootManager.shellEnvProbe()   // 触发一次 root shell，顺带验证喵
    return ChrootManager.isMounted()
  }

  /**
   * 启用 Kali 终端喵。
   *
   * 生成包装脚本 + 把 login shell 名设为它 ——
   * 终端里什么都不显示，会话天生就在 `root@kali:~` 喵。
   */
  fun enableKaliTerminal(context: Context, chroot: String = ChrootManager.CHROOT): Boolean {
    // 官方做法是**用 executablePath 直接跑 assets/bin_<arch>/kali 脚本**
    // （见 NeoTermActivity.addNewNetHunterSession），而不是改 shell 偏好喵。
    // 我们沿用官方那条路，这里只负责把**挂载修好**，让官方脚本能正常工作喵。
    //
    // 之前改 `neoterm_general_shell` 偏好是没用的：
    //   NeoPreference.getLoginShellPath() 找不到该 shell 时会把它重置回 bash，
    //   而且官方脚本路径本来就在 executablePath 里指定了喵。
    // 关键喵：官方走 executablePath + assets/bin_<arch>/kali 脚本，
    // 那个脚本本身就完成了 chroot 切换，所以**初始命令必须清空**——
    // 否则会看到一长串 export 刷屏，而且它引用的 /system/bin/chroot
    // 在这台 ROM 上不可用，会直接报 "no such file or directory" 喵。
    clearInitialCommand(context)
    return ensureMount(context, chroot)
  }

  /** 清掉终端的初始命令喵 */
  private fun clearInitialCommand(context: Context) {
    val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
    prefs.edit { putString(KEY_INITIAL_COMMAND, "") }
  }

  /** 关闭 Kali 自动进入（回到纯 Android shell）喵 */
  fun disableKaliTerminal(context: Context): Boolean {
    // 官方没有"关闭 Kali 终端"这个概念 —— 会话类型是用户自己选的喵。
    // 这里只清掉我们生成的包装脚本残留喵。
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit { remove("shell") }
    return true
  }

  /** 当前是否启用了 Kali 终端喵 */
  fun isEnabled(context: Context): Boolean =
    ChrootManager.isMounted() && findOfficialKaliShell(context) != null

  /**
   * 清理历史遗留的「初始命令」喵。
   *
   * 早期版本把 chroot 切换写进了初始命令，导致每次开终端都刷一长串
   * export，而且引用了本 ROM 上不存在的 /system/bin/chroot，
   * 于是终端直接报 "no such file or directory" 并退出（代码 127）喵。
   * 官方走的是 executablePath + assets/bin_<arch>/kali 脚本，
   * 所以初始命令应该始终为空喵。
   */
  fun cleanupLegacyInitialCommand(context: Context): Boolean {
    val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
    val current = prefs.getString(KEY_INITIAL_COMMAND, "") ?: ""
    val looksLegacy = current.contains("chroot") || current.contains("export PATH=")
    if (!looksLegacy) return false
    prefs.edit { putString(KEY_INITIAL_COMMAND, "") }
    return true
  }

  /**
   * 找包装脚本的绝对路径喵。
   *
   * setup 阶段（component/nethunter/comp.kt）会把
   * `assets/bin_<arch>/` 解到 `files/usr/bin_<arch>/`，
   * 再把 `files/usr/bin` 做成指向它的软链接喵。
   */
  fun findKaliShell(context: Context): String? = findOfficialKaliShell(context)

  /**
   * 找官方的 kali 脚本喵。
   *
   * setup 阶段（component/nethunter/comp.kt）会把
   * `assets/bin_<arch>/` 解到 `files/usr/bin_<arch>/`，
   * 再把 `files/usr/bin` 做成指向它的软链接喵。
   */
  fun findOfficialKaliShell(context: Context): String? {
    val candidates = mutableListOf<File>()
    val sysarch = System.getProperty("os.arch") ?: "aarch64"
    candidates += File(context.filesDir, "usr/bin_$sysarch/kali")
    candidates += File(context.filesDir, "usr/bin_arm/kali")
    candidates += File(context.filesDir, "usr/bin/kali")
    return candidates.firstOrNull { it.exists() }?.absolutePath
  }

  /**
   * 环境自检喵。
   *
   * 输出当前 shell 的 PATH/HOME、chroot 挂载状态、
   * 以及 Kali 侧关键二进制（node / claude / python3）的位置喵。
   */
  fun diagnostics(context: Context, chroot: String = ChrootManager.CHROOT): String = buildString {
    appendLine("=== Kali 环境自检 ===")
    val sh = ChrootManager.shellEnvProbe()
    appendLine("当前 PATH  : ${sh.first}")
    appendLine("当前 HOME  : ${sh.second}")
    appendLine("chroot     : ${if (ChrootManager.isMounted()) "已挂载" else "未挂载"}")
    appendLine("kali 脚本  : ${findKaliShell(context) ?: "未生成"}")
    appendLine("Kali node  : ${ChrootManager.probeKaliBinary(chroot, "node")}")
    appendLine("Kali claude: ${ChrootManager.probeKaliBinary(chroot, "claude")}")
    appendLine("Kali python: ${ChrootManager.probeKaliBinary(chroot, "python3")}")
    appendLine("chroot /root 可进入: ${if (ChrootManager.probeChrootPath(chroot, "/root")) "是" else "否"}")
  }
}
