package com.offsec.nhterm.component.completion

import java.io.File

interface ICandidateProvider {
  val providerName: String
  fun provideCandidates(text: String): List<CompletionCandidate>?
  fun canComplete(text: String): Boolean
}

open class FileCompletionProvider : ICandidateProvider {
  override val providerName: String
    get() = "NeoTermProvider.FileCompletionProvider"

  override fun provideCandidates(text: String): List<CompletionCandidate>? {
    var file = File(text)
    var filter: ((File) -> Boolean)? = null

    if (!file.isDirectory) {
      val partName = file.name
      file = file.parentFile!!
      filter = { pathname -> pathname.name.startsWith(partName) }
    }

    return generateCandidateList(file, filter)
  }

  override fun canComplete(text: String): Boolean {
    return text.startsWith(File.separatorChar) || text.startsWith("\\./")
  }

  private fun listDirectory(path: File, filter: ((File) -> Boolean)?): Array<out File>? {
    return if (filter != null) path.listFiles(filter) else path.listFiles()
  }

  private fun generateCandidateList(file: File, filter: ((File) -> Boolean)?) =
    if (file.canRead()) listDirectory(file, filter)?.map {
      val candidate = CompletionCandidate(it.name)
      candidate.description = generateDesc(it)
      candidate.displayName = generateDisplayName(it)
      candidate
    }?.toList()
    else listOf()

  open fun generateDisplayName(file: File): String {
    return if (file.isDirectory) "${file.name}/" else file.name
  }

  open fun generateDesc(file: File): String? {
    return null
  }
}

class ProgramCompletionProvider : FileCompletionProvider() {
  override val providerName: String
    get() = "NeoTermProvider.ProgramCompletionProvider"


  override fun generateDesc(file: File): String? {
    return if (file.canExecute()) "<Program>" else super.generateDesc(file)
  }
}

/**
 * Kali 命令历史补全提供器喵。
 *
 * 把 chroot 里 `.zsh_history` / `.bash_history` 攒下的命令
 * 接进终端的补全列表 —— 敲几个字母就能翻出以前跑过的长命令喵。
 *
 * 注意喵：它注册在**最前面**（优先级最高），
 * 但 canComplete 只在「输入里有内容且不像路径」时才返回 true，
 * 所以不会抢掉文件补全的活喵。
 */
class HistoryCompletionProvider : ICandidateProvider {
  override val providerName: String
    get() = "NeoTermProvider.HistoryCompletionProvider"

  override fun canComplete(text: String): Boolean {
    val t = text.trim()
    if (t.isEmpty()) return false
    // 路径类交给 FileCompletionProvider 喵
    if (t.startsWith("/") || t.startsWith("./") || t.startsWith("~/")) return false
    // 只补第一个词（命令本身）喵，含空格的说明已经敲过参数了喵
    if (t.contains(' ')) return false
    return true
  }

  override fun provideCandidates(text: String): List<CompletionCandidate>? {
    val t = text.trim()
    if (t.isEmpty()) return null
    val hits = runCatching {
      com.offsec.nhterm.tools.KaliHistory.complete(t, 12)
    }.getOrDefault(emptyList())
    if (hits.isEmpty()) return null
    return hits.map { cmd ->
      CompletionCandidate(cmd).apply {
        // 补全列表里只显示命令本身，太长的截一下喵
        displayName = if (cmd.length > 60) cmd.take(57) + "..." else cmd
        description = "历史命令"
      }
    }
  }
}
