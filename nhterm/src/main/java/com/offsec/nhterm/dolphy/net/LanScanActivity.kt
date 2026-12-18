package com.offsec.nhterm.dolphy.net

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * 局域网扫描页喵（对应 Dolphy 的 LAN 扫描 / 摄像头扫描）。
 *
 * 做两件事：
 *   1. 识别本机所在网段（从 NetworkInterface 取 IPv4 地址 + 前缀）喵
 *   2. 并发 ping 探测存活主机，可选扫描常见摄像头端口喵
 */
class LanScanActivity : AppCompatActivity() {

  private lateinit var listContainer: LinearLayout
  private lateinit var statusView: TextView
  private val ui = Handler(Looper.getMainLooper())
  private val found = mutableListOf<String>()
  private var running = false

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_lan_scan))

    // 状态卡喵
    val statusCard = GlassUi.card(this)
    statusView = TextView(this).apply {
      textSize = 14f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@LanScanActivity, 16), GlassUi.dp(this@LanScanActivity, 16),
        GlassUi.dp(this@LanScanActivity, 16), GlassUi.dp(this@LanScanActivity, 16),
      )
    }
    statusCard.addView(statusView)
    page.content.addView(GlassUi.spaced(this, statusCard))

    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_lan_hint)))

    // 操作按钮喵
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_lan_start)) {
      startScan(checkCamera = false)
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_lan_camera)) {
      startScan(checkCamera = true)
    })

    // 结果喵
    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_lan_found)))
    listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(listContainer)

    updateStatus()
  }

  /** 取本机 IPv4 与网段前缀喵 */
  private fun localSubnet(): Pair<String, Int>? {
    return runCatching {
      NetworkInterface.getNetworkInterfaces().toList()
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<java.net.Inet4Address>()
        .firstOrNull { !it.isLoopbackAddress }
        ?.let { addr ->
          val ip = addr.hostAddress ?: return null
          val prefix = runCatching {
            NetworkInterface.getByInetAddress(addr)
              ?.interfaceAddresses?.firstOrNull { it.address == addr }?.networkPrefixLength
          }.getOrNull() ?: 24
          ip to prefix.toInt()
        }
    }.getOrNull()
  }

  private fun startScan(checkCamera: Boolean) {
    if (running) return
    val subnet = localSubnet()
    if (subnet == null) {
      Toast.makeText(this, R.string.dolphy_lan_no_net, Toast.LENGTH_SHORT).show()
      return
    }
    val (ip, prefix) = subnet
    val base = ip.substringBeforeLast('.')
    // 限制在 /24，避免扫 6 万个地址喵
    val hosts = (1..254).map { "$base.$it" }
    running = true
    found.clear()
    renderList()
    updateStatus()

    val pool = Executors.newFixedThreadPool(32)
    val done = AtomicInteger(0)
    hosts.forEach { host ->
      pool.execute {
        val alive = runCatching {
          InetAddress.getByName(host).isReachable(600)
        }.getOrDefault(false)
        if (alive) {
          var extra = ""
          if (checkCamera) {
            // 常见摄像头端口喵
            val ports = listOf(80, 554, 8080, 8000, 37777)
            val open = ports.filter { p ->
              runCatching {
                Socket().use { s -> s.connect(InetSocketAddress(host, p), 300); true }
              }.getOrDefault(false)
            }
            if (open.isNotEmpty()) extra = " · 端口 ${open.joinToString(",")}"
          }
          synchronized(found) { found.add(host + extra) }
          ui.post { renderList() }
        }
        val n = done.incrementAndGet()
        if (n % 20 == 0 || n == hosts.size) ui.post { updateStatus(n) }
        if (n == hosts.size) {
          running = false
          ui.post { updateStatus() }
        }
      }
    }
    pool.shutdown()
  }

  private fun updateStatus(scanned: Int = -1) {
    statusView.text = when {
      running && scanned >= 0 -> getString(R.string.dolphy_lan_progress, scanned, found.size)
      running -> getString(R.string.dolphy_lan_running)
      found.isEmpty() -> getString(R.string.dolphy_lan_idle)
      else -> getString(R.string.dolphy_lan_done, found.size)
    }
    statusView.setTextColor(Color.parseColor(if (running) "#8CFFB0" else "#B3FFFFFF"))
  }

  private fun renderList() {
    listContainer.removeAllViews()
    if (found.isEmpty()) return
    val card = GlassUi.card(this)
    val snapshot = synchronized(found) { found.toList() }
    snapshot.forEachIndexed { i, item ->
      card.addView(TextView(this).apply {
        text = item
        textSize = 14f
        typeface = android.graphics.Typeface.MONOSPACE
        setTextColor(Color.WHITE)
        setPadding(
          GlassUi.dp(this@LanScanActivity, 16), GlassUi.dp(this@LanScanActivity, 11),
          GlassUi.dp(this@LanScanActivity, 16), GlassUi.dp(this@LanScanActivity, 11),
        )
      })
      if (i != snapshot.size - 1) card.addView(GlassUi.divider(this))
    }
    listContainer.addView(GlassUi.spaced(this, card))
  }
}
