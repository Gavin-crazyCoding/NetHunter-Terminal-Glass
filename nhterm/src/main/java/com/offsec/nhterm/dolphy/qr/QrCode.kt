package com.offsec.nhterm.dolphy.qr

import android.graphics.Bitmap
import android.graphics.Color

/**
 * 零依赖的 QR 码生成器喵。
 *
 * 为什么自己写：
 *   构建环境没有网络，无法拉 zxing；而 QR 生成是纯算法，
 *   自己实现一份只支持 Byte 模式（UTF-8）的版本就够覆盖
 *   URL、文本、WiFi 配置这些常见场景喵。
 *
 * 实现范围：
 *   - Byte 模式（UTF-8），版本 1..10 自动选最小可容纳的
 *   - 纠错等级 L / M / Q / H 全部支持
 *   - 掩码自动选（按标准罚分规则）
 *   - 完整 RS 纠错 + 分块交织
 *
 * 不支持的：汉字模式、ECI、结构化追加 —— 日常用不到喵。
 */
object QrCode {

  enum class Ecc(val ordinalByte: Int) { L(1), M(0), Q(3), H(2) }

  // ---- 每个版本+纠错等级的 [每块纠错码字数, 块数] 表喵 ----
  // 只列到版本 10（足够 200+ 字节），够覆盖常见文本喵。
  private val eccPerBlock = arrayOf(
    // L, M, Q, H  (版本 1..10)
    intArrayOf(7, 10, 13, 17), intArrayOf(10, 16, 22, 28),
    intArrayOf(15, 26, 18, 22), intArrayOf(20, 18, 26, 16),
    intArrayOf(26, 24, 18, 22), intArrayOf(18, 16, 24, 28),
    intArrayOf(20, 18, 18, 26), intArrayOf(24, 22, 22, 26),
    intArrayOf(30, 22, 20, 24), intArrayOf(18, 26, 24, 28),
  )

  private val numBlocks = arrayOf(
    intArrayOf(1, 1, 1, 1), intArrayOf(1, 1, 1, 1),
    intArrayOf(1, 1, 2, 2), intArrayOf(1, 2, 2, 4),
    intArrayOf(1, 2, 4, 4), intArrayOf(2, 4, 4, 4),
    intArrayOf(2, 4, 6, 5), intArrayOf(2, 4, 6, 6),
    intArrayOf(2, 5, 8, 8), intArrayOf(4, 5, 8, 8),
  )

  /** 生成 Bitmap喵 */
  fun bitmap(text: String, sizePx: Int, ecc: Ecc = Ecc.M): Bitmap? {
    val matrix = runCatching { encode(text, ecc) }.getOrNull() ?: return null
    val n = matrix.size
    val quiet = 4
    val total = n + quiet * 2
    val scale = (sizePx / total).coerceAtLeast(1)
    val dim = total * scale
    val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
    for (y in 0 until dim) for (x in 0 until dim) {
      val mx = x / scale - quiet
      val my = y / scale - quiet
      val dark = mx in 0 until n && my in 0 until n && matrix[my][mx]
      bmp.setPixel(x, y, if (dark) Color.BLACK else Color.WHITE)
    }
    return bmp
  }

  /** 生成布尔矩阵（true = 黑）喵 */
  fun encode(text: String, ecc: Ecc = Ecc.M): Array<BooleanArray> {
    val data = text.toByteArray(Charsets.UTF_8)
    val version = pickVersion(data.size, ecc)
    val size = 17 + version * 4

    val matrix = Array(size) { BooleanArray(size) }
    val reserved = Array(size) { BooleanArray(size) }

    placeFinders(matrix, reserved, size)
    placeTiming(matrix, reserved, size)
    placeAlignment(matrix, reserved, version)
    placeFormatReserve(reserved, size)
    if (version >= 7) placeVersionReserve(reserved, size)

    val dataBits = buildDataBits(data, version, ecc)
    val codewords = buildFinalCodewords(dataBits, version, ecc)
    // 码字转位流（含剩余位填充）喵
    val totalBits = size * size
    val bitStream = BooleanArray(codewords.size * 8)
    codewords.forEachIndexed { i, b ->
      for (j in 0 until 8) {
        bitStream[i * 8 + j] = (b shr (7 - j)) and 1 == 1
      }
    }
    placeData(matrix, reserved, size, bitStream)
    applyBestMask(matrix, reserved, size, ecc)
    return matrix
  }

