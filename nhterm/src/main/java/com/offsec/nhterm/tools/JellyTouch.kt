package com.offsec.nhterm.tools

import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Q 弹（jelly / squishy）交互效果喵。
 *
 * 给任何 View 加上"像软糖一样"的按压反馈：
 *   - 按下：快速缩到 0.88，同时稍微压扁（scaleY 比 scaleX 更小）
 *   - 抬起：Overshoot 弹回 1.0，路过 1.08 再回落
 *   - 消失时自动清理动画，不泄漏喵
 *
 * 为什么不只做 scale：单纯等比缩放看起来像"变远"，
 * 压扁 + 回弹才有果冻被按下去的质感喵。
 */
object JellyTouch {

  private const val TAG = "jelly_touch"

  /**
   * 给 View 装上 Q 弹点击喵。
   * @param onClick 真正的点击逻辑（在回弹动画开始时触发）
   */
  /**
   * 给 View 装上 Q 弹**视觉**反馈喵。
   *
   * 重要：本方法**不处理点击**，只改 scale/scaleY。
   * 点击逻辑请继续用 view.setOnClickListener —— 这样 RecyclerView
   * 复用时闭包不会残留旧 item，也不会因为消费事件导致点击失效喵。
   */
  fun attach(view: View, scale: Float = 1f) {
    if (isAttached(view)) return
    view.tag = TAG
    val base = scale

    // 先套一层液体波纹背景喵（保留原有背景作为底层）
    runCatching { LiquidRippleDrawable.wrap(view) }

    view.setOnTouchListener { v, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          // 手指按下的位置就是液体流出的起点喵
          runCatching { LiquidRippleDrawable.fireFrom(v, event.x, event.y) }
          v.animate().cancel()
          v.animate()
            .scaleX(base * 0.88f)
            .scaleY(base * 0.84f)
            .setDuration(110)
            .setInterpolator(DecelerateInterpolator(2f))
            .start()
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
          v.animate().cancel()
          v.animate()
            .scaleX(base)
            .scaleY(base)
            .setDuration(340)
            .setInterpolator(OvershootInterpolator(3.2f))
            .withEndAction { v.scaleX = base; v.scaleY = base }
            .start()
        }
      }
      // 返回 false：把事件交回给 View 自己处理（OnClickListener 才能触发）喵
      false
    }
  }

  /** 是否已经装过喵 */
  fun isAttached(view: View): Boolean = view.tag == TAG

  /**
   * 给一排 chip 装上 Q 弹 + "被邻居挤开"效果喵。
   *
   * 点中某个 chip 时，左右相邻的两个会被挤得短暂缩小再弹回，
   * 形成"果冻被推挤"的连锁感喵。
   */
  fun attachWithNeighbors(
    container: LinearLayout,
    chip: View,
    onClick: () -> Unit,
  ) {
    // Q 弹只做视觉；点击交给 OnClickListener喵
    attach(chip, 1f)
    chip.setOnClickListener {
      onClick()
      // 邻居被推挤喵
      val idx = container.indexOfChild(chip)
      for (offset in intArrayOf(-1, 1)) {
        val neighbor = container.getChildAt(idx + offset) ?: continue
        neighbor.animate().cancel()
        neighbor.animate()
          .scaleX(0.92f).scaleY(0.94f)
          .setDuration(90)
          .withEndAction {
            neighbor.animate()
              .scaleX(1f).scaleY(1f)
              .setDuration(280)
              .setInterpolator(OvershootInterpolator(2.8f))
              .start()
          }
          .start()
      }
    }
  }
}
