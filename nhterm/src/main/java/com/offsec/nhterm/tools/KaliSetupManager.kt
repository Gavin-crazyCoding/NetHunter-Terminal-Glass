package com.offsec.nhterm.tools

import android.content.Context
import java.io.File

/**
 * 新手友好的 Kali 容器初始化引擎喵。
 *
 * 刚恢复/新建的 Kali chroot 几乎什么都没有（无 curl/npm/node/nmap、~/.bashrc 空、
 * 工作目录可能停在 /），本类把所有容易踩坑的步骤封装成一条条可勾选的任务喵：
 *
 *   1. 换 apt 源（清华 / 中科大 / 阿里 / 官方 / 保留当前）
 *   2. 自动 cd ~（在 /root/.bashrc 与 su -l 里固定工作目录）
 *   3. 安装基础工具（curl wget ca-certificates gnupg lsb-release ...）
 *   4. 安装 Node.js + npm 并换淘宝源（npmmirror）
 *   5. 写入 Claude Code 国内环境变量 ANTHROPIC_BASE_URL / ANTHROPIC_AUTH_TOKEN
 *   6. 安装主流 Agent（Claude Code / Codex CLI / Gemini CLI / OpenCode / 等等）
 *
 * 全部命令经 su 进 chroot 执行，输出逐行回调给 UI 喵。
 */
object KaliSetupManager {

  /** APT 源预设喵 */
  data class AptSource(val id: String, val label: String, val url: String, val desc: String) {
    fun sourcesList(): String =
      "deb $url kali-rolling main non-free non-free-firmware contrib\n" +
      "deb-src $url kali-rolling main non-free non-free-firmware contrib\n"
  }

  val APT_SOURCES = listOf(
    AptSource("ustc", "中科大 USTC", "https://mirrors.ustc.edu.cn/kali", "国内速度快，默认推荐"),
    AptSource("tuna", "清华 TUNA", "https://mirrors.tuna.tsinghua.edu.cn/kali", "国内稳定"),
    AptSource("aliyun", "阿里云", "https://mirrors.aliyun.com/kali", "国内备用"),
    AptSource("official", "Kali 官方", "http://http.kali.org/kali", "海外网络用"),
  )

  /** npm 源预设喵 */
  data class NpmSource(val id: String, val label: String, val url: String)
  val NPM_SOURCES = listOf(
    NpmSource("taobao", "淘宝 npmmirror", "https://registry.npmmirror.com"),
    NpmSource("official", "npm 官方", "https://registry.npmjs.org"),
  )

  /** 可勾选的安装项喵 */
  data class Step(
    val id: String,
    val label: String,
    val desc: String,
    val defaultChecked: Boolean = true,
  )

  val STEPS = listOf(
    Step("apt", "更换 APT 源", "把 /etc/apt/sources.list 换成选中的国内镜像并 apt update"),
    Step("cwd", "默认工作目录 cd ~", "进终端自动 cd /root，并在 ~/.zshrc 与 ~/.bashrc 固化 PATH 与 HOME"),
    Step("base", "安装基础工具", "curl wget ca-certificates gnupg lsb-release nano vim htop unzip bash-completion"),
    Step("node", "安装 Node.js + npm", "通过 apt 安装 nodejs/npm，并把 npm 源换成淘宝镜像"),
    Step("env", "配置 Claude Code 国内环境", "写入 ANTHROPIC_BASE_URL / AUTH_TOKEN / MODEL 到 ~/.zshrc 与 ~/.bashrc"),
  )

  /** 单个可选安装的 Agent 喵（默认不勾选，由用户自行决定要不要装）喵 */
  data class AgentItem(
    val id: String,
    val name: String,
    val cmd: String,
    val desc: String,
  )

  val AGENTS = listOf(
    AgentItem("agent_claude", "Claude Code", "npm install -g @anthropic-ai/claude-code", "Anthropic 官方 CLI"),
    AgentItem("agent_codex", "Codex CLI", "npm install -g @openai/codex", "OpenAI 官方 CLI"),
    AgentItem("agent_gemini", "Gemini CLI", "npm install -g @google/gemini-cli", "Google 官方 CLI"),
    AgentItem("agent_opencode", "OpenCode", "npm install -g opencode-ai", "开源终端 Agent"),
    AgentItem("agent_ccr", "Claude Code Router", "npm install -g @musistudio/claude-code-router", "多模型路由工具"),
  )