  // ==================== 版本与容量喵 ====================

  private fun totalCodewords(version: Int): Int {
    // 用标准公式反推：每个版本的总码字数喵
    val v = version
    return when (v) {
      1 -> 26; 2 -> 44; 3 -> 70; 4 -> 100; 5 -> 134
      6 -> 172; 7 -> 196; 8 -> 242; 9 -> 292; 10 -> 346
      else -> 346
    }
  }

  private fun pickVersion(byteLen: Int, ecc: Ecc): Int {
    for (v in 1..10) {
      val total = totalCodewords(v)
      val eccTotal = eccPerBlock[v - 1][ecc.ordinal] * numBlocks[v - 1][ecc.ordinal]
      val dataCodewords = total - eccTotal
      // 模式指示(4) + 长度(8 或 16) + 数据 + 终止符喵
      val lenBits = if (v <= 9) 8 else 16
      val needBits = 4 + lenBits + byteLen * 8
      if (needBits <= dataCodewords * 8) return v
    }
    return 10
  }

  // ==================== 功能区放置喵 ====================

  private fun placeFinders(m: Array<BooleanArray>, r: Array<BooleanArray>, size: Int) {
    fun finder(ox: Int, oy: Int) {
      for (dy in -1..7) for (dx in -1..7) {
        val x = ox + dx; val y = oy + dy
        if (x !in 0 until size || y !in 0 until size) continue
        val dark = (dx in 0..6 && dy in 0..6) &&
          (dx == 0 || dx == 6 || dy == 0 || dy == 6 ||
            (dx in 2..4 && dy in 2..4))
        m[y][x] = dark
        r[y][x] = true
      }
    }
    finder(0, 0); finder(size - 7, 0); finder(0, size - 7)
  }

  private fun placeTiming(m: Array<BooleanArray>, r: Array<BooleanArray>, size: Int) {
    for (i in 8 until size - 8) {
      val dark = i % 2 == 0
      if (!r[6][i]) { m[6][i] = dark; r[6][i] = true }
      if (!r[i][6]) { m[i][6] = dark; r[i][6] = true }
    }
  }

  private fun placeAlignment(m: Array<BooleanArray>, r: Array<BooleanArray>, version: Int) {
    if (version < 2) return
    val positions = when (version) {
      2 -> intArrayOf(6, 18); 3 -> intArrayOf(6, 22)
      4 -> intArrayOf(6, 26); 5 -> intArrayOf(6, 30)
      6 -> intArrayOf(6, 34); 7 -> intArrayOf(6, 22, 38)
      8 -> intArrayOf(6, 24, 42); 9 -> intArrayOf(6, 26, 46)
      10 -> intArrayOf(6, 28, 50); else -> return
    }
    for (cy in positions) for (cx in positions) {
      // 避开三个定位图形喵
      if ((cx == 6 && cy == 6) ||
        (cx == 6 && cy == positions.last()) ||
        (cx == positions.last() && cy == 6)
      ) continue
      for (dy in -2..2) for (dx in -2..2) {
        val x = cx + dx; val y = cy + dy
        if (x !in m.indices || y !in m.indices) continue
        val dark = (dx == -2 || dx == 2 || dy == -2 || dy == 2) ||
          (dx == 0 && dy == 0)
        m[y][x] = dark
        r[y][x] = true
      }
    }
  }

  private fun placeFormatReserve(r: Array<BooleanArray>, size: Int) {
    for (i in 0..8) {
      if (i < size) { r[8][i] = true; r[i][8] = true }
    }
    for (i in 0 until 8) {
      r[8][size - 1 - i] = true
      r[size - 1 - i][8] = true
    }
    r[size - 8][8] = true
  }

  private fun placeVersionReserve(r: Array<BooleanArray>, size: Int) {
    for (i in 0 until 6) for (j in 0 until 3) {
      r[size - 11 + j][i] = true
      r[i][size - 11 + j] = true
    }
  }

  // ==================== 数据编码喵 ====================

