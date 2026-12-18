package com.offsec.nhterm.dolphy.nfc

import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * NFC/RFID 卡数据库喵。
 *
 * 对应 Dolphy 的 `CardCatalogScreen`：90 张参考卡，
 * 支持按名称、分类、ATQA、SAK、AID 搜索喵。
 */
class NfcCardDbActivity : AppCompatActivity() {

  private lateinit var listContainer: LinearLayout
  private lateinit var countView: TextView
  private var query = ""
  private var category: String? = null
  private var categoryRow: LinearLayout? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_card_db))

    // 搜索框喵
    val searchCard = GlassUi.card(this)
    val (searchWrap, searchEt) = GlassUi.input(
      this, getString(R.string.dolphy_search_label),
      getString(R.string.dolphy_card_search_hint),
    )
    searchCard.addView(searchWrap)
    page.content.addView(GlassUi.spaced(this, searchCard))

    searchEt.addTextChangedListener(object : TextWatcher {
      override fun afterTextChanged(s: Editable?) {
        query = s?.toString().orEmpty()
        refresh()
      }
      override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
      override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    })

    // 分类 chips喵
    categoryRow = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
    }
    val chipScroll = android.widget.HorizontalScrollView(this).apply {
      isHorizontalScrollBarEnabled = false
      addView(categoryRow)
    }
    page.content.addView(GlassUi.spaced(this, chipScroll))

    // 计数喵
    countView = TextView(this).apply {
      textSize = 12.5f
      setTextColor(Color.parseColor("#9FC4D8"))
      setPadding(GlassUi.dp(this@NfcCardDbActivity, 6), GlassUi.dp(this@NfcCardDbActivity, 12), 0, 0)
    }
    page.content.addView(countView)

    // 列表容器喵
    listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(listContainer)

    buildChips()
    refresh()
  }

  /** 分类胶囊喵 */
  private fun buildChips() {
    val row = categoryRow ?: return
    row.removeAllViews()
    val cats = listOf<String?>(null) + CardCatalog.categories(this)
    cats.forEach { c ->
      val label = c ?: getString(R.string.dolphy_all)
      val selected = (c == category)
      val chip = TextView(this).apply {
        text = label
        textSize = 13f
        setTextColor(if (selected) Color.WHITE else Color.parseColor("#B3FFFFFF"))
        setPadding(
          GlassUi.dp(this@NfcCardDbActivity, 14),
          GlassUi.dp(this@NfcCardDbActivity, 8),
          GlassUi.dp(this@NfcCardDbActivity, 14),
          GlassUi.dp(this@NfcCardDbActivity, 8),
        )
        background = if (selected) {
          GlassUi.accentBlock(this@NfcCardDbActivity)
        } else {
          GlassUi.glassBlock(this@NfcCardDbActivity)
        }
        isClickable = true
        setOnClickListener {
          category = c
          buildChips()
          refresh()
        }
      }
      com.offsec.nhterm.tools.JellyTouch.attach(chip, 0.94f)
      val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
      lp.rightMargin = GlassUi.dp(this, 8)
      row.addView(chip, lp)
    }
  }

  /** 按当前筛选条件重建列表喵 */
  private fun refresh() {
    val cards = CardCatalog.search(this, query, category)
    countView.text = getString(R.string.dolphy_card_count, cards.size)
    listContainer.removeAllViews()

    if (cards.isEmpty()) {
      listContainer.addView(TextView(this).apply {
        text = getString(R.string.dolphy_no_result)
        textSize = 13.5f
        setTextColor(Color.parseColor("#99FFFFFF"))
        gravity = android.view.Gravity.CENTER
        setPadding(0, GlassUi.dp(this@NfcCardDbActivity, 40), 0, 0)
      })
      return
    }

    cards.forEach { card ->
      listContainer.addView(cardView(card))
    }
  }

  /** 单张卡片喵 */
  private fun cardView(card: NfcCard): View {
    val box = GlassUi.card(this)
    val head = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(
        GlassUi.dp(this@NfcCardDbActivity, 16),
        GlassUi.dp(this@NfcCardDbActivity, 14),
        GlassUi.dp(this@NfcCardDbActivity, 16),
        GlassUi.dp(this@NfcCardDbActivity, 8),
      )
    }
    head.addView(TextView(this).apply {
      text = card.name
      textSize = 15.5f
      setTextColor(Color.WHITE)
    })
    head.addView(TextView(this).apply {
      text = card.category + if (card.standard.isNotBlank()) " · ${card.standard}" else ""
      textSize = 12f
      setTextColor(Color.parseColor("#9FC4D8"))
      setPadding(0, GlassUi.dp(this@NfcCardDbActivity, 3), 0, 0)
    })
    box.addView(head)

    // 技术参数喵
    card.technical.forEach { (k, v) ->
      box.addView(GlassUi.kv(this, k, v))
    }

    // 备注喵
    if (card.notes.isNotBlank()) {
      box.addView(TextView(this).apply {
        text = card.notes
        textSize = 12f
        setTextColor(Color.parseColor("#B3FFFFFF"))
        setPadding(
          GlassUi.dp(this@NfcCardDbActivity, 16),
          GlassUi.dp(this@NfcCardDbActivity, 6),
          GlassUi.dp(this@NfcCardDbActivity, 16),
          GlassUi.dp(this@NfcCardDbActivity, 14),
        )
      })
    }
    return GlassUi.spaced(this, box)
  }
}
