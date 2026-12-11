package com.offsec.nhterm.ui.editor

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.Spannable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.offsec.nhterm.R
import com.offsec.nhterm.tools.CodeLanguage
import com.offsec.nhterm.tools.GlassWindowBackdrop
import com.offsec.nhterm.tools.SyntaxHighlighter
import com.offsec.nhterm.tools.ThemeManager
import com.offsec.nhterm.tools.ToolI18n
import java.io.File

/**
 * 图形化多语言代码编辑器喵。
 *
 * 解决"改个文件必须进 nano"的痛点：
 *   - 按后缀自动识别语言并高亮（无后缀 → Shell，二进制也当 Shell 处理）
 *   - 顶部可手动切换语言，覆盖自动识别
 *   - 行号、状态栏（行/列/字符数/编码）
 *   - 「运行」按钮：自动 chmod +x 再在终端会话里执行
 *   - 整个界面跟随全局玻璃开关（玻璃 / 经典）
 */
class EditorActivity : AppCompatActivity() {

  companion object {
    const val EXTRA_PATH = "editor_path"
    private const val REQ_PICK_CHROOT = 4201
    const val EXTRA_TITLE = "editor_title"
    /** 打开编辑器并请求在终端执行命令的入口喵 */
    fun intentFor(context: android.content.Context, path: String): Intent =
      Intent(context, EditorActivity::class.java).putExtra(EXTRA_PATH, path)
  }

  private lateinit var titleView: TextView
  private lateinit var langView: TextView
  private lateinit var statusView: TextView
  private lateinit var gutter: TextView
  private lateinit var editor: EditText
  private lateinit var langBar: com.offsec.nhterm.tools.JellySegmentedBar
  private lateinit var rootView: View
  private lateinit var barView: LinearLayout
  private lateinit var runButton: TextView
  private lateinit var saveButton: TextView

  private var file: File? = null
  private var language: CodeLanguage = CodeLanguage.SHELL
  private var manualLanguage: CodeLanguage? = null

  private val ui = Handler(Looper.getMainLooper())
  private var highlightPending = false
  private val highlightRunnable = Runnable { doHighlight() }

  private val english: Boolean get() = ToolI18n.isEnglish()

  /** 文件选择器喵 */
  private val filePicker = registerForActivityResult(
    androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri == null) { finish(); return@registerForActivityResult }
    val p = uriToPath(uri)
    if (p != null) {
      file = File(p)
      language = CodeLanguage.fromFile(file!!)
      loadContent()
      buildLangBar()
      refreshHeader()
    } else {
      Toast.makeText(this, "无法解析文件路径", Toast.LENGTH_LONG).show()
      finish()
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    ThemeManager.init(this)
    ToolI18n.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    setContentView(R.layout.ui_editor)
    // AI Agent 入口喵：任意页面都能唤起全局面板喵
    window.decorView.post { com.offsec.nhterm.ai.AiEntry.attach(this) }

    rootView = findViewById(R.id.editor_root)
    barView = findViewById(R.id.editor_bar)
    titleView = findViewById(R.id.editor_title)
    langView = findViewById(R.id.editor_lang)
    statusView = findViewById(R.id.editor_status)
    gutter = findViewById(R.id.editor_gutter)
    editor = findViewById(R.id.editor_text)
    langBar = findViewById(R.id.editor_lang_bar)
    runButton = findViewById(R.id.editor_run)
    saveButton = findViewById(R.id.editor_save)

    applyGlass()

    findViewById<ImageButton>(R.id.editor_back).setOnClickListener { maybeExit() }

    val path = intent.getStringExtra(EXTRA_PATH)
    if (!path.isNullOrBlank()) {
      file = File(path)
    } else {
      // 没给路径就先让用户选文件喵
      pickFile()
    }
    language = file?.let { CodeLanguage.fromFile(it) } ?: CodeLanguage.SHELL
    manualLanguage = null

    loadContent()
    buildLangBar()
    refreshHeader()

    editor.addTextChangedListener(object : TextWatcher {
      override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
      override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
      override fun afterTextChanged(s: Editable?) {
        scheduleHighlight()
        updateStatus()
        updateGutter()
      }
    })
    editor.setOnSelectionChangedListener { updateStatus() }

    runButton.setOnClickListener { runFile() }
    saveButton.setOnClickListener { saveFile(showToast = true) }
  }

