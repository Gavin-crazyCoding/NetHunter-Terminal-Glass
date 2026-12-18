package com.offsec.nhterm.dolphy.tools

import android.graphics.Color
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager

/** QR 图片素材库喵 */
class QrSpoofActivity : AppCompatActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_qr_spoof))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_qr_spoof_hint)))

    val images: List<String> = runCatching {
      (assets.list("qr_spoofer/audio")?.toList() ?: emptyList()).filter {
        it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".svg")
      }
    }.getOrDefault(emptyList())

    if (images.isEmpty()) {
      page.content.addView(TextView(this).apply {
        text = getString(R.string.dolphy_no_images)
        setTextColor(Color.parseColor("#99FFFFFF"))
        textSize = 13f
      })
      return
    }

    val card = GlassUi.card(this)
    images.forEachIndexed { i, name ->
      card.addView(GlassUi.row(this, name, getString(R.string.dolphy_qr_asset), "🖼") {
        runCatching {
          val bmp = android.graphics.BitmapFactory.decodeStream(
            assets.open("qr_spoofer/audio/$name")
          )
          androidx.appcompat.app.AlertDialog.Builder(this@QrSpoofActivity, R.style.DialogStyle)
            .setTitle(name)
            .setView(ImageView(this@QrSpoofActivity).apply { setImageBitmap(bmp) })
            .setPositiveButton(android.R.string.ok, null)
            .show()
        }
      })
      if (i != images.lastIndex) card.addView(GlassUi.divider(this))
    }
    page.content.addView(GlassUi.spaced(this, card))
  }
}
