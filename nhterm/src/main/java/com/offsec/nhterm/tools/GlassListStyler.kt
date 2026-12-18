package com.offsec.nhterm.tools

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import androidx.core.content.ContextCompat
import com.offsec.nhterm.R

/**
 * 把设置页/列表页改造成"一块块玻璃卡片"喵。
 *
 * 核心思路：
 *   - 列表整体背景透明，让窗口玻璃底透上来；
 *   - 每一项自己带圆角玻璃底，项与项之间留空隙（靠 padding/分割线消失）；
 *   - 同一 PreferenceCategory 内的相邻项，首项上圆角、末项下圆角、中间直角，
 *     视觉上拼成"一整块"，块与块之间才有明显过渡喵。
 */
object GlassListStyler {

  /** 已经处理过的 ListView，避免重复设置触发重绘喵 */
  private val styledLists = java.util.WeakHashMap<ListView, Boolean>()

  /**
   * 给 Activity 里的 ListView 套分块玻璃喵。
   *
   * **只做一次**：ListView 的 setPadding / dividerHeight / 背景
   * 每次调用都会触发一次重排重绘；反复调用就是主人看到的
   * "好多层叠在一起、跑一会变成惨白一片"喵。
   */
  fun stylePreferenceList(activity: Activity) {
    if (!GlassStyle.enabled(activity)) return
    val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
    val list = findListView(root) ?: return
    if (styledLists.containsKey(list)) return   // 幂等守卫喵
    styledLists[list] = true

    list.setBackgroundColor(Color.TRANSPARENT)
    list.cacheColorHint = Color.TRANSPARENT
    runCatching { list.overScrollMode = android.view.View.OVER_SCROLL_NEVER }
    list.divider = ColorDrawable(Color.TRANSPARENT)
    list.dividerHeight = 0
    list.setPadding(
      GlassStyle.dp(activity, 12),
      GlassStyle.dp(activity, 6),
      GlassStyle.dp(activity, 12),
      GlassStyle.dp(activity, 16),
    )
    list.clipToPadding = false

    list.setOnHierarchyChangeListener(object : android.view.ViewGroup.OnHierarchyChangeListener {
      override fun onChildViewAdded(parent: android.view.View?, child: android.view.View?) {
        child?.let { decorateOne(activity, it) }
      }
      override fun onChildViewRemoved(parent: android.view.View?, child: android.view.View?) = Unit
    })
    // 只 post 一次，不挂 layoutChangeListener喵
    list.post { decorateChildren(activity, list) }
  }

  private fun decorateChildren(activity: Activity, list: ListView) {
    val count = list.childCount
    if (count == 0) return
    for (i in 0 until count) {
      list.getChildAt(i)?.let { decorateOne(activity, it) }
    }
  }

  /**
   * 给单行套玻璃底喵。
   *
   * 幂等：已经装饰过（tag == "glass"）就直接返回，
   * 绝不重复改 padding / 背景 —— 否则会触发无限重布局喵。
   */
  private fun decorateOne(activity: Activity, child: View) {
    if (child.tag == "glass") return
    child.tag = "glass"
    child.background = sectionCard(activity, true, true)
    attachRowJelly(child)
    tintSwitches(activity, child)
  }

  /**
   * 给设置行装 Q 弹按压喵。
   *
   * 只在"行本身"做轻微缩放，不动里面的开关/滑块——
   * 那些有自己手势，乱缩放会打架喵。
   */
  private fun attachRowJelly(row: View) {
    // 设置列表行也带液体波纹喵
    runCatching { LiquidRippleDrawable.wrap(row) }
    row.setOnTouchListener { v, event ->
      when (event.actionMasked) {
        android.view.MotionEvent.ACTION_DOWN -> {
          runCatching { LiquidRippleDrawable.fireFrom(v, event.x, event.y) }
          v.animate().cancel()
          v.animate().scaleX(0.975f).scaleY(0.965f)
            .setDuration(110)
            .setInterpolator(android.view.animation.DecelerateInterpolator(2f))
            .start()
        }
        android.view.MotionEvent.ACTION_UP,
        android.view.MotionEvent.ACTION_CANCEL -> {
          v.animate().cancel()
          v.animate().scaleX(1f).scaleY(1f)
            .setDuration(320)
            .setInterpolator(android.view.animation.OvershootInterpolator(3f))
            .start()
        }
      }
      false   // 不吃事件，让 Preference 自己处理点击喵
    }
  }