  // ================= 玻璃外观喵 =================

  private fun applyGlass() {
    val glass = ThemeManager.isGlass()
    val onSurface = if (glass) ContextCompat.getColor(this, R.color.glass_on_surface)
    else ContextCompat.getColor(this, R.color.textColor)
    val muted = if (glass) ContextCompat.getColor(this, R.color.glass_on_surface_muted)
    else ContextCompat.getColor(this, R.color.textColorSecondary)
    val accent = if (glass) ContextCompat.getColor(this, R.color.glass_accent)
    else ContextCompat.getColor(this, R.color.colorAccent)

    if (glass) {
      com.offsec.nhterm.tools.GlassStyle.enableBackgroundBlur(this)
      barView.setBackgroundColor(ContextCompat.getColor(this, R.color.glass_toolbar_background))
      rootView.setBackgroundColor(Color.TRANSPARENT)
    } else {
      barView.setBackgroundColor(ContextCompat.getColor(this, R.color.colorPrimary))
      rootView.setBackgroundColor(ContextCompat.getColor(this, R.color.terminal_background))
    }

    titleView.setTextColor(onSurface)
    langView.setTextColor(muted)
    statusView.setTextColor(muted)
    gutter.setTextColor(muted)
    editor.setTextColor(onSurface)
    editor.setHintTextColor(muted)
    gutter.setBackgroundColor(if (glass) 0x0FFFFFFF else 0x14FFFFFF)

    // 运行/保存按钮：玻璃胶囊喵
    stylePill(runButton, accent, glass)
    stylePill(saveButton, onSurface, glass)
  }

  private fun stylePill(view: TextView, color: Int, glass: Boolean) {
    view.setTextColor(if (glass) Color.parseColor("#FF06131E") else color)
    view.background = GradientDrawable().apply {
      cornerRadius = GlassStyleDp(18)
      if (glass) {
        colors = intArrayOf(Color.parseColor("#FF8FD8FF"), Color.parseColor("#FF5FB8F0"))
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
      } else {
        setColor(Color.parseColor("#22FFFFFF"))
        setStroke(1, Color.parseColor("#44FFFFFF"))
      }
    }
  }

  private fun GlassStyleDp(v: Int): Float =
    (v * resources.displayMetrics.density)

  // ================= 内容读写喵 =================

  private fun loadContent() {
    val f = file
    if (f == null) {
      editor.setText("")
      return
    }
    // 走 ChrootFs（su 通道）读——chroot 里的文件普通 App 进程读不到喵
    val text = com.offsec.nhterm.tools.ChrootFs.readText(f.absolutePath)
      ?: runCatching { f.readText(Charsets.UTF_8) }.getOrElse {
        Toast.makeText(this, "读取失败：${it.message}", Toast.LENGTH_LONG).show()
        ""
      }
    editor.setText(text)
    editor.setSelection(0)
    updateGutter()
    updateStatus()
    scheduleHighlight()
  }

  /** 粗略判断二进制（含大量 NUL）喵 */
  private fun isProbablyBinary(f: File): Boolean = runCatching {
    if (f.length() == 0L) return false
    val buf = ByteArray(minOf(2048L, f.length()).toInt())
    f.inputStream().use { it.read(buf) }
    buf.count { it == 0.toByte() } > buf.size / 8
  }.getOrDefault(false)

  private fun saveFile(showToast: Boolean): Boolean {
    val f = file
    if (f == null) {
      if (showToast) Toast.makeText(this, R.string.editor_no_file, Toast.LENGTH_SHORT).show()
      return false
    }
    val content = editor.text.toString()
    // 优先走 ChrootFs（su 通道）；失败再退回普通写入喵
    val ok = com.offsec.nhterm.tools.ChrootFs.writeText(f.absolutePath, content) ||
      runCatching { f.writeText(content, Charsets.UTF_8); true }.getOrDefault(false)
    if (showToast) {
      Toast.makeText(
        this,
        if (ok) getString(R.string.editor_saved) else getString(R.string.editor_save_failed),
        Toast.LENGTH_SHORT
      ).show()
    }
    return ok
  }

