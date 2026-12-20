package com.offsec.nhterm.mcp

import android.content.Context
import android.util.Log
import com.offsec.nhterm.ai.AgentToolExecutor
import com.offsec.nhterm.ai.AgentToolRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

/**
 * 内嵌 MCP（Model Context Protocol）服务喵。
 *
 * 把 App 内置的全部能力（73 个工具 + 插件工具）通过标准 MCP 协议暴露出去，
 * 让外部应用 / 其它设备可以远程控制本终端，实现多端协作喵。
 *
 * 协议喵：
 *   POST /mcp  JSON-RPC 2.0
 *   - initialize          → 握手，返回 protocolVersion / capabilities / serverInfo
 *   - notifications/initialized → 客户端通知，返回 202
 *   - tools/list          → 返回全部工具（OpenAI function 格式）
 *   - tools/call          → 执行工具，返回 result.content
 *   - ping                → 心跳
 *
 * 鉴权喵：Authorization: Bearer <token>
 *
 * 实现喵：Android 没有 com.sun.net.httpserver，这里用 ServerSocket 手写轻量 HTTP，
 * 零第三方依赖，离线可编译喵。
 */
object McpServer {
  private const val TAG = "McpServer"

  @Volatile private var serverSocket: ServerSocket? = null
  @Volatile private var running = false
  private var pool = Executors.newCachedThreadPool()
  private var executor: AgentToolExecutor? = null
  private var expectedToken = ""
  private var bindHost = "127.0.0.1"
  private var bindPort = McpConfig.DEFAULT_PORT

  fun isRunning(): Boolean = running

  /** 启动服务喵 */
  @Synchronized
  fun start(context: Context): String {
    if (running) return "MCP 服务已在运行"
    bindPort = McpConfig.port(context)
    bindHost = if (McpConfig.allowRemote(context)) "0.0.0.0" else "127.0.0.1"
    expectedToken = McpConfig.token(context)
    executor = AgentToolExecutor(context.applicationContext) { false }

    return try {
      val ss = ServerSocket()
      ss.reuseAddress = true
      ss.bind(InetSocketAddress(bindHost, bindPort))
      serverSocket = ss
      running = true
      pool = Executors.newCachedThreadPool()
      pool.execute { acceptLoop(ss) }
      Log.i(TAG, "MCP server started on $bindHost:$bindPort")
      "MCP 服务已启动：$bindHost:$bindPort"
    } catch (t: Throwable) {
      Log.e(TAG, "start failed", t)
      "MCP 服务启动失败：${t.message}"
    }
  }

  /** 停止服务喵 */
  @Synchronized
  fun stop(): String {
    running = false
    runCatching { serverSocket?.close() }
    serverSocket = null
    executor = null
    pool.shutdownNow()
    Log.i(TAG, "MCP server stopped")
    return "MCP 服务已停止"
  }

  @Synchronized
  fun restart(context: Context): String {
    stop()
    return start(context)
  }

  private fun acceptLoop(ss: ServerSocket) {
    while (running && !ss.isClosed) {
      try {
        val client = ss.accept()
        pool.execute { handleClient(client) }
      } catch (t: Throwable) {
        if (!running) break
        Log.w(TAG, "accept error: ${t.message}")
      }
    }
  }

