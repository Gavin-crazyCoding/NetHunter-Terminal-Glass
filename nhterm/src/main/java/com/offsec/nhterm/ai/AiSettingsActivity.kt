package com.offsec.nhterm.ai

import android.content.Context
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

  /** 更新状态提示行喵 */
  private var updateStatus: TextView? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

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

    // ==================== 系统提示词（可自定义）喵 ====================
    c.addView(GlassUi.sectionTitle(this, getString(R.string.ai_settings_prompt_title)))
    val promptCard = GlassUi.card(this)
    promptCard.addView(TextView(this).apply {
      text = getString(R.string.ai_settings_prompt_desc)
      textSize = 12.5f
      setTextColor(Color.parseColor(AiDesign.TEXT_SECOND))
      setLineSpacing(GlassUi.dp(this@AiSettingsActivity, 3).toFloat(), 1f)
      setPadding(GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 12),
        GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 6))
    })
    promptCard.addView(TextView(this).apply {
      val custom = AiConfig.hasCustomSystemPrompt(this@AiSettingsActivity)
      text = (if (custom) getString(R.string.ai_settings_prompt_custom)
              else getString(R.string.ai_settings_prompt_default)) +
        " · " + getString(if (custom) R.string.ai_settings_prompt_custom_note
                           else R.string.ai_settings_prompt_default_note)
      textSize = 12f
      setTextColor(Color.parseColor(if (custom) AiDesign.STATUS_OK else AiDesign.TEXT_MUTED))
      setPadding(GlassUi.dp(this@AiSettingsActivity, 16), 0,
        GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 8))
    })
    promptCard.addView(GlassUi.buttonGhost(this, getString(R.string.ai_settings_prompt_edit)) {
      editSystemPromptDialog()
    })
    promptCard.addView(GlassUi.buttonGhost(this, getString(R.string.ai_settings_prompt_reset)) {
      android.app.AlertDialog.Builder(this)
        .setTitle(R.string.ai_settings_prompt_title)
        .setMessage(R.string.ai_settings_prompt_reset_confirm)
        .setPositiveButton(R.string.ai_settings_prompt_ok) { _, _ ->
          AiConfig.resetSystemPrompt(this)
          toast(getString(R.string.ai_settings_prompt_reset_done))
          recreate()
        }
        .setNegativeButton(R.string.ai_settings_prompt_cancel, null)
        .show()
    })
    c.addView(GlassUi.spaced(this, promptCard))

    // ==================== MCP 服务喵 ====================
    c.addView(GlassUi.sectionTitle(this, getString(R.string.mcp_title)))
    val mcpCard = GlassUi.card(this)
    mcpCard.addView(TextView(this).apply {
      text = getString(R.string.mcp_desc)
      textSize = 12.5f
      setTextColor(Color.parseColor(AiDesign.TEXT_SECOND))
      setLineSpacing(GlassUi.dp(this@AiSettingsActivity, 3).toFloat(), 1f)
      setPadding(GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 12),
        GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 6))
    })
    com.offsec.nhterm.mcp.McpConfig.init(this)
    // 端点喵
    mcpCard.addView(GlassUi.kv(this, getString(R.string.mcp_endpoint),
      com.offsec.nhterm.mcp.McpConfig.endpoint(this)))
    mcpCard.addView(GlassUi.divider(this))
    // 开关喵
    mcpCard.addView(toggleRow(getString(R.string.mcp_enable),
      com.offsec.nhterm.mcp.McpConfig.enabled(this)) { on ->
      com.offsec.nhterm.mcp.McpConfig.setEnabled(this, on)
      if (on) {
        com.offsec.nhterm.mcp.McpService.start(this)
        toast(getString(R.string.mcp_started))
      } else {
        com.offsec.nhterm.mcp.McpService.stop(this)
        toast(getString(R.string.mcp_stopped))
      }
    })
    mcpCard.addView(GlassUi.divider(this))
    // 局域网访问喵
    mcpCard.addView(toggleRow(getString(R.string.mcp_remote),
      com.offsec.nhterm.mcp.McpConfig.allowRemote(this)) { on ->
      com.offsec.nhterm.mcp.McpConfig.setAllowRemote(this, on)
      if (com.offsec.nhterm.mcp.McpConfig.enabled(this)) {
        com.offsec.nhterm.mcp.McpService.restart(this)
      }
      recreate()
    })
    mcpCard.addView(GlassUi.divider(this))
    // 令牌显示/复制喵
    mcpCard.addView(GlassUi.buttonGhost(this, getString(R.string.mcp_token_show)) {
      val token = com.offsec.nhterm.mcp.McpConfig.token(this)
      android.app.AlertDialog.Builder(this)
        .setTitle(R.string.mcp_token)
        .setMessage(token)
        .setPositiveButton(android.R.string.copy,
          android.content.DialogInterface.OnClickListener { _, _ ->
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("MCP token", token))
            toast("已复制")
          })
        .setNegativeButton(R.string.ai_settings_prompt_ok, null)
        .show()
    })
    mcpCard.addView(GlassUi.buttonGhost(this, getString(R.string.mcp_token_reset)) {
      com.offsec.nhterm.mcp.McpConfig.regenerateToken(this)
      if (com.offsec.nhterm.mcp.McpConfig.enabled(this)) {
        com.offsec.nhterm.mcp.McpService.restart(this)
      }
      toast("令牌已重置")
      recreate()
    })
    c.addView(GlassUi.spaced(this, mcpCard))

    // ==================== 插件管理喵 ====================
    c.addView(GlassUi.sectionTitle(this, getString(R.string.plugin_title)))
    val pluginCard = GlassUi.card(this)
    pluginCard.addView(TextView(this).apply {
      text = getString(R.string.plugin_desc)
      textSize = 12.5f
      setTextColor(Color.parseColor(AiDesign.TEXT_SECOND))
      setLineSpacing(GlassUi.dp(this@AiSettingsActivity, 3).toFloat(), 1f)
      setPadding(GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 12),
        GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 6))
    })
    // 重载插件按钮喵
    pluginCard.addView(GlassUi.buttonGhost(this, getString(R.string.plugin_reload)) {
      com.offsec.nhterm.plugin.PluginManager.scan(this)
      toast(getString(R.string.plugin_reloaded))
      recreate()
    })
    // 开发者说明喵
    pluginCard.addView(GlassUi.buttonGhost(this, getString(R.string.plugin_guide)) {
      android.app.AlertDialog.Builder(this)
        .setTitle(R.string.plugin_guide)
        .setMessage(R.string.plugin_guide_msg)
        .setPositiveButton(R.string.ai_settings_prompt_ok, null)
        .show()
    })
    // 插件列表喵
    com.offsec.nhterm.plugin.PluginManager.scan(this)
    val plugins = com.offsec.nhterm.plugin.PluginManager.list()
    if (plugins.isEmpty()) {
      pluginCard.addView(TextView(this).apply {
        text = getString(R.string.plugin_empty)
        textSize = 12f
        setTextColor(Color.parseColor(AiDesign.TEXT_MUTED))
        setPadding(GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 10),
          GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 12))
      })
    } else {
      plugins.forEach { p ->
        pluginCard.addView(pluginRow(p))
        pluginCard.addView(GlassUi.divider(this))
      }
    }
    c.addView(GlassUi.spaced(this, pluginCard))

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
    // 状态行：检查中/已最新/失败都在这里显示，比 toast 可靠喵
    updateStatus = TextView(this).apply {
      text = ""
      textSize = 12f
      setTextColor(Color.parseColor(AiDesign.TEXT_SECOND))
      gravity = Gravity.CENTER
      setPadding(0, GlassUi.dp(this@AiSettingsActivity, AiDesign.SPACE_SM), 0, 0)
    }
    c.addView(updateStatus)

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

  /**
   * 检查更新喵。
   *
   * 两条路都走喵：
   *   1. 先查 GitHub Release —— 能拿到最新 APK 直链，支持**自动下载安装**喵
   *   2. GitHub 不通时回落官网 JSON —— 原有机制保持不变喵
   */
  private fun checkUpdate() {
    setUpdateStatus(getString(R.string.ai_settings_checking), AiDesign.TEXT_SECOND)

    com.offsec.nhterm.utils.RemoteUpdater.check(
      this,
      object : com.offsec.nhterm.utils.RemoteUpdater.Listener {
        override fun onFound(
          info: com.offsec.nhterm.utils.RemoteUpdater.ReleaseInfo,
          fromGithub: Boolean,
        ) {
          showRemoteUpdate(info, fromGithub)
        }

        override fun onUpToDate(current: String) {
          setUpdateStatus(getString(R.string.ai_settings_up_to_date), AiDesign.STATUS_OK)
        }

        override fun onError(message: String) {
          // 远程都不通 —— 回落官网机制喵
          setUpdateStatus(getString(R.string.ai_settings_fallback_official), AiDesign.TEXT_SECOND)
          checkOfficialSite()
        }
      }
    )
  }

  /** 发现远程新版，弹自动更新对话框喵 */
  private fun showRemoteUpdate(
    info: com.offsec.nhterm.utils.RemoteUpdater.ReleaseInfo,
    fromGithub: Boolean,
  ) {
    val hasApk = !info.apkUrl.isNullOrBlank()
    val msg = buildString {
      // 来自 GitHub 时提醒可能需要加速器喵
      if (fromGithub) {
        appendLine(getString(R.string.ai_settings_github_hint))
        appendLine()
      }
      appendLine(info.notes.take(2000))
      if (hasApk && info.apkSize > 0) {
        appendLine()
        appendLine(getString(R.string.ai_settings_apk_size, info.apkSize / 1024 / 1024))
      }
    }

    androidx.appcompat.app.AlertDialog.Builder(this)
      .setTitle(getString(R.string.ai_settings_update_found, info.version))
      .setMessage(msg)
      .setPositiveButton(
        getString(if (hasApk) R.string.ai_settings_auto_update else R.string.ai_settings_download)
      ) { _, _ ->
        if (hasApk) startAutoUpdate(info)
        else runCatching {
          startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.pageUrl)))
        }
      }
      .setNeutralButton(getString(R.string.ai_settings_view_release)) { _, _ ->
        runCatching {
          startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.pageUrl)))
        }
      }
      .setNegativeButton(getString(R.string.ai_settings_cancel), null)
      .show()
  }

  /** 自动下载并拉起安装器喵 */
  private fun startAutoUpdate(info: com.offsec.nhterm.utils.RemoteUpdater.ReleaseInfo) {
    val progress = android.app.ProgressDialog(this).apply {
      setTitle(getString(R.string.ai_settings_downloading))
      setMessage(getString(R.string.ai_settings_starting))
      setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL)
      max = 100
      setCancelable(false)
      show()
    }

    com.offsec.nhterm.utils.RemoteUpdater.downloadAndInstall(
      this, info,
      object : com.offsec.nhterm.utils.RemoteUpdater.DownloadListener {
        override fun onProgress(bytes: Long, total: Long) {
          if (total > 0) {
            progress.progress = ((bytes * 100) / total).toInt().coerceIn(0, 100)
            progress.setMessage(
              getString(
                R.string.ai_settings_progress,
                bytes / 1024 / 1024, total / 1024 / 1024,
              )
            )
          }
        }

        override fun onDone(file: java.io.File) {
          progress.dismiss()
          toast(getString(R.string.ai_settings_install_hint))
        }

        override fun onError(message: String) {
          progress.dismiss()
          toast(getString(R.string.ai_settings_download_failed, message.take(80)))
        }
      }
    )
  }

  /** 原有的官网 JSON 检查喵（保持不变）喵 */
  private fun checkOfficialSite() {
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
          runOnUiThread {
            setUpdateStatus(getString(R.string.ai_settings_up_to_date), AiDesign.STATUS_OK)
          }
        }

        override fun onError(errorMessage: String) {
          runOnUiThread {
            setUpdateStatus(
              getString(R.string.ai_settings_update_failed, errorMessage.take(60)),
              AiDesign.STATUS_ERR,
            )
          }
        }
      }
    )
  }

  /** 更新状态行喵 */
  private fun setUpdateStatus(text: String, color: String) {
    runOnUiThread {
      updateStatus?.text = text
      updateStatus?.setTextColor(Color.parseColor(color))
    }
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

  /** 编辑系统提示词对话框喵：预填当前生效的提示词，保存为空即恢复默认喵 */
  private fun editSystemPromptDialog() {
    val current = AiConfig.systemPrompt(this)
    val et = android.widget.EditText(this).apply {
      setText(current)
      gravity = Gravity.TOP or Gravity.START
      textSize = 12f
      setPadding(GlassUi.dp(this@AiSettingsActivity, 12), GlassUi.dp(this@AiSettingsActivity, 10),
        GlassUi.dp(this@AiSettingsActivity, 12), GlassUi.dp(this@AiSettingsActivity, 10))
      isSingleLine = false
      minLines = 12
      maxLines = 20
    }
    val scroll = android.widget.ScrollView(this).apply {
      addView(et)
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        GlassUi.dp(this@AiSettingsActivity, 360))
    }
    android.app.AlertDialog.Builder(this)
      .setTitle(R.string.ai_settings_prompt_edit)
      .setView(scroll)
      .setPositiveButton(R.string.ai_settings_prompt_ok) { _, _ ->
        val text = et.text?.toString().orEmpty()
        if (text.isBlank() || text.trim() == AiConfig.defaultSystemPrompt(this).trim()) {
          AiConfig.resetSystemPrompt(this)
          toast(getString(R.string.ai_settings_prompt_reset_done))
        } else {
          AiConfig.setSystemPrompt(this, text)
          toast(getString(R.string.ai_settings_prompt_saved))
        }
        recreate()
      }
      .setNeutralButton(R.string.ai_settings_prompt_reset) { _, _ ->
        AiConfig.resetSystemPrompt(this)
        toast(getString(R.string.ai_settings_prompt_reset_done))
        recreate()
      }
      .setNegativeButton(R.string.ai_settings_prompt_cancel, null)
      .show()
  }

  /** 一行插件信息 + 启用开关喵 */
  private fun pluginRow(p: com.offsec.nhterm.plugin.PluginManager.Plugin): android.view.View {
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = android.view.Gravity.CENTER_VERTICAL
      setPadding(GlassUi.dp(this@AiSettingsActivity, 16), GlassUi.dp(this@AiSettingsActivity, 12),
        GlassUi.dp(this@AiSettingsActivity, 14), GlassUi.dp(this@AiSettingsActivity, 12))
    }
    val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    info.addView(TextView(this).apply {
      text = "${p.name}  ·  ${p.version}" + if (p.author.isNotBlank()) "  ·  ${p.author}" else ""
      textSize = 13.5f
      setTextColor(Color.parseColor(AiDesign.TEXT_PRIMARY))
    })
    info.addView(TextView(this).apply {
      text = getString(R.string.plugin_tools) + ": " +
        p.tools.joinToString { it.name } +
        (if (p.error.isNotBlank()) "  ·  " + getString(R.string.plugin_error) + ": " + p.error else "")
      textSize = 11f
      setTextColor(Color.parseColor(if (p.error.isNotBlank()) AiDesign.STATUS_ERR else AiDesign.TEXT_MUTED))
    })
    row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

    val sw = android.widget.Switch(this).apply {
      isChecked = p.enabled
      setOnCheckedChangeListener { _, on ->
        com.offsec.nhterm.plugin.PluginManager.setEnabled(p.id, on)
      }
    }
    row.addView(sw)
    return row
  }

  private fun toast(msg: String) {
    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
  }
}
