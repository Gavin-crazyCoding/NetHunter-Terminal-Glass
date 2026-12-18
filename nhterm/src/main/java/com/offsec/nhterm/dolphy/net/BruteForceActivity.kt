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
import com.offsec.nhterm.tools.NhRunner
import com.offsec.nhterm.tools.ThemeManager

/**
 * 密码强度测试页喵（对应 Dolphy 的 BruteForce）。
 *
 * 面向授权设备：输入目标类型（wifi / ssh / ftp / http …）与字典路径，
 * 在 Kali chroot 里调用 aircrack-ng / hydra 等工具，输出实时打进日志卡喵。
 * 无 chroot、工具缺失或参数为空时只给提示，不崩溃喵。
 */
class BruteForceActivity : AppCompatActivity() {

  private lateinit var typeEt: EditText
  private lateinit var targetEt: EditText
  private lateinit var dictEt: EditText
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

    val page = GlassUi.page(this, getString(R.string.dolphy_brute_title))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_brute_notice)))

    val inputCard = GlassUi.card(this)
    val (typeWrap, type) = GlassUi.input(
      this, getString(R.string.dolphy_brute_type), "wifi / ssh / ftp / http")
    typeEt = type
    inputCard.addView(typeWrap)
    inputCard.addView(GlassUi.divider(this))
    val (targetWrap, target) = GlassUi.input(
      this, getString(R.string.dolphy_brute_target), "capture.cap 或 host:port")
    targetEt = target
    inputCard.addView(targetWrap)
    inputCard.addView(GlassUi.divider(this))
    val (dictWrap, dict) = GlassUi.input(
      this, getString(R.string.dolphy_brute_dict), "/root/wordlist.txt")
    dictEt = dict
    inputCard.addView(dictWrap)
    page.content.addView(GlassUi.spaced(this, inputCard))

    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_brute_run)) {
      run()
    })
    val (logCard, tv) = GlassUi.logCard(this, 340)
    logView = tv
    page.content.addView(logCard)
  }

  private fun run() {
    val type = typeEt.text.toString().trim().lowercase()
    val target = targetEt.text.toString().trim()
    val dict = dictEt.text.toString().trim()
    if (type.isBlank() || target.isBlank() || dict.isBlank()) {
      toast(getString(R.string.dolphy_brute_need_fields))
      return
    }

    // 按目标类型拼命令（引号包好，防止空格路径拆字）喵
    val cmd = when (type) {
      "wifi", "wpa", "aircrack" -> "aircrack-ng -w ${NhRunner.shellQuote(dict)} " +
        "${NhRunner.shellQuote(target)}"
      else -> "hydra -l ${NhRunner.shellQuote("admin")} -P ${NhRunner.shellQuote(dict)} " +
        "${NhRunner.shellQuote(type)}://${target}"
    }
    append("▶ $cmd")
    Thread {
      val (code, out) = runCatching {
        NhRunner.runInChroot("$cmd 2>&1")
      }.getOrDefault(-1 to getString(R.string.dolphy_no_chroot))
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
