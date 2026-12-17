package com.offsec.nhterm.ssh

import com.offsec.nhterm.backend.TerminalSession

/**
 * SSH 连接的参数喵。
 */
data class SshTarget(
  val host: String,
  val port: Int = 22,
  val user: String,
  val password: String = "",
  /** 私钥内容（PEM），为空则用密码喵 */
  val privateKey: String = "",
  val passphrase: String = "",
  /** 会话显示名喵 */
  val name: String = "",
) {
  val title: String
    get() = name.ifBlank { "$user@$host" }
}
