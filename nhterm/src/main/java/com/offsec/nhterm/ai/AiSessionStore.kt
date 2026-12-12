package com.offsec.nhterm.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * AI Agent 的会话存储喵。
 *
 * 行为喵：
 *   - 多会话：每个会话有 id / 标题 / 完整对话历史 / 时间戳喵
 *   - **默认恢复上次聊的那个会话**（除非明确新建）喵
 *   - 会话可重命名、删除、切换喵
 *
 * 存储喵：SharedPreferences 里一个 JSON 数组，轻量够用喵。
 */
object AiSessionStore {

  private const val PREF = "nhterm_ai_sessions"
  private const val KEY_SESSIONS = "sessions"
  private const val KEY_CURRENT = "current_id"
  private const val MAX_SESSIONS = 50

  /** 默认占位标题喵 —— 和它相同表示还没起过名字喵 */
  const val DEFAULT_TITLE = "新会话"
  private const val KEY_VERSION = "prompt_version"

  /**
   * 提示词版本喵。
   * 每次大改 system prompt 就 +1 —— 旧会话会被自动清空，
   * 避免模型还在按老提示词瞎编喵。
   */
  const val PROMPT_VERSION = 2

  /** 检查并清理旧版本会话喵 */
  fun migrateIfNeeded(context: Context) {
    val p = prefs(context)
    val v = p.getInt(KEY_VERSION, 0)
    if (v >= PROMPT_VERSION) return
    // 清空所有旧会话喵
    p.edit {
      putString(KEY_SESSIONS, "[]")
      putString(KEY_CURRENT, "")
      putInt(KEY_VERSION, PROMPT_VERSION)
    }
  }

  private data class Meta(val id: String, val title: String, val updated: Long)

  private fun prefs(context: Context): SharedPreferences =
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

  /** 全部会话的元数据（按更新时间倒序）喵 */
  fun list(context: Context): List<Map<String, Any>> {
    val arr = runCatching { JSONArray(prefs(context).getString(KEY_SESSIONS, "[]") ?: "[]") }
      .getOrDefault(JSONArray())
    val out = ArrayList<Map<String, Any>>()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      out.add(
        mapOf(
          "id" to o.optString("id"),
          "title" to o.optString("title"),
          "updated" to o.optLong("updated"),
          "messages" to o.optInt("messages", 0),
        )
      )
    }
    return out.sortedByDescending { it["updated"] as Long }
  }

  /** 当前会话 id（默认就是上一次用的那个）喵 */
  fun currentId(context: Context): String =
    prefs(context).getString(KEY_CURRENT, "")?.takeIf { it.isNotBlank() }
      ?: list(context).firstOrNull()?.get("id")?.toString() ?: ""

  fun setCurrentId(context: Context, id: String) {
    prefs(context).edit { putString(KEY_CURRENT, id) }
  }

  /** 读取某个会话的对话历史喵 */
  fun load(context: Context, id: String): JSONArray {
    val arr = runCatching { JSONArray(prefs(context).getString(KEY_SESSIONS, "[]") ?: "[]") }
      .getOrDefault(JSONArray())
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") == id) {
        return runCatching { JSONArray(o.optString("history", "[]")) }.getOrDefault(JSONArray())
      }
    }
    return JSONArray()
  }

  /** 保存某个会话的对话历史（自动建/更新）喵 */
  fun save(context: Context, id: String, title: String, history: JSONArray) {
    val p = prefs(context)
    val arr = runCatching { JSONArray(p.getString(KEY_SESSIONS, "[]") ?: "[]") }
      .getOrDefault(JSONArray())

    // 找现有会话喵
    var found: JSONObject? = null
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") == id) { found = o; break }
    }
    if (found == null) {
      // 自动从第一条用户消息生成标题喵
      val autoTitle = if (title.isNotBlank()) title else autoTitle(history)
      found = JSONObject()
        .put("id", id)
        .put("title", autoTitle)
        .put("updated", System.currentTimeMillis())
        .put("history", history.toString())
      arr.put(found)
    } else {
      found.put("history", history.toString())
        .put("updated", System.currentTimeMillis())
      // 只有真的改了名才覆盖喵。
      // 否则标题已经由 AiTitleGenerator 起好了，这里再用默认占位
      // 「新会话」写回去就把它冲掉了喵。
      val existing = found.optString("title", "")
      val isPlaceholder = title.isBlank() || title == DEFAULT_TITLE
      if (!isPlaceholder || existing.isBlank() || existing == DEFAULT_TITLE) {
        if (title.isNotBlank()) found.put("title", title)
      }
    }

    // 超量裁剪喵
    while (arr.length() > MAX_SESSIONS) {
      // 删最旧的那条（按 updated）喵
      var oldestIdx = 0
      var oldest = Long.MAX_VALUE
      for (i in 0 until arr.length()) {
        val t = arr.optJSONObject(i)?.optLong("updated", 0) ?: 0
        if (t < oldest) { oldest = t; oldestIdx = i }
      }
      arr.remove(oldestIdx)
    }

    p.edit {
      putString(KEY_SESSIONS, arr.toString())
      putString(KEY_CURRENT, id)
    }
  }

  /** 新建会话喵 */
  fun create(context: Context): String {
    val id = "s_" + System.currentTimeMillis().toString(36)
    save(context, id, DEFAULT_TITLE, JSONArray())
    setCurrentId(context, id)
    return id
  }

  /** 重命名喵 */
  fun rename(context: Context, id: String, title: String) {
    val p = prefs(context)
    val arr = runCatching { JSONArray(p.getString(KEY_SESSIONS, "[]") ?: "[]") }
      .getOrDefault(JSONArray())
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") == id) {
        o.put("title", title).put("updated", System.currentTimeMillis())
        break
      }
    }
    p.edit { putString(KEY_SESSIONS, arr.toString()) }
  }

  /** 删除会话喵；如果删的是当前会话，自动切到最近的一个喵 */
  fun delete(context: Context, id: String) {
    val p = prefs(context)
    val arr = runCatching { JSONArray(p.getString(KEY_SESSIONS, "[]") ?: "[]") }
      .getOrDefault(JSONArray())
    val next = JSONArray()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") != id) next.put(o)
    }
    p.edit { putString(KEY_SESSIONS, next.toString()) }
    if (currentId(context) == id) {
      val newest = runCatching { next.optJSONObject(0)?.optString("id", "") }.getOrDefault("")
      setCurrentId(context, newest ?: "")
    }
  }

  /** 从历史里自动生成标题喵（第一条用户消息，截 20 字）喵 */
  private fun autoTitle(history: JSONArray): String {
    for (i in 0 until history.length()) {
      val m = history.optJSONObject(i) ?: continue
      if (m.optString("role") == "user") {
        val t = m.optString("content").trim().replace('\n', ' ')
        return if (t.length > 20) t.take(20) + "…" else t.ifBlank { DEFAULT_TITLE }
      }
    }
    return DEFAULT_TITLE
  }
}
