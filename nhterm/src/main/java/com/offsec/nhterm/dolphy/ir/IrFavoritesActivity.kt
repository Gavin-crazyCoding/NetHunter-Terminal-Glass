package com.offsec.nhterm.dolphy.ir

import android.os.Bundle
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import org.json.JSONArray

/** 红外收藏页喵 */
class IrFavoritesActivity : AppCompatActivity() {
  private lateinit var box: LinearLayout
  private val prefs by lazy { getSharedPreferences("nh_dolphy_ir_fav", MODE_PRIVATE) }
  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_ir_favorites))
    box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(box)
    render()
  }

  private fun render() {
    box.removeAllViews()
    val arr = runCatching { JSONArray(prefs.getString("favs", "[]")) }.getOrDefault(JSONArray())
    val card = GlassUi.card(this)
    if (arr.length() == 0) {
      box.addView(android.widget.TextView(this).apply {
        text = getString(R.string.dolphy_ir_fav_empty)
        setTextColor(android.graphics.Color.parseColor("#99FFFFFF"))
        textSize = 13f
      })
      return
    }
    for (i in 0 until arr.length()) {
      val name = arr.optString(i)
      card.addView(GlassUi.row(this, name, getString(R.string.dolphy_ir_fav_desc), "⭐") {})
      if (i != arr.length() - 1) card.addView(GlassUi.divider(this))
    }
    box.addView(GlassUi.spaced(this, card))
  }
}
