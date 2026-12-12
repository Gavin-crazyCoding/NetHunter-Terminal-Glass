package com.offsec.nhterm.tools

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.HorizontalScrollView

/**
 * 可以横向滑动、并且**不会被外层 DrawerLayout 抢走手势**的容器喵。
 *
 * 为什么需要这个类喵：
 *   工具箱是放在 DrawerLayout 里的抽屉。DrawerLayout 在
 *   `onInterceptTouchEvent` 阶段就会判断「这是不是横滑关抽屉」，
 *   它比子 View 先拿到事件 —— 结果就是：
 *   用户在 chips 上横滑，第一次被抽屉当成关闭手势吃掉，
 *   得先左滑一次（把抽屉的判定"用掉"）再右滑才轮到 chips 自己滚喵。
 *
 * 解法喵：
 *   在 [dispatchTouchEvent] 里，**手指一按下**就向所有祖先
 *   请求「不要拦截我的事件」；抬手时再放开喵。
 *   DrawerLayout 看到这个标志就不会再抢，chips 立刻能滑喵。
 */
class ChipScrollView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
  defStyleAttr: Int = 0,
) : HorizontalScrollView(context, attrs, defStyleAttr) {

  override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
    when (ev.actionMasked) {
      MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
        parent?.requestDisallowInterceptTouchEvent(true)

      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP ->
        parent?.requestDisallowInterceptTouchEvent(false)
    }
    return super.dispatchTouchEvent(ev)
  }
}
