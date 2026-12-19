package com.offsec.nhterm.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.offsec.nhterm.tools.JellyTouch

/**
 * AI 回复里的代码块渲染喵。
 *
 * 目标喵：
 *   1. 代码块（```lang ... ```）用**特殊样式框起来**——深色底、细边框、圆角、等宽字喵；
 *   2. 代码块右上角提供**一键复制**按钮，点了直接进剪贴板喵；
 *   3. 普通文字保持原有的气泡样式喵。
 *
 * 实现喵：
 *   - 把回复按 ``` 拆成「普通文本」与「代码块」片段喵。
 *   - 普通文本放一个 TextView；代码块放一个「容器（LinearLayout）+ 内嵌 TextView」，
 *     容器深色圆角 + 边框，语言标签 + 复制按钮在顶部喵。
 */
object AiCodeBlock {

  /** 是否处于玻璃模式喵（每块气泡实时取，切换主题后下次渲染生效）喵 */
  private fun glass(context: Context): Boolean {
    com.offsec.nhterm.tools.ThemeManager.init(context)
    return com.offsec.nhterm.tools.ThemeManager.isGlass()
  }

  /** 气泡底：玻璃模式用极薄半透明 + 细亮边，和侧边栏卡片同源喵 */
  private fun bubbleBg(context: Context, fromUser: Boolean): GradientDrawable {
    return if (glass(context)) {
      GradientDrawable().apply {
        setColor(if (fromUser) Color.parseColor("#335B8FD6") else Color.parseColor("#1FFFFFFF"))
        cornerRadius = dp(context, AiDesign.RADIUS_MD).toFloat()
        setStroke(dp(context, 1), Color.parseColor("#2EFFFFFF"))
      }
    } else {
      GradientDrawable().apply {
        setColor(if (fromUser) Color.parseColor(AiDesign.ACCENT_SOFT)
        else Color.parseColor(AiDesign.SURFACE_ALT))
        cornerRadius = dp(context, AiDesign.RADIUS_MD).toFloat()
      }
    }
  }

  /** 一个片段喵：text 为空表示纯代码块喵 */
  data class Piece(
    val text: String,
    val code: String? = null,
    val lang: String = "",
  )

  /** 把一段 AI 回复拆成文本/代码片段喵（容错：没闭合的 ``` 也算代码块） */
  fun split(markdown: String): List<Piece> {
    if (!markdown.contains("```")) {
      return listOf(Piece(markdown))
    }
    val out = ArrayList<Piece>()
    var i = 0
    val sb = StringBuilder()
    while (i < markdown.length) {
      val start = markdown.indexOf("```", i)
      if (start < 0) {
        sb.append(markdown, i, markdown.length)
        break
      }
      // 先把前面普通文本收掉喵
      if (start > i) sb.append(markdown, i, start)
      // 找语言标签喵（``` 后到第一个换行）
      val nl = markdown.indexOf('\n', start + 3)
      val lang = if (nl < 0 || nl - (start + 3) > 24) "" else markdown.substring(start + 3, nl).trim()
      val codeStart = if (nl < 0) start + 3 else nl + 1
      val end = markdown.indexOf("```", codeStart)
      val codeEnd = if (end < 0) markdown.length else end
      if (sb.isNotEmpty()) {
        out.add(Piece(sb.toString()))
        sb.setLength(0)
      }
      if (codeEnd > codeStart) {
        out.add(Piece(text = "", code = markdown.substring(codeStart, codeEnd), lang = lang))
      }
      i = if (end < 0) markdown.length else end + 3
      // 跳过紧跟的换行喵
      if (i < markdown.length && markdown[i] == '\n') i++
    }
    if (sb.isNotEmpty()) out.add(Piece(sb.toString()))
    if (out.isEmpty()) out.add(Piece(markdown))
    return out
  }

