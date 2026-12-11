package com.offsec.nhterm.ui.editor

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.offsec.nhterm.R
import com.offsec.nhterm.tools.ChrootFs
import com.offsec.nhterm.tools.Entry
import com.offsec.nhterm.tools.GlassListStyler
import com.offsec.nhterm.tools.GlassWindowBackdrop
import com.offsec.nhterm.tools.ThemeManager
import com.offsec.nhterm.tools.ToolI18n
import java.text.DecimalFormat

/**
 * chroot 文件浏览器喵。
 *
 * 为什么不使用系统文件选择器（SAF）：
 *   Kali chroot 在 /data/local/nhsystem/kali-arm64，属主 root、权限 0711，
 *   系统选择器根本看不到这里，只能选 /sdcard。
 *   所以自己做一个基于 root shell 的浏览器，路径就是 chroot 内真实路径喵。
 *
 * 默认落点：Kali 的 /root（root 用户家目录）喵。
 */
class ChrootBrowserActivity : AppCompatActivity() {

  companion object {
    const val EXTRA_START = "start_path"
    /** 仅浏览（返回路径给调用方）喵 */
    const val EXTRA_PICK = "pick_mode"

    fun openEditor(context: android.content.Context, path: String): Intent =
      Intent(context, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_PATH, path)
  }

  private lateinit var titleView: TextView
  private lateinit var pathView: TextView
  private lateinit var statusView: TextView
  private lateinit var emptyView: TextView
  private lateinit var list: RecyclerView
  private lateinit var barView: LinearLayout
  private lateinit var shortcuts: LinearLayout

  /**
   * 虚拟的「上一级」条目喵。
   *
   * 它不是真实文件，只是列表顶部的一个入口：
   * 点它就把当前目录切到 parent。path 用 ".." 作为哨兵值喵。
   */
  private val upEntry = Entry(
    name = "...",
    path = "..",
    isDir = true,
    isLink = false,
    size = 0L,
    perms = "",
  )

  private val adapter = EntryAdapter()
  private val ui = Handler(Looper.getMainLooper())
  private var current: String = ChrootFs.HOME
  private var pickMode = false

  private val english: Boolean get() = ToolI18n.isEnglish()

  override fun onCreate(savedInstanceState: Bundle?) {
    ThemeManager.init(this)
    ToolI18n.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    setContentView(R.layout.ui_file_browser)
    // AI Agent 入口喵：任意页面都能唤起全局面板喵
    window.decorView.post { com.offsec.nhterm.ai.AiEntry.attach(this) }

    barView = findViewById(R.id.browser_bar)
    titleView = findViewById(R.id.browser_title)
    pathView = findViewById(R.id.browser_path)
    statusView = findViewById(R.id.browser_status)
    emptyView = findViewById(R.id.browser_empty)
    list = findViewById(R.id.browser_list)
    shortcuts = findViewById(R.id.browser_shortcuts)

    pickMode = intent.getBooleanExtra(EXTRA_PICK, false)
    current = intent.getStringExtra(EXTRA_START) ?: ChrootFs.HOME

    applyGlass()

    findViewById<ImageButton>(R.id.browser_back).setOnClickListener { finish() }
    titleView.text = if (english) "Kali Files" else "Kali 文件"
    titleView.setOnClickListener { navigate(ChrootFs.HOME) }

    list.layoutManager = LinearLayoutManager(this)
    list.adapter = adapter
    buildShortcuts()

    if (!ChrootFs.hasRoot()) {
      Toast.makeText(this, R.string.browser_need_root, Toast.LENGTH_LONG).show()
      finish()
      return
    }
    navigate(current)
  }

  private fun applyGlass() {
    val glass = ThemeManager.isGlass()
    val onSurface = if (glass) ContextCompat.getColor(this, R.color.glass_on_surface)
    else ContextCompat.getColor(this, R.color.textColor)
    val muted = if (glass) ContextCompat.getColor(this, R.color.glass_on_surface_muted)
    else ContextCompat.getColor(this, R.color.textColorSecondary)

    if (glass) {
      com.offsec.nhterm.tools.GlassStyle.enableBackgroundBlur(this)
      barView.setBackgroundColor(ContextCompat.getColor(this, R.color.glass_toolbar_background))
    } else {
      barView.setBackgroundColor(ContextCompat.getColor(this, R.color.colorPrimary))
      findViewById<View>(R.id.browser_root)
        .setBackgroundColor(ContextCompat.getColor(this, R.color.terminal_background))
    }
    titleView.setTextColor(onSurface)
    pathView.setTextColor(muted)
    statusView.setTextColor(muted)
    emptyView.setTextColor(muted)
  }

