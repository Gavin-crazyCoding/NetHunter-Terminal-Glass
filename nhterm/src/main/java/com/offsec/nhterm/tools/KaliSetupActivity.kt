package com.offsec.nhterm.tools

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import java.util.concurrent.Executors

/**
 * 新手友好的 Kali 初始化中心喵。
 *
 * 刚恢复/新建的 Kali 容器啥也没有，这个页面把最容易踩坑的配置做成图形界面：
 *   - 一键换 APT 源（中科大/清华/阿里云/官方）
 *   - 一键 cd ~ 固化默认工作目录
 *   - 一键装基础工具、Node.js + npm 并换淘宝源
 *   - 一键配置 Claude Code 国内环境变量
 *   - 一键安装主流 Agent（Claude Code / Codex / Gemini / OpenCode）
 *   - 下方展示所有 Agent 安装命令，可一键复制
 */
class KaliSetupActivity : AppCompatActivity() {

  private val worker = Executors.newSingleThreadExecutor()
  private var running = false
  private var logView: TextView? = null
  private var statusView: TextView? = null
  private var runButton: TextView? = null

  private val checked = mutableSetOf<String>()
  private var selectedApt = KaliSetupManager.APT_SOURCES.first()
  private var selectedNpm = KaliSetupManager.NPM_SOURCES.first()

  override fun onCreate(savedInstanceState: Bundle?) {
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, "Kali 新手初始化")
    val c = page.content

    c.addView(GlassUi.note(this,
      "刚恢复的 Kali 容器是空的喵。这里一键完成换源、装 Node/npm（淘宝源）、" +
      "配置 Claude Code 国内环境变量、安装主流 Agent，并让终端默认 cd ~ 喵。"))

    // 状态条喵
    statusView = TextView(this).apply {
      val ready = java.io.File(ChrootManager.CHROOT, "bin/bash").exists()
      text = if (ready) "● Kali 容器已就绪，可以开始" else "● Kali 容器不存在，请先恢复 Kali 容器"
      textSize = 12.5f
      setTextColor(Color.parseColor(if (ready) "#7FD6A0" else "#E6A86A"))
      setPadding(GlassUi.dp(this@KaliSetupActivity, 16), GlassUi.dp(this@KaliSetupActivity, 8),
        GlassUi.dp(this@KaliSetupActivity, 16), GlassUi.dp(this@KaliSetupActivity, 8))
    }
    c.addView(GlassUi.spaced(this, statusView!!))

