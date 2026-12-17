package com.offsec.nhterm.ssh

import android.util.Log
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.offsec.nhterm.backend.TerminalEmulator
import com.offsec.nhterm.backend.TerminalSession
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.Field

/**
 * 基于 JSch 的 SSH 终端会话喵。
 *
 * 为什么要单独写一个喵：
 *   [TerminalSession] 的 IO 是绑在 JNI 创建的 pty 上的（mTerminalFileDescriptor），
 *   SSH 没有本地进程，得换成 JSch 的 ChannelShell 流喵。
 *   但它内部的 emulator / 队列 / 回调都是私有的，所以这里用反射把 emulator
 *   换成自己的实例，并直接读写 emulator 完成显示喵。
 *
 * 数据流喵：
 *   ChannelShell 的 InputStream  -> 读线程 -> emulator.append -> 刷新界面
 *   用户输入 -> write() -> ChannelShell 的 OutputStream
 */
class SshTermSession(
  private val target: SshTarget,
  changeCallback: SessionChangedCallback,
  private val context: android.content.Context? = null,
) : TerminalSession("", "", null, null, changeCallback) {

  private var jsch: JSch? = null
  private var session: Session? = null
  private var channel: ChannelShell? = null
  private var input: InputStream? = null
  private var output: OutputStream? = null

  private var emulator: TerminalEmulator? = null
  private var started = false
  private var stopped = false

  @Volatile
  private var cols = 80
  @Volatile
  private var rows = 24

  /** 读线程里拿 emulator 用喵 */
  private fun emu(): TerminalEmulator? = emulator

  private fun field(name: String): Field? = runCatching {
    TerminalSession::class.java.getDeclaredField(name).apply { isAccessible = true }
  }.getOrNull()

  override fun initializeEmulator(columns: Int, rows: Int) {
    if (started) return
    started = true
    this.cols = columns
    this.rows = rows

    // 把父类的 emulator 换成我们自己的喵（父类 initializeEmulator 会去开 pty，
    // 所以这里**不调 super**，只建 emulator 并塞进父类字段喵）
    val em = TerminalEmulator(this, columns, rows, /* transcript = */ 2000)
    emulator = em
    runCatching { field("mEmulator")?.set(this, em) }

    Thread({ connectAndPump() }, "SshSession[${target.host}]").start()
  }

  override fun updateSize(columns: Int, rows: Int) {
    this.cols = columns
    this.rows = rows
    // 还没连上时 initializeEmulator 由父类逻辑在第一次 attach 时调用喵
    if (emulator == null) {
      initializeEmulator(columns, rows)
      return
    }
    runCatching { emulator?.resize(columns, rows) }
    runCatching {
      channel?.setPtySize(columns, rows, 0, 0)
    }
  }

  /** 真正连 SSH 并搬运数据喵 */
  private fun connectAndPump() {
    try {
      val j = JSch()
      jsch = j

      // 私钥喵（可选）—— 优先用 keyPath（可指向 chroot 里的 ~/.ssh/id_ed25519，
      // 用 root 读出来），其次用内联的 privateKey 喵。
      var keyFilePath: String? = null
      if (target.keyPath.isNotBlank() && context != null) {
        keyFilePath = SshKeyResolver.resolve(context, target.keyPath)
        if (keyFilePath == null) {
          appendText("\r\n[警告] 无法读取私钥 ${target.keyPath}，尝试密码登录\r\n")
        }
      }
      if (keyFilePath == null && target.privateKey.isNotBlank()) {
        val keyFile = java.io.File(
          java.io.File(System.getProperty("java.io.tmpdir") ?: "/data/local/tmp"),
          "nhterm_ssh_key_${System.currentTimeMillis()}"
        )
        keyFile.writeText(target.privateKey)
        runCatching { keyFile.deleteOnExit() }
        keyFilePath = keyFile.absolutePath
      }
      if (keyFilePath != null) {
        if (target.passphrase.isNotBlank()) {
          j.addIdentity(target.user, keyFilePath, target.passphrase.toByteArray())
        } else {
          j.addIdentity(target.user, keyFilePath)
        }
      }

      val s = j.getSession(target.user, target.host, target.port)
      session = s
      if (target.password.isNotBlank()) s.setPassword(target.password)
      s.setConfig("StrictHostKeyChecking", "no")
      s.setConfig("PreferredAuthentications", "publickey,password,keyboard-interactive")
      s.connect(15000)

      val ch = s.openChannel("shell") as ChannelShell
      channel = ch
      ch.setPtyType("xterm-256color")
      ch.setPtySize(cols, rows, 0, 0)
      ch.setEnv("TERM", "xterm-256color")
      ch.setEnv("LANG", "en_US.UTF-8")

      input = ch.inputStream
      output = ch.outputStream
      ch.connect(15000)

      // 连上了，写一行提示喵
      appendText("\r\n[SSH connected] ${target.user}@${target.host}:${target.port}\r\n")

      // 读线程 -> emulator 喵
      val buf = ByteArray(4096)
      while (!stopped) {
        val n = input?.read(buf) ?: break
        if (n <= 0) break
        emu()?.append(buf, n)
        // 让界面刷新喵
        runCatching { getSessionChangedCallback()?.onTextChanged(this) }
      }
    } catch (t: Throwable) {
      Log.w("SshTermSession", "ssh failed: ${t.message}")
      appendText("\r\n[SSH 连接失败] ${t.message ?: t.toString()}\r\n")
      // 给出一点常见原因提示喵
      appendText("[提示] 检查主机/端口/用户名/密码，或服务端是否允许密码登录\r\n")
    } finally {
      if (!stopped) {
        // 连接断了 —— 标记结束，让 UI 能感知喵
        runCatching { markFinished() }
      }
    }
  }

  /** 往终端里写文本喵 */
  private fun appendText(text: String) {
    val b = text.toByteArray(Charsets.UTF_8)
    emu()?.append(b, b.size)
    runCatching { getSessionChangedCallback()?.onTextChanged(this) }
  }

  /** 把父类状态改成「已结束」喵（isRunning 返回 false） */
  private fun markFinished() {
    runCatching { field("mShellPid")?.set(this, -1) }
    runCatching { getSessionChangedCallback()?.onSessionFinished(this) }
  }

  override fun write(data: ByteArray, offset: Int, count: Int) {
    val out = output ?: return
    try {
      out.write(data, offset, count)
      out.flush()
    } catch (t: Throwable) {
      Log.w("SshTermSession", "write failed: ${t.message}")
    }
  }

  override fun finishIfRunning() {
    stopped = true
    runCatching { channel?.disconnect() }
    runCatching { session?.disconnect() }
    runCatching { input?.close() }
    runCatching { output?.close() }
    runCatching { markFinished() }
  }

  override fun isRunning(): Boolean = !stopped && channel != null && channel?.isConnected == true
}
