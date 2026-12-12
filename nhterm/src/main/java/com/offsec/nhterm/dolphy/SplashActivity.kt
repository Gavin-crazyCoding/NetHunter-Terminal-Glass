package com.offsec.nhterm.dolphy

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R

/**
 * 开机动画页喵（移植自 Dolphy 的 `SplashScreen`）。
 *
 * 效果：图标雨 + 中央大字 + 2.2 秒后自动跳转喵。
 * 图标已换成 NetHunter 风格（终端 / 骷髅 / WiFi / 天线 / NFC / USB / 漏洞 / 芯片）喵。
 */
class SplashActivity : AppCompatActivity() {

  companion object {
    /** 动画停留时长，与原版一致喵 */
    private const val DURATION_MS = 2200L
  }

  private val ui = Handler(Looper.getMainLooper())
  private lateinit var rain: IconRainView

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val root = FrameLayout(this).apply {
      setBackgroundColor(Color.parseColor("#04070B"))
    }

    // 图标雨喵
    rain = IconRainView(this)
    root.addView(rain, FrameLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

    // 中央标题喵
    val title = TextView(this).apply {
      text = "NetHunter"
      textSize = 38f
      setTextColor(Color.WHITE)
      typeface = Typeface.DEFAULT_BOLD
      letterSpacing = 0.08f
      gravity = Gravity.CENTER
      // 轻微发光喵
      setShadowLayer(28f, 0f, 0f, Color.parseColor("#A69FC4D8"))
    }
    root.addView(title, FrameLayout.LayoutParams(
      ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { gravity = Gravity.CENTER })

    // 副标题喵
    val sub = TextView(this).apply {
      text = getString(R.string.splash_subtitle)
      textSize = 13f
      setTextColor(Color.parseColor("#9FC4D8"))
      letterSpacing = 0.12f
      gravity = Gravity.CENTER
    }
    root.addView(sub, FrameLayout.LayoutParams(
      ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
      gravity = Gravity.CENTER
      topMargin = dp(86)
    })

    setContentView(root)

    // 淡入喵
    title.alpha = 0f
    sub.alpha = 0f
    title.animate().alpha(1f).setDuration(500).start()
    sub.animate().alpha(1f).setDuration(700).start()

    // 到时跳主界面喵
    ui.postDelayed({ goNext() }, DURATION_MS)
  }

  override fun onDestroy() {
    super.onDestroy()
    ui.removeCallbacksAndMessages(null)
    rain.stop()
  }

  /** 跳到主界面喵 */
  private fun goNext() {
    if (isFinishing) return
    runCatching {
      // 开机就申请悬浮窗权限喵 —— 没有它 AI 悬浮球永远不出现喵
      runCatching {
        if (com.offsec.nhterm.ai.AiConfig.bubbleEnabled(this)
          && !com.offsec.nhterm.ai.AiEntry.canDrawOverlay(this)
        ) {
          com.offsec.nhterm.ai.AiEntry.requestOverlay(this)
        }
      }
      startActivity(Intent(this, com.offsec.nhterm.ui.term.NeoTermActivity::class.java))
      overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
    finish()
  }

  private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
