package com.offsec.nhterm.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * AI 配置中心喵。
 *
 * 默认服务商是 **WhiteGavin**（`https://pro.cowmc.net/v1`）喵 ——
 * 这是主人旗下的站点，和这个 App 互相推广喵。
 *
 * 密钥策略喵：
 *   密钥**不内置**，必须用户自己填喵。
 *   但第一次打开 AI 时不能只丢一个空输入框 ——
 *   要告诉用户「去哪注册、怎么拿密钥、填在哪」喵。
 */
object AiConfig {

  private const val PREF = "nhterm_ai"
  private const val KEY_API_KEY = "api_key"
  private const val KEY_BASE_URL = "base_url"
  private const val KEY_MODEL = "model"
  private const val KEY_ONBOARDED = "onboarded"
  private const val KEY_ENABLED = "agent_enabled"
  private const val KEY_BUBBLE = "bubble_enabled"
  private const val KEY_CONFIRM_DANGER = "confirm_dangerous"
  private const val KEY_SYSTEM_PROMPT = "system_prompt_custom"

  // ==================== 默认值喵 ====================

  /** WhiteGavin 的 API 地址喵 */
  const val DEFAULT_BASE_URL = "https://pro.cowmc.net/v1"

  /** 默认模型喵 */
  const val DEFAULT_MODEL = "auto"

  /** 注册/拿密钥的引导页喵 */
  const val SIGNUP_URL = "https://pro.cowmc.net"

  /**
   * 模型预设喵。
   *
   * pro.cowmc.net 是智能路由网关 —— 默认填 `auto`，
   * 让路由在 43 家提供方、634 个模型之间自动择优喵。
   */
  val MODEL_PRESETS = listOf(
    "auto" to "智能路由（推荐）",
    "auto:fast" to "最快",
    "auto:smart" to "最智能",
    "fusion" to "多模型合成",
  )

  /** 服务商预设喵 */
  data class Preset(
    val id: String,
    val labelZh: String,
    val labelEn: String,
    val baseUrl: String,
    val model: String,
    /** 去哪里拿密钥喵 */
    val keyUrl: String,
    val noteZh: String,
  )

  val PRESETS = listOf(
    Preset(
      id = "whitegavin",
      labelZh = "WhiteGavin（推荐）",
      labelEn = "WhiteGavin (recommended)",
      baseUrl = DEFAULT_BASE_URL,
      model = DEFAULT_MODEL,
      keyUrl = SIGNUP_URL,
      noteZh = "注册即观察者，直接获得 sk-cp- 开头的 API 密钥喵",
    ),
    Preset(
      id = "openai",
      labelZh = "OpenAI 官方",
      labelEn = "OpenAI",
      baseUrl = "https://api.openai.com/v1",
      model = "gpt-4o-mini",
      keyUrl = "https://platform.openai.com/api-keys",
      noteZh = "需要海外网络与 OpenAI 账号喵",
    ),
    Preset(
      id = "deepseek",
      labelZh = "DeepSeek",
      labelEn = "DeepSeek",
      baseUrl = "https://api.deepseek.com",
      model = "deepseek-chat",
      keyUrl = "https://platform.deepseek.com/api_keys",
      noteZh = "国内直连，价格便宜喵",
    ),
    Preset(
      id = "custom",
      labelZh = "自定义（OpenAI 兼容）",
      labelEn = "Custom (OpenAI compatible)",
      baseUrl = "",
      model = "",
      keyUrl = "",
      noteZh = "任何 OpenAI 兼容接口都行喵",
    ),
  )

  // ==================== 读写喵 ====================

  private fun prefs(context: Context): SharedPreferences =
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

  /** API 密钥喵 */
  fun apiKey(context: Context): String = prefs(context).getString(KEY_API_KEY, "") ?: ""

  fun setApiKey(context: Context, key: String) {
    prefs(context).edit { putString(KEY_API_KEY, key.trim()) }
  }

  /** 接口地址喵 */
  fun baseUrl(context: Context): String =
    prefs(context).getString(KEY_BASE_URL, DEFAULT_BASE_URL)?.takeIf { it.isNotBlank() }
      ?: DEFAULT_BASE_URL

  fun setBaseUrl(context: Context, url: String) {
    prefs(context).edit { putString(KEY_BASE_URL, url.trim()) }
  }

