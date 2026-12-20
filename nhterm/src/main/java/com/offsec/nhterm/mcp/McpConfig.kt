package com.offsec.nhterm.mcp

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.UUID

/**
 * MCP 服务配置喵。
 *
 * 让外部应用通过标准 MCP（Model Context Protocol）远程调用本 App 的全部能力喵。
 * 73 个内置工具 + 插件工具都会作为 MCP tools 暴露出去喵。
 */
object McpConfig {
  private const val PREF = "nhterm_mcp"
  private const val KEY_ENABLED = "enabled"
  private const val KEY_PORT = "port"
  private const val KEY_TOKEN = "token"
  private const val KEY_ALLOW_REMOTE = "allow_remote"

  const val DEFAULT_PORT = 8765

  private var prefs: SharedPreferences? = null

  fun init(context: Context) {
    if (prefs == null) prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
  }

  fun enabled(context: Context): Boolean { init(context); return prefs?.getBoolean(KEY_ENABLED, false) ?: false }
  fun setEnabled(context: Context, on: Boolean) { init(context); prefs?.edit { putBoolean(KEY_ENABLED, on) } }

  fun port(context: Context): Int { init(context); return prefs?.getInt(KEY_PORT, DEFAULT_PORT) ?: DEFAULT_PORT }
  fun setPort(context: Context, p: Int) { init(context); prefs?.edit { putInt(KEY_PORT, p.coerceIn(1024, 65535)) } }

  /** Bearer Token —— 首次生成，外部调用必须带 Authorization: Bearer <token> 喵 */
  fun token(context: Context): String {
    init(context)
    var t = prefs?.getString(KEY_TOKEN, "") ?: ""
    if (t.isBlank()) {
      t = "nhterm-" + UUID.randomUUID().toString().replace("-", "")
      prefs?.edit { putString(KEY_TOKEN, t) }
    }
    return t
  }
  fun regenerateToken(context: Context): String {
    init(context)
    val t = "nhterm-" + UUID.randomUUID().toString().replace("-", "")
    prefs?.edit { putString(KEY_TOKEN, t) }
    return t
  }

  /** 是否监听 0.0.0.0（允许局域网其它设备连），默认只监听本机喵 */
  fun allowRemote(context: Context): Boolean { init(context); return prefs?.getBoolean(KEY_ALLOW_REMOTE, false) ?: false }
  fun setAllowRemote(context: Context, on: Boolean) { init(context); prefs?.edit { putBoolean(KEY_ALLOW_REMOTE, on) } }

  /** 服务地址（给 UI 显示）喵 */
  fun endpoint(context: Context): String =
    "http://${if (allowRemote(context)) "0.0.0.0" else "127.0.0.1"}:${port(context)}/mcp"
}
