package com.offsec.nhterm.tools

import java.io.File

/**
 * Kali 命令历史读取器喵。
 *
 * 为什么需要喵：
 *   chroot 里的 `.zsh_history` 已经攒了三千多条，
 *   但终端 App 完全用不上 ——
 *   用户在手机上按方向键上只能翻**当前会话**的那几条喵。
 *   把历史接进补全系统，敲几个字母就能翻出以前跑过的长命令喵。
 *
 * 支持的格式喵：
 *   - zsh 普通格式：一行一条命令喵
 *   - zsh extended 格式：`: 1700000000:0;实际命令` （冒号数字开头）喵
 *   - bash 格式：一行一条，忽略 `#` 开头的注释喵
 */
object KaliHistory {

  /** 历史文件相对 chroot 的候选路径喵（按优先级）喵 */
  private val CANDIDATES = listOf(
    "/root/.zsh_history",
    "/root/.bash_history",
    "/home/kali/.zsh_history",
    "/home/kali/.bash_history",
  )

  /** 缓存：避免每次敲键都读 128KB 文件喵 */
  @Volatile
  private var cache: List<String> = emptyList()

  @Volatile
  private var cacheStamp: Long = 0L

  /**
   * 读出全部历史命令喵（去重、保序，最新的在最后）喵。
   *
   * @param chroot chroot 根目录喵
   * @param max    最多返回多少条（从最新的往回取）喵
   */
  fun load(chroot: String = ChrootManager.CHROOT, max: Int = 2000): List<String> {
    val file = CANDIDATES
      .map { File(chroot + it) }
      .firstOrNull { it.isFile }

    if (file == null) return emptyList()

    // 文件没变就直接用缓存喵
    val stamp = file.lastModified()
    if (stamp == cacheStamp && cache.isNotEmpty()) {
      return cache.takeLast(max)
    }

    val parsed = runCatching { parse(file) }.getOrDefault(emptyList())
    cache = parsed
    cacheStamp = stamp
    return parsed.takeLast(max)
  }

  /** 解析历史文件喵 */
  private fun parse(file: File): List<String> {
    val out = ArrayList<String>()
    val seen = HashSet<String>()
    // 多行命令的拼接缓冲喵：zsh 里续行写成 `\` 结尾喵
    val pending = StringBuilder()

    file.forEachLine { raw ->
      val line = decode(raw).trim()

      // ---- 处理多行命令喵 ----
      if (pending.isNotEmpty()) {
        // 续行：接着拼喵
        pending.append(' ').append(line.removeSuffix("\\").trim())
        if (!line.endsWith("\\")) {
          // 拼完了，落盘喵
          emit(pending.toString(), out, seen)
          pending.setLength(0)
        }
        return@forEachLine
      }
      if (line.endsWith("\\")) {
        // 新的一条多行命令开始喵
        pending.append(line.removeSuffix("\\").trim())
        return@forEachLine
      }

      emit(line, out, seen)
    }

    // 文件读完了但还有没拼完的，也收下喵
    if (pending.isNotEmpty()) emit(pending.toString(), out, seen)
    return out
  }

  /** 收一条命令（做过滤 + 去重）喵 */
  private fun emit(raw: String, out: MutableList<String>, seen: MutableSet<String>) {
    val line = raw.trim()
    if (line.isEmpty()) return
    // 太长的不要（会撑爆补全列表）喵
    if (line.length > 400) return
    // 续行拼接的中间产物（纯反斜杠、纯 EOF 之类）不要喵
    if (line == "\\" || line.equals("EOF", ignoreCase = true)) return
    // 纯控制命令不要喵
    if (line == "exit" || line == "clear" || line == "history") return
    // 乱码/控制字符太多的跳过喵（历史文件偶尔会有编码坏掉的条目）喵
    val bad = line.count { it.code < 0x20 || it.code == 0xFFFD }
    if (bad > 0) return
    if (seen.add(line)) out.add(line)
  }

  /**
   * 把 zsh extended 历史解成真实命令喵。
   *
   * 格式长这样喵：
   *   `: 1700000000:0;ls -la`
   * 其中 `: <时间戳>:<耗时>;` 是前缀，后面的才是命令喵。
   */
  private fun decode(raw: String): String {
    if (!raw.startsWith(": ")) return raw
    val semi = raw.indexOf(';')
    if (semi < 0 || semi == raw.length - 1) return raw
    // 前缀必须是 `: 数字:数字;` 才算 extended 格式喵
    val head = raw.substring(2, semi)
    val parts = head.split(':')
    if (parts.size >= 2 && parts[0].trim().toLongOrNull() != null) {
      return raw.substring(semi + 1)
    }
    return raw
  }

  /**
   * 按前缀过滤历史喵（给补全用）喵。
   *
   * @param prefix 用户已经敲的前缀喵
   * @param limit  最多返回几条喵
   */
  fun complete(prefix: String, limit: Int = 12): List<String> {
    if (prefix.isBlank()) return emptyList()
    val needle = prefix.lowercase()
    return load()
      .asReversed()
      .filter { it.length > prefix.length && it.lowercase().startsWith(needle) }
      .distinct()
      .take(limit)
  }

  /** 强制刷新缓存喵（用户清过历史时用）喵 */
  fun invalidate() {
    cacheStamp = 0L
    cache = emptyList()
  }
}
