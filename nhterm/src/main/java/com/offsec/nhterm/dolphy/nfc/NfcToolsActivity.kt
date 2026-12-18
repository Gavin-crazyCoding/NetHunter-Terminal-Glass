package com.offsec.nhterm.dolphy.nfc

import android.content.Intent
import android.graphics.Color
import android.nfc.NfcAdapter
import android.os.Bundle
import android.view.View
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
 * NFC 工具页喵。
 *
 * 对应 Dolphy 的 `NfcToolsScreen`：
 *   - 显示 NFC 硬件状态
 *   - 监听标签靠近，实时解析并展示分析结果
 *   - 结果里包含 UID / 技术 / NDEF / NTAG / EMV / 卡库匹配喵
 */
class NfcToolsActivity : AppCompatActivity() {

  private var adapter: NfcAdapter? = null
  private lateinit var statusView: TextView
  private lateinit var resultContainer: LinearLayout
  private var pending = false

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_nfc_tools))
    adapter = NfcAdapter.getDefaultAdapter(this)

    // 状态卡喵
    val statusCard = GlassUi.card(this)
    statusView = TextView(this).apply {
      textSize = 14f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@NfcToolsActivity, 16),
        GlassUi.dp(this@NfcToolsActivity, 16),
        GlassUi.dp(this@NfcToolsActivity, 16),
        GlassUi.dp(this@NfcToolsActivity, 16),
      )
    }
    statusCard.addView(statusView)
    page.content.addView(GlassUi.spaced(this, statusCard))

    // 说明喵
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_nfc_hint)))

    // 手动分析（从外部 Intent 进来时）喵
    page.content.addView(
      GlassUi.button(this, getString(R.string.dolphy_nfc_read_now)) {
        Toast.makeText(this, R.string.dolphy_nfc_waiting, Toast.LENGTH_SHORT).show()
      }
    )

    // 结果容器喵
    resultContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(resultContainer)

    updateStatus()
    handleIntent(intent)
  }

  override fun onResume() {
    super.onResume()
    updateStatus()
    // 前台调度：让 App 在前台时优先收到标签喵
    adapter?.let { a ->
      if (a.isEnabled) {
        runCatching {
          val intent = Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
          val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
          a.enableReaderMode(this, { tag ->
            if (!pending) {
              pending = true
              runOnUiThread { analyzeTag(tag) }
            }
          }, flags, null)
        }
      }
    }
  }

  override fun onPause() {
    super.onPause()
    runCatching { adapter?.disableReaderMode(this) }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIntent(intent)
  }

  /** 处理外部进来的标签 Intent喵 */
  private fun handleIntent(intent: Intent?) {
    val i = intent ?: return
    val tag = getTagExtra(i) ?: return
    analyzeTag(tag)
  }

  /** 安全取 EXTRA_TAG（兼容不同 API 的 getParcelableExtra）喵 */
  @Suppress("DEPRECATION")
  private fun getTagExtra(intent: Intent): android.nfc.Tag? =
    intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)

  private fun analyzeTag(tag: android.nfc.Tag) {
    Toast.makeText(this, R.string.dolphy_nfc_reading, Toast.LENGTH_SHORT).show()
    Thread {
      val scan = runCatching { NfcTagAnalyzer.analyzeTag(tag, this) }.getOrNull()
      runOnUiThread {
        pending = false
        if (scan == null) {
          Toast.makeText(this, R.string.dolphy_nfc_failed, Toast.LENGTH_SHORT).show()
        } else {
          showResult(scan)
        }
      }
    }.start()
  }

  /** 展示分析结果喵 */
  private fun showResult(scan: NfcScan) {
    resultContainer.removeAllViews()

    val card = GlassUi.card(this)
    card.addView(TextView(this).apply {
      text = getString(R.string.dolphy_nfc_result)
      textSize = 15.5f
      setTextColor(Color.WHITE)
      setPadding(
        GlassUi.dp(this@NfcToolsActivity, 16),
        GlassUi.dp(this@NfcToolsActivity, 14),
        GlassUi.dp(this@NfcToolsActivity, 16),
        GlassUi.dp(this@NfcToolsActivity, 6),
      )
    })

    fun add(k: String, v: String) {
      if (v.isNotBlank()) card.addView(GlassUi.kv(this, k, v))
    }

    add(getString(R.string.dolphy_f_uid), scan.uidHex)
    add(getString(R.string.dolphy_f_type), scan.type)
    add(getString(R.string.dolphy_f_tech), scan.techListCsv)
    add(getString(R.string.dolphy_f_ntag), scan.ntagType.orEmpty())
    add(getString(R.string.dolphy_f_writable), when (scan.writable) {
      true -> getString(R.string.dolphy_yes)
      false -> getString(R.string.dolphy_no)
      null -> ""
    })
    add(getString(R.string.dolphy_f_size), scan.maxSizeBytes?.let { "$it B" }.orEmpty())
    add(getString(R.string.dolphy_f_ndef_type), scan.ndefRecordType.orEmpty())
    add(getString(R.string.dolphy_f_ndef), scan.ndefContent.orEmpty())
    add(getString(R.string.dolphy_f_verdict), scan.analysisVerdict)
    if (scan.emvDetected) add("EMV", scan.emvInfo.orEmpty())
    if (scan.matchedCards.isNotEmpty()) {
      add(getString(R.string.dolphy_f_matched), scan.matchedCards.joinToString(", "))
    }

    resultContainer.addView(GlassUi.spaced(this, card))

    // NDEF 原始十六进制单独一张卡喵
    if (!scan.ndefHex.isNullOrBlank()) {
      val hexCard = GlassUi.card(this)
      hexCard.addView(TextView(this).apply {
        text = getString(R.string.dolphy_f_ndef_hex)
        textSize = 12f
        setTextColor(Color.parseColor("#9FC4D8"))
        setPadding(
          GlassUi.dp(this@NfcToolsActivity, 16),
          GlassUi.dp(this@NfcToolsActivity, 12),
          GlassUi.dp(this@NfcToolsActivity, 16),
          0,
        )
      })
      hexCard.addView(TextView(this).apply {
        text = scan.ndefHex
        textSize = 11f
        typeface = android.graphics.Typeface.MONOSPACE
        setTextColor(Color.parseColor("#A8D8B0"))
        setTextIsSelectable(true)
        setPadding(
          GlassUi.dp(this@NfcToolsActivity, 16),
          GlassUi.dp(this@NfcToolsActivity, 8),
          GlassUi.dp(this@NfcToolsActivity, 16),
          GlassUi.dp(this@NfcToolsActivity, 14),
        )
      })
      resultContainer.addView(GlassUi.spaced(this, hexCard))
    }
  }

  private fun updateStatus() {
    statusView.text = when {
      adapter == null -> getString(R.string.dolphy_nfc_no_hw)
      adapter?.isEnabled == false -> getString(R.string.dolphy_nfc_disabled)
      else -> getString(R.string.dolphy_nfc_ready)
    }
    statusView.setTextColor(
      Color.parseColor(
        when {
          adapter == null -> "#FFB4A8"
          adapter?.isEnabled == false -> "#FFD8A8"
          else -> "#8CFFB0"
        }
      )
    )
  }

}
