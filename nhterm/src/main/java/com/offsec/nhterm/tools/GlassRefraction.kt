package com.offsec.nhterm.tools

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * 液态玻璃的「光学扭曲」喵——真像素位移，不是叠色。
 *
 * 原理模仿真实玻璃块：
 *   光线穿过厚玻璃边缘时，因为折射率差，靠近边缘的像素会向内偏移，
 *   偏移量随到边缘的距离按平滑衰减曲线变化（这里用 1-(1-t)^3 的 ease-out）。
 *
 * 这就是 iOS Liquid Glass 边缘那种「背景被拉扯、变形」的观感来源喵。
 *
 * 只处理边缘一圈（band 宽度内），中间区域直接拷贝 —— 既像真玻璃，
 * 也把计算量压到 O(周长×band) 而不是 O(W×H)喵。
 */
object GlassRefraction {

  /**
   * @param src 已模糊的背景
   * @param band 边缘折射带宽度（像素）
   * @param strength 最大位移强度（像素）
   * @param cornerRadius 圆角半径（面板是圆角矩形，折射要跟着圆角走）
   */
  fun apply(
    src: Bitmap,
    band: Int,
    strength: Float,
    cornerRadius: Float,
  ): Bitmap {
    val w = src.width
    val h = src.height
    if (w < 4 || h < 4 || band <= 0) return src

    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val out = pixels.copyOf()

    val maxBand = minOf(band, w / 2, h / 2)
    if (maxBand <= 0) return src

    // 圆角矩形的"内边缘距离"：直边用线性距离，圆角用径向距离喵
    fun edgeDistance(x: Float, y: Float): Float {
      val left = x
      val right = (w - 1) - x
      val top = y
      val bottom = (h - 1) - y
      var d = minOf(left, right, top, bottom)

      // 圆角处：到圆心的距离决定喵
      val r = cornerRadius
      if (r > 0f) {
        val cx = when {
          x < r -> r
          x > w - 1 - r -> w - 1 - r
          else -> -1f
        }
        val cy = when {
          y < r -> r
          y > h - 1 - r -> h - 1 - r
          else -> -1f
        }
        if (cx >= 0f && cy >= 0f) {
          val distToCenter = sqrt((x - cx).pow(2) + (y - cy).pow(2))
          d = r - distToCenter   // 圆角内侧的"厚度"喵
        }
      }
      return d.coerceAtLeast(0f)
    }

    for (y in 0 until h) {
      for (x in 0 until w) {
        val d = edgeDistance(x.toFloat(), y.toFloat())
        if (d >= maxBand) continue  // 中间区域不扭曲喵

        // t: 0 在边缘，1 在 band 内边界喵
        val t = (d / maxBand).coerceIn(0f, 1f)
        // ease-out 三次：靠近边缘变化快，向内侧平滑收敛喵
        val falloff = 1f - (1f - t) * (1f - t) * (1f - t)
        val offset = strength * falloff

        // 计算朝内的方向向量喵
        val cx = (w - 1) / 2f
        val cy = (h - 1) / 2f
        var dx = cx - x
        var dy = cy - y
        val len = sqrt(dx * dx + dy * dy)
        if (len > 0.001f) {
          dx /= len
          dy /= len
        } else {
          dx = 0f; dy = 0f
        }

        // 采样：向内偏移，形成"背景被吸进玻璃"的折射喵
        val sx = (x + dx * offset).toInt().coerceIn(0, w - 1)
        val sy = (y + dy * offset).toInt().coerceIn(0, h - 1)
        out[y * w + x] = pixels[sy * w + sx]
      }
    }

    val result = Bitmap.createBitmap(w, h, src.config ?: Bitmap.Config.ARGB_8888)
    result.setPixels(out, 0, w, 0, 0, w, h)
    return result
  }

  /**
   * 色散（chromatic aberration）喵：真实玻璃边缘会把光拆成 RGB 三条略微错开的路径。
   * 只在边缘带内做，中心不动，代价很小但"玻璃感"立刻上一个档次喵。
   */
  fun chromaticEdge(
    src: Bitmap,
    band: Int,
    shift: Float,
    cornerRadius: Float,
  ): Bitmap {
    val w = src.width
    val h = src.height
    if (w < 4 || h < 4 || band <= 0) return src

    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val out = pixels.copyOf()
    val maxBand = minOf(band, w / 2, h / 2)

    for (y in 0 until h) {
      for (x in 0 until w) {
        val left = x.toFloat(); val right = ((w - 1) - x).toFloat()
        val top = y.toFloat(); val bottom = ((h - 1) - y).toFloat()
        var d = minOf(left, right, top, bottom)
        val r = cornerRadius
        if (r > 0f) {
          val cx = when {
            x < r -> r
            x > w - 1 - r -> w - 1 - r
            else -> -1f
          }
          val cy = when {
            y < r -> r
            y > h - 1 - r -> h - 1 - r
            else -> -1f
          }
          if (cx >= 0f && cy >= 0f) {
            val dist = sqrt((x - cx).pow(2) + (y - cy).pow(2))
            d = r - dist
          }
        }
        if (d >= maxBand) continue
        if (d < 0f) continue

        val t = (d / maxBand).coerceIn(0f, 1f)
        val f = 1f - (1f - t) * (1f - t) * (1f - t)
        val s = (shift * f * 3f).toInt()  // 只取整数位移，够用且快喵
        if (s <= 0) continue

        val cx2 = (w - 1) / 2f
        val cy2 = (h - 1) / 2f
        var dx = cx2 - x; var dy = cy2 - y
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
        dx /= len; dy /= len

        val rx = (x + dx * s).toInt().coerceIn(0, w - 1)
        val ry = (y + dy * s).toInt().coerceIn(0, h - 1)
        val bx = (x - dx * s).toInt().coerceIn(0, w - 1)
        val by = (y - dy * s).toInt().coerceIn(0, h - 1)

        val pr = pixels[ry * w + rx]
        val pg = pixels[y * w + x]
        val pb = pixels[by * w + bx]

        // 取三条错位样本的 R/G/B 通道合成喵
        val a = (pg ushr 24) and 0xFF
        val rr = (pr shr 16) and 0xFF
        val gg = (pg shr 8) and 0xFF
        val bb = pb and 0xFF
        out[y * w + x] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
      }
    }

    val result = Bitmap.createBitmap(w, h, src.config ?: Bitmap.Config.ARGB_8888)
    result.setPixels(out, 0, w, 0, 0, w, h)
    return result
  }
}
