package com.offsec.nhterm.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.offsec.nhterm.tools.JellyTouch
import org.json.JSONArray

/**
 * 全局 AI 助手面板喵。
 *
 * 形态喵：
 *   一个**悬浮球**贴在屏幕边缘，点开变成底部聊天面板喵。
 *   它不属于任何一个 Activity，而是挂在 WindowManager 上 ——
 *   这样**在任何页面**都能唤起，符合「所有地方都要有 AI 接口」的要求喵。
 *
 * 交互喵：
 *   - 悬浮球可拖动，松手吸附到左右边缘喵
 *   - 点开 → 面板升起，带对话历史喵
 *   - 面板里能看到 Agent 正在调哪个工具喵
 */
class AiAssistantOverlay(private val context: Context) {

  private val wm = context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
  private var ballView: View? = null
  private var panelView: View? = null

  /** 面板的宿主容器：WindowManager 挂载时为 null，Activity 内嵌时为那层容器喵 */
  private var panelHost: ViewGroup? = null
  private var ballParams: android.view.WindowManager.LayoutParams? = null

  /** 悬浮球上次的位置喵：面板开合会隐藏/重建球，位置必须接着用喵 */
  private var lastBallX = -1
  private var lastBallY = -1

  private lateinit var chatScroll: ScrollView
  private lateinit var chatBox: LinearLayout
  private lateinit var input: EditText
  private lateinit var statusLine: TextView

  /** 面板内的历史列表区（与对话区互斥显示）喵 */
  private var historyScroll: ScrollView? = null
  private var historyBox: LinearLayout? = null
  private var inputRowView: View? = null
  private var historyButton: TextView? = null
  private var historyVisible = false

  /** 输入法高度（屏幕坐标，悬浮窗模式下用来把面板顶到键盘上方）喵 */
  private var imeHeightAbs = 0

  /** 导航栏高度（屏幕坐标）喵 */
  private var navHeightAbs = 0

  private var agent: AiAgent? = null
  private var executor: AgentToolExecutor? = null

  /** 当前会话 id —— 默认就是上一次聊的那个喵 */
  private var currentSessionId: String = ""

  /** 当前会话标题喵 */
  private var currentTitle: String = ""

  /** 会话代次：切会话时自增，让旧会话的异步回调失效喵 */
  private var generation = 0

  /** 是否正在生成（防止重复发送 + 显示状态）喵 */
  private var busy = false

  /** 正在生成的回复气泡（面板收起再打开时要补回来）喵 */
  private var busyBubble: View? = null

  /** 生成中已累积的文本喵 */
  private var busyText: StringBuilder? = null

  /** 生成中已累积的思考过程喵（可选显示）喵 */
  private var busyReasoning: StringBuilder? = null

  /** 草稿喵：输入框里没发出去的文字，收起/重开面板不能丢喵 */
  private var draft: String = ""

  /** 是否在输入框里回填草稿（避免程序 setText 触发的 watcher 把草稿清空）喵 */
  private var restoringDraft = false

  /** 本轮正在执行的工具链记录（面板重开时能补画出来）喵 */
  private val liveTools = ArrayList<String>()

  /** 是否已请求取消喵 */
  private var cancelRequested = false

  /** 当前这一轮的步骤卡（工具执行过程可视化）喵 */
  private var stepsCard: AiStepsCard? = null

  /** 发送按钮引用（busy 时变成「停止」）喵 */
  private lateinit var sendButton: TextView

  /** 默认占位标题 —— 和它相同才说明还没起过名字喵 */
  private val DEFAULT_TITLE = "新对话"

  /** 生成中的动画 timer 喵 */
  private var busyHandler: android.os.Handler? = null
  private var busyTicker: Runnable? = null
  private var busyDots = 0

  /** 当前是否展开喵 */
  var isOpen = false
    private set

  /** 由宿主注入：打开某个页面喵 */
  var navigate: ((String) -> Boolean)? = null

  /** 由宿主注入：当前 Activity —— 对话框必须用 Activity Context，否则 BadTokenException 喵 */
  var activityProvider: (() -> android.app.Activity?)? = null

  // ==================== 悬浮球喵 ====================

  @SuppressLint("ClickableViewAccessibility")
  fun showBall() {
    if (ballView != null) return

    // 与侧边栏工具箱按钮同款喵：
    //   56dp 圆角方块 + bg_fab_jelly 果冻玻璃（无色透明渐变 + 白描边）
    //   + 图标 tint glass_on_surface + 15dp 内边距 + elevation 6dp喵
    val size = dp(56)
    val ball = android.widget.ImageView(context).apply {
      setImageResource(com.offsec.nhterm.R.drawable.ic_ai_ball)
      setColorFilter(androidx.core.content.ContextCompat.getColor(
        context, com.offsec.nhterm.R.color.glass_on_surface))
      background = androidx.core.content.ContextCompat.getDrawable(
        context, com.offsec.nhterm.R.drawable.bg_fab_jelly)
      val p = dp(15)
      setPadding(p, p, p, p)
      elevation = dp(6).toFloat()
      scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
    }

    val lp = android.view.WindowManager.LayoutParams(
      size, size,
      if (android.os.Build.VERSION.SDK_INT >= 26)
        android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      else
        @Suppress("DEPRECATION") android.view.WindowManager.LayoutParams.TYPE_PHONE,
      android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
      android.graphics.PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = if (lastBallX >= 0) lastBallX else dp(12)
      y = if (lastBallY >= 0) lastBallY else dp(240)
    }

    // 拖动 + 点击喵
    var downX = 0f
    var downY = 0f
    var startX = 0
    var startY = 0
    var moved = false

    ball.setOnTouchListener { _, ev ->
      when (ev.action) {
        MotionEvent.ACTION_DOWN -> {
          downX = ev.rawX; downY = ev.rawY
          startX = lp.x; startY = lp.y
          moved = false
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (ev.rawX - downX).toInt()
          val dy = (ev.rawY - downY).toInt()
          if (kotlin.math.abs(dx) > dp(6) || kotlin.math.abs(dy) > dp(6)) moved = true
          lp.x = startX + dx
          lp.y = startY + dy
          lastBallX = lp.x
          lastBallY = lp.y
          runCatching { wm.updateViewLayout(ball, lp) }
          true
        }
        MotionEvent.ACTION_UP -> {
          if (!moved) {
            openPanel()
          } else {
            // 吸附到左右边缘喵
            val screenW = context.resources.displayMetrics.widthPixels
            lp.x = if (ev.rawX < screenW / 2) dp(12) else screenW - size - dp(12)
            lastBallX = lp.x
            lastBallY = lp.y
            runCatching { wm.updateViewLayout(ball, lp) }
          }
          true
        }
        else -> false
      }
    }

    runCatching { wm.addView(ball, lp) }
    ballView = ball
    ballParams = lp
  }

