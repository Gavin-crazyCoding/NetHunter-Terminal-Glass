package com.offsec.nhterm.ssh

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.JellyTouch
import com.offsec.nhterm.tools.NhScripts
import java.io.File

/**
 * 双栏 SFTP 文件管理器喵。
 *
 * 对齐 MT 管理器「快速入门」手册的全部功能喵：
 *   - 双窗口操作：点文件直接复制到另一窗口（无粘贴步骤）
 *   - 同步功能：一键把另一栏同步到当前栏
 *   - 文件多选：滑动进入多选，全选/反选/类选
 *   - 书签功能：收藏常用路径，底栏一键跳转
 *   - 过滤功能：关键字/正则/否定匹配
 *   - 路径跳转：长按路径栏输入绝对路径
 *   - ROOT 访问：本地栏可切 chroot 的 /root
 *   - 复制/移动文件、新建目录、删除、重命名
 *
 * UI 沿用流体玻璃风格喵。
 */
class SftpBrowserActivity : AppCompatActivity() {

  private lateinit var target: SshTarget
  private var sftp: SftpClient? = null

  private val SDCARD_ROOT = "/sdcard"
  private val CHROOT_ROOT = com.offsec.nhterm.tools.ChrootManager.CHROOT + "/root"

  private var localDir = SDCARD_ROOT
  private var remoteDir = "/"
  private var localScope = FbScope.SDCARD

  // 各栏的条目与多选状态喵
  private var localEntries: List<FbEntry> = emptyList()
  private var remoteEntries: List<FbEntry> = emptyList()
  // 刷新世代号喵：旧的异步结果回来时如果序号过期就丢弃，
  // 避免上传后刚刷新的列表被更早的刷新线程用旧内容覆盖喵。
  @Volatile private var localRefreshSeq = 0
  @Volatile private var remoteRefreshSeq = 0
  private val localSelected = HashSet<String>()
  private val remoteSelected = HashSet<String>()

  /** 传输取消标记喵 */
  @Volatile private var transferCancelled = false
  /** 当前传输进度对话框喵 */
  private var transferDialog: androidx.appcompat.app.AlertDialog? = null
  private var transferProgressBar: android.widget.ProgressBar? = null
  private var transferTextView: TextView? = null
  private var localMulti = false
  private var remoteMulti = false
  // 滑动区间选择的锚点（头）喵
  private var localAnchor: String? = null
  private var remoteAnchor: String? = null

  // 过滤词（长按同步按钮输入）喵
  private var localFilter = ""
  private var remoteFilter = ""

  // 路径历史（后退功能）喵
  private val localHistory = ArrayDeque<String>()
  private val remoteHistory = ArrayDeque<String>()

  private lateinit var localList: LinearLayout
  private lateinit var rightList: LinearLayout
  private lateinit var leftPath: TextView
  private lateinit var rightPath: TextView
  private lateinit var statusView: TextView
  private lateinit var multiBar: LinearLayout
  private lateinit var pageIndicator: TextView

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val host = intent.getStringExtra("host") ?: ""
    val port = intent.getIntExtra("port", 22)
    val user = intent.getStringExtra("user") ?: ""
    val pass = intent.getStringExtra("pass") ?: ""
    val name = intent.getStringExtra("name") ?: ""
    if (host.isBlank() || user.isBlank()) { finish(); return }
    target = SshTarget(host, port, user, pass, name = name)

