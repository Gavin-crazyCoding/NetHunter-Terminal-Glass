package com.offsec.nhterm.tools

import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import com.offsec.nhterm.R

/**
 * 图形化功能表单对话框喵。
 *
 * 参考 NHLauncher 的 WPS / 蓝牙 / NetScanner：动态生成字段，
 * 用户填参后按模板拼命令，回调 [onRun] 交给 ToolExecutor 执行喵。
 */
class GraphicToolDialog(
  private val context: Context,
  private val tool: GraphicTools.GraphicTool,
  private val onRun: (String) -> Unit,
) {
  private val english = ToolI18n.isEnglish()
  private val values = HashMap<String, String>()

  fun show() {
    val view = LayoutInflater.from(context).inflate(R.layout.dialog_graphic_tool, null)

    view.findViewById<TextView>(R.id.graphic_dialog_title).text =
      GraphicTools.nameOf(tool, english)
    view.findViewById<TextView>(R.id.graphic_dialog_desc).text =
      GraphicTools.descOf(tool, english)

    val container = view.findViewById<android.widget.LinearLayout>(R.id.graphic_fields_container)
    val preview = view.findViewById<TextView>(R.id.graphic_preview)

    // 初始化默认值喵
    tool.fields.forEach { values[it.key] = it.default }

    tool.fields.forEach { field ->
      val fieldView = LayoutInflater.from(context).inflate(R.layout.item_graphic_field, container, false)
      fieldView.findViewById<TextView>(R.id.graphic_field_label).text =
        GraphicTools.labelOf(field, english)

      val input = fieldView.findViewById<EditText>(R.id.graphic_field_input)
      val spinner = fieldView.findViewById<Spinner>(R.id.graphic_field_spinner)

      when (field) {
        is GraphicTools.Field.Text -> {
          input.visibility = View.VISIBLE
          spinner.visibility = View.GONE
          input.setText(field.default)
          input.hint = field.hint
          input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
              values[field.key] = s?.toString().orEmpty()
              preview.text = buildCommand()
            }
          })
        }
        is GraphicTools.Field.Select -> {
          input.visibility = View.GONE
          spinner.visibility = View.VISIBLE
          val adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, field.options)
          adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
          spinner.adapter = adapter
          val idx = field.options.indexOf(field.default).coerceAtLeast(0)
          spinner.setSelection(idx)
          values[field.key] = field.options.getOrNull(idx) ?: field.default
          spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, pos: Int, id: Long) {
              values[field.key] = field.options.getOrNull(pos) ?: ""
              preview.text = buildCommand()
            }
          }
        }
      }
      container.addView(fieldView)
    }

    preview.text = buildCommand()

    val dialog = AlertDialog.Builder(context, R.style.DialogStyle)
      .setView(view)
      .create()

    view.findViewById<View>(R.id.graphic_cancel).setOnClickListener { dialog.dismiss() }
    view.findViewById<View>(R.id.graphic_run).setOnClickListener {
      val cmd = buildCommand()
      if (cmd.isNotBlank()) {
        onRun(cmd)
        dialog.dismiss()
      }
    }
    dialog.show()
  }

  private fun buildCommand(): String = tool.commandTemplate(values)
}
