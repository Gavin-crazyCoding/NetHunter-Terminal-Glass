package com.offsec.nhterm.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.offsec.nhterm.R
import com.offsec.nhterm.tools.BackgroundManager
import com.offsec.nhterm.tools.PanelAppearance
import com.offsec.nhterm.tools.ThemeManager

/**
 * 外观与背景设置喵。
 *
 * 挂在 NetHunter 自己三点菜单 → 设置 →「外观与背景」，
 * 集中管理玻璃风格、背景（纯色/图片/视频）、各种透明度喵。
 *
 * 这里用 AppCompatActivity + PreferenceFragmentCompat（androidx），
 * 而不是项目里那套老 android.preference.PreferenceActivity——
 * 因为需要 registerForActivityResult 来优雅地选图片/视频喵。
 */
class AppearanceSettingsActivity : AppCompatActivity() {

  private var pendingType: String = BackgroundManager.TYPE_IMAGE

  override fun onCreate(savedInstanceState: Bundle?) {
    // 先按外观模式定主题，再 super.onCreate喵
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    // NoActionBar 主题下自己搭标题栏，避免系统 ActionBar 与页面标题重复喵

    BackgroundManager.init(this)
    PanelAppearance.init(this)
    ThemeManager.init(this)

    // 自绘玻璃标题栏喵（NoActionBar 主题下）
    val root = android.widget.LinearLayout(this).apply {
      orientation = android.widget.LinearLayout.VERTICAL
      fitsSystemWindows = true
      // 玻璃模式下页面底透明喵（浮在屏幕上）
      if (ThemeManager.isGlass()) {
        val a = PanelAppearance.pageTintAlpha()
        setBackgroundColor(if (a <= 0) android.graphics.Color.TRANSPARENT
          else android.graphics.Color.argb(a, 8, 12, 18))
      }
    }
    val bar = android.widget.LinearLayout(this).apply {
      orientation = android.widget.LinearLayout.HORIZONTAL
      gravity = android.view.Gravity.CENTER_VERTICAL
      setPadding(dp(8), dp(6), dp(16), dp(6))
      setBackgroundColor(
        androidx.core.content.ContextCompat.getColor(
          this@AppearanceSettingsActivity, R.color.glass_toolbar_background
        )
      )
    }
    val back = android.widget.ImageButton(this).apply {
      setImageResource(R.drawable.ic_back_white_24dp)
      background = null
      setColorFilter(
        androidx.core.content.ContextCompat.getColor(
          this@AppearanceSettingsActivity, R.color.glass_on_surface
        )
      )
      setPadding(dp(12), dp(12), dp(12), dp(12))
      setOnClickListener { finish() }
    }
    val title = android.widget.TextView(this).apply {
      text = getString(R.string.appearance_settings)
      setTextColor(
        androidx.core.content.ContextCompat.getColor(
          this@AppearanceSettingsActivity, R.color.glass_on_surface
        )
      )
      textSize = 19f
      setPadding(dp(10), 0, 0, 0)
    }
    bar.addView(back, android.widget.LinearLayout.LayoutParams(dp(44), dp(44)))
    bar.addView(title, android.widget.LinearLayout.LayoutParams(0, dp(48), 1f))
    root.addView(bar, android.widget.LinearLayout.LayoutParams(
        android.view.ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
      ))

    val fragHolder = android.widget.FrameLayout(this).apply {
      id = android.R.id.content + 1000
    }
    root.addView(fragHolder, android.widget.LinearLayout.LayoutParams(
        android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
      ))
    setContentView(root)

    supportFragmentManager.beginTransaction()
      .replace(fragHolder.id, AppearanceFragment())
      .commit()

    // 玻璃底喵：直接给 decorView 设背景，不包裹内容，
    // 否则会把 ActionBar 也包进去造成"双标题栏"喵。
    if (ThemeManager.isGlass()) {
      window.decorView.post {
        com.offsec.nhterm.tools.GlassStyle.enableBackgroundBlur(this)
        com.offsec.nhterm.tools.GlassListStyler.stylePreferenceList(this)
      }
    }
  }