  /**
   * 把行内的开关染成中性青灰，替掉 Material 默认蓝喵。
   *
   * 主题里的 colorAccent 在这个 App 被多处硬编码覆盖，
   * 直接在 View 上设 tint 最稳喵。
   */
  private fun tintSwitches(activity: Activity, root: View) {
    val thumb = android.content.res.ColorStateList(arrayOf(
      intArrayOf(android.R.attr.state_checked), intArrayOf()
    ), intArrayOf(
      Color.parseColor("#FFEBF4FA"), Color.parseColor("#FF9AA0A8")
    ))
    val track = android.content.res.ColorStateList(arrayOf(
      intArrayOf(android.R.attr.state_checked), intArrayOf()
    ), intArrayOf(
      Color.parseColor("#66FFFFFF"), Color.parseColor("#33000000")
    ))
    applyTint(root, thumb, track)
  }

  private fun applyTint(v: View, thumb: android.content.res.ColorStateList, track: android.content.res.ColorStateList) {
    when (v) {
      is android.widget.Switch -> {
        v.thumbTintList = thumb
        v.trackTintList = track
      }
      is androidx.appcompat.widget.SwitchCompat -> {
        v.thumbTintList = thumb
        v.trackTintList = track
      }
      is ViewGroup -> for (i in 0 until v.childCount) {
        v.getChildAt(i)?.let { applyTint(it, thumb, track) }
      }
    }
  }

  /**
   * 判断一行是不是 PreferenceCategory 的标题喵。
   *
   * 做法：递归数 TextView 个数 + 检查是否有 summary 样式。
   * 普通 Preference 行有"标题 + 副标题"两个 TextView，
   * 分类标题只有一个，这是最稳定的区别喵。
   */
  private fun isCategoryHeader(view: View): Boolean {
    val texts = ArrayList<android.widget.TextView>()
    collectTextViews(view, texts)
    // 只有 1 个 TextView → 分类标题喵
    if (texts.size <= 1) return true
    // 有 2 个以上但第二个是空的，也算标题喵
    val second = texts.getOrNull(1)
    return second != null && second.text.isNullOrBlank() && second.visibility != View.VISIBLE
  }

  private fun collectTextViews(v: View, out: MutableList<android.widget.TextView>) {
    if (v is android.widget.TextView) out.add(v)
    if (v is ViewGroup) {
      for (i in 0 until v.childCount) {
        v.getChildAt(i)?.let { collectTextViews(it, out) }
      }
    }
  }

  /** 一张玻璃卡片：可指定是否首/末项（决定圆角方向）喵 */
  fun sectionCard(activity: Activity, first: Boolean, last: Boolean): android.graphics.drawable.Drawable {
    val r = GlassStyle.dp(activity, 18).toFloat()
    val radii = floatArrayOf(
      if (first) r else 0f, if (first) r else 0f,   // 左上 右上
      if (first) r else 0f, if (first) r else 0f,   // 右上 右下
      if (last) r else 0f, if (last) r else 0f,     // 右下 左下
      if (last) r else 0f, if (last) r else 0f,     // 左下 左上
    )

    val body = GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadii = radii
      // iOS 27 风格：卡片几乎全透，层次完全交给背后模糊与亮边喵
      colors = intArrayOf(Color.parseColor("#B3121418"), Color.parseColor("#8C0E1013"))
      orientation = GradientDrawable.Orientation.TOP_BOTTOM
    }
    val hl = GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadii = radii
      colors = intArrayOf(Color.argb(0x2E, 255, 255, 255), Color.argb(0x00, 255, 255, 255))
      orientation = GradientDrawable.Orientation.TOP_BOTTOM
    }
    val stroke = GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadii = radii
      setColor(Color.TRANSPARENT)
      setStroke(GlassStyle.dp(activity, 1), Color.parseColor("#B3121418"))
    }
    return LayerDrawable(arrayOf(body, hl, stroke))
  }

  private fun findListView(root: ViewGroup): ListView? {
    for (i in 0 until root.childCount) {
      val c = root.getChildAt(i)
      if (c is ListView) return c
      if (c is ViewGroup) findListView(c)?.let { return it }
    }
    return null
  }

  /** 把任意对话框内容包成一整块玻璃喵 */
  fun wrapDialogGlass(activity: Activity, view: View): View {
    if (!GlassStyle.enabled(activity)) return view
    val container = android.widget.FrameLayout(activity).apply {
      setPadding(GlassStyle.dp(activity, 12), GlassStyle.dp(activity, 12),
        GlassStyle.dp(activity, 12), GlassStyle.dp(activity, 12))
      background = ContextCompat.getDrawable(activity, R.drawable.bg_glass_dialog)
    }
    container.addView(
      view,
      android.widget.FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      )
    )
    return container
  }
}
