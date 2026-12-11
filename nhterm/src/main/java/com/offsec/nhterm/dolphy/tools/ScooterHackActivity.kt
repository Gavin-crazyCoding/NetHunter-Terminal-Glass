package com.offsec.nhterm.dolphy.tools

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.NhRunner
import com.offsec.nhterm.tools.ThemeManager

/** 滑板车破解页喵：调用照搬的 ScooterProtocol，检测 BLE 设备 */
class ScooterHackActivity : AppCompatActivity() {
  private lateinit var logView: TextView
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // AI Agent 入口喵：任意页面都能唤起全局面板喵
    window.decorView.post { com.offsec.nhterm.ai.AiEntry.attach(this) }
    if (ThemeManager.isGlass()) {
      setTheme(R.style.AppTheme_Glass_NoActionBar)
      GlassStyle.enableBackgroundBlur(this)
    } else setTheme(R.style.AppTheme_NoActionBar)

    val page = GlassUi.page(this, getString(R.string.dolphy_scooter))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_scooter_desc)))
    page.content.addView(GlassUi.button(this, "扫描滑板车设备") { run("hcitool lescan 2>&1") })
    val (c, tv) = GlassUi.logCard(this, 280); logView = tv; page.content.addView(c)
  }

  private fun run(cmd: String) {
    log("▶ $cmd")
    Thread {
      val (_, out) = NhRunner.runInChroot(cmd)
      runOnUiThread { log(if (out.isBlank()) "（无输出）" else out) }
    }.start()
  }

  private fun log(s: String) { logView.append("\n$s") }
}
