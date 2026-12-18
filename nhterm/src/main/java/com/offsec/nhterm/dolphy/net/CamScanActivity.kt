package com.offsec.nhterm.dolphy.net

import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.dolphy_core.network.CameraNetworkScanner
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import kotlinx.coroutines.launch

/**
 * 摄像头扫描页喵。
 *
 * UI 是玻璃风格，扫描逻辑直接调用照搬过来的
 * [CameraNetworkScanner]（ONVIF WS-Discovery + 端口探测）喵。
 */
class CamScanActivity : AppCompatActivity() {

  private lateinit var statusView: TextView
  private lateinit var listContainer: LinearLayout
  private val found = LinkedHashMap<String, CameraNetworkScanner.FoundCamera>()

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_cam_scan))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_cam_hint)))

    val statusCard = GlassUi.card(this)
    statusView = TextView(this).apply {
      text = getString(R.string.dolphy_cam_idle)
      textSize = 14f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@CamScanActivity, 16), GlassUi.dp(this@CamScanActivity, 16),
        GlassUi.dp(this@CamScanActivity, 16), GlassUi.dp(this@CamScanActivity, 16),
      )
    }
    statusCard.addView(statusView)
    page.content.addView(GlassUi.spaced(this, statusCard))

    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_cam_start)) {
      startScan()
    })

    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_lan_found)))
    listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(listContainer)
  }

  private fun startScan() {
    found.clear()
    renderList()
    lifecycleScope.launch {
      val results = CameraNetworkScanner.scan(
        context = this@CamScanActivity,
        onProgress = { p ->
          statusView.text = "${p.stage} · ${(p.fraction * 100).toInt()}% · 发现 ${p.foundCount}"
        },
        onCamera = { cam ->
          found[cam.ip] = cam
          renderList()
        },
      )
      results.forEach { found[it.ip] = it }
      renderList()
      statusView.text = getString(R.string.dolphy_cam_done, results.size)
    }
  }

  private fun renderList() {
    listContainer.removeAllViews()
    if (found.isEmpty()) return
    val card = GlassUi.card(this)
    val list = found.values.toList()
    list.forEachIndexed { i, cam ->
      val row = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(
          GlassUi.dp(this@CamScanActivity, 16), GlassUi.dp(this@CamScanActivity, 12),
          GlassUi.dp(this@CamScanActivity, 16), GlassUi.dp(this@CamScanActivity, 12),
        )
      }
      row.addView(TextView(this).apply {
        text = "${cam.brand} · ${cam.name}"
        textSize = 15f
        setTextColor(Color.WHITE)
      })
      row.addView(TextView(this).apply {
        text = "${cam.ip} · ${cam.source} · 端口 ${cam.openPorts.joinToString(",")}"
        textSize = 12f
        setTextColor(Color.parseColor("#EDEFF2"))
        setPadding(0, GlassUi.dp(this@CamScanActivity, 3), 0, 0)
      })
      card.addView(row)
      if (i != list.size - 1) card.addView(GlassUi.divider(this))
    }
    listContainer.addView(GlassUi.spaced(this, card))
  }
}
