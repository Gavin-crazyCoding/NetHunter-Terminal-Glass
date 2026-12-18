package com.offsec.nhterm.dolphy

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.offsec.nhterm.tools.JellyTouch
import com.offsec.nhterm.tools.TextWrapping
import com.offsec.nhterm.tools.PanelAppearance
import com.offsec.nhterm.tools.ThemeManager

/**
 * Dolphy 移植页面的通用玻璃 UI 构建器喵。
 *
 * 把"玻璃卡片 / 分组标题 / 输入框 / 按钮 / 日志区"这些重复结构抽出来，
 * 后面每个功能页只需描述内容，不用重复画样式喵。
 *
 * 设计上完全对齐 nhterm 现有的流体玻璃：
 *   深色玻璃体 + 顶部受光 + 细亮边 + 20dp 圆角喵。
 */
object GlassUi {

  fun dp(activity: Activity, v: Int): Int =
    (v * activity.resources.displayMetrics.density).toInt()

  /** 整页骨架：标题栏 + 可滚动内容喵 */
  class Page(
    val activity: Activity,
    val root: FrameLayout,
    val content: LinearLayout,
    val titleView: TextView,
  )

  /**
   * 建一个标准页面喵。
   * @param title 标题
   * @param onBack 返回回调（默认 finish）
   */
  fun page(
    activity: Activity,
    title: String,
    onBack: (() -> Unit)? = null,
  ): Page {
    val root = FrameLayout(activity)
    // 页面背景：玻璃模式下默认完全透明（浮在屏幕上），
    // 透明度由「外观与背景 → 页面背景透明度」调节喵。
    ThemeManager.init(activity)
    PanelAppearance.init(activity)
    val isGlass = ThemeManager.isGlass()
    root.setBackgroundColor(
      if (isGlass) {
        val a = PanelAppearance.pageTintAlpha()
        Color.argb(a, 8, 12, 18)
      } else {
        androidx.core.content.ContextCompat.getColor(
          activity, com.offsec.nhterm.R.color.terminal_background,
        )
      }
    )
    if (isGlass) {
      runCatching { com.offsec.nhterm.tools.GlassStyle.enableBackgroundBlur(activity) }
    }

    val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    // ---- 标题栏喵 ----
    val header = LinearLayout(activity).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(activity, 12), dp(activity, 14), dp(activity, 16), dp(activity, 14))
    }
    val back = TextView(activity).apply {
      text = "←"
      textSize = 22f
      setTextColor(Color.WHITE)
      setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 12), dp(activity, 4))
      isClickable = true
      setOnClickListener {
        if (onBack != null) onBack() else activity.finish()
      }
    }
    JellyTouch.attach(back, 0.9f)
    val titleView = TextView(activity).apply {
      text = title
      textSize = 20f
      setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
    }
    header.addView(back)
    header.addView(titleView)

    // ---- 滚动内容喵 ----
    val scroll = ScrollView(activity).apply { clipToPadding = false }
    val content = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(
        dp(activity, 14), dp(activity, 6),
        dp(activity, 14), dp(activity, 40),
      )
    }
    scroll.addView(content)

    column.addView(header)
    column.addView(scroll, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    root.addView(column)
    activity.setContentView(root)

    return Page(activity, root, content, titleView)
  }

  /** 一张玻璃卡片喵 */
  fun card(activity: Activity): LinearLayout = LinearLayout(activity).apply {
    orientation = LinearLayout.VERTICAL
    background = glassBlock(activity)
    clipToOutline = true
  }

  /** 分组标题喵 */
  fun sectionTitle(activity: Activity, text: String): TextView =
    TextView(activity).apply {
      this.text = TextWrapping.keepWordsTogether(text)
      textSize = 12.5f
      setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(dp(activity, 6), dp(activity, 16), dp(activity, 6), dp(activity, 8))
      letterSpacing = 0.06f
    }

  /** 说明文字卡片喵 */
  fun note(activity: Activity, text: String): View {
    val c = card(activity)
    c.addView(TextView(activity).apply {
      this.text = TextWrapping.keepWordsTogether(text)
      textSize = 13f
      setTextColor(Color.parseColor("#B3FFFFFF"))
      setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 16), dp(activity, 14))
    })
    return spaced(activity, c)
  }

  /** 主操作按钮喵 */
  fun button(activity: Activity, text: String, onClick: () -> Unit): View {
    val btn = TextView(activity).apply {
      this.text = TextWrapping.keepWordsTogether(text)
      textSize = 16f
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(dp(activity, 16), dp(activity, 15), dp(activity, 16), dp(activity, 15))
      background = accentBlock(activity)
      isClickable = true
      setOnClickListener { onClick() }
    }
    JellyTouch.attach(btn, 0.98f)
    return spaced(activity, btn)
  }

  /** 次要按钮（透明玻璃）喵 */
  fun buttonGhost(activity: Activity, text: String, onClick: () -> Unit): View {
    val btn = TextView(activity).apply {
      this.text = TextWrapping.keepWordsTogether(text)
      textSize = 14.5f
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(dp(activity, 16), dp(activity, 13), dp(activity, 16), dp(activity, 13))
      background = glassBlock(activity)
      isClickable = true
      setOnClickListener { onClick() }
    }
    JellyTouch.attach(btn, 0.98f)
    return spaced(activity, btn)
  }

  /** 带标签的输入框喵 */
  fun input(
    activity: Activity,
    label: String,
    hint: String = "",
    value: String = "",
    numeric: Boolean = false,
  ): Pair<LinearLayout, EditText> {
    val wrap = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 16), dp(activity, 12))
    }
    wrap.addView(TextView(activity).apply {
      text = label
      textSize = 12f
      setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(0, 0, 0, dp(activity, 5))
    })
    val et = EditText(activity).apply {
      this.hint = hint
      setText(value)
      textSize = 14f
      setTextColor(Color.WHITE)
      setHintTextColor(Color.parseColor("#59FFFFFF"))
      inputType = if (numeric) {
        android.text.InputType.TYPE_CLASS_NUMBER
      } else {
        android.text.InputType.TYPE_CLASS_TEXT
      }
      setBackgroundColor(Color.parseColor("#1AFFFFFF"))
      setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8))
    }
    wrap.addView(et)
    return wrap to et
  }

  /** 键值展示行喵 */
  fun kv(activity: Activity, key: String, value: String): View {
    val row = LinearLayout(activity).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(dp(activity, 16), dp(activity, 9), dp(activity, 16), dp(activity, 9))
    }
    row.addView(TextView(activity).apply {
      text = key
      textSize = 12.5f
      setTextColor(Color.parseColor("#EDEFF2"))
      width = dp(activity, 88)
    })
    row.addView(TextView(activity).apply {
      text = value
      textSize = 13f
      setTextColor(Color.WHITE)
      setTextIsSelectable(true)
    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    return row
  }

  /** 日志区（等宽绿字，玻璃卡）喵 */
  fun logCard(activity: Activity, heightDp: Int = 220): Pair<View, TextView> {
    val card = card(activity)
    val tv = TextView(activity).apply {
      text = "等待操作…"
      textSize = 11.5f
      typeface = android.graphics.Typeface.MONOSPACE
      setTextColor(Color.parseColor("#A8D8B0"))
      setPadding(dp(activity, 14), dp(activity, 14), dp(activity, 14), dp(activity, 14))
      setTextIsSelectable(true)
    }
    card.addView(ScrollView(activity).apply {
      addView(tv)
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, heightDp))
    })
    return spaced(activity, card) to tv
  }

  /** 给 View 加上边距喵 */
  fun spaced(activity: Activity, v: View, top: Int = 10): View {
    v.layoutParams = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(activity, top) }
    return v
  }

  /** 一行可点击的列表项喵 */
  fun row(
    activity: Activity,
    title: String,
    subtitle: String,
    icon: String = "",
    onClick: () -> Unit,
  ): View {
    val row = LinearLayout(activity).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 14), dp(activity, 14))
      isClickable = true
      setOnClickListener { onClick() }
    }
    JellyTouch.attach(row, 0.985f)
    if (icon.isNotEmpty()) {
      row.addView(TextView(activity).apply {
        text = icon
        textSize = 17f
        gravity = Gravity.CENTER
        setPadding(dp(activity, 9), dp(activity, 7), dp(activity, 9), dp(activity, 7))
        background = GradientDrawable().apply {
          cornerRadius = dp(activity, 11).toFloat()
          setColor(Color.parseColor("#2AFFFFFF"))
        }
      })
    }
    val texts = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(activity, 14), 0, dp(activity, 8), 0)
    }
    texts.addView(TextView(activity).apply {
      text = title
      textSize = 15.5f
      setTextColor(Color.WHITE)
    })
    if (subtitle.isNotEmpty()) {
      texts.addView(TextView(activity).apply {
        text = subtitle
        textSize = 12.5f
        setTextColor(Color.parseColor("#B3FFFFFF"))
        setPadding(0, dp(activity, 2), 0, 0)
      })
    }
    row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    row.addView(TextView(activity).apply {
      text = "›"
      textSize = 20f
      setTextColor(Color.parseColor("#8CFFFFFF"))
    })
    return row
  }

  /** 分隔线喵 */
  fun divider(activity: Activity): View = View(activity).apply {
    setBackgroundColor(Color.parseColor("#14FFFFFF"))
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 1))
  }

  // ==================== 底样式喵 ====================

  /** 玻璃块喵 */
  fun glassBlock(activity: Activity): android.graphics.drawable.Drawable {
    val body = GradientDrawable().apply {
      cornerRadius = dp(activity, 20).toFloat()
      colors = intArrayOf(Color.parseColor("#B3121418"), Color.parseColor("#8C0E1013"))
      orientation = GradientDrawable.Orientation.TOP_BOTTOM
    }
    val stroke = GradientDrawable().apply {
      cornerRadius = dp(activity, 20).toFloat()
      setColor(Color.TRANSPARENT)
      setStroke(dp(activity, 1), Color.parseColor("#45FFFFFF"))
    }
    return LayerDrawable(arrayOf(body, stroke))
  }

  /** 高亮玻璃（主按钮）喵 */
  fun accentBlock(activity: Activity): android.graphics.drawable.Drawable {
    val body = GradientDrawable().apply {
      cornerRadius = dp(activity, 18).toFloat()
      colors = intArrayOf(Color.parseColor("#8C9AA0A8"), Color.parseColor("#739FA6AE"))
      orientation = GradientDrawable.Orientation.TOP_BOTTOM
    }
    val stroke = GradientDrawable().apply {
      cornerRadius = dp(activity, 18).toFloat()
      setColor(Color.TRANSPARENT)
      setStroke(dp(activity, 1), Color.parseColor("#80FFFFFF"))
    }
    return LayerDrawable(arrayOf(body, stroke))
  }
}
