package com.offsec.nhterm.dolphy.chat

import android.graphics.Color
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.dolphy.GlassUi
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.ThemeManager
import org.json.JSONArray
import org.json.JSONObject

/** Dolphy 本地聊天页喵：消息存 SharedPreferences，玻璃气泡 */
class DolphyChatActivity : AppCompatActivity() {
  private lateinit var messages: LinearLayout
  private lateinit var inputEt: EditText
  private val prefs by lazy { getSharedPreferences("nh_dolphy_chat", MODE_PRIVATE) }

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val page = GlassUi.page(this, getString(R.string.dolphy_chat))
    page.content.addView(GlassUi.note(this, getString(R.string.dolphy_chat_desc)))

    messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(messages, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

    val inputCard = GlassUi.card(this)
    val (w, et) = GlassUi.input(this, getString(R.string.dolphy_chat_input), "输入消息…")
    inputEt = et; inputCard.addView(w)
    page.content.addView(GlassUi.spaced(this, inputCard))
    page.content.addView(GlassUi.button(this, getString(R.string.dolphy_chat_send)) { send() })

    render()
  }

  private fun load(): JSONArray = runCatching {
    JSONArray(prefs.getString("msgs", "[]"))
  }.getOrDefault(JSONArray())

  private fun send() {
    val text = inputEt.text.toString().trim()
    if (text.isBlank()) return
    val arr = load()
    arr.put(JSONObject().put("who", "me").put("text", text))
    prefs.edit().putString("msgs", arr.toString()).apply()
    inputEt.setText("")
    render()
  }

  private fun render() {
    messages.removeAllViews()
    val arr = load()
    if (arr.length() == 0) {
      messages.addView(TextView(this).apply {
        text = getString(R.string.dolphy_chat_empty)
        setTextColor(Color.parseColor("#99FFFFFF"))
        textSize = 13f
        gravity = android.view.Gravity.CENTER
      })
      return
    }
    for (i in 0 until arr.length()) {
      val o = arr.getJSONObject(i)
      val mine = o.optString("who") == "me"
      val bubble = TextView(this).apply {
        text = (if (mine) "[我] " else "[Dolphy] ") + o.optString("text")
        textSize = 14f
        setTextColor(Color.WHITE)
        background = GlassUi.glassBlock(this@DolphyChatActivity)
        setPadding(GlassUi.dp(this@DolphyChatActivity, 14), GlassUi.dp(this@DolphyChatActivity, 10),
          GlassUi.dp(this@DolphyChatActivity, 14), GlassUi.dp(this@DolphyChatActivity, 10))
      }
      val lp = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.gravity = if (mine) android.view.Gravity.END else android.view.Gravity.START
      lp.topMargin = GlassUi.dp(this, 8)
      messages.addView(bubble, lp)
    }
  }
}
