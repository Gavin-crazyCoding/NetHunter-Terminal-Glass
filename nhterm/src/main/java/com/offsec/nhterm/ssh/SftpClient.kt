package com.offsec.nhterm.ssh

import android.content.Context
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import java.io.InputStream
import java.io.OutputStream
import java.util.Vector

/**
 * 一个 SFTP 连接喵。
 *
 * 同一个 SSH 连接上可以开多个 ChannelSftp，这里封装成「一个连接对象」，
 * 供双栏文件管理器左右两边共用喵。
 */
class SftpClient(private val target: SshTarget) {

  private var jsch: JSch? = null
  private var session: Session? = null
  private var channel: ChannelSftp? = null

  /** 是否已连接喵 */
  val isConnected: Boolean
    get() = channel?.isConnected == true && session?.isConnected == true

  /** 连接喵 */
  fun connect() {
    if (isConnected) return
    val j = JSch()
    jsch = j
    if (target.privateKey.isNotBlank()) {
      // JSch 的 addIdentity 需要「私钥文件路径」或 KeyPair 喵；
      // 直接把 PEM 内容写到临时文件再用喵。
      val keyFile = java.io.File(
        java.io.File(System.getProperty("java.io.tmpdir") ?: "/data/local/tmp"),
        "nhterm_ssh_key_${System.currentTimeMillis()}"
      )
      keyFile.writeText(target.privateKey)
      keyFile.setReadable(true, true)
      runCatching { keyFile.deleteOnExit() }
      if (target.passphrase.isNotBlank()) {
        j.addIdentity(target.user, keyFile.absolutePath, target.passphrase.toByteArray())
      } else {
        j.addIdentity(target.user, keyFile.absolutePath)
      }
    }
    val s = j.getSession(target.user, target.host, target.port)
    session = s
    if (target.password.isNotBlank()) s.setPassword(target.password)
    s.setConfig("StrictHostKeyChecking", "no")
    s.setConfig("PreferredAuthentications", "publickey,password,keyboard-interactive")
    s.connect(15000)
    val ch = s.openChannel("sftp") as ChannelSftp
    ch.connect(15000)
    channel = ch
  }

  /** 断开喵 */
  fun disconnect() {
    runCatching { channel?.disconnect() }
    runCatching { session?.disconnect() }
    channel = null
    session = null
  }

  /** 目录项喵 */
  data class Entry(
    val name: String,
    val isDir: Boolean,
    val isLink: Boolean,
    val size: Long,
    val mtime: Long,
    val mode: Int,
    val owner: String,
    val group: String,
  )

  /** 列目录喵 */
  fun ls(path: String): List<Entry> {
    val ch = channel ?: throw IllegalStateException("未连接")
    val out = ArrayList<Entry>()
    val vec: Vector<*> = ch.ls(path)
    for (o in vec) {
      val e = o as ChannelSftp.LsEntry
      val name = e.filename
      if (name == "." || name == "..") continue
      val attrs = e.attrs
      out.add(
        Entry(
          name = name,
          isDir = attrs.isDir,
          isLink = attrs.isLink,
          size = attrs.size,
          mtime = attrs.mTime.toLong() * 1000L,
          mode = attrs.permissions,
          owner = "",
          group = "",
        )
      )
    }
    return out.sortedWith(
      compareByDescending<Entry> { it.isDir }.thenBy { it.name.lowercase() }
    )
  }

  /** 当前工作目录喵 */
  fun pwd(): String = channel?.pwd() ?: "/"

  /** 改目录喵 */
  fun cd(path: String) { channel?.cd(path) }

  /** 下载文件到本地流喵 */
  fun get(path: String, out: OutputStream) {
    channel?.get(path, out)
  }

  /** 上传本地流到远程喵 */
  fun put(input: InputStream, path: String) {
    channel?.put(input, path)
  }

  /** 建目录喵 */
  fun mkdir(path: String) { channel?.mkdir(path) }

  /** 删除文件喵 */
  fun rm(path: String) { channel?.rm(path) }

  /** 删除目录喵 */
  fun rmdir(path: String) { channel?.rmdir(path) }

  /** 重命名/移动喵 */
  fun rename(from: String, to: String) { channel?.rename(from, to) }

  /** 文件大小喵 */
  fun size(path: String): Long = channel?.lstat(path)?.size ?: 0L

  /** 目录是否存在喵 */
  fun exists(path: String): Boolean =
    runCatching { channel?.lstat(path) != null }.getOrDefault(false)

  /** 远端主目录喵 */
  fun home(): String = runCatching { channel?.home ?: "/" }.getOrDefault("/")

  companion object {
    /** 从路径取父目录喵 */
    fun parent(path: String): String {
      val p = path.trimEnd('/')
      val i = p.lastIndexOf('/')
      return if (i <= 0) "/" else p.substring(0, i)
    }

    /** 拼路径喵 */
    fun join(dir: String, name: String): String =
      if (dir == "/") "/$name" else "${dir.trimEnd('/')}/$name"
  }
}
