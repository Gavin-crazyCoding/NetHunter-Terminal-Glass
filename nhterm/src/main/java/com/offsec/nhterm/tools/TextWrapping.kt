package com.offsec.nhterm.tools

import android.icu.text.BreakIterator
import android.icu.util.ULocale
import android.os.Build

/**
 * 中文按词断行工具喵（移植自 ZeroTermux-Next 的设计）。
 *
 * 为什么需要喵：
 *   Android 对中文是逐字断行的，会把「发行版」「扩展按键」这样的词拆开。
 *   这里用 ICU 分词找出词，再在词内字符间插入不可断行的 WORD JOINER（U+2060），
 *   视图换行时就会按词断，不会把一个词拆成两行喵。
 *
 * 注意喵：Word Joiner 是零宽字符，显示和存储前要 [plainText] 去掉喵。
 */
object TextWrapping {
  /** Word Joiner 字符喵（U+2060） */
  const val WORD_JOINER: Char = '\u2060'

  /** 通用词典会把它们拆开的产品词，强制保持完整喵 */
  private val GLOSSARY = listOf(
    "发行版", "运行方式", "原生环境", "扩展按键", "主题颜色", "外观模式",
    "默认打开页", "环境页", "已运行", "上次使用", "上次连接", "配置文件",
    "备份文件", "下载目录", "电池优化", "常驻通知", "自启动", "悬浮窗口",
    "安装包", "应用更新", "终端界面", "插件", "配对码", "软件源", "下载量",
    "首次配置", "命令行", "终端", "会话", "文件", "目录", "路径", "书签",
    "工具栏", "对话框", "输入法", "键盘", "字体", "背景", "透明度", "模糊",
    "密码", "私钥", "指纹", "主机", "端口", "用户名", "代理", "连接",
    "断开", "重连", "设置", "面板", "窗口", "菜单", "按钮", "列表",
  )

  private val glossaryPatterns by lazy {
    GLOSSARY.map { term ->
      Regex(term.toList().joinToString("$WORD_JOINER?") { Regex.escape(it.toString()) }) to
        term.toList().joinToString(WORD_JOINER.toString())
    }
  }

  /** ICU 分词器懒加载喵 */
  private val wordIterator by lazy {
    if (Build.VERSION.SDK_INT >= 24) BreakIterator.getWordInstance(ULocale.SIMPLIFIED_CHINESE)
    else null
  }

  /** 分段结果缓存（列表滚动时不重复算）喵 */
  private val cache = object : android.util.LruCache<String, String>(512) {
    override fun create(key: String): String = keepGlossaryTogether(segmentWords(key))
  }

  private fun isHan(c: Char): Boolean =
    Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HAN

  /**
   * 给中文插入不可断行标记喵。
   *
   * 非中文文本原样返回；已经处理过的缓存命中后立即返回喵。
   */
  fun keepWordsTogether(text: String): String {
    if (text.isEmpty() || text.none { isHan(it) }) return text
    return synchronized(cache) { cache[text] ?: createAndPut(text) }
  }

  private fun createAndPut(text: String): String {
    val v = keepGlossaryTogether(segmentWords(text))
    cache.put(text, v)
    return v
  }

  private fun keepGlossaryTogether(text: String): String =
    glossaryPatterns.fold(text) { result, (pattern, joined) ->
      if (pattern.containsMatchIn(result)) pattern.replace(result, joined) else result
    }

  private fun segmentWords(text: String): String {
    val words = wordIterator ?: return text
    // BreakIterator 不是线程安全的，这里加锁喵
    synchronized(this) {
      words.setText(text)
      val sb = StringBuilder(text.length * 2)
      var start = words.first()
      var end = words.next()
      var previous = ""
      while (end != BreakIterator.DONE) {
        val word = text.substring(start, end)
        // 单字词（用/在）不单独成行，跟后面汉字连一起喵
        if (previous.length == 1 && isHan(previous[0]) && word.isNotEmpty() && isHan(word[0])) {
          sb.append(WORD_JOINER)
        }
        if (word.length > 1 && word.any { isHan(it) }) {
          word.forEachIndexed { i, c ->
            if (i > 0) sb.append(WORD_JOINER)
            sb.append(c)
          }
        } else {
          sb.append(word)
        }
        previous = word
        start = end
        end = words.next()
      }
      return sb.toString()
    }
  }

  /** 去掉 Word Joiner，用于存储/文件名/输入框喵 */
  fun plainText(text: String): String = text.replace(WORD_JOINER.toString(), "")
}
