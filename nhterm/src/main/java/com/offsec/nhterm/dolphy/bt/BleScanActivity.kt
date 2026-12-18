package com.offsec.nhterm.dolphy.bt

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * 蓝牙扫描页喵（对应 Dolphy 的 BLE 扫描）。
 *
 * 实时列出周边 BLE 设备：名称 / 地址 / RSSI / 是否可连接 / 是否 Fast Pair喵。
 */
class BleScanActivity : AppCompatActivity() {

  private lateinit var scanner: BleScanner
  private lateinit var listContainer: LinearLayout
  private lateinit var statusView: TextView
  private lateinit var startBtn: TextView

  private val devices = LinkedHashMap<String, BleDevice>()
  private var scanning = false

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_bt_scan))

    // 状态卡喵
    val statusCard = GlassUi.card(this)
    statusView = TextView(this).apply {
      textSize = 14f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@BleScanActivity, 16), GlassUi.dp(this@BleScanActivity, 16),
        GlassUi.dp(this@BleScanActivity, 16), GlassUi.dp(this@BleScanActivity, 16),
      )
    }
    statusCard.addView(statusView)
    page.content.addView(GlassUi.spaced(this, statusCard))

    // 开始/停止按钮喵
    startBtn = GlassUi.button(this, getString(R.string.dolphy_bt_start)) {
      if (scanning) stopScan() else requestAndStart()
    } as TextView
    page.content.addView(startBtn)

    // 设备列表喵
    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_bt_found)))
    listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(listContainer)

    scanner = BleScanner(
      this,
      onFound = { dev ->
        runOnUiThread {
          val key = dev.address.ifBlank { dev.name ?: "" }
          if (key.isNotBlank()) {
            devices[key] = dev
            renderList()
          }
        }
      },
      onError = { msg ->
        runOnUiThread {
          Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
          stopScan()
        }
      },
    )

    updateStatus()
  }

  override fun onDestroy() {
    super.onDestroy()
    runCatching { scanner.stop() }
  }

  private fun requestAndStart() {
    if (Build.VERSION.SDK_INT >= 31) {
      val perm = Manifest.permission.BLUETOOTH_SCAN
      if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(arrayOf(perm, Manifest.permission.BLUETOOTH_CONNECT), 1001)
        return
      }
    } else {
      val perm = Manifest.permission.ACCESS_FINE_LOCATION
      if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(arrayOf(perm), 1002)
        return
      }
    }
    beginScan()
  }

  override fun onRequestPermissionsResult(
    requestCode: Int, permissions: Array<out String>, grantResults: IntArray,
  ) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
      beginScan()
    } else {
      Toast.makeText(this, R.string.dolphy_bt_need_perm, Toast.LENGTH_LONG).show()
    }
  }

  private fun beginScan() {
    if (!scanner.available()) {
      Toast.makeText(this, R.string.dolphy_bt_off, Toast.LENGTH_SHORT).show()
      return
    }
    devices.clear()
    renderList()
    scanning = true
    scanner.start()
    startBtn.text = getString(R.string.dolphy_bt_stop)
    updateStatus()
  }

  private fun stopScan() {
    scanning = false
    runCatching { scanner.stop() }
    startBtn.text = getString(R.string.dolphy_bt_start)
    updateStatus()
  }

  private fun updateStatus() {
    statusView.text = when {
      !scanner.available() -> getString(R.string.dolphy_bt_off)
      scanning -> getString(R.string.dolphy_bt_scanning, devices.size)
      else -> getString(R.string.dolphy_bt_idle, devices.size)
    }
    statusView.setTextColor(
      Color.parseColor(if (scanning) "#8CFFB0" else "#B3FFFFFF")
    )
  }

  private fun renderList() {
    listContainer.removeAllViews()
    updateStatus()
    if (devices.isEmpty()) return

    val card = GlassUi.card(this)
    val sorted = devices.values.sortedByDescending { it.rssi }
    sorted.forEachIndexed { i, d ->
      val title = d.name?.takeIf { it.isNotBlank() }
        ?: getString(R.string.dolphy_bt_unknown)
      val tags = buildList {
        add("RSSI ${d.rssi}")
        if (d.fastPair) add("FastPair")
        if (d.connectable) add(getString(R.string.dolphy_bt_connectable))
        d.manufacturerId?.let { add("MFR 0x${it.toString(16)}") }
      }.joinToString(" · ")
      val row = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(
          GlassUi.dp(this@BleScanActivity, 16), GlassUi.dp(this@BleScanActivity, 12),
          GlassUi.dp(this@BleScanActivity, 16), GlassUi.dp(this@BleScanActivity, 12),
        )
      }
      row.addView(TextView(this).apply {
        text = title
        textSize = 15f
        setTextColor(Color.WHITE)
      })
      row.addView(TextView(this).apply {
        text = d.address
        textSize = 12f
        typeface = android.graphics.Typeface.MONOSPACE
        setTextColor(Color.parseColor("#EDEFF2"))
        setPadding(0, GlassUi.dp(this@BleScanActivity, 2), 0, 0)
      })
      row.addView(TextView(this).apply {
        text = tags
        textSize = 11.5f
        setTextColor(Color.parseColor("#B3FFFFFF"))
        setPadding(0, GlassUi.dp(this@BleScanActivity, 3), 0, 0)
      })
      card.addView(row)
      if (i != sorted.size - 1) card.addView(GlassUi.divider(this))
    }
    listContainer.addView(GlassUi.spaced(this, card))
  }
}
