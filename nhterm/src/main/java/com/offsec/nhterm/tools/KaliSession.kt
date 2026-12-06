package com.offsec.nhterm.tools

import android.content.Context
import androidx.core.content.edit

/**
 * Kali 上下文切换喵。
 *
 * 背景（主人实测报的问题）喵：
 *   终端里跑 `claude` 报
 *     `Error: Can't access working directory /root: Path "/root" does not exist`
 *   原因不是 chroot 没挂好，而是**终端会话还活在 Android shell 里**：
 *     - 进程的 PATH 是 Android 的（`/system/bin` 在最前面），
 *       所以 `ls`、`node` 这些命令解析到的是 Android 的 bionic 版本喵；
 *     - Android 的 bionic 程序去 stat `/root`，Android 根目录下根本没这个路径，
 *       于是 Node 就报 "Path /root does not exist" 喵。
 *
 * 官方 NHLauncher 的解法是**两步**，缺一不可喵：
 *   1. `bootkali_init` —— 挂载 /proc /sys /dev /system /sdcard 等（我们已实现）喵；
 *   2. `assets/bin_aarch64/kali` —— 作为终端的「初始命令」，
 *      先 **unset 掉 Android 的 PATH/HOME/LD_* 再 chroot 进 Kali**，
 *      于是会话真正变成 Kali shell（`root@kali:~`）喵。
 *
 * 本模块照搬第 2 步的语义，但改用更稳的实现喵：
 *   不再 unset 整个 PATH，而是**把 Kali 的 PATH 放到最前面**，
 *   再 exec chroot —— 这样 chroot 内的命令优先命中 Kali 版本，
 *   同时 Android 工具（如 `adb`、`termux-*`）在 chroot 外依然可用喵。
 */
object KaliSession {

  private const val PREF = "nhterm_kali_session"

  /**
   * nhterm 真正使用的偏好键喵。
   * 对应 res/values/preference_keys.xml 里的 `key_general_initial_command`，
   * NeoPreference.getInitialCommand() 读的就是它喵。
   */
  private const val KEY_INITIAL_COMMAND = "neoterm_general_initial_command"

  /**
   * 生成「切进 Kali」的初始命令喵。
   *
   * 和官方 `bin_aarch64/kali` 的差别喵：
   *   官方是 `unset PATH` 后 chroot，会把 Android 工具全干掉；
   *   我们是 **Kali PATH 前置 + chroot**，两者都能用，更实用喵。
   */
  fun buildInitialCommand(chroot: String = ChrootManager.CHROOT): String {
    // 用普通字符串拼接，避开 raw string 里的引号地狱喵。
    // 注意 `$PATH` 要转义成 `\$PATH`（Kotlin 模板），否则会被当变量插值喵。
    return "export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin" +
      ":/data/adb/ksu/bin:/data/adb/magisk:\$PATH" +
      "; export HOME=/root" +
      "; export TMP=/tmp" +
      "; export TMPDIR=/tmp" +
      "; export USER=root" +
      "; export LOGNAME=root" +
      "; export TERM=xterm-256color" +
      "; export LANG=en_US.UTF-8" +
      "; exec su -c '/system/bin/chroot $chroot /bin/su -l root'"
  }

  /**
   * 把「切进 Kali」写成终端的初始命令喵。
   * 之后新建的终端会话会自动进入 Kali 环境喵。
   */
  fun enableKaliTerminal(context: Context, chroot: String = ChrootManager.CHROOT): Boolean {
    val cmd = buildInitialCommand(chroot)
    // 1) 优先写 App 自己的偏好（NeoPreference 读的就是这个）喵
    val applied = writeNeoPreference(context, cmd)
    // 2) 同时存一份到自己的 prefs，作为状态记录喵
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
      .edit { putString(KEY_INITIAL_COMMAND, cmd) }
    return applied
  }

  /** 关闭 Kali 自动进入（回到纯 Android shell）喵 */
  fun disableKaliTerminal(context: Context): Boolean {
    val cleared = writeNeoPreference(context, "")
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
      .edit { remove(KEY_INITIAL_COMMAND) }
    return cleared
  }

  /** 当前是否启用了 Kali 自动进入喵 */
  fun isEnabled(context: Context): Boolean =
    currentInitialCommand(context).contains("chroot ")

  /** 读取当前终端的初始命令喵 */
  fun currentInitialCommand(context: Context): String =
    readNeoPreference(context) ?: context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
      .getString(KEY_INITIAL_COMMAND, "") ?: ""

  // ==================== 偏好读写喵 ====================

  /**
   * nhterm 的偏好走 `PreferenceManager.getDefaultSharedPreferences(context)`
   * （见 component/config/comp.kt 的 NeoPreference），
   * 所以直接用同一个 API 写，就能被终端读到喵。
   */
  private fun writeNeoPreference(context: Context, value: String): Boolean = runCatching {
    val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
    prefs.edit { putString(KEY_INITIAL_COMMAND, value) }
    true
  }.getOrDefault(false)

  private fun readNeoPreference(context: Context): String? = runCatching {
    android.preference.PreferenceManager.getDefaultSharedPreferences(context)
      .getString(KEY_INITIAL_COMMAND, null)
  }.getOrNull()

  /**
   * 检查当前 shell 是否已经在 Kali 环境里喵。
   *
   * 判据：PATH 里 Kali 的 /usr/bin 在前，且 HOME=/root，
   * 并且 chroot 里的 /root 真的能进去喵。
   */
  fun diagnostics(chroot: String = ChrootManager.CHROOT): String = buildString {
    appendLine("=== Kali 环境自检 ===")
    val sh = ChrootManager.shellEnvProbe()
    appendLine("当前 PATH   : ${sh.first}")
    appendLine("当前 HOME   : ${sh.second}")
    appendLine("chroot 可用 : ${if (ChrootManager.isMounted()) "是" else "否（未挂载）"}")
    appendLine("Kali node   : ${ChrootManager.probeKaliBinary(chroot, "node")}")
    appendLine("Kali claude : ${ChrootManager.probeKaliBinary(chroot, "claude")}")
  }
}
