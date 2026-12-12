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

    // 用户关掉了悬浮球开关 —— 什么都不做喵
    if (!AiConfig.bubbleEnabled(activity)) {
      diag("bubble disabled by user")
      if (overlay != null) {
        overlay?.hideBall()
        overlay?.closePanel()
      }
      return
    }

    // 启动时自动申请悬浮窗权限喵。
    // 没有这个权限 WindowManager.addView 会直接抛异常，
    // 球永远不出现 —— 用户根本不知道该去哪授权喵。
    val canDraw = AiEntry.canDrawOverlay(activity)
    if (!canDraw) {
      // 只在本次会话第一次申请，避免每次切页面都弹喵
      if (!overlayAsked) {
        overlayAsked = true
        diag("requesting overlay permission")
        AiEntry.requestOverlay(activity)
      }
      return
    }
    // 用户授权回来了（或本来就有权限）——继续往下建球喵
    diag("overlay permission ok")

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