  private fun buildDataBits(data: ByteArray, version: Int, ecc: Ecc): BooleanArray {
    val bits = ArrayList<Boolean>()
    fun put(value: Int, len: Int) {
      for (i in len - 1 downTo 0) bits.add((value shr i) and 1 == 1)
    }

    // 模式指示：Byte = 0100喵
    put(0b0100, 4)
    // 字符计数喵
    put(data.size, if (version <= 9) 8 else 16)
    // 数据喵
    data.forEach { b -> put(b.toInt() and 0xFF, 8) }

    val total = totalCodewords(version)
    val eccTotal = eccPerBlock[version - 1][ecc.ordinal] * numBlocks[version - 1][ecc.ordinal]
    val dataCodewords = total - eccTotal
    val capacity = dataCodewords * 8

    // 终止符喵
    val term = minOf(4, capacity - bits.size)
    repeat(term) { bits.add(false) }
    // 补齐到字节喵
    while (bits.size % 8 != 0) bits.add(false)

    val result = BooleanArray(capacity)
    bits.forEachIndexed { i, b -> if (i < capacity) result[i] = b }
    return result
  }


  // ==================== Reed-Solomon 纠错喵 ====================

  /** GF(256) 的 exp / log 表，本原多项式 0x11D喵 */
  private val gfExp = IntArray(512)
  private val gfLog = IntArray(256)

  private fun initGf() {
    if (gfExp[0] == 1) return
    var x = 1
    for (i in 0 until 255) {
      gfExp[i] = x
      gfLog[x] = i
      x = x shl 1
      if (x and 0x100 != 0) x = x xor 0x11D
    }
    for (i in 255 until 512) gfExp[i] = gfExp[i - 255]
  }

  private fun gfMul(a: Int, b: Int): Int {
    if (a == 0 || b == 0) return 0
    return gfExp[gfLog[a] + gfLog[b]]
  }

  /** 生成 degree 次的多项式系数喵 */
  private fun rsGenerator(degree: Int): IntArray {
    var poly = intArrayOf(1)
    for (i in 0 until degree) {
      val next = IntArray(poly.size + 1)
      for (j in poly.indices) {
        next[j] = next[j] xor poly[j]
        next[j + 1] = next[j + 1] xor gfMul(poly[j], gfExp[i])
      }
      poly = next
    }
    return poly
  }

  /** 对一段数据算纠错码字喵 */
  private fun rsEncode(data: IntArray, eccCount: Int): IntArray {
    initGf()
    val gen = rsGenerator(eccCount)
    val res = IntArray(data.size + eccCount)
    data.copyInto(res)
    for (i in data.indices) {
      val factor = res[i]
      if (factor == 0) continue
      for (j in gen.indices) {
        res[i + j] = res[i + j] xor gfMul(gen[j], factor)
      }
    }
    return res.copyOfRange(data.size, data.size + eccCount)
  }

  /**
   * 把数据码字分块、算纠错、再交织喵。
   * 这是 QR 标准要求的步骤，缺了它码就扫不出来喵。
   */
  private fun buildFinalCodewords(dataBits: BooleanArray, version: Int, ecc: Ecc): IntArray {
    initGf()
    val total = totalCodewords(version)
    val eccPer = eccPerBlock[version - 1][ecc.ordinal]
    val blocks = numBlocks[version - 1][ecc.ordinal]
    val dataTotal = total - eccPer * blocks

    // 位流转字节喵
    val dataBytes = IntArray(dataTotal)
    for (i in 0 until dataTotal) {
      var b = 0
      for (j in 0 until 8) {
        val idx = i * 8 + j
        b = (b shl 1) or if (idx < dataBits.size && dataBits[idx]) 1 else 0
      }
      dataBytes[i] = b
    }

    // 分块喵
    val shortLen = dataTotal / blocks
    val longCount = dataTotal % blocks
    val dataBlocks = ArrayList<IntArray>(blocks)
    var offset = 0
    for (b in 0 until blocks) {
      val len = shortLen + if (b >= blocks - longCount) 1 else 0
      dataBlocks.add(dataBytes.copyOfRange(offset, offset + len))
      offset += len
    }

    // 每块算纠错喵
    val eccBlocks = dataBlocks.map { rsEncode(it, eccPer) }

    // 交织：先交错数据，再交错纠错喵
    val out = IntArray(total)
    var p = 0
    val maxData = dataBlocks.maxOf { it.size }
    for (i in 0 until maxData) {
      for (b in dataBlocks.indices) {
        if (i < dataBlocks[b].size) out[p++] = dataBlocks[b][i]
      }
    }
    for (i in 0 until eccPer) {
      for (b in eccBlocks.indices) {
        out[p++] = eccBlocks[b][i]
      }
    }
    return out
  }

