package com.offsec.nhterm.dolphy.net

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * WiFi 打印页喵（对应 Dolphy 的 WiFi Printer）。
 *
 * 通过 TCP 9100（RAW / JetDirect 端口）向网络打印机发送 ESC/POS 或纯文本。
 * 只需打印机 IP 与端口，连接与发送全在后台线程，结果打进日志卡喵。
 * 打印机不可达时只报提示，不崩溃喵。
 */
class WifiPrintActivity : AppCompatActivity() {

  private lateinit var ipEt: EditText
  private lateinit var portEt: EditText
  private lateinit var textEt: EditText
  private lateinit var logView: TextView
  private val ui = Handler(Looper.getMainLooper())

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_wifi_print))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_print_hint)))

    val inputCard = GlassUi.card(this)
    val (ipWrap, ip) = GlassUi.input(
      this, getString(R.string.dolphy_print_ip), "192.168.1.50")
    ipEt = ip
    inputCard.addView(ipWrap)
    inputCard.addView(GlassUi.divider(this))
    val (portWrap, port) = GlassUi.input(
      this, getString(R.string.dolphy_f_port), "9100", numeric = true)
    portEt = port
    inputCard.addView(portWrap)
    inputCard.addView(GlassUi.divider(this))
    val (textWrap, text) = GlassUi.input(
      this, getString(R.string.dolphy_print_text), "Hello from nhterm!")
    textEt = text
    inputCard.addView(textWrap)
    page.content.addView(GlassUi.spaced(this, inputCard))

    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_print_test)) {
      testConnection()
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_print_go)) {
      printText()
    })

    val (logCard, tv) = GlassUi.logCard(this, 300)
    logView = tv
    page.content.addView(logCard)
  }

  private fun target(): Pair<String, Int>? {
    val ip = ipEt.text.toString().trim()
    if (ip.isBlank()) {
      toast(getString(R.string.dolphy_print_need_ip))
      return null
    }
    val port = portEt.text.toString().trim().toIntOrNull() ?: 9100
    return ip to port
  }

  private fun testConnection() {
    val t = target() ?: return
    append("▶ TCP ${t.first}:${t.second}")
    Thread {
      val start = System.currentTimeMillis()
      val ok = runCatching {
        Socket().use { it.connect(InetSocketAddress(t.first, t.second), 3000) }
        true
      }.getOrDefault(false)
      val ms = System.currentTimeMillis() - start
      append(
        if (ok) getString(R.string.dolphy_print_ok, ms)
        else getString(R.string.dolphy_print_fail, ms)
      )
    }.start()
  }

  private fun printText() {
    val t = target() ?: return
    val text = textEt.text.toString()
    if (text.isBlank()) {
      toast(getString(R.string.dolphy_print_need_text))
      return
    }
    append("▶ " + getString(R.string.dolphy_print_sending))
    Thread {
      val result = runCatching {
        Socket().use { s ->
          s.connect(InetSocketAddress(t.first, t.second), 3000)
          s.soTimeout = 5000
          val out: OutputStream = s.getOutputStream()
          // 纯文本 + 换行 + 走纸，兼容多数 ESC/POS 打印机喵
          out.write((text.replace("\n", "\r\n") + "\r\n\n\n").toByteArray(Charsets.UTF_8))
          out.flush()
        }
        true
      }
      append(
        if (result.getOrDefault(false)) getString(R.string.dolphy_print_sent)
        else getString(R.string.dolphy_print_send_fail, result.exceptionOrNull()?.message ?: "")
      )
    }.start()
  }

  private fun append(text: String) {
    ui.post { logView.append("\n" + text.trimEnd()) }
  }

  private fun toast(msg: String) {
    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
  }
}
