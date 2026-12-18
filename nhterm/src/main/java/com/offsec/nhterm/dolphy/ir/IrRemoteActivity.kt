package com.offsec.nhterm.dolphy.ir

import android.content.Context
import android.graphics.Color
import android.hardware.ConsumerIrManager
import android.os.Bundle
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * 红外遥控页喵（对应 Dolphy 的 IR remotes）。
 *
 * 说明喵：
 *   这台设备没有红外硬件（无 consumer_ir 服务），
 *   所以页面会明确显示"硬件不可用"，
 *   但保留完整的发射能力 —— 换到有红外口的设备就能直接用喵。
 *
 * 支持两种输入：
 *   1. NEC 格式：地址(2字节) + 命令(1字节) 自动生成时序喵
 *   2. 原始时序：逗号分隔的微秒数组（载波 38kHz）喵
 */
class IrRemoteActivity : AppCompatActivity() {

  private var ir: ConsumerIrManager? = null
  private lateinit var statusView: TextView
  private lateinit var addrEt: EditText
  private lateinit var cmdEt: EditText
  private lateinit var rawEt: EditText

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    ir = getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

    val page = GlassUi.page(this, getString(R.string.dolphy_ir_remotes))

    // 硬件状态喵
    val statusCard = GlassUi.card(this)
    statusView = TextView(this).apply {
      textSize = 14f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@IrRemoteActivity, 16), GlassUi.dp(this@IrRemoteActivity, 16),
        GlassUi.dp(this@IrRemoteActivity, 16), GlassUi.dp(this@IrRemoteActivity, 16),
      )
    }
    statusCard.addView(statusView)
    page.content.addView(GlassUi.spaced(this, statusCard))
    updateStatus()

    // NEC 输入卡喵
    val necCard = GlassUi.card(this)
    val (aW, aEt) = GlassUi.input(this, getString(R.string.dolphy_ir_addr), "0x00FF")
    addrEt = aEt
    necCard.addView(aW)
    necCard.addView(GlassUi.divider(this))
    val (cW, cEt) = GlassUi.input(this, getString(R.string.dolphy_ir_cmd), "0x45")
    cmdEt = cEt
    necCard.addView(cW)
    page.content.addView(GlassUi.spaced(this, necCard))

    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_ir_send_nec)) {
      sendNec()
    })

    // 原始时序卡喵
    val rawCard = GlassUi.card(this)
    val (rW, rEt) = GlassUi.input(
      this, getString(R.string.dolphy_ir_raw),
      "9000,4500,560,560,560,1690,...",
    )
    rawEt = rEt
    rawCard.addView(rW)
    page.content.addView(GlassUi.spaced(this, rawCard))

    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_ir_send_raw)) {
      sendRaw()
    })

    // 常见码预设喵
    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_ir_presets)))
    val presetCard = GlassUi.card(this)
    val presets = listOf(
      Triple("电源", 0x00FF, 0x45),
      Triple("音量+", 0x00FF, 0x46),
      Triple("音量-", 0x00FF, 0x15),
      Triple("静音", 0x00FF, 0x47),
      Triple("频道+", 0x00FF, 0x09),
      Triple("频道-", 0x00FF, 0x19),
    )
    presets.forEachIndexed { i, (name, addr, cmd) ->
      presetCard.addView(GlassUi.row(this, name, "NEC 0x%04X / 0x%02X".format(addr, cmd), "📺") {
        addrEt.setText("0x%04X".format(addr))
        cmdEt.setText("0x%02X".format(cmd))
        sendNec()
      })
      if (i != presets.size - 1) presetCard.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, presetCard))

    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_ir_note)))
  }

  private fun updateStatus() {
    val has = ir?.hasIrEmitter() == true
    statusView.text = if (has) {
      getString(R.string.dolphy_ir_ready)
    } else {
      getString(R.string.dolphy_ir_no_hw)
    }
    statusView.setTextColor(Color.parseColor(if (has) "#8CFFB0" else "#FFB4A8"))
  }

  /** 发 NEC 码喵 */
  private fun sendNec() {
    if (ir?.hasIrEmitter() != true) {
      Toast.makeText(this, R.string.dolphy_ir_no_hw, Toast.LENGTH_SHORT).show()
      return
    }
    val addr = parseHex(addrEt.text.toString()) ?: return
    val cmd = parseHex(cmdEt.text.toString()) ?: return
    val pattern = Nec.build(addr, cmd)
    runCatching { ir?.transmit(38000, pattern) }
    Toast.makeText(this, R.string.dolphy_ir_sent, Toast.LENGTH_SHORT).show()
  }

  /** 发原始时序喵 */
  private fun sendRaw() {
    if (ir?.hasIrEmitter() != true) {
      Toast.makeText(this, R.string.dolphy_ir_no_hw, Toast.LENGTH_SHORT).show()
      return
    }
    val parts = rawEt.text.toString().split(",", " ").mapNotNull { it.trim().toIntOrNull() }
    if (parts.size < 4) {
      Toast.makeText(this, R.string.dolphy_ir_bad_raw, Toast.LENGTH_SHORT).show()
      return
    }
    runCatching { ir?.transmit(38000, parts.toIntArray()) }
    Toast.makeText(this, R.string.dolphy_ir_sent, Toast.LENGTH_SHORT).show()
  }

  private fun parseHex(s: String): Int? {
    val t = s.trim().removePrefix("0x").removePrefix("0X")
    val v = t.toIntOrNull(16)
    if (v == null) Toast.makeText(this, R.string.dolphy_ir_bad_hex, Toast.LENGTH_SHORT).show()
    return v
  }
}

/** NEC 协议时序生成喵 */
object Nec {
  /**
   * NEC：载波 38kHz
   *   引导码 9000us 高 + 4500us 低
   *   每 bit：560us 高 + (560us 低=0 / 1690us 低=1)
   *   结束 560us 高
   * 低位先发，最后发反码喵。
   */
  fun build(addr: Int, cmd: Int): IntArray {
    val out = ArrayList<Int>()
    out.add(9000); out.add(4500)
    fun byte(b: Int) {
      for (i in 0 until 8) {
        out.add(560)
        out.add(if ((b shr i) and 1 == 1) 1690 else 560)
      }
    }
    byte(addr and 0xFF)
    byte((addr shr 8) and 0xFF)
    byte(cmd and 0xFF)
    byte(cmd.inv() and 0xFF)
    out.add(560)
    return out.toIntArray()
  }
}
