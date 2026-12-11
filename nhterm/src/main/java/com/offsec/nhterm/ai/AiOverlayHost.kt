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
  fun bind(activity: Activity) {
    currentActivity = activity
    overlay?.navigate = { cls -> openClass(activity, cls) }
    // 每次页面切换都刷新对话框用的 Activity，避免拿到已销毁的旧 Activity 喵
    overlay?.activityProvider = { currentActivity }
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
