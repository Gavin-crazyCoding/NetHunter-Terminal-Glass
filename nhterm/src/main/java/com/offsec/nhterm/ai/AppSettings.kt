package com.offsec.nhterm.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.offsec.nhterm.component.config.DefaultValues
import com.offsec.nhterm.component.config.NeoPreference
import com.offsec.nhterm.tools.BackgroundManager
import com.offsec.nhterm.tools.ChrootManager
import com.offsec.nhterm.tools.LocaleHelper
import com.offsec.nhterm.tools.PanelAppearance
import com.offsec.nhterm.tools.ThemeManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * 全应用设置读写喵。
 *
 * 为什么需要喵：
 *   AI Agent 要能「控制所有设置」，就得有一个统一的
 *   「读全部设置 / 写任意设置」的入口 —— 而不是只覆盖外观那几项喵。
 *
 * 来源喵：
 *   - 终端偏好：PreferenceManager.getDefaultSharedPreferences（key_* 常量）
 *   - 外观：PanelAppearance / BackgroundManager / ThemeManager
 *   - 容器：ChrootManager
 *   - AI：AiConfig
 *   - 侧栏工具：ToolRepository
 *
 * 安全喵：AI 密钥不通过这里读回明文（只返回是否已设置），
 *  避免模型把密钥打印到聊天记录里喵。
 */
object AppSettings {

  /** 默认补充：NeoPreference 的偏好键喵 */
  private const val KEY_BELL = "neoterm_general_bell"
  private const val KEY_VIBRATE = "neoterm_general_vibrate"
  private const val KEY_SHELL = "neoterm_general_shell"
  private const val KEY_INITIAL_COMMAND = "neoterm_general_initial_command"
  private const val KEY_AUTO_COMPLETION = "neoterm_general_auto_completion"
  private const val KEY_VOLUME_AS_CTRL = "neoterm_general_volume_as_control"
  private const val KEY_EXECVE_WRAPPER = "neoterm_general_use_execve_wrapper"
  private const val KEY_WORD_BASED_IME = "neoterm_general_enable_word_based_ime"
  private const val KEY_BACKSPACE_ESC = "neoterm_general_backspace_map_to_esc"
  private const val KEY_FULLSCREEN = "neoterm_ui_fullscreen"
  private const val KEY_HIDE_TOOLBAR = "neoterm_ui_hide_toolbar"
  private const val KEY_NEXT_TAB_ANIM = "neoterm_ui_next_tab_anim"
  private const val KEY_EKS_WEIGHT = "neoterm_ui_eks_weight_explicit"
  private const val KEY_EKS_ENABLED = "neoterm_ui_eks_enabled"
  private const val KEY_FONT = "neoterm_ui_font"
  private const val KEY_COLOR_SCHEME = "neoterm_ui_color_scheme"
  private const val KEY_FONT_SIZE = "neoterm_general_font_size"

  private fun sp(c: Context): SharedPreferences =
    android.preference.PreferenceManager.getDefaultSharedPreferences(c)

  private fun tools(c: Context): SharedPreferences =
    c.getSharedPreferences("nhterm_tools", Context.MODE_PRIVATE)

  /**
   * 静态可写设置表喵：键 → 类型 + 中文说明 + 可选值。
   * type: bool / int / string / enum
   */
  data class Spec(
    val key: String,
    val type: String,
    val label: String,
    val group: String,
    val choices: List<String> = emptyList(),
    val min: Int = Int.MIN_VALUE,
    val max: Int = Int.MAX_VALUE,
  )

