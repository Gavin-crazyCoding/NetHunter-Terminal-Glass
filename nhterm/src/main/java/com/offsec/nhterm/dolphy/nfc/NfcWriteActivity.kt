package com.offsec.nhterm.dolphy.nfc

import android.app.PendingIntent
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.dolphy_core.nfc.NfcNdefPayloads
import com.offsec.nhterm.dolphy_core.nfc.NfcNdefWriter
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * NFC 写入页喵。
 *
 * 输入文本或 URI，把手机背面贴近标签即可写入 NDEF；
 * 也提供把标签擦成空 NDEF 的功能喵。
 * 用 enableForegroundDispatch 让本页在前台时优先拿到标签喵。
 */
class NfcWriteActivity : AppCompatActivity() {

  private var adapter: NfcAdapter? = null
  private var pendingIntent: PendingIntent? = null
  private var filters: Array<IntentFilter>? = null
  private var techLists: Array<Array<String>>? = null

  /** 当前准备好的写入模式与负载，null 表示未armed喵 */
  private data class Job(val mode: Mode, val message: NdefMessage?)
  private enum class Mode { TEXT, URI, ERASE }

  private var job: Job? = null
  private var armed = false
  private lateinit var statusView: TextView
  private lateinit var logView: TextView

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_nfc_write))
    adapter = NfcAdapter.getDefaultAdapter(this)

    // 前台调度需要的 PendingIntent 与过滤器喵
    val piIntent = Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    pendingIntent = PendingIntent.getActivity(
      this, 0, piIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or
        (if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M)
          PendingIntent.FLAG_IMMUTABLE else 0),
    )
    filters = arrayOf(
      IntentFilter(NfcAdapter.ACTION_NDEF_DISCOVERED).apply {
        addDataType("*/*")
      },
      IntentFilter(NfcAdapter.ACTION_TAG_DISCOVERED),
      IntentFilter(NfcAdapter.ACTION_TECH_DISCOVERED),
    )
    techLists = arrayOf(
      arrayOf(
        "android.nfc.tech.Ndef",
        "android.nfc.tech.NdefFormatable",
      ),
    )

    // 状态喵
    val statusCard = GlassUi.card(this)
    statusView = TextView(this).apply {
      textSize = 14f
      setTextColor(Color.WHITE)
      setPadding(dp(16), dp(16), dp(16), dp(16))
    }
    statusCard.addView(statusView)
    page.content.addView(GlassUi.spaced(this, statusCard))

    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_nfc_write_hint)))

    // 文本输入喵
    val textCard = GlassUi.card(this)
    val (textWrap, textEt) = GlassUi.input(
      this, getString(R.string.dolphy_nfc_write_text_label),
      getString(R.string.dolphy_nfc_write_text_hint),
    )
    textCard.addView(textWrap)
    textCard.addView(GlassUi.button(this, getString(R.string.dolphy_nfc_write_text_btn)) {
      val s = textEt.text?.toString().orEmpty()
      if (s.isBlank()) {
        Toast.makeText(this, R.string.dolphy_nfc_write_need_text, Toast.LENGTH_SHORT).show()
      } else {
        arm(Mode.TEXT, runCatching { NfcNdefPayloads.plainText(s) }.getOrNull())
      }
    })
    page.content.addView(GlassUi.spaced(this, textCard))

    // URI 输入喵
    val uriCard = GlassUi.card(this)
    val (uriWrap, uriEt) = GlassUi.input(
      this, getString(R.string.dolphy_nfc_write_uri_label),
      getString(R.string.dolphy_nfc_write_uri_hint),
    )
    uriCard.addView(uriWrap)
    uriCard.addView(GlassUi.button(this, getString(R.string.dolphy_nfc_write_uri_btn)) {
      val s = uriEt.text?.toString().orEmpty()
      if (s.isBlank()) {
        Toast.makeText(this, R.string.dolphy_nfc_write_need_uri, Toast.LENGTH_SHORT).show()
      } else {
        arm(Mode.URI, runCatching { NfcNdefPayloads.url(s) }.getOrNull())
      }
    })
    page.content.addView(GlassUi.spaced(this, uriCard))

    // 擦除喵
    page.content.addView(
      GlassUi.buttonGhost(this, getString(R.string.dolphy_nfc_write_erase)) {
        arm(Mode.ERASE, null)
      }
    )

    // 日志喵
    val (logBox, logTv) = GlassUi.logCard(this, 200)
    logView = logTv
    page.content.addView(logBox)

    updateStatus()
    handleIntent(intent)
  }

  override fun onResume() {
    super.onResume()
    updateStatus()
    enableDispatch()
  }

  override fun onPause() {
    super.onPause()
    runCatching { adapter?.disableForegroundDispatch(this) }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIntent(intent)
  }

  /** 开启前台调度喵 */
  private fun enableDispatch() {
    val a = adapter
    if (a != null && a.isEnabled) {
      runCatching {
        a.enableForegroundDispatch(this, pendingIntent, filters, techLists)
      }
    }
  }

  /** 装载一次写入任务，等待标签靠近喵 */
  private fun arm(mode: Mode, message: NdefMessage?) {
    if (adapter == null) {
      Toast.makeText(this, R.string.dolphy_nfc_no_hw, Toast.LENGTH_SHORT).show()
      return
    }
    if (adapter?.isEnabled == false) {
      Toast.makeText(this, R.string.dolphy_nfc_disabled, Toast.LENGTH_SHORT).show()
      return
    }
    if (mode != Mode.ERASE && message == null) {
      Toast.makeText(this, R.string.dolphy_nfc_write_bad_payload, Toast.LENGTH_SHORT).show()
      return
    }
    job = Job(mode, message)
    armed = true
    val label = getString(when (mode) {
      Mode.TEXT -> R.string.dolphy_nfc_write_text_label
      Mode.URI -> R.string.dolphy_nfc_write_uri_label
      Mode.ERASE -> R.string.dolphy_nfc_write_erase
    })
    log(getString(R.string.dolphy_nfc_write_armed, label))
    Toast.makeText(this, R.string.dolphy_nfc_write_waiting, Toast.LENGTH_SHORT).show()
  }

  /** 处理标签 Intent喵 */
  private fun handleIntent(intent: Intent?) {
    val i = intent ?: return
    val action = i.action ?: return
    if (action != NfcAdapter.ACTION_NDEF_DISCOVERED &&
      action != NfcAdapter.ACTION_TECH_DISCOVERED &&
      action != NfcAdapter.ACTION_TAG_DISCOVERED
    ) return
    val tag = getTagExtra(i) ?: return
    if (!armed) {
      log(getString(R.string.dolphy_nfc_write_not_armed))
      return
    }
    write(tag)
  }

  @Suppress("DEPRECATION")
  private fun getTagExtra(intent: Intent): Tag? =
    intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)

  /** 在后台线程执行写入喵 */
  private fun write(tag: Tag) {
    val current = job ?: return
    armed = false
    job = null
    Toast.makeText(this, R.string.dolphy_nfc_write_writing, Toast.LENGTH_SHORT).show()
    Thread {
      val result = runCatching {
        when (current.mode) {
          Mode.ERASE -> NfcNdefWriter.eraseToEmpty(tag)
          Mode.TEXT, Mode.URI -> {
            val msg = current.message
              ?: throw IllegalStateException("no payload")
            NfcNdefWriter.writeNdefMessage(tag, msg)
          }
        }
      }.getOrElse { Result.failure(it) }
      runOnUiThread {
        if (result.isSuccess) {
          val done = getString(when (current.mode) {
            Mode.ERASE -> R.string.dolphy_nfc_write_erased
            else -> R.string.dolphy_nfc_write_success
          })
          log("✓ $done")
          Toast.makeText(this, done, Toast.LENGTH_SHORT).show()
        } else {
          val err = result.exceptionOrNull()?.message ?: "unknown"
          val fail = getString(R.string.dolphy_nfc_write_failed, err)
          log("✗ $fail")
          Toast.makeText(this, fail, Toast.LENGTH_LONG).show()
        }
      }
    }.start()
  }

  private fun log(line: String) {
    val now = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
      .format(java.util.Date())
    logView.append("[$now] $line\n")
  }

  private fun updateStatus() {
    val a = adapter
    statusView.text = when {
      a == null -> getString(R.string.dolphy_nfc_no_hw)
      !a.isEnabled -> getString(R.string.dolphy_nfc_disabled)
      else -> getString(R.string.dolphy_nfc_ready)
    }
    statusView.setTextColor(
      Color.parseColor(when {
        a == null -> "#FFB4A8"
        !a.isEnabled -> "#FFD8A8"
        else -> "#8CFFB0"
      })
    )
  }

  private fun dp(v: Int) = GlassUi.dp(this, v)
}
