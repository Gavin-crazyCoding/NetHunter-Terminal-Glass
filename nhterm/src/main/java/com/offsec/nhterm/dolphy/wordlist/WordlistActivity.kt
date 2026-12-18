package com.offsec.nhterm.dolphy.wordlist

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import java.io.File

/**
 * 词表生成页喵（对应 Dolphy 的 Wordlist 功能）。
 *
 * 选一个配方 → 生成 → 预览前 50 条 → 可保存到 /sdcard喵。
 */
class WordlistActivity : AppCompatActivity() {

  private lateinit var preview: TextView
  private lateinit var statView: TextView
  private val ui = Handler(Looper.getMainLooper())
  private var current: WordlistGenerator.Recipe? = null
  private var generated: List<String> = emptyList()

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_wordlist))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_wordlist_hint)))

    // 配方列表喵
    val card = GlassUi.card(this)
    WordlistGenerator.recipes.forEachIndexed { i, r ->
      val row = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(
          GlassUi.dp(this@WordlistActivity, 16), GlassUi.dp(this@WordlistActivity, 12),
          GlassUi.dp(this@WordlistActivity, 16), GlassUi.dp(this@WordlistActivity, 12),
        )
        isClickable = true
        setOnClickListener { generate(r) }
      }
      com.offsec.nhterm.tools.JellyTouch.attach(row, 0.99f)
      row.addView(TextView(this).apply {
        text = r.labelZh
        textSize = 15f
        setTextColor(Color.WHITE)
      })
      row.addView(TextView(this).apply {
        text = r.descZh + " · 上限 ${r.limit}"
        textSize = 12f
        setTextColor(Color.parseColor("#B3FFFFFF"))
        setPadding(0, GlassUi.dp(this@WordlistActivity, 2), 0, 0)
      })
      card.addView(row)
      if (i != WordlistGenerator.recipes.size - 1) card.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, card))

    // 统计喵
    statView = TextView(this).apply {
      text = getString(R.string.dolphy_wordlist_pick)
      textSize = 13f
      setTextColor(Color.parseColor("#9FC4D8"))
      setPadding(GlassUi.dp(this@WordlistActivity, 6), GlassUi.dp(this@WordlistActivity, 12), 0, 0)
    }
    page.content.addView(statView)

    // 保存按钮喵
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_wordlist_save)) {
      save()
    })

    // 预览喵
    val (prevCard, tv) = GlassUi.logCard(this, 320)
    preview = tv
    page.content.addView(prevCard)
  }

  /** 生成候选喵 */
  private fun generate(recipe: WordlistGenerator.Recipe) {
    current = recipe
    statView.text = getString(R.string.dolphy_wordlist_working)
    Thread {
      val list = WordlistGenerator.generate(recipe).take(recipe.limit).toList()
      ui.post {
        generated = list
        statView.text = getString(R.string.dolphy_wordlist_count, list.size)
        preview.text = list.take(50).joinToString("\n") +
          if (list.size > 50) "\n… 共 ${list.size} 条" else ""
        Toast.makeText(
          this, getString(R.string.dolphy_wordlist_count, list.size), Toast.LENGTH_SHORT,
        ).show()
      }
    }.start()
  }

  /** 保存到 /sdcard/nhterm-wordlists喵 */
  private fun save() {
    if (generated.isEmpty()) {
      Toast.makeText(this, R.string.dolphy_wordlist_empty, Toast.LENGTH_SHORT).show()
      return
    }
    val r = current ?: return
    Thread {
      val dir = File("/sdcard/nhterm-wordlists").apply { mkdirs() }
      val file = File(dir, "wordlist-${r.id}-${System.currentTimeMillis()}.txt")
      runCatching { file.writeText(generated.joinToString("\n")) }
      ui.post {
        Toast.makeText(
          this,
          if (file.exists()) getString(R.string.dolphy_wordlist_saved, file.absolutePath)
          else getString(R.string.dolphy_wordlist_save_fail),
          Toast.LENGTH_LONG,
        ).show()
      }
    }.start()
  }
}
