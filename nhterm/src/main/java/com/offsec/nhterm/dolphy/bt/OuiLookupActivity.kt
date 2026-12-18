package com.offsec.nhterm.dolphy.bt

import android.graphics.Color
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.dolphy_core.ble.smarthome.BleVendorDb
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * BLE 厂商识别页喵。
 *
 * 使用照搬过来的 [BleVendorDb]（Nmap OUI 库，1.4MB / 32000+ 条）：
 * 输入 MAC 地址，查出设备厂商喵。
 */
class OuiLookupActivity : AppCompatActivity() {

  private lateinit var macEt: EditText
  private lateinit var resultView: TextView

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_ble_tools))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_oui_hint)))

    val card = GlassUi.card(this)
    val (w, et) = GlassUi.input(
      this, "MAC 地址", "AA:BB:CC:DD:EE:FF",
    )
    macEt = et
    card.addView(w)
    page.content.addView(GlassUi.spaced(this, card))

    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_oui_query)) {
      query()
    })

    val resultCard = GlassUi.card(this)
    resultView = TextView(this).apply {
      text = getString(R.string.dolphy_oui_wait)
      textSize = 15f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@OuiLookupActivity, 16), GlassUi.dp(this@OuiLookupActivity, 16),
        GlassUi.dp(this@OuiLookupActivity, 16), GlassUi.dp(this@OuiLookupActivity, 16),
      )
    }
    resultCard.addView(resultView)
    page.content.addView(GlassUi.spaced(this, resultCard))
  }

  private fun query() {
    val mac = macEt.text.toString().trim()
    if (!Regex("([0-9A-Fa-f]{2}:){2,5}[0-9A-Fa-f]{2}").matches(mac)) {
      resultView.text = getString(R.string.dolphy_oui_bad)
      resultView.setTextColor(Color.parseColor("#FFB4A8"))
      return
    }
    val vendor = BleVendorDb.getVendorLabel(this, mac)
    resultView.text = if (vendor == "Unknown") {
      getString(R.string.dolphy_oui_unknown, mac)
    } else {
      getString(R.string.dolphy_oui_result, mac, vendor)
    }
    resultView.setTextColor(
      Color.parseColor(if (vendor == "Unknown") "#FFB4A8" else "#8CFFB0")
    )
  }
}
