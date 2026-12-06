package com.offsec.nhterm.tools

/**
 * 一条工具记录，字段与 NHLauncher 的 TOOLS 表一一对应：
 * (_id, SYSTEM, CATEGORY, FAVOURITE, NAME, DESCRIPTION_EN, DESCRIPTION_PL, CMD, ICON, USAGE)
 *
 * 这里只保留 nhterm 侧真正需要的列；FAVOURITE 由 [ToolRepository] 用 SharedPreferences
 * 覆盖，避免为了一个布尔值再背一个 SQLite。
 */
data class ToolEntry(
  val system: Int,
  val category: String,
  val name: String,
  val description: String,
  val command: String,
  val icon: String,
  val usage: Int,
) {
  /** 分类 id -> 展示名，见 [ToolCategories] */
  val categoryId: Int
    get() = category.toIntOrNull() ?: 0

  /** 列表里右侧那行灰字：命令原文，太长的截断交给 View 层 */
  val commandPreview: String
    get() = command.ifBlank { "—" }
}

/**
 * NHLauncher 的 13 个 Kali 分类 + 收藏夹。
 * 顺序与 NHLauncher MainActivity 里 valuesList 的顺序严格一致，
 * 因为 category 字段就是 "1".."13" 的字符串。
 */
object ToolCategories {
  const val FAVOURITE_ID = 0
  /** 图形化功能分类（NHLauncher 的 SpecialFeatures：表单填参 → 生成命令）喵 */
  const val GRAPHIC_ID = 14

  val NAMES = linkedMapOf(
    GRAPHIC_ID to "图形化功能",
    1 to "信息收集",
    2 to "漏洞分析",
    3 to "Web 应用",
    4 to "数据库评估",
    5 to "口令攻击",
    6 to "无线攻击",
    7 to "逆向工程",
    8 to "漏洞利用",
    9 to "嗅探与欺骗",
    10 to "后渗透",
    11 to "数字取证",
    12 to "报告工具",
    13 to "社会工程",
  )

  fun nameOf(id: Int): String = if (id == FAVOURITE_ID) "收藏" else NAMES[id] ?: "其他"
}
