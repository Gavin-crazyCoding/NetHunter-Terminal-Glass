package com.offsec.nhterm.dolphy

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.random.Random

/**
 * 开机动画：图标雨喵（移植自 Dolphy 的 `SplashScreen.MatrixIconField`）。
 *
 * 效果：一群技术图标在若干列里循环下落，配深色径向渐变背景喵。
 * 与原版的差异：
 *   - 图标换成 NetHunter / Kali 风格（终端、骷髅、无线、天线…）喵
 *   - 用 View + Canvas 自绘，不依赖 Compose喵
 *   - 动画 4.2 秒一循环，和原版一致喵
 */
class IconRainView(context: Context) : View(context) {

  /** 图标种类喵 */
  private enum class Glyph { TERMINAL, SKULL, WIFI, ANTENNA, NFC, USB, BUG, RADIO, CHIP }

  private data class Drop(
    val glyph: Glyph,
    val xFraction: Float,
    val startFraction: Float,
    val speed: Float,
    val sizeDp: Int,
    val alpha: Float,
  )

  private val accent = Color.parseColor("#9FC4D8")

  /** 120 个图标，14 列，和原版参数一致喵 */
  private val drops: List<Drop> = run {
    val rnd = Random(42)
    val glyphs = Glyph.values()
    val columns = 14
    List(120) { index ->
      val column = index % columns
      Drop(
        glyph = glyphs[rnd.nextInt(glyphs.size)],
        xFraction = ((column + 0.5f) / columns) + rnd.nextFloat() * 0.035f - 0.0175f,
        startFraction = rnd.nextFloat() * 1.35f,
        speed = 0.26f + rnd.nextFloat() * 0.52f,
        sizeDp = 10 + rnd.nextInt(9),
        alpha = 0.16f + rnd.nextFloat() * 0.48f,
      )
    }
  }