  private fun buildShortcuts() {
    shortcuts.removeAllViews()
    val home = if (english) "Home" else "家目录"
    val items = listOf(
      home to ChrootFs.HOME,
      "/etc" to "${ChrootFs.ROOT}/etc",
      "/opt" to "${ChrootFs.ROOT}/opt",
      "/tmp" to "${ChrootFs.ROOT}/tmp",
      "/sdcard" to "${ChrootFs.ROOT}/sdcard",
      "/" to ChrootFs.ROOT,
    )
    val glass = ThemeManager.isGlass()
    val d = resources.displayMetrics.density
    items.forEach { (label, path) ->
      val chip = TextView(this).apply {
        text = label
        textSize = 11.5f
        gravity = android.view.Gravity.CENTER
        setPadding((13 * d).toInt(), (7 * d).toInt(), (13 * d).toInt(), (7 * d).toInt())
        background = GradientDrawable().apply {
          cornerRadius = 16 * d
          setColor(if (glass) 0x1AFFFFFF else 0x14FFFFFF)
          if (glass) setStroke(1, 0x33FFFFFF)
        }
        setTextColor(
          if (glass) ContextCompat.getColor(this@ChrootBrowserActivity, R.color.glass_on_surface)
          else ContextCompat.getColor(this@ChrootBrowserActivity, R.color.textColor)
        )
        setOnClickListener { navigate(path) }
      }
      val lp = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
      )
      lp.marginEnd = (6 * d).toInt()
      shortcuts.addView(chip, lp)
    }
  }

  /** 加载目录喵（root shell 较慢，放后台） */
  private fun navigate(path: String) {
    current = path
    pathView.text = displayPath(path)
    emptyView.visibility = View.GONE
    statusView.text = getString(R.string.browser_loading)

    Thread {
      val real = ChrootFs.list(path)
      // 只要还有上一级，就在最顶部加一条虚拟 "..." 喵
      val parent = ChrootFs.parent(path)
      val entries = if (parent != null) {
        ArrayList<Entry>(real.size + 1).apply {
          add(upEntry)
          addAll(real)
        }
      } else real
      ui.post {
        adapter.submit(entries)
        emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        emptyView.text = getString(R.string.browser_empty)
        statusView.text = if (english) "${entries.size} items"
        else "共 ${entries.size} 项"
        list.scrollToPosition(0)
      }
    }.start()
  }

  /** 去掉 chroot 前缀，显示 Kali 内路径喵 */
  private fun displayPath(p: String): String = ChrootFs.toChroot(p)

  private fun openEntry(e: Entry) {
    // 虚拟的「上一级」喵
    if (e.path == "..") {
      ChrootFs.parent(current)?.let { navigate(it) }
      return
    }
    if (e.isDir) {
      navigate(e.path)
      return
    }
    // 文件 → 回传给编辑器打开喵
    setResult(
      RESULT_OK,
      Intent().putExtra(EditorActivity.EXTRA_PATH, e.path)
    )
    finish()
  }

  private inner class EntryAdapter : RecyclerView.Adapter<EntryAdapter.H>() {
    private val items = ArrayList<Entry>()

    @android.annotation.SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<Entry>) {
      items.clear()
      items.addAll(list)
      notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): H {
      val v = LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)
      return H(v)
    }

    override fun onBindViewHolder(holder: H, position: Int) = holder.bind(items[position])

    override fun getItemCount() = items.size

    inner class H(v: View) : RecyclerView.ViewHolder(v) {
      private val icon: TextView = v.findViewById(R.id.file_icon)
      private val name: TextView = v.findViewById(R.id.file_name)
      private val meta: TextView = v.findViewById(R.id.file_meta)

      fun bind(e: Entry) {
        val glass = ThemeManager.isGlass()
        val isUp = e.path == ".."
        icon.text = when {
          isUp -> "⬆"
          e.isDir -> "📁"
          else -> "📄"
        }
        name.text = e.name
        name.setTextColor(
          if (glass) ContextCompat.getColor(this@ChrootBrowserActivity, R.color.glass_on_surface)
          else ContextCompat.getColor(this@ChrootBrowserActivity, R.color.textColor)
        )
        meta.text = when {
          isUp -> if (english) "parent directory" else "返回上一级"
          e.isDir -> if (english) "directory" else "目录"
          else -> formatSize(e.size) + " · " + e.perms
        }
        meta.setTextColor(
          if (glass) ContextCompat.getColor(this@ChrootBrowserActivity, R.color.glass_on_surface_muted)
          else ContextCompat.getColor(this@ChrootBrowserActivity, R.color.textColorSecondary)
        )
        // 果冻卡片底喵
        itemView.background = if (glass) GlassListStyler.sectionCard(this@ChrootBrowserActivity, true, true)
        else GradientDrawable().apply { cornerRadius = 14 * resources.displayMetrics.density; setColor(0x14FFFFFF) }
        itemView.setOnClickListener { openEntry(e) }
      }
    }
  }

  private fun formatSize(b: Long): String {
    if (b < 1024) return "$b B"
    val kb = b / 1024.0
    if (kb < 1024) return DecimalFormat("#.#").format(kb) + " KB"
    return DecimalFormat("#.#").format(kb / 1024.0) + " MB"
  }
}
