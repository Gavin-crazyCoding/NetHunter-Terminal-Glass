package com.offsec.nhterm.tools

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 工具库：从 assets/tools.json 读取 NHLauncher 的 272 条种子数据。
 *
 * 选择 JSON 而不是原样搬 DBHandler：nhterm 的 minSdk 是 21，APK 里多一份 8 万行的
 * SQLiteOpenHelper 只会拖慢冷启动；而 NHLauncher 的 DBHandler 除了 onCreate 播种之外，
 * 剩下的能力（查询/搜索/收藏）用内存 List + SharedPreferences 就够，且天然支持
 * "分类编辑 / 收藏" 在 Phase 3 增量落地。
 *
 * 原始 DBHandler.kt 保留在仓库 docs/nhlauncher/ 下作为数据来源凭证，
 * tools.json 由 parse_tools.py 从它生成，二者可随时对账。
 */
object ToolRepository {
  private const val ASSET_NAME = "tools.json"
  private const val PREF_NAME = "nhterm_tools"
  private const val KEY_FAVOURITES = "favourites"
  private const val KEY_RECENT = "recent"

  private val loaded = AtomicBoolean(false)
  private val lock = Any()

  private var entries: List<ToolEntry> = emptyList()
  private var prefs: SharedPreferences? = null

  /** 分类 -> 工具，按 NHLauncher 的插入顺序 */
  private var byCategory: Map<Int, List<ToolEntry>> = emptyMap()

  fun init(context: Context) {
    if (loaded.get()) return
    synchronized(lock) {
      if (loaded.get()) return
      prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
      entries = parse(context)
      byCategory = entries.groupBy { it.categoryId }
      loaded.set(true)
    }
  }

  private fun parse(context: Context): List<ToolEntry> {
    val raw = runCatching {
      context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
    }.getOrNull() ?: return emptyList()

    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
    val out = ArrayList<ToolEntry>(array.length())
    for (i in 0 until array.length()) {
      val o = array.optJSONObject(i) ?: continue
      val name = o.optString("name")
      val cmd = o.optString("cmd")
      if (name.isEmpty() || cmd.isEmpty()) continue
      out.add(
        ToolEntry(
          system = o.optInt("system", 1),
          category = o.optString("category", "0"),
          name = name,
          description = o.optString("descEn"),
          command = cmd,
          icon = o.optString("icon"),
          usage = o.optInt("usage", 0),
        )
      )
    }
    return out
  }

  fun all(): List<ToolEntry> = entries

  fun toolsIn(categoryId: Int): List<ToolEntry> =
    if (categoryId == ToolCategories.FAVOURITE_ID) {
      val fav = favourites()
      entries.filter { it.name in fav }
    } else {
      byCategory[categoryId].orEmpty()
    }

  /** 每个分类的条数，用于 chip 上的角标 */
  fun counts(): Map<Int, Int> = byCategory.mapValues { it.value.size }

  fun find(name: String): ToolEntry? = entries.firstOrNull { it.name == name }

  // ---------------- 搜索 ----------------

  /**
   * 复刻 NHLauncher 的搜索语义：
   *   selection = NAME LIKE %q% OR DESCRIPTION LIKE %q%
   *   orderBy   = 前缀命中优先，其次包含命中，最后按名字
   * 只是把 SQL 换成了一次内存扫描，272 条量级下更快也更稳。
   */
  fun search(query: String, limit: Int = 80): List<ToolEntry> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    val lower = q.lowercase()

    data class Hit(val entry: ToolEntry, val rank: Int, val idx: Int)

    val hits = ArrayList<Hit>(32)
    entries.forEachIndexed { index, e ->
      val name = e.name.lowercase()
      val desc = e.description.lowercase()
      val rank = when {
        name.startsWith(lower) -> 0
        name.contains(lower) -> 1
        desc.startsWith(lower) -> 2
        desc.contains(lower) -> 3
        e.command.lowercase().contains(lower) -> 4
        else -> -1
      }
      if (rank >= 0) hits.add(Hit(e, rank, index))
    }
    return hits.sortedWith(compareBy({ it.rank }, { it.idx }))
      .take(limit)
      .map { it.entry }
  }

  // ---------------- 收藏 / 最近使用 ----------------

  fun favourites(): Set<String> =
    prefs?.getStringSet(KEY_FAVOURITES, emptySet())?.toSet() ?: emptySet()

  fun isFavourite(name: String): Boolean = name in favourites()

  fun toggleFavourite(name: String): Boolean {
    val current = favourites().toMutableSet()
    val nowFav = if (name in current) {
      current.remove(name)
      false
    } else {
      current.add(name)
      true
    }
    prefs?.edit { putStringSet(KEY_FAVOURITES, current) }
    return nowFav
  }

  /** 最近使用（Phase 3 的"最近"入口用，Phase 1 只负责写入） */
  fun recent(): List<String> =
    prefs?.getString(KEY_RECENT, "")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

  fun markUsed(name: String) {
    val list = recent().toMutableList()
    list.remove(name)
    list.add(0, name)
    while (list.size > 20) list.removeAt(list.size - 1)
    prefs?.edit { putString(KEY_RECENT, list.joinToString("\n")) }
  }
}
