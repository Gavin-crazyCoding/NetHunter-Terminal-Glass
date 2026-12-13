package com.offsec.nhterm.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * AI Agent 的会话存储喵。
 *
 * 性能设计喵（这次重写的重点）：
 *   旧实现把**所有会话的完整历史**塞进一个 SharedPreferences 字符串里。
 *   于是每次切换会话都要把整个大 JSON 解析一遍 —— 会话越多越卡，
 *   几万字符的历史解析一次要几十毫秒到上百毫秒，全在主线程上喵。
 *
 *   新结构喵：
 *     - SharedPreferences 只存**索引**：id / title / updated / messages 计数
 *       （体积很小，解析几乎无成本，会话列表秒开）
 *     - 每个会话的完整历史单独存成 filesDir/sessions/<id>.json
 *       （切换时只读自己那一个文件，与其他会话无关）
 *     - 内存里保留最近用过的历史缓存，来回切换同一会话零 IO
 *
 * 兼容喵：老版本的 `sessions` 字段会在首次访问时自动迁移到新结构喵。
 */
object AiSessionStore {

  private const val PREF = "nhterm_ai_sessions"
  private const val KEY_INDEX = "index"
  private const val KEY_CURRENT = "current_id"
  private const val KEY_VERSION = "prompt_version"
  private const val LEGACY_SESSIONS = "sessions"
  private const val MAX_SESSIONS = 50
  private const val SESSIONS_DIR = "sessions"

  /** 默认占位标题喵 —— 和它相同表示还没起过名字喵 */
  const val DEFAULT_TITLE = "新对话"

  /**
   * 提示词版本喵。
   * 每次大改 system prompt 就 +1 —— 旧会话会被自动清空，
   * 避免模型还在按老提示词瞎编喵。
   */
  const val PROMPT_VERSION = 2

  /** 历史内存缓存（id -> 历史），最多留几个喵 */
  private val cache = object : LinkedHashMap<String, JSONArray>(4, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JSONArray>?): Boolean =
      size > 6
  }

  private fun prefs(context: Context): SharedPreferences =
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

  private fun dir(context: Context): File =
    File(context.filesDir, SESSIONS_DIR).apply { mkdirs() }

  private fun historyFile(context: Context, id: String): File =
    File(dir(context), "$id.json")

  // ==================== 迁移与初始化喵 ====================

  /** 检查并清理旧版本会话 / 迁移旧存储结构喵 */
  fun migrateIfNeeded(context: Context) {
    val p = prefs(context)
    val v = p.getInt(KEY_VERSION, 0)

    // 提示词大改过 —— 清空，避免模型按老提示词瞎编喵
    if (v < PROMPT_VERSION) {
      runCatching { dir(context).listFiles()?.forEach { it.delete() } }
      synchronized(cache) { cache.clear() }
      p.edit {
        putString(KEY_INDEX, "[]")
        putString(KEY_CURRENT, "")
        putString(LEGACY_SESSIONS, "")
        putInt(KEY_VERSION, PROMPT_VERSION)
      }
      return
    }

    migrateLegacy(context)
  }

  /**
   * 把旧版的单一 `sessions` 大 JSON 拆成「索引 + 每会话一个文件」喵。
   * 迁移完就把老字段清掉，之后启动不再走这条路径喵。
   */
  private fun migrateLegacy(context: Context) {
    val p = prefs(context)
    val legacy = p.getString(LEGACY_SESSIONS, "") ?: ""
    if (legacy.isBlank() || legacy == "[]") {
      if (legacy.isNotBlank()) p.edit { putString(LEGACY_SESSIONS, "") }
      return
    }

    runCatching {
      val arr = JSONArray(legacy)
      val index = JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id").ifBlank { "s_" + i }
        val histStr = o.optString("history", "[]")
        val hist = runCatching { JSONArray(histStr) }.getOrDefault(JSONArray())

        // 历史落盘喵
        runCatching { historyFile(context, id).writeText(hist.toString()) }

        index.put(
          JSONObject()
            .put("id", id)
            .put("title", o.optString("title", DEFAULT_TITLE))
            .put("updated", o.optLong("updated", System.currentTimeMillis()))
            .put("messages", hist.length())
        )
      }
      p.edit {
        putString(KEY_INDEX, index.toString())
        putString(LEGACY_SESSIONS, "")
      }
    }
  }

  // ==================== 索引读取（轻量）喵 ====================

  private fun index(context: Context): JSONArray =
    runCatching { JSONArray(prefs(context).getString(KEY_INDEX, "[]") ?: "[]") }
      .getOrDefault(JSONArray())

  private fun writeIndex(context: Context, arr: JSONArray) {
    prefs(context).edit { putString(KEY_INDEX, arr.toString()) }
  }

  private fun findEntry(context: Context, id: String): JSONObject? {
    val arr = index(context)
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") == id) return o
    }
    return null
  }

  /** 全部会话的元数据（按更新时间倒序）喵 */
  fun list(context: Context): List<Map<String, Any>> {
    val arr = index(context)
    val out = ArrayList<Map<String, Any>>(arr.length())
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

  // ==================== 历史读取（只读自己那一个文件）喵 ====================

  /** 读取某个会话的对话历史喵 */
  fun load(context: Context, id: String): JSONArray {
    synchronized(cache) { cache[id] }?.let { return it }

    val hist = runCatching {
      val f = historyFile(context, id)
      if (!f.exists()) JSONArray() else JSONArray(f.readText())
    }.getOrDefault(JSONArray())

    synchronized(cache) { cache[id] = hist }
    return hist
  }

  /** 保存某个会话的对话历史（自动建/更新）喵 */
  fun save(context: Context, id: String, title: String, history: JSONArray) {
    synchronized(cache) { cache[id] = history }

    // 历史写文件（不在主线程做大字符串拼接以外的重活喵）
    runCatching { historyFile(context, id).writeText(history.toString()) }

    val arr = index(context)
    var found: JSONObject? = null
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") == id) { found = o; break }
    }

    if (found == null) {
      val autoTitle = if (title.isNotBlank()) title else autoTitle(history)
      arr.put(
        JSONObject()
          .put("id", id)
          .put("title", autoTitle)
          .put("updated", System.currentTimeMillis())
          .put("messages", history.length())
      )
    } else {
      found.put("updated", System.currentTimeMillis())
        .put("messages", history.length())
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
      var oldestIdx = 0
      var oldest = Long.MAX_VALUE
      for (i in 0 until arr.length()) {
        val t = arr.optJSONObject(i)?.optLong("updated", 0) ?: 0
        if (t < oldest) { oldest = t; oldestIdx = i }
      }
      val removed = arr.optJSONObject(oldestIdx)?.optString("id", "") ?: ""
      arr.remove(oldestIdx)
      if (removed.isNotBlank()) {
        runCatching { historyFile(context, removed).delete() }
        synchronized(cache) { cache.remove(removed) }
      }
    }

    writeIndex(context, arr)
    prefs(context).edit { putString(KEY_CURRENT, id) }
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
    val arr = index(context)
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") == id) {
        o.put("title", title).put("updated", System.currentTimeMillis())
        break
      }
    }
    writeIndex(context, arr)
  }

  /** 删除会话喵；如果删的是当前会话，自动切到最近的一个喵 */
  fun delete(context: Context, id: String) {
    val arr = index(context)
    val next = JSONArray()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") != id) next.put(o)
    }
    writeIndex(context, next)

    runCatching { historyFile(context, id).delete() }
    synchronized(cache) { cache.remove(id) }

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
