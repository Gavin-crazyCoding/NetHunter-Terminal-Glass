package com.offsec.nhterm.tools

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.math.max

/**
 * 液体流动 + 水波纹反馈喵。
 *
 * 效果：
 *   - 手指按下处生成一个圆形水波纹（向外扩散并淡出）
 *   - 同时从按下点向按钮另一侧"流"一条液体亮带（横向滑过按钮）
 *   - 叠加在视图原有背景之上，不改动原有圆角/描边
 *
 * 用法： [wrap] 给任意 View 装上；它会用 [LayerDrawable] 把原背景包一层，
 * 后续触摸事件由 [JellyTouch] 之外单独的 OnTouchListener 记录按下点喵。
 * 注意：如果视图已经设置了自己的 OnTouchListener（如滑动多选），
 * 用 [fire] 手动触发即可喵。
 */
class LiquidRippleDrawable(
  private val view: View,
) : Drawable() {

  private val density = view.resources.displayMetrics.density

  // 水波纹状态喵
  private var rippleX = 0f
  private var rippleY = 0f
  private var rippleAnim: ValueAnimator? = null
  private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
  }

  // 液体流带状态喵
  private var flowProgress = 0f
  private var flowY = 0f
  private var flowAnim: ValueAnimator? = null
  private val flowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
  }

  private var width = 0
  private var height = 0

  override fun onBoundsChange(bounds: android.graphics.Rect) {
    super.onBoundsChange(bounds)
    width = bounds.width()
    height = bounds.height()
  }

  /** 在某个点触发一次液体 + 波纹喵 */
  fun fire(localX: Float, localY: Float) {
    if (width <= 0 || height <= 0) return
    rippleX = localX; rippleY = localY
    flowY = localY

    rippleAnim?.cancel()
    rippleAnim = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = 520L
      interpolator = AccelerateDecelerateInterpolator()
      addUpdateListener {
        currentRipple = it.animatedValue as Float
        invalidateSelf()
      }
      start()
    }

    flowAnim?.cancel()
    flowAnim = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = 480L
      interpolator = AccelerateDecelerateInterpolator()
      addUpdateListener {
        flowProgress = it.animatedValue as Float
        invalidateSelf()
      }
      start()
    }
  }

  private var currentRipple = 1f

  override fun draw(canvas: Canvas) {
    if (width <= 0 || height <= 0) return

    // ---- 液体亮带：从手指位置横向流到另一边喵 ----
    if (flowProgress > 0f && flowProgress < 1f) {
      val p = flowProgress
      // 流带从左向右（若按下点在右半则反向）扫过喵
      val fromLeft = rippleX < width / 2f
      val travel = if (fromLeft) width.toFloat() else -width.toFloat()
      val x = rippleX + travel * p
      // 亮带宽度约按钮高度的 1.4 倍，带柔和高光喵
      val halfW = max(height * 0.75f, density * 30f)
      val alpha = ((1f - p * 0.7f) * 0.8f * 255).toInt().coerceIn(0, 255)
      val shader = android.graphics.LinearGradient(
        x - halfW, 0f, x + halfW, 0f,
        intArrayOf(
          Color.argb(0, 255, 255, 255),
          Color.argb(alpha, 255, 255, 255),
          Color.argb(0, 255, 255, 255),
        ),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP,
      )
      flowPaint.shader = shader
      canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), flowPaint)
    }

    // ---- 水波纹：从按下点扩散的圆环喵 ----
    if (currentRipple > 0f && currentRipple < 1f) {
      val maxR = max(width, height).toFloat() * 0.75f
      val r = maxR * currentRipple
      val a = ((1f - currentRipple * 0.6f) * 0.85f * 255).toInt().coerceIn(0, 255)
      val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(4f * density, 7f * density * (1f - currentRipple * 0.5f))
        color = Color.argb(a, 255, 255, 255)
      }
      // 用径向渐变让波纹边缘柔和喵
      val g = RadialGradient(
        rippleX, rippleY, max(r, 1f),
        intArrayOf(
          Color.argb(0, 255, 255, 255),
          Color.argb(a / 3, 255, 255, 255),
          Color.argb(a, 255, 255, 255),
          Color.argb(0, 255, 255, 255),
        ),
        floatArrayOf(0f, 0.72f, 0.9f, 1f),
        Shader.TileMode.CLAMP,
      )
      ring.shader = g
      canvas.drawCircle(rippleX, rippleY, r, ring)
      // 第二圈波纹（稍晚扩散）让水波更明显喵
      val r2 = r * 0.55f
      if (r2 > 4f) {
        ring.alpha = (a * 0.6f).toInt()
        canvas.drawCircle(rippleX, rippleY, r2, ring)
      }
    }
  }

  override fun setAlpha(alpha: Int) {}
  override fun setColorFilter(colorFilter: ColorFilter?) {}
  @Deprecated("Deprecated in Java")
  override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

  companion object {
    private const val TAG = "liquid_ripple"

    /**
     * 给视图套上液体波纹背景喵。
     *
     * 保留原有背景（包在 LayerDrawable 里），只叠加绘制喵。
     * 已有 OnTouchListener 的视图不覆盖触摸，需用 [fire] 手动触发喵。
     */
    fun wrap(view: View): LiquidRippleDrawable {
      (view.getTag(android.R.id.button1) as? LiquidRippleDrawable)?.let { return it }
      val old = view.background
      val overlay = LiquidRippleDrawable(view)
      val layer = if (old != null) {
        LayerDrawable(arrayOf(old, overlay)).apply {
          // 两层都撑满视图喵
          setLayerInset(0, 0, 0, 0, 0)
          setLayerInset(1, 0, 0, 0, 0)
        }
      } else overlay
      view.background = layer
      // 用独立 tag 保存，避免覆盖 JellyTouch 的 tag 喵
      view.setTag(android.R.id.button1, overlay)
      return overlay
    }

    /** 从视图 tag 取回并触发喵 */
    fun fireFrom(view: View, localX: Float, localY: Float) {
      view.getTag(android.R.id.button1)?.let {
        if (it is LiquidRippleDrawable) it.fire(localX, localY)
      }
    }
  }
}
