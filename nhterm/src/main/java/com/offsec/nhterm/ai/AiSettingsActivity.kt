package com.offsec.nhterm.ai

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.JellyTouch
import com.offsec.nhterm.tools.ThemeManager

/**
 * AI 设置页喵。
 *
 * 这是「配置 AI」的唯一入口喵：
 *   - 选服务商（默认 WhiteGavin）喵
 *   - 填 API 密钥（带**注册引导**）喵
 *   - 选模型、测连通性喵
 *   - Agent 开关、危险操作确认开关喵
 */
class AiSettingsActivity : AppCompatActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) {
      setTheme(R.style.AppTheme_Glass_NoActionBar)
      GlassStyle.enableBackgroundBlur(this)
    } else setTheme(R.style.AppTheme_NoActionBar)

    val page = GlassUi.page(this, getString(R.string.ai_settings_title))
    val c = page.content

    // ==================== 顶部说明喵 ====================
    c.addView(GlassUi.note(this, getString(R.string.ai_settings_intro)))

    // ==================== WhiteGavin 推广卡片喵 ====================
    // 网站和 App 互相推广喵：这里给出一站式的品牌介绍 + 直达入口喵
    val promoCard = GlassUi.card(this)
    promoCard.addView(TextView(this).apply {
      text = getString(R.string.ai_promo_title)
      textSize = 15f
      setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      setPadding(GlassUi.dp(this@AiSettingsActivity, AiDesign.SPACE_MD), GlassUi.dp(this@AiSettingsActivity, AiDesign.SPACE_MD),
        GlassUi.dp(this@AiSettingsActivity, AiDesign.SPACE_MD), GlassUi.dp(this@AiSettingsActivity, AiDesign.SPACE_TIGHT))
    })
    promoCard.addView(TextView(this).apply {
      text = getString(R.string.ai_promo_body)
      textSize = 12.5f
      setTextColor(Color.parseColor(AiDesign.TEXT_SECOND))
      setLineSpacing(GlassUi.dp(this@AiSettingsActivity, 3).toFloat(), 1f)
      setPadding(GlassUi.dp(this@AiSettingsActivity, 16), 0,
        GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 10))
    })
    promoCard.addView(GlassUi.buttonGhost(this, getString(R.string.ai_promo_open)) {
      runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AiConfig.SIGNUP_URL))) }
    })
    c.addView(GlassUi.spaced(this, promoCard))

    // ==================== 服务商喵 ====================
    c.addView(GlassUi.sectionTitle(this, getString(R.string.ai_settings_provider)))
    val providerCard = GlassUi.card(this)
    val current = AiConfig.currentPreset(this)
    for (preset in AiConfig.PRESETS) {
      val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 14),
          GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 14))
        isClickable = true
      }
      val mark = if (preset.id == current.id) AiDesign.Symbol.ON else AiDesign.Symbol.OFF
      val label = TextView(this).apply {
        text = "$mark  ${preset.labelZh}"
        textSize = 14.5f
        setTextColor(if (preset.id == current.id) Color.parseColor(AiDesign.STATUS_OK) else Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
      }
      row.addView(label)
      JellyTouch.attach(row, 0.98f)
      row.setOnClickListener {
        AiConfig.applyPreset(this, preset)
        recreate()
      }
      providerCard.addView(row)
      if (preset != AiConfig.PRESETS.last()) providerCard.addView(GlassUi.divider(this))
    }
    c.addView(GlassUi.spaced(this, providerCard))

    // ==================== 注册引导喵（关键喵）====================
    val preset = AiConfig.currentPreset(this)
    if (preset.keyUrl.isNotBlank()) {
      c.addView(GlassUi.sectionTitle(this, getString(R.string.ai_settings_get_key)))
      val guide = GlassUi.card(this)
      val steps = TextView(this).apply {
        text = getString(R.string.ai_settings_guide_steps, preset.labelZh, preset.keyUrl)
        textSize = 13f
        setTextColor(Color.parseColor(AiDesign.TEXT_SECOND))
        setLineSpacing(GlassUi.dp(this@AiSettingsActivity, 3).toFloat(), 1f)
        setPadding(GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 14),
          GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 8))
      }
      guide.addView(steps)
      c.addView(GlassUi.spaced(this, guide))

      c.addView(GlassUi.spaced(this, GlassUi.button(this, getString(R.string.ai_settings_open_signup)) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(preset.keyUrl))) }
      }))
    }

    // ==================== 密钥与地址喵 ====================
    c.addView(GlassUi.sectionTitle(this, getString(R.string.ai_settings_credentials)))
    val credCard = GlassUi.card(this)
    val (kw, keyEt) = GlassUi.input(
      this,
      getString(R.string.ai_settings_api_key),
      "sk-...",
      AiConfig.apiKey(this),
    )
    credCard.addView(kw)
    credCard.addView(GlassUi.divider(this))
    val (uw, urlEt) = GlassUi.input(
      this,
      getString(R.string.ai_settings_base_url),
      AiConfig.DEFAULT_BASE_URL,
      AiConfig.baseUrl(this),
    )
    credCard.addView(uw)
    credCard.addView(GlassUi.divider(this))
    val (mw, modelEt) = GlassUi.input(
      this,
      getString(R.string.ai_settings_model),
      AiConfig.DEFAULT_MODEL,
      AiConfig.model(this),
    )
    credCard.addView(mw)

    // 模型快捷预设喵：auto 是默认，还有 auto:fast / auto:smart / fusion喵
    val modelRow = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(GlassUi.dp(this@AiSettingsActivity, AiDesign.SPACE_MD), 0,
        GlassUi.dp(this@AiSettingsActivity, AiDesign.SPACE_MD), GlassUi.dp(this@AiSettingsActivity, AiDesign.SPACE_SM))
    }
    for ((key, label) in AiConfig.MODEL_PRESETS) {
      val chip = TextView(this).apply {
        text = label
        textSize = 11.5f
        setTextColor(Color.parseColor(AiDesign.TEXT_SECOND))
        background = GradientDrawable().apply {
          setColor(Color.parseColor(AiDesign.SURFACE_ALT))
          cornerRadius = GlassUi.dp(this@AiSettingsActivity, AiDesign.RADIUS_MD).toFloat()
          setStroke(GlassUi.dp(this@AiSettingsActivity, 1), Color.parseColor(AiDesign.BORDER))
        }
        setPadding(GlassUi.dp(this@AiSettingsActivity, 8), GlassUi.dp(this@AiSettingsActivity, 5),
          GlassUi.dp(this@AiSettingsActivity, 8), GlassUi.dp(this@AiSettingsActivity, 5))
        isClickable = true
        setOnClickListener { modelEt.setText(key) }
      }
      JellyTouch.attach(chip, 0.95f)
      modelRow.addView(chip, LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
      ).apply { rightMargin = GlassUi.dp(this@AiSettingsActivity, 6) })
    }
    credCard.addView(modelRow)

    c.addView(GlassUi.spaced(this, credCard))

    // 保存 + 测试喵
    c.addView(GlassUi.spaced(this, GlassUi.button(this, getString(R.string.ai_settings_save)) {
      AiConfig.setApiKey(this, keyEt.text.toString())
      AiConfig.setBaseUrl(this, urlEt.text.toString())
      AiConfig.setModel(this, modelEt.text.toString())
      AiConfig.setOnboarded(this)
      toast(getString(R.string.ai_settings_saved))
      recreate()
    }))

    val (logCard, logView) = GlassUi.logCard(this, 140)
    c.addView(GlassUi.spaced(this, GlassUi.buttonGhost(this, getString(R.string.ai_settings_test)) {
      AiConfig.setApiKey(this, keyEt.text.toString())
      AiConfig.setBaseUrl(this, urlEt.text.toString())
      AiConfig.setModel(this, modelEt.text.toString())
      logView.text = getString(R.string.ai_settings_testing)
      testConnection { line ->
        runOnUiThread { logView.append("\n$line") }
      }
    }))
    c.addView(GlassUi.spaced(this, logCard))

    // ==================== 行为开关喵 ====================
    c.addView(GlassUi.sectionTitle(this, getString(R.string.ai_settings_behavior)))
    val behaviorCard = GlassUi.card(this)
    behaviorCard.addView(toggleRow(
      getString(R.string.ai_settings_agent_enabled),
      AiConfig.agentEnabled(this),
    ) { on -> AiConfig.setAgentEnabled(this, on) })
    behaviorCard.addView(GlassUi.divider(this))
    behaviorCard.addView(toggleRow(
      getString(R.string.ai_settings_confirm_danger),
      AiConfig.confirmDangerous(this),
    ) { on -> AiConfig.setConfirmDangerous(this, on) })
    c.addView(GlassUi.spaced(this, behaviorCard))

    // ==================== 当前状态喵 ====================
    c.addView(GlassUi.spaced(this, GlassUi.note(
      this,
      if (AiConfig.isConfigured(this)) getString(R.string.ai_settings_ready)
      else getString(R.string.ai_settings_not_ready)
    )))

    // ==================== 版本信息喵 ====================
    val ver = runCatching {
      packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrDefault("?")
    c.addView(GlassUi.spaced(this, GlassUi.note(
      this, getString(R.string.ai_settings_version, ver))))
    c.addView(GlassUi.spaced(this, GlassUi.buttonGhost(this, getString(R.string.ai_settings_check_update)) {
      checkUpdate()
    }))

    setContentView(page.root)
  }

  /** 一个开关行喵 */
  private fun toggleRow(label: String, initial: Boolean, onChange: (Boolean) -> Unit): android.view.View {
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 14),
        GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 14))
      isClickable = true
    }
    val tv = TextView(this).apply {
      text = label
      textSize = 14f
      setTextColor(Color.WHITE)
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val state = TextView(this).apply {
      typeface = AiDesign.monoFont()
      text = if (initial) AiDesign.LABEL_ENABLED else AiDesign.LABEL_DISABLED
      textSize = 13f
      setTextColor(if (initial) Color.parseColor(AiDesign.STATUS_OK) else Color.parseColor(AiDesign.TEXT_MUTED))
    }
    row.addView(tv)
    row.addView(state)
    var on = initial
    JellyTouch.attach(row, 0.98f)
    row.setOnClickListener {
      on = !on
      state.text = if (on) AiDesign.LABEL_ENABLED else AiDesign.LABEL_DISABLED
      state.setTextColor(if (on) Color.parseColor(AiDesign.STATUS_OK) else Color.parseColor(AiDesign.TEXT_MUTED))
      onChange(on)
    }
    return row
  }

  /** 检查新版本喵 */
  private fun checkUpdate() {
    com.offsec.nhterm.utils.AppUpdateChecker.checkForUpdate(
      this,
      object : com.offsec.nhterm.utils.AppUpdateChecker.UpdateCheckListener {
        override fun onUpdateAvailable(
          latestVersion: String,
          downloadUrl: String,
          releaseNotes: String,
          detailsUrl: String?,
        ) {
          runOnUiThread {
            androidx.appcompat.app.AlertDialog.Builder(this@AiSettingsActivity)
              .setTitle(getString(R.string.ai_settings_update_found, latestVersion))
              .setMessage(releaseNotes.take(600))
              .setPositiveButton(getString(R.string.ai_settings_download)) { _, _ ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl))) }
              }
              .setNegativeButton(getString(R.string.ai_settings_cancel), null)
              .show()
          }
        }

        override fun onNoUpdateAvailable() {
          runOnUiThread { toast(getString(R.string.ai_settings_up_to_date)) }
        }

        override fun onError(errorMessage: String) {
          runOnUiThread { toast(getString(R.string.ai_settings_update_failed, errorMessage.take(60))) }
        }
      }
    )
  }

  /** 测一次连通性喵 */
  private fun testConnection(onLine: (String) -> Unit) {
    val key = AiConfig.apiKey(this)
    if (key.isBlank()) {
      onLine(getString(R.string.ai_settings_no_key))
      return
    }
    onLine("→ ${AiConfig.baseUrl(this)}")
    onLine("→ model: ${AiConfig.model(this)}")

    val messages = org.json.JSONArray().apply {
      put(org.json.JSONObject().put("role", "user").put("content", "ping"))
    }
    com.offsec.nhterm.utils.AIClient.chat(
      key, AiConfig.baseUrl(this), AiConfig.model(this), messages, null,
      object : com.offsec.nhterm.utils.AIClient.ChatCallback {
        override fun onSuccess(result: com.offsec.nhterm.utils.AIClient.ChatResult) {
          onLine("✓ 连接成功，模型回了 ${result.content.take(40)}")
        }
        override fun onError(error: String) {
          onLine("✗ $error")
        }
      }
    )
  }

  private fun toast(msg: String) {
    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
  }
}
