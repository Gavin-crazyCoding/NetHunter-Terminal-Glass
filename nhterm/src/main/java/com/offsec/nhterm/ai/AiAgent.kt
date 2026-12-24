package com.offsec.nhterm.ai

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.offsec.nhterm.utils.AIClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * AI Agent 引擎喵。
 *
 * 核心是一个**多轮工具调用循环**喵：
 *
 *   用户提问
 *     → 模型（带工具表）
 *     → 模型说「我要调 chroot_status」
 *     → 我们真的去查，把结果喂回去
 *     → 模型看到结果，决定下一步
 *     → …（最多 N 轮）
 *     → 模型给最终回答
 *
 * 这就是「Agent」和「聊天机器人」的本质区别喵：
 *   它不是猜答案，而是**真的去查、真的去动**喵。
 */
class AiAgent(
  private val context: Context,
  private val executor: AgentToolExecutor,
) {

  /** 对话事件回调喵 */
  interface Listener {
    /** 模型输出的文本增量（或整段）喵 */
    fun onText(text: String)
    /** 思考过程增量（reasoning_content）喵 */
    fun onReasoning(text: String) {}
    /** 一轮开始（round 从 1 开始）喵 */
    fun onRound(round: Int) {}
    /** 开始调某个工具喵 */
    fun onToolStart(name: String, argsJson: String)
    /** 工具调完了喵 */
    fun onToolEnd(name: String, ok: Boolean, resultPreview: String)
    /** 一轮结束喵 */
    fun onDone(fullText: String)
    /** 出错了喵 */
    fun onError(message: String)
    /** 需要用户确认（危险操作）喵 */
    fun onNeedConfirm(question: String, onYes: () -> Unit, onNo: () -> Unit)
  }

  /** 当前正在跑的一轮句柄，供取消喵 */
  @Volatile private var activeHandle: AIClient.ChatHandle? = null

  /**
   * 后台工作线程喵。
   * 为什么需要喵：工具（shell_exec / chroot_* / 网络扫描）都是**阻塞**的，
   * 之前它们在主线程上同步执行，主线程卡在 su 子进程的 readLine 上，
   * 超过 8 秒直接 ANR 被系统杀掉 —— 这就是主人说的「按停止把终端搞崩溃」喵。
   */
  private val worker: ExecutorService = Executors.newSingleThreadExecutor()

  /** 主线程 Handler —— 所有 UI 回调都切回主线程喵 */
  private val main = Handler(Looper.getMainLooper())

  /** 是否已经请求取消喵 */
  @Volatile private var cancelled = false

  /** 取消当前请求喵（停止生成，保留已输出的内容）喵 */
  fun cancel() {
    cancelled = true
    activeHandle?.cancel()
    activeHandle = null
    // 关键喵：工具在后台线程里跑 `su -c ...`，只断网络停不下来；
    // 必须把那个子进程也干掉，否则「停止」要等到工具自己跑完喵。
    runCatching { com.offsec.nhterm.tools.NhScripts.cancelActive() }
  }

  /** 切回主线程执行喵 */
  private fun ui(block: () -> Unit) {
    main.post(block)
  }

  /**
   * 把 Listener 包一层喵：无论从哪个线程调用，都回到主线程再动 UI喵。
   */
  private fun mainListener(l: Listener): Listener = object : Listener {
    override fun onText(text: String) = ui { l.onText(text) }
    override fun onReasoning(text: String) = ui { l.onReasoning(text) }
    override fun onRound(round: Int) = ui { l.onRound(round) }
    override fun onToolStart(name: String, argsJson: String) = ui { l.onToolStart(name, argsJson) }
    override fun onToolEnd(name: String, ok: Boolean, resultPreview: String) =
      ui { l.onToolEnd(name, ok, resultPreview) }
    override fun onDone(fullText: String) = ui { l.onDone(fullText) }
    override fun onError(message: String) = ui { l.onError(message) }
    override fun onNeedConfirm(question: String, onYes: () -> Unit, onNo: () -> Unit) =
      ui { l.onNeedConfirm(question, { ui { onYes() } }, { ui { onNo() } }) }
  }

  /** 对话历史（可替换 —— 切会话时整体换掉）喵 */
  private var history = JSONArray()

  /** 历史变化的回调 —— Overlay 用它自动持久化喵 */
  var onHistoryChanged: ((JSONArray) -> Unit)? = null

  /**
   * 载入一段历史（切会话时用）喵。
   *
   * 关键：**system prompt 必须用当前这版**，不能沿用历史里存的旧版喵 ——
   * 否则升级 App 后旧会话还在用旧提示词，模型行为就是老的喵
   * （比如还自称「中国移动云盘客服」、还说「我没有工具」）喵。
   */
  fun loadHistory(h: JSONArray) {
    // 先把历史里的「裸 JSON 伪调用文本」洗干净喵 ——
    // 旧版本曾把 {"name":...,"arguments":...} 当成回答存进 assistant.content，
    // 回放时就显示成一堆 JSON 喵。这里统一剥离喵。
    runCatching {
      for (i in 0 until h.length()) {
        val m = h.optJSONObject(i) ?: continue
        if (m.optString("role") == "assistant") {
          val c = m.optString("content", "")
          if (c.contains("arguments") || c.contains("\"name\"")) {
            val cleaned = stripPseudoToolCalls(c)
            m.put("content", cleaned)
          }
        }
      }
    }

    val freshSystem = JSONObject()
      .put("role", "system")
      .put("content", AiConfig.systemPrompt(context))

    // 丢掉历史里所有 system 消息，换成最新这版喵
    val cleaned = JSONArray()
    var inserted = false
    for (i in 0 until h.length()) {
      val m = h.optJSONObject(i) ?: continue
      if (m.optString("role") == "system") {
        if (!inserted) { cleaned.put(freshSystem); inserted = true }
        continue
      }
      cleaned.put(m)
    }
    if (!inserted) {
      // 历史里没有 system，插到最前面喵
      val withSystem = JSONArray()
      withSystem.put(freshSystem)
      for (i in 0 until cleaned.length()) withSystem.put(cleaned.opt(i))
      history = withSystem
    } else {
      history = cleaned
    }
    onHistoryChanged?.invoke(history)
  }

  /** 当前历史快照喵 */
  fun currentHistory(): JSONArray = history

  /** 最大工具调用轮数，防止模型陷入死循环喵 */
  private var maxRounds = 8

  /** 危险命令关键词喵 */
  private val DANGER_PATTERNS = listOf(
    "rm -rf /", "rm -rf /*", "mkfs", "dd if=", "> /dev/sd", ":(){", "chmod -R 777 /",
    "shutdown", "reboot", "> /etc/passwd", "mv /* ", "wipefs",
  )

  /** 清空对话喵 */
  fun reset() {
    // 关键喵：必须整体换一个新数组，不能原地 remove(0) 清空 ——
    // 旧数组同时还被 AiSessionStore 的缓存引用着（就是上一个会话的历史），
    // 原地清空会把上一个会话的缓存一起清掉，切回去就只剩空白喵。
    history = JSONArray()
    onHistoryChanged?.invoke(history)
  }

  /** 历史条数喵（给 UI 判断要不要显示「新对话」）喵 */
  fun historySize(): Int = history.length()

  /**
   * 发一条用户消息，跑完整的 Agent 循环喵。
   */
  fun send(userMessage: String, listener: Listener) {
    val apiKey = AiConfig.apiKey(context)
    if (apiKey.isBlank()) {
      listener.onError("还没有配置 API 密钥")
      return
    }

    // 确保第一条永远是**当前版本**的 system prompt 喵
    val firstIsSystem = history.length() > 0 &&
      history.optJSONObject(0)?.optString("role") == "system"
    if (!firstIsSystem) {
      val fresh = JSONObject()
        .put("role", "system")
        .put("content", AiConfig.systemPrompt(context))
      val rebuilt = JSONArray()
      rebuilt.put(fresh)
      for (i in 0 until history.length()) rebuilt.put(history.opt(i))
      history = rebuilt
    } else {
      // 已有 system，但可能是旧版 —— 直接覆盖喵
      runCatching {
        history.optJSONObject(0)?.put("content", AiConfig.systemPrompt(context))
      }
    }
    runCatching {
      history.put(JSONObject().put("role", "user").put("content", userMessage))
    }
    onHistoryChanged?.invoke(history)

    cancelled = false
    runRound(1, listener)
  }

  /**
   * 跑一轮（可能触发下一轮）喵。
   */
  private fun runRound(round: Int, listener: Listener) {
    if (round > maxRounds) {
      mainListener(listener).onError("工具调用超过 $maxRounds 轮，已停止（可能是任务太复杂或模型绕圈）")
      return
    }

    val tools = AgentToolRegistry.toOpenAiTools()
    val L = mainListener(listener)
    L.onRound(round)

    activeHandle = AIClient.chatStream(
      AiConfig.apiKey(context),
      AiConfig.baseUrl(context),
      AiConfig.model(context),
      history,
      tools,
      object : AIClient.ChatStreamCallback {
        // 注意喵：这两个回调已经在主线程（AIClient 用 mainHandler.post），直接转给 UI 喵
        override fun onDelta(chunk: String) {
          listener.onText(chunk)
        }

        override fun onReasoning(chunk: String) {
          listener.onReasoning(chunk)
        }

        override fun onCancelled() {
          activeHandle = null
          listener.onDone("")
        }

        override fun onSuccess(result: AIClient.ChatResult) {
          activeHandle = null
          if (cancelled) {
            listener.onDone("")
            return
          }
          // 关键喵：onSuccess 在主线程，但下面要**真的执行工具**（阻塞的 su / 网络）
          // 必须整段丢到后台线程，否则主线程卡死 → ANR → 整个终端被杀喵。
          worker.execute {
            try {
              handleRoundSuccess(round, result, listener, L)
            } catch (t: Throwable) {
              L.onError(friendlyError(t.message ?: t.toString()))
            }
          }
        }

        override fun onError(error: String) {
          activeHandle = null
          listener.onError(friendlyError(error))
        }
      }
    )
  }

  /** 一轮成功返回后的处理（在后台线程执行）喵 */
  private fun handleRoundSuccess(round: Int, result: AIClient.ChatResult,
                                 listener: Listener, L: Listener) {
    if (cancelled) {
      L.onDone("")
      return
    }
    // 把 assistant 消息原样记进历史（工具调用必须带 tool_calls 字段）喵。
    // 另外 content 为 null 时 optString 会返回 ""，绝不能存成 "null" 字符串喵。
    val stored = JSONObject()
    val keys = result.assistantMessage.keys()
    while (keys.hasNext()) {
      val k = keys.next()
      val v = result.assistantMessage.opt(k)
      stored.put(k, if (v == JSONObject.NULL) "" else v)
    }
    runCatching { history.put(stored) }

    if (!result.hasToolCalls()) {
      // 没有标准 tool_calls 喵，但有网关会把调用当成文本写出来 —— 做兜底解析喵
      val text = result.content
      val pseudo = parsePseudoToolCalls(text)
      if (pseudo.isNotEmpty()) {
        val human = stripPseudoToolCalls(text)
        if (!result.streamed && human.isNotBlank()) L.onText(human)

        var idx = 9000
        for (pc in pseudo) {
          if (cancelled) { L.onDone(""); return }
          val callId = "pseudo_${idx++}"
          L.onToolStart(pc.first, pc.second)
          val r = executor.execute(pc.first, pc.second)
          pushToolResult(callId, r, pc.first, L)
        }
        runCatching {
          val fakeCalls = org.json.JSONArray()
          var k = 9000
          for (pc in pseudo) {
            fakeCalls.put(
              org.json.JSONObject()
                .put("id", "pseudo_${k++}")
                .put("type", "function")
                .put("function", org.json.JSONObject()
                  .put("name", pc.first)
                  .put("arguments", pc.second))
            )
          }
          history.put(
            org.json.JSONObject()
              .put("role", "assistant")
              .put("content", human)
              .put("tool_calls", fakeCalls)
          )
        }
        onHistoryChanged?.invoke(history)
        if (cancelled) { L.onDone(""); return }
        runRound(round + 1, listener)
        return
      }

      // 确实没有工具调用，正常结束喵
      onHistoryChanged?.invoke(history)
      if (!result.streamed && text.isNotBlank()) L.onText(text)
      L.onDone(text)
      return
    }

    // 模型说话的部分先吐给用户喵（流式已经吐过就不重复）喵
    if (!result.streamed && result.content.isNotBlank()) L.onText(result.content)

    // 逐个执行工具喵（后台线程）
    val calls = result.toolCalls
    for (i in 0 until calls.length()) {
      if (cancelled) { L.onDone(""); return }
      val call = calls.optJSONObject(i) ?: continue
      val id = call.optString("id", "call_$i")
      val fn = call.optJSONObject("function") ?: continue
      val name = fn.optString("name")
      val args = fn.optString("arguments", "{}")

      L.onToolStart(name, args)

      // 危险操作要确认喵
      val danger = detectDanger(name, args)
      if (danger != null && AiConfig.confirmDangerous(context)) {
        L.onNeedConfirm(
          danger,
          {
            // 用户同意（已切回主线程）—— 执行放后台喵
            worker.execute {
              if (cancelled) { L.onDone(""); return@execute }
              val result = executor.execute(name, args)
              pushToolResult(id, result, name, L)
              runRound(round + 1, listener)
            }
          },
          {
            // 用户拒绝喵
            worker.execute {
              pushToolResult(id, "{\"error\":\"用户拒绝了这个操作\"}", name, L)
              runRound(round + 1, listener)
            }
          }
        )
        // 等用户点了再继续喵
        return
      }

      val result = executor.execute(name, args)
      pushToolResult(id, result, name, L)
    }

    if (cancelled) { L.onDone(""); return }
    // 工具都执行完了，继续下一轮让模型消化结果喵
    runRound(round + 1, listener)
  }

  /** 一个从文本里扫出来的伪调用（含位置，用于精确剥离）喵 */
  private data class PseudoCall(
    val name: String,
    val args: String,
    val start: Int,
    val end: Int,
  )

  /**
   * 扫描文本里的「伪工具调用」喵。
   *
   * 为什么需要喵：
   *   部分网关（含 pro.cowmc.net 的部分上游）不完全支持标准 tools 协议，
   *   模型会把调用**当成文本**写出来，字段顺序还可能是 arguments 在前：
   *     {"arguments":{"alpha":25},"id":"call_1","name":"appearance_set"}
   *   所以不能靠正则匹配固定字段顺序，必须扫描 JSON 结构 + 读 name 字段喵。
   *
   * 返回结果带 start/end，调用方可以**精确剥离**这些片段喵。
   */
  private fun scanPseudoToolCalls(text: String): List<PseudoCall> {
    val out = ArrayList<PseudoCall>()
    if (text.isBlank() || !text.contains("name")) return out

    var i = 0
    while (i < text.length) {
      val start = text.indexOf('{', i)
      if (start < 0) break

      // 括号配平，找到这个对象的结尾喵
      var depth = 0
      var end = -1
      var inStr = false
      var esc = false
      var j = start
      while (j < text.length) {
        val c = text[j]
        if (inStr) {
          if (esc) esc = false
          else if (c == '\\') esc = true
          else if (c == '"') inStr = false
        } else {
          when (c) {
            '"' -> inStr = true
            '{' -> depth++
            '}' -> {
              depth--
              if (depth == 0) { end = j; break }
            }
          }
        }
        j++
      }
      if (end < 0) break

      val raw = text.substring(start, end + 1)
      runCatching {
        val o = JSONObject(raw)
        val name = o.optString("name", o.optString("tool", ""))
        // 必须是注册表里真实存在的工具，避免把普通 JSON 误当调用喵
        if (name.isNotBlank() && AgentToolRegistry.find(name) != null) {
          val argsObj = o.optJSONObject("arguments") ?: o.optJSONObject("args")
          val args = argsObj?.toString()
            ?: o.optJSONObject("input")?.toString()
            ?: "{}"
          out.add(PseudoCall(name, args, start, end))
        }
      }
      i = end + 1
    }
    return out
  }

  /** 解析成 (工具名, 参数JSON) 列表喵 */
  private fun parsePseudoToolCalls(text: String): List<Pair<String, String>> =
    scanPseudoToolCalls(text).map { it.name to it.args }

  /**
   * 把这些伪调用片段从文本里**精确删掉**，只留人话喵。
   *
   * 注意喵：这里按扫描出来的 start/end 切，不做正则替换 ——
   * 正则扛不住字段顺序变化、嵌套对象和字符串里的花括号喵。
   */
  private fun stripPseudoToolCalls(text: String): String {
    val calls = scanPseudoToolCalls(text)
    if (calls.isEmpty()) return text

    val sb = StringBuilder()
    var last = 0
    for (c in calls) {
      if (c.start > last) sb.append(text, last, c.start)
      last = c.end + 1
    }
    if (last < text.length) sb.append(text, last, text.length)

    // 清掉残留的 markdown 代码围栏和空行喵
    return sb.toString()
      .lines()
      .map { it.trim() }
      .filter { it.isNotEmpty() && it != "```json" && it != "```" }
      .joinToString("\n")
  }

  /** 把工具结果压进历史喵 */
  private fun pushToolResult(callId: String, result: String, name: String, listener: Listener) {
    runCatching {
      history.put(
        JSONObject()
          .put("role", "tool")
          .put("tool_call_id", callId)
          .put("name", name)
          .put("content", result)
      )
    }
    onHistoryChanged?.invoke(history)
    listener.onToolEnd(name, !result.contains("\"error\""), result.take(200))
  }

  /**
   * 检测危险操作喵。
   *
   * @return 需要确认时返回提示语，否则 null 喵
   */
  private fun detectDanger(name: String, argsJson: String): String? {
    if (name == "shell_exec") {
      val cmd = runCatching {
        JSONObject(argsJson).optString("command", "")
      }.getOrDefault("")
      val hit = DANGER_PATTERNS.firstOrNull { cmd.contains(it) }
      if (hit != null) {
        return "模型想执行一条可能破坏系统的命令喵：\n\n$cmd\n\n要执行吗？"
      }
    }
    if (name == "fs_write") {
      val path = runCatching {
        JSONObject(argsJson).optString("path", "")
      }.getOrDefault("")
      if (path.startsWith("/etc") || path.startsWith("/bin") || path.startsWith("/usr")) {
        return "模型想写入系统目录喵：\n\n$path\n\n要允许吗？"
      }
    }
    if (name == "fs_delete") {
      val path = runCatching {
        JSONObject(argsJson).optString("path", "")
      }.getOrDefault("")
      return "模型想删除文件喵：\n\n$path\n\n删除后无法恢复，要允许吗？"
    }
    if (name == "sys_reboot") {
      return "模型想重启 Kali 环境 —— 这会中断所有 chroot 会话喵。要允许吗？"
    }
    if (name == "chroot_unmount") {
      return "模型想卸载 Kali chroot —— 所有 Kali 会话都会停止喵。要允许吗？"
    }
    if (name == "chroot_backup") {
      return "模型想备份整个 Kali chroot 到 /sdcard —— 可能很大、耗时几分钟喵。要开始吗？"
    }
    return null
  }

  /** 把 HTTP 错误翻译成人话喵 */
  private fun friendlyError(raw: String): String = when {
    raw.contains("401") -> "API 密钥无效或已过期，去设置里重新填一个喵"
    raw.contains("403") -> "密钥没有权限访问这个模型喵"
    raw.contains("404") -> "接口地址不对，检查一下 Base URL 喵"
    raw.contains("429") -> "请求太频繁或额度用完了喵"
    raw.contains("timeout", true) -> "请求超时，网络可能不通喵"
    raw.contains("Unable to resolve host", true) -> "域名解析失败，检查网络喵"
    else -> raw
  }
}