  private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
  }
  private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 2.2f
    strokeCap = Paint.Cap.ROUND
  }
  private val path = Path()
  private val rect = RectF()

  private var progress = 0f

  private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
    duration = 4200
    interpolator = LinearInterpolator()
    repeatCount = ValueAnimator.INFINITE
    addUpdateListener {
      progress = it.animatedValue as Float
      invalidate()
    }
  }

  init {
    setBackgroundColor(Color.parseColor("#04070B"))
  }

  fun start() {
    if (!animator.isStarted) animator.start()
  }

  fun stop() {
    if (animator.isStarted) animator.cancel()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    start()
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    stop()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return

    // 背景径向渐变（中心偏亮，模拟原版的 accent 光晕）喵
    val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = android.graphics.RadialGradient(
        w / 2f, h / 2f, maxOf(w, h) * 0.75f,
        intArrayOf(
          Color.argb(26, 159, 196, 216),
          Color.parseColor("#04070B"),
          Color.parseColor("#020304"),
        ),
        floatArrayOf(0f, 0.55f, 1f),
        android.graphics.Shader.TileMode.CLAMP,
      )
    }
    canvas.drawRect(0f, 0f, w, h, bg)

    // 图标雨喵
    val density = resources.displayMetrics.density
    drops.forEach { d ->
      val x = w * d.xFraction
      val yProgress = (d.startFraction + progress * d.speed) % 1.35f
      val y = h * yProgress - h * 0.15f
      val sizePx = d.sizeDp * density
      val a = (d.alpha * 255).toInt().coerceIn(0, 255)
      drawGlyph(canvas, d.glyph, x, y, sizePx, a)
    }
  }

  /** 画一个图标喵 */
  private fun drawGlyph(canvas: Canvas, glyph: Glyph, cx: Float, cy: Float, s: Float, alpha: Int) {
    val c = Color.argb(alpha, Color.red(accent), Color.green(accent), Color.blue(accent))
    paint.color = c
    strokePaint.color = c
    val half = s / 2f

    when (glyph) {
      // 终端：一个方框 + 提示符喵
      Glyph.TERMINAL -> {
        rect.set(cx - half, cy - half * 0.8f, cx + half, cy + half * 0.8f)
        strokePaint.strokeWidth = s * 0.11f
        canvas.drawRoundRect(rect, s * 0.14f, s * 0.14f, strokePaint)
        path.reset()
        path.moveTo(cx - half * 0.5f, cy - half * 0.15f)
        path.lineTo(cx - half * 0.1f, cy + half * 0.05f)
        path.lineTo(cx - half * 0.5f, cy + half * 0.25f)
        canvas.drawPath(path, strokePaint)
        canvas.drawLine(
          cx + half * 0.05f, cy + half * 0.28f,
          cx + half * 0.45f, cy + half * 0.28f, strokePaint,
        )
      }
      // 骷髅（Kali 标志意象）喵
      Glyph.SKULL -> {
        rect.set(cx - half * 0.72f, cy - half, cx + half * 0.72f, cy + half * 0.3f)
        canvas.drawOval(rect, paint)
        rect.set(cx - half * 0.42f, cy + half * 0.2f, cx + half * 0.42f, cy + half * 0.9f)
        canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, paint)
        val eyeColor = Color.argb(alpha, 4, 7, 11)
        paint.color = eyeColor
        canvas.drawCircle(cx - half * 0.32f, cy - half * 0.22f, s * 0.13f, paint)
        canvas.drawCircle(cx + half * 0.32f, cy - half * 0.22f, s * 0.13f, paint)
        paint.color = c
      }
      // WiFi：三弧 + 点喵
      Glyph.WIFI -> {
        strokePaint.strokeWidth = s * 0.12f
        for (i in 0..2) {
          val r = half * (0.42f + i * 0.34f)
          rect.set(cx - r, cy - r * 0.55f, cx + r, cy + r * 0.55f)
          canvas.drawArc(rect, 200f, 140f, false, strokePaint)
        }
        canvas.drawCircle(cx, cy + half * 0.5f, s * 0.1f, paint)
      }
      // 天线：竖线 + 两道弧喵
      Glyph.ANTENNA -> {
        strokePaint.strokeWidth = s * 0.12f
        canvas.drawLine(cx, cy - half * 0.2f, cx, cy + half * 0.8f, strokePaint)
        canvas.drawCircle(cx, cy - half * 0.35f, s * 0.1f, paint)
        for (i in 0..1) {
          val r = half * (0.45f + i * 0.3f)
          rect.set(cx - r, cy - half * 0.35f - r, cx + r, cy - half * 0.35f + r)
          canvas.drawArc(rect, 200f, 140f, false, strokePaint)
        }
      }
      // NFC：波浪线喵
      Glyph.NFC -> {
        strokePaint.strokeWidth = s * 0.13f
        for (i in 0..1) {
          val x0 = cx - half * 0.6f + i * s * 0.35f
          path.reset()
          path.moveTo(x0, cy - half * 0.7f)
          path.quadTo(x0 + s * 0.3f, cy, x0, cy + half * 0.7f)
          canvas.drawPath(path, strokePaint)
        }
      }
      // USB：竖线 + 分叉喵
      Glyph.USB -> {
        strokePaint.strokeWidth = s * 0.12f
        canvas.drawLine(cx, cy - half * 0.8f, cx, cy + half * 0.8f, strokePaint)
        canvas.drawLine(cx, cy - half * 0.2f, cx - half * 0.55f, cy + half * 0.2f, strokePaint)
        canvas.drawLine(cx, cy - half * 0.4f, cx + half * 0.55f, cy, strokePaint)
        canvas.drawCircle(cx, cy - half * 0.85f, s * 0.11f, paint)
      }
      // 虫子（漏洞）喵
      Glyph.BUG -> {
        rect.set(cx - half * 0.45f, cy - half * 0.5f, cx + half * 0.45f, cy + half * 0.7f)
        canvas.drawOval(rect, paint)
        strokePaint.strokeWidth = s * 0.1f
        for (i in 0..1) {
          val yy = cy - half * 0.2f + i * s * 0.4f
          canvas.drawLine(cx - half * 0.45f, yy, cx - half * 0.85f, yy - s * 0.1f, strokePaint)
          canvas.drawLine(cx + half * 0.45f, yy, cx + half * 0.85f, yy - s * 0.1f, strokePaint)
        }
      }
      // 无线电波喵
      Glyph.RADIO -> {
        strokePaint.strokeWidth = s * 0.11f
        canvas.drawCircle(cx, cy, s * 0.13f, paint)
        for (i in 1..2) {
          val r = half * (0.35f + i * 0.3f)
          canvas.drawCircle(cx, cy, r, strokePaint)
        }
      }
      // 芯片喵
      Glyph.CHIP -> {
        rect.set(cx - half * 0.5f, cy - half * 0.5f, cx + half * 0.5f, cy + half * 0.5f)
        strokePaint.strokeWidth = s * 0.11f
        canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, strokePaint)
        for (i in 0..2) {
          val off = (i - 1) * s * 0.28f
          canvas.drawLine(cx - half * 0.85f, cy + off, cx - half * 0.5f, cy + off, strokePaint)
          canvas.drawLine(cx + half * 0.5f, cy + off, cx + half * 0.85f, cy + off, strokePaint)
        }
      }
    }
  }
}
