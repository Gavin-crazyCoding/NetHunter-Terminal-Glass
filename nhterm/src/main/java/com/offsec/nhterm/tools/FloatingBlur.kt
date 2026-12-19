package com.offsec.nhterm.tools

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.max

/**
 * 全机型可用的自绘高斯模糊背景喵。
 *
 * 为什么自己画喵：
 *   Android 12+ 的 `setBackgroundBlurRadius()` 很多机型默认关闭
 *   （本机实测 `mBlurEnabled=false`），所以不能依赖系统模糊喵。
 *
 * 方案喵：
 *   1. 在新页面 onCreate 时，上一个页面还没被销毁（透明主题下只是暂停），
 *      直接把它 decorView 缩小 1/8 画进一张小位图；
 *   2. 用 [StackBlur] 在小图上做三次盒式模糊（≈高斯），代价极小；
 *   3. 放大回到全屏做窗口背景，并叠一层按「页面背景透明度」计算的 tint；
 *   4. 模糊强度由「外观与背景 → 页面背景模糊」滑杆控制，实时可调喵。
 */
object FloatingBlur {

  /** 当前处于前台的 Activity（由 App 的生命周期回调维护）喵 */
  private var lastResumed: WeakReference<Activity>? = null

  /** 前台 Activity 历史栈（最近的在最后），用于跨多级页面抓下层画面喵 */
  private val resumedHistory = ArrayList<WeakReference<Activity>>()

  /** 每个页面捕获的原始小图，用于调整模糊强度时重算喵 */
  private val sources = WeakHashMap<Activity, Bitmap>()

  /** 已应用过的页面，避免重复抓图喵 */
  private val applied = WeakHashMap<Activity, Boolean>()

  const val DOWNSCALE = 8

  fun onResumed(activity: Activity) {
    val cur = lastResumed?.get()
    if (cur != null && cur !== activity) {
      // 把上一个前台页面压入历史（清理已销毁的）喵
      resumedHistory.removeAll { it.get() == null || it.get()!!.isFinishing }
      if (resumedHistory.none { it.get() === cur }) {
        resumedHistory.add(WeakReference(cur))
        while (resumedHistory.size > 8) resumedHistory.removeAt(0)
      }
    }
    lastResumed = WeakReference(activity)
  }

  /** 找最近一个不是自己的、仍在运行的页面当模糊来源喵 */
  private fun findPrev(activity: Activity): Activity? {
    val hist = resumedHistory.toList()
    for (i in hist.indices.reversed()) {
      val a = hist[i].get()
      if (a != null && a !== activity && !a.isFinishing) return a
    }
    val last = lastResumed?.get()
    if (last != null && last !== activity && !last.isFinishing) return last
    return null
  }

  /** 供 [GlassStyle.enableBackgroundBlur] 调用喵 */
  private fun log(activity: Activity, msg: String) {
    runCatching {
      val f = java.io.File(activity.filesDir, "floating_blur.log")
      f.appendText("${System.currentTimeMillis()} ${activity.javaClass.simpleName}: $msg\n")
    }
  }

  fun apply(activity: Activity) {
    val prev0 = findPrev(activity)
    log(activity, "apply prev=${prev0?.javaClass?.simpleName} applied=${applied.containsKey(activity)}")
    if (applied.containsKey(activity)) {
      // 已应用过：只按最新参数重算一次喵
      sources[activity]?.let { reblur(activity, it) }
      return
    }
    applied[activity] = true

    // 关键喵：此时新页面还没 resume，lastResumed 仍是下面的页面喵
    val prev = findPrev(activity)
    val src = if (prev != null && prev !== activity && !prev.isFinishing) {
      capture(prev.window?.decorView)
    } else {
      null
    }

    if (src != null) {
      sources[activity] = src
      log(activity, "capture ok ${src.width}x${src.height}")
      reblur(activity, src)
    } else {
      // 抓不到下层画面：用柔和渐变兜底（不依赖系统能力）喵
      log(activity, "capture FAILED, fallback")
      val fb = fallback(activity)
      applyOverlay(activity, fb)
    }
  }