  val SPECS: List<Spec> = listOf(
    // 终端
    Spec(KEY_BELL, "bool", "响铃提示", "终端"),
    Spec(KEY_VIBRATE, "bool", "响铃震动", "终端"),
    Spec(KEY_SHELL, "string", "登录 Shell（如 bash）", "终端"),
    Spec(KEY_INITIAL_COMMAND, "string", "初始命令", "终端"),
    Spec(KEY_AUTO_COMPLETION, "bool", "自动补全", "终端"),
    Spec(KEY_VOLUME_AS_CTRL, "bool", "音量键当 Ctrl", "终端"),
    Spec(KEY_EXECVE_WRAPPER, "bool", "execve 包装", "终端"),
    Spec(KEY_WORD_BASED_IME, "bool", "输入法按词", "终端"),
    Spec(KEY_BACKSPACE_ESC, "bool", "退格映射为 Esc", "终端"),
    Spec(KEY_FONT_SIZE, "int", "终端字号 sp", "终端", min = 8, max = 32),
    Spec(KEY_FONT, "string", "终端字体", "终端"),
    Spec(KEY_COLOR_SCHEME, "string", "终端配色方案", "终端"),
    // 界面
    Spec(KEY_FULLSCREEN, "bool", "全屏", "界面"),
    Spec(KEY_HIDE_TOOLBAR, "bool", "隐藏工具栏", "界面"),
    Spec(KEY_NEXT_TAB_ANIM, "bool", "下一标签动画", "界面"),
    Spec(KEY_EKS_ENABLED, "bool", "显示扩展按键", "界面"),
    Spec(KEY_EKS_WEIGHT, "bool", "扩展键等宽", "界面"),
    // 外观（PanelAppearance）
    Spec("panel_alpha", "int", "侧栏不透明度 %", "外观", min = 15, max = 100),
    Spec("panel_icon_dp", "int", "侧栏图标大小 dp", "外观", min = 18, max = 48),
    Spec("panel_item_height", "int", "侧栏条目高度 dp", "外观", min = 56, max = 112),
    Spec("panel_text_size", "int", "侧栏字号 sp", "外观", min = 11, max = 20),
    Spec("page_bg_alpha", "int", "页面背景透明度 %", "外观", min = 0, max = 100),
    Spec("page_bg_blur", "int", "页面背景模糊 0-50", "外观", min = 0, max = 50),
    Spec("panel_show_fab", "bool", "显示悬浮工具箱按钮", "外观"),
    Spec("ui_theme", "enum", "界面风格", "外观", choices = listOf("glass", "classic")),
    // 终端背景
    Spec("bg_type", "enum", "终端背景类型", "背景", choices = listOf("none", "color", "image", "video")),
    Spec("bg_dim", "int", "背景压暗 %", "背景", min = 0, max = 100),
    Spec("term_alpha", "int", "终端黑底不透明度 %", "背景", min = 0, max = 100),
    Spec("bg_color", "int", "纯色背景 (ARGB 整数)", "背景"),
    Spec("bg_uri", "string", "背景图片/视频 URI", "背景"),
    // 容器
    Spec("chroot_mount_mode", "enum", "chroot 挂载策略", "容器",
      choices = listOf(ChrootManager.MODE_AUTO, ChrootManager.MODE_ASK, ChrootManager.MODE_NEVER)),
    // AI
    Spec("agent_enabled", "bool", "AI Agent 开关", "AI"),
    Spec("bubble_enabled", "bool", "AI 悬浮球", "AI"),
    Spec("confirm_dangerous", "bool", "危险操作二次确认", "AI"),
    Spec("base_url", "string", "AI 接口地址", "AI"),
    Spec("model", "string", "AI 模型", "AI"),
    // 侧栏语言
    Spec("panel_lang", "enum", "工具箱语言", "外观", choices = listOf("zh", "en")),
  )

  private fun readRaw(c: Context, key: String): Any? {
    val s = if (key in AI_KEYS) c.getSharedPreferences("nhterm_ai", Context.MODE_PRIVATE)
    else if (key in TOOL_KEYS) tools(c) else sp(c)
    return if (s.contains(key)) s.all[key] else null
  }

  private val AI_KEYS = setOf("agent_enabled", "bubble_enabled", "confirm_dangerous", "base_url", "model")
  private val TOOL_KEYS = setOf("panel_alpha", "panel_icon_dp", "panel_item_height", "panel_text_size",
    "page_bg_alpha", "page_bg_blur", "panel_show_fab", "ui_theme", "bg_type", "bg_dim",
    "term_alpha", "bg_color", "bg_uri", "chroot_mount_mode", "panel_lang")

  /** 读单个设置的当前值（已经按类型转换）喵 */
  fun get(c: Context, key: String): String {
    // 确保各模块的 SharedPreferences 已初始化喵
    PanelAppearance.init(c); BackgroundManager.init(c); ThemeManager.init(c); ChrootManager.init(c)
    when (key) {
      "panel_alpha" -> return PanelAppearance.alpha().toString()
      "panel_icon_dp" -> return PanelAppearance.iconDp().toString()
      "panel_item_height" -> return PanelAppearance.itemHeightDp().toString()
      "panel_text_size" -> return PanelAppearance.textSizeSp().toString()
      "page_bg_alpha" -> return PanelAppearance.pageAlpha().toString()
      "page_bg_blur" -> return PanelAppearance.pageBlur().toString()
      "panel_show_fab" -> return PanelAppearance.showFab().toString()
      "ui_theme" -> return ThemeManager.mode()
      "bg_type" -> return BackgroundManager.type()
      "bg_dim" -> return BackgroundManager.dim().toString()
      "term_alpha" -> return BackgroundManager.termAlpha().toString()
      "bg_color" -> return BackgroundManager.color().toString()
      "bg_uri" -> return BackgroundManager.uri() ?: ""
      "chroot_mount_mode" -> return ChrootManager.mode()
      "agent_enabled" -> return AiConfig.agentEnabled(c).toString()
      "bubble_enabled" -> return AiConfig.bubbleEnabled(c).toString()
      "confirm_dangerous" -> return AiConfig.confirmDangerous(c).toString()
      "base_url" -> return AiConfig.baseUrl(c)
      "model" -> return AiConfig.model(c)
    }
    val v = readRaw(c, key) ?: return ""
    return v.toString()
  }

