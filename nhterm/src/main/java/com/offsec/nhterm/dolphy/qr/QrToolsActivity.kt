package com.offsec.nhterm.dolphy.qr

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/**
 * QR 工具页喵（对应 Dolphy 的 QR tools）。
 *
 * 生成二维码：输入文本 → 立刻画出二维码，可保存到相册目录喵。
 * 用 ZXing core 生成（不依赖任何 UI 库，体积很小）喵。
 */
class QrToolsActivity : AppCompatActivity() {

  private lateinit var imageView: ImageView
  private lateinit var inputEt: EditText
  private var currentBitmap: Bitmap? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_qr))

    // 输入卡喵
    val inputCard = GlassUi.card(this)
    val (wrap, et) = GlassUi.input(
      this, getString(R.string.dolphy_qr_text), "https://example.com 或任意文本",
    )
    inputEt = et
    inputCard.addView(wrap)
    page.content.addView(GlassUi.spaced(this, inputCard))

    // 生成按钮喵
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_qr_generate)) {
      generate()
    })
    page.content.addView(GlassUi.buttonGhost(this, getString(R.string.dolphy_qr_save)) {
      save()
    })

    // 二维码显示卡喵
    val qrCard = GlassUi.card(this)
    val holder = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = android.view.Gravity.CENTER
      setPadding(
        GlassUi.dp(this@QrToolsActivity, 16), GlassUi.dp(this@QrToolsActivity, 20),
        GlassUi.dp(this@QrToolsActivity, 16), GlassUi.dp(this@QrToolsActivity, 20),
      )
    }
    imageView = ImageView(this).apply {
      layoutParams = LinearLayout.LayoutParams(
        GlassUi.dp(this@QrToolsActivity, 220), GlassUi.dp(this@QrToolsActivity, 220))
    }
    holder.addView(imageView)
    holder.addView(TextView(this).apply {
      text = getString(R.string.dolphy_qr_hint)
      textSize = 12f
      setTextColor(Color.parseColor("#99FFFFFF"))
      setPadding(0, GlassUi.dp(this@QrToolsActivity, 12), 0, 0)
    })
    qrCard.addView(holder)
    page.content.addView(GlassUi.spaced(this, qrCard))
  }

  /** 生成二维码喵 */
  private fun generate() {
    val text = inputEt.text.toString().trim()
    if (text.isBlank()) {
      Toast.makeText(this, R.string.dolphy_qr_need_text, Toast.LENGTH_SHORT).show()
      return
    }
    // 用自研编码器生成（零依赖）喵
    val bmp = QrCode.bitmap(text, 640)
    if (bmp == null) {
      Toast.makeText(this, R.string.dolphy_qr_fail, Toast.LENGTH_SHORT).show()
      return
    }
    currentBitmap = bmp
    imageView.setImageBitmap(bmp)
  }

  /** 保存到 /sdcard/nhterm-qr喵 */
  private fun save() {
    val bmp = currentBitmap
    if (bmp == null) {
      Toast.makeText(this, R.string.dolphy_qr_need_gen, Toast.LENGTH_SHORT).show()
      return
    }
    val dir = java.io.File("/sdcard/nhterm-qr").apply { mkdirs() }
    val file = java.io.File(dir, "qr-${System.currentTimeMillis()}.png")
    val ok = runCatching {
      file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.isSuccess
    Toast.makeText(
      this,
      if (ok) getString(R.string.dolphy_qr_saved, file.absolutePath)
      else getString(R.string.dolphy_qr_fail),
      Toast.LENGTH_LONG,
    ).show()
  }
}
