package com.offsec.nhterm.tools

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.offsec.nhterm.R

/**
 * 玻璃弹出菜单喵（自定义 PopupWindow）。
 *
 * 为什么不用系统 PopupMenu / overflow：
 *   系统的菜单窗口背景由 framework 控制，改不动 ——
 *   出来就是一块"模糊的深色片"，既不透下层、也不像玻璃喵。
 *
 * 这个实现：
 *   - 用 PopupWindow，背景是自己画的玻璃（半透明 + 描边 + 顶部受光）
 *   - 每一项都是单独的玻璃行，鼠标按下有 Q 弹反馈
 *   - 整体浮在内容之上，能透出下层喵
 */
class GlassMenuPopup(
  private val context: Context,
  private val anchor: View,
) {
  /** 优先用 Activity 的窗口抓真实背景；拿不到就退回半透明深色喵 */
  private val activity: android.app.Activity? =
    runCatching {
      var c: Context? = context
      while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return@runCatching c
        c = c.baseContext
      }
      null
    }.getOrNull()
  data class Item(val id: Int, val label: String, val icon: String? = null)

  private var popup: PopupWindow? = null

  fun show(items: List<Item>, onSelect: (Int) -> Unit) {
    dismiss()

    val root = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(6), dp(6), dp(6), dp(6))
      // 背景稍后根据真实位置抓取后再设喵
    }

    items.forEach { item ->
      val row = TextView(context).apply {
        text = if (item.icon != null) "${item.icon}  ${item.label}" else item.label
        textSize = 14.5f
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(12), dp(16), dp(12))
        setTextColor(ContextCompat.getColor(context, R.color.glass_on_surface))
        background = rowBackground()
        isClickable = true
        setOnClickListener {
          dismiss()
          onSelect(item.id)
        }
      }
      // Q 弹按下反馈喵
      JellyTouch.attach(row)
      val lp = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
      )
      lp.bottomMargin = dp(2)
      root.addView(row, lp)
    }

    val width = dp(210)
    val pw = PopupWindow(
      root,
      width,
      ViewGroup.LayoutParams.WRAP_CONTENT,
      true,
    ).apply {
      isOutsideTouchable = true
      isFocusable = true
      // 关键喵：不要系统背景，否则会盖掉自己画的玻璃
      setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
      elevation = dp(12).toFloat()
      if (android.os.Build.VERSION.SDK_INT >= 21) {
        // 允许超出窗口边界
        isClippingEnabled = false
      }
    }
    popup = pw

    // 贴着锚点右下角弹出，并保证不出屏喵
    root.measure(
      View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    val measuredH = root.measuredHeight

    val loc = IntArray(2)
    anchor.getLocationOnScreen(loc)
    val screenW = context.resources.displayMetrics.widthPixels
    val screenH = context.resources.displayMetrics.heightPixels

    var x = loc[0] + anchor.width - width
    var y = loc[1] + anchor.height + dp(6)
    if (x < dp(8)) x = dp(8)
    if (x + width > screenW - dp(8)) x = screenW - width - dp(8)
    if (y + measuredH > screenH - dp(24)) {
      // 下方放不下就往上弹喵
      y = (loc[1] - measuredH - dp(6)).coerceAtLeast(dp(24))
    }

    // 关键喵：先按最终位置抓一块真实背景做模糊，
    // 这样菜单才是"浮在下层上的玻璃"，而不是深色实心块喵。
    root.measure(
      View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    val finalH = root.measuredHeight.coerceAtLeast(dp(80))
    val bg = captureBackground(x, y, width, finalH)
    root.background = glassPanel(bg, width, finalH)

    pw.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
  }

  fun dismiss() {
    popup?.let { if (it.isShowing) it.dismiss() }
    popup = null
  }

  /**
   * 生成玻璃面板喵。
   *
   * 如果有真实背景图就用它做模糊（真·高斯），
   * 没有才退回半透明深色 —— 这样才是"浮在下层上的玻璃"喵。
   */
  private fun glassPanel(
    bg: android.graphics.Bitmap? = null,
    panelW: Int = 0,
    panelH: Int = 0,
  ): android.graphics.drawable.Drawable {
    val layers = ArrayList<android.graphics.drawable.Drawable>()

    if (bg != null && panelW > 0 && panelH > 0) {
      // 真背景：模糊图 + 极轻的压暗，仍然透喵
      val blurred = StackBlur.blur(bg, 14)
      val drawable = android.graphics.drawable.BitmapDrawable(context.resources, blurred)
      layers.add(drawable)

      val dim = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        setColor(Color.argb(0x30, 10, 14, 20))
      }
      layers.add(dim)
    } else {
      // 兜底：半透明深色（不是全不透明）喵
      val body = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        colors = intArrayOf(Color.parseColor("#B3202A38"), Color.parseColor("#B8151B25"))
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
      }
      layers.add(body)
    }

    // 顶部受光喵
    layers.add(
      GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        colors = intArrayOf(Color.argb(0x2E, 255, 255, 255), Color.argb(0x00, 255, 255, 255))
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
      }
    )
    // 细亮边喵
    layers.add(
      GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        setColor(Color.TRANSPARENT)
        setStroke(dp(1), Color.parseColor("#4DFFFFFF"))
      }
    )

    val ld = LayerDrawable(layers.toTypedArray())
    // 圆角裁剪喵
    ld.setLayerInset(0, 0, 0, 0, 0)
    return ld
  }

  /**
   * 抓取 Activity 窗口在指定屏幕区域的内容，用来做真实背景模糊喵。
   * 抓不到返回 null（调用方会用兜底色）。
   */
  private fun captureBackground(
    screenX: Int, screenY: Int, w: Int, h: Int,
  ): android.graphics.Bitmap? {
    val act = activity ?: return null
    return runCatching {
      val root = act.window.decorView
      if (root.width <= 0 || root.height <= 0) return null
      val full = android.graphics.Bitmap.createBitmap(
        root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888
      )
      root.draw(android.graphics.Canvas(full))

      val loc = IntArray(2)
      root.getLocationOnScreen(loc)
      val left = (screenX - loc[0]).coerceIn(0, (root.width - 1).coerceAtLeast(0))
      val top = (screenY - loc[1]).coerceIn(0, (root.height - 1).coerceAtLeast(0))
      val rw = w.coerceAtMost(root.width - left).coerceAtLeast(1)
      val rh = h.coerceAtMost(root.height - top).coerceAtLeast(1)

      // 降采样，模糊更快也更像高斯喵
      val scale = 6
      val sw = (rw / scale).coerceAtLeast(1)
      val sh = (rh / scale).coerceAtLeast(1)
      val small = android.graphics.Bitmap.createBitmap(
        sw, sh, android.graphics.Bitmap.Config.ARGB_8888
      )
      val cv = android.graphics.Canvas(small)
      cv.drawBitmap(
        full,
        android.graphics.Rect(left, top, left + rw, top + rh),
        android.graphics.Rect(0, 0, sw, sh),
        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
      )
      full.recycle()

      // 放大回原始尺寸喵
      val outBmp = android.graphics.Bitmap.createBitmap(
        rw, rh, android.graphics.Bitmap.Config.ARGB_8888
      )
      android.graphics.Canvas(outBmp).drawBitmap(
        small, android.graphics.Rect(0, 0, sw, sh),
        android.graphics.Rect(0, 0, rw, rh),
        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
      )
      small.recycle()
      outBmp
    }.getOrNull()
  }

  private fun rowBackground(): android.graphics.drawable.Drawable =
    GradientDrawable().apply {
      cornerRadius = dp(11).toFloat()
      setColor(Color.parseColor("#14FFFFFF"))
    }

  private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()
}
