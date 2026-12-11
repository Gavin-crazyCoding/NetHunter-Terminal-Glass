package com.offsec.nhterm.ai

import android.content.Context
import com.offsec.nhterm.utils.AIClient
import org.json.JSONArray
import org.json.JSONObject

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

  /** 对话历史（可替换 —— 切会话时整体换掉）喵 */
  private var history = JSONArray()

  /** 历史变化的回调 —— Overlay 用它自动持久化喵 */
  var onHistoryChanged: ((JSONArray) -> Unit)? = null

  /** 载入一段历史（切会话时用）喵 */
  fun loadHistory(h: JSONArray) {
    history = h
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
    while (history.length() > 0) history.remove(0)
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

    // 首次对话时把 system prompt 放进去喵
    if (history.length() == 0) {
      runCatching {
        history.put(JSONObject().put("role", "system").put("content", AgentToolRegistry.systemPrompt()))
      }
    }
    runCatching {
      history.put(JSONObject().put("role", "user").put("content", userMessage))
    }
    onHistoryChanged?.invoke(history)

    runRound(1, listener)
  }

  /**
   * 跑一轮（可能触发下一轮）喵。
   */
  private fun runRound(round: Int, listener: Listener) {
    if (round > maxRounds) {
      listener.onError("工具调用超过 $maxRounds 轮，已停止（可能是任务太复杂或模型绕圈）")
      return
    }

    val tools = AgentToolRegistry.toOpenAiTools()

    AIClient.chat(
      AiConfig.apiKey(context),
      AiConfig.baseUrl(context),
      AiConfig.model(context),
      history,
      tools,
      object : AIClient.ChatCallback {
        override fun onSuccess(result: AIClient.ChatResult) {
          // 把 assistant 消息原样记进历史（工具调用必须带 tool_calls 字段）喵。
          // 注意：**只记这一条**，不要再额外 put 一份最终回复 ——
          // 否则回放时同一句回答会显示两遍喵。
          // 另外 content 为 null 时 optString 会返回 ""，绝不能存成 "null" 字符串喵。
          val stored = JSONObject()
          val keys = result.assistantMessage.keys()
          while (keys.hasNext()) {
            val k = keys.next()
            val v = result.assistantMessage.opt(k)
            // 显式把 JSONObject.NULL 转成空字符串喵
            stored.put(k, if (v == JSONObject.NULL) "" else v)
          }
          runCatching { history.put(stored) }

          if (!result.hasToolCalls()) {
            // 没有工具调用 = 这一轮结束了喵；assistant 消息已经存过了喵
            val text = result.content
            onHistoryChanged?.invoke(history)
            if (text.isNotBlank()) listener.onText(text)
            listener.onDone(text)
            return
          }

          // 模型说话的部分先吐给用户喵
          if (result.content.isNotBlank()) listener.onText(result.content)

          // 逐个执行工具喵
          val calls = result.toolCalls
          for (i in 0 until calls.length()) {
            val call = calls.optJSONObject(i) ?: continue
            val id = call.optString("id", "call_$i")
            val fn = call.optJSONObject("function") ?: continue
            val name = fn.optString("name")
            val args = fn.optString("arguments", "{}")

            listener.onToolStart(name, args)

            // 危险操作要确认喵
            val danger = detectDanger(name, args)
            if (danger != null && AiConfig.confirmDangerous(context)) {
              listener.onNeedConfirm(
                danger,
                {
                  // 用户同意，执行喵
                  val result = executor.execute(name, args)
                  pushToolResult(id, result, name, listener)
                  runRound(round + 1, listener)
                },
                {
                  // 用户拒绝喵
                  pushToolResult(
                    id,
                    "{\"error\":\"用户拒绝了这个操作\"}",
                    name,
                    listener
                  )
                  runRound(round + 1, listener)
                }
              )
              // 注意喵：这里要 return，等用户点了再继续
              return
            }

            val result = executor.execute(name, args)
            pushToolResult(id, result, name, listener)
          }

          // 工具都执行完了，继续下一轮让模型消化结果喵
          runRound(round + 1, listener)
        }

        override fun onError(error: String) {
          listener.onError(friendlyError(error))
        }
      }
    )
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
