package com.offsec.nhterm.dolphy.bt

import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.dolphy_core.bluetooth.whisperpair.BluetoothAudioManager
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * 音频扫描 / 蓝牙音频页喵。
 *
 * 使用照搬的 [BluetoothAudioManager]：
 * 连接蓝牙音频设备（A2DP/HFP）、查看状态、录音喵。
 */
class AudioScanActivity : AppCompatActivity() {

  private lateinit var statusView: TextView
  private lateinit var logView: TextView
  private var manager: BluetoothAudioManager? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // AI Agent 入口喵：任意页面都能唤起全局面板喵
    window.decorView.post { com.offsec.nhterm.ai.AiEntry.attach(this) }
    if (ThemeManager.isGlass()) {
      setTheme(R.style.AppTheme_Glass_NoActionBar)
      GlassStyle.enableBackgroundBlur(this)
    } else setTheme(R.style.AppTheme_NoActionBar)

    val page = GlassUi.page(this, getString(R.string.dolphy_audio_scan))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_audio_hint)))

    val card = GlassUi.card(this)
    statusView = TextView(this).apply {
      text = getString(R.string.dolphy_audio_ready)
      textSize = 14f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@AudioScanActivity, 16), GlassUi.dp(this@AudioScanActivity, 16),
        GlassUi.dp(this@AudioScanActivity, 16), GlassUi.dp(this@AudioScanActivity, 16),
      )
    }
    card.addView(statusView)
    page.content.addView(GlassUi.spaced(this, card))

    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_audio_init)) {
      initManager()
    })

    val (logCard, tv) = GlassUi.logCard(this, 260)
    logView = tv
    page.content.addView(logCard)
  }

  override fun onDestroy() {
    super.onDestroy()
    manager?.release()
  }

  private fun initManager() {
    try {
      manager = BluetoothAudioManager(this)
      manager?.initialize { ok ->
        runOnUiThread {
          statusView.text = if (ok) {
            getString(R.string.dolphy_audio_inited)
          } else {
            getString(R.string.dolphy_audio_fail)
          }
          statusView.setTextColor(
            Color.parseColor(if (ok) "#8CFFB0" else "#FFB4A8")
          )
          appendLog("initialize -> $ok")
        }
      }
    } catch (e: Exception) {
      statusView.text = getString(R.string.dolphy_audio_fail)
      appendLog("异常: ${e.message}")
    }
  }

  private fun appendLog(s: String) {
    logView.append("\n$s")
  }
}
