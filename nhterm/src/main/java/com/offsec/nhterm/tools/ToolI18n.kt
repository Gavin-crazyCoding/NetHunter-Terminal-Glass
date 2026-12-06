package com.offsec.nhterm.tools

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * 工具面板的多语言喵：中文 / 英文切换。
 *
 * 只管工具面板自己的文案（分类名、搜索提示、空态、收藏等）。
 * nhterm 本体的界面语言完全不动，避免影响终端喵。
 */
object ToolI18n {
  private const val PREF = "nhterm_tools"
  private const val KEY_LANG = "panel_lang"
  const val ZH = "zh"
  const val EN = "en"

  private var prefs: SharedPreferences? = null
  private var currentLang: String? = null

  fun init(context: Context) {
    if (prefs == null) {
      prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }
    if (currentLang == null) {
      currentLang = prefs?.getString(KEY_LANG, ZH) ?: ZH
    }
  }

  fun language(): String = currentLang ?: ZH

  fun isEnglish(): Boolean = language() == EN

  /** 切换语言，返回切换后的语言喵 */
  fun toggle(): String {
    val next = if (isEnglish()) ZH else EN
    currentLang = next
    prefs?.edit { putString(KEY_LANG, next) }
    // 同步切换 NetHunter 终端本体的语言喵
    LocaleHelper.applyLocale(next)
    return next
  }

  // ---- 分类名（对齐 NHLauncher 的 13 个 Kali 分类）喵 ----
  fun categoryName(id: Int): String = if (isEnglish()) {
    when (id) {
      ToolCategories.FAVOURITE_ID -> "Favourites"
      ToolCategories.GRAPHIC_ID -> "Form Tools"
      1 -> "Info Gathering"
      2 -> "Vuln Analysis"
      3 -> "Web Apps"
      4 -> "Database"
      5 -> "Password Attacks"
      6 -> "Wireless"
      7 -> "Reverse Eng."
      8 -> "Exploitation"
      9 -> "Sniffing & Spoofing"
      10 -> "Maintaining Access"
      11 -> "Forensics"
      12 -> "Reporting"
      13 -> "Social Engineering"
      else -> "Other"
    }
  } else {
    ToolCategories.nameOf(id)
  }

  // ---- UI 文案喵 ----
  fun title(): String = if (isEnglish()) "Tools" else "工具箱"
  fun subtitle(total: Int, cats: Int): String = if (isEnglish()) {
    "$total tools · $cats categories"
  } else {
    "$total 个工具 · $cats 个分类"
  }
  fun searchHint(): String = if (isEnglish()) "Search tools, commands..." else "搜索工具、命令或描述…"
  fun emptyCategory(): String = if (isEnglish()) "No tools in this category" else "这个分类下还没有工具"
  fun emptySearch(q: String): String = if (isEnglish()) "No tools matching \"$q\"" else "没有匹配 \"$q\" 的工具"
  fun footer(count: Int): String = if (isEnglish()) {
    "Tap to run · Long-press to favourite · $count shown"
  } else {
    "点按执行 · 长按收藏 · 当前 $count 条"
  }
  fun favouriteAdded(name: String): String = if (isEnglish()) "Added $name to favourites" else "已收藏 $name"
  fun favouriteRemoved(name: String): String = if (isEnglish()) "Removed $name from favourites" else "已取消收藏 $name"
  fun langLabel(): String = if (isEnglish()) "中" else "EN"
}
