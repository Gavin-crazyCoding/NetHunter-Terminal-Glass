package com.offsec.nhterm.dolphy.plugin

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * 插件中心页喵。Dolphy 插件是 .dolphyplugin（本质是 zip），
 * 这里提供导入、列表、说明喵。
 */
class PluginHubActivity : AppCompatActivity() {

  private lateinit var listContainer: LinearLayout
  private val prefs by lazy { getSharedPreferences("nh_dolphy_plugins", MODE_PRIVATE) }

  private val pick = registerForActivityResult(
    ActivityResultContracts.GetContent(),
  ) { uri: Uri? -> uri?.let { importPlugin(it) } }

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_plugin_hub))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_plugin_hint)))
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_plugin_import)) {
      pick.launch("*/*")
    })
    page.content.addView(GlassUi.sectionTitle(this, getString(R.string.dolphy_plugin_installed)))
    listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(listContainer)

    page.content.addView(
      GlassUi.buttonGhost(this, getString(R.string.dolphy_plugin_security)) {
        startActivity(Intent(this, PluginSecurityActivity::class.java))
      }
    )
    render()
  }

  override fun onResume() {
    super.onResume()
    render()
  }

  private fun importPlugin(uri: Uri) {
    val name = uri.lastPathSegment ?: "plugin.dolphyplugin"
    val arr = load()
    val exists = (0 until arr.length()).any { arr.optJSONObject(it)?.optString("name") == name }
    if (exists) return
    arr.put(JSONObject().put("name", name).put("uri", uri.toString()))
    save(arr)
    render()
  }

  private fun load(): JSONArray = runCatching {
    JSONArray(prefs.getString("list", "[]"))
  }.getOrDefault(JSONArray())

  private fun save(arr: JSONArray) {
    prefs.edit().putString("list", arr.toString()).apply()
  }

  private fun render() {
    listContainer.removeAllViews()
    val arr = load()
    if (arr.length() == 0) {
      listContainer.addView(TextView(this).apply {
        text = getString(R.string.dolphy_plugin_none)
        textSize = 13f
        setTextColor(Color.parseColor("#99FFFFFF"))
        setPadding(0, GlassUi.dp(this@PluginHubActivity, 24), 0, 0)
      })
      return
    }
    val card = GlassUi.card(this)
    for (i in 0 until arr.length()) {
      val o = arr.getJSONObject(i)
      card.addView(
        GlassUi.row(
          this, o.optString("name"), getString(R.string.dolphy_plugin_imported), "🧩"
        ) {}
      )
      if (i != arr.length() - 1) card.addView(GlassUi.divider(this))
    }
    listContainer.addView(GlassUi.spaced(this, card))
  }
}