    // ==================== APT 源选择喵 ====================
    c.addView(GlassUi.sectionTitle(this, "1. 选择 APT 源"))
    val aptCard = GlassUi.card(this)
    val aptRow = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      isBaselineAligned = false
      setPadding(GlassUi.dp(this@KaliSetupActivity, 12), GlassUi.dp(this@KaliSetupActivity, 6),
        GlassUi.dp(this@KaliSetupActivity, 12), GlassUi.dp(this@KaliSetupActivity, 10))
    }
    KaliSetupManager.APT_SOURCES.forEach { src ->
      aptRow.addView(chip(src.label) {
        selectedApt = src
        for (i in 0 until aptRow.childCount) {
          tintChip(aptRow.getChildAt(i) as TextView, i == KaliSetupManager.APT_SOURCES.indexOf(src))
        }
        toast("已选：${src.label} — ${src.desc}")
      }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
        setMargins(GlassUi.dp(this@KaliSetupActivity, 3), 0, GlassUi.dp(this@KaliSetupActivity, 3), 0)
      })
    }
    aptCard.addView(aptRow)
    c.addView(GlassUi.spaced(this, aptCard))

    // ==================== npm 源选择喵 ====================
    c.addView(GlassUi.sectionTitle(this, "2. 选择 npm 源"))
    val npmCard = GlassUi.card(this)
    val npmRow = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(GlassUi.dp(this@KaliSetupActivity, 12), GlassUi.dp(this@KaliSetupActivity, 6),
        GlassUi.dp(this@KaliSetupActivity, 12), GlassUi.dp(this@KaliSetupActivity, 10))
    }
    KaliSetupManager.NPM_SOURCES.forEach { src ->
      npmRow.addView(chip(src.label) {
        selectedNpm = src
        for (i in 0 until npmRow.childCount) {
          tintChip(npmRow.getChildAt(i) as TextView, i == KaliSetupManager.NPM_SOURCES.indexOf(src))
        }
      }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
        setMargins(GlassUi.dp(this@KaliSetupActivity, 3), 0, GlassUi.dp(this@KaliSetupActivity, 3), 0)
      })
    }
    npmCard.addView(npmRow)
    c.addView(GlassUi.spaced(this, npmCard))

    // ==================== Claude Code 环境变量喵 ====================
    c.addView(GlassUi.sectionTitle(this, "3. Claude Code 国内环境变量"))
    val envCard = GlassUi.card(this)
    val baseInput = labeledInput("ANTHROPIC_BASE_URL（留空默认 https://pro.cowmc.net）", "https://pro.cowmc.net")
    val tokenInput = labeledInput("ANTHROPIC_AUTH_TOKEN（你的 API Key）", "")
    val modelInput = labeledInput("ANTHROPIC_MODEL（默认 claude-sonnet-4-5）", "claude-sonnet-4-5")
    envCard.addView(baseInput.first)
    envCard.addView(tokenInput.first)
    envCard.addView(modelInput.first)
    c.addView(GlassUi.spaced(this, envCard))

    // ==================== 勾选要执行的步骤喵 ====================
    c.addView(GlassUi.sectionTitle(this, "4. 选择要初始化的项目"))
    val stepsCard = GlassUi.card(this)
    KaliSetupManager.STEPS.forEach { step ->
      checked.add(step.id)
      val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(GlassUi.dp(this@KaliSetupActivity, 14), GlassUi.dp(this@KaliSetupActivity, 9),
          GlassUi.dp(this@KaliSetupActivity, 14), GlassUi.dp(this@KaliSetupActivity, 9))
      }
      val cb = CheckBox(this).apply {
        isChecked = true
        setOnCheckedChangeListener { _, on ->
          if (on) checked.add(step.id) else checked.remove(step.id)
        }
      }
      row.addView(cb)
      val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
      texts.addView(TextView(this).apply {
        text = step.label
        textSize = 14f
        setTextColor(Color.WHITE)
      })
      texts.addView(TextView(this).apply {
        text = step.desc
        textSize = 11.5f
        setTextColor(Color.parseColor("#B3FFFFFF"))
      })
      row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
      row.setOnClickListener { cb.isChecked = !cb.isChecked }
      stepsCard.addView(row)
    }
    c.addView(GlassUi.spaced(this, stepsCard))

    // ==================== 可选 Agent（默认不勾，按需选择）喵 ====================
    c.addView(GlassUi.sectionTitle(this, "5. 选择要安装的 Agent（按需勾选，不勾就不装）"))
    val agentCard = GlassUi.card(this)
    KaliSetupManager.AGENTS.forEach { ag ->
      val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(GlassUi.dp(this@KaliSetupActivity, 14), GlassUi.dp(this@KaliSetupActivity, 9),
          GlassUi.dp(this@KaliSetupActivity, 14), GlassUi.dp(this@KaliSetupActivity, 9))
      }
      val cb = CheckBox(this).apply {
        isChecked = false
        setOnCheckedChangeListener { _, on ->
          if (on) checked.add(ag.id) else checked.remove(ag.id)
        }
      }
      row.addView(cb)
      val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
      texts.addView(TextView(this).apply {
        text = ag.name
        textSize = 14f
        setTextColor(Color.WHITE)
      })
      texts.addView(TextView(this).apply {
        text = "${ag.desc} · ${ag.cmd}"
        textSize = 11.5f
        setTextColor(Color.parseColor("#B3FFFFFF"))
      })
      row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
      row.setOnClickListener { cb.isChecked = !cb.isChecked }
      agentCard.addView(row)
    }
    c.addView(GlassUi.spaced(this, agentCard))

    // ==================== 一键执行喵 ====================
    runButton = GlassUi.button(this, "▶ 执行选中的项目") { runSetup(baseInput, tokenInput, modelInput) } as? TextView
    c.addView(GlassUi.spaced(this, runButton!!))

    // ==================== 日志喵 ====================
    val logCard = GlassUi.logCard(this, 220)
    logView = logCard.second
    logView?.text = "等待执行…"
    c.addView(GlassUi.spaced(this, logCard.first))

    // ==================== Agent 安装命令速查喵 ====================
    c.addView(GlassUi.sectionTitle(this, "主流 Agent 安装命令（可复制）"))
    val cmdCard = GlassUi.card(this)
    KaliSetupManager.AGENT_COMMANDS.forEach { (name, cmd) ->
      cmdCard.addView(TextView(this).apply {
        text = "$name\n$cmd"
        textSize = 12f
        typeface = android.graphics.Typeface.MONOSPACE
        setTextColor(Color.parseColor("#DDE8F2"))
        setPadding(GlassUi.dp(this@KaliSetupActivity, 14), GlassUi.dp(this@KaliSetupActivity, 8),
          GlassUi.dp(this@KaliSetupActivity, 14), GlassUi.dp(this@KaliSetupActivity, 8))
        setOnClickListener { copy(cmd) }
        isClickable = true
      })
      cmdCard.addView(GlassUi.divider(this))
    }
    c.addView(GlassUi.spaced(this, cmdCard))
  }

  private fun runSetup(
    baseInput: Pair<View, EditText>,
    tokenInput: Pair<View, EditText>,
    modelInput: Pair<View, EditText>,
  ) {
    if (running) return
    if (!java.io.File(ChrootManager.CHROOT, "bin/bash").exists()) {
      toast("Kali chroot 不存在，请先恢复容器")
      return
    }
    if (checked.isEmpty()) {
      toast("至少勾选一项")
      return
    }
    running = true
    runButton?.isEnabled = false
    runButton?.text = "执行中…"
    logView?.text = "开始初始化…\n"
    val apt = selectedApt
    val npm = selectedNpm
    val steps = checked.toSet()
    val base = baseInput.second.text?.toString()?.trim().orEmpty()
    val token = tokenInput.second.text?.toString()?.trim().orEmpty()
    val model = modelInput.second.text?.toString()?.trim().orEmpty()

    worker.execute {
      val res = KaliSetupManager.runSetup(
        this, apt, npm, steps, base, token, model,
        onLog = { line -> runOnUiThread {
          logView?.append(line + "\n")
          (logView?.parent as? ScrollView)?.post { }
        } },
      )
      runOnUiThread {
        running = false
        runButton?.isEnabled = true
        runButton?.text = "▶ 执行选中的项目"
        statusView?.text = if (res.ok) "● 初始化完成，重开 Kali 终端即可生效" else "● 初始化失败，请看日志"
        statusView?.setTextColor(Color.parseColor(if (res.ok) "#7FD6A0" else "#E88A7A"))
      }
    }
  }

  private fun labeledInput(label: String, hint: String): Pair<View, EditText> {
    val box = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(GlassUi.dp(this@KaliSetupActivity, 14), GlassUi.dp(this@KaliSetupActivity, 8),
        GlassUi.dp(this@KaliSetupActivity, 14), GlassUi.dp(this@KaliSetupActivity, 8))
    }
    box.addView(TextView(this).apply {
      text = label
      textSize = 11.5f
      setTextColor(Color.parseColor("#B3FFFFFF"))
    })
    val et = EditText(this).apply {
      this.hint = hint
      textSize = 13f
      isSingleLine = true
      background = GradientDrawable().apply {
        setColor(Color.parseColor("#1FFFFFFF"))
        cornerRadius = GlassUi.dp(this@KaliSetupActivity, 10).toFloat()
        setStroke(GlassUi.dp(this@KaliSetupActivity, 1), Color.parseColor("#3DFFFFFF"))
      }
      setPadding(GlassUi.dp(this@KaliSetupActivity, 10), GlassUi.dp(this@KaliSetupActivity, 8),
        GlassUi.dp(this@KaliSetupActivity, 10), GlassUi.dp(this@KaliSetupActivity, 8))
      setTextColor(Color.WHITE)
      setHintTextColor(Color.parseColor("#88B3C9"))
    }
    box.addView(et)
    return box to et
  }

  private fun chip(label: String, onClick: () -> Unit): TextView =
    TextView(this).apply {
      text = label
      textSize = 12.5f
      gravity = Gravity.CENTER
      setPadding(GlassUi.dp(this@KaliSetupActivity, 8), GlassUi.dp(this@KaliSetupActivity, 9),
        GlassUi.dp(this@KaliSetupActivity, 8), GlassUi.dp(this@KaliSetupActivity, 9))
      background = chipDrawable(false)
      setTextColor(Color.WHITE)
      JellyTouch.attach(this, 0.92f)
      setOnClickListener(android.view.View.OnClickListener { onClick() })
    }

  private fun tintChip(v: TextView, selected: Boolean) {
    v.background = chipDrawable(selected)
    v.setTextColor(Color.parseColor(if (selected) "#0E1418" else "#FFFFFF"))
  }

  private fun chipDrawable(selected: Boolean): GradientDrawable =
    GradientDrawable().apply {
      cornerRadius = GlassUi.dp(this@KaliSetupActivity, 12).toFloat()
      setColor(Color.parseColor(if (selected) "#D9FFFFFF" else "#26FFFFFF"))
      setStroke(GlassUi.dp(this@KaliSetupActivity, 1), Color.parseColor("#40FFFFFF"))
    }

  private fun copy(text: String) {
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("cmd", text))
    toast("已复制：$text")
  }

  private fun toast(msg: String) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
  }
}
