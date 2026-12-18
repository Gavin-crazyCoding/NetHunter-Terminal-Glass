package com.offsec.nhterm.dolphy.net

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.NhRunner
import com.offsec.nhterm.tools.ThemeManager

/**
 * NRF 24GHz 扫描页喵（对应 Dolphy 的 NRF24 Scanner）。
 *
 * NRF24L01+ 这类 2.4GHz 模块需要 USB 转串口适配器（CH340 / CP2102 / FTDI）
 * 插在手机上，并在 Kali chroot 里装好 nrf 工具才能实际扫描喵。
 * 这里提供"检测设备"按钮：在 chroot 里枚举 /dev/tty* 并查找 nrf 工具，
 * 结果实时打进日志卡喵。无 USB 设备、无 chroot 时只显示提示，不崩溃喵。
 */
class NrfScanActivity : AppCompatActivity() {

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

    val page = GlassUi.page(this, getString(R.string.dolphy_nrf_scan))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_nrf_hint)))
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_nrf_check)) {
      detect()
    })
    val (logCard, tv) = GlassUi.logCard(this, 340)
    logView = tv
    page.content.addView(logCard)
  }

  private fun detect() {
    append("▶ " + getString(R.string.dolphy_nrf_checking))
    Thread {
      // 枚举串口设备喵
      val tty = chroot("ls -l /dev/tty* 2>&1; echo '--- USB ---'; ls -l /dev/serial/by-id/ 2>&1")
      append("── /dev/tty* ──")
      append(if (tty.second.isBlank()) "exit ${tty.first}" else tty.second.trim())

      // 检测 nrf 相关工具喵
      val tool = chroot(
        "command -v nrf 2>/dev/null || command -v nrf24 2>/dev/null || " +
          "command -v nrf24l01 2>/dev/null || echo NOT_FOUND"
      )
      append("── nrf 工具 ──")
      append(
        if (tool.second.contains("NOT_FOUND") || tool.second.isBlank()) {
          getString(R.string.dolphy_nrf_no_tool)
        } else {
          tool.second.trim()
        }
      )

      // 汇总提示喵
      val hasTty = tty.second.contains("/dev/ttyUSB") || tty.second.contains("/dev/ttyACM")
      val hasTool = !tool.second.contains("NOT_FOUND") && tool.second.isNotBlank()
      append(
        if (hasTty && hasTool) getString(R.string.dolphy_nrf_ready)
        else getString(R.string.dolphy_nrf_no_hw)
      )
    }.start()
  }

  /** chroot 执行，任何异常都兜住，无 chroot 也只返回提示喵 */
  private fun chroot(cmd: String): Pair<Int, String> = runCatching {
    NhRunner.runInChroot(cmd)
  }.getOrDefault(-1 to getString(R.string.dolphy_no_chroot))

  private fun append(text: String) {
    ui.post { logView.append("\n" + text.trimEnd()) }
  }

  private fun toast(msg: String) {
    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
  }
}
