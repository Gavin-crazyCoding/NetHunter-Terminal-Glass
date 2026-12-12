package com.offsec.nhterm.ai

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * 全局 AI 悬浮面板的宿主喵。
 *
 * 为什么单独一个对象喵：
 *   Overlay 是挂在 WindowManager 上的，**不属于任何 Activity**喵。
 *   用一个进程级单例持有它，切页面时面板不会消失，
 *   用户可以在终端里问一句、跳到蓝牙页再接着问喵。
 */
object AiOverlayHost {

  private var overlay: AiAssistantOverlay? = null

  /** 当前 Activity（用来跳转页面）喵 */
  private var currentActivity: Activity? = null

  /** Activity 在 onResume 时调喵 */
  /**
   * Activity 在 onResume 时调喵。
   *
   * 这里顺手**确保悬浮球已经挂上** —— 固定按钮去掉之后，
   * 这个可拖动的球是唯一入口，不能等用户点什么才出现喵。
   */
  /** 是否已经申请过一次悬浮窗权限（只在启动时申请一次）喵 */
  private var overlayAsked = false

  fun bind(activity: Activity) {
    currentActivity = activity
    diag("bind: ${activity.javaClass.simpleName}")

    // 内嵌面板如果贴在**上一个** Activity 的 decorView 上，
    // 用户切到新页面后它既看不见又可能继续吃掉触摸 —— 这里主动清掉喵。
    runCatching { overlay?.detachIfForeign(activity) }

    // 用户关掉了悬浮球开关 —— 收掉球，但要先看权限该不该提示喵。
    // 注意：权限提示和开关是两件事，开关关了也可能想重新打开喵。
    val bubbleOn = AiConfig.bubbleEnabled(activity)
    if (!bubbleOn) {
      diag("bubble disabled by user")
      if (overlay != null) {
        overlay?.hideBall()
        overlay?.closePanel()
      }
    }

    // 没有悬浮窗权限时，**底部弹提示让用户自己决定**喵（主人的要求）：
    //   - 10 秒内不点 = 自动消失，不再打扰喵
    //   - 点了才跳系统授权页喵
    // 不直接跳转是因为开机就抢屏太粗暴，用户会被吓到喵。
    val canDraw = AiEntry.canDrawOverlay(activity)
    if (!canDraw) {
      if (!overlayAsked) {
        overlayAsked = true
        diag("showing overlay permission prompt")
        showOverlayPermissionPrompt(activity)
      }
      return
    }
    // 用户授权回来了（或本来就有权限）——继续喵
    diag("overlay permission ok")

    // 开关是关的就到此为止（权限已确认，不再建球）喵
    if (!bubbleOn) return

    val existing = overlay
    if (existing != null) {
      existing.navigate = { cls -> openClass(activity, cls) }
      // 每次页面切换都刷新对话框用的 Activity，避免拿到已销毁的旧 Activity 喵
      existing.activityProvider = { currentActivity }
      // 球可能被 hide 过，补回来喵
      existing.ensureBall()
      return
    }

    // 首次进入：直接建球喵
    overlay = AiAssistantOverlay(activity.applicationContext).apply {
      navigate = { cls -> openClass(activity, cls) }
      activityProvider = { currentActivity }
      runCatching { showBall() }
        .onFailure { diag("showBall failed: ${it.message}") }
      diag("ball created")
    }
  }

  /** 权限提示是否已弹过喵 */
  private var promptShown = false

  /**
   * 底部弹出「要不要去开悬浮窗权限」喵，10 秒不点自动消失喵。
   *
   * 关键喵：**不能用 WindowManager overlay 来弹这个提示** ——
   * 没有悬浮窗权限时 addView 本身就会失败，提示根本显示不出来喵。
   * 所以这里把卡片加到 Activity 自己的 decorView 底部，
   * 属于应用内 UI，不需要任何权限喵。
   */
  private fun showOverlayPermissionPrompt(activity: Activity) {
    if (promptShown) return
    promptShown = true

    val ctx = activity
    val dp = { v: Int -> (v * ctx.resources.displayMetrics.density).toInt() }

    // 外层容器：底部对齐 + 左右留白，点击穿透到下层喵
    val host = android.widget.FrameLayout(ctx).apply {
      layoutParams = android.view.ViewGroup.LayoutParams(-1, -1)
      isClickable = false
    }

    val card = android.widget.LinearLayout(ctx).apply {
      orientation = android.widget.LinearLayout.HORIZONTAL
      gravity = android.view.Gravity.CENTER_VERTICAL
      setPadding(dp(16), dp(12), dp(12), dp(12))
      background = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        setColor(android.graphics.Color.parseColor("#F2161E24"))
        setStroke(dp(1), android.graphics.Color.parseColor("#33FFFFFF"))
      }
      elevation = dp(8).toFloat()
      layoutParams = android.widget.FrameLayout.LayoutParams(-1, -2).apply {
        gravity = android.view.Gravity.BOTTOM
        leftMargin = dp(16)
        rightMargin = dp(16)
        bottomMargin = dp(88)
      }
    }

