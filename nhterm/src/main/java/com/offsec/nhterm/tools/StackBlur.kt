package com.offsec.nhterm.tools

import android.graphics.Bitmap
import kotlin.math.max

/**
 * 安全的盒式模糊（Box Blur）+ 多次迭代，Kotlin 实现喵。
 *
 * 之前用 Mario Klingemann 的 Stack Blur，累加值可能出现负索引导致
 * ArrayIndexOutOfBounds。这个版本改成"三次盒式模糊"——每次用一个滑动窗口
 * 求平均，天然不会有负索引，效果接近高斯模糊，且对所有 API 一致喵。
 */
object StackBlur {

  /**
   * 真·高斯模糊喵（可分离卷积核，边缘 clamp）。
   *
   * 之前用的"三次盒式模糊"只是近似高斯，核是方的、
   * 大半径下会出现块状/条带感。这里按 sigma 生成一维高斯核
   * 分别做水平、垂直两次卷積，就是数学上的高斯模糊喵。
   *
   * @param radius 模糊半径（像素），内核大小 = 2*radius+1
   */
  fun gaussian(src: Bitmap, radius: Int): Bitmap {
    val r = radius.coerceIn(1, 120)
    val w = src.width
    val h = src.height
    if (w <= 0 || h <= 0) return src
    if (w < 2 || h < 2) return src.copy(src.config ?: Bitmap.Config.ARGB_8888, true)

    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)

    // 高斯核喵：sigma = radius / 2，weights 归一化
    val sigma = (r / 2f).coerceAtLeast(0.5f)
    val kernel = FloatArray(2 * r + 1)
    var sum = 0f
    for (i in -r..r) {
      val v = kotlin.math.exp(-(i * i) / (2f * sigma * sigma))
      kernel[i + r] = v
      sum += v
    }
    for (i in kernel.indices) kernel[i] /= sum

    val tmp = FloatArray(w * h * 4)
    // 水平卷积喵
    var idx = 0
    for (y in 0 until h) {
      val row = y * w
      for (x in 0 until w) {
        var a = 0f; var rr = 0f; var g = 0f; var b = 0f
        for (k in -r..r) {
          val px = pixels[row + (x + k).coerceIn(0, w - 1)]
          val wt = kernel[k + r]
          a += ((px ushr 24) and 0xFF) * wt
          rr += ((px shr 16) and 0xFF) * wt
          g += ((px shr 8) and 0xFF) * wt
          b += (px and 0xFF) * wt
        }
        tmp[idx++] = a; tmp[idx++] = rr; tmp[idx++] = g; tmp[idx++] = b
      }
    }
    // 垂直卷积喵
    val outPixels = IntArray(w * h)
    for (y in 0 until h) {
      for (x in 0 until w) {
        var a = 0f; var rr = 0f; var g = 0f; var b = 0f
        for (k in -r..r) {
          val yy = (y + k).coerceIn(0, h - 1)
          val j = (yy * w + x) * 4
          val wt = kernel[k + r]
          a += tmp[j] * wt; rr += tmp[j + 1] * wt
          g += tmp[j + 2] * wt; b += tmp[j + 3] * wt
        }
        outPixels[y * w + x] = pack4(a, rr, g, b)
      }
    }
    val out = Bitmap.createBitmap(w, h, src.config ?: Bitmap.Config.ARGB_8888)
    out.setPixels(outPixels, 0, w, 0, 0, w, h)
    return out
  }

  private fun pack4(a: Float, r: Float, g: Float, b: Float): Int {
    val av = a.toInt().coerceIn(0, 255)
    val rv = r.toInt().coerceIn(0, 255)
    val gv = g.toInt().coerceIn(0, 255)
    val bv = b.toInt().coerceIn(0, 255)
    return (av shl 24) or (rv shl 16) or (gv shl 8) or bv
  }

  fun blur(src: Bitmap, radius: Int): Bitmap {
    val r = radius.coerceIn(1, 250)
    val w = src.width
    val h = src.height
    // 极端尺寸直接返回，避免索引越界喵
    if (w <= 0 || h <= 0) return src
    if (radius <= 0) return src
    if (w < 2 || h < 2) return src.copy(src.config ?: Bitmap.Config.ARGB_8888, true)

    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)

    // 三次盒式模糊 ≈ 高斯
    var cur = pixels
    repeat(3) {
      cur = boxBlurHorizontal(cur, w, h, r)
      cur = boxBlurVertical(cur, w, h, r)
    }

    val out = Bitmap.createBitmap(w, h, src.config ?: Bitmap.Config.ARGB_8888)
    out.setPixels(cur, 0, w, 0, 0, w, h)
    return out
  }

  private fun boxBlurHorizontal(src: IntArray, w: Int, h: Int, r: Int): IntArray {
    val out = IntArray(src.size)
    val window = r + r + 1
    for (y in 0 until h) {
      val row = y * w
      var sumA = 0L; var sumR = 0L; var sumG = 0L; var sumB = 0L
      // 初始窗口：左侧用第 0 个像素填充
      for (k in -r..r) {
        val p = src[row + k.coerceIn(0, w - 1)]
        sumA += (p ushr 24) and 0xFF
        sumR += (p shr 16) and 0xFF
        sumG += (p shr 8) and 0xFF
        sumB += p and 0xFF
      }
      for (x in 0 until w) {
        out[row + x] = pack(sumA, sumR, sumG, sumB, window)
        // 滑动：移除最左、加入最右
        val remove = src[row + (x - r).coerceIn(0, w - 1)]
        val add = src[row + (x + r + 1).coerceIn(0, w - 1)]
        sumA += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
        sumR += ((add shr 16) and 0xFF) - ((remove shr 16) and 0xFF)
        sumG += ((add shr 8) and 0xFF) - ((remove shr 8) and 0xFF)
        sumB += (add and 0xFF) - (remove and 0xFF)
      }
    }
    return out
  }

  private fun boxBlurVertical(src: IntArray, w: Int, h: Int, r: Int): IntArray {
    val out = IntArray(src.size)
    val window = r + r + 1
    for (x in 0 until w) {
      var sumA = 0L; var sumR = 0L; var sumG = 0L; var sumB = 0L
      for (k in -r..r) {
        val p = src[k.coerceIn(0, h - 1) * w + x]
        sumA += (p ushr 24) and 0xFF
        sumR += (p shr 16) and 0xFF
        sumG += (p shr 8) and 0xFF
        sumB += p and 0xFF
      }
      for (y in 0 until h) {
        out[y * w + x] = pack(sumA, sumR, sumG, sumB, window)
        val remove = src[(y - r).coerceIn(0, h - 1) * w + x]
        val add = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
        sumA += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
        sumR += ((add shr 16) and 0xFF) - ((remove shr 16) and 0xFF)
        sumG += ((add shr 8) and 0xFF) - ((remove shr 8) and 0xFF)
        sumB += (add and 0xFF) - (remove and 0xFF)
      }
    }
    return out
  }

  private fun pack(a: Long, r: Long, g: Long, b: Long, window: Int): Int {
    val av = (a / window).toInt().coerceIn(0, 255)
    val rv = (r / window).toInt().coerceIn(0, 255)
    val gv = (g / window).toInt().coerceIn(0, 255)
    val bv = (b / window).toInt().coerceIn(0, 255)
    return (av shl 24) or (rv shl 16) or (gv shl 8) or bv
  }
}
