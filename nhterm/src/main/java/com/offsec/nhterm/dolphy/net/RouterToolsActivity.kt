package com.offsec.nhterm.dolphy.net

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import org.json.JSONObject

/**
 * 路由器工具页喵（对应 Dolphy 的 Router Tools）。
 *
 * 从 assets/routers/ 下读 *.json，列出厂商与默认凭证（defaultLogins）。
 * 资产缺失或解析失败时回落到内置的一份常见列表，保证页面永远正常显示喵。
 */
class RouterToolsActivity : AppCompatActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_router_tools))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_router_hint)))

    val routers = loadRouters()
    page.content.addView(GlassUi.sectionTitle(
      this, getString(R.string.dolphy_router_count, routers.size)))
    val card = GlassUi.card(this)
    routers.forEachIndexed { i, r ->
      val kv = GlassUi.kv(this, r.first, r.second)
      card.addView(kv)
      if (i != routers.size - 1) card.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, card))
  }

  // 读 assets/routers 目录下的 json 文件，失败回落到内置列表喵
  private fun loadRouters(): List<Pair<String, String>> {
    val result = mutableListOf<Pair<String, String>>()
    runCatching {
      val files = assets.list("routers") ?: emptyArray()
      for (f in files.sorted()) {
        if (!f.endsWith(".json")) continue
        val text = assets.open("routers/$f").bufferedReader().use { it.readText() }
        val obj = JSONObject(text)
        val vendor = obj.optString("vendor", f.removeSuffix(".json"))
        val logins = obj.optJSONArray("defaultLogins")
        val parts = mutableListOf<String>()
        if (logins != null) {
          for (i in 0 until logins.length()) {
            val pair = logins.optJSONArray(i) ?: continue
            parts += "${pair.optString(0)} / ${pair.optString(1)}"
          }
        }
        result += vendor to (if (parts.isEmpty()) "—" else parts.joinToString(" · "))
      }
    }
    if (result.isEmpty()) {
      result += "TP-Link" to "admin / admin · admin / 1234"
      result += "Beeline" to "admin / admin · admin / 1234"
      result += "D-Link" to "admin / (空) · admin / admin"
      result += "Netgear" to "admin / password"
      result += "Huawei" to "admin / admin"
      result += "TP-Link (Archer)" to "admin / admin · admin / tplink"
    }
    return result
  }
}