    buildUi()
    connect()
  }

  /** 搭界面喵 */
  private fun buildUi() {
    val dp = { v: Int -> GlassUi.dp(this, v) }
    com.offsec.nhterm.tools.PanelAppearance.init(this)
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      // 页面底透明喵，浮在屏幕上；透明度由外观设置调节
      val a = com.offsec.nhterm.tools.PanelAppearance.pageTintAlpha()
      setBackgroundColor(if (a <= 0) Color.TRANSPARENT else Color.argb(a, 8, 12, 18))
    }
    runCatching { com.offsec.nhterm.tools.GlassStyle.enableBackgroundBlur(this) }

    // ---- 标题栏喵 ----
    val header = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(12), dp(14), dp(16), dp(14))
    }
    val back = TextView(this).apply {
      text = "←"; textSize = 22f; setTextColor(Color.WHITE)
      setPadding(dp(8), dp(4), dp(12), dp(4)); isClickable = true
      setOnClickListener { finish() }
    }
    JellyTouch.attach(back, 0.9f)
    header.addView(back)
    header.addView(TextView(this).apply {
      text = "SFTP · ${target.title}"; textSize = 20f
      setTextColor(Color.WHITE); setTypeface(typeface, android.graphics.Typeface.BOLD)
    })
    root.addView(header)

    statusView = TextView(this).apply {
      text = "正在连接…"; textSize = 12.5f
      setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(dp(16), dp(4), dp(16), dp(8))
    }
    root.addView(statusView)

    // ---- 双栏容器喵 ----
    val cols = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(dp(6), 0, dp(6), 0)
    }
    val left = buildPane("本机", FbSide.LOCAL)
    leftPath = left.second
    val right = buildPane("远程", FbSide.REMOTE)
    rightPath = right.second
    cols.addView(left.first, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    cols.addView(right.first, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    root.addView(cols, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

    // ---- 多选操作栏（默认隐藏）喵 ----
    multiBar = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(dp(6), dp(4), dp(6), dp(4))
      visibility = View.GONE
    }
    multiBar.addView(smallBtn("批量☰") { activeSide()?.let { showBatchMenu(it) } })
    multiBar.addView(smallBtn("全选") { selectAll() })
    multiBar.addView(smallBtn("反选") { invertSelection() })
    multiBar.addView(smallBtn("复制→") { copySelected() })
    multiBar.addView(smallBtn("取消") { clearSelection() })
    root.addView(multiBar)

    // ---- 底部操作栏喵：左右滑动的分页工具栏 ----
    // 每页 5 个按钮，滑动切换；对齐截图里 MT 那种简洁底部栏喵。
    val pager = HorizontalScrollView(this).apply {
      isHorizontalScrollBarEnabled = false
      setPadding(0, dp(4), 0, dp(4))
    }
    val pages = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

    fun page(buttons: List<Pair<String, () -> Unit>>, longPressIndex: Int = -1): View {
      val pg = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(6), 0, dp(6), 0)
      }
      buttons.forEachIndexed { i, (label, action) ->
        val b = smallBtn(label, action)
        if (i == longPressIndex) b.setOnLongClickListener { filterDialog(); true }
        pg.addView(b)
      }
      // 每页占满屏宽喵
      pg.layoutParams = LinearLayout.LayoutParams(
        resources.displayMetrics.widthPixels, ViewGroup.LayoutParams.WRAP_CONTENT,
      )
      return pg
    }

    // 第 1 页：常用操作喵
    pages.addView(page(listOf(
      "返回↑" to { goUp() },
      "同步⇄" to { sync() },
      "书签☆" to { bookmarksDialog() },
      "新建" to { mkdirDialog() },
      "过滤" to { filterDialog() },
    ), longPressIndex = 1))
    // 第 2 页：更多功能喵
    pages.addView(page(listOf(
      "全选" to { selectAll() },
      "反选" to { invertSelection() },
      "类选" to { selectSameType() },
      "路径" to { pathJumpDialog(FbSide.LOCAL) },
      "更多" to { moreMenu() },
    )))
    pager.addView(pages)
    root.addView(pager)

    // 页码指示器喵
    pageIndicator = TextView(this).apply {
      text = "● ○"
      textSize = 11f
      setTextColor(Color.parseColor("#EDEFF2"))
      gravity = Gravity.CENTER
      setPadding(0, 0, 0, dp(4))
    }
    root.addView(pageIndicator)
    pager.setOnScrollChangeListener { _, scrollX, _, _, _ ->
      val page = (scrollX + resources.displayMetrics.widthPixels / 2) / resources.displayMetrics.widthPixels
      pageIndicator.text = if (page == 0) "● ○" else "○ ●"
    }

    setContentView(root)

    refreshLocal()
  }

  /** 一栏喵 */
  private fun buildPane(title: String, side: FbSide): Pair<View, TextView> {
    val dp = { v: Int -> GlassUi.dp(this, v) }
    val isLocal = side == FbSide.LOCAL
    val pane = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(4), dp(4), dp(4), dp(4))
    }

    // 标题行 + 本地的 chroot 切换按钮喵
    val headerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    headerRow.addView(TextView(this).apply {
      text = title; textSize = 12f; setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(dp(8), 0, dp(8), dp(2))
    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    if (isLocal) {
      headerRow.addView(TextView(this).apply {
        text = "⇄ chroot"; textSize = 11f; setTextColor(Color.parseColor("#DDE2E8"))
        setPadding(dp(8), 0, dp(4), dp(2)); isClickable = true
        setOnClickListener { toggleLocalScope() }
      })
    }
    pane.addView(headerRow)

    // 路径栏（长按输入路径跳转；单击加入书签提示）喵
    val pathView = TextView(this).apply {
      text = if (isLocal) localDir else remoteDir
      textSize = 11f; setTextColor(Color.parseColor("#B9C0C9"))
      isSingleLine = true; ellipsize = TextUtils.TruncateAt.START
      setPadding(dp(8), 0, dp(8), dp(4))
      setOnClickListener { toast("长按路径栏可跳转目录") }
      setOnLongClickListener { pathJumpDialog(side); true }
    }
    pane.addView(pathView)

    val scroll = ScrollView(this).apply {
      layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
    }
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    scroll.addView(list)
    pane.addView(scroll)

    if (isLocal) localList = list else rightList = list
    return pane to pathView
  }

  private fun smallBtn(text: String, onClick: () -> Unit): View {
    val dp = { v: Int -> GlassUi.dp(this, v) }
    val b = TextView(this).apply {
      this.text = text; textSize = 12f; setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(dp(6), dp(8), dp(6), dp(8))
      background = GlassUi.glassBlock(this@SftpBrowserActivity)
      isClickable = true; setOnClickListener { onClick() }
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    JellyTouch.attach(b, 0.97f)
    return b
  }

  /** 连接喵 */
  private fun connect() {
    statusView.text = "正在连接 ${target.user}@${target.host}…"
    Thread {
      try {
        val c = SftpClient(target, applicationContext)
        c.hostKeyConfirm = ActivityHostKeyConfirm(this@SftpBrowserActivity)
        c.connect(); sftp = c
        runOnUiThread {
          statusView.text = "已连接 · 点文件=复制到另一栏，滑动=多选"
          refreshAll()
        }
      } catch (t: Throwable) {
        runOnUiThread {
          statusView.text = "连接失败：${t.message}"
        }
      }
    }.start()
  }

  private fun refreshAll() { refreshLocal(); refreshRemote() }

  /** 切换本地根目录域喵 */
  private fun toggleLocalScope() {
    localScope = if (localScope == FbScope.SDCARD) FbScope.CHROOT else FbScope.SDCARD
    localDir = if (localScope == FbScope.SDCARD) SDCARD_ROOT else CHROOT_ROOT
    localHistory.clear()
    clearSelection(FbSide.LOCAL)
    refreshLocal()
  }

  /** 本地列目录（一律用 root）喵 */
  private fun refreshLocal() {
    val seq = ++localRefreshSeq
    leftPath.text = localDir
    // 先清掉旧条目，避免旧列表残留在界面上喵
    localEntries = emptyList()
    renderList(FbSide.LOCAL, emptyList())
    val listing = NhScripts.suRaw("ls -1a '$localDir' 2>/dev/null").second
    val names = listing.lines().map { it.trim() }
      .filter { it.isNotBlank() && it != "." && it != ".." }
    val entries = ArrayList<FbEntry>()
    for (nm in names) {
      val p = if (localDir == "/") "/$nm" else "$localDir/$nm"
      // 符号链接单独标记，之后不跟随它喵
      val isLink = NhScripts.suRaw("[ -L '$p' ] && echo L || echo N").second.trim() == "L"
      val isDir = NhScripts.suRaw("[ -d '$p' ] && echo D || echo F").second.trim() == "D"
      val sz = if (!isDir) {
        NhScripts.suRaw("stat -c %s '$p' 2>/dev/null || echo 0").second.trim().toLongOrNull() ?: 0
      } else 0
      entries.add(FbEntry(nm, isDir, sz, link = isLink))
    }
    if (seq != localRefreshSeq) return
    localEntries = entries
    renderList(FbSide.LOCAL, FbFilter.filter(entries, localFilter))
  }

  /** 远程列目录喵 */
  private fun refreshRemote() {
    val seq = ++remoteRefreshSeq
    val dir = remoteDir
    rightPath.text = dir
    // 先清掉旧条目和内存里的旧列表，上传后不会残留旧文件喵
    remoteEntries = emptyList()
    renderList(FbSide.REMOTE, emptyList())
    val c = sftp
    if (c == null) return
    Thread {
      val entries = runCatching { c.ls(dir) }.getOrDefault(emptyList())
      runOnUiThread {
        // 过期结果（期间又发起了新的刷新）直接丢弃喵
        if (seq != remoteRefreshSeq || dir != remoteDir) return@runOnUiThread
        remoteEntries = entries.map {
          FbEntry(it.name, it.isDir, it.size, it.mtime, it.isLink)
        }
        // 列表变了，把已经不存在的选中项清掉喵
        remoteSelected.retainAll(remoteEntries.map { it.name }.toSet())
        renderList(FbSide.REMOTE, FbFilter.filter(remoteEntries, remoteFilter))
      }
    }.start()
  }

  /** 渲染一栏喵 */
  private fun renderList(side: FbSide, entries: List<FbEntry>) {
    val list = if (side == FbSide.LOCAL) localList else rightList
    val selected = if (side == FbSide.LOCAL) localSelected else remoteSelected
    val multi = if (side == FbSide.LOCAL) localMulti else remoteMulti
    list.removeAllViews()

    // 顶部：返回上级 + 当前过滤提示喵
    val filter = if (side == FbSide.LOCAL) localFilter else remoteFilter
    if (filter.isNotBlank()) {
      list.addView(TextView(this).apply {
        text = "过滤：$filter"; textSize = 11f
        setTextColor(Color.parseColor("#DDE2E8"))
        setPadding(GlassUi.dp(this@SftpBrowserActivity, 10), 8,
          GlassUi.dp(this@SftpBrowserActivity, 10), 8)
        isClickable = true
        setOnClickListener { if (side == FbSide.LOCAL) localFilter = "" else remoteFilter = ""; refreshAll() }
      })
    }

    if (entries.isEmpty()) {
      list.addView(emptyRow("（空目录）")); return
    }
    for (e in entries) {
      list.addView(entryRow(e, side, selected.contains(e.name), multi))
    }
    updateMultiBar()
  }

  private fun emptyRow(text: String): TextView = TextView(this).apply {
    this.text = text; textSize = 12.5f; setTextColor(Color.parseColor("#B9C0C9"))
    setPadding(GlassUi.dp(this@SftpBrowserActivity, 10), 10,
      GlassUi.dp(this@SftpBrowserActivity, 10), 10)
  }

  /** 一行条目喵 */
  private fun entryRow(e: FbEntry, side: FbSide, selected: Boolean, multi: Boolean): View {
    val dp = { v: Int -> GlassUi.dp(this, v) }
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(8), dp(9), dp(8), dp(9))
      background = GradientDrawable().apply {
        cornerRadius = dp(10).toFloat()
        setColor(if (selected) Color.parseColor("#3AFFFFFF") else Color.parseColor("#14FFFFFF"))
      }
      isClickable = true
      setOnClickListener { onEntryClick(e, side) }
      // 长按：多选模式弹批量操作菜单，否则弹单个文件上下文菜单喵
      setOnLongClickListener {
        val multi = if (side == FbSide.LOCAL) localMulti else remoteMulti
        if (multi) showBatchMenu(side) else showContextMenu(e, side)
        true
      }
      // MT 手势：左右滑动任意文件进入多选并选中区间喵
      setOnTouchListener { v, ev -> handleSwipe(v, ev, e, side) }
    }
    row.addView(TextView(this).apply {
      text = when {
        e.link -> "🔗"
        e.isDir -> "📁"
        else -> "📄"
      }
      textSize = 14f
      setPadding(0, 0, dp(6), 0)
    })
    row.addView(TextView(this).apply {
      text = e.name; textSize = 12.5f; setTextColor(Color.WHITE)
      isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    if (!e.isDir) {
      row.addView(TextView(this).apply {
        text = formatSize(e.size); textSize = 10.5f
        setTextColor(Color.parseColor("#B9C0C9"))
      })
    }
    return row
  }

  private fun formatSize(s: Long): String = when {
    s < 1024 -> "${s}B"
    s < 1024 * 1024 -> "${s / 1024}K"
    else -> "${s / 1024 / 1024}M"
  }

  /** 点条目喵：多选模式下切换选中，否则目录进入/文件复制喵 */
  private fun onEntryClick(e: FbEntry, side: FbSide) {
    val multi = if (side == FbSide.LOCAL) localMulti else remoteMulti
    if (multi) { toggleSelect(e, side); return }
    // 符号链接不跟随喵（安全：避免误操作指到别处）
    if (e.link) {
      toast("符号链接：只显示其本身，不跟随进入或复制")
      return
    }
    if (e.isDir) {
      enterDir(e.name, side)
    } else {
      copyAcross(e.name, side, move = false)
    }
  }

  private fun enterDir(name: String, side: FbSide) {
    if (side == FbSide.LOCAL) {
      localHistory.addLast(localDir)
      localDir = if (localDir == "/") "/$name" else "$localDir/$name"
      clearSelection(side); refreshLocal()
    } else {
      remoteHistory.addLast(remoteDir)
      remoteDir = SftpClient.join(remoteDir, name)
      clearSelection(side); refreshRemote()
    }
  }

  /**
   * 滑动手势喵：对齐 MT「左右滑动任意文件进入多选」。
   *
   * - 第一次滑动某个文件：进入多选，把它设为区间锚点并选中喵
   * - 再滑动另一个文件：选中锚点到它之间的**连续区间**喵
   * - 竖滑交给 ScrollView 滚动，不拦截喵
   */
  private fun handleSwipe(v: View, ev: MotionEvent, e: FbEntry, side: FbSide): Boolean {
    when (ev.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        swipeStartX = ev.x; swipeStartY = ev.y; swipeHandled = false
      }
      MotionEvent.ACTION_MOVE -> {
        if (swipeHandled) return true
        val dx = ev.x - swipeStartX
        val dy = ev.y - swipeStartY
        // 横向滑动超过阈值，且横向位移明显大于竖向喵
        if (kotlin.math.abs(dx) > SWIPE_THRESHOLD && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.3f) {
          swipeHandled = true
          swipeSelectRange(e, side)
          return true
        }
      }
      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
        // 已处理滑动就不触发点击喵
        return swipeHandled
      }
    }
    return false
  }

  private var swipeStartX = 0f
  private var swipeStartY = 0f
  private var swipeHandled = false

  /** 滑动选中：锚点到当前项的连续区间喵 */
  private fun swipeSelectRange(e: FbEntry, side: FbSide) {
    val entries = shownEntries(side)
    val selected = selectedSet(side)
    val anchor = if (side == FbSide.LOCAL) localAnchor else remoteAnchor

    if (anchor == null) {
      // 第一次滑动 —— 设为锚点并选中喵
      selected.add(e.name)
      if (side == FbSide.LOCAL) localAnchor = e.name else remoteAnchor = e.name
    } else {
      // 再滑动 —— 选中锚点到当前的区间喵
      val i1 = entries.indexOfFirst { it.name == anchor }
      val i2 = entries.indexOfFirst { it.name == e.name }
      if (i1 >= 0 && i2 >= 0) {
        val from = minOf(i1, i2); val to = maxOf(i1, i2)
        for (i in from..to) selected.add(entries[i].name)
      } else {
        selected.add(e.name)
      }
    }
    setMulti(side, true)
    refreshSide(side)
    toast("已选 ${selected.size} 项 · 再滑一项可选区间")
  }

  private fun toggleSelect(e: FbEntry, side: FbSide) {
    val selected = if (side == FbSide.LOCAL) localSelected else remoteSelected
    if (selected.contains(e.name)) selected.remove(e.name) else selected.add(e.name)
    if (side == FbSide.LOCAL) localMulti = selected.isNotEmpty() else remoteMulti = selected.isNotEmpty()
    refreshSide(side)
  }

  private fun refreshSide(side: FbSide) {
    val entries = if (side == FbSide.LOCAL) localEntries else remoteEntries
    val filter = if (side == FbSide.LOCAL) localFilter else remoteFilter
    renderList(side, FbFilter.filter(entries, filter))
  }

  /** 全选喵 */
  private fun selectAll() {
    activeSide()?.let { side ->
      val entries = shownEntries(side)
      val selected = selectedSet(side)
      entries.forEach { selected.add(it.name) }
      setMulti(side, true); refreshSide(side)
    }
  }

  /** 反选喵 */
  private fun invertSelection() {
    activeSide()?.let { side ->
      val entries = shownEntries(side)
      val selected = selectedSet(side)
      entries.forEach { if (selected.contains(it.name)) selected.remove(it.name) else selected.add(it.name) }
      setMulti(side, true); refreshSide(side)
    }
  }

  /** 类选：选中与当前第一个选中项同扩展名的文件喵 */
  private fun selectSameType() {
    activeSide()?.let { side ->
      val entries = shownEntries(side)
      val selected = selectedSet(side)
      val first = entries.firstOrNull { selected.contains(it.name) }
      val ext = first?.ext().orEmpty()
      if (ext.isBlank()) { toast("先选一个文件再类选"); return@let }
      entries.filter { it.ext() == ext }.forEach { selected.add(it.name) }
      setMulti(side, true); refreshSide(side)
    }
  }

  /** 复制选中的文件到另一栏喵 */
  private fun copySelected() {
    val side = activeSide() ?: return
    val selected = selectedSet(side).toList()
    if (selected.isEmpty()) { toast("没选中文件"); return }
    val move = false
    var done = 0
    Thread {
      for (name in selected) {
        runCatching { copyOne(name, side, move) }.onSuccess { done++ }
      }
      runOnUiThread {
        clearSelection(side)
        statusView.text = "已处理 $done/${selected.size} 个"
        refreshAll()
        toast("已处理 $done/${selected.size} 个")
      }
    }.start()
  }

  /** 清选中喵 */
  private fun clearSelection(side: FbSide? = null) {
    val sides = if (side == null) listOf(FbSide.LOCAL, FbSide.REMOTE) else listOf(side)
    sides.forEach { s ->
      selectedSet(s).clear(); setMulti(s, false)
      if (s == FbSide.LOCAL) localAnchor = null else remoteAnchor = null
    }
    updateMultiBar()
  }

  private fun selectedSet(side: FbSide) = if (side == FbSide.LOCAL) localSelected else remoteSelected
  private fun setMulti(side: FbSide, v: Boolean) {
    if (side == FbSide.LOCAL) localMulti = v else remoteMulti = v
  }
  private fun shownEntries(side: FbSide): List<FbEntry> =
    FbFilter.filter(if (side == FbSide.LOCAL) localEntries else remoteEntries,
      if (side == FbSide.LOCAL) localFilter else remoteFilter)

  /** 当前激活的栏（有多选的那栏，没有就本地）喵 */
  private fun activeSide(): FbSide? = when {
    localMulti -> FbSide.LOCAL
    remoteMulti -> FbSide.REMOTE
    else -> null
  }

  private fun updateMultiBar() {
    multiBar.visibility = if (localMulti || remoteMulti) View.VISIBLE else View.GONE
  }

  /** 复制/移动单个文件喵（带进度对话框 + 同名冲突处理）喵 */
  private fun copyAcross(name: String, side: FbSide, move: Boolean) {
    // 同名冲突检测放到后台线程，避免阻塞 UI 喵
    Thread {
      val conflict = checkConflictAsync(name, side)
      runOnUiThread {
        if (conflict == Conflict.SKIP) {
          statusView.text = "跳过 $name"
          return@runOnUiThread
        }
        startTransfer(name, side, move, conflict == Conflict.REPLACE)
      }
    }.start()
  }

  /** 真正开始传输（进度对话框 + 线程）喵 */
  private fun startTransfer(name: String, side: FbSide, move: Boolean, replace: Boolean) {
    showTransferDialog(if (move) "移动 $name" else "复制 $name")
    transferCancelled = false
    statusView.text = "处理 $name…"

    Thread {
      val result = runCatching {
        copyOne(name, side, move, replace)
      }
      runOnUiThread {
        dismissTransferDialog()
        if (transferCancelled) {
          statusView.text = "已取消 $name"
        } else {
          result.onSuccess {
            statusView.text = "完成 $name"
          }.onFailure {
            statusView.text = "失败：${it.message}"
          }
        }
        refreshAll()
      }
    }.start()
  }

  private enum class Conflict { NONE, REPLACE, SKIP }

  /**
   * 检查目标是否已存在同名项喵（后台线程安全，不阻塞 UI）喵。
   *
   * 注意：对话框在 UI 线程弹出，这里用 latch 等结果 —— 调用方在后台线程，
   * 不能是 UI 线程，否则死锁喵。
   */
  private fun checkConflictAsync(name: String, side: FbSide): Conflict {
    val exists = if (side == FbSide.LOCAL) {
      val c = sftp ?: return Conflict.NONE
      c.exists(SftpClient.join(remoteDir, name))
    } else {
      val f = File(localDir, name)
      if (f.exists()) true else if (localScope == FbScope.CHROOT) {
        NhScripts.suRaw("[ -e '${localDir}/$name' ] && echo y || echo n").second.trim() == "y"
      } else false
    }
    if (!exists) return Conflict.NONE
    val latch = java.util.concurrent.CountDownLatch(1)
    var r = Conflict.SKIP
    runOnUiThread {
      androidx.appcompat.app.AlertDialog.Builder(this)
        .setTitle("目标已存在 $name")
        .setMessage("另一栏已经有一个同名项，要替换它还是跳过？")
        .setPositiveButton("替换") { _, _ -> r = Conflict.REPLACE; latch.countDown() }
        .setNegativeButton("跳过") { _, _ -> r = Conflict.SKIP; latch.countDown() }
        .setOnCancelListener { r = Conflict.SKIP; latch.countDown() }
        .setCancelable(false)
        .show()
    }
    latch.await(2, java.util.concurrent.TimeUnit.MINUTES)
    return r
  }

  private fun showTransferDialog(title: String) {
    val ll = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(GlassUi.dp(this@SftpBrowserActivity, 16), 12,
        GlassUi.dp(this@SftpBrowserActivity, 16), 12)
    }
    val tv = TextView(this).apply {
      text = "0%"
      textSize = 13f
      setTextColor(Color.WHITE)
    }
    val pb = android.widget.ProgressBar(this, null,
      android.R.attr.progressBarStyleHorizontal).apply {
      max = 100
      progress = 0
    }
    ll.addView(tv); ll.addView(pb)
    transferProgressBar = pb; transferTextView = tv
    transferDialog = androidx.appcompat.app.AlertDialog.Builder(this)
      .setTitle(title)
      .setView(ll)
      .setNegativeButton("取消") { _, _ -> transferCancelled = true }
      .setCancelable(false)
      .show()
  }

  private fun dismissTransferDialog() {
    runCatching { transferDialog?.dismiss() }
    transferDialog = null; transferProgressBar = null; transferTextView = null
  }

  private fun updateTransferProgress(percent: Int, bytes: Long, total: Long) {
    runOnUiThread {
      transferProgressBar?.progress = percent.coerceIn(0, 100)
      transferTextView?.text = "$percent%  ($bytes / $total)"
    }
  }

  /** 真正搬文件喵（带进度与取消） */
  private fun copyOne(name: String, side: FbSide, move: Boolean, replace: Boolean = true) {
    val c = sftp ?: throw IllegalStateException("未连接")
    val srcSize = if (side == FbSide.LOCAL) {
      if (localScope == FbScope.CHROOT) {
        NhScripts.suRaw("stat -c %s '$localDir/$name' 2>/dev/null || echo 0").second.trim().toLongOrNull() ?: 0L
      } else {
        File(localDir, name).length()
      }
    } else {
      c.size(SftpClient.join(remoteDir, name))
    }

    if (side == FbSide.LOCAL) {
      // 本地 → 远程（上传）喵
      val dst = SftpClient.join(remoteDir, name)
      if (!replace && c.exists(dst)) return
      if (transferCancelled) return
      val localStream: java.io.InputStream
      if (localScope == FbScope.CHROOT) {
        val stage = File(cacheDir, "up_$name")
        val code = NhScripts.suRaw(
          "cp '$localDir/$name' '${stage.absolutePath}' && chmod 644 '${stage.absolutePath}'"
        ).first
        if (code != 0) throw java.io.IOException("root 读取失败")
        localStream = stage.inputStream()
      } else {
        localStream = File(localDir, name).inputStream()
      }
      localStream.use { input ->
        c.putWithProgress(input, dst, { bytes ->
          val pct = if (srcSize > 0) (bytes * 100 / srcSize).toInt() else 0
          updateTransferProgress(pct, bytes, srcSize)
        }, { transferCancelled })
      }
      if (transferCancelled) {
        // 取消：删掉远程已写了半截的文件喵
        runCatching { c.rm(dst) }
        return
      }
      if (move) NhScripts.suRaw("rm -f '$localDir/$name'")
    } else {
      // 远程 → 本地（下载）喵
      val src = SftpClient.join(remoteDir, name)
      val dstLocal = if (localScope == FbScope.CHROOT) {
        File(cacheDir, "down_$name").also { if (it.exists()) it.delete() }
      } else {
        File(localDir, name)
      }
      dstLocal.outputStream().use { out ->
        c.getWithProgress(src, out, { bytes ->
          val pct = if (srcSize > 0) (bytes * 100 / srcSize).toInt() else 0
          updateTransferProgress(pct, bytes, srcSize)
        }, { transferCancelled })
      }
      if (transferCancelled) {
        // 取消：删掉本地写了一半的文件喵
        if (localScope == FbScope.CHROOT) dstLocal.delete() else dstLocal.delete()
        return
      }
      if (localScope == FbScope.CHROOT) {
        val code = NhScripts.suRaw(
          "mkdir -p '$localDir'; cp '${dstLocal.absolutePath}' '$localDir/$name' && chmod 644 '$localDir/$name'"
        ).first
        if (code != 0) throw java.io.IOException("root 写入失败")
        dstLocal.delete()
      }
      if (move) c.rm(src)
    }
  }

  /** 返回上级喵 */
  private fun goUp() {
    // 本地栏优先喵
    if (localHistory.isNotEmpty()) {
      localDir = localHistory.removeLast(); refreshLocal()
    } else if (remoteHistory.isNotEmpty()) {
      remoteDir = remoteHistory.removeLast(); refreshRemote()
    } else {
      toast("已经在根目录")
    }
  }

  /** 同步：把远程栏同步到当前本地路径喵 */
  private fun sync() {
    remoteDir = localDir
    remoteHistory.clear()
    // 远程路径可能不是合法 SFTP 路径，同步过去后刷新喵
    Thread {
      val entries = runCatching { sftp?.ls(remoteDir) ?: emptyList() }.getOrDefault(emptyList())
      runOnUiThread {
        remoteEntries = entries.map { FbEntry(it.name, it.isDir, it.size, it.mtime, it.isLink) }
        renderList(FbSide.REMOTE, FbFilter.filter(remoteEntries, remoteFilter))
        rightPath.text = remoteDir
        toast("已同步到 $remoteDir")
      }
    }.start()
  }

  /** 书签喵 */
  private fun bookmarksDialog() {
    val side = FbSide.LOCAL
    val items = FbBookmarks.list(this, side).toMutableList()
    val display = if (items.isEmpty()) arrayOf("（暂无书签）") else items.toTypedArray()
    AlertDialog.Builder(this)
      .setTitle("书签 · 本机")
      .setItems(display) { _, which ->
        if (items.isEmpty()) return@setItems
        localHistory.addLast(localDir); localDir = items[which]; refreshLocal()
      }
      .setNeutralButton("添加当前路径") { _, _ ->
        FbBookmarks.add(this, side, localDir); toast("已添加书签")
      }
      .setNegativeButton("管理") { _, _ -> manageBookmarks(side) }
      .show()
  }

  private fun manageBookmarks(side: FbSide) {
    val items = FbBookmarks.list(this, side).toTypedArray()
    if (items.isEmpty()) { toast("暂无书签"); return }
    AlertDialog.Builder(this)
      .setTitle("删除书签")
      .setItems(items) { _, which ->
        FbBookmarks.remove(this, side, items[which]); toast("已删除")
      }
      .show()
  }

  /** 过滤喵 */
  private fun filterDialog() {
    val et = EditText(this).apply {
      hint = "关键字 / !排除 / /正则 / !/正则"
    }
    AlertDialog.Builder(this)
      .setTitle("过滤（长按同步进入）")
      .setView(et)
      .setMessage("普通=包含，!开头=排除，/开头=正则，!/开头=正则排除")
      .setPositiveButton("应用到本机") { _, _ ->
        localFilter = et.text?.toString()?.trim().orEmpty(); refreshSide(FbSide.LOCAL)
      }
      .setNeutralButton("应用到远程") { _, _ ->
        remoteFilter = et.text?.toString()?.trim().orEmpty(); refreshSide(FbSide.REMOTE)
      }
      .setNegativeButton("清除") { _, _ ->
        localFilter = ""; remoteFilter = ""; refreshAll()
      }
      .show()
  }

  /** 路径跳转（长按路径栏）喵 */
  private fun pathJumpDialog(side: FbSide) {
    val current = if (side == FbSide.LOCAL) localDir else remoteDir
    val et = EditText(this).apply { setText(current) }
    AlertDialog.Builder(this)
      .setTitle("跳转到路径")
      .setView(et)
      .setPositiveButton("跳转") { _, _ ->
        val path = et.text?.toString()?.trim().orEmpty()
        if (path.isBlank()) return@setPositiveButton
        if (side == FbSide.LOCAL) {
          localHistory.addLast(localDir); localDir = path; refreshLocal()
        } else {
          remoteHistory.addLast(remoteDir); remoteDir = path; refreshRemote()
        }
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /** 新建目录喵 */
  private fun mkdirDialog() {
    val et = EditText(this).apply { hint = "目录名" }
    AlertDialog.Builder(this)
      .setTitle("新建目录（远程）")
      .setView(et)
      .setPositiveButton("创建") { _, _ ->
        val name = et.text?.toString()?.trim().orEmpty()
        if (name.isBlank()) return@setPositiveButton
        val c = sftp ?: return@setPositiveButton
        Thread {
          runCatching { c.mkdir(SftpClient.join(remoteDir, name)) }
            .onSuccess { runOnUiThread { refreshRemote() } }
            .onFailure { runOnUiThread { toast("失败：${it.message}") } }
        }.start()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /**
   * 批量操作菜单喵：多选状态下长按任意选中项弹出。
   * 对齐 MT 的批量复制/移动/删除/压缩/重命名/添加书签等喵。
   */
  private fun showBatchMenu(side: FbSide) {
    val selected = selectedSet(side).toList()
    if (selected.isEmpty()) { toast("没选中文件"); return }
    val items = arrayOf(
      "复制 ${selected.size} 项 ->", "移动 ${selected.size} 项 ->",
      "删除选中", "批量重命名", "批量压缩", "添加书签", "全选", "反选", "类选",
    )
    val icons = arrayOf("📋", "✂", "🗑", "✏", "📦", "🔖", "☑", "🔄", "🏷")
    val display = items.mapIndexed { i, t -> "${icons[i]}  $t" }.toTypedArray()
    AlertDialog.Builder(this)
      .setTitle("已选 ${selected.size} 项")
      .setItems(display) { _, which ->
        when (which) {
          0 -> batchCopy(side, move = false)
          1 -> batchCopy(side, move = true)
          2 -> batchDelete(side)
          3 -> batchRename(side)
          4 -> batchCompress(side)
          5 -> {
            val path = if (side == FbSide.LOCAL) localDir else remoteDir
            FbBookmarks.add(this, side, path); toast("已添加当前目录书签")
          }
          6 -> selectAll()
          7 -> invertSelection()
          8 -> selectSameType()
        }
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /** 批量复制/移动到另一栏喵 */
  private fun batchCopy(side: FbSide, move: Boolean) {
    val selected = selectedSet(side).toList()
    if (selected.isEmpty()) return
    var done = 0
    Thread {
      for (name in selected) {
        runCatching { copyOne(name, side, move) }.onSuccess { done++ }
      }
      runOnUiThread {
        clearSelection(side)
        statusView.text = "已${if (move) "移动" else "复制"} $done/${selected.size} 项"
        refreshAll()
        toast("已${if (move) "移动" else "复制"} $done/${selected.size} 项")
      }
    }.start()
  }

  /** 批量删除选中项喵 */
  private fun batchDelete(side: FbSide) {
    val selected = selectedSet(side).toList()
    if (selected.isEmpty()) return
    AlertDialog.Builder(this)
      .setTitle("删除选中的 ${selected.size} 项？")
      .setPositiveButton("删除") { _, _ ->
        Thread {
          var done = 0
          for (name in selected) {
            val e = shownEntries(side).firstOrNull { it.name == name }
            runCatching {
              if (side == FbSide.LOCAL) {
                val path = if (localDir == "/") "/$name" else "$localDir/$name"
                // 符号链接只删链接本身，绝不递归喵
                val cmd = if (e?.link == true) "rm -f '$path'"
                          else if (e?.isDir == true) "rm -rf '$path'"
                          else "rm -f '$path'"
                if (NhScripts.suRaw(cmd).first == 0) done++
              } else {
                val c = sftp ?: return@runCatching
                val path = SftpClient.join(remoteDir, name)
                if (e?.link == true) c.rm(path)
                else if (e?.isDir == true) c.rmdir(path)
                else c.rm(path)
                done++
              }
            }
          }
          runOnUiThread {
            clearSelection(side); refreshSide(side)
            toast("已删除 $done 项")
          }
        }.start()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /** 批量重命名喵：给选中项加统一前缀喵 */
  private fun batchRename(side: FbSide) {
    val selected = selectedSet(side).toList()
    if (selected.isEmpty()) return
    val et = EditText(this).apply { hint = "统一前缀" }
    AlertDialog.Builder(this)
      .setTitle("批量重命名（${selected.size} 项）")
      .setMessage("给每个选中文件名前加上这个前缀")
      .setView(et)
      .setPositiveButton("确定") { _, _ ->
        val prefix = et.text?.toString()?.trim().orEmpty()
        if (prefix.isBlank()) return@setPositiveButton
        Thread {
          var done = 0
          for (name in selected) {
            runCatching {
              val to = prefix + name
              if (side == FbSide.LOCAL) {
                val from = if (localDir == "/") "/$name" else "$localDir/$name"
                val dest = if (localDir == "/") "/$to" else "$localDir/$to"
                if (NhScripts.suRaw("mv '$from' '$dest'").first == 0) done++
              } else {
                val c = sftp ?: return@runCatching
                c.rename(SftpClient.join(remoteDir, name), SftpClient.join(remoteDir, to))
                done++
              }
            }
          }
          runOnUiThread { clearSelection(side); refreshSide(side); toast("已重命名 $done 项") }
        }.start()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /** 批量压缩：本地选中项打包成一个 tar.gz 喵 */
  private fun batchCompress(side: FbSide) {
    val selected = selectedSet(side).toList()
    if (selected.isEmpty()) return
    if (side == FbSide.REMOTE) { toast("远程批量压缩暂不支持，请先下载到本地"); return }
    val et = EditText(this).apply { setText("batch_${System.currentTimeMillis() / 1000}.tar.gz") }
    AlertDialog.Builder(this)
      .setTitle("批量压缩（${selected.size} 项）")
      .setView(et)
      .setPositiveButton("压缩") { _, _ ->
        val out = et.text?.toString()?.trim().orEmpty()
        if (out.isBlank()) return@setPositiveButton
        val namesArg = selected.joinToString(" ") { "'${it.replace("'", "'\\''")}'" }
        Thread {
          val code = NhScripts.suRaw(
            "cd '$localDir' && tar -czf '$out' $namesArg 2>/dev/null; echo $?"
          ).first
          runOnUiThread {
            clearSelection(side); refreshSide(side)
            toast(if (code == 0) "已压缩到 $out" else "压缩失败")
          }
        }.start()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /**
   * MT 风格上下文菜单喵。
   *
   * 对齐截图里那套：复制/移动/删除/重命名/压缩/属性/分享/添加书签/打开方式。
   * 长按任意文件（普通模式）弹出喵。
   */
  private fun showContextMenu(e: FbEntry, side: FbSide) {
    val items = arrayOf(
      "复制 ->", "移动 ->", "删除", "重命名", "压缩", "属性", "分享", "添加书签", "打开方式",
    )
    val icons = arrayOf("📋", "✂", "🗑", "✏", "📦", "ⓘ", "↗", "🔖", "👁")
    val display = items.mapIndexed { i, t -> "${icons[i]}  $t" }.toTypedArray()
    AlertDialog.Builder(this)
      .setTitle(e.name)
      .setItems(display) { _, which ->
        when (which) {
          0 -> copyAcross(e.name, side, move = false)
          1 -> copyAcross(e.name, side, move = true)
          2 -> deleteEntry(e, side)
          3 -> renameEntry(e, side)
          4 -> compressEntry(e, side)
          5 -> showProperties(e, side)
          6 -> shareEntry(e, side)
          7 -> {
            val path = if (side == FbSide.LOCAL) {
              if (localDir == "/") "/${e.name}" else "$localDir/${e.name}"
            } else SftpClient.join(remoteDir, e.name)
            FbBookmarks.add(this, side, path)
            toast("已添加书签")
          }
          8 -> openWith(e, side)
        }
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /** 删除条目（本栏）喵 */
  private fun deleteEntry(e: FbEntry, side: FbSide) {
    AlertDialog.Builder(this)
      .setTitle("删除 ${e.name}？")
      .setPositiveButton("删除") { _, _ ->
        Thread {
          val ok = runCatching {
            if (side == FbSide.LOCAL) {
              val path = if (localDir == "/") "/${e.name}" else "$localDir/${e.name}"
              val cmd = if (e.isDir) "rm -rf '$path'" else "rm -f '$path'"
              NhScripts.suRaw(cmd).first == 0
            } else {
              val c = sftp ?: return@runCatching false
              val path = SftpClient.join(remoteDir, e.name)
              if (e.isDir) c.rmdir(path) else c.rm(path); true
            }
          }.getOrDefault(false)
          runOnUiThread {
            toast(if (ok) "已删除" else "删除失败")
            refreshSide(side)
          }
        }.start()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /** 重命名条目（本栏）喵 */
  private fun renameEntry(e: FbEntry, side: FbSide) {
    val et = EditText(this).apply { setText(e.name) }
    AlertDialog.Builder(this)
      .setTitle("重命名")
      .setView(et)
      .setPositiveButton("确定") { _, _ ->
        val to = et.text?.toString()?.trim().orEmpty()
        if (to.isBlank() || to == e.name) return@setPositiveButton
        Thread {
          val ok = runCatching {
            if (side == FbSide.LOCAL) {
              val from = if (localDir == "/") "/${e.name}" else "$localDir/${e.name}"
              val dest = if (localDir == "/") "/$to" else "$localDir/$to"
              NhScripts.suRaw("mv '$from' '$dest'").first == 0
            } else {
              val c = sftp ?: return@runCatching false
              c.rename(SftpClient.join(remoteDir, e.name), SftpClient.join(remoteDir, to)); true
            }
          }.getOrDefault(false)
          runOnUiThread { toast(if (ok) "已重命名" else "重命名失败"); refreshSide(side) }
        }.start()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /** 压缩条目喵（本地用 tar.gz，远程提示） */
  private fun compressEntry(e: FbEntry, side: FbSide) {
    if (side == FbSide.REMOTE) { toast("远程压缩暂不支持，请先下载到本地"); return }
    val src = if (localDir == "/") "/${e.name}" else "$localDir/${e.name}"
    val dst = "$src.tar.gz"
    Thread {
      val code = NhScripts.suRaw(
        "cd '$localDir' && tar -czf '${e.name}.tar.gz' '${e.name}' 2>/dev/null; echo $?"
      ).first
      runOnUiThread {
        toast(if (code == 0) "已压缩到 ${e.name}.tar.gz" else "压缩失败")
        refreshSide(side)
      }
    }.start()
  }

  /** 属性喵 */
  private fun showProperties(e: FbEntry, side: FbSide) {
    val path = if (side == FbSide.LOCAL) {
      if (localDir == "/") "/${e.name}" else "$localDir/${e.name}"
    } else SftpClient.join(remoteDir, e.name)
    val sb = StringBuilder()
    sb.append("名称：${e.name}\n")
      .append("路径：$path\n")
      .append("类型：${if (e.isDir) "文件夹" else "文件"}\n")
    if (!e.isDir) sb.append("大小：${formatSize(e.size)}（${e.size} 字节）\n")
    if (e.mtime > 0) {
      val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
      sb.append("修改时间：${fmt.format(java.util.Date(e.mtime))}\n")
    }
    if (side == FbSide.LOCAL) {
      val info = NhScripts.suRaw("stat -c '权限：%A%n所有者：%U%n组：%G' '$path' 2>/dev/null").second
      sb.append(info)
    }
    AlertDialog.Builder(this).setTitle("属性").setMessage(sb.toString())
      .setPositiveButton("确定", null).show()
  }

  /** 分享喵 */
  private fun shareEntry(e: FbEntry, side: FbSide) {
    if (side == FbSide.REMOTE) { toast("请先下载到本地再分享"); return }
    val path = if (localDir == "/") "/${e.name}" else "$localDir/${e.name}"
    val staged = File(cacheDir, e.name)
    Thread {
      val ok = NhScripts.suRaw("cp '$path' '${staged.absolutePath}' && chmod 644 '${staged.absolutePath}'").first == 0
      runOnUiThread {
        if (!ok) { toast("无法读取文件"); return@runOnUiThread }
        try {
          val uri = androidx.core.content.FileProvider.getUriForFile(
            this, "$packageName.fileprovider", staged)
          val intent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
          startActivity(Intent.createChooser(intent, "分享 ${e.name}"))
        } catch (t: Throwable) { toast("分享失败：${t.message}") }
      }
    }.start()
  }

  /** 打开方式喵 */
  private fun openWith(e: FbEntry, side: FbSide) {
    if (side == FbSide.REMOTE) { toast("请先下载到本地再打开"); return }
    val path = if (localDir == "/") "/${e.name}" else "$localDir/${e.name}"
    val staged = File(cacheDir, e.name)
    Thread {
      val ok = NhScripts.suRaw("cp '$path' '${staged.absolutePath}' && chmod 644 '${staged.absolutePath}'").first == 0
      runOnUiThread {
        if (!ok) { toast("无法读取文件"); return@runOnUiThread }
        try {
          val uri = androidx.core.content.FileProvider.getUriForFile(
            this, "$packageName.fileprovider", staged)
          val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
          startActivity(Intent.createChooser(intent, "打开 ${e.name}"))
        } catch (t: Throwable) { toast("没有可打开的应用：${t.message}") }
      }
    }.start()
  }

  /** 更多菜单喵 */
  private fun moreMenu() {
    val actions = arrayOf("删除（远程选中/首个）", "重命名（远程）", "添加当前路径到书签")
    AlertDialog.Builder(this)
      .setTitle("更多操作")
      .setItems(actions) { _, which ->
        when (which) {
          0 -> deleteRemote()
          1 -> renameRemote()
          2 -> { FbBookmarks.add(this, FbSide.LOCAL, localDir); toast("已添加书签") }
        }
      }
      .show()
  }

  private fun deleteRemote() {
    val c = sftp ?: return
    val names = remoteSelected.toList().ifEmpty {
      remoteEntries.firstOrNull()?.let { listOf(it.name) } ?: emptyList()
    }
    if (names.isEmpty()) { toast("没有可删除项"); return }
    Thread {
      names.forEach { n ->
        runCatching {
          val e = remoteEntries.firstOrNull { it.name == n }
          val p = SftpClient.join(remoteDir, n)
          if (e?.isDir == true) c.rmdir(p) else c.rm(p)
        }
      }
      runOnUiThread { clearSelection(FbSide.REMOTE); refreshRemote(); toast("已删除 ${names.size} 项") }
    }.start()
  }

  private fun renameRemote() {
    val c = sftp ?: return
    val name = remoteSelected.firstOrNull() ?: remoteEntries.firstOrNull()?.name
    if (name == null) { toast("没有可重命名项"); return }
    val et = EditText(this).apply { setText(name) }
    AlertDialog.Builder(this)
      .setTitle("重命名（远程）")
      .setView(et)
      .setPositiveButton("确定") { _, _ ->
        val to = et.text?.toString()?.trim().orEmpty()
        if (to.isBlank()) return@setPositiveButton
        Thread {
          runCatching {
            c.rename(SftpClient.join(remoteDir, name), SftpClient.join(remoteDir, to))
          }.onSuccess { runOnUiThread { refreshRemote() } }
            .onFailure { runOnUiThread { toast("失败：${it.message}") } }
        }.start()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

  companion object {
    private const val SWIPE_THRESHOLD = 40f
  }

  override fun onDestroy() {
    super.onDestroy()
    sftp?.disconnect(); sftp = null
  }
}
