package com.offsec.nhterm.dolphy.nfc

import android.content.Context
import org.json.JSONObject

/**
 * NFC/RFID 参考卡库喵（移植自 Dolphy 的 `nfc/CardCatalog.kt`）。
 *
 * 数据来自 `assets/nfc/cards.json`（90 张卡，33KB）喵。
 * 这是一份**参考文档**：告诉你扫到的卡到底是什么、能不能克隆、为什么喵。
 *
 * 为什么不用 kotlinx.serialization：
 *   引入它要给 nhterm 加编译插件和运行时依赖，
 *   而这份 JSON 结构简单，`org.json` 完全够用，
 *   少一个依赖就少一份构建风险喵。
 */
data class NfcCard(
  val id: String,
  val name: String,
  val category: String,
  val standard: String = "",
  val freq: String = "",
  val memory: String = "",
  val security: String = "",
  val atqa: String = "",
  val sak: String = "",
  val aid: String = "",
  val notes: String = "",
) {
  /** 技术参数列表（只保留有值的）喵 */
  val technical: List<Pair<String, String>>
    get() = listOf(
      "标准" to standard,
      "频率" to freq,
      "容量" to memory,
      "安全" to security,
      "ATQA" to atqa,
      "SAK" to sak,
      "AID" to aid,
    ).filter { it.second.isNotBlank() }
}

object CardCatalog {

  private const val ASSET = "nfc/cards.json"

  @Volatile
  private var cache: List<NfcCard>? = null

  /** 读取全部卡片（带缓存）喵 */
  fun all(context: Context): List<NfcCard> {
    cache?.let { return it }
    val loaded = runCatching {
      context.assets.open(ASSET).bufferedReader().use { reader ->
        val text = reader.readText()
        val root = JSONObject(text)
        val arr = root.optJSONArray("cards") ?: return@use emptyList()
        (0 until arr.length()).map { i ->
          val o = arr.getJSONObject(i)
          NfcCard(
            id = o.optString("id"),
            name = o.optString("name"),
            category = o.optString("category"),
            standard = o.optString("standard"),
            freq = o.optString("freq"),
            memory = o.optString("memory"),
            security = o.optString("security"),
            atqa = o.optString("atqa"),
            sak = o.optString("sak"),
            aid = o.optString("aid"),
            notes = o.optString("notes"),
          )
        }
      }
    }.getOrDefault(emptyList())
    cache = loaded
    return loaded
  }

  /** 全部分类喵 */
  fun categories(context: Context): List<String> =
    all(context).map { it.category }.distinct().sorted()

  /**
   * 搜索：名称、分类、标准、安全、备注、以及技术标识喵。
   * 所以搜 "0x08"、"A0000000031010"、"交通" 都能命中喵。
   */
  fun search(
    context: Context,
    query: String,
    category: String? = null,
  ): List<NfcCard> {
    val q = query.trim().lowercase()
    return all(context).filter { card ->
      val inCategory = category == null || card.category == category
      inCategory && (q.isEmpty() || listOf(
        card.name, card.category, card.standard, card.security,
        card.notes, card.atqa, card.sak, card.aid, card.memory,
      ).any { it.lowercase().contains(q) })
    }
  }

  /** 按 ATQA/SAK 反查卡型喵（扫到标签时自动识别用）喵 */
  fun identify(context: Context, atqa: String, sak: String): List<NfcCard> {
    if (atqa.isBlank() && sak.isBlank()) return emptyList()
    return all(context).filter { card ->
      (atqa.isNotBlank() && card.atqa.equals(atqa, ignoreCase = true)) ||
        (sak.isNotBlank() && card.sak.equals(sak, ignoreCase = true))
    }
  }
}
