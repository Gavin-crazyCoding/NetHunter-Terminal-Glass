package com.offsec.nhterm.ssh

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.JellyTouch
import java.io.File

/**
 * 双栏 SFTP 文件管理器喵。
 *
 * 左边 = 本机，右边 = 远程（SSH）喵。
 * 点左边文件 → 复制到右边；点右边文件 → 复制到左边喵。
 * 支持进目录、返回上级、刷新、新建目录、删除喵。
 *
 * UI 沿用 nhterm 的流体玻璃风格：深色玻璃卡片 + 细亮边 + 20dp 圆角喵。
 */
class SftpBrowserActivity : AppCompatActivity() {

  private lateinit var target: SshTarget
  private var sftp: SftpClient? = null

  // 左右两栏状态喵
  private var localDir = "/sdcard"
  private var remoteDir = "/"

  private lateinit var leftList: LinearLayout
  private lateinit var rightList: LinearLayout
  private lateinit var leftPath: TextView
  private lateinit var rightPath: TextView
  private lateinit var statusView: TextView

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val host = intent.getStringExtra("host") ?: ""
    val port = intent.getIntExtra("port", 22)
    val user = intent.getStringExtra("user") ?: ""
    val pass = intent.getStringExtra("pass") ?: ""
    val name = intent.getStringExtra("name") ?: ""
    if (host.isBlank() || user.isBlank()) {
      finish()
      return
    }
    target = SshTarget(host, port, user, pass, name = name)

