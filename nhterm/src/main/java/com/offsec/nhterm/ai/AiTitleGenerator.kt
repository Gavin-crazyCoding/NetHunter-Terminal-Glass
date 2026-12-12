package com.offsec.nhterm.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 用模型给对话会话起标题喵。
 *
 * 为什么需要喵：
 *   以前会话标题固定写死「新会话」，聊了一堆也还是那个名字，
 *   会话列表里几个会话看起来一模一样，完全分不清喵。
 *   这里在首轮问答结束后，把「用户第一句 + 助手第一段回答」丢给模型，
 *   让它概括成一个短标题喵。
 *
 * 设计要点喵：
 *   - 走**当前用户配置的模型**，不额外写死 provider 喵
 *   - 只发一次极轻量请求（max 输出很短），失败就静默放弃，
 *     用回退标题，绝不打断正常对话喵
 *   - 不占用主对话的历史，是独立的 messages 喵
 */
object AiTitleGenerator {

  /** 生成中的标记，避免同一个会话重复请求喵 */
  private val inFlight = HashSet<String>()

  /**
   * 异步生成标题喵。
   *
   * @param sessionId 会话 id（用于去重）
   * @param userText  用户的第一句话
   * @param replyText 助手的回答（可为空）
   * @param onDone    生成成功回调（在主线程）喵
   */
  fun generate(
    context: Context,
    sessionId: String,
    userText: String,
    replyText: String,
    onDone: (String) -> Unit,
  ) {
    if (userText.isBlank()) return
    synchronized(inFlight) {
      if (!inFlight.add(sessionId)) return
    }

    val apiKey = AiConfig.apiKey(context)
    if (apiKey.isBlank()) {
      // 没配 key —— 用本地截取兜底，至少别都叫「新会话」喵
      synchronized(inFlight) { inFlight.remove(sessionId) }
      val fallback = localFallback(userText)
      if (fallback.isNotBlank()) {
        AiSessionStore.rename(context, sessionId, fallback)
        onDone(fallback)
      }
      return
    }

    // 只给模型看必要信息，越短越省钱喵
    val snippet = buildString {
      appendLine("用户：")
      appendLine(userText.take(300))
      if (replyText.isNotBlank()) {
        appendLine("助手：")
        appendLine(replyText.take(200))
      }
    }

    val messages = JSONArray().apply {
      put(
        JSONObject()
          .put("role", "system")
          .put("content",
            "你是一个标题生成器。根据对话内容，用不超过 10 个汉字概括主题，" +
              "只输出标题本身，不要引号、不要标点、不要解释。")
      )
      put(
        JSONObject()
          .put("role", "user")
          .put("content", snippet)
      )
    }

    try {
      com.offsec.nhterm.utils.AIClient.chat(
        apiKey,
        AiConfig.baseUrl(context),
        AiConfig.model(context),
        messages,
        null,
        object : com.offsec.nhterm.utils.AIClient.ChatCallback {
          override fun onSuccess(result: com.offsec.nhterm.utils.AIClient.ChatResult) {
            synchronized(inFlight) { inFlight.remove(sessionId) }
            val raw = result.content.orEmpty()
            val title = clean(raw)
            if (title.isNotBlank()) {
              AiSessionStore.rename(context, sessionId, title)
              onDone(title)
            }
          }

          override fun onError(message: String) {
            synchronized(inFlight) { inFlight.remove(sessionId) }
            // 模型失败 —— 本地截取兜底喵
            val fallback = localFallback(userText)
            if (fallback.isNotBlank()) {
              AiSessionStore.rename(context, sessionId, fallback)
              onDone(fallback)
            }
          }
        }
      )
    } catch (t: Throwable) {
      synchronized(inFlight) { inFlight.remove(sessionId) }
      val fallback = localFallback(userText)
      if (fallback.isNotBlank()) {
        AiSessionStore.rename(context, sessionId, fallback)
        onDone(fallback)
      }
    }
  }

  /** 本地兜底：取用户第一句话的前 12 个字喵 */
  private fun localFallback(userText: String): String {
    val t = userText.trim().replace('\n', ' ').replace(Regex("\\s+"), " ")
    if (t.isBlank()) return ""
    return if (t.length > 12) t.take(12) + "…" else t
  }

  /** 把模型输出洗干净：去引号、去换行、限长喵 */
  private fun clean(raw: String): String {
    var t = raw.trim()
    // 去掉可能的「标题：」前缀喵
    for (p in listOf("标题：", "标题:", "Title:", "title:")) {
      if (t.startsWith(p)) t = t.removePrefix(p).trim()
    }
    // 去掉包着的引号/书名号喵
    t = t.trim('"', '\'', '「', '」', '《', '》', '“', '”', '‘', '’', ' ')
    // 只保留第一行喵
    t = t.lineSequence().firstOrNull()?.trim().orEmpty()
    // 去掉结尾标点喵
    t = t.trimEnd('。', '.', '！', '!', '？', '?', '，', ',')
    if (t.length > 16) t = t.take(16)
    return t
  }
}
