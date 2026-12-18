package com.offsec.nhterm.dolphy.tools

import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/** BadUSB 脚本库喵：列出 assets/bad_usb_scripts 并可查看内容 */
class BadUsbActivity : AppCompatActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_badusb_lib))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_badusb_hint)))

    val scripts: List<String> = runCatching {
      (assets.list("bad_usb_scripts")?.toList() ?: emptyList()).filter { it.endsWith(".txt") }
    }.getOrDefault(emptyList())

    if (scripts.isEmpty()) {
      page.content.addView(TextView(this).apply {
        text = getString(R.string.dolphy_no_scripts)
        setTextColor(Color.parseColor("#99FFFFFF"))
        textSize = 13f
      })
      return
    }

    val card = GlassUi.card(this)
    scripts.forEachIndexed { i, name ->
      card.addView(GlassUi.row(this, name, getString(R.string.dolphy_view_script), "⌨") {
        showScript(name)
      })
      if (i != scripts.lastIndex) card.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, card))
  }

  private fun showScript(name: String) {
    val content = runCatching {
      assets.open("bad_usb_scripts/$name").bufferedReader().use { it.readText() }
    }.getOrDefault("")

    androidx.appcompat.app.AlertDialog.Builder(this, R.style.DialogStyle)
      .setTitle(name)
      .setMessage(content.take(4000))
      .setPositiveButton(android.R.string.ok, null)
      .show()
  }
}
