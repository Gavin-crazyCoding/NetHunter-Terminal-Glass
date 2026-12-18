package com.offsec.nhterm.dolphy.net

import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket

/**
 * 智能电视投屏发现页喵。
 *
 * 用 SSDP（UDP 239.255.255.250:1900）发现局域网里的
 * Chromecast / Smart TV / UPnP 设备喵。
 */
class TvCastActivity : AppCompatActivity() {

  private lateinit var statusView: TextView
  private lateinit var listContainer: LinearLayout
  private val found = LinkedHashMap<String, String>()

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_tv_cast))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_tv_hint)))

    val card = GlassUi.card(this)
    statusView = TextView(this).apply {
      text = getString(R.string.dolphy_tv_idle)
      textSize = 14f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@TvCastActivity, 16), GlassUi.dp(this@TvCastActivity, 16),
        GlassUi.dp(this@TvCastActivity, 16), GlassUi.dp(this@TvCastActivity, 16),
      )
    }
    card.addView(statusView)
    page.content.addView(GlassUi.spaced(this, card))

    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_tv_scan)) {
      scan()
    })

    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_lan_found)))
    listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(listContainer)
  }

  private fun scan() {
    found.clear()
    renderList()
    statusView.text = getString(R.string.dolphy_tv_scanning)
    Thread {
      runCatching {
        val socket = MulticastSocket().apply { soTimeout = 3000 }
        val group = InetAddress.getByName("239.255.255.250")
        val mSearch = (
          "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: 2\r\n" +
            "ST: ssdp:all\r\n\r\n"
          ).toByteArray()
        val packet = DatagramPacket(mSearch, mSearch.size, group, 1900)
        socket.send(packet)

        val deadline = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < deadline) {
          try {
            val buf = ByteArray(8192)
            val resp = DatagramPacket(buf, buf.size)
            socket.receive(resp)
            val text = String(resp.data, 0, resp.length, Charsets.UTF_8)
            val ip = resp.address?.hostAddress ?: continue
            val server = Regex("SERVER:\\s*(.+)", RegexOption.IGNORE_CASE)
              .find(text)?.groupValues?.get(1)?.trim()
            val type = Regex("ST:\\s*(.+)", RegexOption.IGNORE_CASE)
              .find(text)?.groupValues?.get(1)?.trim()
            val label = when {
              type?.contains("chromecast", true) == true -> "Chromecast"
              server?.contains("google", true) == true -> "Google Cast"
              type?.contains("mediarenderer", true) == true -> "UPnP 媒体渲染器"
              else -> server ?: "UPnP 设备"
            }
            synchronized(found) { found[ip] = label }
            runOnUiThread { renderList() }
          } catch (_: java.net.SocketTimeoutException) {
            break
          }
        }
        socket.close()
      }
      runOnUiThread {
        statusView.text = getString(R.string.dolphy_tv_done, found.size)
      }
    }.start()
  }

  private fun renderList() {
    listContainer.removeAllViews()
    val list = synchronized(found) { found.toList() }
    if (list.isEmpty()) return
    val card = GlassUi.card(this)
    list.forEachIndexed { i, (ip, label) ->
      card.addView(GlassUi.row(this, label, ip, "📺") {})
      if (i != list.size - 1) card.addView(GlassUi.divider(this))
    }
    listContainer.addView(GlassUi.spaced(this, card))
  }
}
