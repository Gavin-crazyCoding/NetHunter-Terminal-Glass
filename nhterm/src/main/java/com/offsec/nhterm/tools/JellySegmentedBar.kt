package com.offsec.nhterm.tools

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.offsec.nhterm.R
import kotlin.math.abs
import kotlin.math.sin

/**
 * 果冻分段选择条喵。
 *
 * 交互：点第 1 个 → 第 4 个时，不是"瞬间跳过去"，
 * 而是一整块果冻**滑过去**，途中：
 *   - 果冻本身横向拉伸（squash & stretch），到达时回弹喵；
 *   - 被它经过的按钮会被顶得**膨胀**一下再恢复喵。
 *
 * 这就是主人要的"一块果冻从一个地方滑到另外一个地方，
 * 途中经过的按钮要有一定膨胀"喵。
 */
class JellySegmentedBar @JvmOverloads constructor(
  context: Context,
  attrs: android.util.AttributeSet? = null,
) : HorizontalScrollView(context, attrs) {

  private val track = LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
  }

  /** 果冻指示块（自绘，浮在按钮下面）喵 */
  private val blob = JellyBlob(context)

  private val labels = ArrayList<String>()
  private val chips = ArrayList<TextView>()
  private var selected = 0
  private var onSelect: ((Int) -> Unit)? = null

  private var animator: ValueAnimator? = null
  private var blobLeft = 0f
  private var blobRight = 0f
  private var blobVisible = false

  init {
    isHorizontalScrollBarEnabled = false
    clipToPadding = false
    addView(track, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

    // 果冻是 track 的前置子 View，透过按钮间隙可见喵
    blob.layoutParams = LayoutParams(0, 0)
    track.addView(blob, 0)
  }

  /** 设置数据喵 */
  fun submit(items: List<String>, selectedIndex: Int, animate: Boolean = false, onSelect: ((Int) -> Unit)? = null) {
    this.onSelect = onSelect
    val keep = labels == items
    labels.clear()
    labels.addAll(items)
    selected = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))

    if (!keep) rebuildChips()
    applySelection(animate)
  }

  private fun rebuildChips() {
    // 只删按钮，保留 blob喵
    while (track.childCount > 1) track.removeViewAt(track.childCount - 1)
    chips.clear()

    val glass = GlassStyle.enabled(context)
    val d = resources.displayMetrics.density
    labels.forEachIndexed { index, label ->
      val chip = TextView(context).apply {
        text = label
        textSize = 12.5f
        gravity = Gravity.CENTER
        val ph = (14 * d).toInt()
        val pv = (8 * d).toInt()
        setPadding(ph, pv, ph, pv)
        isClickable = true
        setTextColor(
          ContextCompat.getColor(
            context,
            if (glass) R.color.glass_on_surface else R.color.textColor
          )
        )
        setOnClickListener { select(index, animate = true) }
      }
      val lp = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
      )
      lp.marginEnd = (6 * d).toInt()
      track.addView(chip, lp)
      chips.add(chip)
    }
  }

  private fun applySelection(animate: Boolean) {
    if (chips.isEmpty()) return
    post {
      val target = chips.getOrNull(selected) ?: return@post
      val left = target.left.toFloat()
      val right = target.right.toFloat()
      if (!animate || !blobVisible) {
        blobLeft = left
        blobRight = right
        blobVisible = true
        blob.update(blobLeft, blobRight, null)
        refreshChipColors()
        return@post
      }
      slideTo(left, right)
    }
  }

  /**
   * 果冻滑动动画喵。
   *
   * 三个同时进行的效果：
   *   1) 位置：从旧位置滑到新位置（overshoot 回弹）
   *   2) 形变：移动时横向拉长、到达时回弹（squash & stretch）
   *   3) 途经按钮：被顶起来膨胀一下再落下
   */
  private fun slideTo(toLeft: Float, toRight: Float) {
    animator?.cancel()
    val fromLeft = blobLeft
    val fromRight = blobRight
    val fromCx = (fromLeft + fromRight) / 2f
    val toCx = (toLeft + toRight) / 2f
    val w = toRight - toLeft
    val distance = abs(toCx - fromCx)

    animator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = (220 + (distance / 3f)).toLong().coerceIn(220, 420)
      // overshoot：冲过头再回弹，果冻感来源喵
      interpolator = android.view.animation.OvershootInterpolator(1.4f)

      addUpdateListener { va ->
        val t = va.animatedValue as Float
        val cx = fromCx + (toCx - fromCx) * t
        // 拉伸量：中间最快时最宽，两端为 0喵
        val stretch = sin(Math.PI.toFloat() * t.coerceIn(0f, 1f)) * (w * 0.28f)
        blobLeft = cx - w / 2f - stretch
        blobRight = cx + w / 2f + stretch

        // 途经按钮膨胀喵
        bumpPassedChips(fromCx, toCx, t, w)

        blob.update(blobLeft, blobRight, null)
        scrollToChip(cx)
      }
      addListener(object : android.animation.AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: android.animation.Animator) {
          blobLeft = toLeft
          blobRight = toRight
          blob.update(blobLeft, blobRight, null)
          // 全部恢复原样喵
          chips.forEach { it.scaleX = 1f; it.scaleY = 1f }
          refreshChipColors()
        }
      })
      start()
    }
  }

  /** 让"被经过的"按钮膨胀一下喵 */
  private fun bumpPassedChips(fromCx: Float, toCx: Float, t: Float, blobW: Float) {
    val dir = if (toCx >= fromCx) 1f else -1f
    val travelled = abs(toCx - fromCx) * t
    val headCx = fromCx + dir * (travelled + blobW / 2f)

    chips.forEachIndexed { index, chip ->
      val chipCx = (chip.left + chip.right) / 2f
      // 果冻头经过它附近的瞬间：膨胀到 1.12，然后回落喵
      val dist = abs(chipCx - headCx)
      val reach = blobW * 0.9f
      val scale = if (dist < reach) {
        1f + 0.13f * (1f - dist / reach)
      } else 1f
      if (abs(chip.scaleX - scale) > 0.005f) {
        chip.scaleX = scale
        chip.scaleY = scale
      }
    }
  }

  private fun scrollToChip(cx: Float) {
    val target = (cx - width / 2f).toInt().coerceAtLeast(0)
    smoothScrollTo(target, 0)
  }

  private fun refreshChipColors() {
    val glass = GlassStyle.enabled(context)
    chips.forEachIndexed { i, chip ->
      val active = i == selected
      chip.setTextColor(
        if (active) Color.parseColor("#FF06131E")
        else ContextCompat.getColor(
          context,
          if (glass) R.color.glass_on_surface else R.color.textColor
        )
      )
    }
  }

  /** 主动选中喵 */
  fun select(index: Int, animate: Boolean = true) {
    if (index !in chips.indices) return
    val changed = selected != index
    selected = index
    applySelection(animate)
    if (changed) onSelect?.invoke(index)
  }

  fun selectedIndex(): Int = selected

  override fun onDetachedFromWindow() {
    animator?.cancel()
    super.onDetachedFromWindow()
  }

  /** 那块会滑动的果冻喵 */
  private class JellyBlob(context: Context) : View(context) {
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hl = Paint(Paint.ANTI_ALIAS_FLAG)
    private var l = 0f
    private var r = 0f

    init {
      body.color = Color.parseColor("#FF6FC8F5")
      hl.color = Color.argb(0x55, 255, 255, 255)
    }

    fun update(left: Float, right: Float, unused: Any?) {
      l = left
      r = right
      layout(left.toInt(), 0, right.toInt(), height)
      invalidate()
    }

    override fun onDraw(canvas: Canvas) {
      val h = height.toFloat()
      if (h <= 0f || r <= l) return
      val rad = h / 2f
      val rect = RectF(0f, 0f, r - l, h)
      canvas.drawRoundRect(rect, rad, rad, body)
      // 顶部高光，让它看着像果冻喵
      canvas.drawRoundRect(
        RectF(0f, 0f, r - l, h * 0.52f), rad, rad, hl
      )
    }
  }
}
