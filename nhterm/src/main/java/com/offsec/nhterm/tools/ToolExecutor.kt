package com.offsec.nhterm.tools

import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.offsec.nhterm.R
import com.offsec.nhterm.backend.TerminalSession
import com.offsec.nhterm.bridge.Bridge
import com.offsec.nhterm.bridge.SessionId

/**
 * 工具点击后的执行链路。
 *
 * NHLauncher 的做法是跨 App 发 Intent：
 *   Bridge.createExecuteIntent(SessionId.NEW_SESSION, "/data/data/hilled.pwnterm/files/usr/bin/kali", cmd)
 * 落到 nhterm 的 NeoTermRemoteInterface，由它建一个新会话再跑。
 *
 * 现在面板已经在 nhterm 进程内，我们优先走"就地写入"：
 *   1) 拿到当前 TermTab 已绑定的 TerminalSession，把命令字节 + '\r' 直接写进 pty，
 *      用户的 Kali shell 里就会出现这条命令并执行（历史、cwd、环境全部连续）；
 *   2) 没有活动会话（比如停在标签总览页 / X 会话）时，退回 Bridge Intent，
 *      交给 NeoTermRemoteInterface 新建会话执行 —— 与 NHLauncher 的行为完全一致。
 *
 * 两条路的用户可见结果都是"点击工具 → 在已有 Kali shell 中执行"，
 * 区别只在会话是复用还是新建。
 */
object ToolExecutor {

  /** 把一条命令送进终端。返回 true 表示走的是"就地写入"。 */
  fun run(
    context: Context,
    session: TerminalSession?,
    tool: ToolEntry,
  ): Boolean {
    ToolRepository.markUsed(tool.name)

    val command = tool.command.trim()
    if (command.isEmpty()) {
      toast(context, context.getString(R.string.tool_no_command, tool.name))
      return false
    }

    if (session != null && session.isRunning) {
      // pty 里敲回车是 \r（见 TerminalView.sendTextToTerminal 的注释），不是 \n。
      // 前面补一个 Ctrl-U：清掉用户可能敲了一半的行，避免命令被拼接到半句后面。
      val payload = "\u0015$command\r"
      session.write(payload.toByteArray(Charsets.UTF_8), 0, payload.toByteArray(Charsets.UTF_8).size)
      return true
    }

    // 兜底：与 NHLauncher 完全相同的 Intent 路径
    val intent = Bridge.createExecuteIntent(
      SessionId.NEW_SESSION,
      KALI_EXECUTABLE,
      command,
    )
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
      .onFailure { toast(context, context.getString(R.string.tool_no_session)) }
    return false
  }

  /** nhterm 自己就是 Kali 终端，可执行文件路径与 NeoTermActivity.addNewNetHunterSession 保持一致 */
  private val KALI_EXECUTABLE: String
    get() = "/data/data/com.offsec.nhterm/files/usr/bin_${System.getProperty("os.arch")}/kali"

  private fun toast(context: Context, text: String) {
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
  }
}
