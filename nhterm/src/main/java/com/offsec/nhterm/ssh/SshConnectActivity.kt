package com.offsec.nhterm.ssh

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.dolphy.GlassUi

/**
 * SSH 连接配置页喵。
 *
 * 填主机/端口/用户名/密码（或私钥），点「连接」：
 *   - 打开 SSH 终端标签页（走 NeoTermActivity 的 SSH 会话）
 *   - 也可以直接进双栏 SFTP 文件管理器喵
 */
class SshConnectActivity : AppCompatActivity() {

  private lateinit var hostEt: EditText
  private lateinit var portEt: EditText
  private lateinit var userEt: EditText
  private lateinit var passEt: EditText
  private lateinit var keyEt: EditText

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val page = GlassUi.page(this, "SSH 连接")

    page.content.addView(GlassUi.note(this,
      "填好连接信息后，可以直接开 SSH 终端，也可以打开双栏 SFTP 文件管理器喵。"))

    val card = GlassUi.card(this)

    val (hostWrap, host) = GlassUi.input(this, "主机", "example.com", "", false)
    hostEt = host
    card.addView(hostWrap)

    val (portWrap, port) = GlassUi.input(this, "端口", "22", "22", true)
    portEt = port
    card.addView(portWrap)

    val (userWrap, user) = GlassUi.input(this, "用户名", "root", "", false)
    userEt = user
    card.addView(userWrap)

    val (passWrap, pass) = GlassUi.input(this, "密码", "可留空（用私钥）", "", false)
    passEt = pass
    card.addView(passWrap)

    val (keyWrap, key) = GlassUi.input(this, "私钥（可选）", "粘贴 PEM 私钥", "", false)
    keyEt = key
    card.addView(keyWrap)

    page.content.addView(GlassUi.spaced(this, card))

    page.content.addView(GlassUi.button(this, "连接 · 打开 SSH 终端") {
      val target = readTarget()
      if (target != null) startTerminal(target)
    })

    page.content.addView(GlassUi.buttonGhost(this, "连接 · 打开 SFTP 文件管理") {
      val target = readTarget()
      if (target != null) startSftp(target)
    })

    page.content.addView(GlassUi.note(this,
      "提示喵：连接成功后，SSH 终端会作为一个新的标签页出现，可以随时切回来喵。"))
  }

  /** 读表单喵 */
  private fun readTarget(): SshTarget? {
    val host = hostEt.text?.toString()?.trim().orEmpty()
    val port = portEt.text?.toString()?.trim()?.toIntOrNull() ?: 22
    val user = userEt.text?.toString()?.trim().orEmpty()
    if (host.isBlank() || user.isBlank()) {
      hostEt.error = "主机和用户名不能为空"
      return null
    }
    return SshTarget(
      host = host,
      port = port,
      user = user,
      password = passEt.text?.toString().orEmpty(),
      privateKey = keyEt.text?.toString().orEmpty(),
      name = "$user@$host",
    )
  }

  /** 开 SSH 终端喵 */
  private fun startTerminal(target: SshTarget) {
    val intent = Intent(this, com.offsec.nhterm.ui.term.NeoTermActivity::class.java).apply {
      action = ACTION_SSH_TERMINAL
      putExtra("ssh_host", target.host)
      putExtra("ssh_port", target.port)
      putExtra("ssh_user", target.user)
      putExtra("ssh_pass", target.password)
      putExtra("ssh_key", target.privateKey)
      putExtra("ssh_name", target.name)
      addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    startActivity(intent)
    finish()
  }

  /** 开 SFTP 文件管理器喵 */
  private fun startSftp(target: SshTarget) {
    val intent = Intent(this, SftpBrowserActivity::class.java).apply {
      putExtra("host", target.host)
      putExtra("port", target.port)
      putExtra("user", target.user)
      putExtra("pass", target.password)
      putExtra("name", target.name)
    }
    startActivity(intent)
  }

  companion object {
    const val ACTION_SSH_TERMINAL = "com.offsec.nhterm.action.SSH_TERMINAL"
  }
}
