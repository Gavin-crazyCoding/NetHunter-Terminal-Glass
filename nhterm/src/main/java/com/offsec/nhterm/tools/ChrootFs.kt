package com.offsec.nhterm.tools

import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * chroot 内文件系统访问（不依赖 libsu）喵。
 *
 * 为什么不用 libsu：
 *   本 App 的 Application 从未调用过 Shell.Config 初始化，
 *   `Shell.isAppGrantedRoot()` 会返回 null、`Shell.cmd()` 也只能跑非特权命令，
 *   于是浏览器会误判"无 root"直接退出喵。
 *
 * 改为直接 `Runtime.exec("su -c ...")`：
 *   - 不依赖任何第三方初始化
 *   - KernelSU / Magisk 的 su 都支持 `-c`
 *   - 输出按 UTF-8 读，路径用单引号包裹避免空格问题喵
 */
object ChrootFs {

  /** chroot 根目录喵 */
  const val ROOT = "/data/local/nhsystem/kali-arm64"

  /** Kali 里 root 用户的家目录 —— 文件浏览器默认落点喵 */
  const val HOME = "$ROOT/root"

  /**
   * root 探测结果缓存喵：只缓存「已授权」的结果，不缓存失败。
   *
   * 对齐 ZeroTermux-Next：一次拒绝不算永久结论，下次需要时仍会重新向用户申请喵。
   */
  @Volatile
  private var rootGranted: Boolean = false

  /** 判断 su 是否可用喵（失败不缓存，下次可重新申请） */
  fun hasRoot(): Boolean {
    if (rootGranted) return true
    val ok = runCatching {
      val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
      val out = p.inputStream.bufferedReader().readText()
      p.waitFor()
      out.contains("uid=0")
    }.getOrDefault(false)
    if (ok) rootGranted = true
    return ok
  }

  /** 授权被收回时重置（例如在 root 管理器里撤销了授权）喵 */
  fun resetRootState() { rootGranted = false }

  /**
   * 列出目录内容喵。
   * @param chrootPath chroot 内路径（如 /root/xxx）；传 null 用 [HOME]
   */
  fun list(chrootPath: String?): List<Entry> {
    val base = chrootPath ?: HOME
    val host = toHost(base)
    // 一次 su 调用搞定：名字 + 详情一起拿，避免 N 次弹授权喵
    // 输出格式：  <perms>|<size>|<isDir 1/0>|<isLink 1/0>|<name>
    val script = buildString {
      append("cd ").append(q(host)).append(" 2>/dev/null || exit 1; ")
      append("for f in * .[!.]*; do ")
      append("[ -e \"\$f\" ] || continue; ")
      append("p=\$(stat -c '%A' \"\$f\" 2>/dev/null); ")
      append("z=\$(stat -c '%s' \"\$f\" 2>/dev/null); ")
      append("if [ -d \"\$f\" ]; then d=1; else d=0; fi; ")
      append("if [ -L \"\$f\" ]; then l=1; else l=0; fi; ")
      append("echo \"\$p|\$z|\$d|\$l|\$f\"; done")
    }

    val lines = su(script)
    if (lines.isEmpty()) return emptyList()

    val entries = ArrayList<Entry>(lines.size)
    lines.forEach { line ->
      val seg = line.split("|", limit = 5)
      if (seg.size < 5) return@forEach
      val name = seg[4]
      if (name.isBlank() || name == "." || name == "..") return@forEach
      entries.add(
        Entry(
          name = name,
          path = base.trimEnd('/') + "/" + name,
          isDir = seg[2] == "1",
          isLink = seg[3] == "1",
          size = seg[1].toLongOrNull() ?: 0L,
          perms = seg[0],
        )
      )
    }
    return entries.sortedWith(
      compareByDescending<Entry> { it.isDir }.thenBy { it.name.lowercase() }
    )
  }

  /** 读文件（文本）喵 */
  fun readText(chrootPath: String, maxBytes: Int = 4 * 1024 * 1024): String? {
    val host = toHost(chrootPath)
    val lines = su("head -c $maxBytes ${q(host)} 2>/dev/null")
    val text = lines.joinToString("\n")
    return text.ifBlank { null }
  }

  /** 写文件（文本）喵 */
  fun writeText(chrootPath: String, content: String): Boolean {
    val host = toHost(chrootPath)
    // 先写到 /sdcard（App 可写），再 root 拷进 chroot 喵
    val tmp = "/data/local/tmp/.nhterm_edit_${System.currentTimeMillis()}"
    val okTmp = runCatching {
      java.io.File(tmp).writeText(content, Charsets.UTF_8)
      true
    }.getOrDefault(false)
    if (!okTmp) return false
    val out = su("cp ${q(tmp)} ${q(host)} && rm -f ${q(tmp)} && echo __OK__")
    return out.contains("__OK__")
  }

  /** chmod +x 喵 */
  fun makeExecutable(chrootPath: String): Boolean {
    val host = toHost(chrootPath)
    return su("chmod +x ${q(host)} && echo __OK__").contains("__OK__")
  }

  /** chroot 内路径 → 宿主真实路径喵 */
  fun toHost(chrootPath: String): String {
    if (chrootPath.startsWith(ROOT)) return chrootPath
    val cleaned = if (chrootPath.startsWith("/")) chrootPath else "/$chrootPath"
    return ROOT + cleaned
  }

  /** 宿主路径 → chroot 内路径喵（终端里执行用） */
  fun toChroot(hostPath: String): String =
    if (hostPath.startsWith(ROOT)) hostPath.removePrefix(ROOT) else hostPath

  /** 上一级目录喵 */
  fun parent(chrootPath: String): String? {
    val stripped = chrootPath.trimEnd('/')
    if (stripped == ROOT || stripped == "/" || stripped.isEmpty()) return null
    val idx = stripped.lastIndexOf('/')
    if (idx <= 0) return null
    val p = stripped.substring(0, idx)
    return if (p.length < ROOT.length) ROOT else p
  }

  /**
   * 执行 su 命令并取输出行喵。
   * @param join 多行结果的连接符
   */
  private fun su(cmd: String): List<String> {
    return runCatching {
      val p = ProcessBuilder("su", "-c", cmd)
        .redirectErrorStream(true)
        .start()
      val reader = BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8))
      val lines = ArrayList<String>()
      reader.forEachLine { lines.add(it) }
      p.waitFor()
      lines
    }.getOrDefault(emptyList())
  }

  /** 单引号安全包裹路径喵 */
  private fun q(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
