package com.offsec.nhterm.dolphy.plugin

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/** 插件安全说明页喵 */
class PluginSecurityActivity : AppCompatActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_plugin_security))
    val card = GlassUi.card(this)
    val items = listOf(
      getString(R.string.dolphy_plugin_sec_1),
      getString(R.string.dolphy_plugin_sec_2),
      getString(R.string.dolphy_plugin_sec_3),
      getString(R.string.dolphy_plugin_sec_4),
      getString(R.string.dolphy_plugin_sec_5),
    )
    items.forEachIndexed { i, text ->
      val row = GlassUi.row(this, "${i + 1}.", text, "🛡") {}
      card.addView(row)
      if (i != items.size - 1) card.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, card))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_plugin_sec_note)))
  }
}