  /** 读取全部设置喵（不返回 API 密钥明文） */
  fun getAll(c: Context): JSONObject {
    val out = JSONObject()
    for (s in SPECS) out.put(s.key, get(c, s.key))
    out.put("api_key_set", AiConfig.apiKey(c).isNotBlank())
    out.put("app_language", LocaleHelper.current())
    out.put("glass", ThemeManager.isGlass())
    out.put("chroot_mounted", ChrootManager.isMounted())
    out.put("root", ChrootManager.hasRoot())
    return out
  }

  /** 可写设置的描述表（给模型看）喵 */
  fun specJson(): JSONArray {
    val arr = JSONArray()
    for (s in SPECS) {
      val o = JSONObject().put("key", s.key).put("type", s.type)
        .put("label", s.label).put("group", s.group).put("value", "")
      if (s.choices.isNotEmpty()) o.put("choices", JSONArray(s.choices))
      if (s.type == "int") o.put("min", s.min).put("max", s.max)
      arr.put(o)
    }
    return arr
  }

  /**
   * 写一个设置喵。返回是否成功。
   * 校验类型与范围，转换后写进对应的存储喵。
   */
  fun set(c: Context, key: String, value: String): String {
    PanelAppearance.init(c); BackgroundManager.init(c); ThemeManager.init(c); ChrootManager.init(c)
    val spec = SPECS.firstOrNull { it.key == key }
    if (spec != null) {
      when (spec.type) {
        "bool" -> {
          val b = value == "true" || value == "1" || value == "on"
          when (key) {
            "agent_enabled" -> AiConfig.setAgentEnabled(c, b)
            "bubble_enabled" -> AiConfig.setBubbleEnabled(c, b)
            "confirm_dangerous" -> AiConfig.setConfirmDangerous(c, b)
            "panel_show_fab" -> PanelAppearance.setShowFab(b)
            else -> sp(c).edit { putBoolean(key, b) }
          }
          return "ok"
        }
        "int" -> {
          val n = value.trim().toIntOrNull() ?: return "值必须是整数"
          if (n < spec.min || n > spec.max) return "值超出范围 ${spec.min}..${spec.max}"
          when (key) {
            "panel_alpha" -> PanelAppearance.setAlpha(n)
            "panel_icon_dp" -> PanelAppearance.setIconDp(n)
            "panel_item_height" -> PanelAppearance.setItemHeightDp(n)
            "panel_text_size" -> PanelAppearance.setTextSizeSp(n)
            "page_bg_alpha" -> PanelAppearance.setPageAlpha(n)
            "page_bg_blur" -> PanelAppearance.setPageBlur(n)
            "bg_dim" -> BackgroundManager.setDim(n)
            "term_alpha" -> BackgroundManager.setTermAlpha(n)
            "bg_color" -> BackgroundManager.setColor(n)
            else -> sp(c).edit { putInt(key, n) }
          }
          return "ok"
        }
        "enum" -> {
          if (spec.choices.isNotEmpty() && value !in spec.choices) {
            return "可选值: ${spec.choices.joinToString("/")}"
          }
          when (key) {
            "ui_theme" -> ThemeManager.set(value)
            "bg_type" -> BackgroundManager.setType(value)
            "chroot_mount_mode" -> ChrootManager.setMode(value)
            else -> tools(c).edit { putString(key, value) }
          }
          return "ok"
        }
        else -> {
          when (key) {
            "bg_uri" -> BackgroundManager.setUri(value)
            "base_url" -> AiConfig.setBaseUrl(c, value)
            "model" -> AiConfig.setModel(c, value)
            else -> sp(c).edit { putString(key, value) }
          }
          return "ok"
        }
      }
    }
    return "未知设置键: $key（可用 settings_schema 查看）"
  }

  // ==================== 专用设置操作喵 ====================

  fun resetAppearance(c: Context) { PanelAppearance.reset() }

  /** 恢复全部默认（终端偏好 + 外观 + 背景）喵 */
  fun resetAll(c: Context) {
    sp(c).edit {
      remove(KEY_INITIAL_COMMAND); remove(KEY_AUTO_COMPLETION)
      remove(KEY_WORD_BASED_IME); remove(KEY_FULLSCREEN)
    }
    PanelAppearance.reset()
    BackgroundManager.reset()
  }

  /** 颜色方案当前名喵 */
  fun currentColorScheme(c: Context): String =
    sp(c).getString(KEY_COLOR_SCHEME, "") ?: ""

  fun setColorScheme(c: Context, name: String) { sp(c).edit { putString(KEY_COLOR_SCHEME, name) } }

  fun font(c: Context): String = sp(c).getString(KEY_FONT, "") ?: ""
  fun setFont(c: Context, name: String) { sp(c).edit { putString(KEY_FONT, name) } }
}
