package com.offsec.nhterm.tools

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * NetHunter 终端本体的语言切换喵（中 / 英）。
 *
 * AppCompat 1.6.1 的 setApplicationLocales 在 API 33+ 走系统 AppLocaleManager，
 * 低版本由 AppCompat 内部处理并重建 Activity，对 XML android:text 全部生效喵。
 *
 * 语言偏好与工具面板共用一份 SharedPreferences，切换点也统一在面板的
 * 「中 / EN」按钮——一次切换，终端本体 + 工具面板一起变喵。
 */
object LocaleHelper {
  private const val PREF = "nhterm_tools"
  private const val KEY_APP_LANG = "app_lang"

  fun init(context: Context) {
    val prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    val lang = prefs.getString(KEY_APP_LANG, ToolI18n.ZH) ?: ToolI18n.ZH
    applyLocale(lang)
  }

  /** 当前 App 语言：zh / en喵 */
  fun current(): String {
    val locales = AppCompatDelegate.getApplicationLocales()
    val tag = locales.get(0)?.language ?: ""
    return if (tag.startsWith("zh")) ToolI18n.ZH else ToolI18n.EN
  }

  /** 切换并持久化，返回切换后的语言喵 */
  fun toggle(context: Context): String {
    val next = if (current() == ToolI18n.ZH) ToolI18n.EN else ToolI18n.ZH
    val prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    prefs.edit().putString(KEY_APP_LANG, next).apply()
    applyLocale(next)
    return next
  }

  fun applyLocale(lang: String) {
    val locale = if (lang == ToolI18n.ZH) Locale.SIMPLIFIED_CHINESE else Locale.ENGLISH
    val locales = LocaleListCompat.create(locale)
    if (AppCompatDelegate.getApplicationLocales() != locales) {
      AppCompatDelegate.setApplicationLocales(locales)
    }
  }

  /** 供 attachBaseContext 使用（兼容个别机型需要手动 wrap）喵 */
  fun wrappedContext(context: Context): Context {
    val lang = current()
    val locale = if (lang == ToolI18n.ZH) Locale.SIMPLIFIED_CHINESE else Locale.ENGLISH
    Locale.setDefault(locale)
    val config = Configuration(context.resources.configuration)
    config.setLocale(locale)
    return context.createConfigurationContext(config)
  }
}