  // ================= 运行喵 =================

  /**
   * 运行当前文件喵。
   *
   * 流程：先保存 → 按语言决定执行方式 → 通过结果 Intent 把命令交回终端执行。
   * 权限不足时自动提权（chmod +x / 需要 root 的用 su -c）喵。
   */
  private fun runFile() {
    val f = file ?: run {
      Toast.makeText(this, R.string.editor_no_file, Toast.LENGTH_SHORT).show()
      return
    }
    if (!saveFile(false)) {
      Toast.makeText(this, R.string.editor_save_failed, Toast.LENGTH_SHORT).show()
      return
    }
    // 运行前自动赋权喵
    runCatching { com.offsec.nhterm.tools.ChrootFs.makeExecutable(f.absolutePath) }
    val cmd = buildRunCommand(f, language)
    val data = Intent().putExtra("cmd", cmd).putExtra("path", f.absolutePath)
    setResult(RESULT_OK, data)
    Toast.makeText(this, getString(R.string.editor_running, language.label(english)), Toast.LENGTH_SHORT).show()
    finish()
  }

  /** 按语言给出可执行的命令喵 */
  private fun buildRunCommand(f: File, lang: CodeLanguage): String {
    val path = shellQuote(f.absolutePath)
    val chmod = "chmod +x $path 2>/dev/null || true"
    return when (lang) {
      CodeLanguage.PYTHON -> "$chmod; python3 $path"
      CodeLanguage.JAVASCRIPT -> "$chmod; node $path"
      CodeLanguage.TYPESCRIPT -> "$chmod; (npx ts-node $path || node $path)"
      CodeLanguage.RUBY -> "$chmod; ruby $path"
      CodeLanguage.PHP -> "$chmod; php $path"
      CodeLanguage.PERL -> "$chmod; perl $path"
      CodeLanguage.LUA -> "$chmod; lua $path"
      CodeLanguage.GO -> "$chmod; (go run $path || chmod +x $path; $path)"
      CodeLanguage.RUST -> "cd ${shellQuote(f.parent ?: "/tmp")} && cargo run 2>/dev/null || (rustc $path -o /tmp/$(basename $path).bin && /tmp/$(basename $path).bin)"
      CodeLanguage.KOTLIN -> "kotlinc -script $path 2>/dev/null || echo '需要 kotlinc'"
      CodeLanguage.JAVA -> "cd ${shellQuote(f.parent ?: "/tmp")} && java $(f.nameWithoutExtension) 2>/dev/null || echo '请先 javac'"
      CodeLanguage.C, CodeLanguage.CPP -> {
        val out = "/tmp/${f.nameWithoutExtension}.bin"
        val cc = if (lang == CodeLanguage.CPP) "g++" else "gcc"
        "$cc -O2 -o ${shellQuote(out)} $path && ${shellQuote(out)}"
      }
      CodeLanguage.SQL -> "sqlite3 2>/dev/null < $path || echo '需要 sqlite3'"
      else -> "$chmod; $path"   // Shell / 无后缀 / 二进制 → 直接当脚本执行喵
    }
  }

  private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

  // ================= UI 细节喵 =================

  private fun refreshHeader() {
    val f = file
    titleView.text = f?.name ?: getString(R.string.editor_untitled)
    langView.text = language.label(english)
    updateStatus()
  }

