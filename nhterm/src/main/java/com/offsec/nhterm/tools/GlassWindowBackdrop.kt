package com.offsec.nhterm.tools

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * 通用「玻璃窗口背景」喵。
 *
 * 给设置页 / 关于页这类普通 Activity 铺一层液态玻璃底：
 *   1. 抓当前窗口内容（首次打开时是纯色/空，用主题色兜底）；
 *   2. 降采样 + 盒式模糊；
 *   3. 叠冷色 tint + 左上高光 + 底部暗角；
 *   4. 作为根容器的背景设置上去。
 *
 * 这样不用 Compose、不引第三方库，minSdk 21 全档可用喵。
 */
object GlassWindowBackdrop {

  /**
   * 只给窗口铺玻璃底，不包裹内容喵。
   *
   * 用在自带 ActionBar 的页面上——包裹会让 ActionBar 被重复渲染成"双标题栏"喵。
   */
  /**
   * 生成一张可直接当窗口背景的玻璃 drawable 喵。
   *
   * 不走系统模糊（会重影），纯靠渐变 + 高光 + 暗角做出玻璃感，
   * 配合半透明列表卡片就能透出下层喵。
   */
  fun flatDrawable(
    activity: Activity, w: Int, h: Int,
  ): android.graphics.drawable.Drawable {
    val width = w.coerceAtLeast(1)
    val height = h.coerceAtLeast(1)
    return BitmapDrawable(
      activity.resources,
      buildGlassBitmap(width, height, activity.resources),
    )
  }

  fun applyFlat(activity: Activity) {
    ThemeManager.init(activity)
    if (!ThemeManager.isGlass()) return
    val decor = activity.window.decorView
    decor.post {
      val w = decor.width.coerceAtLeast(1)
      val h = decor.height.coerceAtLeast(1)
      // 优先：抓上一个页面留在屏幕上的真实内容（Activity 切换动画期间还在）喵
      val shot = captureScreen(activity)
      val bmp = if (shot != null) {
        blurForBackground(shot, w, h)
      } else {
        buildGlassBitmap(w, h, decor.resources)
      }
      decor.background = BitmapDrawable(decor.resources, bmp)
    }
  }

  /**
   * 抓取当前屏幕真实内容喵。
   *
   * 用 decorView.draw 只能拿到自己（此时还是空的），
   * 所以改抓 rootView —— 它包含窗口装饰与已有内容喵。
   */
  private fun captureScreen(activity: Activity): Bitmap? {
    return runCatching {
      val root = activity.window.decorView.rootView
      if (root.width <= 0 || root.height <= 0) return null
      val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
      root.draw(Canvas(bmp))
      // 全黑说明没抓到内容，退回渐变喵
      val px = IntArray(16)
      bmp.getPixels(px, 0, 4, 0, 0, 4, 4)
      if (px.all { it == 0 || it == -0x1000000 }) {
        bmp.recycle(); null
      } else bmp
    }.getOrNull()
  }

  /** 把抓到的画面模糊成玻璃底喵 */
  private fun blurForBackground(src: Bitmap, w: Int, h: Int): Bitmap {
    val scale = 8
    val sw = (src.width / scale).coerceAtLeast(1)
    val sh = (src.height / scale).coerceAtLeast(1)
    val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
    Canvas(small).drawBitmap(
      src, Rect(0, 0, src.width, src.height), Rect(0, 0, sw, sh),
      Paint(Paint.FILTER_BITMAP_FLAG)
    )
    src.recycle()
    val blurred = StackBlur.blur(small, 12)
    small.recycle()

    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawBitmap(blurred, Rect(0, 0, sw, sh), Rect(0, 0, w, h),
      Paint(Paint.FILTER_BITMAP_FLAG))
    blurred.recycle()
    // 轻微压暗，保证文字可读但不过分喵
    c.drawColor(Color.argb(0x38, 8, 12, 18))
    return out
  }

  private fun buildGlassBitmap(
    w: Int, h: Int, resources: android.content.res.Resources,
  ): Bitmap {
    val lowEnd = Build.VERSION.SDK_INT < 31 ||
      resources.configuration.smallestScreenWidthDp < 360
    val downscale = if (lowEnd) 10 else 8
    val bw = (w / downscale).coerceAtLeast(1)
    val bh = (h / downscale).coerceAtLeast(1)

    val base = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val bc = Canvas(base)
    // 半透明玻璃体：让下层（桌面/深色背景）透出来喵
    bc.drawColor(Color.parseColor("#D912161E"))
    val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = android.graphics.LinearGradient(
        0f, 0f, 0f, bh.toFloat(),
        intArrayOf(Color.parseColor("#D91C2432"), Color.parseColor("#E60E131B")),
        null, Shader.TileMode.CLAMP
      )
    }
    bc.drawRect(RectF(0f, 0f, bw.toFloat(), bh.toFloat()), grad)

