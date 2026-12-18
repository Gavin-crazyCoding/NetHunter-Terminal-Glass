package com.offsec.nhterm.ssh

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * 双栏文件管理器的辅助模型喵。
 *
 * 对齐 MT 管理器「快速入门」手册里的功能：
 *   双窗口操作 / 同步 / 多选（全选·反选·类选）/ 书签 / 过滤 / 路径跳转。
 */

/** 统一的文件条目（本地与远程共用）喵 */
data class FbEntry(
  val name: String,
  val isDir: Boolean,
  val size: Long = 0,
  val mtime: Long = 0,
  val link: Boolean = false,
)

/** 一栏的身份喵 */
enum class FbSide { LOCAL, REMOTE }

/** 本地根目录域喵 */
enum class FbScope { SDCARD, CHROOT }

/**
 * 过滤器喵。
 *
 * 语法（对齐 MT 2.14.3 / 2.18.4）：
 *   - 普通文字：包含匹配（忽略大小写）
 *   - `xxx`：包含 xxx
 *   - `!xxx`：不包含 xxx
 *   - `/regex`：正则匹配
 *   - `!/regex`：正则不匹配
 */
object FbFilter {
  fun matches(name: String, query: String): Boolean {
    if (query.isBlank()) return true
    return try {
      when {
        query.startsWith("!/") && query.length > 2 ->
          !Regex(query.substring(2), RegexOption.IGNORE_CASE).containsMatchIn(name)
        query.startsWith("/") && query.length > 1 ->
          Regex(query.substring(1), RegexOption.IGNORE_CASE).containsMatchIn(name)
        query.startsWith("!") && query.length > 1 ->
          !name.contains(query.substring(1), ignoreCase = true)
        else -> name.contains(query, ignoreCase = true)
      }
    } catch (e: Exception) {
      // 正则写错了就退化成普通包含匹配，别让列表空白喵
      name.contains(query, ignoreCase = true)
    }
  }

  fun filter(entries: List<FbEntry>, query: String): List<FbEntry> =
    if (query.isBlank()) entries else entries.filter { matches(it.name, query) }
}

/** 扩展名（类选用）喵 */
fun FbEntry.ext(): String {
  if (isDir) return ""
  val i = name.lastIndexOf('.')
  return if (i > 0) name.substring(i).lowercase() else ""
}

/**
 * 书签存储喵。
 *
 * 分本地书签与远程书签，各存一组路径字符串喵。
 */
object FbBookmarks {
  private const val PREF = "nhterm_sftp_bookmarks"
  private const val KEY_LOCAL = "local"
  private const val KEY_REMOTE = "remote"
  private const val MAX = 50

  private fun prefs(c: Context): SharedPreferences =
    c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

  private fun key(side: FbSide) = if (side == FbSide.LOCAL) KEY_LOCAL else KEY_REMOTE

  fun list(c: Context, side: FbSide): List<String> =
    prefs(c).getString(key(side), "")!!
      .split("\n")
      .filter { it.isNotBlank() }

  fun add(c: Context, side: FbSide, path: String) {
    if (path.isBlank()) return
    val cur = list(c, side).toMutableList()
    cur.remove(path)
    cur.add(0, path)
    while (cur.size > MAX) cur.removeAt(cur.size - 1)
    prefs(c).edit { putString(key(side), cur.joinToString("\n")) }
  }

  fun remove(c: Context, side: FbSide, path: String) {
    val cur = list(c, side).filter { it != path }
    prefs(c).edit { putString(key(side), cur.joinToString("\n")) }
  }

  fun contains(c: Context, side: FbSide, path: String): Boolean =
    list(c, side).contains(path)
}
