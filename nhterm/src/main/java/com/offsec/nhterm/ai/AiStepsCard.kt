package com.offsec.nhterm.ai

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Agent 执行步骤卡喵。
 *
 * 为什么需要喵：
 *   主人的要求是「每执行一个过程，它都应该体现出来」——
 *   所以每调一次工具，就在对话流里真的画一行：
 *     ■ 第 1 轮 · 思考完成
 *     ▌ chroot_status  运行中…
 *     ■ chroot_status  完成
 *     ■ 第 2 轮 · 回答中
 *   而不是只在顶部状态栏闪一下（那个一换就没了）喵。
 *
 * 设计喵：
 *   - 由 AiAssistantOverlay 持有一个 AiStepsCard 实例，用 appendLine() 增量追加喵
 *   - 面板收起重开时，用 liveTools 记录重建整张卡喵
 */
class AiStepsCard private constructor(
  val root: LinearLayout,
  private val lines: LinearLayout,
) {

  /** 追加一行步骤喵 */
  fun appendLine(text: String, color: String = AiDesign.TEXT_SECOND, bold: Boolean = false) {
    val tv = TextView(root.context).apply {
      this.text = text
      textSize = 11.5f
      typeface = AiDesign.monoFont()
      setTextColor(Color.parseColor(color))
      if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
      setPadding(0, dp(root.context, 1), 0, dp(root.context, 1))
      setLineSpacing(0f, 1.05f)
    }
    lines.addView(tv)
  }

  /** 清空喵 */
  fun clear() {
    lines.removeAllViews()
  }

  /** 行数喵 */
  fun lineCount(): Int = lines.childCount

  /** 最后一行改文字（用于「运行中…」→「完成」原地替换）喵 */
  fun replaceLast(text: String, color: String) {
    val last = lines.getChildAt(lines.childCount - 1) as? TextView ?: return
    last.text = text
    last.setTextColor(Color.parseColor(color))
  }

  /**
   * 如果最后一行是关于某个工具的「运行中…」，原地改成结果喵。
   * @return 是否替换成功
   */
  fun replaceLastIfStarts(toolName: String, text: String, color: String): Boolean {
    if (lines.childCount == 0) return false
    val last = lines.getChildAt(lines.childCount - 1) as? TextView ?: return false
    val cur = last.text?.toString() ?: return false
    if (cur.startsWith("▌ $toolName")) {
      last.text = text
      last.setTextColor(Color.parseColor(color))
      return true
    }
    return false
  }

  companion object {
    /** 建一张新的步骤卡喵 */
    fun create(context: Context): AiStepsCard {
      val lines = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
      com.offsec.nhterm.tools.ThemeManager.init(context)
      val glass = com.offsec.nhterm.tools.ThemeManager.isGlass()
      val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
          setColor(Color.parseColor(if (glass) "#14FFFFFF" else AiDesign.SURFACE))
          cornerRadius = dp(context, AiDesign.RADIUS_SM).toFloat()
          setStroke(dp(context, 1), Color.parseColor(if (glass) "#26FFFFFF" else AiDesign.BORDER))
        }
        setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6))
        addView(lines)
        layoutParams = LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.MATCH_PARENT,
          LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
          topMargin = dp(context, 4)
          bottomMargin = dp(context, 4)
        }
      }
      return AiStepsCard(root, lines)
    }

    /**
     * 从 liveTools 记录重建整张步骤卡喵（面板收起后重开用）喵。
     * liveTools 里的字符串形如 "round:2" / "tool:chroot_status:start" / "tool:chroot_status:done"
     */
    fun build(context: Context, events: List<String>): AiStepsCard {
      val card = create(context)
      for (e in events) {
        val p = e.split(":", limit = 3)
        when {
          p[0] == "round" && p.size >= 2 ->
            card.appendLine("■ 第 ${p[1]} 轮", AiDesign.STATUS_OK, bold = true)
          p[0] == "think" && p.size >= 2 ->
            card.appendLine("  ${p[1]}", AiDesign.TEXT_MUTED)
          p[0] == "tool" && p.size >= 3 && p[2] == "start" ->
            card.appendLine("▌ ${p[1]}  运行中…", AiDesign.ACCENT)
          p[0] == "tool" && p.size >= 3 && p[2] == "ok" ->
            card.appendLine("■ ${p[1]}  完成", AiDesign.STATUS_OK)
          p[0] == "tool" && p.size >= 3 && p[2] == "fail" ->
            card.appendLine("■ ${p[1]}  失败", AiDesign.STATUS_ERR)
          p[0] == "done" && p.size >= 2 ->
            card.appendLine("■ ${p[1]}", AiDesign.TEXT_SECOND)
        }
      }
      return card
    }

    private fun dp(context: Context, v: Int): Int =
      (v * context.resources.displayMetrics.density + 0.5f).toInt()
  }
}