    val msgText = android.widget.TextView(ctx).apply {
      text = ctx.getString(com.offsec.nhterm.R.string.ai_overlay_prompt_v2)
      textSize = 13f
      setTextColor(android.graphics.Color.parseColor("#E6EDF2"))
      layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f)
    }
    card.addView(msgText)

    val goBtn = android.widget.TextView(ctx).apply {
      text = ctx.getString(com.offsec.nhterm.R.string.ai_overlay_go_v2)
      textSize = 13f
      setTextColor(android.graphics.Color.parseColor("#5B8DEF"))
      setPadding(dp(12), dp(6), dp(8), dp(6))
      isClickable = true
    }
    card.addView(goBtn)

    host.addView(card)

    // 挂到 Activity 的 content 上（应用内，无需权限）喵
    val root = activity.window?.decorView as? android.view.ViewGroup
    if (root == null) {
      diag("prompt: no decorView, fallback toast")
      runCatching {
        android.widget.Toast.makeText(
          ctx, ctx.getString(com.offsec.nhterm.R.string.ai_overlay_prompt_v2),
          android.widget.Toast.LENGTH_LONG,
        ).show()
      }
      return
    }
    root.addView(host)
    diag("permission prompt shown")

    // 淡入喵
    card.alpha = 0f
    card.animate().alpha(1f).setDuration(220).start()

    val handler = android.os.Handler(android.os.Looper.getMainLooper())
    val dismiss = Runnable {
      runCatching {
        card.animate().alpha(0f).setDuration(180).withEndAction {
          runCatching { root.removeView(host) }
        }.start()
      }
      diag("permission prompt auto dismissed")
    }
    handler.postDelayed(dismiss, 10_000L)

    goBtn.setOnClickListener {
      handler.removeCallbacks(dismiss)
      runCatching { root.removeView(host) }
      diag("user chose to grant overlay permission")
      AiEntry.requestOverlay(activity)
    }
  }

  /**
   * 从工具箱直接打开 Agent 面板喵。
   *
   * 和悬浮球不同，这条路**不要求**有悬浮窗权限喵 ——
   * 没权限时面板会降级挂到当前 Activity 里喵，
   * 这样用户就算一直不授权，也不会彻底用不上 Agent 喵。
   */
  fun openPanelDirect(activity: Activity) {
    currentActivity = activity

    // 面板需要一个实例喵
    if (overlay == null) {
      overlay = AiAssistantOverlay(activity.applicationContext).apply {
        navigate = { cls -> openClass(activity, cls) }
        activityProvider = { currentActivity }
      }
      diag("overlay created for direct panel")
    }
    overlay?.navigate = { cls -> openClass(activity, cls) }
    overlay?.activityProvider = { currentActivity }

    // 有权限就先确保球在（之后能拖）喵
    if (AiEntry.canDrawOverlay(activity)) {
      runCatching { overlay?.ensureBall() }
    }

    // 展开面板喵
    if (overlay?.isOpen != true) overlay?.toggle()
    diag("panel opened directly from toolkit")
  }

  /**
   * 悬浮球开关切换后调用喵 —— 立即生效喵。
   */
  fun applyBubbleToggle(activity: Activity) {
    if (AiConfig.bubbleEnabled(activity)) {
      // 打开：没权限就先申请喵
      if (!AiEntry.canDrawOverlay(activity)) {
        AiEntry.requestOverlay(activity)
        return
      }
      bind(activity)
    } else {
      // 关闭：收掉球和面板喵
      overlay?.closePanel()
      overlay?.hideBall()
      diag("bubble hidden by toggle")
    }
  }

  /** Activity 在 onPause 时调喵 */
  fun unbind(activity: Activity) {
    if (currentActivity === activity) currentActivity = null
  }

  /**
   * 显示面板喵。
   *
   * 已存在就直接展开，不存在就创建喵。
   */
  fun show(activity: Activity) {
    bind(activity)
    if (overlay == null) {
      overlay = AiAssistantOverlay(activity.applicationContext).apply {
        navigate = { cls -> openClass(activity, cls) }
        activityProvider = { currentActivity }
        // 可拖动的悬浮球 —— 这是唯一入口喵
        showBall()
      }
    }
    overlay?.toggle()
  }

  /** 打开面板（不切换）喵 */
  fun open(activity: Activity) {
    bind(activity)
    if (overlay == null) {
      overlay = AiAssistantOverlay(activity.applicationContext).apply {
        navigate = { cls -> openClass(activity, cls) }
        activityProvider = { currentActivity }
        // 可拖动的悬浮球 —— 这是唯一入口喵
        showBall()
      }
    }
    if (overlay?.isOpen != true) overlay?.toggle()
  }

  /** 收起面板喵 */
  fun close() {
    overlay?.closePanel()
  }

  /** 彻底销毁（关掉悬浮球）喵 */
  fun destroy() {
    overlay?.closePanel()
    overlay?.hideBall()
    overlay = null
  }

  /** 诊断日志（写 App 私有目录，方便排查）喵 */
  private fun diag(msg: String) {
    runCatching {
      val ctx = currentActivity ?: return@runCatching
      java.io.File(ctx.filesDir, "ai_overlay.log").appendText(
        "${System.currentTimeMillis()} $msg\n"
      )
    }
    android.util.Log.i("AiOverlayHost", msg)
  }

  /** 当前是否展开喵 */
  fun isOpen(): Boolean = overlay?.isOpen == true

  /**
   * 按类名打开页面喵。
   *
   * Agent 的工具里传的是全限定类名，这里解析成 Intent 喵。
   */
  fun openClass(activity: Activity, className: String): Boolean {
    return runCatching {
      val ctx: Context = currentActivity ?: activity
      val intent = Intent().apply {
        setClassName(ctx.packageName, className)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      ctx.startActivity(intent)
      true
    }.getOrElse {
      runCatching {
        Toast.makeText(activity, "打不开页面: $className", Toast.LENGTH_SHORT).show()
      }
      false
    }
  }
}
