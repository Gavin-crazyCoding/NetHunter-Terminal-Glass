package com.offsec.nhterm.dolphy.ir

import android.hardware.ConsumerIrManager
import android.content.Context
import android.os.Bundle
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/** 红外遥控码库页喵：浏览 assets 里 Flipper / 电视遥控码 */
class IrLibraryActivity : AppCompatActivity() {
  private val ir by lazy { getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager }
  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_ir_universal))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_ir_universal_desc)))

    val files = runCatching { assets.list("") ?: emptyArray() }.getOrDefault(emptyArray())
    val card = GlassUi.card(this)
    val entries = listOf("Flipper" to "Flipper 通用红外码库", "tv_best_remotes" to "电视遥控码库", "ir_jammer" to "红外干扰码")
    entries.forEachIndexed { i, (dir, desc) ->
      card.addView(GlassUi.row(this, dir, desc, "📺") { show(dir) })
      if (i != entries.lastIndex) card.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, card))
  }

  private fun show(dir: String) {
    val list: List<String> = runCatching {
      (assets.list(dir)?.toList() ?: emptyList()).take(50)
    }.getOrDefault(emptyList())
    androidx.appcompat.app.AlertDialog.Builder(this, R.style.DialogStyle)
      .setTitle(dir)
      .setMessage(if (list.isEmpty()) "（空目录）喵" else list.joinToString("\n"))
      .setPositiveButton(android.R.string.ok, null)
      .show()
  }
}
