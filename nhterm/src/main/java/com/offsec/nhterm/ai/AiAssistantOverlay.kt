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

  private lateinit var chatScroll: ScrollView
  private lateinit var chatBox: LinearLayout
  private lateinit var input: EditText
  private lateinit var statusLine: TextView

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

  /**
   * 安全拿到对话框用的 Context 喵。
   * Overlay 自身持有的是 Application Context，不能直接弹窗喵。
   */
  private fun dialogContext(): android.app.Activity? = activityProvider?.invoke()

  // ==================== 悬浮球喵 ====================

  @SuppressLint("ClickableViewAccessibility")
  fun showBall() {
    if (ballView != null) return

    val size = dp(52)
    val ball = TextView(context).apply {
      text = "AI"
      textSize = 13f
      gravity = Gravity.CENTER
      setTextColor(Color.WHITE)
      background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor(AiDesign.ACCENT))
        setStroke(dp(1), Color.parseColor(AiDesign.ACCENT_SOFT))
      }
      elevation = dp(8).toFloat()
    }
    JellyTouch.attach(ball, 0.92f)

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
      x = dp(12)
      y = dp(240)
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
    ballView?.let { runCatching { wm.removeView(it) } }
    ballView = null
  }

  // ==================== 面板喵 ====================

  private fun openPanel() {
    if (panelView != null) return

    val screenH = context.resources.displayMetrics.heightPixels
    val panelH = (screenH * 0.72).toInt()

    val root = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      background = GradientDrawable().apply {
        setColor(Color.parseColor("#F2" + AiDesign.BG_DEEP.removePrefix("#")))
        cornerRadii = floatArrayOf(
          dp(AiDesign.RADIUS_PANEL).toFloat(), dp(AiDesign.RADIUS_PANEL).toFloat(), dp(AiDesign.RADIUS_PANEL).toFloat(), dp(AiDesign.RADIUS_PANEL).toFloat(),
          0f, 0f, 0f, 0f
        )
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
      setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    // 会话按钮：点开会话列表喵
    header.addView(iconButton("对话") { showSessionList() })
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
      setTextColor(Color.parseColor(AiDesign.TEXT_SECOND))
      setPadding(0, dp(AiDesign.SPACE_SM), 0, dp(AiDesign.SPACE_TIGHT))
    }
    root.addView(statusLine)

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
      setTextColor(Color.WHITE)
      setHintTextColor(Color.parseColor(AiDesign.TEXT_MUTED))
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
      maxLines = 4
      background = GradientDrawable().apply {
        setColor(Color.parseColor(AiDesign.SURFACE_ALT))
        cornerRadius = dp(AiDesign.RADIUS_MD).toFloat()
        setStroke(dp(1), Color.parseColor(AiDesign.BORDER))
      }
      setPadding(dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_MD), dp(AiDesign.SPACE_SM))
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    inputRow.addView(input)
    inputRow.addView(iconButton("发送") { sendCurrent() })
    root.addView(inputRow)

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
    }

    // 优先用 WindowManager（真正的悬浮，可跨页面）喵；
    // 没有悬浮窗权限时降级挂到当前 Activity 里 —— 这样即使一直不授权，
    // 用户从工具箱也能打开 Agent 喵（防呆路径）喵。
    val act = activityProvider?.invoke()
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
    }
    panelView = root
    isOpen = true

    // 默认恢复上一次的会话喵（除非明确新建了）喵
    restoreLastSession()

    // 会话回放会重建 chatBox —— 如果请求还在跑，把那条气泡补到末尾喵
    if (busy) {
      val pending = busyText?.toString().orEmpty()
      busyBubble = appendBubble(
        if (pending.isBlank()) context.getString(com.offsec.nhterm.R.string.ai_thinking)
        else pending,
        fromUser = false,
      )
      resumeBusyIfNeeded()
    }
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
    // 停掉动画再销毁 View，避免 ticker 往已移除的 statusLine 写喵。
    // 注意：**不清 busy** —— 请求还在跑，重开面板要能继续显示状态喵。
    busyTicker?.let { runCatching { busyHandler?.removeCallbacks(it) } }
    busyTicker = null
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

    if (history.length() == 0) {
      showWelcomeIfNeeded()
    } else {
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
  }

  /** 新建会话喵 */
  private fun newChat(silent: Boolean = false) {
    generation++
    currentSessionId = AiSessionStore.create(context)
    currentTitle = "新对话"
    ensureAgent()
    agent?.reset()
    chatBox.removeAllViews()
    statusLine.text = ""
    showWelcomeIfNeeded()
    if (!silent) {
      android.widget.Toast.makeText(context, "已新建对话", android.widget.Toast.LENGTH_SHORT).show()
    }
  }

  /** 显示会话列表对话框喵 */
  private fun showSessionList() {
    val sessions = AiSessionStore.list(context)
    val labels = sessions.map {
      val t = it["title"]?.toString() ?: "会话"
      val n = it["messages"]?.toString() ?: "0"
      "$t  ($n)"
    }.toTypedArray()

    val act = dialogContext() ?: return
    val builder = android.app.AlertDialog.Builder(act)
      .setTitle("对话列表")
    if (labels.isEmpty()) {
      builder.setMessage("还没有对话喵")
    } else {
      builder.setItems(labels) { _, which ->
        loadSession(sessions[which]["id"]?.toString() ?: "")
      }
    }
    builder.setNeutralButton("重命名当前对话") { _, _ -> renameCurrent() }
    builder.setNegativeButton("删除当前对话") { _, _ -> deleteCurrent() }
    builder.setPositiveButton("关闭", null)
    builder.show()
  }

  /** 重命名当前会话喵 */
  private fun renameCurrent() {
    if (currentSessionId.isBlank()) return
    val et = android.widget.EditText(context).apply {
      setText(currentTitle)
      setSingleLine(true)
    }
    val act = dialogContext() ?: return
    android.app.AlertDialog.Builder(act)
      .setTitle("重命名对话")
      .setView(et)
      .setPositiveButton("保存") { _, _ ->
        val name = et.text?.toString()?.trim().orEmpty()
        if (name.isNotBlank() && currentSessionId.isNotBlank()) {
          AiSessionStore.rename(context, currentSessionId, name)
          currentTitle = name
        }
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /** 删除当前会话喵 */
  private fun deleteCurrent() {
    if (currentSessionId.isBlank()) return
    AiSessionStore.delete(context, currentSessionId)
    val next = AiSessionStore.currentId(context)
    if (next.isNotBlank()) loadSession(next) else newChat(silent = true)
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
    // 正在生成时不允许再发，避免并发请求把上下文搞乱喵
    if (busy) {
      android.widget.Toast.makeText(
        context, context.getString(com.offsec.nhterm.R.string.ai_busy_wait),
        android.widget.Toast.LENGTH_SHORT,
      ).show()
      return
    }
    val text = input.text?.toString()?.trim().orEmpty()
    if (text.isEmpty()) return
    input.setText("")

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

    // 生成中提示喵：气泡先显示「正在思考…」并带跳动点喵
    val bubble = appendBubble(context.getString(com.offsec.nhterm.R.string.ai_thinking), fromUser = false)
    val sb = StringBuilder()
    // 记下引用，面板收起再打开时能把这条气泡补回来喵
    busyBubble = bubble
    busyText = sb
    startBusy()
    val myGen = generation

    agent!!.send(text, object : AiAgent.Listener {
      override fun onText(t: String) {
        if (myGen != generation) return
        // 第一个字到了就停掉「思考中」动画喵
        stopBusy()
        sb.append(t)
        val now = sb.toString()
        val cur = busyBubble ?: bubble
        if (now.contains("```")) {
          // 带代码块的回复：整体重建气泡（AiCodeBlock 负责特殊框 + 复制按钮）喵
          // 注意喵：必须在 remove 之前取 index，否则会拿到 -1 把气泡插到最上面去喵
          val idx = chatBox.indexOfChild(cur)
          chatBox.removeView(cur)
          val view = AiCodeBlock.render(context, chatBox, now, false, dp(280))
          chatBox.removeView(view)
          chatBox.addView(view, idx.coerceIn(0, chatBox.childCount))
          busyBubble = view
        } else if (cur is TextView) {
          cur.text = now
        }
        scrollToBottom()
      }

      override fun onToolStart(name: String, argsJson: String) {
        if (myGen != generation) return
        statusLine.text = "${AiDesign.Symbol.BUSY} 调用 $name"
        scrollToBottom()
      }

      override fun onToolEnd(name: String, ok: Boolean, resultPreview: String) {
        if (myGen != generation) return
        statusLine.text = (if (ok) AiDesign.Symbol.ON else AiDesign.Symbol.OFF) + " $name " + if (ok) AiDesign.LABEL_DONE else AiDesign.LABEL_FAILED
      }

      override fun onDone(fullText: String) {
        if (myGen != generation) return
        // 首轮对话结束后给会话起名喵。
        // 分两步，保证一定有名字喵：
        //   1) 先本地截取用户第一句话，**立即**写进存储
        //   2) 再异步请模型概括一个更好的名字覆盖它
        if (currentTitle == DEFAULT_TITLE && currentSessionId.isNotBlank()) {
          val sid = currentSessionId
          val quick = text.trim().replace('\n', ' ')
            .let { if (it.length > 12) it.take(12) + "…" else it }
          if (quick.isNotBlank()) {
            currentTitle = quick
            AiSessionStore.rename(context, sid, quick)
            runCatching {
              java.io.File(context.filesDir, "ai_title.log").appendText(
                "${System.currentTimeMillis()} local title=$quick\n"
              )
            }
          }
          // 再让模型优化喵
          AiTitleGenerator.generate(context, sid, text, fullText) { title ->
            if (currentSessionId == sid) currentTitle = title
            runCatching {
              java.io.File(context.filesDir, "ai_title.log").appendText(
                "${System.currentTimeMillis()} model title=$title\n"
              )
            }
          }
        }
        stopBusy()
        // 面板可能被收起过 —— 优先用当前气泡，没有就退回闭包里的那个喵
        val target = busyBubble ?: bubble
        busyBubble = null
        busyText = null
        statusLine.text = ""
        if (fullText.isBlank() && sb.isEmpty()) {
          runCatching {
            if (target is TextView) target.text = context.getString(com.offsec.nhterm.R.string.ai_empty_reply)
            else appendBubble(context.getString(com.offsec.nhterm.R.string.ai_empty_reply), fromUser = false)
          }
        }
        scrollToBottom()
      }

      override fun onError(message: String) {
        if (myGen != generation) return
        stopBusy()
        busyBubble = null
        busyText = null
        statusLine.text = ""
        if (bubble is TextView) {
          bubble.text = message
          bubble.setTextColor(Color.parseColor(AiDesign.STATUS_WARN))
        } else {
          appendBubble(message, fromUser = false)
        }
        // 401/没密钥时给个直达设置的按钮喵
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

  /** 停止动画喵 */
  private fun stopBusy() {
    busy = false
    busyTicker?.let { runCatching { busyHandler?.removeCallbacks(it) } }
    busyTicker = null
    runCatching { statusLine.text = "" }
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
    val tv = TextView(context).apply {
      text = label
      textSize = 13f
      setTextColor(Color.parseColor(AiDesign.ACCENT))
      background = GradientDrawable().apply {
        setColor(Color.parseColor(AiDesign.SURFACE))
        cornerRadius = dp(AiDesign.RADIUS_MD).toFloat()
        setStroke(dp(1), Color.parseColor(AiDesign.BORDER))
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
    val tv = TextView(context).apply {
      this.text = text
      textSize = 17f
      gravity = Gravity.CENTER
      setTextColor(Color.parseColor(AiDesign.TEXT_SECOND))
      setPadding(dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_TIGHT), dp(AiDesign.SPACE_SM), dp(AiDesign.SPACE_TIGHT))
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
