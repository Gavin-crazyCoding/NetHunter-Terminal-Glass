package com.offsec.nhterm.tools

import android.app.AlertDialog
import android.content.Context
import android.view.LayoutInflater
import android.widget.SeekBar
import android.widget.TextView
import com.offsec.nhterm.R

/**
 * 侧边栏外观调节对话框喵。
 *
 * 四组滑杆：透明度 / 图标大小 / 条目高度 / 文字大小。
 * 拖动时【立即写入偏好 + 回调 onChanged】，宿主据此重建列表，
 * 所以是所见即所得，不用点保存喵。
 */
class PanelAppearanceDialog(
  private val context: Context,
  private val onChanged: () -> Unit,
) {
  private val english = ToolI18n.isEnglish()

  fun show() {
    PanelAppearance.init(context)
    val view = LayoutInflater.from(context).inflate(R.layout.dialog_panel_appearance, null)

    view.findViewById<TextView>(R.id.ap_title).text =
      if (english) "Sidebar Appearance" else context.getString(R.string.ap_panel_title)
    view.findViewById<TextView>(R.id.ap_desc).text =
      if (english) "Drag to adjust live — changes apply instantly"
      else context.getString(R.string.ap_panel_desc)

    bindSlider(
      view, R.id.ap_alpha_label, R.id.ap_alpha_value, R.id.ap_alpha_seek,
      label = if (english) "Opacity" else context.getString(R.string.ap_alpha),
      value = PanelAppearance.alpha(),
      min = PanelAppearance.ALPHA_MIN, max = PanelAppearance.ALPHA_MAX,
      suffix = "%",
    ) { v ->
      PanelAppearance.setAlpha(v)
      onChanged()
    }

    bindSlider(
      view, R.id.ap_icon_label, R.id.ap_icon_value, R.id.ap_icon_seek,
      label = if (english) "Icon size" else context.getString(R.string.ap_icon),
      value = PanelAppearance.iconDp(),
      min = PanelAppearance.ICON_MIN, max = PanelAppearance.ICON_MAX,
      suffix = "dp",
    ) { v ->
      PanelAppearance.setIconDp(v)
      onChanged()
    }

    bindSlider(
      view, R.id.ap_height_label, R.id.ap_height_value, R.id.ap_height_seek,
      label = if (english) "Row height" else context.getString(R.string.ap_height),
      value = PanelAppearance.itemHeightDp(),
      min = PanelAppearance.HEIGHT_MIN, max = PanelAppearance.HEIGHT_MAX,
      suffix = "dp",
    ) { v ->
      PanelAppearance.setItemHeightDp(v)
      onChanged()
    }

    bindSlider(
      view, R.id.ap_text_label, R.id.ap_text_value, R.id.ap_text_seek,
      label = if (english) "Text size" else context.getString(R.string.ap_text),
      value = PanelAppearance.textSizeSp(),
      min = PanelAppearance.TEXT_MIN, max = PanelAppearance.TEXT_MAX,
      suffix = "sp",
    ) { v ->
      PanelAppearance.setTextSizeSp(v)
      onChanged()
    }

    // 工具箱悬浮按钮显示开关喵
    val fabChk = view.findViewById<android.widget.CheckBox>(R.id.ap_show_fab)
    if (fabChk != null) {
      fabChk.text = if (english) "Show floating toolbox button" else "显示悬浮工具箱按钮"
      fabChk.isChecked = PanelAppearance.showFab()
      fabChk.setOnCheckedChangeListener { _, checked ->
        PanelAppearance.setShowFab(checked)
        onChanged()
      }
    }

    val dialog = AlertDialog.Builder(context, R.style.DialogStyle)
      .setView(view)
      .create()

    view.findViewById<android.view.View>(R.id.ap_reset).setOnClickListener {
      PanelAppearance.reset()
      onChanged()
      dialog.dismiss()
      // 重开一次让滑杆回到默认位置喵
      show()
    }
    view.findViewById<android.view.View>(R.id.ap_close).setOnClickListener {
      dialog.dismiss()
    }

    dialog.show()
  }

  private fun bindSlider(
    root: android.view.View,
    labelId: Int,
    valueId: Int,
    seekId: Int,
    label: String,
    value: Int,
    min: Int,
    max: Int,
    suffix: String,
    onChange: (Int) -> Unit,
  ) {
    root.findViewById<TextView>(labelId).text = label
    val valueView = root.findViewById<TextView>(valueId)
    valueView.text = "$value$suffix"

    val seek = root.findViewById<SeekBar>(seekId)
    seek.max = max - min
    seek.progress = (value - min).coerceIn(0, max - min)

    seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
      override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
        val v = min + progress
        valueView.text = "$v$suffix"
        if (fromUser) onChange(v)
      }
      override fun onStartTrackingTouch(sb: SeekBar?) = Unit
      override fun onStopTrackingTouch(sb: SeekBar?) = Unit
    })
  }
}
