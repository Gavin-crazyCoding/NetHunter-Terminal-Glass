package com.offsec.nhterm.dolphy.bt

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * BLE 广播攻击页喵（对应 Dolphy 的 BLE Spam / Bond Spam）。
 *
 * 5 种攻击模式：Fast Pair、Continuity、Swift Pair、Easy Setup、全部轮播喵。
 * 核心逻辑在 [BleSpamEngine] 里，用纯 Thread 循环广播喵。
 */
class BleSpamActivity : AppCompatActivity() {

  private lateinit var engine: BleSpamEngine
  private lateinit var statusView: TextView
  private lateinit var logView: TextView
  private var selected: BleSpamEngine.Mode = BleSpamEngine.Mode.FAST_PAIR

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_ble_spam))
    engine = BleSpamEngine(this)

    // 状态卡喵
    val statusCard = GlassUi.card(this)
    statusView = TextView(this).apply {
      textSize = 13.5f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@BleSpamActivity, 16), GlassUi.dp(this@BleSpamActivity, 14),
        GlassUi.dp(this@BleSpamActivity, 16), GlassUi.dp(this@BleSpamActivity, 14),
      )
    }
    statusCard.addView(statusView)
    page.content.addView(GlassUi.spaced(this, statusCard))

    // 模式选择喵
    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_spam_mode)))
    val modeCard = GlassUi.card(this)
    BleSpamEngine.MODES.forEachIndexed { i, mode ->
      modeCard.addView(GlassUi.row(this, mode.label, "", if (mode == selected) "●" else "○") {
        selected = mode
        refreshModes(modeCard)
      })
      if (i != BleSpamEngine.MODES.size - 1) modeCard.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, modeCard))

    // 启动/停止喵
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_spam_start)) {
      if (engine.isRunning()) engine.stop() else requestAndStart()
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_spam_stop)) {
      engine.stop()
      updateStatus()
    })

    // 日志喵
    val (logCard, tv) = GlassUi.logCard(this, 260)
    logView = tv
    page.content.addView(logCard)
    logView.text = engine.diagnose()

    updateStatus()
  }

  override fun onDestroy() {
    super.onDestroy()
    engine.stop()
  }

  private fun requestAndStart() {
    if (Build.VERSION.SDK_INT >= 31) {
      if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) !=
        PackageManager.PERMISSION_GRANTED
      ) {
        requestPermissions(
          arrayOf(
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
          ),
          2001,
        )
        return
      }
    }
    engine.start(selected) { msg -> runOnUiThread { appendLog(msg) } }
    updateStatus()
  }

  override fun onRequestPermissionsResult(
    code: Int, perms: Array<out String>, results: IntArray,
  ) {
    super.onRequestPermissionsResult(code, perms, results)
    if (results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }) {
      requestAndStart()
    } else {
      Toast.makeText(this, R.string.dolphy_bt_need_perm, Toast.LENGTH_SHORT).show()
    }
  }

  private fun refreshModes(card: LinearLayout) {
    // 简单重建：更新每行的图标喵
    for (i in 0 until card.childCount) {
      val v = card.getChildAt(i)
      if (v is LinearLayout) {
        val mode = BleSpamEngine.MODES.getOrNull(i / 2) ?: continue
        val last = v.getChildAt(v.childCount - 1)
        if (last is TextView) last.text = if (mode == selected) "●" else "○"
      }
    }
  }

  private fun updateStatus() {
    statusView.text = when {
      !engine.available() -> getString(R.string.dolphy_spam_no_hw)
      engine.isRunning() -> getString(R.string.dolphy_spam_running, selected.label)
      else -> getString(R.string.dolphy_spam_idle)
    }
    statusView.setTextColor(
      Color.parseColor(if (engine.isRunning()) "#8CFFB0" else "#B3FFFFFF")
    )
  }

  private fun appendLog(s: String) {
    logView.append("\n$s")
    updateStatus()
  }
}
