package com.offsec.nhterm.ui.nh

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.tools.ChrootManager
import com.offsec.nhterm.tools.KaliSession
import com.offsec.nhterm.tools.KaliServices
import com.offsec.nhterm.tools.LocaleHelper
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.JellyTouch
import com.offsec.nhterm.tools.NhScripts
import com.offsec.nhterm.tools.ThemeManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Kali Chroot 管理页喵。
 *
 * 对应 NHLauncher 的 `ChrootManagerFragment`，功能对齐：
 *   - 查看当前状态（已挂载 / 未挂载、chroot 路径）
 *   - 挂载 / 卸载（调官方 bootkali_init / killkali）
 *   - 备份到 .tar.gz
 *   - 从备份恢复
 * 输出日志滚动显示，和官方那台"黑底绿字日志"体验一致，但换成玻璃卡片喵。
 */
class NhChrootActivity : AppCompatActivity() {

  companion object {
    const val EXTRA_TAB = "tab"
    const val TAB_MAIN = 0
    const val TAB_BACKUP = 1
  }

  private lateinit var statusText: TextView
  private lateinit var logView: TextView
  private lateinit var healthCard: LinearLayout
  private lateinit var serviceCard: LinearLayout
  private lateinit var serviceContainer: LinearLayout
  private lateinit var healthContainer: LinearLayout
  private lateinit var logCard: LinearLayout
  private val ui = Handler(Looper.getMainLooper())

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)
    ChrootManager.init(this)

    val root = FrameLayout(this)
    root.setBackgroundColor(
      if (ThemeManager.isGlass()) Color.TRANSPARENT
      else androidx.core.content.ContextCompat.getColor(this, R.color.terminal_background)
    )

    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    // 标题栏喵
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
      text = getString(R.string.nh_chroot_title)
      textSize = 20f; setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
    })
    column.addView(header)

    // 滚动区喵
    val scroll = ScrollView(this).apply { clipToPadding = false }
    val content = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(14), dp(6), dp(14), dp(40))
    }

    // 状态卡片喵
    val stateCard = card()
    statusText = TextView(this).apply {
      textSize = 15f
      setTextColor(Color.WHITE)
      setPadding(dp(16), dp(16), dp(16), dp(16))
    }
    stateCard.addView(statusText)
    content.addView(stateCard)

    // 路径卡片喵
    val pathCard = card()
    pathCard.addView(TextView(this).apply {
      text = ChrootManager.CHROOT
      textSize = 12.5f
      setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(dp(16), dp(14), dp(16), dp(14))
    })
    content.addView(spaced(pathCard))

    // 挂载健康面板喵：逐项体检 + 一键自愈喵
    healthCard = card()
    healthContainer = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(16), dp(14), dp(16), dp(14))
    }
    healthCard.addView(healthContainer)
    content.addView(spaced(healthCard))

    // 一键自愈按钮喵
    content.addView(spaced(actionRow(getString(R.string.nh_btn_heal)) { doHeal() }))

    // Kali 服务面板喵
    serviceCard = card()
    serviceContainer = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(16), dp(14), dp(16), dp(14))
    }
    serviceCard.addView(serviceContainer)
    content.addView(spaced(serviceCard))

    // 操作按钮喵
    content.addView(spaced(actionRow(getString(R.string.nh_btn_mount)) { doMount() }))
    content.addView(spaced(actionRow(getString(R.string.nh_btn_unmount)) { doUnmount() }))
    content.addView(spaced(actionRow(getString(R.string.nh_btn_kali_term)) { toggleKaliTerminal() }))
    content.addView(spaced(actionRow(getString(R.string.nh_btn_kali_check)) { checkKaliEnv() }))
    content.addView(spaced(actionRow(getString(R.string.nh_btn_backup)) { doBackup() }))
    content.addView(spaced(actionRow(getString(R.string.nh_btn_restore)) { doRestore() }))

    // 日志卡片喵（等宽字体、可滚动）喵
    logCard = card()
    logView = TextView(this).apply {
      text = getString(R.string.nh_log_hint)
      textSize = 11.5f
      setTextColor(Color.parseColor("#A8D8B0"))
      typeface = android.graphics.Typeface.MONOSPACE
      setPadding(dp(14), dp(14), dp(14), dp(14))
      setTextIsSelectable(true)
    }
    val logScroll = ScrollView(this).apply {
      addView(logView)
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(260))
    }
    logCard.addView(logScroll)
    content.addView(spaced(logCard))

    scroll.addView(content)
    column.addView(scroll, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    root.addView(column)
    setContentView(root)

    refreshState()

    if (intent.getIntExtra(EXTRA_TAB, TAB_MAIN) == TAB_BACKUP) {
      ui.postDelayed({ doBackup() }, 400)
    }
  }

  override fun onResume() {
    super.onResume()
    refreshState()
  }

  // ==================== 动作喵 ====================

  private fun doMount() = runAsync(getString(R.string.nh_btn_mount)) {
    val (ok, log) = ChrootManager.mount()
    appendLog(log.ifBlank { if (ok) "挂载成功" else "挂载失败" })
    // 挂载成功后自动把终端切进 Kali 环境喵。
    // 这样新建的会话直接就是 `root@kali:~`，而不是 Android shell ——
    // 否则 PATH 里 /system/bin 优先，node/claude 这类工具会用 Android 的版本，
    // 然后报 "Path /root does not exist" 喵。
    if (ok && !KaliSession.isEnabled(this@NhChrootActivity)) {
      val applied = KaliSession.enableKaliTerminal(this@NhChrootActivity)
      appendLog(
        if (applied) "✓ 已自动切换终端到 Kali 环境（新建会话生效）喵"
        else "⚠ 自动切换失败，请手动点「切换到 Kali 终端」喵"
      )
    }
    ok
  }

  private fun doUnmount() = runAsync(getString(R.string.nh_btn_unmount)) {
    val (ok, log) = ChrootManager.unmount()
    appendLog(log.ifBlank { if (ok) "卸载完成" else "卸载失败" })
    ok
  }

  /**
   * 切换终端环境：在 Android shell ↔ Kali chroot 之间切喵。
   *
   * 这就是官方 NHLauncher 用 `assets/bin_aarch64/kali` 做的事喵——
   * 挂载只是第一步，把会话切进 chroot 才是关键喵。
   */
  private fun toggleKaliTerminal() = runAsync(getString(R.string.nh_btn_kali_term)) {
    if (KaliSession.isEnabled(this@NhChrootActivity)) {
      val ok = KaliSession.disableKaliTerminal(this@NhChrootActivity)
      appendLog(
        if (ok) "✓ 已切回 Android shell（新建会话生效）喵"
        else "✗ 切回失败喵"
      )
      ok
    } else {
      if (!ChrootManager.isMounted()) {
        appendLog("✗ chroot 还没挂载，先挂载再切喵")
        return@runAsync false
      }
      val ok = KaliSession.enableKaliTerminal(this@NhChrootActivity)
      appendLog(
        if (ok) "✓ 已切换到 Kali 终端（**新建会话**生效，旧会话需重开）喵"
        else "✗ 切换失败喵"
      )
      ok
    }
  }

  /** 自检当前终端环境喵 */
  private fun checkKaliEnv() = runAsync(getString(R.string.nh_btn_kali_check)) {
    appendLog(KaliSession.diagnostics(this@NhChrootActivity))
    true
  }

  /** 备份：生成到 /sdcard/nhterm-backup/kali-<时间>.tar.gz喵 */
  private fun doBackup() = runAsync(getString(R.string.nh_btn_backup)) {
    val dir = File("/sdcard/nhterm-backup").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    val target = File(dir, "kali-$stamp.tar.gz").absolutePath
    appendLog("备份目标：$target")
    val (ok, log) = NhScripts.backup(this@NhChrootActivity, ChrootManager.CHROOT, target)
    appendLog(log.ifBlank { if (ok) "备份完成" else "备份失败" })
    ok
  }

  /** 恢复：列出已有备份让用户选喵 */
  private fun doRestore() {
    val dir = File("/sdcard/nhterm-backup")
    val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".tar.gz") }
      ?.sortedByDescending { it.lastModified() } ?: emptyList()
    if (files.isEmpty()) {
      Toast.makeText(this, R.string.nh_no_backup, Toast.LENGTH_SHORT).show()
      return
    }
    val labels = files.map { it.name }.toTypedArray()
    androidx.appcompat.app.AlertDialog.Builder(this, R.style.DialogStyle)
      .setTitle(R.string.nh_btn_restore)
      .setItems(labels) { _, which ->
        val pick = files[which]
        confirmRestore(pick)
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun confirmRestore(file: File) {
    androidx.appcompat.app.AlertDialog.Builder(this, R.style.DialogStyle)
      .setTitle(R.string.nh_restore_confirm_title)
      .setMessage(getString(R.string.nh_restore_confirm_msg, file.name))
      .setPositiveButton(android.R.string.ok) { _, _ ->
        runAsync(getString(R.string.nh_btn_restore)) {
          val (ok, log) = NhScripts.restore(
            this@NhChrootActivity, file.absolutePath, ChrootManager.CHROOT,
          )
          appendLog(log.ifBlank { if (ok) "恢复完成" else "恢复失败" })
          ok
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  // ==================== 工具喵 ====================

  /** 后台跑任务，结束刷新状态喵 */
  private fun runAsync(label: String, block: () -> Boolean) {
    appendLog("▶ $label ...")
    Thread {
      val ok = runCatching { block() }.getOrElse {
        appendLog("异常：${it.message}")
        false
      }
      ui.post {
        refreshState()
        Toast.makeText(
          this,
          if (ok) getString(R.string.nh_done) else getString(R.string.nh_failed),
          Toast.LENGTH_SHORT,
        ).show()
      }
    }.start()
  }

  private fun appendLog(text: String) {
    ui.post {
      logView.append("\n" + text.trimEnd())
    }
  }

  /**
   * 渲染挂载健康面板喵。
   *
   * 每一项一行：绿点=健康、黄点=已挂载但有问题、红点=未挂载喵。
   */
  private fun renderHealth(report: List<ChrootManager.MountItem> = ChrootManager.healthReport()) {
    if (!::healthContainer.isInitialized) return
    healthContainer.removeAllViews()
    val title = TextView(this).apply {
      text = getString(R.string.nh_health_title)
      textSize = 13f
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      setTextColor(Color.WHITE)
      setPadding(0, 0, 0, dp(8))
    }
    healthContainer.addView(title)

    for (item in report) {
      val dot = when {
        item.healthy -> "●"
        item.mounted -> "◐"
        else -> "○"
      }
      val color = when {
        item.healthy -> Color.parseColor("#6FD08C")   // 绿喵
        item.mounted -> Color.parseColor("#E8C15A")   // 黄喵
        else -> Color.parseColor("#E8706A")           // 红喵
      }
      val row = TextView(this).apply {
        text = "$dot  ${item.name}  —  ${item.detail}"
        textSize = 12f
        setTextColor(color)
        setPadding(0, dp(3), 0, dp(3))
        setTextIsSelectable(true)
      }
      healthContainer.addView(row)
    }

    val summary = TextView(this).apply {
      val okCount = report.count { it.healthy }
      text = getString(R.string.nh_health_summary, okCount, report.size)
      textSize = 11.5f
      setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(0, dp(8), 0, 0)
    }
    healthContainer.addView(summary)
  }

  /**
   * 渲染 Kali 服务面板喵。
   *
   * 每个服务一行：名称 + 状态点 + 「启动/停止」按钮喵。
   */
  private fun renderServices() {
    if (!::serviceContainer.isInitialized) return
    serviceContainer.removeAllViews()

    val title = TextView(this).apply {
      text = getString(R.string.nh_services_title)
      textSize = 13f
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      setTextColor(Color.WHITE)
      setPadding(0, 0, 0, dp(8))
    }
    serviceContainer.addView(title)

    val installed = KaliServices.installed()
    if (installed.isEmpty()) {
      serviceContainer.addView(TextView(this).apply {
        text = getString(R.string.nh_services_empty)
        textSize = 12f
        setTextColor(Color.parseColor("#EDEFF2"))
        setPadding(0, dp(4), 0, 0)
      })
      return
    }

    val zh = LocaleHelper.current() != "en"
    for (svc in installed) {
      val state = KaliServices.state(svc.name)
      val running = state == KaliServices.State.RUNNING
      val dot = if (running) "●" else "○"
      val color = if (running) Color.parseColor("#6FD08C") else Color.parseColor("#8A9BA8")

      val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(6), 0, dp(6))
      }
      val nameView = TextView(this).apply {
        text = "$dot  ${svc.label(zh)}"
        textSize = 12.5f
        setTextColor(color)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
      }
      row.addView(nameView)

      val btn = TextView(this).apply {
        text = getString(if (running) R.string.nh_service_stop else R.string.nh_service_start)
        textSize = 11.5f
        setTextColor(Color.WHITE)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = glassBlock()
        isClickable = true
        setOnClickListener {
          val action = if (running) "stop" else "start"
          runAsync(if (running) getString(R.string.nh_service_stop) else getString(R.string.nh_service_start)) {
            val (ok, msg) = KaliServices.control(svc.name, action)
            runOnUiThread { renderServices() }
            appendLog("${svc.name} $action -> ${if (ok) "OK" else "FAIL"} ${msg.take(80)}")
            ok
          }
        }
      }
      JellyTouch.attach(btn, 0.95f)
      row.addView(btn)
      serviceContainer.addView(row)
    }
  }

  /**
   * 一键自愈喵：把能修的挂载都修一遍，然后刷新面板和状态喵。
   */
  private fun doHeal() {
    runAsync(getString(R.string.nh_btn_heal)) {
      val (allHealthy, report) = ChrootManager.healAll()
      runOnUiThread { renderHealth(report) }
      appendLog(
        if (allHealthy) "自愈完成：全部挂载项健康"
        else "自愈完成，但仍有 ${report.count { !it.healthy }} 项异常"
      )
      allHealthy
    }
  }

  private fun refreshState() {
    val mounted = ChrootManager.isMounted()
    statusText.text = if (mounted) {
      getString(R.string.nh_state_mounted)
    } else {
      getString(R.string.nh_state_unmounted)
    }
    statusText.setTextColor(
      Color.parseColor(if (mounted) "#8CFFB0" else "#FFB4A8")
    )
    // 顺手刷新健康面板和服务面板喵
    runCatching { renderHealth() }
    runCatching { renderServices() }
  }

  private fun card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = glassBlock()
    clipToOutline = true
  }

  private fun actionRow(text: String, onClick: () -> Unit): View {
    val row = TextView(this).apply {
      this.text = text
      textSize = 15.5f
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(dp(16), dp(16), dp(16), dp(16))
      background = glassBlock()
      isClickable = true
      setOnClickListener { onClick() }
    }
    JellyTouch.attach(row, 0.985f)
    return row
  }

  private fun spaced(v: View): View {
    val p = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    p.topMargin = dp(10)
    v.layoutParams = p
    return v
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
