package com.offsec.nhterm.ssh

import android.app.AlertDialog
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.dolphy.GlassUi

/**
 * SSH 密钥管理页喵。
 *
 * 对齐 ZeroTermux-Next 的密钥管理逻辑：生成 / 导入 / 查看公钥与指纹 / 删除喵。
 */
class SshKeysActivity : AppCompatActivity() {

  private lateinit var listContainer: LinearLayout

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val page = GlassUi.page(this, "SSH 密钥")

    page.content.addView(GlassUi.note(this,
      "统一管理 SSH 密钥：生成新密钥、查看公钥与指纹、删除不用的密钥喵。"))

    page.content.addView(GlassUi.button(this, "生成新密钥") { generateDialog() })
    page.content.addView(GlassUi.buttonGhost(this, "导入私钥") { importDialog() })

    listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    page.content.addView(GlassUi.spaced(this, listContainer))
    refresh()
  }

  private fun refresh() {
    listContainer.removeAllViews()
    val keys = SshKeyManager.list(this)
    if (keys.isEmpty()) {
      listContainer.addView(GlassUi.note(this, "还没有密钥，点上面的按钮生成或导入吧喵。"))
      return
    }
    for (k in keys) {
      val card = GlassUi.card(this)
      card.addView(TextView(this).apply {
        text = k.name
        textSize = 15f
        setTextColor(android.graphics.Color.WHITE)
        setPadding(GlassUi.dp(this@SshKeysActivity, 16), 12,
          GlassUi.dp(this@SshKeysActivity, 16), 4)
      })
      card.addView(TextView(this).apply {
        text = "${k.type} ${k.bits} · ${k.fingerprint}"
        textSize = 11f
        setTextColor(android.graphics.Color.parseColor("#B9C0C9"))
        setPadding(GlassUi.dp(this@SshKeysActivity, 16), 0,
          GlassUi.dp(this@SshKeysActivity, 16), 4)
      })
      card.addView(TextView(this).apply {
        text = if (k.hasPassphrase) "有口令保护" else "无口令"
        textSize = 11f
        setTextColor(android.graphics.Color.parseColor("#B9C0C9"))
        setPadding(GlassUi.dp(this@SshKeysActivity, 16), 0,
          GlassUi.dp(this@SshKeysActivity, 16), 4)
      })
      card.addView(GlassUi.buttonGhost(this, "查看公钥") { showPublicKey(k) })
      card.addView(GlassUi.buttonGhost(this, "删除") {
        AlertDialog.Builder(this)
          .setTitle("删除密钥 ${k.name}？")
          .setMessage("删除后用到它的主机需要重新选择认证方式喵。")
          .setPositiveButton("删除") { _, _ ->
            SshKeyManager.delete(this, k.id); refresh()
          }
          .setNegativeButton("取消", null)
          .show()
      })
      listContainer.addView(GlassUi.spaced(this, card))
    }
  }

  private fun generateDialog() {
    val nameEt = EditText(this).apply { hint = "密钥名称"; setText("nhterm-key") }
    val passEt = EditText(this).apply { hint = "口令（可选）"; setInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD) }
    val typeEt = EditText(this).apply {
      hint = "类型：ecdsa / rsa（ed25519 需 BouncyCastle，可能不可用）"
      setText("ecdsa")
    }
    val box = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(GlassUi.dp(this@SshKeysActivity, 16), 8, GlassUi.dp(this@SshKeysActivity, 16), 8)
      addView(nameEt); addView(passEt); addView(typeEt)
    }
    AlertDialog.Builder(this)
      .setTitle("生成新密钥")
      .setView(box)
      .setPositiveButton("生成") { _, _ ->
        val name = nameEt.text.toString().ifBlank { "nhterm-key" }
        val type = typeEt.text.toString().trim().lowercase().ifBlank { "ed25519" }
        val pass = passEt.text.toString()
        val info = SshKeyManager.generate(this, name, type, pass)
        if (info != null) {
          Toast.makeText(this, "已生成 ${info.name}（${info.type}）", Toast.LENGTH_SHORT).show()
          refresh()
        } else {
          val why = SshKeyManager.lastError
          Toast.makeText(this, "生成失败：$why", Toast.LENGTH_LONG).show()
        }
      }
      .setNegativeButton("取消", null)
      .show()
  }

  private fun importDialog() {
    val nameEt = EditText(this).apply { hint = "密钥名称"; setText("imported-key") }
    val pemEt = EditText(this).apply { hint = "粘贴 PEM / OpenSSH 私钥" }
    val passEt = EditText(this).apply { hint = "口令（可选）" }
    val box = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(GlassUi.dp(this@SshKeysActivity, 16), 8, GlassUi.dp(this@SshKeysActivity, 16), 8)
      addView(nameEt); addView(pemEt); addView(passEt)
    }
    AlertDialog.Builder(this)
      .setTitle("导入私钥")
      .setView(box)
      .setPositiveButton("导入") { _, _ ->
        val info = SshKeyManager.importPem(this, nameEt.text.toString().ifBlank { "imported-key" },
          pemEt.text.toString(), passEt.text.toString())
        if (info != null) {
          Toast.makeText(this, "已导入 ${info.name}", Toast.LENGTH_SHORT).show()
          refresh()
        } else {
          Toast.makeText(this, "导入失败（检查私钥格式/口令）", Toast.LENGTH_SHORT).show()
        }
      }
      .setNegativeButton("取消", null)
      .show()
  }

  private fun showPublicKey(k: SshKeyManager.SshKeyInfo) {
    AlertDialog.Builder(this)
      .setTitle("${k.name} 的公钥")
      .setMessage("指纹：${k.fingerprint}\n\n${k.publicKey}\n\n把公钥加到主机 ~/.ssh/authorized_keys 喵。")
      .setPositiveButton("复制公钥") { _, _ ->
        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("ssh key", k.publicKey))
        Toast.makeText(this, "公钥已复制", Toast.LENGTH_SHORT).show()
      }
      .setNegativeButton("关闭", null)
      .show()
  }
}
