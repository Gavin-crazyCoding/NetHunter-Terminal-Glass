package com.offsec.nhterm.tools

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

/**
 * NetHunter 官方脚本执行器喵。
 *
 * 把 NHLauncher 的 `assets/scripts`（bootkali_init / killkali / chrootmgr）
 * 释放到 App 私有目录，再用 root 执行 —— 与官方 App 完全同一条路径喵。
 *
 * 为什么不自己拼 mount 命令：
 *   官方脚本处理了大量边界情况（bind /dev、system、tun、DNS、hosts、
 *   符号链接修复、六项 fs 完整性校验…），自己实现永远会漏喵。
 */
object NhScripts {

  private const val DIR = "nhscripts"

  /** 已释放脚本的目录（/data/data/<pkg>/files/nhscripts）喵 */
  fun scriptDir(context: Context): File =
    File(context.filesDir, DIR).also { it.mkdirs() }

  /**
   * 首次使用时把 assets 里的脚本释放出来，并补执行位喵。
   * 幂等：已经在就跳过喵。
   */
  fun ensure(context: Context) {
    val dir = scriptDir(context)
    // busybox_nh 也是必需的喵：官方 bootkali_init 第一步就检查它，
    // 系统里只有 KernelSU 自带的 busybox（名字不叫 busybox_nh），
    // 所以必须把 App 自带的这份释放出来并建个别名喵。
    val names = listOf(
      "bootkali_init", "bootkali_env", "bootkali_log", "killkali", "chrootmgr", "busybox_nh",
    )
    names.forEach { name ->
      val out = File(dir, name)
      val assetBytes = runCatching { context.assets.open("$DIR/$name").use { it.readBytes() } }.getOrNull()
        ?: return@forEach
      // 升级后必须刷新已释放脚本：旧版 chrootmgr 硬读官方 prefs 导致备份失败喵
      if (out.exists() && out.readBytes().contentEquals(assetBytes)) return@forEach
      runCatching {
        out.outputStream().use { it.write(assetBytes) }
      }
    }
    // 补执行位喵
    runCatching {
      val script = names.joinToString(" ") { "'${File(dir, it).absolutePath}'" }
      su("chmod 755 $script")
    }
    // 把 busybox_nh **实体复制**到可写且已在 PATH 里的目录喵。
    //
    // 三个坑都踩过了喵：
    //   1. /system/bin 是只读的（Android 10+），ln 会报 Read-only file system；
    //   2. 用 ln -sf 指向 files 目录，万一该目录不可达链接就失效
    //      （本机就出现过 "inaccessible or not found"）；
    //   3. bootkali_env 会自己 export PATH，所以那目录必须本来就在它的 PATH 里。
    // 所以直接 cp 实体文件到 /data/adb/ksu/bin（KernelSU）或 /data/adb/magisk喵。
    runCatching {
      val bb = File(dir, "busybox_nh").absolutePath
      su(
        "chmod 755 '$bb'; " +
        "for d in /data/adb/ksu/bin /data/adb/magisk /data/local/tmp; do " +
        "  if [ -d \"\$d\" ] && [ -w \"\$d\" ]; then " +
        "    cp -f '$bb' \"\$d/busybox_nh\" 2>/dev/null && " +
        "    chmod 755 \"\$d/busybox_nh\" 2>/dev/null && break; " +
        "  fi; " +
        "done"
      )
    }
  }

  /** 脚本绝对路径喵 */
  fun path(context: Context, name: String): String =
    File(scriptDir(context), name).absolutePath

  /**
   * 执行官方脚本喵。
   * @return 输出的每一行
   */
  fun run(context: Context, script: String, vararg args: String): List<String> {
    ensure(context)
    val full = buildString {
      // 保证 busybox_nh 能被 which 找到喵
      append("export PATH=/data/adb/ksu/bin:/data/adb/magisk:\$PATH; ")
      append("'").append(path(context, script)).append("'")
      args.forEach { append(" '").append(it.replace("'", "'\\''")).append("'") }
    }
    return su(full)
  }

