package com.offsec.nhterm.tools

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * 侧边栏外观调节喵。
 *
 * 四组可调参数，持久化在 SharedPreferences 里，面板打开时实时生效：
 *   - 透明度：越低越透（能看穿到终端）
 *   - 图标大小：工具卡片左侧徽章尺寸
 *   - 条目高度：列表密度
 *   - 文字大小：工具名/描述字号
 */
object PanelAppearance {
  private const val PREF = "nhterm_tools"
  private const val KEY_ALPHA = "panel_alpha"
  private const val KEY_ICON = "panel_icon_dp"
  private const val KEY_ITEM_HEIGHT = "panel_item_height"
  private const val KEY_TEXT_SIZE = "panel_text_size"

  const val ALPHA_MIN = 15
  const val ALPHA_MAX = 100
  const val ALPHA_DEFAULT = 62

  const val ICON_MIN = 18
  const val ICON_MAX = 48
  const val ICON_DEFAULT = 26

  const val HEIGHT_MIN = 56
  const val HEIGHT_MAX = 112
  const val HEIGHT_DEFAULT = 72

  const val TEXT_MIN = 11
  const val TEXT_MAX = 20
  const val TEXT_DEFAULT = 14

  private var prefs: SharedPreferences? = null

  fun init(context: Context) {
    if (prefs == null) {
      prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }
  }

  fun alpha(): Int = prefs?.getInt(KEY_ALPHA, ALPHA_DEFAULT) ?: ALPHA_DEFAULT
  fun setAlpha(v: Int) {
    prefs?.edit { putInt(KEY_ALPHA, v.coerceIn(ALPHA_MIN, ALPHA_MAX)) }
  }

  fun iconDp(): Int = prefs?.getInt(KEY_ICON, ICON_DEFAULT) ?: ICON_DEFAULT
  fun setIconDp(v: Int) {
    prefs?.edit { putInt(KEY_ICON, v.coerceIn(ICON_MIN, ICON_MAX)) }
  }

  fun itemHeightDp(): Int = prefs?.getInt(KEY_ITEM_HEIGHT, HEIGHT_DEFAULT) ?: HEIGHT_DEFAULT
  fun setItemHeightDp(v: Int) {
    prefs?.edit { putInt(KEY_ITEM_HEIGHT, v.coerceIn(HEIGHT_MIN, HEIGHT_MAX)) }
  }

  fun textSizeSp(): Int = prefs?.getInt(KEY_TEXT_SIZE, TEXT_DEFAULT) ?: TEXT_DEFAULT
  fun setTextSizeSp(v: Int) {
    prefs?.edit { putInt(KEY_TEXT_SIZE, v.coerceIn(TEXT_MIN, TEXT_MAX)) }
  }

  /**
   * 玻璃底叠加的 tint 不透明度喵。
   *
   * 语义对齐用户直觉：**alpha 就是面板的实心程度**
   *   alpha 100% → tint 接近满（面板很实，几乎看不清背景）
   *   alpha  15% → tint 很轻（面板很透，能看穿终端）
   *
   * 注意：早期版本写成了 (100-alpha)，导致"越调越透"的反效果喵。
   */
  fun tintAlpha(): Int {
    val a = alpha().coerceIn(ALPHA_MIN, ALPHA_MAX)
    // alpha 15..100 线性映射到 tint 12..216
    return (12 + (a - ALPHA_MIN) * 204 / (ALPHA_MAX - ALPHA_MIN)).coerceIn(0, 216)
  }

  fun reset() {
    prefs?.edit {
      putInt(KEY_ALPHA, ALPHA_DEFAULT)
      putInt(KEY_ICON, ICON_DEFAULT)
      putInt(KEY_ITEM_HEIGHT, HEIGHT_DEFAULT)
      putInt(KEY_TEXT_SIZE, TEXT_DEFAULT)
    }
  }
}
