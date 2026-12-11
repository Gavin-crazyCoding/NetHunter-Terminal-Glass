package com.offsec.nhterm.ai

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.offsec.nhterm.R
import com.offsec.nhterm.tools.JellyTouch

/**
 * AI 入口注入器喵。
 *
 * 「所有的地方都要有 AI 接口」的落地方式喵：
 *   每个 Activity 在 onCreate 末尾调一次 [AiEntry.attach]，
 *   就会在右下角浮出一个 AI 按钮，点开就是全局 Agent 面板喵。
 *
 * 为什么用悬浮按钮而不是每个页面各写一套聊天 UI 喵：
 *   48 个页面各写一套 = 48 份重复代码 + 48 个 bug 来源喵。
 *   一个全局面板 + 每页一个入口按钮，功能一致、维护成本最低喵。
 */
object AiEntry {

  /** 是否已经在本次进程里申请过悬浮窗权限喵 */
  private var askedOverlay = false

  /**
   * 给一个 Activity 挂上 AI 入口喵。
   *
   * @param anchor 挂在哪个容器里（一般是页面的根 FrameLayout）；
   *               传 null 时自动挂到 android.R.id.content 喵
   */
  fun attach(activity: Activity, anchor: ViewGroup? = null) {
    if (!AiConfig.agentEnabled(activity)) return

    val host = anchor ?: (activity.findViewById<ViewGroup>(android.R.id.content) ?: return)

    // 避免重复挂喵
    if (host.findViewWithTag<View>("ai_entry_button") != null) return

    val btn = TextView(activity).apply {
      tag = "ai_entry_button"
      text = "AI"
      textSize = 12.5f
      gravity = Gravity.CENTER
      setTextColor(Color.WHITE)
      background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor(AiDesign.ACCENT_SOFT))
        setStroke(dp(activity, 1), Color.parseColor(AiDesign.BORDER))
      }
      elevation = dp(activity, AiDesign.SPACE_TIGHT).toFloat()
      isClickable = true
    }
    JellyTouch.attach(btn, 0.92f)

    val size = dp(activity, AiDesign.ENTRY_SIZE)
    val lp = FrameLayout.LayoutParams(size, size).apply {
      gravity = Gravity.BOTTOM or Gravity.END
      rightMargin = dp(activity, AiDesign.SPACE_MD)
      bottomMargin = dp(activity, 96)
    }

    btn.setOnClickListener { open(activity) }

    if (host is FrameLayout) {
      host.addView(btn, lp)
    } else {
      // 不是 FrameLayout 就包一层喵
      val wrap = FrameLayout(activity)
      wrap.addView(btn, FrameLayout.LayoutParams(size, size).apply {
        gravity = Gravity.BOTTOM or Gravity.END
        rightMargin = dp(activity, AiDesign.SPACE_MD)
        bottomMargin = dp(activity, 96)
      })
      host.addView(wrap, ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
  }

  /**
   * 打开 AI 面板喵。
   *
   * 没配密钥时先去设置页（带注册引导）喵。
   */
  fun open(activity: Activity) {
    if (!AiConfig.isConfigured(activity)) {
      Toast.makeText(activity, R.string.ai_need_key, Toast.LENGTH_SHORT).show()
      activity.startActivity(Intent(activity, AiSettingsActivity::class.java))
      return
    }

    // 悬浮窗需要权限喵
    if (!canDrawOverlay(activity)) {
      requestOverlay(activity)
      return
    }

    AiOverlayHost.show(activity)
  }

  /** 是否允许悬浮窗喵 */
  fun canDrawOverlay(activity: Activity): Boolean =
    if (android.os.Build.VERSION.SDK_INT >= 23) Settings.canDrawOverlays(activity) else true

  /** 去申请悬浮窗权限喵 */
  fun requestOverlay(activity: Activity) {
    if (askedOverlay) {
      Toast.makeText(activity, R.string.ai_overlay_denied, Toast.LENGTH_LONG).show()
      return
    }
    askedOverlay = true
    Toast.makeText(activity, R.string.ai_overlay_ask, Toast.LENGTH_LONG).show()
    runCatching {
      activity.startActivity(
        Intent(
          Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
          android.net.Uri.parse("package:${activity.packageName}")
        )
      )
    }
  }

  private fun dp(a: Activity, v: Int): Int =
    (v * a.resources.displayMetrics.density + 0.5f).toInt()
}
