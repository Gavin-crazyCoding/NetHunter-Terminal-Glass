package com.offsec.nhterm.dolphy

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.nfc.NfcCardDbActivity
import com.offsec.nhterm.dolphy.nfc.NfcToolsActivity
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * Dolphy 功能中心喵。
 *
 * 把 Dolphy Enhanced 的 16 个模块收拢成一个入口，
 * UI 全部用 nhterm 现有的流体玻璃 View 体系重写（不引入 Compose）喵。
 */
class DolphyCenterActivity : AppCompatActivity() {

  private lateinit var content: LinearLayout

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_center_title))
    content = page.content
    build()
  }

  private fun build() {
    content.removeAllViews()

    // ---- NFC / RFID（4 个）喵 ----
    section(getString(R.string.dolphy_group_nfc), listOf(
      e(R.string.dolphy_nfc_tools, R.string.dolphy_nfc_tools_desc, "📡") { go(com.offsec.nhterm.dolphy.nfc.NfcToolsActivity::class.java) },
      e(R.string.dolphy_card_db, R.string.dolphy_card_db_desc, "💳") { go(com.offsec.nhterm.dolphy.nfc.NfcCardDbActivity::class.java) },
      e(R.string.dolphy_nfc_write, R.string.dolphy_nfc_write_hint, "✍️") { go(com.offsec.nhterm.dolphy.nfc.NfcWriteActivity::class.java) },
    ))

    // ---- IR 红外（5 个）喵 ----
    section(getString(R.string.dolphy_group_ir), listOf(
      e(R.string.dolphy_ir_remotes, R.string.dolphy_ir_remotes_desc, "🎛") { go(com.offsec.nhterm.dolphy.ir.IrRemoteActivity::class.java) },
      e(R.string.dolphy_ir_universal, R.string.dolphy_ir_universal_desc, "📺") { go(com.offsec.nhterm.dolphy.ir.IrLibraryActivity::class.java) },
      e(R.string.dolphy_ir_favorites, R.string.dolphy_ir_favorites_desc, "⭐") { go(com.offsec.nhterm.dolphy.ir.IrFavoritesActivity::class.java) },
      e(R.string.dolphy_ir_storm, R.string.dolphy_ir_storm_hint, "⚡") { go(com.offsec.nhterm.dolphy.ir.IrStormActivity::class.java) },
    ))

    // ---- 蓝牙（9 个）喵 ----
    section(getString(R.string.dolphy_group_bt), listOf(
      e(R.string.dolphy_bt_scan, R.string.dolphy_bt_scan_desc, "🔵") { go(com.offsec.nhterm.dolphy.bt.BleScanActivity::class.java) },
      e(R.string.dolphy_spam_control_title, R.string.dolphy_bt_spam_desc, "💥") { go(com.offsec.nhterm.dolphy.bt.SpamControlActivity::class.java) },
      e(R.string.dolphy_ble_spam, R.string.dolphy_ble_spam_desc, "📢") { go(com.offsec.nhterm.dolphy.bt.BleSpamActivity::class.java) },
      e(R.string.dolphy_bt_jammer, R.string.dolphy_bt_jammer_desc, "🚫") { go(com.offsec.nhterm.dolphy.bt.BtJammerActivity::class.java) },
      e(R.string.dolphy_bt_audio, R.string.dolphy_bt_audio_desc, "🎧") { go(com.offsec.nhterm.dolphy.bt.AudioScanActivity::class.java) },
      e(R.string.dolphy_bt_audio_stress, R.string.dolphy_bt_audio_stress_desc, "🔊") { go(com.offsec.nhterm.dolphy.bt.BtAudioStressActivity::class.java) },
      e(R.string.dolphy_ble_tools, R.string.dolphy_ble_tools_desc, "📶") { go(com.offsec.nhterm.dolphy.bt.OuiLookupActivity::class.java) },
      e(R.string.dolphy_hid, R.string.dolphy_hid_desc, "⌨") { go(com.offsec.nhterm.dolphy.hid.HidKeyboardActivity::class.java) },
    ))

    // ---- 网络（8 个）喵 ----
    section(getString(R.string.dolphy_group_net), listOf(
      e(R.string.dolphy_net_diag, R.string.dolphy_net_diag_desc, "🩺") { go(com.offsec.nhterm.dolphy.net.NetDiagActivity::class.java) },
      e(R.string.dolphy_lan_scan, R.string.dolphy_lan_scan_desc, "🔍") { go(com.offsec.nhterm.dolphy.net.LanScanActivity::class.java) },
      e(R.string.dolphy_cam_scan, R.string.dolphy_cam_scan_desc, "📷") { go(com.offsec.nhterm.dolphy.net.CamScanActivity::class.java) },
      e(R.string.dolphy_tv_cast, R.string.dolphy_tv_cast_desc, "🖥") { go(com.offsec.nhterm.dolphy.net.TvCastActivity::class.java) },
      e(R.string.dolphy_nrf_scan, R.string.dolphy_nrf_hint, "📡") { go(com.offsec.nhterm.dolphy.net.NrfScanActivity::class.java) },
      e(R.string.dolphy_wifi_print, R.string.dolphy_print_hint, "🖨") { go(com.offsec.nhterm.dolphy.net.WifiPrintActivity::class.java) },
      e(R.string.dolphy_router_tools, R.string.dolphy_router_hint, "🌐") { go(com.offsec.nhterm.dolphy.net.RouterToolsActivity::class.java) },
      e(R.string.dolphy_brute_title, R.string.dolphy_brute_notice, "🔓") { go(com.offsec.nhterm.dolphy.net.BruteForceActivity::class.java) },
    ))

    // ---- 工具（6 个）喵 ----
    section(getString(R.string.dolphy_group_tools), listOf(
      e(R.string.dolphy_wordlist, R.string.dolphy_wordlist_desc, "📝") { go(com.offsec.nhterm.dolphy.wordlist.WordlistActivity::class.java) },
      e(R.string.dolphy_qr, R.string.dolphy_qr_desc, "▦") { go(com.offsec.nhterm.dolphy.qr.QrToolsActivity::class.java) },
      e(R.string.dolphy_qr_spoof, R.string.dolphy_qr_spoof_hint, "🖼") { go(com.offsec.nhterm.dolphy.tools.QrSpoofActivity::class.java) },
      e(R.string.dolphy_badusb_lib, R.string.dolphy_badusb_hint, "🔌") { go(com.offsec.nhterm.dolphy.tools.BadUsbActivity::class.java) },
      e(R.string.dolphy_scooter, R.string.dolphy_scooter_desc, "🛴") { go(com.offsec.nhterm.dolphy.tools.ScooterHackActivity::class.java) },
    ))

    // ---- 插件与系统（5 个）喵 ----
    section(getString(R.string.dolphy_group_plugin), listOf(
      e(R.string.dolphy_plugin_hub, R.string.dolphy_plugin_hint, "🧩") { go(com.offsec.nhterm.dolphy.plugin.PluginHubActivity::class.java) },
      e(R.string.dolphy_plugin_security, R.string.dolphy_plugin_sec_note, "🛡") { go(com.offsec.nhterm.dolphy.plugin.PluginSecurityActivity::class.java) },
      e(R.string.dolphy_ai_module, R.string.dolphy_ai_desc, "🤖") { go(com.offsec.nhterm.dolphy.ai.AiModuleActivity::class.java) },
      e(R.string.dolphy_chat, R.string.dolphy_chat_desc, "💬") { go(com.offsec.nhterm.dolphy.chat.DolphyChatActivity::class.java) },
      e(R.string.dolphy_sysinfo, R.string.dolphy_si_app_desc, "ℹ️") { go(com.offsec.nhterm.dolphy.tools.SysInfoActivity::class.java) },
    ))
  }

  /** 启动页面喵 */
  private fun go(cls: Class<*>) {
    startActivity(Intent(this, cls))
  }

  /** 构造一个入口喵 */
  private fun e(title: Int, subtitle: Int, icon: String, action: () -> Unit): Entry =
    Entry(getString(title), getString(subtitle), icon, action)

  /** 未完成模块的占位提示喵 */
  private fun openPlaceholder(name: String) {
    androidx.appcompat.app.AlertDialog.Builder(this, R.style.DialogStyle)
      .setTitle(name)
      .setMessage(getString(R.string.dolphy_coming_soon))
      .setPositiveButton(android.R.string.ok, null)
      .show()
  }

  /** 一个入口项喵 */
  private data class Entry(
    val title: String,
    val subtitle: String,
    val icon: String,
    val action: () -> Unit,
  )

  /** 一个分组 = 一整块玻璃喵 */
  private fun section(title: String, items: List<Entry>) {
    content.addView(GlassUi.sectionTitle(this, title))
    val card = GlassUi.card(this)
    items.forEachIndexed { i, e ->
      card.addView(GlassUi.row(this, e.title, e.subtitle, e.icon, e.action))
      if (i != items.size - 1) card.addView(GlassUi.divider(this))
    }
    content.addView(card, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
  }
}