  private fun dp(v: Int): Int =
    (v * resources.displayMetrics.density).toInt()

  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    if (item.itemId == android.R.id.home) finish()
    return super.onOptionsItemSelected(item)
  }

  fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

  class AppearanceFragment : PreferenceFragmentCompat() {

    /** 选图 / 选视频喵 */
    private val picker = registerForActivityResult(
      androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
      if (uri == null) return@registerForActivityResult
      val act = activity ?: return@registerForActivityResult
      runCatching {
        act.contentResolver.takePersistableUriPermission(
          uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
      }
      val type = when (val t = act.getSharedPreferences("nhterm_tools", MODE_PRIVATE)
        .getString("pending_bg_type", BackgroundManager.TYPE_IMAGE)) {
        else -> t ?: BackgroundManager.TYPE_IMAGE
      }
      BackgroundManager.setType(type)
      BackgroundManager.setUri(uri.toString())
      refresh()
      (act as? AppearanceSettingsActivity)?.toast(act.getString(R.string.bg_applied))
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
      val ctx = requireContext()
      BackgroundManager.init(ctx)
      PanelAppearance.init(ctx)
      ThemeManager.init(ctx)
      setPreferencesFromResource(R.xml.settings_appearance, rootKey)
    }

    override fun onResume() {
      super.onResume()
      refresh()
    }

    private fun refresh() {
      val ctx = context ?: return
      val act = activity ?: return

      // ---- 玻璃界面喵 ----
      findPreference<SwitchPreferenceCompat>("pref_glass_ui")?.apply {
        isChecked = ThemeManager.isGlass()
        setOnPreferenceChangeListener { _, v ->
          ThemeManager.set(if (v == true) ThemeManager.GLASS else ThemeManager.CLASSIC)
          (act as? AppearanceSettingsActivity)?.toast(ctx.getString(R.string.restart_to_apply))
          true
        }
      }

      // ---- 背景类型喵 ----
      findPreference<ListPreference>("pref_bg_type")?.apply {
        value = BackgroundManager.type()
        setOnPreferenceChangeListener { _, v ->
          val type = v.toString()
          when (type) {
            BackgroundManager.TYPE_IMAGE -> {
              act.getSharedPreferences("nhterm_tools", MODE_PRIVATE)
                .edit().putString("pending_bg_type", BackgroundManager.TYPE_IMAGE).apply()
              picker.launch(arrayOf("image/*"))
              false
            }
            BackgroundManager.TYPE_VIDEO -> {
              act.getSharedPreferences("nhterm_tools", MODE_PRIVATE)
                .edit().putString("pending_bg_type", BackgroundManager.TYPE_VIDEO).apply()
              picker.launch(arrayOf("video/*"))
              false
            }
            else -> {
              BackgroundManager.setType(type)
              true
            }
          }
        }
      }

      bindSlider("pref_bg_dim", BackgroundManager.dim()) { v ->
        BackgroundManager.setDim(v)
      }
      bindSlider("pref_page_alpha", PanelAppearance.pageAlpha()) { v ->
        PanelAppearance.setPageAlpha(v)
        // 立即刷新当前页面与窗口底喵
        runCatching {
          val a = PanelAppearance.pageTintAlpha()
          act.window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(
            if (a <= 0) android.graphics.Color.TRANSPARENT
            else android.graphics.Color.argb(a, 8, 12, 18)))
          com.offsec.nhterm.tools.FloatingBlur.reapply(act)
        }
      }
      bindSlider("pref_page_blur", PanelAppearance.pageBlur()) { v ->
        PanelAppearance.setPageBlur(v)
        // 拖滑杆时实时重算当前页面的模糊背景喵
        runCatching { com.offsec.nhterm.tools.FloatingBlur.reapply(act) }
      }
      bindSlider("pref_term_alpha", BackgroundManager.termAlpha()) { v ->
        BackgroundManager.setTermAlpha(v)
      }
      bindSlider("pref_panel_alpha", PanelAppearance.alpha()) { v ->
        PanelAppearance.setAlpha(v)
      }
      bindSlider("pref_panel_icon", PanelAppearance.iconDp()) { v ->
        PanelAppearance.setIconDp(v)
      }

      findPreference<Preference>("pref_bg_clear")?.setOnPreferenceClickListener {
        BackgroundManager.reset()
        refresh()
        (act as? AppearanceSettingsActivity)?.toast(ctx.getString(R.string.bg_cleared))
        true
      }
    }

    private fun bindSlider(
      key: String,
      value: Int,
      onChange: (Int) -> Unit,
    ) {
      val pref = findPreference<androidx.preference.SeekBarPreference>(key) ?: return
      pref.value = value
      pref.summary = suffixFor(key, value)
      pref.setOnPreferenceChangeListener { p, v ->
        val n = v as Int
        onChange(n)
        p.summary = suffixFor(key, n)
        true
      }
    }

    private fun suffixFor(key: String, v: Int): String =
      if (key == "pref_panel_icon") "${v}dp" else "$v%"
  }
}