  // ================== 官方五个动作喵 ==================

  /**
   * bootkali_init —— 官方挂载入口喵。
   *
   * **成功判据与官方完全一致：脚本退出码 == 0**。
   * 之前我靠输出文本匹配，脚本失败也报成功，这是主人说
   * "显示挂载成功但其实没挂载"的根因喵。
   */
  fun mount(context: Context): Pair<Boolean, String> {
    ensure(context)
    val cmd = "'${path(context, "bootkali_init")}'"
    val (code, out) = suWithCode(cmd)
    return (code == 0) to out.joinToString("\n")
  }

  /** killkali —— 官方卸载入口喵（同样看退出码） */
  fun unmount(context: Context): Pair<Boolean, String> {
    ensure(context)
    val cmd = "'${path(context, "killkali")}'"
    val (code, out) = suWithCode(cmd)
    return (code == 0) to out.joinToString("\n")
  }

  /** chrootmgr status（退出码 0 = 已挂载）喵 */
  fun status(context: Context): Boolean {
    ensure(context)
    val cmd = "'${path(context, "chrootmgr")}' -c 'status'"
    val (code, _) = suWithCode(cmd)
    return code == 0
  }

  /** chrootmgr -c findchroot喵 */
  /**
   * chrootmgr -c backup <chrootDir> <tarball> 喵。
   * 成功判据同官方：退出码 == 0。
   */
  fun backup(context: Context, chrootDir: String, tarball: String): Pair<Boolean, String> {
    ensure(context)
    val cmd = "'${path(context, "chrootmgr")}' -c " +
      NhRunner.shellQuote("backup $chrootDir $tarball")
    val (code, out) = suWithCode(cmd)
    return (code == 0) to out.joinToString("\n")
  }

  /** chrootmgr -c restore <tarball> <chrootDir> 喵 */
  fun restore(context: Context, tarball: String, chrootDir: String): Pair<Boolean, String> {
    ensure(context)
    val cmd = "'${path(context, "chrootmgr")}' -c " +
      NhRunner.shellQuote("restore $tarball $chrootDir")
    val (code, out) = suWithCode(cmd)
    return (code == 0) to out.joinToString("\n")
  }

  fun findChroot(context: Context): List<String> =
    run(context, "chrootmgr", "-c", "findchroot").filter { it.isNotBlank() }

  /**
   * 执行 su 命令，返回 (退出码, 输出行) 喵。
   *
   * 官方就是靠**脚本退出码**判断挂载成败的（resultCode == 0），
   * 而不是看输出里有没有 "success" 字样 —— 之前我用文本匹配，
   * 脚本明明失败了还会误判成功喵。
   */
  /** 正在跑的 su 子进程（AI 点「停止」时要能把它干掉）喵 */
  @Volatile private var activeProc: Process? = null

  /** 杀掉正在跑的子进程喵（只针对当前阻塞的 su 调用）喵 */
  fun cancelActive() {
    val p = activeProc
    activeProc = null
    runCatching { p?.destroyForcibly() }
  }

  private fun suWithCode(cmd: String): Pair<Int, List<String>> = runCatching {
    val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
    activeProc = p
    try {
      val lines = ArrayList<String>()
      BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).forEachLine { lines.add(it) }
      val code = p.waitFor()
      code to lines
    } finally {
      if (activeProc === p) activeProc = null
      runCatching { p.destroy() }
    }
  }.getOrDefault(-1 to emptyList())

  /** 公开版：执行 su 命令，返回 (退出码, 合并输出)喵 */
  fun suRaw(cmd: String): Pair<Int, String> {
    val (code, lines) = suWithCode(cmd)
    return code to lines.joinToString("\n")
  }

  /** 执行 su 命令并取输出喵 */
  private fun su(cmd: String): List<String> = runCatching {
    val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
    val lines = ArrayList<String>()
    BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).forEachLine { lines.add(it) }
    p.waitFor()
    lines
  }.getOrDefault(emptyList())
}