  private fun handleClient(socket: Socket) {
    try {
      socket.soTimeout = 15000
      val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
      // 读请求头喵
      val header = StringBuilder()
      var line: String?
      var contentLength = 0
      var firstLine = ""
      while (reader.readLine().also { line = it } != null) {
        val l = line ?: break
        if (header.isEmpty()) firstLine = l
        header.append(l).append("\r\n")
        if (l.isEmpty()) break
        if (l.startsWith("Content-Length:", true)) {
          contentLength = l.substringAfter(":").trim().toIntOrNull() ?: 0
        }
      }
      val parts = firstLine.split(" ")
      val method = parts.getOrNull(0) ?: ""
      val path = parts.getOrNull(1) ?: ""

      // 读 body 喵
      val bodyBuf = CharArray(contentLength)
      var read = 0
      while (read < contentLength) {
        val n = reader.read(bodyBuf, read, contentLength - read)
        if (n < 0) break
        read += n
      }
      val body = String(bodyBuf, 0, read)

      // 鉴权喵
      val authLine = header.lines().firstOrNull { it.startsWith("Authorization:", true) } ?: ""
      val auth = authLine.substringAfter(":").trim()

      if (method != "POST" || path != "/mcp") {
        respond(socket, 404, "{\"error\":\"not found\"}")
        return
      }
      if (auth != "Bearer $expectedToken") {
        respond(socket, 401, "{\"error\":\"unauthorized\"}")
        return
      }

      val req = runCatching { JSONObject(body) }.getOrElse {
        respond(socket, 400, err(-32700, "parse error")); return
      }
      val id = req.opt("id")
      val rpcMethod = req.optString("method", "")
      val params = req.optJSONObject("params") ?: JSONObject()

      // 通知类消息没有 id，按 MCP 规范返回 202 喵
      if (rpcMethod.startsWith("notifications/")) {
        respond(socket, 202, "")
        return
      }

      val result: JSONObject = when (rpcMethod) {
        "initialize" -> JSONObject()
          .put("protocolVersion", "2024-11-05")
          .put("capabilities", JSONObject().put("tools", JSONObject()))
          .put("serverInfo", JSONObject().put("name", "nhterm-mcp").put("version", "1.0.0"))
        "ping" -> JSONObject()
        "tools/list" -> JSONObject().put("tools", AgentToolRegistry.toOpenAiTools())
        "tools/call" -> callTool(params)
        else -> {
          respond(socket, 200, JSONObject()
            .put("jsonrpc", "2.0").put("id", id)
            .put("error", JSONObject().put("code", -32601).put("message", "method not found: $rpcMethod"))
            .toString())
          return
        }
      }
      respond(socket, 200, JSONObject()
        .put("jsonrpc", "2.0").put("id", id).put("result", result).toString())
    } catch (t: Throwable) {
      Log.e(TAG, "handle error", t)
      runCatching { respond(socket, 500, err(-32603, t.message ?: "internal error")) }
    } finally {
      runCatching { socket.close() }
    }
  }

  private fun callTool(params: JSONObject): JSONObject {
    val name = params.optString("name", "")
    if (name.isBlank()) return toolError("missing tool name")
    val rawArgs = params.opt("arguments")
    val argsJson = when (rawArgs) {
      null -> "{}"
      is JSONObject -> rawArgs.toString()
      is String -> rawArgs
      else -> "{}"
    }
    val out = runCatching { executor?.execute(name, argsJson) ?: "{\"error\":\"executor not ready\"}" }
      .getOrElse { "{\"error\":\"${it.message}\"}" }
    val parsed = runCatching { JSONObject(out) }.getOrNull()
    val isError = parsed != null && parsed.has("error")
    val text = if (isError) "错误：${parsed!!.optString("error")}" else out.take(8000)
    // MCP 规范：工具失败要标记 isError=true，客户端才能正确识别失败喵
    return JSONObject().put("content", JSONArray().put(JSONObject()
      .put("type", "text").put("text", text)))
      .put("isError", isError)
  }

  private fun toolError(msg: String): JSONObject = JSONObject()
    .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "错误：$msg")))
    .put("isError", true)

  private fun err(code: Int, msg: String): String = JSONObject()
    .put("jsonrpc", "2.0").put("id", JSONObject.NULL)
    .put("error", JSONObject().put("code", code).put("message", msg)).toString()

  private fun respond(socket: Socket, status: Int, text: String) {
    val body = text.toByteArray(StandardCharsets.UTF_8)
    val reason = when (status) { 200 -> "OK"; 202 -> "Accepted"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; else -> "Internal Server Error" }
    val os: OutputStream = socket.getOutputStream()
    os.write("HTTP/1.1 $status $reason\r\n".toByteArray(StandardCharsets.US_ASCII))
    os.write("Content-Type: application/json; charset=utf-8\r\n".toByteArray(StandardCharsets.US_ASCII))
    os.write("Access-Control-Allow-Origin: *\r\n".toByteArray(StandardCharsets.US_ASCII))
    os.write("Connection: close\r\n".toByteArray(StandardCharsets.US_ASCII))
    os.write("Content-Length: ${body.size}\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
    if (body.isNotEmpty()) os.write(body)
    os.flush()
  }
}
