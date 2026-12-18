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
  // 以下字段由连接线程写、UI 线程读，必须 @Volatile 保证可见性喵
  @Volatile private var session: Session? = null
  @Volatile private var channel: ChannelShell? = null
  @Volatile private var input: InputStream? = null
  @Volatile private var output: OutputStream? = null

  @Volatile private var emulator: TerminalEmulator? = null
  private var started = false
  @Volatile private var stopped = false

  /** 断线自动重连喵：最多 4 次，间隔 1.5s × 尝试次数 */
  private val RECONNECT_ATTEMPTS = 4
  private val RECONNECT_PAUSE_MS = 1500L

  @Volatile
  private var cols = 80
  @Volatile
  private var rows = 24

  /** 读线程里拿 emulator 用喵 */
  private fun emu(): TerminalEmulator? = emulator

  /** 主线程 handler：回调 UI 必须切到主线程喵 */
  private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

  /** 单线程执行器：把 setPtySize 这类网络写操作放到后台喵 */
  private val netExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
    Thread(r, "SshNet[${target.host}]").apply { isDaemon = true }
  }

  /** 输入队列：UI 线程只入队，独立线程写网络（避免 NetworkOnMainThreadException）喵 */
  private val writeQueue = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
  @Volatile private var writerStarted = false
  @Volatile private var closed = false

  private fun postUi(block: () -> Unit) {
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
      runCatching { block() }
    } else {
      mainHandler.post { runCatching { block() } }
    }
  }

  /** 调试日志（写私有目录，logcat 不可用时也能查）喵 */
  private fun debugLog(msg: String) {
    val c = context ?: return
    runCatching {
      java.io.File(c.filesDir, "ssh_debug.log")
        .appendText("${System.currentTimeMillis()} $msg\n")
    }
  }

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
    // setPtySize 会往 socket 写包，必须在后台线程做喵
    // （主线程调用会抛 NetworkOnMainThreadException，还可能把通道弄断）
    val ch = channel
    if (ch != null && ch.isConnected) {
      runCatching {
        netExecutor.execute { runCatching { ch.setPtySize(columns, rows, 0, 0) } }
      }
    }
  }

  /**
   * 建立一次 SSH 连接并打开 shell 通道喵。
   *
   * 成功返回后 [input]/[output]/[channel]/[session] 都已就绪；
   * 失败抛异常，由外层决定是否重连喵。
   */
  private fun connectOnce() {
    val j = jsch ?: JSch().also { jsch = it }
    // 旧连接先断开喵（重连时）
    runCatching { channel?.disconnect() }
    runCatching { session?.disconnect() }
    channel = null; session = null; input = null; output = null

    // 私钥喵（可选）—— 优先用 keyPath（可指向 chroot 里的 ~/.ssh/id_ed25519，
    // 用 root 读出来），其次用内联的 privateKey 喵。
    var keyFilePath: String? = null
    if (target.keyPath.isNotBlank() && context != null) {
      keyFilePath = SshKeyResolver.resolve(context, target.keyPath)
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
    // 多密钥尝试喵（对齐 ZeroTermux-Next）：主密钥被拒后依次尝试
    // 密钥库里其他无口令的密钥，哪把被接受就用哪把喵。
    val kctx = context
    if (kctx != null) {
      runCatching {
        for (k in SshKeyManager.list(kctx)) {
          if (k.hasPassphrase) continue
          val kp = SshKeyManager.privateKeyPath(kctx, k.id) ?: continue
          if (kp == keyFilePath) continue
          runCatching { j.addIdentity(target.user, kp) }
        }
      }
    }

    val s = j.getSession(target.user, target.host, target.port)
    session = s
    if (target.password.isNotBlank()) s.setPassword(target.password)
    // 主机密钥校验喵：首次连接确认指纹，指纹变了默认拒绝喵
    if (context != null) {
      val repo = SshHostKeyRepository(context, target.host, target.port)
      val act = context as? android.app.Activity
      if (act != null) {
        val confirm = ActivityHostKeyConfirm(act)
        repo.confirmFirstSeen = { type, fp -> confirm.onFirstSeen(type, fp) }
        repo.confirmChanged = { type, fp, old -> confirm.onChanged(type, fp, old) }
      }
      j.hostKeyRepository = repo
      s.setConfig("StrictHostKeyChecking", "ask")
    } else {
      s.setConfig("StrictHostKeyChecking", "no")
    }
    s.setConfig("PreferredAuthentications", "publickey,password,keyboard-interactive")
    s.connect(15000)

    val ch = s.openChannel("shell") as ChannelShell
    channel = ch
    ch.setPtyType("xterm-256color")
    ch.setPtySize(cols, rows, 0, 0)
    ch.setEnv("TERM", "xterm-256color")
    ch.setEnv("LANG", "en_US.UTF-8")
    // JSch 推荐：先拿流，再 connect（否则会打 "should be called before connect()"）喵
    input = ch.inputStream
    output = ch.outputStream
    ch.connect(15000)
    debugLog("connect ok channel=${ch.isConnected} out=${output != null}")
    ensureWriter()
  }

  /**
   * 读循环：后台线程只做阻塞 read，拿到字节后切主线程喂 emulator 喵。
   *
   * 为什么必须切主线程喵：
   *   emulator.append 内部会触发 TerminalSession 的 titleChanged/onTextChanged，
   *   后台线程直接调会让 View 的 requestLayout 抛 CalledFromWrongThreadException，
   *   连接线程随即崩掉，画面看着连上但输入全废喵。
   */
  private fun pumpLoop() {
    val buf = ByteArray(4096)
    while (!stopped) {
      val n = input?.read(buf) ?: break
      if (n <= 0) break
      val chunk = buf.copyOf(n)
      postUi {
        emu()?.append(chunk, chunk.size)
        getSessionChangedCallback()?.onTextChanged(this)
      }
    }
    debugLog("pumpLoop exit stopped=$stopped ch=${channel?.isConnected}")
  }

  /** 认证失败 / 主机密钥被拒绝这类错误：重试也不会成功喵 */
  private fun isFatal(t: Throwable): Boolean {
    val msg = (t.message ?: "") + " " + (t.cause?.message ?: "")
    return msg.contains("Auth fail", true) ||
      msg.contains("Auth cancel", true) ||
      msg.contains("HostKey", true) ||
      msg.contains("host key", true) ||
      msg.contains("fingerprint", true) ||
      msg.contains("privatekey", true) ||
      msg.contains("Password", true)
  }

  /**
   * 真正连 SSH 并搬运数据喵（带断线自动重连）。
   *
   * 对齐 ZeroTermux-Next 的重连逻辑：
   *   断线后间隔逐次加长（1.5s × 第几次尝试），最多 4 次；
   *   认证失败或主机密钥被拒不会重试（重试也没用）；
   *   屏幕内容保留，只追加"正在重连"提示喵。
   */
  private fun connectAndPump() {
    var attempt = 0
    ensureWriter()
    while (!stopped) {
      try {
        connectOnce()
        attempt = 0
        appendText("\r\n[SSH connected] ${target.user}@${target.host}:${target.port}\r\n")
        pumpLoop()
        if (stopped) break
        // 通道被关闭了（对端断开）—— 走重连喵
      } catch (t: Throwable) {
        if (stopped) break
        debugLog("ssh exception: ${t.javaClass.simpleName}: ${t.message}\n" +
          t.stackTrace.take(8).joinToString("\n") { "  at $it" })
        Log.w("SshTermSession", "ssh failed: ${t.message}")
        if (isFatal(t)) {
          appendText("\r\n[SSH 连接失败] ${t.message ?: t.toString()}\r\n")
          appendText("[提示] 认证失败或主机密钥被拒绝，未重试喵\r\n")
          markFinished()
          return
        }
        if (attempt >= RECONNECT_ATTEMPTS) {
          appendText("\r\n[SSH 连接失败] ${t.message ?: t.toString()}\r\n")
          markFinished()
          return
        }
      }

      if (stopped) break
      if (attempt >= RECONNECT_ATTEMPTS) {
        appendText("\r\n[SSH 连接已断开，重连次数已用完]\r\n")
        markFinished()
        return
      }
      attempt++
      appendText("\r\n[连接中断，正在重新连接（第 $attempt/$RECONNECT_ATTEMPTS 次）…]\r\n")
      // 间隔逐次加长喵
      val wait = RECONNECT_PAUSE_MS * attempt
      var slept = 0L
      while (slept < wait && !stopped) {
        Thread.sleep(200)
        slept += 200
      }
    }
    markFinished()
  }

  /** 停止重连喵（UI 上的「停止」按钮用） */
  fun stopReconnecting() {
    stopped = true
    runCatching { channel?.disconnect() }
    runCatching { session?.disconnect() }
    markFinished()
  }

  /** 往终端里写文本喵 */
  private fun appendText(text: String) {
    val b = text.toByteArray(Charsets.UTF_8)
    emu()?.append(b, b.size)
    postUi { getSessionChangedCallback()?.onTextChanged(this) }
  }

  /** 把父类状态改成「已结束」喵（isRunning 返回 false） */
  private fun markFinished() {
    postUi {
      runCatching { field("mShellPid")?.set(this, -1) }
      runCatching { getSessionChangedCallback()?.onSessionFinished(this) }
    }
  }

  /**
   * UI 线程调用这里，只负责把输入放进队列喵。
   *
   * JSch 的 OutputStream.write 会做网络 I/O，直接在 UI 线程写会抛
   * NetworkOnMainThreadException（这就是"连上但打不了字"的根因）喵。
   */
  override fun write(data: ByteArray, offset: Int, count: Int) {
    if (closed) return
    val chunk = ByteArray(count)
    System.arraycopy(data, offset, chunk, 0, count)
    if (!writeQueue.offer(chunk)) {
      debugLog("write queue full, dropped ${chunk.size} bytes")
    }
    ensureWriter()
  }

  /** 启动写线程（只启一次）喵 */
  private fun ensureWriter() {
    if (writerStarted) return
    synchronized(this) {
      if (writerStarted) return
      writerStarted = true
      Thread({
        while (!closed) {
          val chunk = try {
            writeQueue.take()
          } catch (e: InterruptedException) {
            break
          }
          val out = output ?: continue
          try {
            out.write(chunk)
            out.flush()
          } catch (t: Throwable) {
            debugLog("write failed: ${t.javaClass.simpleName}: ${t.message}")
          }
        }
      }, "SshWriter[${target.host}]").start()
    }
  }

  override fun finishIfRunning() {
    stopped = true
    closed = true
    runCatching { writeQueue.clear() }
    runCatching { channel?.disconnect() }
    runCatching { session?.disconnect() }
    runCatching { input?.close() }
    runCatching { output?.close() }
    runCatching { markFinished() }
  }

  override fun isRunning(): Boolean = !stopped && channel != null && channel?.isConnected == true
}
