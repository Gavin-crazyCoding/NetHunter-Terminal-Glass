package com.offsec.nhterm.ui.nh

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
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
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.JellyTouch
import com.offsec.nhterm.tools.NhRunner
import com.offsec.nhterm.tools.ThemeManager

/**
 * 通用图形化工具页喵。
 *
 * NHLauncher 里 WPS / EvilTwin / Nmap / SearchSploit 等页面，
 * 结构其实高度一致：**几个输入框 + 一个执行按钮 + 一段输出日志**。
 * 与其为每个工具各写一个 Activity，不如用一个统一的"表单驱动"页面，
 * 按 `TOOL_*` 常量加载不同的字段定义喵。
 *
 * 这样新增工具只需要在 `defs()` 里加一条定义，UI 自动生成，
 * 而且天然统一在流体玻璃风格下喵。
 */
class NhToolActivity : AppCompatActivity() {

  companion object {
    const val EXTRA_TOOL = "tool"

    const val TOOL_WPS = "wps"
    const val TOOL_EVIL_TWIN = "evil_twin"
    const val TOOL_MAC = "macchanger"
    const val TOOL_WIFIPUMPKIN = "wifipumpkin"
    const val TOOL_BADUSB = "badusb"
    const val TOOL_HID = "hid"
    const val TOOL_DUCKHUNTER = "duckhunter"
    const val TOOL_CARSENAL = "carsenal"
    const val TOOL_NMAP = "nmap"
    const val TOOL_SEARCHSPLOIT = "searchsploit"
    const val TOOL_SET = "set"
    const val TOOL_PINEAPPLE = "pineapple"
    const val TOOL_MPC = "mpc"
    const val TOOL_BT = "bluetooth"
    const val TOOL_NFC = "nfc"
    const val TOOL_GPS = "gps"
    const val TOOL_VNC = "vnc"
    const val TOOL_KERNEL = "kernel"
    const val TOOL_MODULES = "modules"
  }

  /** 一个输入字段喵 */
  private data class Field(
    val key: String,
    val label: String,
    val hint: String = "",
    val numeric: Boolean = false,
  )

  /** 一个工具的定义喵 */
  private data class ToolDef(
    val titleRes: Int,
    val descRes: Int,
    val fields: List<Field>,
    /** 参数顺序对应的命令模板，`{key}` 会被替换喵 */
    val command: String,
    val runInChroot: Boolean = true,
    val needsRoot: Boolean = false,
  )

  private lateinit var logView: TextView
  private val ui = Handler(Looper.getMainLooper())
  private val inputs = LinkedHashMap<String, EditText>()
  private lateinit var def: ToolDef

