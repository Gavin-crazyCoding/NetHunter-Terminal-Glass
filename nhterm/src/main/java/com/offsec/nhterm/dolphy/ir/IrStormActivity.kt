package com.offsec.nhterm.dolphy.ir

import android.graphics.Color
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * IR Storm / Jammer 页喵。
 * 连续发射 1100 条红外命令，干扰附近红外设备喵。
 */
class IrStormActivity : AppCompatActivity() {

  private lateinit var engine: IrStormEngine
  private lateinit var statusView: TextView
  private lateinit var logView: TextView

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_ir_storm))
    engine = IrStormEngine(this)

    val statusCard = GlassUi.card(this)
    statusView = TextView(this).apply {
      textSize = 14f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@IrStormActivity, 16), GlassUi.dp(this@IrStormActivity, 16),
        GlassUi.dp(this@IrStormActivity, 16), GlassUi.dp(this@IrStormActivity, 16),
      )
    }
    statusCard.addView(statusView)
    page.content.addView(GlassUi.spaced(this, statusCard))

    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_ir_storm_hint)))

    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_ir_storm_start)) {
      engine.start { msg -> runOnUiThread { appendLog(msg) } }
      updateStatus()
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_spam_stop)) {
      engine.stop()
      updateStatus()
    })

    val (logCard, tv) = GlassUi.logCard(this, 280)
    logView = tv
    page.content.addView(logCard)

    updateStatus()
  }

  override fun onDestroy() {
    super.onDestroy()
    engine.stop()
  }

  private fun updateStatus() {
    val has = engine.available()
    statusView.text = when {
      !has -> getString(R.string.dolphy_ir_no_hw)
      engine.isRunning() -> getString(R.string.dolphy_ir_storm_running, engine.frameCount())
      else -> getString(R.string.dolphy_ir_storm_ready)
    }
    statusView.setTextColor(
      Color.parseColor(if (engine.isRunning()) "#8CFFB0" else if (has) "#B3FFFFFF" else "#FFB4A8")
    )
  }

  private fun appendLog(s: String) {
    logView.append("\n$s")
    updateStatus()
  }
}