    val blurred = StackBlur.blur(base, if (lowEnd) 6 else 10)

    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawBitmap(blurred, Rect(0, 0, bw, bh), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))

    val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = android.graphics.RadialGradient(
        w * 0.25f, h * 0.06f, maxOf(w * 0.75f, h * 0.30f),
        intArrayOf(Color.argb(0x1F, 0x8F, 0xD8, 0xFF), Color.argb(0x00, 0x8F, 0xD8, 0xFF)),
        null, Shader.TileMode.CLAMP
      )
    }
    c.drawRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), glow)

    val bottom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = android.graphics.LinearGradient(
        0f, h * 0.65f, 0f, h.toFloat(),
        intArrayOf(Color.argb(0x00, 0, 0, 0), Color.argb(0x66, 0, 0, 0)),
        null, Shader.TileMode.CLAMP
      )
    }
    c.drawRect(RectF(0f, h * 0.65f, w.toFloat(), h.toFloat()), bottom)

    base.recycle()
    blurred.recycle()
    return out
  }

  fun apply(activity: Activity) {
    ThemeManager.init(activity)
    if (!ThemeManager.isGlass()) return

    val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
    if (root.childCount == 0) return

    // 在原有内容外再包一层 FrameLayout 用来放玻璃底喵
    val content = root.getChildAt(0)
    if (content is GlassHostFrame && content.hasGlass()) return

    val host = GlassHostFrame(activity)
    root.removeView(content)
    host.addView(
      content,
      FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT,
      )
    )
    root.addView(
      host,
      FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT,
      )
    )
    host.buildGlass()
  }

  /** 承载玻璃底的容器喵 */
  class GlassHostFrame(context: android.content.Context) : FrameLayout(context) {
    private var glassReady = false

    fun hasGlass(): Boolean = glassReady

    fun buildGlass() {
      post {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        background = BitmapDrawable(resources, renderGlass(w, h))
        glassReady = true
      }
    }

    private fun renderGlass(w: Int, h: Int): Bitmap {
      val lowEnd = Build.VERSION.SDK_INT < 31 ||
        resources.configuration.smallestScreenWidthDp < 360
      val downscale = if (lowEnd) 10 else 8
      val bw = (w / downscale).coerceAtLeast(1)
      val bh = (h / downscale).coerceAtLeast(1)

      // 起点：一笔深色玻璃体（没有真实背景可抓时的基底）喵
      val base = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
      val bc = Canvas(base)
      bc.drawColor(Color.parseColor("#12161E"))

      // 加一点竖向渐变，让"玻璃"有厚度喵
      val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.LinearGradient(
          0f, 0f, 0f, bh.toFloat(),
          intArrayOf(
            Color.parseColor("#1C2432"),
            Color.parseColor("#0E131B"),
          ),
          null, Shader.TileMode.CLAMP
        )
      }
      bc.drawRect(RectF(0f, 0f, bw.toFloat(), bh.toFloat()), grad)

      // 模糊一下，让色块过渡柔和（半径小，代价低）喵
      val blurred = StackBlur.blur(base, if (lowEnd) 6 else 10)

      // 放大回全屏并叠高光喵
      val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      val c = Canvas(out)
      c.drawBitmap(
        blurred, Rect(0, 0, bw, bh), Rect(0, 0, w, h),
        Paint(Paint.FILTER_BITMAP_FLAG)
      )

      // 左上大高光（光源在左上角）喵
      val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.RadialGradient(
          w * 0.25f, h * 0.06f, maxOf(w * 0.75f, h * 0.30f),
          intArrayOf(
            Color.argb(0x1F, 0x8F, 0xD8, 0xFF),
            Color.argb(0x00, 0x8F, 0xD8, 0xFF),
          ),
          null, Shader.TileMode.CLAMP
        )
      }
      c.drawRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), glow)

      // 底部暗角，收住画面喵
      val bottom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.LinearGradient(
          0f, h * 0.65f, 0f, h.toFloat(),
          intArrayOf(Color.argb(0x00, 0, 0, 0), Color.argb(0x66, 0, 0, 0)),
          null, Shader.TileMode.CLAMP
        )
      }
      c.drawRect(RectF(0f, h * 0.65f, w.toFloat(), h.toFloat()), bottom)

      base.recycle()
      blurred.recycle()
      return out
    }
  }
}
