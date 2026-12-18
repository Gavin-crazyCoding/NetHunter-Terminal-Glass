package com.offsec.nhterm.ui.nh

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.tools.CustomCommand
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.JellyTouch
import com.offsec.nhterm.tools.NhRunner
import com.offsec.nhterm.tools.NhStore
import com.offsec.nhterm.tools.ThemeManager

/**
 * 自定义命令页喵（对应 NHLauncher 的 `CustomCommandsFragment`）。
 *
 * 每条命令可以选择在 kali chroot 还是 android 宿主执行，
 * 也可以勾选"挂载后自动运行"喵。
 */
class NhCommandsActivity : AppCompatActivity() {

  private lateinit var content: LinearLayout
  private val ui = Handler(Looper.getMainLooper())
  private lateinit var commands: MutableList<CustomCommand>

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val root = FrameLayout(this)
    root.setBackgroundColor(
      if (ThemeManager.isGlass()) Color.TRANSPARENT
      else androidx.core.content.ContextCompat.getColor(this, R.color.terminal_background)
    )
    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    val header = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(12), dp(14), dp(16), dp(14))
    }
    header.addView(TextView(this).apply {
      text = "←"; textSize = 22f; setTextColor(Color.WHITE)
      setPadding(dp(8), dp(4), dp(12), dp(4))
      isClickable = true
      setOnClickListener { finish() }
      JellyTouch.attach(this, 0.9f)
    })
    header.addView(TextView(this).apply {
      text = getString(R.string.nh_custom_commands)
      textSize = 20f; setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    header.addView(TextView(this).apply {
      text = "＋"; textSize = 22f; setTextColor(Color.WHITE)
      setPadding(dp(10), 0, dp(10), dp(2))
      isClickable = true
      setOnClickListener { editCommand(null) }
      JellyTouch.attach(this, 0.9f)
    })
    column.addView(header)

    val scroll = ScrollView(this).apply { clipToPadding = false }
    content = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(14), dp(6), dp(14), dp(40))
    }
    scroll.addView(content)
    column.addView(scroll, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    root.addView(column)
    setContentView(root)
  }

  override fun onResume() {
    super.onResume()
    commands = NhStore.loadCommands(this)
    build()
  }

  private fun build() {
    content.removeAllViews()
    commands.forEach { c -> content.addView(card(c)) }
    if (commands.isEmpty()) {
      content.addView(TextView(this).apply {
        text = getString(R.string.nh_empty_hint)
        textSize = 13.5f
        setTextColor(Color.parseColor("#99FFFFFF"))
        gravity = Gravity.CENTER
        setPadding(0, dp(40), 0, dp(40))
      })
    }
  }

  private fun card(c: CustomCommand): View {
    val card = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      background = glassBlock()
      clipToOutline = true
      setPadding(dp(16), dp(13), dp(16), dp(13))
      isClickable = true
      setOnClickListener { runCmd(c) }
    }
    val p = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    p.topMargin = dp(10)
    card.layoutParams = p
    JellyTouch.attach(card, 0.99f)

    card.addView(TextView(this).apply {
      text = c.command
      textSize = 13.5f
      typeface = android.graphics.Typeface.MONOSPACE
      setTextColor(Color.WHITE)
    })
    val meta = TextView(this).apply {
      val parts = mutableListOf<String>()
      parts.add(if (c.isKali) "kali chroot" else "android")
      if (c.execAsRoot) parts.add("root")
      if (c.runOnChrootStart) parts.add(getString(R.string.nh_run_on_start))
      text = parts.joinToString(" · ")
      textSize = 11.5f
      setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(0, dp(5), 0, 0)
    }
    card.addView(meta)
    card.setOnLongClickListener {
      editCommand(c)
      true
    }
    return card
  }

  private fun runCmd(c: CustomCommand) {
    Toast.makeText(this, getString(R.string.nh_running), Toast.LENGTH_SHORT).show()
    Thread {
      val (ok, out) = NhRunner.runCommand(c)
      c.status = if (ok) "[+] ok" else "[-] failed"
      NhStore.saveCommands(this, commands)
      ui.post {
        Toast.makeText(
          this,
          out.ifBlank { getString(if (ok) R.string.nh_done else R.string.nh_failed) }.take(200),
          Toast.LENGTH_SHORT,
        ).show()
      }
    }.start()
  }

  private fun editCommand(c: CustomCommand?) {
    val box = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(16), dp(8), dp(16), 0)
    }
    box.addView(TextView(this).apply {
      text = getString(R.string.nh_field_command)
      textSize = 12.5f; setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(0, dp(4), 0, dp(6))
    })
    val cmdEt = android.widget.EditText(this).apply {
      setText(c?.command ?: "")
      textSize = 13.5f
      typeface = android.graphics.Typeface.MONOSPACE
      setTextColor(Color.WHITE)
      setBackgroundColor(Color.parseColor("#1AFFFFFF"))
      setPadding(dp(10), dp(8), dp(10), dp(8))
    }
    box.addView(cmdEt)

    box.addView(TextView(this).apply {
      text = getString(R.string.nh_field_sendto)
      textSize = 12.5f; setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(0, dp(12), 0, dp(6))
    })
    val spinner = Spinner(this).apply {
      adapter = ArrayAdapter(
        this@NhCommandsActivity,
        android.R.layout.simple_spinner_dropdown_item,
        listOf("kali", "android"),
      )
      setSelection(if (c?.isKali != false) 0 else 1)
    }
    box.addView(spinner)

    val asRoot = checkRow(getString(R.string.nh_run_as_root), c?.execAsRoot ?: false)
    val onStart = checkRow(getString(R.string.nh_run_on_start), c?.runOnChrootStart ?: false)
    box.addView(asRoot.first); box.addView(onStart.first)

    val builder = androidx.appcompat.app.AlertDialog.Builder(this, R.style.DialogStyle)
      .setTitle(if (c == null) R.string.nh_add_command else R.string.nh_edit)
      .setView(box)
      .setPositiveButton(android.R.string.ok) { _, _ ->
        val target = c ?: CustomCommand(command = "").also { commands.add(it) }
        target.command = cmdEt.text.toString()
        target.sendTo = if (spinner.selectedItemPosition == 0) "kali" else "android"
        target.execAsRoot = asRoot.second.isChecked
        target.runOnChrootStart = onStart.second.isChecked
        NhStore.saveCommands(this, commands)
        build()
      }
      .setNegativeButton(android.R.string.cancel, null)
    if (c != null) {
      builder.setNeutralButton(R.string.nh_delete) { _, _ ->
        commands.remove(c)
        NhStore.saveCommands(this, commands)
        build()
      }
    }
    builder.show()
  }

  /** 一行复选框喵 */
  private fun checkRow(
    label: String, checked: Boolean,
  ): Pair<LinearLayout, android.widget.CheckBox> {
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(0, dp(10), 0, 0)
    }
    val cb = android.widget.CheckBox(this).apply {
      isChecked = checked
      buttonTintList = android.content.res.ColorStateList.valueOf(
        Color.parseColor("#EDEFF2")
      )
    }
    row.addView(cb)
    row.addView(TextView(this).apply {
      text = label
      textSize = 13.5f
      setTextColor(Color.WHITE)
    })
    return row to cb
  }

  private fun glassBlock(): android.graphics.drawable.Drawable {
    val body = GradientDrawable().apply {
      cornerRadius = dp(18).toFloat()
      colors = intArrayOf(Color.parseColor("#B3121418"), Color.parseColor("#8C0E1013"))
      orientation = GradientDrawable.Orientation.TOP_BOTTOM
    }
    val stroke = GradientDrawable().apply {
      cornerRadius = dp(18).toFloat()
      setColor(Color.TRANSPARENT)
      setStroke(dp(1), Color.parseColor("#45FFFFFF"))
    }
    return android.graphics.drawable.LayerDrawable(arrayOf(body, stroke))
  }

  private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
