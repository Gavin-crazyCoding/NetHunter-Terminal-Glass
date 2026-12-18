package com.offsec.nhterm.dolphy.hid

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.NhRunner
import com.offsec.nhterm.tools.ThemeManager

/**
 * HID 键盘页喵（对应 Dolphy 的 HID keyboard）。
 *
 * 实现路径喵：
 *   手机要当 HID 键盘，需要 USB gadget 或 BT HID profile，
 *   普通 Android 应用层做不到。所以这里走**NetHunter 的 hid-keyboard 工具**
 *   （Kali chroot 内，需要内核支持 USB gadget）喵。
 *
 * 页面提供：目标设备选择（USB / BT）、要输入的文本、执行按钮、输出日志喵。
 */
class HidKeyboardActivity : AppCompatActivity() {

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

    val page = GlassUi.page(this, getString(R.string.dolphy_hid))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_hid_hint)))

    // 输入卡喵
    val inputCard = GlassUi.card(this)
    val (wrap, et) = GlassUi.input(
      this, getString(R.string.dolphy_hid_text), "hello world",
    )
    textEt = et
    inputCard.addView(wrap)
    page.content.addView(GlassUi.spaced(this, inputCard))

    // 执行按钮喵
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_hid_usb)) {
      send("usb")
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_hid_bt)) {
      send("bt")
    })

    // 状态检测喵
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_hid_check)) {
      checkSupport()
    })

    // 日志喵
    val (logCard, tv) = GlassUi.logCard(this, 240)
    logView = tv
    page.content.addView(logCard)
  }

  /** 发送文本喵 */
  private fun send(mode: String) {
    val text = textEt.text.toString()
    if (text.isBlank()) {
      Toast.makeText(this, R.string.dolphy_hid_need_text, Toast.LENGTH_SHORT).show()
      return
    }
    append("▶ hid-keyboard --$mode")
    Thread {
      // hid-keyboard 在 NetHunter 的 scripts/bin 里喵
      val cmd = "hid-keyboard --$mode " + NhRunner.shellQuote(text)
      val (code, out) = NhRunner.runInChroot(cmd)
      append(if (out.isBlank()) "exit $code" else out)
    }.start()
  }

  /** 检测 gadget 支持喵 */
  private fun checkSupport() {
    append("▶ 检测 USB gadget 支持")
    Thread {
      val (_, out) = NhRunner.runInChroot(
        "ls /sys/class/udc 2>/dev/null; " +
          "ls /config/usb_gadget 2>/dev/null; " +
          "which hid-keyboard 2>/dev/null; " +
          "ls /data/data/com.offsec.nhterm/files/usr/bin_aarch64/ 2>/dev/null | grep -i hid"
      )
      append(
        if (out.isBlank()) getString(R.string.dolphy_hid_no_gadget) else out
      )
    }.start()
  }

  private fun append(text: String) {
    ui.post { logView.append("\n" + text.trimEnd()) }
  }
}