    buildUi()
    connect()
  }

  /** 搭界面喵（不用 GlassUi.page 的 ScrollView —— 双栏需要撑满高度喵） */
  private fun buildUi() {
    val dp = { v: Int -> GlassUi.dp(this, v) }

    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(Color.parseColor("#0E1418"))
    }

    // ---- 标题栏喵 ----
    val header = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(12), dp(14), dp(16), dp(14))
    }
    val back = TextView(this).apply {
      text = "←"
      textSize = 22f
      setTextColor(Color.WHITE)
      setPadding(dp(8), dp(4), dp(12), dp(4))
      isClickable = true
      setOnClickListener { finish() }
    }
    JellyTouch.attach(back, 0.9f)
    header.addView(back)
    header.addView(TextView(this).apply {
      text = "SFTP · ${target.title}"
      textSize = 20f
      setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
    })
    root.addView(header)

    // ---- 状态行喵 ----
    statusView = TextView(this).apply {
      text = "正在连接…"
      textSize = 12.5f
      setTextColor(Color.parseColor("#9FC4D8"))
      setPadding(dp(16), dp(4), dp(16), dp(8))
    }
    root.addView(statusView)

    // ---- 双栏容器喵（撑满剩余高度）----
    val cols = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(dp(6), 0, dp(6), 0)
    }
    val left = buildPane("本机", isLocal = true)
    cols.addView(left.first, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    leftPath = left.second
    val right = buildPane("远程", isLocal = false)
    cols.addView(right.first, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    rightPath = right.second
    root.addView(cols, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
    ))

    // ---- 底部操作栏喵 ----
    val bar = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(dp(6), dp(8), dp(6), dp(8))
    }
    bar.addView(smallBtn("刷新") { refreshAll() })
    bar.addView(smallBtn("新建目录") { mkdirDialog() })
    bar.addView(smallBtn("删除") { deleteDialog() })
    root.addView(bar)

    setContentView(root)

    // 本地列表**立即**填充喵 —— 不要等 SFTP 连接成功，
    // 否则连接失败时左边一直是空的喵。
    refreshLocal()
  }

  /** 一栏喵：标题路径 + 可滚动列表喵 */
  private fun buildPane(title: String, isLocal: Boolean): Pair<View, TextView> {
    val pane = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(GlassUi.dp(this@SftpBrowserActivity, 4), GlassUi.dp(this@SftpBrowserActivity, 4),
        GlassUi.dp(this@SftpBrowserActivity, 4), GlassUi.dp(this@SftpBrowserActivity, 4))
    }

    val header = TextView(this).apply {
      text = title
      textSize = 12f
      setTextColor(Color.parseColor("#9FC4D8"))
      setPadding(GlassUi.dp(this@SftpBrowserActivity, 8), 0,
        GlassUi.dp(this@SftpBrowserActivity, 8), GlassUi.dp(this@SftpBrowserActivity, 2))
    }
    pane.addView(header)

    val pathView = TextView(this).apply {
      text = if (isLocal) localDir else remoteDir
      textSize = 11f
      setTextColor(Color.parseColor("#7FA8BC"))
      isSingleLine = true
      ellipsize = TextUtils.TruncateAt.START
      setPadding(GlassUi.dp(this@SftpBrowserActivity, 8), 0,
        GlassUi.dp(this@SftpBrowserActivity, 8), GlassUi.dp(this@SftpBrowserActivity, 4))
    }
    pane.addView(pathView)

    val scroll = ScrollView(this).apply {
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
      )
    }
    val list = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
    }
    scroll.addView(list)
    pane.addView(scroll)

    if (isLocal) leftList = list else rightList = list
    return pane to pathView
  }

  private fun smallBtn(text: String, onClick: () -> Unit): View {
    val b = TextView(this).apply {
      this.text = text
      textSize = 12.5f
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(GlassUi.dp(this@SftpBrowserActivity, 10), GlassUi.dp(this@SftpBrowserActivity, 8),
        GlassUi.dp(this@SftpBrowserActivity, 10), GlassUi.dp(this@SftpBrowserActivity, 8))
      background = GlassUi.glassBlock(this@SftpBrowserActivity)
      isClickable = true
      setOnClickListener { onClick() }
    }
    JellyTouch.attach(b, 0.97f)
    return b.apply {
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
  }

  /** 连接 SFTP 喵 */
  private fun connect() {
    statusView.text = "正在连接 ${target.user}@${target.host}…"
    Thread {
      try {
        val c = SftpClient(target)
        c.connect()
        sftp = c
        runOnUiThread {
          statusView.text = "已连接 · 点文件=复制到另一边，点目录=进入"
          refreshAll()
        }
      } catch (t: Throwable) {
        runOnUiThread {
          statusView.text = "连接失败：${t.message}"
          Toast.makeText(this, "SFTP 连接失败：${t.message}", Toast.LENGTH_LONG).show()
        }
      }
    }.start()
  }

  /** 刷新两栏喵 */
  private fun refreshAll() {
    refreshLocal()
    refreshRemote()
  }

  private fun refreshLocal() {
    leftPath.text = localDir
    leftList.removeAllViews()
    val dir = File(localDir)
    val entries = runCatching { dir.listFiles()?.toList() ?: emptyList() }.getOrDefault(emptyList())
      .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
    if (entries.isEmpty()) {
      leftList.addView(emptyRow("（空目录）"))
      return
    }
    for (f in entries) {
      leftList.addView(entryRow(f.name, f.isDirectory, f.length(), isLocal = true))
    }
  }

  private fun refreshRemote() {
    rightPath.text = remoteDir
    rightList.removeAllViews()
    val c = sftp
    if (c == null) {
      rightList.addView(emptyRow("未连接"))
      return
    }
    Thread {
      val entries = runCatching { c.ls(remoteDir) }.getOrNull()
      runOnUiThread {
        rightList.removeAllViews()
        if (entries == null) {
          rightList.addView(emptyRow("读取失败"))
          return@runOnUiThread
        }
        if (entries.isEmpty()) {
          rightList.addView(emptyRow("（空目录）"))
          return@runOnUiThread
        }
        for (e in entries) {
          rightList.addView(entryRow(e.name, e.isDir, e.size, isLocal = false))
        }
      }
    }.start()
  }

  private fun emptyRow(text: String): TextView =
    TextView(this).apply {
      this.text = text
      textSize = 12.5f
      setTextColor(Color.parseColor("#7FA8BC"))
      setPadding(GlassUi.dp(this@SftpBrowserActivity, 10), GlassUi.dp(this@SftpBrowserActivity, 10),
        GlassUi.dp(this@SftpBrowserActivity, 10), GlassUi.dp(this@SftpBrowserActivity, 10))
    }

  /** 一行文件/目录喵 */
  private fun entryRow(name: String, isDir: Boolean, size: Long, isLocal: Boolean): View {
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(GlassUi.dp(this@SftpBrowserActivity, 8), GlassUi.dp(this@SftpBrowserActivity, 9),
        GlassUi.dp(this@SftpBrowserActivity, 8), GlassUi.dp(this@SftpBrowserActivity, 9))
      background = GradientDrawable().apply {
        cornerRadius = GlassUi.dp(this@SftpBrowserActivity, 10).toFloat()
        setColor(Color.parseColor("#14FFFFFF"))
      }
      isClickable = true
      setOnClickListener { onEntryClick(name, isDir, isLocal) }
      setOnLongClickListener {
        if (!isDir) {
          copyAcross(name, isLocal)
          true
        } else false
      }
    }

    val icon = TextView(this).apply {
      text = if (isDir) "📁" else "📄"
      textSize = 14f
      setPadding(0, 0, GlassUi.dp(this@SftpBrowserActivity, 6), 0)
    }
    row.addView(icon)

    row.addView(TextView(this).apply {
      text = name
      textSize = 12.5f
      setTextColor(Color.WHITE)
      isSingleLine = true
      ellipsize = TextUtils.TruncateAt.MIDDLE
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })

    if (!isDir) {
      row.addView(TextView(this).apply {
        text = formatSize(size)
        textSize = 10.5f
        setTextColor(Color.parseColor("#7FA8BC"))
      })
    }
    return row
  }

  private fun formatSize(s: Long): String = when {
    s < 1024 -> "${s}B"
    s < 1024 * 1024 -> "${s / 1024}K"
    else -> "${s / 1024 / 1024}M"
  }

  /** 点条目喵：目录=进入，文件=复制到另一边喵 */
  private fun onEntryClick(name: String, isDir: Boolean, isLocal: Boolean) {
    if (isDir) {
      if (isLocal) {
        localDir = if (localDir == "/") "/$name" else "$localDir/$name"
        refreshLocal()
      } else {
        remoteDir = SftpClient.join(remoteDir, name)
        refreshRemote()
      }
    } else {
      copyAcross(name, isLocal)
    }
  }

  /** 把文件复制到另一边喵 */
  private fun copyAcross(name: String, isLocal: Boolean) {
    val c = sftp
    if (c == null) {
      Toast.makeText(this, "未连接", Toast.LENGTH_SHORT).show()
      return
    }
    if (isLocal) {
      // 本地 → 远程喵
      val src = File(localDir, name)
      val dst = SftpClient.join(remoteDir, name)
      statusView.text = "上传 $name → $dst"
      Thread {
        runCatching {
          src.inputStream().use { c.put(it, dst) }
        }.onSuccess {
          runOnUiThread {
            statusView.text = "已上传 $name"
            refreshRemote()
          }
        }.onFailure {
          runOnUiThread { statusView.text = "上传失败：${it.message}" }
        }
      }.start()
    } else {
      // 远程 → 本地喵
      val src = SftpClient.join(remoteDir, name)
      val dst = File(localDir, name)
      statusView.text = "下载 $name → ${dst.absolutePath}"
      Thread {
        runCatching {
          dst.outputStream().use { out -> c.get(src, out) }
        }.onSuccess {
          runOnUiThread {
            statusView.text = "已下载 $name"
            refreshLocal()
          }
        }.onFailure {
          runOnUiThread { statusView.text = "下载失败：${it.message}" }
        }
      }.start()
    }
  }

  /** 新建目录对话框喵 */
  private fun mkdirDialog() {
    val et = EditText(this).apply { hint = "目录名" }
    AlertDialog.Builder(this)
      .setTitle("新建目录")
      .setView(et)
      .setPositiveButton("创建") { _, _ ->
        val name = et.text?.toString()?.trim().orEmpty()
        if (name.isBlank()) return@setPositiveButton
        val c = sftp ?: return@setPositiveButton
        Thread {
          runCatching { c.mkdir(SftpClient.join(remoteDir, name)) }
            .onSuccess { runOnUiThread { refreshRemote() } }
            .onFailure { runOnUiThread { Toast.makeText(this, "失败：${it.message}", Toast.LENGTH_SHORT).show() } }
        }.start()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  /** 删除对话框喵 */
  private fun deleteDialog() {
    val c = sftp ?: return
    val entries = runCatching { c.ls(remoteDir) }.getOrNull() ?: return
    val names = entries.map { it.name }.toTypedArray()
    if (names.isEmpty()) return
    AlertDialog.Builder(this)
      .setTitle("删除远程文件")
      .setItems(names) { _, which ->
        val name = names[which]
        Thread {
          runCatching { c.rm(SftpClient.join(remoteDir, name)) }
            .onSuccess { runOnUiThread { refreshRemote() } }
            .onFailure { runOnUiThread { Toast.makeText(this, "失败：${it.message}", Toast.LENGTH_SHORT).show() } }
        }.start()
      }
      .setNegativeButton("取消", null)
      .show()
  }

  override fun onDestroy() {
    super.onDestroy()
    sftp?.disconnect()
    sftp = null
  }
}
