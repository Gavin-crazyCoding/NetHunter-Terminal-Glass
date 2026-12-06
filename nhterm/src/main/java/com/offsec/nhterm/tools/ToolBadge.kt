package com.offsec.nhterm.tools

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * 工具徽章图标喵：给每个工具生成一个"分类色 + 首字母"的圆角方块。
 *
 * 原版 NHLauncher 有 221 个 vector 图标（2.7MB），逐个移植进来会让 APK 变大、
 * 且很多图标在低分辨率卡片里根本看不清。这里用确定性的哈希色 + 首字母，
 * 让 272 个工具各有各的颜色和字母，视觉上对齐原生的"多彩图标"风格，
 * 同时零资源开销喵。
 */
object ToolBadge {
  private val cache = object : LruCache<String, Drawable>(128) {
    override fun sizeOf(key: String, value: Drawable): Int = 1
  }

  /** 13 个分类的色板（对齐 Kali 分类色，冷色为主）喵 */
  private val CATEGORY_COLORS = intArrayOf(
    0xFF4FC3F7.toInt(), // 1 信息收集 - 蓝
    0xFFFF7043.toInt(), // 2 漏洞分析 - 橙红
    0xFF66BB6A.toInt(), // 3 Web - 绿
    0xFFAB47BC.toInt(), // 4 数据库 - 紫
    0xFFEC407A.toInt(), // 5 口令 - 粉
    0xFF29B6F6.toInt(), // 6 无线 - 天蓝
    0xFF8D6E63.toInt(), // 7 逆向 - 棕
    0xFFEF5350.toInt(), // 8 漏洞利用 - 红
    0xFF26A69A.toInt(), // 9 嗅探 - 青
    0xFF7E57C2.toInt(), // 10 后渗透 - 深紫
    0xFF5C6BC0.toInt(), // 11 取证 - 靛蓝
    0xFF9CCC65.toInt(), // 12 报告 - 黄绿
    0xFFFFA726.toInt(), // 13 社会工程 - 橙
  )

  fun get(tool: ToolEntry, density: Float): Drawable {
    return cache.get(tool.name) ?: create(tool, density).also { cache.put(tool.name, it) }
  }

  private fun create(tool: ToolEntry, density: Float): Drawable {
    val size = (30 * density).toInt().coerceAtLeast(1)
    val bmp = android.graphics.Bitmap.createBitmap(
      size, size, android.graphics.Bitmap.Config.ARGB_8888
    )
    val c = Canvas(bmp)
    val color = CATEGORY_COLORS[(tool.categoryId - 1).coerceIn(0, CATEGORY_COLORS.size - 1)]

    // 圆角底
    val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      this.color = color
    }
    c.drawRoundRect(
      android.graphics.RectF(0f, 0f, size.toFloat(), size.toFloat()),
      size * 0.24f, size * 0.24f, bg
    )

    // 首字母
    val letter = tool.name.filter { it.isLetterOrDigit() }.take(1).uppercase()
      .ifEmpty { "?" }
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      this.color = Color.WHITE
      textAlign = Paint.Align.CENTER
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      textSize = size * 0.52f
    }
    val fm = tp.fontMetrics
    val baseline = size / 2f - (fm.ascent + fm.descent) / 2f
    c.drawText(letter, size / 2f, baseline, tp)

    return BitmapDrawable(bmp)
  }

  fun clear() = cache.evictAll()
}
