package com.offsec.nhterm.dolphy.bt

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.NhRunner
import com.offsec.nhterm.tools.ThemeManager

/** 蓝牙音频压力测试页喵 */
class BtAudioStressActivity : AppCompatActivity() {
  private lateinit var logView: TextView
  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_bt_audio_stress))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_bt_audio_stress_desc)))
    page.content.addView(GlassUi.button(this, "扫描蓝牙音频设备") {
      run("hcitool scan 2>&1")
    })
    page.content.addView(GlassUi.buttonGhost(this, "扫描 BLE 音频设备") {
      run("bluetoothctl list 2>&1; hcitool lescan 2>&1")
    })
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
