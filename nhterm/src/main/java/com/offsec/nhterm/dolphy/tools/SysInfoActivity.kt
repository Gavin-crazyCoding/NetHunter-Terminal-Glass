package com.offsec.nhterm.dolphy.tools

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/** 系统信息页喵：Dolphy 插件格式 + 设备/root 状态 */
class SysInfoActivity : AppCompatActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_sysinfo))

    val root = runCatching {
      val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
      val out = p.inputStream.bufferedReader().readText()
      p.waitFor()
      out.contains("uid=0")
    }.getOrDefault(false)

    val card = GlassUi.card(this)
    listOf(
      getString(R.string.dolphy_si_device) to "${Build.BRAND} ${Build.MODEL}",
      getString(R.string.dolphy_si_android) to "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
      getString(R.string.dolphy_si_arch) to (Build.SUPPORTED_ABIS.firstOrNull() ?: "?"),
      getString(R.string.dolphy_si_root) to if (root) getString(R.string.dolphy_yes) else getString(R.string.dolphy_no),
      getString(R.string.dolphy_si_app) to getString(R.string.dolphy_si_app_desc),
    ).forEachIndexed { i, (k, v) ->
      card.addView(GlassUi.kv(this, k, v))
      if (i < 4) card.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, card))
  }
}
