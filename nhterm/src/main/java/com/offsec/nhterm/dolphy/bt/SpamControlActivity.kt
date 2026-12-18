package com.offsec.nhterm.dolphy.bt

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.dolphy_core.BluetoothHelper
import com.offsec.nhterm.dolphy_core.ContinuitySpam
import com.offsec.nhterm.dolphy_core.ContinuityType
import com.offsec.nhterm.dolphy_core.EasySetupDevice
import com.offsec.nhterm.dolphy_core.EasySetupSpam
import com.offsec.nhterm.dolphy_core.FastPairSpam
import com.offsec.nhterm.dolphy_core.Helper
import com.offsec.nhterm.dolphy_core.Spammer
import com.offsec.nhterm.dolphy_core.SwiftPairSpam
import com.offsec.nhterm.dolphy_core.VivoDevice
import com.offsec.nhterm.dolphy_core.VivoSpam
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * 完整 BLE Spam 控制页喵。
 *
 * 直接实例化 dolphy_core 里照搬的真实 Spammer 类（不是简化引擎）喵：
 * FastPair / Continuity / SwiftPair / EasySetup / Vivo 及对应 Single 版本。
 * 每个条目独立开始/停止，共享 Helper.delay，实时日志来自 blinkRunnable 喵。
 */
class SpamControlActivity : AppCompatActivity() {

  /** 一个可独立开关的 Spammer 条目喵 */
  private data class Item(val label: String, val factory: () -> Spammer) {
    lateinit var spammer: Spammer
    lateinit var status: TextView
    lateinit var action: TextView
  }

  private val items = mutableListOf<Item>()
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

    Helper.loadDelay(this)
    buildSpammers()

