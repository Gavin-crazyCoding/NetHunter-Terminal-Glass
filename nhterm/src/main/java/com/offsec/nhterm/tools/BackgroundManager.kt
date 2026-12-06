package com.offsec.nhterm.tools

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.net.Uri
import androidx.core.content.edit

/**
 * 终端背景美化喵：支持纯色 / 图片 / 视频三种背景。
 *
 * 选择放在 NetHunter 自己三点菜单 →「外观与背景」里喵。
 * 终端字符区（TerminalView）本身仍是黑底半透明，背景画在它下面一层，
 * 这样字符可读性与背景美观可以兼得喵。
 */
object BackgroundManager {
  private const val PREF = "nhterm_tools"

  private const val KEY_TYPE = "bg_type"          // none | color | image | video
  private const val KEY_URI = "bg_uri"            // 图片/视频的 content:// 或文件路径
  private const val KEY_COLOR = "bg_color"        // 纯色值
  private const val KEY_DIM = "bg_dim"            // 背景压暗程度 0..100
  private const val KEY_TERM_ALPHA = "term_alpha" // 终端黑底不透明度 0..100

  const val TYPE_NONE = "none"
  const val TYPE_COLOR = "color"
  const val TYPE_IMAGE = "image"
  const val TYPE_VIDEO = "video"

  private var prefs: SharedPreferences? = null

  fun init(context: Context) {
    if (prefs == null) {
      prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }
  }

  fun type(): String = prefs?.getString(KEY_TYPE, TYPE_NONE) ?: TYPE_NONE
  fun setType(v: String) = prefs?.edit { putString(KEY_TYPE, v) } ?: Unit

  fun uri(): String? = prefs?.getString(KEY_URI, null)
  fun setUri(v: String?) = prefs?.edit { putString(KEY_URI, v) } ?: Unit

  fun color(): Int = prefs?.getInt(KEY_COLOR, Color.BLACK) ?: Color.BLACK
  fun setColor(v: Int) = prefs?.edit { putInt(KEY_COLOR, v) } ?: Unit

  /** 背景压暗，0 = 原样，100 = 全黑（保证字符可读）喵 */
  fun dim(): Int = prefs?.getInt(KEY_DIM, 55) ?: 55
  fun setDim(v: Int) = prefs?.edit { putInt(KEY_DIM, v.coerceIn(0, 100)) } ?: Unit

  /** 终端黑底的不透明度：0 = 完全透出背景，100 = 纯黑喵 */
  fun termAlpha(): Int = prefs?.getInt(KEY_TERM_ALPHA, 30) ?: 30
  fun setTermAlpha(v: Int) = prefs?.edit { putInt(KEY_TERM_ALPHA, v.coerceIn(0, 100)) } ?: Unit

  fun resolvedUri(): Uri? = uri()?.let { runCatching { Uri.parse(it) }.getOrNull() }

  fun reset() {
    prefs?.edit {
      putString(KEY_TYPE, TYPE_NONE)
      remove(KEY_URI)
      putInt(KEY_COLOR, Color.BLACK)
      putInt(KEY_DIM, 55)
      putInt(KEY_TERM_ALPHA, 30)
    }
  }
}
