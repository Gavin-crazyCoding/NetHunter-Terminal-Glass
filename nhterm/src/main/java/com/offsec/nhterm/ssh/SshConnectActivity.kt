package com.offsec.nhterm.ssh

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import com.offsec.nhterm.dolphy.GlassUi

/**
 * SSH 连接配置页喵。
 *
 * 填主机/端口/用户名/密码（或私钥），点「连接」：
 *   - 打开 SSH 终端标签页（走 NeoTermActivity 的 SSH 会话）
 *   - 也可以直接进双栏 SFTP 文件管理器喵
 *
 * 私钥可以直接填 Kali chroot 里的路径，比如 /root/.ssh/id_ed25519，
 * 连接时用 root 读出来交给 JSch 喵。
 */
class SshConnectActivity : AppCompatActivity() {

  private lateinit var hostEt: EditText
  private lateinit var portEt: EditText
  private lateinit var userEt: EditText
  private lateinit var passEt: EditText
  private lateinit var keyEt: EditText
  private lateinit var keyPathEt: EditText

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val page = GlassUi.page(this, "SSH 连接")

    page.content.addView(GlassUi.note(this,
      "填好连接信息后，可以直接开 SSH 终端，也可以打开双栏 SFTP 文件管理器喵。"))

    // 历史连接喵（点一下直接填好）
    val history = SshConnectionStore.list(this)
    if (history.isNotEmpty()) {
      val names = history.map { "${it.user}@${it.host}:${it.port}" }.toTypedArray()
      page.content.addView(GlassUi.buttonGhost(this, "最近连接（${history.size}）") {
        androidx.appcompat.app.AlertDialog.Builder(this)
          .setTitle("选择历史连接")
          .setItems(names) { _, which -> fillForm(history[which]) }
          .show()
      })
    }

    // 从已管理的密钥里选一把喵
    val managed = SshKeyManager.list(this)
    if (managed.isNotEmpty()) {
      page.content.addView(GlassUi.buttonGhost(this, "选择已管理的密钥（${managed.size}）") {
        val names = managed.map { "${it.name}（${it.type} ${it.bits}）" }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
          .setTitle("选择 SSH 密钥")
          .setItems(names) { _, which ->
            val k = managed[which]
            // 把私钥路径指向管理好的私钥文件喵
            SshKeyManager.privateKeyPath(this, k.id)?.let { keyPathEt.setText(it) }
          }
          .show()
      })
    }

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

    val (keyWrap, key) = GlassUi.input(this, "私钥内容（可选）", "粘贴 PEM 私钥", "", false)
    keyEt = key
    card.addView(keyWrap)

    val (keyPathWrap, keyPath) = GlassUi.input(
      this, "私钥路径（可选）", "/root/.ssh/id_ed25519",
      "/root/.ssh/id_ed25519", false,
    )
    keyPathEt = keyPath
    card.addView(keyPathWrap)

    page.content.addView(GlassUi.spaced(this, card))

    page.content.addView(GlassUi.button(this, "连接 · 打开 SSH 终端") {
      val target = readTarget()
      if (target != null) {
        SshConnectionStore.save(this, target)
        startTerminal(target)
      }
    })

    page.content.addView(GlassUi.buttonGhost(this, "连接 · 打开 SFTP 文件管理") {
      val target = readTarget()
      if (target != null) {
        SshConnectionStore.save(this, target)
        startSftp(target)
      }
    })

    page.content.addView(GlassUi.buttonGhost(this, "管理 SSH 密钥") {
      startActivity(Intent(this, SshKeysActivity::class.java))
    })

    page.content.addView(GlassUi.note(this,
      "提示喵：私钥路径可以填 Kali 里的 /root/.ssh/id_ed25519，会用 root 读取喵。" +
        "连接成功后，SSH 终端会作为一个新的标签页出现，可以随时切回来喵。"))

    // 自动填入最近一次连接喵
    SshConnectionStore.last(this)?.let { fillForm(it) }
  }

  /** 把一条配置填进表单喵 */
  private fun fillForm(t: SshTarget) {
    hostEt.setText(t.host)
    portEt.setText(t.port.toString())
    userEt.setText(t.user)
    passEt.setText(t.password)
    keyEt.setText(t.privateKey)
    keyPathEt.setText(t.keyPath)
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
      keyPath = keyPathEt.text?.toString()?.trim().orEmpty(),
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
      putExtra("ssh_key_path", target.keyPath)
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
