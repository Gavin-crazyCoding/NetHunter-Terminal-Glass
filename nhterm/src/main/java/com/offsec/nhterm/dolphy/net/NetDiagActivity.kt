package com.offsec.nhterm.dolphy.net

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.NhRunner
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * 网络诊断页喵（对应 Dolphy 的 NetworkDiagnosticHub）。
 *
 * 四类诊断：
 *   - Ping（ICMP，走系统 ping）
 *   - 端口探测（TCP connect）
 *   - DNS 解析
 *   - 路由追踪（traceroute，需要 root 或 busybox）
 *
 * 全部走真实网络，结果实时打进日志卡喵。
 */
class NetDiagActivity : AppCompatActivity() {

  private lateinit var hostEt: EditText
  private lateinit var portEt: EditText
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

    val page = GlassUi.page(this, getString(R.string.dolphy_net_diag))

    // 输入卡喵
    val inputCard = GlassUi.card(this)
    val (hWrap, hEt) = GlassUi.input(
      this, getString(R.string.dolphy_f_host),
      "example.com 或 192.168.1.1",
    )
    hostEt = hEt
    inputCard.addView(hWrap)
    inputCard.addView(GlassUi.divider(this))
    val (pWrap, pEt) = GlassUi.input(
      this, getString(R.string.dolphy_f_port), "80", numeric = true,
    )
    portEt = pEt
    inputCard.addView(pWrap)
    page.content.addView(GlassUi.spaced(this, inputCard))

    // 操作按钮喵
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_net_ping)) {
      doPing()
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_net_port)) {
      doPort()
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_net_dns)) {
      doDns()
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_net_trace)) {
      doTrace()
    })

    // 日志喵
    val (logCard, tv) = GlassUi.logCard(this, 280)
    logView = tv
    page.content.addView(logCard)
  }

  // ==================== 诊断动作喵 ====================

  private fun doPing() {
    val host = hostEt.text.toString().trim()
    if (host.isBlank()) return toast(getString(R.string.dolphy_need_host))
    append("▶ ping $host")
    Thread {
      val (code, out) = NhRunner.runOnHost("ping -c 4 -W 2 $host", false)
      append(if (out.isBlank()) "exit $code" else out)
    }.start()
  }

  private fun doPort() {
    val host = hostEt.text.toString().trim()
    val port = portEt.text.toString().trim().toIntOrNull() ?: 80
    if (host.isBlank()) return toast(getString(R.string.dolphy_need_host))
    append("▶ TCP $host:$port")
    Thread {
      val start = System.currentTimeMillis()
      val result = runCatching {
        Socket().use { s ->
          s.connect(InetSocketAddress(host, port), 3000)
          true
        }
      }.getOrDefault(false)
      val ms = System.currentTimeMillis() - start
      append(
        if (result) "✓ 端口 $port 开放（${ms}ms）"
        else "✗ 端口 $port 关闭或无响应（${ms}ms）"
      )
    }.start()
  }

  private fun doDns() {
    val host = hostEt.text.toString().trim()
    if (host.isBlank()) return toast(getString(R.string.dolphy_need_host))
    append("▶ DNS $host")
    Thread {
      val res = runCatching { InetAddress.getAllByName(host) }.getOrNull()
      if (res.isNullOrEmpty()) {
        append("✗ 解析失败")
      } else {
        res.forEach { append("  ${it.hostAddress}") }
        append("✓ 解析成功，共 ${res.size} 条")
      }
    }.start()
  }

  private fun doTrace() {
    val host = hostEt.text.toString().trim()
    if (host.isBlank()) return toast(getString(R.string.dolphy_need_host))
    append("▶ traceroute $host")
    Thread {
      // 优先用 chroot 里的 traceroute（Kali 自带）喵
      val (code, out) = NhRunner.runInChroot("traceroute -m 15 -w 2 $host 2>&1")
      append(if (out.isBlank()) "exit $code" else out)
    }.start()
  }

  private fun append(text: String) {
    ui.post { logView.append("\n" + text.trimEnd()) }
  }

  private fun toast(msg: String) {
    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
  }
}