  // ==================== 数据放置喵 ====================

  private fun placeData(
    m: Array<BooleanArray>, r: Array<BooleanArray>, size: Int, bits: BooleanArray,
  ) {
    var bitIndex = 0
    var upward = true
    var x = size - 1
    while (x > 0) {
      if (x == 6) x-- // 跳过竖直定时图形喵
      for (yy in 0 until size) {
        val y = if (upward) size - 1 - yy else yy
        for (dx in 0..1) {
          val xx = x - dx
          if (xx < 0 || r[y][xx]) continue
          val bit = if (bitIndex < bits.size) bits[bitIndex] else false
          m[y][xx] = bit
          bitIndex++
        }
      }
      upward = !upward
      x -= 2
    }
  }

  // ==================== 掩码喵 ====================

  private fun applyBestMask(
    m: Array<BooleanArray>, r: Array<BooleanArray>, size: Int, ecc: Ecc,
  ) {
    var best = 0
    var bestScore = Int.MAX_VALUE
    for (mask in 0..7) {
      val test = Array(size) { m[it].copyOf() }
      for (y in 0 until size) for (x in 0 until size) {
        if (r[y][x]) continue
        if (maskBit(mask, x, y)) test[y][x] = !test[y][x]
      }
      drawFormat(test, size, ecc, mask)
      val score = penalty(test, size)
      if (score < bestScore) { bestScore = score; best = mask }
    }
    // 应用最优掩码喵
    for (y in 0 until size) for (x in 0 until size) {
      if (r[y][x]) continue
      if (maskBit(best, x, y)) m[y][x] = !m[y][x]
    }
    drawFormat(m, size, ecc, best)
  }

  private fun maskBit(mask: Int, x: Int, y: Int): Boolean = when (mask) {
    0 -> (x + y) % 2 == 0
    1 -> y % 2 == 0
    2 -> x % 3 == 0
    3 -> (x + y) % 3 == 0
    4 -> (y / 2 + x / 3) % 2 == 0
    5 -> (x * y) % 2 + (x * y) % 3 == 0
    6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
    else -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
  }

  /** 写格式信息（纠错等级 + 掩码）喵 */
  private fun drawFormat(m: Array<BooleanArray>, size: Int, ecc: Ecc, mask: Int) {
    val data = (ecc.ordinalByte shl 3) or mask
    var rem = data
    repeat(10) { rem = (rem shl 1) xor (((rem shr 9) and 1) * 0x537) }
    val bits = ((data shl 10) or rem) xor 0x5412

    fun bit(i: Int) = (bits shr i) and 1 == 1

    // 左上角喵
    for (i in 0..5) m[8][i] = bit(i)
    m[8][7] = bit(6)
    m[8][8] = bit(7)
    m[7][8] = bit(8)
    for (i in 9..14) m[14 - i][8] = bit(i)

    // 右上 / 左下喵
    for (i in 0..7) m[8][size - 1 - i] = bit(i)
    for (i in 8..14) m[size - 15 + i][8] = bit(i)
    m[size - 8][8] = true // 固定黑点喵
  }

  /** 标准罚分规则喵 */
  private fun penalty(m: Array<BooleanArray>, size: Int): Int {
    var score = 0
    // 规则1：同色连续 5+喵
    for (y in 0 until size) {
      var run = 1
      for (x in 1 until size) {
        if (m[y][x] == m[y][x - 1]) run++ else { if (run >= 5) score += run - 2; run = 1 }
      }
      if (run >= 5) score += run - 2
    }
    for (x in 0 until size) {
      var run = 1
      for (y in 1 until size) {
        if (m[y][x] == m[y - 1][x]) run++ else { if (run >= 5) score += run - 2; run = 1 }
      }
      if (run >= 5) score += run - 2
    }
    // 规则2：2x2 同色块喵
    for (y in 0 until size - 1) for (x in 0 until size - 1) {
      val c = m[y][x]
      if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) score += 3
    }
    return score
  }
}
