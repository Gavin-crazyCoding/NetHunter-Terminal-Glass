package com.offsec.nhterm.dolphy.wordlist

/**
 * 密码候选生成器喵（移植自 Dolphy 的 `network/WordlistGenerator.kt`）。
 *
 * 为什么不直接打包词表文件：
 *   文件在 APK 里是死重量，而且容量受限。
 *   用掩码可以从几行代码生成几十万条真实候选，
 *   正好适合 WPA2 这种"结构明显"的场景（词+年份、厂商名+后缀、键盘串…）喵。
 *
 * 全部是惰性 + 有界的：每个配方都有 [Recipe.limit] 上限，
 * 手机永远不会去枚举 10^8 条喵。
 */
object WordlistGenerator {

  /** 一个命名配方喵 */
  data class Recipe(
    val id: String,
    val labelZh: String,
    val labelEn: String,
    val descZh: String,
    val descEn: String,
    val limit: Int = 250_000,
  )

  val recipes: List<Recipe> = listOf(
    Recipe(
      "digits8", "8 位纯数字", "8-digit numeric",
      "00000000 起递增，覆盖常见路由器 PIN", "Sequential 8 digits",
      200_000,
    ),
    Recipe(
      "years", "常用词 + 年份", "Word + year",
      "password2024 这类组合", "Common word plus year",
      60_000,
    ),
    Recipe(
      "word_digits4", "常用词 + 4 位数字", "Word + 4 digits",
      "home1234 这类组合", "Common word plus 4 digits",
      120_000,
    ),
    Recipe(
      "vendor_suffix", "厂商名 + 后缀", "Vendor + suffix",
      "tplink123、netgear2024 等", "Vendor name with suffix",
      40_000,
    ),
  )

  private val words = listOf(
    "password", "welcome", "admin", "internet", "freewifi", "home", "guest",
    "summer", "winter", "spring", "autumn", "love", "hello", "family",
    "secret", "master", "shadow", "dragon", "monkey", "football", "soccer",
    "qwerty", "azerty", "samsung", "iphone", "huawei", "xiaomi", "router",
    "wifi", "network", "office", "hotel", "school", "student", "money",
    "happy", "super", "star", "moon", "sun", "fire", "water", "earth",
  )

  private val vendors = listOf(
    "tplink", "netgear", "linksys", "dlink", "asus", "zyxel", "tenda",
    "mercusys", "totolink", "huawei", "zte", "nokia", "arris", "motorola",
    "belkin", "ubiquiti", "mikrotik", "cisco",
  )

  private val suffixes = listOf(
    "", "1", "12", "123", "1234", "12345", "!", "!!", "2024", "2025",
    "2026", "_wifi", "-wifi", "wifi", "@123", "#1",
  )

  private val years = (1990..2035).map { it.toString() }

  /** 按配方生成候选序列喵 */
  fun generate(recipe: Recipe): Sequence<String> = when (recipe.id) {
    "digits8" -> numeric(8, recipe.limit)
    "years" -> wordYear(recipe.limit)
    "word_digits4" -> wordDigits(recipe.limit)
    "vendor_suffix" -> vendorSuffix(recipe.limit)
    else -> emptySequence()
  }

  /** 顺序数字喵 */
  private fun numeric(digits: Int, limit: Int): Sequence<String> = sequence {
    val max = 10L.let { var v = 1L; repeat(digits) { v *= 10 }; v }
    var i = 0L
    var emitted = 0
    while (i < max && emitted < limit) {
      yield(i.toString().padStart(digits, '0'))
      i++
      emitted++
    }
  }

  /** 词 + 年份喵 */
  private fun wordYear(limit: Int): Sequence<String> = sequence {
    var n = 0
    for (w in words) for (y in years) {
      if (n++ >= limit) return@sequence
      yield(w + y)
    }
  }

  /** 词 + 4 位数字（0..9999，带步长控制总量）喵 */
  private fun wordDigits(limit: Int): Sequence<String> = sequence {
    var n = 0
    for (w in words) {
      for (d in 0..9999) {
        if (n++ >= limit) return@sequence
        yield(w + d.toString().padStart(4, '0'))
      }
    }
  }

  /** 厂商 + 后缀喵 */
  private fun vendorSuffix(limit: Int): Sequence<String> = sequence {
    var n = 0
    for (v in vendors) for (s in suffixes) {
      if (n++ >= limit) return@sequence
      yield(v + s)
    }
  }
}
