package com.offsec.nhterm.ssh

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * SSH 连接配置存储喵。
 *
 * 保存两类信息喵：
 *   1. **历史连接** —— 连过的配置都记下来，下次点一下就能连
 *   2. **最近一次** —— 上次用的配置，打开页面自动填好
 *
 * 密码和私钥也一起存（本机私有目录，只有 App 自己能读）喵。
 */
object SshConnectionStore {

  private const val PREF = "nhterm_ssh_connections"
  private const val KEY_LIST = "connections"
  private const val KEY_LAST = "last"
  private const val MAX = 20

  private fun prefs(context: Context): SharedPreferences =
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

  /** 存一条连接（新增或更新）喵 */
  fun save(context: Context, target: SshTarget) {
    val p = prefs(context)
    val arr = runCatching { JSONArray(p.getString(KEY_LIST, "[]") ?: "[]") }
      .getOrDefault(JSONArray())

    // 同一 host:port:user 视为同一条，更新它喵
    val key = "${target.host}:${target.port}:${target.user}"
    var found: JSONObject? = null
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      val k = "${o.optString("host")}:${o.optInt("port")}:${o.optString("user")}"
      if (k == key) { found = o; break }
    }
    if (found == null) {
      found = JSONObject(); arr.put(found)
    }
    found.put("host", target.host)
      .put("port", target.port)
      .put("user", target.user)
      .put("pass", SshSecretSealer.encode(target.password))
      .put("key", SshSecretSealer.encode(target.privateKey))
      .put("keyPath", target.keyPath)
      .put("name", target.name)
      .put("updated", System.currentTimeMillis())

    // 超量裁剪喵
    while (arr.length() > MAX) arr.remove(0)
    p.edit { putString(KEY_LIST, arr.toString()) }
    setLast(context, target)
  }

  /** 设为最近一次喵 */
  fun setLast(context: Context, target: SshTarget) {
    prefs(context).edit {
      putString("last_host", target.host)
      putInt("last_port", target.port)
      putString("last_user", target.user)
      putString("last_pass", SshSecretSealer.encode(target.password))
      putString("last_key", SshSecretSealer.encode(target.privateKey))
      putString("last_key_path", target.keyPath)
      putString("last_name", target.name)
    }
  }

  /** 最近一次喵 */
  fun last(context: Context): SshTarget? {
    val p = prefs(context)
    val host = p.getString("last_host", "") ?: ""
    if (host.isBlank()) return null
    return SshTarget(
      host = host,
      port = p.getInt("last_port", 22),
      user = p.getString("last_user", "") ?: "",
      password = SshSecretSealer.decode(p.getString("last_pass", "") ?: ""),
      privateKey = SshSecretSealer.decode(p.getString("last_key", "") ?: ""),
      keyPath = p.getString("last_key_path", "") ?: "",
      name = p.getString("last_name", "") ?: "",
    )
  }

  /** 历史连接列表（按更新时间倒序）喵 */
  fun list(context: Context): List<SshTarget> {
    val arr = runCatching {
      JSONArray(prefs(context).getString(KEY_LIST, "[]") ?: "[]")
    }.getOrDefault(JSONArray())
    val out = ArrayList<Pair<SshTarget, Long>>()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      out.add(
        SshTarget(
          host = o.optString("host"),
          port = o.optInt("port", 22),
          user = o.optString("user"),
          password = SshSecretSealer.decode(o.optString("pass")),
          privateKey = SshSecretSealer.decode(o.optString("key")),
          keyPath = o.optString("keyPath"),
          name = o.optString("name"),
        ) to o.optLong("updated", 0)
      )
    }
    return out.sortedByDescending { it.second }.map { it.first }
  }

  /** 删除一条喵 */
  fun delete(context: Context, target: SshTarget) {
    val p = prefs(context)
    val arr = runCatching { JSONArray(p.getString(KEY_LIST, "[]") ?: "[]") }
      .getOrDefault(JSONArray())
    val next = JSONArray()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      val k = "${o.optString("host")}:${o.optInt("port")}:${o.optString("user")}"
      if (k != "${target.host}:${target.port}:${target.user}") next.put(o)
    }
    p.edit { putString(KEY_LIST, next.toString()) }
  }
}
