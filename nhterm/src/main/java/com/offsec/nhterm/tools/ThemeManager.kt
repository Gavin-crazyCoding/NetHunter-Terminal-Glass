package com.offsec.nhterm.tools

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * NetHunter 终端外观模式喵：
 * - GLASS：液态玻璃（toolbar / 侧滑面板 / 卡片都走玻璃材质）
 * - CLASSIC：经典 NetHunter 界面（原生 #111111 toolbar + 不透明面板）
 *
 * 终端字符区（TerminalView）在两种模式下都保持黑底不变，保证可读性喵。
 */
object ThemeManager {
  private const val PREF = "nhterm_tools"
  private const val KEY_THEME = "ui_theme"
  const val GLASS = "glass"
  const val CLASSIC = "classic"

  private var prefs: SharedPreferences? = null

  fun init(context: Context) {
    if (prefs == null) {
      prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }
  }

  fun mode(): String = prefs?.getString(KEY_THEME, GLASS) ?: GLASS

  fun isGlass(): Boolean = mode() == GLASS

  /** 切换模式，返回切换后的模式喵 */
  fun toggle(): String {
    val next = if (isGlass()) CLASSIC else GLASS
    prefs?.edit { putString(KEY_THEME, next) }
    return next
  }

  fun set(mode: String) {
    prefs?.edit { putString(KEY_THEME, mode) }
  }

  fun label(english: Boolean): String = if (english) {
    if (isGlass()) "Classic UI" else "Liquid Glass"
  } else {
    if (isGlass()) "经典界面" else "液态玻璃"
  }
}