  /** 执行结果喵 */
  data class Result(val ok: Boolean, val log: String)

  /**
   * 把 chroot 内命令包成 su 执行喵。
   * 用 /data/local/tmp 下的临时脚本文件传参，避免 su -c 多层 shell 转义把引号吃掉喵。
   */
  private fun chrootSh(cmd: String): String {
    val mnt = ChrootManager.CHROOT
    val script = "export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; $cmd"
    // 关键喵：脚本必须写进 chroot 自己的 /tmp（宿主路径 $mnt/tmp），
    // 写 /data/local/tmp 在 chroot 里是看不到的，会报 No such file or directory 喵。
    val hostTmp = "$mnt/tmp/.nhterm_setup_cmd.sh"
    val b64 = android.util.Base64.encodeToString(script.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
    return "printf '%s' $b64 | base64 -d > $hostTmp; chmod 755 $hostTmp; chroot $mnt /bin/bash /tmp/.nhterm_setup_cmd.sh"
  }

  /** shell 单引号安全转义喵 */
  private fun q(s: String): String = "'" + s.replace("'", "'\\''") + "'"

  /** 一次性跑完所有选中步骤，过程中逐行回调日志喵 */
  fun runSetup(
    context: Context,
    aptSource: AptSource,
    npmSource: NpmSource,
    selected: Set<String>,
    anthropicBaseUrl: String,
    anthropicToken: String,
    anthropicModel: String,
    onLog: (String) -> Unit,
  ): Result {
    val sb = StringBuilder()
    fun log(s: String) { sb.appendLine(s); onLog(s) }

    // App 进程的 /proc/mounts 可能与 su 的挂载命名空间不一致，
    // 直接以 chroot 目录 + /bin/bash 可用性为准，避免误判拦住新手喵
    val root = java.io.File(ChrootManager.CHROOT)
    if (!root.isDirectory || !java.io.File(root, "bin/bash").exists()) {
      return Result(false, "Kali chroot 不存在，请先恢复 Kali 容器喵")
    }

    var failed = false

    fun runStep(title: String, cmd: String, okMsg: String, tailLimit: Int = 1500) {
      log(title)
      val (code, out) = NhScripts.suRaw(chrootSh(cmd))
      val t = out.trim()
      if (t.isNotBlank()) log(t.takeLast(tailLimit))
      if (code == 0) {
        log("✓ $okMsg")
      } else {
        log("✗ 失败（exit=$code）")
        failed = true
      }
    }

    // 1) 换 apt 源喵
    if ("apt" in selected) {
      val write = "printf '%s' " + q(aptSource.sourcesList()) + " > /etc/apt/sources.list"
      runStep(
        "▶ 更换 APT 源：${aptSource.label}",
        "$write && apt-get update -y",
        "APT 源已更新",
        2000,
      )
    }

    // 2) 默认工作目录 cd ~ + 基础环境喵
    if ("cwd" in selected) {
      val snippet = buildString {
        appendLine("# >>> nhterm 初始化（自动生成）>>>")
        appendLine("export HOME=/root")
        appendLine("export LANG=en_US.UTF-8")
        appendLine("export TERM=xterm-256color")
        appendLine("export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:\$PATH")
        appendLine("cd /root 2>/dev/null || true")
        appendLine("# <<< nhterm 初始化 <<<")
      }
      val cmd = "touch /root/.zshrc /root/.bashrc; " +
        "for f in /root/.zshrc /root/.bashrc; do " +
        "grep -q 'nhterm 初始化' \"\$f\" 2>/dev/null || " +
        "printf '%s' " + q(snippet) + " >> \"\$f\"; " +
        "done; " +
        "cd /root"
      runStep("▶ 固化默认工作目录 /root 与基础环境", cmd, "以后每次进终端（Kali 默认 ZSH）都会自动 cd /root", 1000)
    }

    // 3) 基础工具喵
    if ("base" in selected) {
      val pkgs = "curl wget ca-certificates gnupg lsb-release nano vim htop unzip bash-completion"
      runStep(
        "▶ 安装基础工具（curl/wget/证书/编辑器…）",
        "DEBIAN_FRONTEND=noninteractive apt-get install -y $pkgs",
        "基础工具安装完成",
        2000,
      )
    }

    // 4) Node.js + npm + 换淘宝源喵
    if ("node" in selected) {
      runStep(
        "▶ 安装 Node.js + npm",
        "DEBIAN_FRONTEND=noninteractive apt-get install -y nodejs npm",
        "nodejs / npm 已安装",
        1500,
      )
      runStep(
        "▶ 切换 npm 源：${npmSource.label}",
        "npm config set registry ${npmSource.url} && npm config get registry",
        "npm 源已切换为 ${npmSource.url}",
        500,
      )
    }

    // 5) Claude Code 国内环境变量喵
    if ("env" in selected) {
      val base = anthropicBaseUrl.ifBlank { "https://pro.cowmc.net" }
      val token = anthropicToken.ifBlank { "YOUR_API_KEY" }
      val model = anthropicModel.ifBlank { "claude-sonnet-4-5" }
      val envBlock = buildString {
        appendLine("# >>> Claude Code 国内环境（nhterm）>>>")
        appendLine("export ANTHROPIC_BASE_URL=$base")
        appendLine("export ANTHROPIC_AUTH_TOKEN=$token")
        appendLine("export ANTHROPIC_MODEL=$model")
        appendLine("export ANTHROPIC_DEFAULT_HAIKU_MODEL=$model")
        appendLine("export ANTHROPIC_DEFAULT_SONNET_MODEL=$model")
        appendLine("export ANTHROPIC_DEFAULT_OPUS_MODEL=$model")
        appendLine("export DISABLE_TELEMETRY=1")
        appendLine("export NO_UPDATE_NOTIFIER=1")
        appendLine("# <<< Claude Code 国内环境 <<<")
      }
      val cmd = "touch /root/.zshrc /root/.bashrc; " +
        "for f in /root/.zshrc /root/.bashrc; do " +
        "sed -i '/Claude Code 国内环境（nhterm）/,/<<< Claude Code 国内环境 <<</d' \"\$f\" 2>/dev/null; " +
        "printf '%s' " + q(envBlock) + " >> \"\$f\"; " +
        "done"
      runStep("▶ 写入 Claude Code 国内环境变量", cmd, "环境变量已写入 ~/.zshrc 与 ~/.bashrc（重开终端生效）", 1000)
    }

    // 6) 主流 Agent：逐个检查，只安装用户勾选的那些喵
    for (ag in AGENTS) {
      if (ag.id !in selected) continue
      runStep("▶ 安装 ${ag.name}（${ag.cmd}）", ag.cmd, "${ag.name} 安装完成", 800)
    }

    if (failed) {
      log("✗ 部分步骤失败，请查看上面的日志")
      return Result(false, sb.toString())
    }
    log("✓ 选中的项目全部完成喵")
    return Result(true, sb.toString())
  }

  /** 单独执行一条命令（用于界面上「复制命令」或手动补装）喵 */
  fun commandFor(stepId: String, npmSource: NpmSource): String = when (stepId) {
    "apt" -> "apt-get update"
    "base" -> "DEBIAN_FRONTEND=noninteractive apt-get install -y curl wget ca-certificates gnupg lsb-release nano vim htop unzip bash-completion"
    "node" -> "DEBIAN_FRONTEND=noninteractive apt-get install -y nodejs npm && npm config set registry ${npmSource.url}"
    "claude" -> "npm install -g @anthropic-ai/claude-code"
    "codex" -> "npm install -g @openai/codex"
    "gemini" -> "npm install -g @google/gemini-cli"
    "opencode" -> "npm install -g opencode-ai"
    else -> ""
  }

  /** 所有主流 Agent 的安装命令，供展示/复制喵 */
  val AGENT_COMMANDS = listOf(
    "Claude Code" to "npm install -g @anthropic-ai/claude-code",
    "Codex CLI" to "npm install -g @openai/codex",
    "Gemini CLI" to "npm install -g @google/gemini-cli",
    "OpenCode" to "npm install -g opencode-ai",
    "Cline / Claude Code Router" to "npm install -g @musistudio/claude-code-router",
  )

  private fun suVal(cmd: String): String {
    val (_, out) = NhScripts.suRaw(cmd)
    return out.trim()
  }
}