  override fun onCreate(savedInstanceState: Bundle?) {
    // 关键喵：主题必须在 super.onCreate 之前设置，
    // 否则窗口 surface 已经按不透明 AppTheme 创建，页面就会是黑底喵。
    ThemeManager.init(this)
    if (ThemeManager.isGlass()) setTheme(R.style.AppTheme_Glass_NoActionBar)
    else setTheme(R.style.AppTheme_NoActionBar)
    super.onCreate(savedInstanceState)
    if (ThemeManager.isGlass()) GlassStyle.enableBackgroundBlur(this)

    val key = intent.getStringExtra(EXTRA_TOOL) ?: TOOL_NMAP
    def = defs()[key] ?: defs()[TOOL_NMAP]!!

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
      text = getString(def.titleRes)
      textSize = 20f; setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
    })
    column.addView(header)

    val scroll = ScrollView(this).apply { clipToPadding = false }
    val content = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(14), dp(6), dp(14), dp(40))
    }

    // 说明卡喵
    val descCard = card()
    descCard.addView(TextView(this).apply {
      text = getString(def.descRes)
      textSize = 13f
      setTextColor(Color.parseColor("#B3FFFFFF"))
      setPadding(dp(16), dp(14), dp(16), dp(14))
    })
    content.addView(descCard)

    // 输入区：整块玻璃，内部按字段分行喵
    if (def.fields.isNotEmpty()) {
      val formCard = card()
      formCard.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
      ).apply { topMargin = dp(10) }
      def.fields.forEachIndexed { i, f ->
        val wrap = LinearLayout(this).apply {
          orientation = LinearLayout.VERTICAL
          setPadding(dp(16), dp(10), dp(16), dp(12))
        }
        wrap.addView(TextView(this).apply {
          text = f.label
          textSize = 12f
          setTextColor(Color.parseColor("#9FC4D8"))
          setPadding(0, 0, 0, dp(5))
        })
        val et = EditText(this).apply {
          hint = f.hint
          textSize = 14f
          setTextColor(Color.WHITE)
          setHintTextColor(Color.parseColor("#59FFFFFF"))
          inputType = if (f.numeric)
            InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
          setBackgroundColor(Color.parseColor("#1AFFFFFF"))
          setPadding(dp(10), dp(8), dp(10), dp(8))
          setSingleLine()
        }
        inputs[f.key] = et
        wrap.addView(et)
        formCard.addView(wrap)
        if (i != def.fields.size - 1) {
          formCard.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#14FFFFFF"))
          }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        }
      }
      content.addView(formCard)
    }

    // 执行按钮喵
    val runBtn = TextView(this).apply {
      text = getString(R.string.nh_btn_run)
      textSize = 16f
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(dp(16), dp(16), dp(16), dp(16))
      background = accentBlock()
      isClickable = true
      setOnClickListener { execute() }
    }
    JellyTouch.attach(runBtn, 0.98f)
    runBtn.layoutParams = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(12) }
    content.addView(runBtn)

    // 输出日志喵
    val logCard = card()
    logCard.layoutParams = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(12) }
    logView = TextView(this).apply {
      text = getString(R.string.nh_log_hint)
      textSize = 11.5f
      typeface = android.graphics.Typeface.MONOSPACE
      setTextColor(Color.parseColor("#A8D8B0"))
      setPadding(dp(14), dp(14), dp(14), dp(14))
      setTextIsSelectable(true)
    }
    logCard.addView(ScrollView(this).apply {
      addView(logView)
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(220))
    })
    content.addView(logCard)

    scroll.addView(content)
    column.addView(scroll, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    root.addView(column)
    setContentView(root)
  }

  /** 拼命令并执行喵 */
  private fun execute() {
    var cmd = def.command

    // 关键喵：可选字段留空时要连同它的参数名一起删掉，
    // 否则会拼出 "nmap -sV 1.2.3.4 -p " 这种缺参数的非法命令喵。
    def.fields.forEach { f ->
      val v = inputs[f.key]?.text?.toString()?.trim().orEmpty()
      val holder = "{" + f.key + "}"
      if (v.isEmpty()) {
        // 去掉 "-xxx {key}" 整段（含前面空格）喵
        val re = Regex("-{1,2}[A-Za-z][A-Za-z0-9_-]*\\s*" + Regex.escape(holder))
        cmd = cmd.replace(re, "")
        // 去掉残留的占位符喵
        cmd = cmd.replace(holder, "")
      } else {
        cmd = cmd.replace(holder, v)
      }
    }
    if (cmd.contains("{")) {
      Toast.makeText(this, R.string.nh_fill_all, Toast.LENGTH_SHORT).show()
      return
    }
    // 归一化空白喵（注意不要把 "2>&1" 之类粘连在一起）喵
    cmd = cmd.replace(Regex("""[ ]{2,}"""), " ").trim()
    // 兜底：确保 "2>&1" 前有空格喵
    cmd = cmd.replace("2>&1", " 2>&1").replace("  2>&1", " 2>&1")
    appendLog("▶ $cmd")
    Thread {
      val (code, out) = if (def.runInChroot) {
        NhRunner.runInChroot(cmd)
      } else {
        NhRunner.runOnHost(cmd, def.needsRoot)
      }
      ui.post {
        appendLog(
          if (out.isBlank()) {
            if (code == 0) getString(R.string.nh_done)
            else getString(R.string.nh_failed) + " (exit $code)"
          } else out
        )
        Toast.makeText(
          this,
          if (code == 0) getString(R.string.nh_done) else getString(R.string.nh_failed),
          Toast.LENGTH_SHORT,
        ).show()
      }
    }.start()
  }

  private fun appendLog(text: String) {
    ui.post { logView.append("\n" + text.trimEnd()) }
  }

  // ==================== 工具定义喵 ====================

  private fun defs(): Map<String, ToolDef> = mapOf(
    TOOL_WPS to ToolDef(
      R.string.nh_wps, R.string.nh_wps_desc,
      listOf(Field("iface", "接口", "wlan0"), Field("bssid", "目标 BSSID", "AA:BB:CC:DD:EE:FF")),
      "wash -i {iface} 2>&1 | head -50",
    ),
    TOOL_EVIL_TWIN to ToolDef(
      R.string.nh_evil_twin, R.string.nh_evil_twin_desc,
      listOf(Field("iface", "接口", "wlan0"), Field("ssid", "伪造 SSID", "FreeWiFi")),
      "airbase-ng -e {ssid} -c 6 {iface} 2>&1",
    ),
    TOOL_MAC to ToolDef(
      R.string.nh_macchanger, R.string.nh_macchanger_desc,
      listOf(Field("iface", "接口", "wlan0"), Field("mac", "新 MAC（留空为随机）", "00:11:22:33:44:55")),
      "ifconfig {iface} down && macchanger -m {mac} {iface} && ifconfig {iface} up",
      runInChroot = false, needsRoot = true,
    ),
    TOOL_WIFIPUMPKIN to ToolDef(
      R.string.nh_wifipumpkin, R.string.nh_wifipumpkin_desc,
      listOf(Field("iface", "接口", "wlan0")),
      "wifipumpkin3 --interface {iface} --xmode 2>&1 | head -40",
    ),
    TOOL_BADUSB to ToolDef(
      R.string.nh_badusb, R.string.nh_badusb_desc,
      listOf(Field("script", "Ducky 脚本路径", "/sdcard/ducky/demo.txt")),
      "duckhunter -l {script} 2>&1",
      runInChroot = false, needsRoot = true,
    ),
    TOOL_HID to ToolDef(
      R.string.nh_hid, R.string.nh_hid_desc,
      listOf(Field("text", "要输入的文本", "hello")),
      "hid-keyboard -t '{text}' 2>&1",
      runInChroot = false, needsRoot = true,
    ),
    TOOL_DUCKHUNTER to ToolDef(
      R.string.nh_duckhunter, R.string.nh_duckhunter_desc,
      listOf(Field("script", "脚本路径", "/sdcard/ducky/")),
      "duckhunter --preview {script} 2>&1",
      runInChroot = false, needsRoot = true,
    ),
    TOOL_CARSENAL to ToolDef(
      R.string.nh_carsenal, R.string.nh_carsenal_desc,
      listOf(Field("iface", "CAN 接口", "can0")),
      "candump {iface} 2>&1 | head -40",
      runInChroot = false, needsRoot = true,
    ),
    TOOL_NMAP to ToolDef(
      R.string.nh_nmap, R.string.nh_nmap_desc,
      listOf(
        Field("target", "目标", "192.168.1.1 或 example.com"),
        Field("ports", "端口（可留空）", "1-1000"),
      ),
      // 端口为空时会有专门处理去掉 "-p" 段喵
      "nmap -sV -p {ports} {target} 2>&1",
    ),
    TOOL_SEARCHSPLOIT to ToolDef(
      R.string.nh_searchsploit, R.string.nh_searchsploit_desc,
      listOf(Field("kw", "关键词", "apache 2.4")),
      "searchsploit {kw} 2>&1 | head -60",
    ),
    TOOL_SET to ToolDef(
      R.string.nh_set, R.string.nh_set_desc,
      listOf(Field("target", "目标", "192.168.1.10")),
      "setoolkit --target {target} 2>&1 | head -40",
    ),
    TOOL_PINEAPPLE to ToolDef(
      R.string.nh_pineapple, R.string.nh_pineapple_desc,
      listOf(Field("ip", "Pineapple IP", "172.16.42.1")),
      "ssh root@{ip} 2>&1",
    ),
    TOOL_MPC to ToolDef(
      R.string.nh_mpc, R.string.nh_mpc_desc,
      listOf(Field("iface", "监听接口", "wlan0")),
      "tcpdump -i {iface} -c 20 2>&1",
      runInChroot = false, needsRoot = true,
    ),
    TOOL_BT to ToolDef(
      R.string.nh_bt, R.string.nh_bt_desc,
      emptyList(),
      "hciconfig -a; bluetoothctl list 2>&1",
      runInChroot = false, needsRoot = true,
    ),
    TOOL_NFC to ToolDef(
      R.string.nh_nfc, R.string.nh_nfc_desc,
      emptyList(),
      "nfc-list 2>&1",
      runInChroot = false, needsRoot = true,
    ),
    TOOL_GPS to ToolDef(
      R.string.nh_gps, R.string.nh_gps_desc,
      emptyList(),
      "cat /data/data/com.offsec.nhterm/files/gpslog.txt 2>&1 | tail -20",
      runInChroot = false,
    ),
    TOOL_VNC to ToolDef(
      R.string.nh_vnc, R.string.nh_vnc_desc,
      listOf(Field("display", "Display 号", ":1", numeric = false)),
      "vncserver {display} 2>&1",
    ),
    TOOL_KERNEL to ToolDef(
      R.string.nh_kernel, R.string.nh_kernel_desc,
      emptyList(),
      "uname -a; cat /proc/version 2>&1",
      runInChroot = false,
    ),
    TOOL_MODULES to ToolDef(
      R.string.nh_modules, R.string.nh_modules_desc,
      emptyList(),
      "lsmod | head -30 2>&1",
      runInChroot = false, needsRoot = true,
    ),
  )

  // ==================== 视觉喵 ====================

  private fun card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = glassBlock()
    clipToOutline = true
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

  /** 主按钮：青灰玻璃高亮喵 */
  private fun accentBlock(): android.graphics.drawable.Drawable {
    val body = GradientDrawable().apply {
      cornerRadius = dp(18).toFloat()
      colors = intArrayOf(Color.parseColor("#669FC4D8"), Color.parseColor("#4D7FA8BC"))
      orientation = GradientDrawable.Orientation.TOP_BOTTOM
    }
    val stroke = GradientDrawable().apply {
      cornerRadius = dp(18).toFloat()
      setColor(Color.TRANSPARENT)
      setStroke(dp(1), Color.parseColor("#80FFFFFF"))
    }
    return android.graphics.drawable.LayerDrawable(arrayOf(body, stroke))
  }

  private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