  /** 模糊设置改变后刷新当前页面喵 */
  fun reapply(activity: Activity) {
    val src = sources[activity] ?: return
    reblur(activity, src)
  }

  private fun reblur(activity: Activity, src: Bitmap) {
    PanelAppearance.init(activity)
    val strength = PanelAppearance.pageBlur()
    // 真·高斯模糊喵：强度越大半径越大（1/8 小图上的半径）
    val blurRadius = (strength * 0.36f).toInt().coerceIn(1, 24)
    val small = if (strength > 0) StackBlur.gaussian(src, blurRadius) else src
    val scaled = Bitmap.createScaledBitmap(
      small,
      (small.width * DOWNSCALE).coerceAtLeast(1),
      (small.height * DOWNSCALE).coerceAtLeast(1),
      true,
    )
    log(activity, "reblur strength=$strength radius=$blurRadius -> ${scaled.width}x${scaled.height}")
    applyOverlay(activity, scaled)
  }

  /** 按页面透明度把模糊图叠到窗口背景喵 */
  private fun applyOverlay(activity: Activity, bitmap: Bitmap) {
    PanelAppearance.init(activity)
    val a = PanelAppearance.pageTintAlpha()
    val tint = if (a <= 0) Color.TRANSPARENT else Color.argb(a, 8, 12, 18)
    val layers = ArrayList<Drawable>()
    layers.add(BitmapDrawable(activity.resources, bitmap).apply {
      // 放大按双线性过滤，避免马赛克喵
      setFilterBitmap(true)
    })
    // 保险喵：如果模糊图还带透明，垫一层不透明深色底，避免多层透叠喵
    layers.add(0, ColorDrawable(Color.parseColor("#14181C")))
    if (tint != Color.TRANSPARENT) layers.add(ColorDrawable(tint))
    val bg: Drawable = if (layers.size == 1) layers[0] else LayerDrawable(layers.toTypedArray())
    runCatching {
      val w = activity.window
      w.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
      // 关键喵：decorView.setBackgroundColor 会覆盖掉 window 的背景（两者是同一个 DecorView 背景），
      // 所以必须先清空，最后再设模糊背景，否则刚设好的模糊图会被透明色盖掉喵。
      w.decorView.setBackgroundColor(Color.TRANSPARENT)
      w.setBackgroundDrawable(bg)
      if (android.os.Build.VERSION.SDK_INT >= 31) {
        runCatching { w.setBackgroundBlurRadius(30) }
      }
    }
  }

  /**
   * 抓下层 Activity 画面，缩小 1/8 存成小图喵。
   *
   * 关键喵：下层画面本身可能带透明区域（页面底已经改成透明了），
   * 直接 draw 出来会得到一张半透明的图 —— 模糊之后透明的地方
   * 还是会让更底下的内容透出来，多层叠在一起就特别乱喵。
   * 所以这里**先铺一层不透明底色**（终端深色），再画下层画面，
   * 得到的模糊图是完整不透明的，能把下层干净地盖住喵。
   */
  private fun capture(view: View?): Bitmap? {
    if (view == null) return null
    val w = view.width
    val h = view.height
    if (w <= 0 || h <= 0) return null
    return runCatching {
      val sw = max(1, w / DOWNSCALE)
      val sh = max(1, h / DOWNSCALE)
      val bmp = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
      val c = Canvas(bmp)
      // 不透明底色喵：保证整张图 alpha 都是 255
      c.drawColor(Color.parseColor("#14181C"))
      c.scale(sw.toFloat() / w.toFloat(), sh.toFloat() / h.toFloat())
      // 只画内容，不画下层窗口自己的背景（避免把它的毛玻璃再糊一次）喵
      val bg = view.background
      if (bg != null) {
        view.background = null
        try { view.draw(c) } finally { view.background = bg }
      } else {
        view.draw(c)
      }
      bmp
    }.getOrNull()
  }

  /** 无来源时的兜底：柔和中性渐变喵 */
  private fun fallback(activity: Activity): Bitmap {
    val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.parseColor("#1A1B1E"))
    return bmp
  }
}