  /** 语言选择条：果冻滑块喵 */
  private fun buildLangBar() {
    val showAll = listOf(
      CodeLanguage.SHELL, CodeLanguage.PYTHON, CodeLanguage.JAVASCRIPT,
      CodeLanguage.KOTLIN, CodeLanguage.JAVA, CodeLanguage.C, CodeLanguage.CPP,
      CodeLanguage.RUST, CodeLanguage.GO, CodeLanguage.RUBY, CodeLanguage.PHP,
      CodeLanguage.LUA, CodeLanguage.HTML, CodeLanguage.CSS, CodeLanguage.JSON,
      CodeLanguage.YAML, CodeLanguage.SQL, CodeLanguage.MARKDOWN, CodeLanguage.TEXT,
    )
    val labels = showAll.map { it.label(english) }
    val idx = showAll.indexOf(language).coerceAtLeast(0)
    langBar.submit(labels, idx, animate = false) { i ->
      // 果冻滑到位之后再切语言喵
      manualLanguage = showAll.getOrNull(i) ?: language
      language = manualLanguage!!
      refreshHeader()
      scheduleHighlight()
    }
  }

  private fun updateStatus() {
    val text = editor.text?.toString().orEmpty()
    val lines = text.count { it == '\n' } + 1
    val sel = editor.selectionStart.coerceAtLeast(0)
    val beforeCursor = text.take(sel)
    val line = beforeCursor.count { it == '\n' } + 1
    val col = sel - (beforeCursor.lastIndexOf('\n'))
    statusView.text = if (english) {
      "$lines lines · Ln $line, Col $col · ${text.length} chars"
    } else {
      "$lines 行 · 第 $line 行 $col 列 · ${text.length} 字符"
    }
  }

  private fun updateGutter() {
    val lines = (editor.text?.toString().orEmpty().count { it == '\n' } + 1)
      .coerceAtLeast(1)
    val sb = StringBuilder()
    for (i in 1..lines) {
      sb.append(i)
      if (i < lines) sb.append('\n')
    }
    gutter.text = sb
  }

  // ================= 高亮调度喵 =================

  private fun scheduleHighlight() {
    if (highlightPending) return
    highlightPending = true
    ui.postDelayed(highlightRunnable, 120)
  }

  private fun doHighlight() {
    highlightPending = false
    val text = editor.text?.toString() ?: return
    val sel = editor.selectionStart.coerceIn(0, text.length)
    val span = SyntaxHighlighter.highlight(text, language)
    if (span is Spannable) {
      editor.setText(span, TextView.BufferType.SPANNABLE)
      editor.setSelection(sel.coerceAtMost(editor.text?.length ?: 0))
    }
  }

  /**
   * 打开 chroot 文件浏览器喵。
   *
   * 不用系统 SAF：Kali chroot 在 /data/local/nhsystem 下，SAF 根本看不到，
   * 只能选 /sdcard。所以走自己的浏览器，默认落在 Kali 的 /root 喵。
   */
  private fun pickFile() {
    startActivityForResult(
      Intent(this, com.offsec.nhterm.ui.editor.ChrootBrowserActivity::class.java),
      REQ_PICK_CHROOT
    )
  }

  /** content:// 转真实路径喵 */
  private fun uriToPath(uri: android.net.Uri): String? {
    if (uri.scheme == "file") return uri.path
    return runCatching {
      val id = android.provider.DocumentsContract.getDocumentId(uri)
      when {
        id.startsWith("primary:") -> "/storage/emulated/0/" + id.removePrefix("primary:")
        id.contains(":") -> {
          val parts = id.split(":", limit = 2)
          "/storage/${parts[0]}/${parts[1]}"
        }
        else -> id
      }
    }.getOrNull()
  }

  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    super.onActivityResult(requestCode, resultCode, data)
    if (requestCode == REQ_PICK_CHROOT && resultCode == RESULT_OK) {
      val p = data?.getStringExtra(EXTRA_PATH) ?: return
      file = File(p)
      language = CodeLanguage.fromFile(file!!)
      manualLanguage = null
      loadContent()
      buildLangBar()
      refreshHeader()
    }
  }

  private fun maybeExit() {
    finish()
  }

  override fun onPause() {
    super.onPause()
    saveFile(false)
  }
}

/** EditText 选区变化的小扩展喵 */
private fun EditText.setOnSelectionChangedListener(block: () -> Unit) {
  setOnClickListener { block() }
}
