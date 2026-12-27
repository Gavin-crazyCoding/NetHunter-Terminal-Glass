package com.offsec.nhterm.tools

import android.annotation.SuppressLint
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
import android.widget.Toast
import com.offsec.nhterm.R

/**
 * 双击屏幕弹出的半屏果冻快捷命令菜单喵。
 *
 * 特性喵：
 *   - 只挂在当前 Activity 的 decorView 上，不跨 App 悬浮喵
 *   - 覆盖屏幕下半屏，背景透明区域点击即关闭喵
 *   - 果冻质感：半透明渐变 + 顶部厚高光 + 内描边 + 圆角 + JellyTouch 按压回弹喵
 *   - 命令直接读写 NhStore 的自定义命令（NhModels.CustomCommand）喵
 *   - 点某条命令 → 直接写入当前终端会话并执行（带换行），然后自动收起菜单喵
 *   - 支持新增 / 长按编辑或删除 / 保存后立即生效喵
 */
class QuickCommandOverlay(
  private val activity: android.app.Activity,
  private val onExecute: (String) -> Unit,
) {

  private var rootOverlay: FrameLayout? = null

  val isShowing: Boolean get() = rootOverlay != null

  private fun dp(v: Int): Int =
    (v * activity.resources.displayMetrics.density + 0.5f).toInt()

  fun toggle() {
    if (isShowing) dismiss() else show()
  }

  @SuppressLint("ClickableViewAccessibility")
  fun show() {
    if (isShowing) return
    val decor = activity.window?.decorView as? FrameLayout ?: return

    val screenH = activity.resources.displayMetrics.heightPixels
    val panelH = (screenH * 0.5).toInt()

    // 最外层：全屏透明容器，点外部关闭喵
    val container = FrameLayout(activity).apply {
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
      setBackgroundColor(Color.parseColor("#33000000"))
      isClickable = true
      setOnClickListener { dismiss() }
    }

    // 主体：下半屏果冻面板喵
    val panel = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, panelH, Gravity.BOTTOM)
      background = jellyPanelBg()
      setPadding(dp(16), dp(14), dp(16), dp(14))
      // 消费点击，避免穿透到外层关闭喵
      setOnClickListener { }
    }

    // ---- 标题栏喵 ----
    val header = LinearLayout(activity).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }
    header.addView(TextView(activity).apply {
      text = "快捷命令"
      textSize = 17f
      setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    header.addView(ghostButton("＋ 添加") { showEditDialog(null) })
    header.addView(TextView(activity).apply {
      text = "✕"
      textSize = 16f
      setTextColor(Color.parseColor("#CCFFFFFF"))
      gravity = Gravity.CENTER
      setPadding(dp(14), dp(8), dp(8), dp(8))
      background = chipBg(false)
      JellyTouch.attach(this, 0.9f)
      setOnClickListener { dismiss() }
    })
    panel.addView(header)

    // 提示行喵
    panel.addView(TextView(activity).apply {
      text = "点一下直接输入并执行 · 长按编辑或删除"
      textSize = 11.5f
      setTextColor(Color.parseColor("#B3FFFFFF"))
      setPadding(0, dp(4), 0, dp(8))
    })

    // ---- 命令网格 / 列表喵 ----
    val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    val scroll = ScrollView(activity).apply {
      addView(box)
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
      isFillViewport = true
    }
    panel.addView(scroll)

    container.addView(panel)
    decor.addView(container)
    rootOverlay = container

    // 入场果冻动画喵
    panel.translationY = panelH.toFloat()
    panel.animate().translationY(0f).setDuration(260)
      .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()

    // 列表点击回调通过闭包刷新喵
    refreshList(box)
  }

  private var listBoxRef: LinearLayout? = null

  private fun refreshList(box: LinearLayout) {
    listBoxRef = box
    box.removeAllViews()
    val list = NhStore.loadCommands(activity)
    if (list.isEmpty()) {
      box.addView(TextView(activity).apply {
        text = "还没有快捷命令，点右上角「＋ 添加」加一条吧"
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(Color.parseColor("#B3FFFFFF"))
        setPadding(0, dp(32), 0, dp(32))
      })
      return
    }

    // 两列网格排布，像一块块果冻喵
    var rowLayout: LinearLayout? = null
    list.forEachIndexed { index, c ->
      if (index % 2 == 0) {
        val r = LinearLayout(activity).apply {
          orientation = LinearLayout.HORIZONTAL
          layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        box.addView(r)
        rowLayout = r
      }
      val card = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        background = chipBg(true)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        isClickable = true
        JellyTouch.attach(this, 0.94f)
        setOnClickListener {
          val cmd = c.command
          if (cmd.isNotBlank()) {
            dismiss()
            onExecute(cmd)
          }
        }
        setOnLongClickListener {
          showLongPressDialog(c)
          true
        }
      }
      card.addView(TextView(activity).apply {
        text = c.command
        textSize = 13.5f
        setTextColor(Color.WHITE)
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
      })
      val tag = if (c.isKali) "Kali" else "Android"
      card.addView(TextView(activity).apply {
        text = tag
        textSize = 10.5f
        setTextColor(Color.parseColor("#A6FFFFFF"))
        setPadding(0, dp(4), 0, 0)
      })
      rowLayout?.addView(card, LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
        setMargins(dp(4), dp(4), dp(4), dp(4))
      })
    }
    // 奇数时补空格保持对齐喵
    if (list.size % 2 == 1) {
      rowLayout?.addView(View(activity), LinearLayout.LayoutParams(
        0, 1, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
    }
  }

  private fun showLongPressDialog(c: CustomCommand) {
    android.app.AlertDialog.Builder(activity)
      .setTitle(c.command.take(40))
      .setItems(arrayOf("编辑", "删除")) { _, which ->
        if (which == 0) showEditDialog(c)
        else {
          val all = NhStore.loadCommands(activity).toMutableList()
          all.removeAll { (it.id == c.id && it.id != 0L) || (it.command == c.command) }
          NhStore.saveCommands(activity, all)
          listBoxRef?.let { refreshList(it) }
          Toast.makeText(activity, "已删除", Toast.LENGTH_SHORT).show()
        }
      }
      .show()
  }

  private fun showEditDialog(existing: CustomCommand?) {
    val container = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(20), dp(12), dp(20), 0)
    }
    val etCmd = EditText(activity).apply {
      hint = "命令，例如：ls -la /sdcard"
      setText(existing?.command ?: "")
      setSingleLine(false)
      minLines = 1
      maxLines = 4
    }
    container.addView(etCmd)

    val row = LinearLayout(activity).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(0, dp(8), 0, 0)
    }
    val cbKali = android.widget.CheckBox(activity).apply {
      text = "在 Kali 终端执行"
      isChecked = existing?.isKali ?: true
    }
    val cbRoot = android.widget.CheckBox(activity).apply {
      text = "Root"
      isChecked = existing?.execAsRoot ?: false
    }
    row.addView(cbKali, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    row.addView(cbRoot)
    container.addView(row)

    android.app.AlertDialog.Builder(activity)
      .setTitle(if (existing == null) "添加快捷命令" else "编辑快捷命令")
      .setView(container)
      .setPositiveButton("保存") { _, _ ->
        val text = etCmd.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
          Toast.makeText(activity, "命令不能为空", Toast.LENGTH_SHORT).show()
          return@setPositiveButton
        }
        val list = NhStore.loadCommands(activity)
        if (existing != null) {
          existing.command = text
          existing.sendTo = if (cbKali.isChecked) "kali" else "android"
          existing.execAsRoot = cbRoot.isChecked
          NhStore.saveCommands(activity, list)
        } else {
          val newId = (list.maxOfOrNull { it.id } ?: 0L) + 1L
          list.add(CustomCommand(
            id = newId,
            command = text,
            sendTo = if (cbKali.isChecked) "kali" else "android",
            execAsRoot = cbRoot.isChecked,
          ))
          NhStore.saveCommands(activity, list)
        }
        listBoxRef?.let { refreshList(it) }
        Toast.makeText(activity, "已保存", Toast.LENGTH_SHORT).show()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  fun dismiss() {
    val r = rootOverlay ?: return
    runCatching { (r.parent as? ViewGroup)?.removeView(r) }
    rootOverlay = null
    listBoxRef = null
  }

  // ==================== 果冻样式喵 ====================

  /** 面板底：半透果冻渐变 + 顶部受光 + 细亮边喵 */
  private fun jellyPanelBg(): LayerDrawable {
    val r = dp(24).toFloat()
    return LayerDrawable(arrayOf(
      GradientDrawable().apply {
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        colors = intArrayOf(Color.parseColor("#E6262F3D"), Color.parseColor("#F2141A24"))
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
      },
      // 顶部厚高光喵
      GradientDrawable().apply {
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        colors = intArrayOf(Color.parseColor("#3DFFFFFF"), Color.parseColor("#00FFFFFF"))
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
      },
      GradientDrawable().apply {
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        setColor(Color.TRANSPARENT)
        setStroke(dp(1), Color.parseColor("#40FFFFFF"))
      },
    ))
  }

  /** 果冻 chip 背景喵 */
  private fun chipBg(strong: Boolean): LayerDrawable {
    val r = dp(16).toFloat()
    return LayerDrawable(arrayOf(
      GradientDrawable().apply {
        cornerRadius = r
        colors = intArrayOf(
          Color.parseColor(if (strong) "#38FFFFFF" else "#26FFFFFF"),
          Color.parseColor(if (strong) "#1AFFFFFF" else "#12FFFFFF"),
        )
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
      },
      GradientDrawable().apply {
        cornerRadius = r
        colors = intArrayOf(Color.parseColor("#30FFFFFF"), Color.parseColor("#00FFFFFF"))
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
      },
      GradientDrawable().apply {
        cornerRadius = r
        setColor(Color.TRANSPARENT)
        setStroke(dp(1), Color.parseColor("#3DFFFFFF"))
      },
    ))
  }

  private fun ghostButton(label: String, onClick: () -> Unit): TextView =
    TextView(activity).apply {
      text = label
      textSize = 13f
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(dp(14), dp(8), dp(14), dp(8))
      background = chipBg(false)
      JellyTouch.attach(this, 0.9f)
      setOnClickListener { onClick() }
    }
}
