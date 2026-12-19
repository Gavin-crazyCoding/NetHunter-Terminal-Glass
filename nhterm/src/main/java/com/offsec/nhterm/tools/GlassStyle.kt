package com.offsec.nhterm.tools

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import androidx.core.content.ContextCompat
import com.offsec.nhterm.R

/**
 * 全局液态玻璃样式工具喵。
 *
 * 所有新增 UI（弹出菜单、对话框、工具栏、编辑器、设置页）都通过本类取样式，
 * 一处判断 ThemeManager.isGlass()，全 App 风格保持一致喵。
 *
 * 玻璃模式 → 半透明 + 果冻描边 + 圆角
 * 经典模式 → 原来的不透明深色，完全等于上游观感
 */
object GlassStyle {

  /** 是否启用玻璃（全局开关，从 ThemeManager 读）喵 */
  fun enabled(context: Context): Boolean {
    ThemeManager.init(context)
    return ThemeManager.isGlass()
  }

  /** 弹出菜单 / PopupMenu 的背景喵 */
  fun popupBackground(context: Context): android.graphics.drawable.Drawable {
    return if (enabled(context)) {
      ContextCompat.getDrawable(context, R.drawable.bg_glass_popup)
        ?: fallbackPopup(context)
    } else {
      fallbackPopup(context)
    }
  }

  private fun fallbackPopup(context: Context): android.graphics.drawable.Drawable {
    return GradientDrawable().apply {
      cornerRadius = dp(context, 10).toFloat()
      setColor(Color.parseColor("#FF1E1F22"))
      setStroke(dp(context, 1), Color.parseColor("#33FFFFFF"))
    }
  }

  /** 给 View 铺玻璃底（圆角 + 描边 + 顶部高光）喵 */
  fun glassPanel(context: Context, radiusDp: Int = 18): android.graphics.drawable.Drawable {
    if (!enabled(context)) {
      return GradientDrawable().apply {
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(Color.parseColor("#FF14181C"))
      }
    }
    val layers = arrayOf<android.graphics.drawable.Drawable>(
      // 暗底玻璃体
      GradientDrawable().apply {
        cornerRadius = dp(context, radiusDp).toFloat()
        colors = intArrayOf(Color.parseColor("#B3121418"), Color.parseColor("#8C0E1013"))
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
      },
      // 微白提亮
      GradientDrawable().apply {
        cornerRadius = dp(context, radiusDp).toFloat()
        colors = intArrayOf(Color.argb(0x18, 255, 255, 255), Color.argb(0x05, 255, 255, 255))
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
      },
      // 描边
      GradientDrawable().apply {
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(Color.TRANSPARENT)
        setStroke(dp(context, 1), Color.parseColor("#3DFFFFFF"))
      },
    )
    return LayerDrawable(layers)
  }

  /** 应用玻璃菜单样式到 PopupMenu 的锚点喵 */
  fun stylePopupMenu(context: Context, popup: android.widget.PopupMenu) {
    if (!enabled(context)) return
    runCatching {
      val cls = popup.javaClass
      val field = cls.getDeclaredField("mPopup")
      field.isAccessible = true
      val menuPopup = field.get(popup)
      val setBg = menuPopup.javaClass.getMethod("setBackgroundDrawable", android.graphics.drawable.Drawable::class.java)
      setBg.invoke(menuPopup, popupBackground(context))
    }
  }

  /**
   * 把 Activity 的页面底改成透明/可调纯色遮罩喵。
   *
   * 这是「界面浮在屏幕上」的关键：
   *   玻璃模式下 windowBackground 已透明，这里按用户设置的
   *   「页面背景透明度」再叠一层极淡的遮罩（默认 0 = 完全透明）喵。
   */
  fun applyPageTransparent(activity: Activity) {
    if (!enabled(activity)) return
    PanelAppearance.init(activity)
    runCatching {
      val a = PanelAppearance.pageTintAlpha()
      val color = if (a <= 0) Color.TRANSPARENT else Color.argb(a, 8, 12, 18)
      activity.window.decorView.setBackgroundColor(color)
      activity.window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color))
      enableBackgroundBlur(activity)
    }
  }

  /** 给 Activity 的 decorView 铺整体玻璃底喵 */
  fun applyWindowGlass(activity: Activity) {
    if (!enabled(activity)) return
    GlassWindowBackdrop.applyFlat(activity)
  }

  fun dp(context: Context, v: Int): Int =
    (v * context.resources.displayMetrics.density).toInt()

  /**
   * 给任意 Activity 装玻璃：主题 + 背景 + 列表卡片，一步到位喵。
   *
   * 这是"所有界面都浮在底层玻璃上"的统一入口：
   * 只要在 Activity.onCreate 里调一次，页面就有了玻璃底与分块卡片喵。
   */
  fun install(activity: Activity, styleList: Boolean = true) {
    if (!enabled(activity)) return
    runCatching {
      // 关键喵：让系统实时模糊 Activity 背后那一层（终端/上一页）。
      // 这是 iOS 27 "玻璃浮在内容之上"的核心 —— 自己画一张静态图永远对不齐喵。
      enableBackgroundBlur(activity)
      applyPageTransparent(activity)
      if (styleList) {
        activity.window.decorView.post {
          GlassListStyler.stylePreferenceList(activity)
        }
      }
    }
  }

  /**
   * 开启窗口背后的系统实时模糊喵。
   *
   * API 31+ 才支持 `setBackgroundBlurRadius`。
   * 开了之后窗口自身保持透明，系统负责把下层内容模糊后垫在下面 ——
   * 这样滚动/切换时模糊是实时跟随的，不是一张过期截图喵。
   */
  fun enableBackgroundBlur(activity: Activity) {
    runCatching {
      val w = activity.window
      // 关键喵：只把 background drawable 设透明是不够的 ——
      // Activity 的窗口 surface 默认是 OPAQUE（RGBX_8888），
      // 动画期间系统按 alpha 合成所以看得见下层，动画结束一旦按不透明
      // 表面参与合成，下层就被黑底盖住了（主人看到的「正常用都是黑的」）喵。
      // 必须把窗口 format 显式改成 TRANSLUCENT，surface 才会带 alpha 通道喵。
      w.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
      // 页面底按「页面背景透明度」设置值铺一层极淡遮罩，
      // 默认 0 = 完全透明，透出下层内容喵。
      PanelAppearance.init(activity)
      val a = PanelAppearance.pageTintAlpha()
      val bg = if (a <= 0) Color.TRANSPARENT else Color.argb(a, 8, 12, 18)
      w.decorView.setBackgroundColor(bg)
      w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg))
      // 全机型通用：自绘高斯模糊（不依赖 Android 12 系统模糊）喵
      FloatingBlur.apply(activity)
      if (android.os.Build.VERSION.SDK_INT >= 31) {
        runCatching { w.setBackgroundBlurRadius(30) }
      }
    }
  }
}
