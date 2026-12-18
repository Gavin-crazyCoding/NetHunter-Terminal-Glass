package com.offsec.nhterm.ui.nh

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.JellyTouch
import com.offsec.nhterm.tools.KaliService
import com.offsec.nhterm.tools.NhRunner
import com.offsec.nhterm.tools.NhStore
import com.offsec.nhterm.tools.ThemeManager

/**
 * Kali 服务管理页喵。
 *
 * 对应 NHLauncher 的 `KaliServicesFragment`：
 *   - 列出所有服务（名称 / 描述 / 运行状态）
 *   - 点开关启动或停止
 *   - 长按可编辑或删除
 *   - 右上加号新增
 *
 * 每行是玻璃卡片，开关是自绘的胶囊（不依赖 Material Switch，
 * 保证和整体流体玻璃风格一致）喵。
 */
class NhServicesActivity : AppCompatActivity() {

  private lateinit var content: LinearLayout
  private val ui = Handler(Looper.getMainLooper())
  private lateinit var services: MutableList<KaliService>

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
      text = getString(R.string.nh_kali_services)
      textSize = 20f; setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    // 新增按钮喵
    header.addView(TextView(this).apply {
      text = "＋"; textSize = 22f; setTextColor(Color.WHITE)
      setPadding(dp(10), 0, dp(10), dp(2))
      isClickable = true
      setOnClickListener { addService() }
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
    services = NhStore.loadServices(this)
    build()
  }

  private fun build() {
    content.removeAllViews()
    services.forEach { svc ->
      content.addView(serviceCard(svc))
    }
    if (services.isEmpty()) {
      content.addView(TextView(this).apply {
        text = getString(R.string.nh_empty_hint)
        textSize = 13.5f
        setTextColor(Color.parseColor("#99FFFFFF"))
        gravity = Gravity.CENTER
        setPadding(0, dp(40), 0, dp(40))
      })
    }
  }

  /** 单个服务卡片喵 */
  private fun serviceCard(svc: KaliService): View {
    val card = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      background = glassBlock()
      clipToOutline = true
      setPadding(dp(16), dp(14), dp(14), dp(14))
    }
    val p = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    p.topMargin = dp(10)
    card.layoutParams = p

    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(TextView(this).apply {
      text = svc.name
      textSize = 15.5f
      setTextColor(Color.WHITE)
    })
    texts.addView(TextView(this).apply {
      text = svc.description
      textSize = 12.5f
      setTextColor(Color.parseColor("#B3FFFFFF"))
      setPadding(0, dp(2), 0, 0)
    })
    // 状态行喵
    val stateLine = TextView(this).apply {
      text = if (svc.status.isBlank()) getString(R.string.nh_state_unknown) else svc.status
      textSize = 11.5f
      setTextColor(
        if (svc.isRunning) Color.parseColor("#8CFFB0") else Color.parseColor("#99FFFFFF")
      )
      setPadding(0, dp(4), 0, 0)
    }
    texts.addView(stateLine)
    card.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

    // 自绘开关喵
    val toggle = makeToggle(svc.isRunning) { on ->
      if (on) startService(svc) else stopService(svc)
    }
    card.addView(toggle)

    // 长按编辑喵
    card.setOnLongClickListener {
      editService(svc)
      true
    }
    JellyTouch.attach(card, 0.99f)
    return card
  }