    val page = GlassUi.page(this, getString(R.string.dolphy_spam_control_title))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_spam_control_hint)))

    // 硬件 / 权限状态卡喵
    val statusCard = GlassUi.card(this)
    statusView = TextView(this).apply {
      textSize = 13f
      setTextColor(Color.WHITE)
      setPadding(GlassUi.dp(this@SpamControlActivity, 16), GlassUi.dp(this@SpamControlActivity, 14),
        GlassUi.dp(this@SpamControlActivity, 16), GlassUi.dp(this@SpamControlActivity, 14))
    }
    statusCard.addView(statusView)
    page.content.addView(GlassUi.spaced(this, statusCard))

    // delay 设置喵
    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_spam_delay_section)))
    val delayCard = GlassUi.card(this)
    val (delayWrap, delayEt) = GlassUi.input(this, getString(R.string.dolphy_spam_delay_label),
      hint = "20", value = Helper.delay.toString(), numeric = true)
    delayCard.addView(delayWrap)
    delayCard.addView(GlassUi.button(this, getString(R.string.dolphy_spam_delay_apply)) {
      val n = delayEt.text.toString().trim().toIntOrNull()
      if (n == null || n <= 0) {
        Toast.makeText(this, R.string.dolphy_spam_delay_bad, Toast.LENGTH_SHORT).show()
      } else {
        Helper.delay = n
        Helper.saveDelay(this)
        appendLog(getString(R.string.dolphy_spam_delay_set, n.toString()))
      }
    })
    page.content.addView(GlassUi.spaced(this, delayCard))

    // 群组 Spammer 喵
    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_spam_group_section)))
    val groupCard = GlassUi.card(this)
    items.forEachIndexed { i, item ->
      groupCard.addView(spamRow(item))
      if (i != items.size - 1) groupCard.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, groupCard))

    // Single 版本（每台设备只弹一个）喵
    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_spam_single_section)))
    val singleCard = GlassUi.card(this)
    val singles = items.drop(GROUP_COUNT)
    singles.forEachIndexed { i, item ->
      singleCard.addView(spamRow(item))
      if (i != singles.size - 1) singleCard.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, singleCard))

    // 全局控制喵
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_spam_stop_all)) { stopAll() })

    val (logCard, tv) = GlassUi.logCard(this, 300)
    logView = tv
    page.content.addView(logCard)
    appendLog(getString(R.string.dolphy_spam_log_ready))

    updateHardwareStatus()
  }

  /** 按真实构造函数创建所有 Spammer 喵 */
  private fun buildSpammers() {
    items.clear()
    val fp = FastPairSpam()
    val cs = ContinuitySpam(ContinuityType.DEVICE)
    val ss = SwiftPairSpam()
    val es = EasySetupSpam(EasySetupDevice.Type.BUDS)
    val vs = VivoSpam(VivoDevice.Type.TWS)

    items += Item("Fast Pair（多设备轮播）") { fp }
    items += Item("Continuity（AirPods / Beats）") { cs }
    items += Item("Swift Pair（Windows 弹窗）") { ss }
    items += Item("Easy Setup（Galaxy Buds）") { es }
    items += Item("Vivo TWS（多设备轮播）") { vs }
    // Single 版本取第一个真实 device 实例喵
    items += Item("Fast Pair · Single") { com.offsec.nhterm.dolphy_core.FastPairSingleSpam(fp.devices.first()) }
    items += Item("Continuity · Single") {
      com.offsec.nhterm.dolphy_core.ContinuitySingleSpam(cs.devices.first(), false)
    }
    items += Item("Swift Pair · Single") {
      com.offsec.nhterm.dolphy_core.SwiftPairSingleSpam(ss.normalNames.first(), false)
    }
    items += Item("Easy Setup · Single") {
      com.offsec.nhterm.dolphy_core.EasySetupSingleSpam(es.devices.first())
    }
    items += Item("Vivo TWS · Single") { com.offsec.nhterm.dolphy_core.VivoSingleSpam(vs.devices.first()) }

    items.forEach { it.spammer = it.factory() }
  }

  private fun spamRow(item: Item): LinearLayout {
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = android.view.Gravity.CENTER_VERTICAL
      setPadding(GlassUi.dp(this@SpamControlActivity, 14), GlassUi.dp(this@SpamControlActivity, 10),
        GlassUi.dp(this@SpamControlActivity, 14), GlassUi.dp(this@SpamControlActivity, 10))
    }
    val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    info.addView(TextView(this).apply {
      text = item.label
      textSize = 14f
      setTextColor(Color.WHITE)
    })
    item.status = TextView(this).apply {
      text = getString(R.string.dolphy_spam_idle)
      textSize = 11.5f
      setTextColor(Color.parseColor("#B3FFFFFF"))
    }
    info.addView(item.status)
    row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    item.action = TextView(this).apply {
      text = getString(R.string.dolphy_spam_start)
      textSize = 12.5f
      setTextColor(Color.WHITE)
      setPadding(GlassUi.dp(this@SpamControlActivity, 14), GlassUi.dp(this@SpamControlActivity, 8),
        GlassUi.dp(this@SpamControlActivity, 14), GlassUi.dp(this@SpamControlActivity, 8))
      background = GlassUi.accentBlock(this@SpamControlActivity)
      isClickable = true
      setOnClickListener { toggle(item) }
    }
    row.addView(item.action)
    return row
  }

  private fun toggle(item: Item) {
    if (item.spammer.isSpamming()) {
      item.spammer.stop()
      appendLog("${item.label}: " + getString(R.string.dolphy_spam_stopped_log))
    } else {
      if (!requestBtPermissionIfNeeded()) return
      if (!bleAdvertisingAvailable()) {
        Toast.makeText(this, R.string.dolphy_spam_no_hw, Toast.LENGTH_SHORT).show()
        appendLog(getString(R.string.dolphy_spam_no_hw))
        return
      }
      item.spammer.setBlinkRunnable(Runnable {
        runOnUiThread { appendLog("${item.label}: " + getString(R.string.dolphy_spam_packet_log)) }
      })
      try {
        item.spammer.start()
        appendLog("${item.label}: " + getString(R.string.dolphy_spam_started_log))
      } catch (e: Exception) {
        appendLog("${item.label}: ${e.message ?: "start failed"}")
      }
    }
    refreshRows()
  }

  private fun stopAll() {
    items.forEach { it.spammer.stop() }
    appendLog(getString(R.string.dolphy_spam_stopped_all_log))
    refreshRows()
  }

  private fun refreshRows() {
    items.forEach { item ->
      val on = item.spammer.isSpamming()
      item.status.text = if (on) getString(R.string.dolphy_spam_running, item.label)
      else getString(R.string.dolphy_spam_idle)
      item.status.setTextColor(Color.parseColor(if (on) "#8CFFB0" else "#B3FFFFFF"))
      item.action.text = getString(if (on) R.string.dolphy_spam_stop else R.string.dolphy_spam_start)
    }
  }

  private fun bleAdvertisingAvailable(): Boolean =
    packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
      BluetoothHelper.bluetoothAdapter != null

  private fun requestBtPermissionIfNeeded(): Boolean {
    if (Build.VERSION.SDK_INT < 31) return true
    if (Helper.isPermissionGranted(this)) return true
    requestPermissions(
      arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT),
      2101,
    )
    return false
  }

  override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
    super.onRequestPermissionsResult(code, perms, results)
    if (results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }) {
      appendLog(getString(R.string.dolphy_bt_perm_ok))
    } else {
      Toast.makeText(this, R.string.dolphy_bt_need_perm, Toast.LENGTH_SHORT).show()
    }
  }

  private fun updateHardwareStatus() {
    val hw = bleAdvertisingAvailable()
    val root = com.offsec.nhterm.dolphy_core.RootUtils.isRooted()
    statusView.text = getString(
      R.string.dolphy_spam_control_status,
      if (hw) "✓" else "✗",
      if (root) RootUtilsStatusLabel() else "—",
    )
  }

  /** root 方案名（照搬 RootUtils 检测）喵 */
  private fun RootUtilsStatusLabel(): String =
    com.offsec.nhterm.dolphy_core.RootUtils.status().flavor.displayName

  private fun appendLog(msg: String) {
    if (!::logView.isInitialized) return
    logView.append("\n$msg")
  }

  override fun onDestroy() {
    stopAll()
    super.onDestroy()
  }

  companion object {
    const val GROUP_COUNT = 5
  }
}
