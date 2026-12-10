package com.offsec.nhterm.tools

/**
 * 会话退出诊断喵。
 *
 * 为什么需要喵：
 *   现在会话挂掉只会在终端里留一行
 *     `[Process completed (code 1) - press Enter]`
 *   用户完全不知道发生了什么 ——
 *   是 chroot 没挂？是 su 被拒？是 zsh 不存在？
 *   这个对象把「退出码 + 当时的 chroot 状态」翻译成
 *   一句人话 + 一条可执行的修复动作喵。
 */
object SessionDiagnostics {

  /** 诊断结论喵 */
  data class Diagnosis(
    /** 一句话原因（给用户看）喵 */
    val reason: String,
    /** 修复建议（可空）喵 */
    val suggestion: String?,
    /** 是否值得自动修一次喵 */
    val autoHealable: Boolean,
  )

  /**
   * 根据退出码和当前环境推断原因喵。
   *
   * @param exitCode 进程退出码（负数表示被信号杀掉）喵
   */
  fun diagnose(exitCode: Int): Diagnosis {
    val mounted = ChrootManager.isMounted()
    val procOk = runCatching {
      java.io.File("${ChrootManager.CHROOT}/proc").list()?.size ?: 0
    }.getOrDefault(0) > 10
    val chrootDir = runCatching {
      java.io.File(ChrootManager.CHROOT).isDirectory
    }.getOrDefault(false)

    // ---- 先看信号类死法喵 ----
    if (exitCode < 0) {
      return when (-exitCode) {
        9 -> Diagnosis(
          "会话被系统强制结束（SIGKILL）",
          "通常是内存不足或 App 被后台清理；可以关掉其他大内存应用再试",
          false
        )
        31 -> Diagnosis(
          "会话被系统调用拦截（SIGSYS）",
          "这是 chroot 在非 root 上下文里执行导致的；点「自愈」重新挂载即可",
          true
        )
        13 -> Diagnosis(
          "管道破裂（SIGPIPE）",
          "上一个进程已退出，向它写数据被拒；重新开会话即可",
          false
        )
        else -> Diagnosis(
          "会话被信号 ${-exitCode} 终止",
          null,
          false
        )
      }
    }

    // ---- 再看环境类死法喵 ----
    if (!chrootDir) {
      return Diagnosis(
        "找不到 Kali chroot 目录",
        "chroot 可能已被卸载或删除；请先安装 Kali rootfs",
        false
      )
    }
    if (!mounted) {
      return Diagnosis(
        "Kali chroot 没有挂载好",
        "点「自愈」或「挂载」重新挂载，然后重开会话",
        true
      )
    }
    if (!procOk) {
      return Diagnosis(
        "chroot 的 /proc 是空的",
        "这会让 claude / node 找不到工作目录；点「自愈」修复",
        true
      )
    }

    // ---- 最后按退出码猜喵 ----
    return when (exitCode) {
      0 -> Diagnosis("会话正常结束", null, false)
      1 -> Diagnosis(
        "命令返回了错误（退出码 1）",
        "往上翻一屏看具体报错；如果是 zsh 启动失败，试试「自愈」",
        false
      )
      126 -> Diagnosis(
        "命令无法执行（退出码 126）",
        "文件没有执行权限；chmod +x 后再试",
        false
      )
      127 -> Diagnosis(
        "找不到命令（退出码 127）",
        "这个程序没装，或者 PATH 里没有它；可以试试「自愈」修挂载",
        false
      )
      130 -> Diagnosis(
        "被 Ctrl+C 中断（退出码 130）",
        null,
        false
      )
      137 -> Diagnosis(
        "进程被 OOM 杀掉（退出码 137）",
        "内存不足；关掉其他应用或减少并发任务",
        false
      )
      else -> Diagnosis(
        "会话结束（退出码 $exitCode）",
        null,
        false
      )
    }
  }

  /**
   * 把诊断结果格式化成终端里的一行提示喵。
   *
   * 紧跟在 `[Process completed ...]` 后面显示，
   * 这样用户一眼就知道为什么喵。
   */
  fun format(d: Diagnosis): String {
    val sb = StringBuilder()
    sb.append("\r\n\u001B[33m┌─ 会话诊断\u001B[0m\r\n")
    sb.append("\u001B[33m│\u001B[0m ").append(d.reason).append("\r\n")
    d.suggestion?.let {
      sb.append("\u001B[33m│\u001B[0m \u001B[36m建议：\u001B[0m").append(it).append("\r\n")
    }
    sb.append("\u001B[33m└─\u001B[0m\r\n")
    return sb.toString()
  }
}