  /** 模型名喵 */
  fun model(context: Context): String =
    prefs(context).getString(KEY_MODEL, DEFAULT_MODEL)?.takeIf { it.isNotBlank() }
      ?: DEFAULT_MODEL

  fun setModel(context: Context, model: String) {
    prefs(context).edit { putString(KEY_MODEL, model.trim()) }
  }

  /**
   * 悬浮球开关喵。
   *
   * **默认开启** —— 悬浮球是 AI 的唯一入口，
   * 关掉它之后用户在界面上就找不到 Agent 了喵。
   */
  fun bubbleEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_BUBBLE, true)

  fun setBubbleEnabled(context: Context, on: Boolean) {
    prefs(context).edit { putBoolean(KEY_BUBBLE, on) }
  }

  /** Agent 总开关喵 */
  fun agentEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)
  fun setAgentEnabled(context: Context, on: Boolean) {
    prefs(context).edit { putBoolean(KEY_ENABLED, on) }
  }

  /** 危险操作是否要二次确认喵 */
  fun confirmDangerous(context: Context): Boolean =
    prefs(context).getBoolean(KEY_CONFIRM_DANGER, true)
  fun setConfirmDangerous(context: Context, on: Boolean) {
    prefs(context).edit { putBoolean(KEY_CONFIRM_DANGER, on) }
  }

  /** 是否已经走过引导喵 */
  fun onboarded(context: Context): Boolean = prefs(context).getBoolean(KEY_ONBOARDED, false)
  fun setOnboarded(context: Context) {
    prefs(context).edit { putBoolean(KEY_ONBOARDED, true) }
  }

  // ==================== 系统提示词（可自定义）心跳喵 ====================

  /** 默认系统提示词资源喵（完整原文存在 assets 里） */
  const val DEFAULT_PROMPT_ASSET = "ai_system_prompt_default.txt"

  /** 读取默认系统提示词喵：优先 assets，读不到则回退内置构建器 */
  fun defaultSystemPrompt(context: Context): String {
    val fromAsset = runCatching {
      context.assets.open(DEFAULT_PROMPT_ASSET).bufferedReader().use { it.readText() }
    }.getOrNull()
    if (!fromAsset.isNullOrBlank()) return fromAsset
    return AgentToolRegistry.systemPrompt()
  }

  /** 用户自定义的系统提示词喵（空串 = 用默认） */
  fun customSystemPrompt(context: Context): String =
    prefs(context).getString(KEY_SYSTEM_PROMPT, "") ?: ""

  /** 当前生效的系统提示词喵：自定义非空用自定义，否则用默认 */
  fun systemPrompt(context: Context): String {
    val c = customSystemPrompt(context)
    return if (c.isNotBlank()) c else defaultSystemPrompt(context)
  }

  /** 是否用了自定义提示词喵 */
  fun hasCustomSystemPrompt(context: Context): Boolean =
    customSystemPrompt(context).isNotBlank()

  /** 保存自定义系统提示词喵（空白视为恢复默认） */
  fun setSystemPrompt(context: Context, text: String) {
    val t = text.trim()
    if (t.isEmpty()) resetSystemPrompt(context)
    else prefs(context).edit { putString(KEY_SYSTEM_PROMPT, t) }
  }

  /** 恢复默认系统提示词喵 */
  fun resetSystemPrompt(context: Context) {
    prefs(context).edit { remove(KEY_SYSTEM_PROMPT) }
  }

  /** 配置是否完整（有密钥）喵 */
  fun isConfigured(context: Context): Boolean = apiKey(context).isNotBlank()

  /** 应用某个预设喵 */
  fun applyPreset(context: Context, preset: Preset) {
    prefs(context).edit {
      putString(KEY_BASE_URL, preset.baseUrl.ifBlank { DEFAULT_BASE_URL })
      putString(KEY_MODEL, preset.model.ifBlank { DEFAULT_MODEL })
    }
  }

  /** 根据当前 baseUrl 反查预设喵 */
  fun currentPreset(context: Context): Preset {
    val url = baseUrl(context)
    return PRESETS.firstOrNull { it.baseUrl.isNotBlank() && url.startsWith(it.baseUrl.trimEnd('/')) }
      ?: PRESETS.last()
  }
}