  /** 面板挂载诊断喵 */
  private fun diagPanel(msg: String) {
    runCatching {
      val ctx = activityProvider?.invoke() ?: return@runCatching
      java.io.File(ctx.filesDir, "ai_overlay.log").appendText(
        "${System.currentTimeMillis()} $msg\n"
      )
    }
    android.util.Log.i("AiAssistantOverlay", msg)
  }

  /** 确保球已经在屏幕上（被隐藏过就补回来）喵 */
  fun ensureBall() {
    if (ballView == null) showBall()
  }

  fun hideBall() {
    ballParams?.let {
      lastBallX = it.x
      lastBallY = it.y
    }
    ballView?.let { runCatching { wm.removeView(it) } }
    ballView = null
  }

  // ==================== 面板喵 ====================

  private fun openPanel() {
    if (panelView != null) return

    val screenH = context.resources.displayMetrics.heightPixels
    val panelH = (screenH * 0.72).toInt()

    // 流体玻璃喵：和侧边栏同一套材质（GlassBackdrop 抓背景 + 模糊 + 折射 + 高光）喵
    com.offsec.nhterm.tools.ThemeManager.init(context)
    val glass = com.offsec.nhterm.tools.ThemeManager.isGlass()
    val root = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      if (!glass) {
        background = GradientDrawable().apply {
          setColor(Color.parseColor("#F2" + AiDesign.BG_DEEP.removePrefix("#")))
          cornerRadii = floatArrayOf(
            dp(AiDesign.RADIUS_PANEL).toFloat(), dp(AiDesign.RADIUS_PANEL).toFloat(), dp(AiDesign.RADIUS_PANEL).toFloat(), dp(AiDesign.RADIUS_PANEL).toFloat(),
            0f, 0f, 0f, 0f
          )
        }
      }
      setPadding(dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_SM))
    }

    // ---- 标题栏喵 ----
    val header = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }
    header.addView(TextView(context).apply {
      text = "AI Agent"
      textSize = 16f
      setTextColor(
        if (glass) androidx.core.content.ContextCompat.getColor(context, com.offsec.nhterm.R.color.glass_on_surface)
        else Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    // 历史按钮：点开在面板内显示会话列表喵
    val hb = iconButton("历史对话") { toggleHistory() }
    historyButton = hb
    header.addView(hb)
    // 新建喵
    header.addView(iconButton("新对话") { newChat() })
    // 设置喵
    header.addView(iconButton("设置") {
      runCatching { context.startActivity(Intent(context, AiSettingsActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }) }
    })
    // 收起喵
    header.addView(iconButton("收起") { closePanel() })
    root.addView(header)

    // ---- 状态行（显示正在调什么工具）喵 ----
    statusLine = TextView(context).apply {
      typeface = AiDesign.monoFont()
      text = ""
      textSize = 11.5f
      setTextColor(
        if (glass) androidx.core.content.ContextCompat.getColor(context, com.offsec.nhterm.R.color.glass_on_surface_muted)
        else Color.parseColor(AiDesign.TEXT_SECOND))
      setPadding(0, dp(AiDesign.SPACE_SM), 0, dp(AiDesign.SPACE_TIGHT))
    }
    root.addView(statusLine)

    // ---- 历史列表区（与对话区互斥显示）喵 ----
    historyVisible = false
    historyBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    historyScroll = ScrollView(context).apply {
      addView(historyBox)
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
      isFillViewport = true
      visibility = View.GONE
    }
    root.addView(historyScroll)

    // ---- 对话区喵 ----
    chatBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    chatScroll = ScrollView(context).apply {
      addView(chatBox)
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
      isFillViewport = true
    }
    root.addView(chatScroll)

    // ---- 输入区喵 ----
    val inputRow = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(0, dp(AiDesign.SPACE_SM), 0, 0)
    }
    input = EditText(context).apply {
      hint = context.getString(com.offsec.nhterm.R.string.ai_chat_hint)
      textSize = 14f
      setTextColor(
        if (glass) androidx.core.content.ContextCompat.getColor(context, com.offsec.nhterm.R.color.glass_on_surface)
        else Color.WHITE)
      setHintTextColor(
        if (glass) androidx.core.content.ContextCompat.getColor(context, com.offsec.nhterm.R.color.glass_on_surface_muted)
        else Color.parseColor(AiDesign.TEXT_MUTED))
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
      maxLines = 4
      if (glass) {
        // 和侧边栏未选中 chip 同款：极薄玻璃 + 细亮边喵
        background = androidx.core.content.ContextCompat.getDrawable(
          context, com.offsec.nhterm.R.drawable.bg_chip_unselected)
      } else {
        background = GradientDrawable().apply {
          setColor(Color.parseColor(AiDesign.SURFACE_ALT))
          cornerRadius = dp(AiDesign.RADIUS_MD).toFloat()
          setStroke(dp(1), Color.parseColor(AiDesign.BORDER))
        }
      }
      setPadding(dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_SM))
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    // 草稿实时落盘喵：输入就存，哪怕面板被杀掉也能恢复喵
    input.addTextChangedListener(object : android.text.TextWatcher {
      override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
      override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        if (!restoringDraft) {
          draft = s?.toString().orEmpty()
          saveDraft()
        }
      }
      override fun afterTextChanged(s: android.text.Editable?) {}
    })
    inputRow.addView(input)
    sendButton = iconButton("发送") { sendCurrent() }
    inputRow.addView(sendButton)
    root.addView(inputRow)
    inputRowView = inputRow

    val lp = android.view.WindowManager.LayoutParams(
      android.view.WindowManager.LayoutParams.MATCH_PARENT,
      panelH,
      if (android.os.Build.VERSION.SDK_INT >= 26)
        android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      else
        @Suppress("DEPRECATION") android.view.WindowManager.LayoutParams.TYPE_PHONE,
      android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
      android.graphics.PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.BOTTOM
      y = dp(12)
      x = dp(8)
      width = context.resources.displayMetrics.widthPixels - dp(16)
      // 关键喵：默认 fitTypes 含 IME，系统会把窗口"夹"在键盘上方但 View 仍按请求高度排版，
      // 结果输入框被顶到键盘后面；这里关掉系统自动 fit，改由我们自己监听 ime inset 抬高喵
      if (android.os.Build.VERSION.SDK_INT >= 30) {
        fitInsetsTypes = 0
      }
    }

    // 优先用 WindowManager（真正的悬浮，可跨页面）喵；
    // 没有悬浮窗权限时降级挂到当前 Activity 里 —— 这样即使一直不授权，
    // 用户从工具箱也能打开 Agent 喵（防呆路径）喵。
    val act = activityProvider?.invoke()
    // 玻璃底必须在面板上屏前抓，否则会把面板自己抓进背景喵
    if (glass) applyGlassBackdrop(act, root, panelH, glass)
    val attached = runCatching { wm.addView(root, lp); true }.getOrDefault(false)

    if (!attached && act != null) {
      val decor = act.window?.decorView as? ViewGroup
      if (decor != null) {
        // 关键喵：**不要套全屏容器**。
        // 之前用 MATCH_PARENT 的 FrameLayout 当宿主，虽然设了不可点击，
        // 但它铺满整屏盖在 Activity 内容上，用户点上面任何东西都可能被它吃掉，
        // 表现就是「助手面板挡住会话列表、点不着」喵。
        // 现在直接把面板本身贴到底部，只占它自己的高度，
        // 面板上方的区域完全不受影响喵。
        val statusBarH = runCatching {
          val id = act.resources.getIdentifier("status_bar_height", "dimen", "android")
          if (id > 0) act.resources.getDimensionPixelSize(id) else dp(28)
        }.getOrDefault(dp(28))
        // 高度必须写死喵。
        // 用 WRAP_CONTENT 时，面板内部的对话区是 weight=1 的 ScrollView，
        // 在无约束高度下会一路撑到整屏，看起来就「对话框占满屏幕」喵。
        // 这里固定成 72% 屏高，和悬浮窗模式保持一致喵。
        root.layoutParams = FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          panelH,
        ).apply {
          gravity = Gravity.BOTTOM
          bottomMargin = dp(12)
        }
        root.setPadding(
          dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_MD) + 0,
          dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_SM),
        )
        decor.addView(root)
        panelHost = root
        diagPanel("panel attached inline (no overlay permission)")
      }
    } else if (attached) {
      diagPanel("panel attached as overlay window")
      // 悬浮窗不归 Activity 管，键盘弹出不会自动让位，需要自己避让喵
      installImeAwareness(root, panelH)
    }
    // 只有真正挂上去了才隐藏球喵（挂失败还要靠球重试）喵
    val mounted = attached || panelHost != null
    if (!mounted) {
      panelView = null
      runCatching { wm.removeView(root) }
      return
    }
    panelView = root
    isOpen = true
    // 面板开了就把球收起来喵：玻璃是半透明的，球留在上面会压住对话文字喵
    hideBall()

    // 把上次没发出去的草稿回填回来喵
    loadDraft()
    if (draft.isNotEmpty()) {
      restoringDraft = true
      input.setText(draft)
      input.setSelection(input.text?.length ?: 0)
      restoringDraft = false
    }

    if (busy) {
      // 关键喵：请求还在跑的时候，**绝不能**走 loadSession ——
      // 它会 stopBusy() + generation++，把正在流式的回调全掐断，
      // 表现就是「收起再打开就什么都没了」喵。
      // 这里只重建界面：历史 + 步骤卡 + 流式气泡，绝不打断请求喵。
      reopenWhileBusy()
    } else {
      // 默认恢复上一次的会话喵（除非明确新建了）喵
      restoreLastSession()
    }
  }

  /**
   * 给 AI 面板铺上侧边栏同款流体玻璃底喵。
   *
   * 侧边栏是整高抽屉，AI 面板是底部圆角卡片 —— 材质流程完全一样喵：
   *   GlassBackdrop 抓当前页面 → 降采样 → StackBlur → 边缘折射/色散
   *   → 冷色 tint → 顶部厚高光 + 底部内阴影 + 双线边缘 + 左上反光点
   * 只是抓取矩形换成面板所在区域喵。
   */
  private fun applyGlassBackdrop(
    act: android.app.Activity?,
    root: View,
    panelH: Int,
    glass: Boolean,
  ) {
    if (!glass) return
    val dm = context.resources.displayMetrics
    val w = (dm.widthPixels - dp(16)).coerceAtLeast(1)
    val left = dp(8)
    val top = (dm.heightPixels - panelH - dp(12)).coerceAtLeast(0)

    // 只有宿主页面在前台时抓图才有意义；后台/别的 App 上悬浮 → 用静态玻璃兜底喵
    val canCapture = act != null && !act.isFinishing &&
      runCatching { act.hasWindowFocus() }.getOrDefault(false)

    if (canCapture) {
      runCatching {
        com.offsec.nhterm.tools.GlassBackdrop.captureRect(
          act!!, left, top, w, panelH, dp(20).toFloat(),
        ) { bmp ->
          val d = android.graphics.drawable.BitmapDrawable(context.resources, bmp)
          com.offsec.nhterm.tools.PanelAppearance.init(context)
          d.alpha = (com.offsec.nhterm.tools.PanelAppearance.alpha() * 255 / 100).coerceIn(0, 255)
          root.background = d
        }
      }.onFailure {
        root.background = com.offsec.nhterm.tools.GlassStyle.glassPanel(context, AiDesign.RADIUS_PANEL)
      }
    } else {
      // 静态玻璃：同样半透明 + 高光 + 描边喵
      root.background = com.offsec.nhterm.tools.GlassStyle.glassPanel(context, AiDesign.RADIUS_PANEL)
    }
  }

  /**
   * 输入法避让喵。
   * 悬浮窗（TYPE_APPLICATION_OVERLAY）不随 Activity 的 adjustResize 变化，
   * 键盘弹出后输入框会被压在键盘下面；这里监听 IME 高度，
   * 把面板整体抬到键盘上方，同时压缩面板高度避免顶出屏幕喵。
   */
  private fun installImeAwareness(root: View, baseHeight: Int) {
    imeHeightAbs = 0
    navHeightAbs = 0
    if (android.os.Build.VERSION.SDK_INT >= 30) {
      root.setOnApplyWindowInsetsListener { _, insets ->
        val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
        val imeVisible = insets.isVisible(android.view.WindowInsets.Type.ime())
        val imeRel = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
        applyImeShift(root, baseHeight, bars.bottom, imeRel, imeVisible)
        insets
      }
      root.requestApplyInsets()
    } else {
      // 老系统没有 WindowInsets.Type.ime()，退回量可见区域喵
      root.viewTreeObserver.addOnGlobalLayoutListener {
        val r = android.graphics.Rect()
        root.getWindowVisibleDisplayFrame(r)
        val lp = root.layoutParams as? android.view.WindowManager.LayoutParams
          ?: return@addOnGlobalLayoutListener
        val screenH = context.resources.displayMetrics.heightPixels
        val rel = lp.height - r.bottom
        val visible = rel > screenH * 0.15
        applyImeShift(root, baseHeight, 0, if (visible) rel else 0, visible)
      }
    }
  }

  /**
   * 按底部遮挡（输入法 / 导航栏）高度调整悬浮面板的位置与高度喵。
   *
   * 关键喵：WindowInsets 给的 bottom 是「相对当前窗口」的遮挡量，
   * 面板一往上挪它就变小甚至归零，直接拿来当偏移量会和系统互相追着改，
   * 表现就是面板来回抖或者只抬一点点喵。
   * 所以这里用「当前 y + 相对遮挡量」换算成屏幕坐标下的真实高度存起来，
   * 窗口挪开后相对量归零也不会把存的值冲掉喵。
   */
  private fun applyImeShift(
    root: View,
    baseHeight: Int,
    barsRel: Int,
    imeRel: Int,
    imeVisible: Boolean,
  ) {
    if (panelView !== root) return
    val lp = root.layoutParams as? android.view.WindowManager.LayoutParams ?: return
    if (barsRel > 0) navHeightAbs = lp.y + barsRel
    if (imeVisible) {
      if (imeRel > 0) imeHeightAbs = lp.y + imeRel
    } else {
      imeHeightAbs = 0
    }
    val bottomOcclude = maxOf(imeHeightAbs, navHeightAbs)
    val bottomGap = dp(12)
    val screenH = if (android.os.Build.VERSION.SDK_INT >= 30) {
      wm.maximumWindowMetrics.bounds.height()
    } else {
      context.resources.displayMetrics.heightPixels
    }
    val targetY = bottomGap + bottomOcclude
    // 面板顶到键盘 / 导航栏上方，同时压缩高度，避免顶部被状态栏裁掉喵
    val maxH = (screenH - bottomOcclude - bottomGap - statusBarHeightPx() - dp(24))
      .coerceAtLeast(dp(240))
    val targetH = maxH.coerceAtMost(baseHeight)
    if (lp.y == targetY && lp.height == targetH) return
    lp.y = targetY
    lp.height = targetH
    runCatching { wm.updateViewLayout(root, lp) }
    // 面板被压矮后把对话滚到底，保证最新消息还在视线内喵
    if (imeHeightAbs > 0 && ::chatScroll.isInitialized) {
      chatScroll.post { scrollToBottom() }
    }
  }

  /** 状态栏高度喵（悬浮窗自身拿不到 top inset，直接量系统资源）喵 */
  private fun statusBarHeightPx(): Int = runCatching {
    val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
    if (id > 0) context.resources.getDimensionPixelSize(id) else dp(28)
  }.getOrDefault(dp(28))

  /** 请求进行中重开面板：只还原界面，不打断正在进行的一轮喵 */
  private fun reopenWhileBusy() {
    ensureAgent()
    currentTitle = AiSessionStore.list(context)
      .firstOrNull { it["id"] == currentSessionId }?.get("title")?.toString() ?: currentTitle
    val history = AiSessionStore.load(context, currentSessionId)
    chatBox.removeAllViews()
    statusLine.text = ""
    stepsCard = null
    renderHistory(history)
    rebuildLiveView()
  }

  /**
   * 面板重开时重建「进行中的这一轮」喵：
   *   步骤链（每轮 + 每个工具）+ 思考/流式正文气泡喵
   */
  private fun rebuildLiveView() {
    // 1) 步骤链喵
    if (liveTools.isNotEmpty()) {
      stepsCard = AiStepsCard.build(context, liveTools)
      chatBox.addView(stepsCard!!.root)
    }
    // 2) 正文气泡喵：用 busyText / busyReasoning 重建喵
    val text = busyText?.toString().orEmpty()
    val reason = busyReasoning?.toString().orEmpty()
    val bubble = when {
      text.isEmpty() ->
        appendBubble(context.getString(com.offsec.nhterm.R.string.ai_thinking), fromUser = false)
      text.contains("```") -> appendBubble(text, fromUser = false)
      else -> appendBubble(text, fromUser = false)
    }
    busyBubble = bubble
    refreshSendButton()
    resumeBusyIfNeeded()
    scrollToBottom()
  }

  /**
   * 如果内嵌面板挂在别的 Activity 上，就把它摘掉喵。
   *
   * 为什么需要喵：内嵌面板是加在 decorView 里的，切换页面后旧面板
   * 仍留在旧 Activity 的视图树上。用户在新页面点东西时，
   * 那块看不见的面板仍可能拦截触摸（表现为「点不中」）喵。
   */
  fun detachIfForeign(activity: android.app.Activity) {
    val host = panelHost ?: return
    val decor = activity.window?.decorView
    if (host.parent != null && host.parent !== decor) {
      runCatching { (host.parent as? ViewGroup)?.removeView(host) }
      panelHost = null
      panelView = null
      isOpen = false
      diagPanel("detached foreign inline panel")
    }
  }

  fun closePanel() {
    // 收起前先存草稿喵：输入框里没发出去的文字，重开必须还在喵
    saveDraft()

    // 停掉动画再销毁 View，避免 ticker 往已移除的 statusLine 写喵。
    // 注意：**不清 busy** —— 请求还在跑，重开面板要能继续显示状态喵。
    busyTicker?.let { runCatching { busyHandler?.removeCallbacks(it) } }
    busyTicker = null
    // 失败也留着草稿喵
    val host = panelHost
    if (host != null) {
      // 内嵌模式：从 Activity 里摘掉喵
      runCatching { (host.parent as? ViewGroup)?.removeView(host) }
      panelHost = null
    } else {
      panelView?.let { runCatching { wm.removeView(it) } }
    }
    panelView = null
    isOpen = false
    imeHeightAbs = 0
    navHeightAbs = 0
    historyVisible = false
    historyScroll = null
    historyBox = null
    inputRowView = null
    historyButton = null
    // 面板收起后把球放回来喵（仅当用户没关掉悬浮球开关）喵
    runCatching {
      if (AiConfig.bubbleEnabled(context)) ensureBall()
    }
  }

  fun toggle() {
    if (isOpen) closePanel() else openPanel()
  }

  // ==================== 聊天逻辑喵 ====================

  /** 恢复上次的会话（默认行为）喵 */
  private fun restoreLastSession() {
    // 提示词版本变了就清空旧会话，避免模型按老提示词瞎编喵
    AiSessionStore.migrateIfNeeded(context)
    val id = AiSessionStore.currentId(context)
    if (id.isNotBlank()) {
      loadSession(id)
    } else {
      newChat(silent = true)
    }
  }

  /** 载入一个会话喵 */
  private fun loadSession(id: String) {
    // 切会话前先真正取消在跑的请求喵（不然它还在耗流量、还会写旧会话）喵
    if (busy) {
      agent?.cancel()
      cancelRequested = false
      liveTools.clear()
    }
    generation++
    stopBusy()
    currentSessionId = id

    // 性能喵：这里原来调 AiSessionStore.list() 把**所有会话**的元数据
    // 都解析一遍只为取一个标题。现在索引本身就是轻量的，
    // 而且直接在列表里线性找一次就够，不做多余的排序喵。
    currentTitle = AiSessionStore.list(context)
      .firstOrNull { it["id"] == id }?.get("title")?.toString() ?: "会话"

    // 历史只读自己那一个文件（+ 内存缓存），与其它会话无关喵
    val history = AiSessionStore.load(context, id)
    ensureAgent()
    agent?.loadHistory(history)

    chatBox.removeAllViews()
    statusLine.text = ""
    stepsCard = null
    renderHistory(history)
  }

  /** 把一段历史画进对话区喵（loadSession 与重开面板共用）喵 */
  private fun renderHistory(history: JSONArray) {
    if (history.length() == 0) {
      showWelcomeIfNeeded()
      return
    }
    // 回放对话历史喵。
    // 关键：跳过「坏消息」—— 旧版本可能存过 content 为 "null" 字符串的条目，
    // 或同一轮 assistant 被存了两遍喵。这里做一次清洗喵。
    val seenAssistantText = HashSet<String>()
    for (i in 0 until history.length()) {
      val m = history.optJSONObject(i) ?: continue
      when (m.optString("role")) {
        "user" -> {
          val t = m.optString("content", "")
          if (t.isNotBlank() && t != "null") appendBubble(t, fromUser = true)
        }
        "assistant" -> {
          // 只显示真正的回答：跳过带 tool_calls 的中间轮（那是给模型的指令，不是给用户的话）喵
          val hasTools = m.has("tool_calls") && m.optJSONArray("tool_calls")?.length()?.let { it > 0 } == true
          val t = m.optString("content", "")
          if (!hasTools && t.isNotBlank() && t != "null" && seenAssistantText.add(t)) {
            appendBubble(t, fromUser = false)
          }
        }
        // system / tool 消息不显示喵
      }
    }
    scrollToBottom()
  }

  /** 新建会话喵 */
  private fun newChat(silent: Boolean = false) {
    if (historyVisible) closeHistory()
    if (busy) {
      agent?.cancel()
      cancelRequested = false
      liveTools.clear()
    }
    generation++
    currentSessionId = AiSessionStore.create(context)
    currentTitle = "新对话"
    ensureAgent()
    agent?.reset()
    chatBox.removeAllViews()
    statusLine.text = ""
    stepsCard = null
    showWelcomeIfNeeded()
    if (!silent) {
      android.widget.Toast.makeText(context, "已新建对话", android.widget.Toast.LENGTH_SHORT).show()
    }
  }

  // ==================== 面板内历史列表喵 ====================

  /** 在面板内切换历史列表 / 对话区喵 */
  private fun toggleHistory() {
    if (historyVisible) closeHistory() else openHistory()
  }

  private fun openHistory() {
    val scroll = historyScroll ?: return
    historyVisible = true
    historyButton?.text = "返回"
    chatScroll.visibility = View.GONE
    inputRowView?.visibility = View.GONE
    scroll.visibility = View.VISIBLE
    renderSessionList()
  }

  private fun closeHistory() {
    historyVisible = false
    historyButton?.text = "历史对话"
    historyScroll?.visibility = View.GONE
    if (::chatScroll.isInitialized) chatScroll.visibility = View.VISIBLE
    inputRowView?.visibility = View.VISIBLE
  }

  /** 画会话列表（直接画进面板，不再弹 Activity 对话框，避免被悬浮窗压住）喵 */
  private fun renderSessionList() {
    val box = historyBox ?: return
    box.removeAllViews()

    box.addView(TextView(context).apply {
      text = "对话历史"
      textSize = 13f
      setTextColor(historyTextColor(false))
      setPadding(dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_TIGHT))
    })

    val sessions = AiSessionStore.list(context)
    if (sessions.isEmpty()) {
      box.addView(TextView(context).apply {
        text = "还没有对话喵"
        textSize = 14f
        setTextColor(historyTextColor(false))
        setPadding(dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM))
      })
    } else {
      sessions.forEach { s ->
        val id = s["id"]?.toString().orEmpty()
        val title = s["title"]?.toString() ?: "会话"
        val count = s["messages"]?.toString() ?: "0"
        box.addView(sessionRow(title, count, id == currentSessionId) {
          if (id.isNotBlank()) loadSession(id)
          closeHistory()
        })
      }
    }

    // 当前会话操作：重命名 / 删除喵
    if (currentSessionId.isNotBlank()) {
      val actions = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM))
      }
      actions.addView(iconButton("重命名当前对话") { showRenameEditor() })
      actions.addView(iconButton("删除当前对话") { deleteCurrent() })
      box.addView(actions)
    }
  }

  /** 会话列表里的一行喵 */
  private fun sessionRow(title: String, count: String, isCurrent: Boolean, onClick: () -> Unit): View {
    val glass = com.offsec.nhterm.tools.ThemeManager.let {
      it.init(context); it.isGlass()
    }
    return TextView(context).apply {
      text = (if (isCurrent) "● " else "") + "$title  ($count)"
      textSize = 15f
      gravity = Gravity.CENTER_VERTICAL
      setTextColor(historyTextColor(true))
      if (glass) {
        background = androidx.core.content.ContextCompat.getDrawable(
          context, com.offsec.nhterm.R.drawable.bg_chip_unselected)
        setPadding(dp(12), dp(10), dp(12), dp(10))
      } else {
        setPadding(dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_MD))
      }
      isClickable = true
      setOnClickListener { onClick() }
      JellyTouch.attach(this, 0.9f)
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
      ).apply {
        setMargins(dp(4), dp(2), dp(4), dp(2))
      }
    }
  }

  /** 面板内重命名当前会话：标题下方插一行输入框 + 保存喵 */
  private fun showRenameEditor() {
    val box = historyBox ?: return
    box.findViewWithTag<View>("rename_editor")?.let { box.removeView(it) }

    val row = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      tag = "rename_editor"
      setPadding(dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_TIGHT))
    }
    val et = EditText(context).apply {
      setText(currentTitle)
      setSingleLine(true)
      textSize = 14f
      setTextColor(historyTextColor(true))
      setHintTextColor(historyTextColor(false))
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    row.addView(et)
    row.addView(iconButton("保存") {
      val name = et.text?.toString()?.trim().orEmpty()
      if (name.isNotBlank() && currentSessionId.isNotBlank()) {
        AiSessionStore.rename(context, currentSessionId, name)
        currentTitle = name
        renderSessionList()
      }
    })
    box.addView(row, 1)
    et.requestFocus()
  }

  /** 历史列表文字颜色喵 */
  private fun historyTextColor(primary: Boolean): Int {
    val glass = com.offsec.nhterm.tools.ThemeManager.let {
      it.init(context); it.isGlass()
    }
    return if (glass) {
      androidx.core.content.ContextCompat.getColor(
        context,
        if (primary) com.offsec.nhterm.R.color.glass_on_surface
        else com.offsec.nhterm.R.color.glass_on_surface_muted,
      )
    } else {
      if (primary) Color.WHITE else Color.parseColor(AiDesign.TEXT_SECOND)
    }
  }

  /** 删除当前会话喵 */
  private fun deleteCurrent() {
    if (currentSessionId.isBlank()) return
    AiSessionStore.delete(context, currentSessionId)
    val next = AiSessionStore.currentId(context)
    if (next.isNotBlank()) loadSession(next) else newChat(silent = true)
    if (historyVisible) renderSessionList()
  }

  /** 确保 agent 已创建并接好保存回调喵 */
  private fun ensureAgent() {
    if (executor == null) {
      executor = AgentToolExecutor(context) { cls -> navigate?.invoke(cls) ?: false }
    }
    if (agent == null) {
      agent = AiAgent(context, executor!!)
      agent?.onHistoryChanged = { h ->
        // 用代次保护：切会话后，旧会话的异步保存不能写进新会话喵
        val saveGen = generation
        val sessionId = currentSessionId
        val title = currentTitle
        if (sessionId.isNotBlank() && saveGen == generation) {
          AiSessionStore.save(context, sessionId, title, h)
        }
      }
    }
  }

  private fun showWelcomeIfNeeded() {
    chatBox.removeAllViews()
    if (!AiConfig.isConfigured(context)) {
      // 没配密钥 → 直接给引导喵
      appendBubble(
        context.getString(com.offsec.nhterm.R.string.ai_welcome_no_key),
        fromUser = false,
      )
      appendAction("去配置 AI（含注册引导）") {
        runCatching {
          context.startActivity(Intent(context, AiSettingsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          })
        }
      }
    } else {
      appendBubble(context.getString(com.offsec.nhterm.R.string.ai_welcome), fromUser = false)
    }
  }

  private fun sendCurrent() {
    // 正在生成时：输入框里的文字就是「取消」的意图喵（商务场景要能打断）喵
    if (busy) {
      // 生成中再点发送 = 取消当前请求喵
      cancelRunning()
      return
    }
    val text = input.text?.toString()?.trim().orEmpty()
    if (text.isEmpty()) return
    input.setText("")
    draft = ""
    saveDraft()

    if (!AiConfig.isConfigured(context)) {
      appendBubble(text, fromUser = true)
      appendBubble(context.getString(com.offsec.nhterm.R.string.ai_need_key), fromUser = false)
      appendAction("去配置 AI") {
        runCatching {
          context.startActivity(Intent(context, AiSettingsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          })
        }
      }
      return
    }

    appendBubble(text, fromUser = true)

    // 确保当前会话有效喵
    if (currentSessionId.isBlank()) newChat(silent = true)
    ensureAgent()

    val sb = StringBuilder()
    val rb = StringBuilder()
    busyText = sb
    busyReasoning = rb
    busyBubble = null
    liveTools.clear()
    cancelRequested = false

    // 新建本轮步骤卡喵
    stepsCard = AiStepsCard.create(context)
    chatBox.addView(stepsCard!!.root)

    // 思考/正文气泡先放一个占位，之后边流边填喵
    val bubble = appendBubble(context.getString(com.offsec.nhterm.R.string.ai_thinking), fromUser = false)
    busyBubble = bubble
    startBusy()
    refreshSendButton()
    val myGen = generation

    agent!!.send(text, object : AiAgent.Listener {
      override fun onRound(round: Int) {
        if (myGen != generation) return
        liveTools.add("round:$round")
        stepsCard?.appendLine("■ 第 $round 轮", AiDesign.STATUS_OK, bold = true)
        scrollToBottom()
      }

      override fun onReasoning(t: String) {
        if (myGen != generation) return
        // 只累计，不显示原文喵：把整段英文思维链倒进气泡对用户没有价值，
        // 商务界面上只体现「正在思考」这个状态就够了喵
        rb.append(t)
        if (sb.isEmpty()) statusLine.text = "… 思考中"
      }

      override fun onText(t: String) {
        if (myGen != generation) return
        // 第一个字到了就停「思考中…」的跳动动画，但保持 busy=true（还能点停止）喵
        stopTicker()
        sb.append(t)
        updateBubble(sb, rb)
        scrollToBottom()
      }

      override fun onToolStart(name: String, argsJson: String) {
        if (myGen != generation) return
        liveTools.add("tool:$name:start")
        val brief = summarizeArgs(argsJson)
        stepsCard?.appendLine(
          "▌ $name" + (if (brief.isEmpty()) "  运行中…" else "  $brief  运行中…"),
          AiDesign.ACCENT,
        )
        statusLine.text = "▌ $name $brief"
        scrollToBottom()
      }

      override fun onToolEnd(name: String, ok: Boolean, resultPreview: String) {
        if (myGen != generation) return
        liveTools.add("tool:$name:" + if (ok) "ok" else "fail")
        // 原地把刚才那行「运行中…」改成结果，步骤链不会越来越长喵
        val doneText = if (ok) "■ $name  完成" else "■ $name  失败"
        val doneColor = if (ok) AiDesign.STATUS_OK else AiDesign.STATUS_ERR
        val card = stepsCard
        if (card != null && card.replaceLastIfStarts(name, doneText, doneColor)) {
          // 已原地更新喵
        } else {
          card?.appendLine(doneText, doneColor)
        }
        statusLine.text = (if (ok) AiDesign.Symbol.ON else AiDesign.Symbol.OFF) +
          " $name " + if (ok) AiDesign.LABEL_DONE else AiDesign.LABEL_FAILED
        scrollToBottom()
      }

      override fun onDone(fullText: String) {
        if (myGen != generation) return
        // 首轮对话结束后给会话起名喵
        if (currentTitle == DEFAULT_TITLE && currentSessionId.isNotBlank()) {
          val sid = currentSessionId
          val quick = text.trim().replace('\n', ' ')
            .let { if (it.length > 12) it.take(12) + "…" else it }
          if (quick.isNotBlank()) {
            currentTitle = quick
            AiSessionStore.rename(context, sid, quick)
          }
          AiTitleGenerator.generate(context, sid, text, fullText) { title ->
            if (currentSessionId == sid) currentTitle = title
          }
        }
        stopBusy()
        val target = busyBubble ?: bubble
        busyBubble = null
        busyText = null
        busyReasoning = null
        statusLine.text = ""
        refreshSendButton()
        if (fullText.isBlank() && sb.isEmpty() && !cancelRequested) {
          runCatching {
            if (target is TextView) target.text = context.getString(com.offsec.nhterm.R.string.ai_empty_reply)
            else appendBubble(context.getString(com.offsec.nhterm.R.string.ai_empty_reply), fromUser = false)
          }
        }
        if (cancelRequested) {
          stepsCard?.appendLine("■ 已停止", AiDesign.STATUS_WARN)
          // 正文还没开始流就被停掉时，把「正在思考…」占位换成停止提示喵
          if (sb.isEmpty() && target is TextView) {
            target.text = "已停止生成"
            target.setTextColor(Color.parseColor(AiDesign.TEXT_MUTED))
          }
        } else {
          stepsCard?.appendLine("■ 回答完成", AiDesign.STATUS_OK, bold = true)
        }
        scrollToBottom()
      }

      override fun onError(message: String) {
        if (myGen != generation) return
        stopBusy()
        busyBubble = null
        busyText = null
        busyReasoning = null
        statusLine.text = ""
        refreshSendButton()
        // 有已流出的正文 → 在它下面补错误行；没正文才把错误当气泡喵
        if (sb.isNotEmpty()) {
          stepsCard?.appendLine("■ 出错：$message", AiDesign.STATUS_ERR)
        } else if (bubble is TextView) {
          bubble.text = message
          bubble.setTextColor(Color.parseColor(AiDesign.STATUS_WARN))
        } else {
          appendBubble(message, fromUser = false)
        }
        if (message.contains("密钥") || message.contains("401")) {
          appendAction("去配置 AI") {
            runCatching {
              context.startActivity(Intent(context, AiSettingsActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              })
            }
          }
        }
        scrollToBottom()
      }

      override fun onNeedConfirm(question: String, onYes: () -> Unit, onNo: () -> Unit) {
        if (myGen != generation) return
        statusLine.text = ""
        appendBubble(question, fromUser = false)
        val row = LinearLayout(context).apply {
          orientation = LinearLayout.HORIZONTAL
          setPadding(0, dp(AiDesign.SPACE_TIGHT), 0, dp(AiDesign.SPACE_SM))
        }
        row.addView(actionChip("允许") {
          onYes()
          appendBubble("（已允许）", fromUser = true)
        })
        row.addView(actionChip("拒绝") {
          onNo()
          appendBubble("（已拒绝）", fromUser = true)
        })
        chatBox.addView(row)
        scrollToBottom()
      }
    })
  }

  /** 把当前已累积的思考 + 正文刷新进气泡喵（流式逐字）喵 */
  private fun updateBubble(sb: StringBuilder, rb: StringBuilder) {
    val cur = busyBubble ?: return
    val now = sb.toString()
    if (now.contains("```")) {
      // 代码块回复：整体重建（AiCodeBlock 负责特殊框 + 复制按钮）喵
      val idx = chatBox.indexOfChild(cur)
      chatBox.removeView(cur)
      val view = AiCodeBlock.render(context, chatBox, now, false, dp(280))
      chatBox.removeView(view)
      chatBox.addView(view, idx.coerceIn(0, chatBox.childCount))
      busyBubble = view
      return
    }
    if (cur is TextView) {
      cur.text = now
      cur.setTextColor(Color.parseColor(AiDesign.TEXT_PRIMARY))
      cur.typeface = null
    }
  }

  /** 取消当前生成喵 */
  private fun cancelRunning() {
    if (!busy) return
    cancelRequested = true
    // 关键喵：不能在这里立刻 stopBusy() ——
    // 旧请求的 onDone 回调稍后才到，如果 busy 已经变 false，
    // 用户刚发的新消息会和旧回调的收尾打架喵。
    // 只标记取消 + 断开连接，让 onDone 统一收尾喵。
    statusLine.text = "正在停止…"
    agent?.cancel()
    scrollToBottom()
  }

  /** 发送按钮随 busy 切换为「停止」喵 */
  private fun refreshSendButton() {
    if (!::sendButton.isInitialized) return
    sendButton.text = if (busy) "停止" else "发送"
    sendButton.setTextColor(Color.parseColor(if (busy) AiDesign.STATUS_WARN else AiDesign.TEXT_SECOND))
  }

  /** 文件搜索：省略号给参数摘要喵 */
  private fun summarizeArgs(argsJson: String): String {
    val t = argsJson.replace('\n', ' ').trim()
    return if (t.length > 46) t.take(46) + "…" else t
  }

  /** 草稿保存喵（存 SharedPreferences，被杀进程也能恢复）喵 */
  private fun saveDraft() {
    runCatching {
      context.getSharedPreferences("nhterm_ai", Context.MODE_PRIVATE)
        .edit().putString("chat_draft", draft).apply()
    }
  }

  /** 开场恢复草稿喵 */
  private fun loadDraft() {
    draft = runCatching {
      context.getSharedPreferences("nhterm_ai", Context.MODE_PRIVATE)
        .getString("chat_draft", "") ?: ""
    }.getOrDefault("")
  }

  // ==================== UI 小工具喵 ====================

  /** 开始「生成中」动画喵 */
  private fun startBusy() {
    busy = true
    busyDots = 0
    val dots = arrayOf("", ".", "..", "...")
    val handler = busyHandler ?: android.os.Handler(android.os.Looper.getMainLooper())
      .also { busyHandler = it }
    val ticker = object : Runnable {
      override fun run() {
        if (!busy) return
        busyDots = (busyDots + 1) % dots.size
        // 面板可能被收起（statusLine 已销毁）—— 这时只记状态，等重开再画喵
        runCatching {
          statusLine.text = context.getString(
            com.offsec.nhterm.R.string.ai_generating, dots[busyDots]
          )
        }
        handler.postDelayed(this, 450)
      }
    }
    busyTicker = ticker
    handler.post(ticker)
  }

  /** 停止跳动动画（不改 busy 标志）喵 */
  private fun stopTicker() {
    busyTicker?.let { runCatching { busyHandler?.removeCallbacks(it) } }
    busyTicker = null
  }

  /** 停止动画喵 */
  private fun stopBusy() {
    busy = false
    stopTicker()
    runCatching { statusLine.text = "" }
    refreshSendButton()
  }

  /**
   * 面板重新打开时，把「生成中」状态补回来喵。
   *
   * 用户收起面板再打开时，statusLine 是新建的 View，
   * 之前那个 ticker 已经丢了 —— 所以这里重新挂一次喵。
   */
  private fun resumeBusyIfNeeded() {
    if (!busy) return
    busyTicker?.let { runCatching { busyHandler?.removeCallbacks(it) } }
    startBusy()
  }

  private fun appendBubble(text: String, fromUser: Boolean): View {
    // AI 回复里的代码块用 AiCodeBlock 渲染：特殊框 + 一键复制喵
    val r = AiCodeBlock.render(context, chatBox, text, fromUser, dp(280))
    scrollToBottom()
    return r
  }

  private fun appendAction(label: String, onClick: () -> Unit) {
    chatBox.addView(actionChip(label, onClick))
    scrollToBottom()
  }

  private fun actionChip(label: String, onClick: () -> Unit): TextView {
    val glass = com.offsec.nhterm.tools.ThemeManager.let {
      it.init(context); it.isGlass()
    }
    val tv = TextView(context).apply {
      text = label
      textSize = 13f
      if (glass) {
        setTextColor(androidx.core.content.ContextCompat.getColor(
          context, com.offsec.nhterm.R.color.glass_on_surface))
        background = androidx.core.content.ContextCompat.getDrawable(
          context, com.offsec.nhterm.R.drawable.bg_chip_unselected)
      } else {
        setTextColor(Color.parseColor(AiDesign.ACCENT))
        background = GradientDrawable().apply {
          setColor(Color.parseColor(AiDesign.SURFACE))
          cornerRadius = dp(AiDesign.RADIUS_MD).toFloat()
          setStroke(dp(1), Color.parseColor(AiDesign.BORDER))
        }
      }
      setPadding(dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_SM))
      isClickable = true
      setOnClickListener { onClick() }
    }
    JellyTouch.attach(tv, 0.96f)
    (tv.layoutParams as? LinearLayout.LayoutParams)?.apply {
      topMargin = dp(2); bottomMargin = dp(6)
    } ?: run {
      tv.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      ).apply { topMargin = dp(2); bottomMargin = dp(6) }
    }
    return tv
  }

  private fun iconButton(text: String, onClick: () -> Unit): TextView {
    val glass = com.offsec.nhterm.tools.ThemeManager.let {
      it.init(context); it.isGlass()
    }
    val tv = TextView(context).apply {
      this.text = text
      textSize = if (glass) 14f else 17f
      gravity = Gravity.CENTER
      setTextColor(
        if (glass) androidx.core.content.ContextCompat.getColor(context, com.offsec.nhterm.R.color.glass_on_surface)
        else Color.parseColor(AiDesign.TEXT_SECOND))
      if (glass) {
        // 与侧边栏顶部按钮同款：极薄玻璃 chip + 细亮边喵
        background = androidx.core.content.ContextCompat.getDrawable(
          context, com.offsec.nhterm.R.drawable.bg_chip_unselected)
        setPadding(dp(10), dp(6), dp(10), dp(6))
      } else {
        setPadding(dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_TIGHT), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_TIGHT))
      }
      isClickable = true
      setOnClickListener { onClick() }
    }
    JellyTouch.attach(tv, 0.9f)
    return tv
  }

  private fun scrollToBottom() {
    chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
  }

  /** dp 换算喵（Overlay 用的是 Application Context，不能走 GlassUi.dp）喵 */
  private fun dp(v: Int): Int =
    (v * context.resources.displayMetrics.density + 0.5f).toInt()
}
