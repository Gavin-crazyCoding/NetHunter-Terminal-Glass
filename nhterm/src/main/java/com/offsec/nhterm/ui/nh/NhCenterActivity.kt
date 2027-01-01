package com.offsec.nhterm.ui.nh

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.R
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.JellyTouch
import com.offsec.nhterm.tools.ThemeManager

/**
 * NetHunter 图形化功能中心喵。
 *
 * 把 NHLauncher 里分散在各处的图形化界面收拢成一个入口，
 * 全部套用流体玻璃风格（与终端主体一致）喵。
 *
 * 设计原则：
 *   - 一屏内按类别分组，每组是一整块玻璃（首项上圆角、末项下圆角）；
 *   - 每项右侧有箭头，点按有 Q 弹反馈；
 *   - 顶部玻璃标题栏 + 返回键，和设置页保持同一种观感喵。
 */
class NhCenterActivity : AppCompatActivity() {

  private lateinit var content: LinearLayout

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

    // ---- 顶部玻璃标题栏喵 ----
    val header = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(12), dp(14), dp(16), dp(14))
    }
    val back = TextView(this).apply {
      text = "←"
      textSize = 22f
      setTextColor(Color.WHITE)
      setPadding(dp(8), dp(4), dp(12), dp(4))
      isClickable = true
      setOnClickListener { finish() }
    }
    JellyTouch.attach(back, 0.9f)
    val title = TextView(this).apply {
      text = getString(R.string.nh_center_title)
      textSize = 20f
      setTextColor(Color.WHITE)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
    }
    header.addView(back)
    header.addView(title)

    // ---- 可滚动内容喵 ----
    val scroll = ScrollView(this).apply {
      isFillViewport = true
      clipToPadding = false
    }
    content = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(14), dp(8), dp(14), dp(40))
    }
    scroll.addView(content)

    val column = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      addView(header, LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
      addView(scroll, LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }
    root.addView(column, FrameLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    setContentView(root)

    buildSections()
  }

  /** 构建所有分组喵 */
  private fun buildSections() {
    content.removeAllViews()

    // 1) Chroot 容器管理喵
    section(getString(R.string.nh_group_chroot), listOf(
      Item(getString(R.string.nh_chroot_mount), getString(R.string.nh_chroot_mount_desc), "⚙") {
        startActivity(Intent(this, NhChrootActivity::class.java))
      },
      Item(getString(R.string.nh_chroot_backup), getString(R.string.nh_chroot_backup_desc), "💾") {
        startActivity(Intent(this, NhChrootActivity::class.java).apply {
          putExtra(NhChrootActivity.EXTRA_TAB, NhChrootActivity.TAB_BACKUP)
        })
      },
      Item("Kali 新手初始化", "换源 / 装 Node+npm / 淘宝源 / Agent / Claude Code 环境", "✨") {
        startActivity(Intent(this, com.offsec.nhterm.tools.KaliSetupActivity::class.java))
      },
    ))

    // 2) 服务与命令喵
    section(getString(R.string.nh_group_services), listOf(
      Item(getString(R.string.nh_kali_services), getString(R.string.nh_kali_services_desc), "▶") {
        startActivity(Intent(this, NhServicesActivity::class.java))
      },
      Item(getString(R.string.nh_custom_commands), getString(R.string.nh_custom_commands_desc), "⌘") {
        startActivity(Intent(this, NhCommandsActivity::class.java))
      },
    ))

    // 3) 无线攻击喵
    section(getString(R.string.nh_group_wireless), listOf(
      Item(getString(R.string.nh_wps), getString(R.string.nh_wps_desc), "📶") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_WPS)
        })
      },
      Item(getString(R.string.nh_evil_twin), getString(R.string.nh_evil_twin_desc), "🎭") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_EVIL_TWIN)
        })
      },
      Item(getString(R.string.nh_macchanger), getString(R.string.nh_macchanger_desc), "🔀") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_MAC)
        })
      },
      Item(getString(R.string.nh_wifipumpkin), getString(R.string.nh_wifipumpkin_desc), "🎃") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_WIFIPUMPKIN)
        })
      },
    ))

    // 4) USB / HID 攻击喵
    section(getString(R.string.nh_group_usb), listOf(
      Item(getString(R.string.nh_badusb), getString(R.string.nh_badusb_desc), "⌨") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_BADUSB)
        })
      },
      Item(getString(R.string.nh_hid), getString(R.string.nh_hid_desc), "🖱") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_HID)
        })
      },
      Item(getString(R.string.nh_duckhunter), getString(R.string.nh_duckhunter_desc), "🦆") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_DUCKHUNTER)
        })
      },
      Item(getString(R.string.nh_carsenal), getString(R.string.nh_carsenal_desc), "🚗") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_CARSENAL)
        })
      },
    ))

    // 5) 扫描与利用喵
    section(getString(R.string.nh_group_scan), listOf(
      Item(getString(R.string.nh_nmap), getString(R.string.nh_nmap_desc), "🔍") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_NMAP)
        })
      },
      Item(getString(R.string.nh_searchsploit), getString(R.string.nh_searchsploit_desc), "🐞") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_SEARCHSPLOIT)
        })
      },
      Item(getString(R.string.nh_set), getString(R.string.nh_set_desc), "🎯") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_SET)
        })
      },
      Item(getString(R.string.nh_pineapple), getString(R.string.nh_pineapple_desc), "🍍") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_PINEAPPLE)
        })
      },
      Item(getString(R.string.nh_mpc), getString(R.string.nh_mpc_desc), "📡") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_MPC)
        })
      },
    ))

    // 6) 设备与系统喵
    section(getString(R.string.nh_group_system), listOf(
      Item(getString(R.string.nh_bt), getString(R.string.nh_bt_desc), "🔵") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_BT)
        })
      },
      Item(getString(R.string.nh_nfc), getString(R.string.nh_nfc_desc), "📳") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_NFC)
        })
      },
      Item(getString(R.string.nh_gps), getString(R.string.nh_gps_desc), "🛰") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_GPS)
        })
      },
      Item(getString(R.string.nh_vnc), getString(R.string.nh_vnc_desc), "🖥") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_VNC)
        })
      },
      Item(getString(R.string.nh_kernel), getString(R.string.nh_kernel_desc), "🧩") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_KERNEL)
        })
      },
      Item(getString(R.string.nh_modules), getString(R.string.nh_modules_desc), "📦") {
        startActivity(Intent(this, NhToolActivity::class.java).apply {
          putExtra(NhToolActivity.EXTRA_TOOL, NhToolActivity.TOOL_MODULES)
        })
      },
    ))
  }

  /** 一个分组 = 一张玻璃块，内部行贴起来喵 */
  private fun section(title: String, items: List<Item>) {
    // 分组标题喵
    val tv = TextView(this).apply {
      text = title
      textSize = 12.5f
      setTextColor(Color.parseColor("#EDEFF2"))
      setPadding(dp(6), dp(16), dp(6), dp(8))
      letterSpacing = 0.06f
    }
    content.addView(tv)

    val card = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      background = blockBackground()
      clipToOutline = true
    }
    items.forEachIndexed { i, item ->
      card.addView(rowView(item, first = i == 0, last = i == items.size - 1))
      if (i != items.size - 1) {
        card.addView(View(this).apply {
          setBackgroundColor(Color.parseColor("#14FFFFFF"))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
      }
    }
    content.addView(card, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
  }

  /** 一行：图标 + 标题/副标题 + 箭头喵 */
  private fun rowView(item: Item, first: Boolean, last: Boolean): View {
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(16), dp(14), dp(14), dp(14))
      isClickable = true
      setOnClickListener { item.action() }
    }
    JellyTouch.attach(row, 0.985f)

    val icon = TextView(this).apply {
      text = item.icon
      textSize = 17f
      gravity = Gravity.CENTER
      setPadding(dp(9), dp(7), dp(9), dp(7))
      background = GradientDrawable().apply {
        cornerRadius = dp(11).toFloat()
        setColor(Color.parseColor("#2AFFFFFF"))
      }
    }
    row.addView(icon)

    val texts = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(14), 0, dp(8), 0)
    }
    texts.addView(TextView(this).apply {
      text = item.title
      textSize = 15.5f
      setTextColor(Color.WHITE)
    })
    texts.addView(TextView(this).apply {
      text = item.subtitle
      textSize = 12.5f
      setTextColor(Color.parseColor("#B3FFFFFF"))
      setPadding(0, dp(2), 0, 0)
    })
    row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

    row.addView(TextView(this).apply {
      text = "›"
      textSize = 20f
      setTextColor(Color.parseColor("#8CFFFFFF"))
    })
    return row
  }

  /** 整块玻璃底喵 */
  private fun blockBackground(): android.graphics.drawable.Drawable {
    val body = GradientDrawable().apply {
      cornerRadius = dp(20).toFloat()
      colors = intArrayOf(Color.parseColor("#B3121418"), Color.parseColor("#8C0E1013"))
      orientation = GradientDrawable.Orientation.TOP_BOTTOM
    }
    val stroke = GradientDrawable().apply {
      cornerRadius = dp(20).toFloat()
      setColor(Color.TRANSPARENT)
      setStroke(dp(1), Color.parseColor("#45FFFFFF"))
    }
    return android.graphics.drawable.LayerDrawable(arrayOf(body, stroke))
  }

  private fun dp(v: Int): Int =
    (v * resources.displayMetrics.density).toInt()

  private data class Item(
    val title: String,
    val subtitle: String,
    val icon: String,
    val action: () -> Unit,
  )
}