  /** 自绘胶囊开关（玻璃风格）喵 */
  private fun makeToggle(checked: Boolean, onChange: (Boolean) -> Unit): View {
    val w = dp(48)
    val h = dp(28)
    val knobSize = dp(22)

    val track = FrameLayout(this).apply {
      layoutParams = LinearLayout.LayoutParams(w, h)
      background = toggleTrack(checked)
      isClickable = true
    }
    val knob = View(this).apply {
      background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor("#FFF2F8FC"))
      }
      layoutParams = FrameLayout.LayoutParams(knobSize, knobSize).apply {
        gravity = Gravity.CENTER_VERTICAL
        leftMargin = if (checked) w - knobSize - dp(3) else dp(3)
      }
    }
    track.addView(knob)
    var state = checked
    track.setOnClickListener {
      state = !state
      track.background = toggleTrack(state)
      (knob.layoutParams as FrameLayout.LayoutParams).leftMargin =
        if (state) w - knobSize - dp(3) else dp(3)
      knob.requestLayout()
      knob.animate()
        .scaleX(1.18f).scaleY(1.18f)
        .setDuration(110)
        .withEndAction {
          knob.animate().scaleX(1f).scaleY(1f)
            .setInterpolator(android.view.animation.OvershootInterpolator(3f))
            .setDuration(280).start()
        }
        .start()
      onChange(state)
    }
    JellyTouch.attach(track, 0.94f)
    return track
  }

  private fun toggleTrack(on: Boolean) = GradientDrawable().apply {
    cornerRadius = dp(14).toFloat()
    setColor(
      Color.parseColor(if (on) "#5C9FC4D8" else "#33FFFFFF")
    )
    setStroke(dp(1), Color.parseColor("#40FFFFFF"))
  }

  // ==================== 动作喵 ====================

  private fun startService(svc: KaliService) {
    appendToast(getString(R.string.nh_starting, svc.name))
    Thread {
      val (ok, out) = NhRunner.startService(svc)
      svc.status = if (ok) "[+] running" else "[-] stopped"
      NhStore.saveServices(this, services)
      ui.post {
        build()
        appendToast(out.ifBlank {
          getString(if (ok) R.string.nh_done else R.string.nh_failed)
        })
      }
    }.start()
  }

  private fun stopService(svc: KaliService) {
    appendToast(getString(R.string.nh_stopping, svc.name))
    Thread {
      val (ok, out) = NhRunner.stopService(svc)
      svc.status = if (ok) "[-] stopped" else svc.status
      NhStore.saveServices(this, services)
      ui.post {
        build()
        appendToast(out.ifBlank {
          getString(if (ok) R.string.nh_done else R.string.nh_failed)
        })
      }
    }.start()
  }

  /** 编辑 / 删除服务喵 */
  private fun editService(svc: KaliService) {
    androidx.appcompat.app.AlertDialog.Builder(this, R.style.DialogStyle)
      .setTitle(svc.name)
      .setItems(
        arrayOf(
          getString(R.string.nh_edit),
          getString(R.string.nh_delete),
        )
      ) { _, which ->
        if (which == 0) showEditDialog(svc) else {
          services.remove(svc)
          NhStore.saveServices(this, services)
          build()
        }
      }
      .show()
  }

  private fun showEditDialog(svc: KaliService?) {
    val pad = dp(16)
    val box = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(pad, dp(8), pad, 0)
    }
    val nameEt = input(getString(R.string.nh_field_name), svc?.name ?: "")
    val descEt = input(getString(R.string.nh_field_desc), svc?.description ?: "")
    val startEt = input(getString(R.string.nh_field_start), svc?.commandForStart ?: "")
    val stopEt = input(getString(R.string.nh_field_stop), svc?.commandForStop ?: "")
    listOf(nameEt, descEt, startEt, stopEt).forEach { box.addView(it.first); box.addView(it.second) }

    androidx.appcompat.app.AlertDialog.Builder(this, R.style.DialogStyle)
      .setTitle(if (svc == null) R.string.nh_add_service else R.string.nh_edit)
      .setView(box)
      .setPositiveButton(android.R.string.ok) { _, _ ->
        val target = svc ?: KaliService(
          name = "", description = "", commandForStart = "",
        ).also { services.add(it) }
        target.name = nameEt.second.text.toString().ifBlank { "Service" }
        target.description = descEt.second.text.toString()
        target.commandForStart = startEt.second.text.toString()
        target.commandForStop = stopEt.second.text.toString()
        NhStore.saveServices(this, services)
        build()
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun addService() = showEditDialog(null)

  /** 标签 + 输入框喵 */
  private fun input(label: String, value: String): Pair<TextView, android.widget.EditText> {
    val tv = TextView(this).apply {
      text = label
      textSize = 12.5f
      setTextColor(Color.parseColor("#9FC4D8"))
      setPadding(0, dp(10), 0, dp(4))
    }
    val et = android.widget.EditText(this).apply {
      setText(value)
      textSize = 14f
      setTextColor(Color.WHITE)
      setHintTextColor(Color.parseColor("#66FFFFFF"))
      setBackgroundColor(Color.parseColor("#1AFFFFFF"))
      setPadding(dp(10), dp(8), dp(10), dp(8))
    }
    return tv to et
  }

  private fun appendToast(msg: String) {
    Toast.makeText(this, msg.take(200), Toast.LENGTH_SHORT).show()
  }

  private fun glassBlock(): android.graphics.drawable.Drawable {
    val body = GradientDrawable().apply {
      cornerRadius = dp(18).toFloat()
      colors = intArrayOf(Color.parseColor("#B3202A38"), Color.parseColor("#BF151B25"))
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