  /**
   * 把 AI 回复渲染进容器喵。
   *
   * @param chatBox 聊天气泡容器（LinearLayout）
   * @param text 原始 markdown
   * @param fromUser true 代表用户气泡（不做代码块拆分）
   * @param maxWidth 气泡最大宽度（px）
   */
  fun render(
    context: Context,
    chatBox: LinearLayout,
    text: String,
    fromUser: Boolean,
    maxWidth: Int,
  ): View {
    // 用户气泡原样显示喵
    if (fromUser || !text.contains("```")) {
      return renderPlain(context, chatBox, text, fromUser, maxWidth)
    }

    val column = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
      ).apply {
        topMargin = dp(context, 2)
        bottomMargin = dp(context, 2)
        gravity = Gravity.START
      }
      // 气泡底色（跟原来一致；玻璃模式换半透明）喵
      background = bubbleBg(context, fromUser = false)
      setPadding(dp(context, AiDesign.SPACE_SM), dp(context, AiDesign.SPACE_SM),
        dp(context, AiDesign.SPACE_SM), dp(context, AiDesign.SPACE_SM))
    }

    val pieces = split(text)
    for (p in pieces) {
      if (p.code != null) {
        column.addView(codeBlockView(context, p.code, p.lang))
      } else if (p.text.isNotBlank()) {
        column.addView(plainTextView(context, p.text, maxWidth))
      }
    }
    chatBox.addView(column)
    return column
  }

  private fun renderPlain(
    context: Context,
    chatBox: LinearLayout,
    text: String,
    fromUser: Boolean,
    maxWidth: Int,
  ): View {
    val tv = TextView(context).apply {
      this.text = text
      textSize = 14f
      setTextColor(if (fromUser) Color.WHITE else Color.parseColor(AiDesign.TEXT_PRIMARY))
      setTextIsSelectable(true)
      setLineSpacing(dp(context, 2).toFloat(), 1f)
      background = bubbleBg(context, fromUser)
      setPadding(dp(context, AiDesign.SPACE_MD), dp(context, AiDesign.SPACE_SM),
        dp(context, AiDesign.SPACE_MD), dp(context, AiDesign.SPACE_SM))
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
      ).apply {
        topMargin = dp(context, 4)
        bottomMargin = dp(context, 4)
        gravity = if (fromUser) Gravity.END else Gravity.START
      }
    }
    chatBox.addView(tv)
    return tv
  }

  private fun plainTextView(context: Context, text: String, maxWidth: Int): TextView {
    return TextView(context).apply {
      this.text = text
      textSize = 14f
      setTextColor(Color.parseColor(AiDesign.TEXT_PRIMARY))
      setTextIsSelectable(true)
      setLineSpacing(dp(context, 2).toFloat(), 1f)
      setPadding(0, dp(context, 4), 0, dp(context, 4))
    }
  }

  /** 代码块视图喵：深色底 + 边框 + 圆角 + 语言标签 + 复制按钮 */
  private fun codeBlockView(context: Context, code: String, lang: String): View {
    val column = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
      ).apply { topMargin = dp(context, 4); bottomMargin = dp(context, 4) }
      background = GradientDrawable().apply {
        setColor(Color.parseColor("#0B1116"))
        cornerRadius = dp(context, AiDesign.RADIUS_SM).toFloat()
        setStroke(dp(context, 1), Color.parseColor("#2A3A46"))
      }
      setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 10))
    }

    // 顶栏：语言标签 + 复制按钮喵
    val bar = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }
    val label = TextView(context).apply {
      text = if (lang.isBlank()) "代码" else lang
      textSize = 11f
      setTextColor(Color.parseColor(AiDesign.TEXT_MUTED))
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }
    val copy = TextView(context).apply {
      text = " 复制 "
      textSize = 12f
      setTextColor(Color.parseColor("#9FD8FF"))
      setTypeface(typeface, Typeface.BOLD)
      background = GradientDrawable().apply {
        setColor(Color.parseColor("#1A3A52"))
        cornerRadius = dp(context, 6).toFloat()
        setStroke(dp(context, 1), Color.parseColor("#3A5A72"))
      }
      setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3))
      isClickable = true
      setOnClickListener {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("code", code))
        Toast.makeText(context, "代码已复制", Toast.LENGTH_SHORT).show()
      }
    }
    JellyTouch.attach(copy, 0.94f)
    bar.addView(label)
    bar.addView(copy)
    column.addView(bar)

    // 代码正文喵：等宽字体，横向可滚动（长行不折行）喵
    val horizontal = android.widget.HorizontalScrollView(context).apply {
      isHorizontalScrollBarEnabled = false
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
      )
    }
    val codeView = TextView(context).apply {
      text = code.trimEnd()
      textSize = 12.5f
      setTextColor(Color.parseColor("#DCE6EC"))
      typeface = Typeface.MONOSPACE
      setTextIsSelectable(true)
      setLineSpacing(dp(context, 2).toFloat(), 1f)
      setPadding(0, dp(context, 6), 0, 0)
    }
    horizontal.addView(codeView)
    column.addView(horizontal)
    return column
  }

  private fun dp(context: Context, v: Int): Int =
    (v * context.resources.displayMetrics.density + 0.5f).toInt()
}
