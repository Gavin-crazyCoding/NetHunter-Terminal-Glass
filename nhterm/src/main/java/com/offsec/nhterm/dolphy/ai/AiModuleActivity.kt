package com.offsec.nhterm.dolphy.ai

import android.graphics.Color
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** AI 模块页喵：配置 OpenAI 兼容接口并测试连接 */
class AiModuleActivity : AppCompatActivity() {
  private lateinit var urlEt: EditText
  private lateinit var keyEt: EditText
  private lateinit var logView: TextView
  private val prefs by lazy { getSharedPreferences("nh_dolphy_ai", MODE_PRIVATE) }

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_ai_module))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_ai_desc)))

    val card = GlassUi.card(this)
    val (uw, u) = GlassUi.input(this, "Base URL", "https://api.example.com/v1", prefs.getString("url", "") ?: "")
    urlEt = u; card.addView(uw); card.addView(GlassUi.divider(this))
    val (kw, k) = GlassUi.input(this, "API Key", "sk-...", prefs.getString("key", "") ?: "")
    keyEt = k; card.addView(kw)
    page.content.addView(GlassUi.spaced(this, card))

    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_ai_save)) {
      prefs.edit().putString("url", urlEt.text.toString()).putString("key", keyEt.text.toString()).apply()
      log("✓ 配置已保存喵")
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_ai_test)) { test() })

    val (logCard, tv) = GlassUi.logCard(this, 220)
    logView = tv
    page.content.addView(logCard)
  }

  private fun test() {
    val base = urlEt.text.toString().trim().trimEnd('/')
    if (base.isBlank()) { log("✗ 请先填 Base URL 喵"); return }
    log("▶ 测试 $base/models ...")
    Executors.newSingleThreadExecutor().execute {
      val result = runCatching {
        val conn = URL("$base/models").openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        keyEt.text.toString().takeIf { it.isNotBlank() }?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
        val code = conn.responseCode
        conn.disconnect()
        "HTTP $code"
      }.getOrElse { "✗ ${it.message}" }
      runOnUiThread { log(result) }
    }
  }

  private fun log(s: String) { logView.append("\n$s") }
}
