package com.offsec.nhterm.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.offsec.nhterm.tools.ChrootManager
import com.offsec.nhterm.tools.GraphicTools
import com.offsec.nhterm.tools.KaliHistory
import com.offsec.nhterm.tools.KaliServices
import com.offsec.nhterm.tools.LocaleHelper
import com.offsec.nhterm.tools.NhScripts
import org.json.JSONObject
import java.io.File

/**
 * AI Agent 的工具执行器喵。
 *
 * 职责喵：
 *   把模型返回的 `{name, arguments}` 真正落到 App 的各个模块上，
 *   再把结果**压成一段短文本**喂回给模型喵。
 *
 * 设计原则喵：
 *   1. **永不抛异常** —— 任何失败都变成 `{"error": "..."}` 返回，
 *      否则一次工具失败就会中断整轮对话喵。
 *   2. **输出要短** —— 模型上下文有限，长输出必须截断，
 *      但要保留关键信息（行数、状态、前几条）喵。
 *   3. **危险操作留痕** —— 执行前记录到回调，方便 UI 展示喵。
 */
class AgentToolExecutor(
  private val context: Context,
  /** 打开页面用喵 */
  private val navigate: (String) -> Boolean,
) {

  /** 执行记录（给 UI 显示「正在做什么」）喵 */
  var onToolStart: ((String, String) -> Unit)? = null
  var onToolEnd: ((String, Boolean, String) -> Unit)? = null

  /**
   * 执行一个工具调用喵。
   *
   * @return 给模型看的 JSON 字符串喵
   */
  fun execute(name: String, argsJson: String): String {
    val args = runCatching { JSONObject(argsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
    onToolStart?.invoke(name, argsJson)
    val result = runCatching { dispatch(name, args) }
      .getOrElse { "{\"error\":\"工具执行异常: ${it.message?.take(160)}\"}" }
    onToolEnd?.invoke(name, !result.contains("\"error\""), result)
    return result
  }

  private fun dispatch(name: String, a: JSONObject): String {
    // ==================== MCP 服务喵 ====================
    when (name) {
      "mcp_status" -> {
        val m = com.offsec.nhterm.mcp.McpConfig
        m.init(context)
        return org.json.JSONObject()
          .put("running", com.offsec.nhterm.mcp.McpServer.isRunning())
          .put("endpoint", m.endpoint(context))
          .put("port", m.port(context))
          .put("enabled", m.enabled(context))
          .put("allow_remote", m.allowRemote(context))
          .put("token", m.token(context))
          .toString()
      }
      "mcp_control" -> {
        val action = a.optString("action", "status")
        return when (action) {
          "start" -> { com.offsec.nhterm.mcp.McpConfig.setEnabled(context, true); com.offsec.nhterm.mcp.McpService.start(context); "{\"ok\":true,\"action\":\"start\"}" }
          "stop" -> { com.offsec.nhterm.mcp.McpConfig.setEnabled(context, false); com.offsec.nhterm.mcp.McpService.stop(context); "{\"ok\":true,\"action\":\"stop\"}" }
          "restart" -> { com.offsec.nhterm.mcp.McpService.restart(context); "{\"ok\":true,\"action\":\"restart\"}" }
          else -> "{\"ok\":true,\"action\":\"status\",\"running\":${com.offsec.nhterm.mcp.McpServer.isRunning()}}"
        }
      }
      "mcp_config" -> {
        val m = com.offsec.nhterm.mcp.McpConfig
        m.init(context)
        if (a.has("port")) m.setPort(context, a.optInt("port", m.port(context)))
        if (a.has("allow_remote")) m.setAllowRemote(context, a.optBoolean("allow_remote"))
        val token = if (a.optBoolean("reset_token", false)) m.regenerateToken(context) else m.token(context)
        if (m.enabled(context)) com.offsec.nhterm.mcp.McpService.restart(context)
        return org.json.JSONObject()
          .put("ok", true).put("endpoint", m.endpoint(context)).put("token", token).toString()
      }
    }

    // ==================== 插件工具喵 ====================
    // 内置工具匹配不到时，先让插件系统试；这样插件不用改本文件喵
    val builtinNames = AgentToolRegistry.ALL.any { it.name == name }
    if (!builtinNames && com.offsec.nhterm.plugin.PluginManager.findTool(name) != null) {
      return com.offsec.nhterm.plugin.PluginManager.execute(name, a.toString())
    }

    return when (name) {

    // ==================== Kali 容器喵 ====================
    "chroot_status" -> {
      val items = ChrootManager.healthReport()
      val ok = items.all { it.healthy }
      buildString {
        append("{\"mounted\":").append(ChrootManager.isMounted())
        append(",\"all_healthy\":").append(ok)
        append(",\"items\":[")
        append(items.joinToString(",") { i ->
          "{\"name\":\"${i.name}\",\"mounted\":${i.mounted},\"healthy\":${i.healthy},\"detail\":\"${esc(i.detail)}\"}"
        })
        append("]}")
      }
    }

    "chroot_heal" -> {
      val (ok, items) = ChrootManager.healAll()
      "{\"success\":$ok,\"healthy_count\":${items.count { it.healthy}}," +
        "\"total\":${items.size},\"items\":\"" +
        esc(items.joinToString("; ") { "${it.name}=${if (it.healthy) "ok" else it.detail}" }) + "\"}"
    }

    "chroot_mount" -> {
      val (ok, msg) = ChrootManager.mount()
      "{\"success\":$ok,\"message\":\"${esc(msg)}\"}"
    }

    "chroot_unmount" -> {
      val (ok, msg) = ChrootManager.unmount()
      "{\"success\":$ok,\"message\":\"${esc(msg)}\"}"
    }

    // ==================== 服务喵 ====================
    "service_list" -> {
      val list = KaliServices.installed()
      "{\"services\":[" + list.joinToString(",") { s ->
        val st = KaliServices.state(s.name)
        "{\"name\":\"${s.name}\",\"label\":\"${esc(s.labelZh)}\"," +
          "\"running\":${st == KaliServices.State.RUNNING},\"port\":${s.port ?: 0}}"
      } + "]}"
    }

    "service_control" -> {
      val n = a.optString("name").trim()
      val act = a.optString("action", "start").trim()
      if (n.isEmpty()) return err("缺少 name 参数")
      if (act !in listOf("start", "stop", "restart")) return err("action 只能是 start/stop/restart")
      val (ok, msg) = KaliServices.control(n, act)
      "{\"success\":$ok,\"service\":\"$n\",\"action\":\"$act\",\"output\":\"${esc(msg.take(300))}\"}"
    }

    // ==================== 自定义服务与命令喵 ====================
    "service_custom_list" -> {
      val list = com.offsec.nhterm.tools.NhStore.loadServices(context)
      org.json.JSONObject().put("services", org.json.JSONArray().also { arr ->
        list.forEach { s ->
          arr.put(org.json.JSONObject()
            .put("id", s.id).put("name", s.name).put("description", s.description)
            .put("start", s.commandForStart).put("stop", s.commandForStop)
            .put("run_on_start", s.runOnChrootStart))
        }
      }).toString()
    }

    "service_custom_edit" -> {
      val list = com.offsec.nhterm.tools.NhStore.loadServices(context).toMutableList()
      val id = if (a.has("id")) a.optLong("id", 0L) else 0L
      val name = a.optString("name", "").trim()
      if (name.isEmpty()) return err("缺少 name")
      val existing = list.firstOrNull { it.id == id && id != 0L }
      if (existing != null) {
        existing.name = name
        existing.description = a.optString("description", existing.description)
        if (a.has("start")) existing.commandForStart = a.optString("start")
        if (a.has("stop")) existing.commandForStop = a.optString("stop")
        if (a.has("run_on_start")) existing.runOnChrootStart = a.optBoolean("run_on_start")
      } else {
        val newId = (list.maxOfOrNull { it.id } ?: 0L) + 1L
        list.add(com.offsec.nhterm.tools.KaliService(
          id = newId, name = name,
          description = a.optString("description", ""),
          commandForStart = a.optString("start", ""),
          commandForStop = a.optString("stop", ""),
          runOnChrootStart = a.optBoolean("run_on_start", false),
        ))
      }
      com.offsec.nhterm.tools.NhStore.saveServices(context, list)
      org.json.JSONObject().put("success", true).put("count", list.size).toString()
    }

    "service_custom_delete" -> {
      val id = a.optLong("id", 0L)
      val list = com.offsec.nhterm.tools.NhStore.loadServices(context).toMutableList()
      val removed = list.removeAll { it.id == id }
      com.offsec.nhterm.tools.NhStore.saveServices(context, list)
      org.json.JSONObject().put("success", removed).put("count", list.size).toString()
    }

    "command_list" -> {
      val list = com.offsec.nhterm.tools.NhStore.loadCommands(context)
      org.json.JSONObject().put("commands", org.json.JSONArray().also { arr ->
        list.forEach { c ->
          arr.put(org.json.JSONObject()
            .put("id", c.id).put("command", c.command).put("send_to", c.sendTo)
            .put("run_on_start", c.runOnChrootStart).put("as_root", c.execAsRoot))
        }
      }).toString()
    }

    "command_run" -> {
      val id = a.optLong("id", 0L)
      val c = com.offsec.nhterm.tools.NhStore.loadCommands(context).firstOrNull { it.id == id }
        ?: return err("没有这条命令 id=$id")
      val (ok, out) = com.offsec.nhterm.tools.NhRunner.runCommand(c)
      org.json.JSONObject().put("success", ok).put("output", out.trim().take(2000)).toString()
    }

    "command_edit" -> {
      val list = com.offsec.nhterm.tools.NhStore.loadCommands(context).toMutableList()
      val id = if (a.has("id")) a.optLong("id", 0L) else 0L
      val cmd = a.optString("command", "").trim()
      if (cmd.isEmpty()) return err("缺少 command")
      val existing = list.firstOrNull { it.id == id && id != 0L }
      if (existing != null) {
        existing.command = cmd
        if (a.has("send_to")) existing.sendTo = a.optString("send_to")
        if (a.has("run_on_start")) existing.runOnChrootStart = a.optBoolean("run_on_start")
        if (a.has("as_root")) existing.execAsRoot = a.optBoolean("as_root")
      } else {
        val newId = (list.maxOfOrNull { it.id } ?: 0L) + 1L
        list.add(com.offsec.nhterm.tools.CustomCommand(
          id = newId, command = cmd,
          sendTo = a.optString("send_to", "kali"),
          runOnChrootStart = a.optBoolean("run_on_start", false),
          execAsRoot = a.optBoolean("as_root", true),
        ))
      }
      com.offsec.nhterm.tools.NhStore.saveCommands(context, list)
      org.json.JSONObject().put("success", true).put("count", list.size).toString()
    }

    "command_delete" -> {
      val id = a.optLong("id", 0L)
      val list = com.offsec.nhterm.tools.NhStore.loadCommands(context).toMutableList()
      val removed = list.removeAll { it.id == id }
      com.offsec.nhterm.tools.NhStore.saveCommands(context, list)
      org.json.JSONObject().put("success", removed).put("count", list.size).toString()
    }

    // ==================== 终端会话喵 ====================
    "session_list" -> {
      // 会话信息由 AgentHost 注入喵
      AgentHostBridge.sessionsJson()
    }

    "session_new" -> {
      val type = a.optString("type", "kali")
      AgentHostBridge.newSession(type)
    }

    "shell_exec" -> {
      val cmd = a.optString("command").trim()
      if (cmd.isEmpty()) return err("缺少 command 参数")
      if (!ChrootManager.isMounted()) {
        return err("Kali chroot 未挂载，请先调 chroot_heal 或 chroot_mount")
      }
      val bb = busybox()
      val chroot = ChrootManager.CHROOT
      // 用 sh -c + 显式 PATH，避免 source /etc/profile 的噪声喵
      val wrapped = "$bb chroot $chroot /bin/sh -c " + shQuote("export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; $cmd")
      val (code, out) = NhScripts.suRaw(wrapped)
      val trimmed = out.trim()
      val clipped = if (trimmed.length > 4000) {
        trimmed.take(2000) + "\n…(已截断 " + (trimmed.length - 4000) + " 字符)…\n" +
          trimmed.takeLast(2000)
      } else trimmed
      "{\"exit_code\":$code,\"output\":\"${esc(clipped)}\"}"
    }

    // ==================== 工具库喵 ====================
    "toolkit_list" -> {
      val zh = LocaleHelper.current() != "en"
      "{\"tools\":[" + GraphicTools.TOOLS.joinToString(",") { t ->
        val fields = t.fields.joinToString("; ") { f ->
          when (f) {
            is GraphicTools.Field.Text -> "${f.key}(${f.labelZh})"
            is GraphicTools.Field.Select -> "${f.key}(${f.labelZh})=${f.options.joinToString("|")}"
            else -> ""
          }
        }
        "{\"id\":\"${t.id}\",\"name\":\"${esc(if (zh) t.nameZh else t.nameEn)}\"," +
          "\"desc\":\"${esc(if (zh) t.descZh else t.descEn)}\",\"fields\":\"${esc(fields)}\"}"
      } + "]}"
    }

    "toolkit_run" -> {
      val id = a.optString("tool_id").trim()
      val tool = GraphicTools.TOOLS.firstOrNull { it.id == id } ?: return err("没有这个工具: $id")
      val argObj = runCatching {
        JSONObject(a.optString("args_json", "{}").ifBlank { "{}" })
      }.getOrDefault(JSONObject())
      val values = HashMap<String, String>()
      argObj.keys().forEach { k -> values[k] = argObj.optString(k) }
      // 校验必填喵
      val missing = tool.fields.filter { f ->
        val key = when (f) {
          is GraphicTools.Field.Text -> f.key
          is GraphicTools.Field.Select -> f.key
          else -> ""
        }
        key.isNotEmpty() && values[key].isNullOrBlank()
      }
      if (missing.isNotEmpty()) {
        return err("缺少必填参数: " + missing.joinToString(",") {
          when (it) {
            is GraphicTools.Field.Text -> it.key
            is GraphicTools.Field.Select -> it.key
            else -> "?"
          }
        })
      }
      val command = tool.commandTemplate(values)
      if (!ChrootManager.isMounted()) return err("Kali chroot 未挂载")
      val bb = busybox()
      val (code, out) = NhScripts.suRaw(
        "$bb chroot ${ChrootManager.CHROOT} /bin/sh -c " + shQuote("export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; $command")
      )
      "{\"exit_code\":$code,\"tool\":\"$id\",\"command\":\"${esc(command.take(300))}\"," +
        "\"output\":\"${esc(out.trim().take(3000))}\"}"
    }

    "toolkit_favourite" -> {
      val action = a.optString("action", "list")
      val name = a.optString("name", "").trim()
      val repo = com.offsec.nhterm.tools.ToolRepository
      repo.init(context)
      when (action) {
        "list" -> org.json.JSONObject()
          .put("favourites", org.json.JSONArray(repo.favourites().toList()))
          .put("recent", org.json.JSONArray(repo.recent().toList()))
          .toString()
        "recent" -> org.json.JSONObject()
          .put("recent", org.json.JSONArray(repo.recent().toList()))
          .toString()
        "add", "remove" -> {
          if (name.isEmpty()) return err("缺少 name")
          val now = repo.isFavourite(name)
          val want = action == "add"
          val ok = if (now == want) true else repo.toggleFavourite(name)
          org.json.JSONObject().put("success", ok).put("name", name).put("favourite", want).toString()
        }
        else -> err("action 只能是 list/add/remove/recent")
      }
    }

    "rrecv_control" -> {
      val action = a.optString("action", "status")
      val port = a.optInt("port", 4444).coerceIn(1, 65535)
      when (action) {
        "status" -> org.json.JSONObject()
          .put("deployed", com.offsec.nhterm.tools.RrecvManager.isDeployed())
          .put("running", com.offsec.nhterm.tools.RrecvManager.isRunning(port))
          .put("port", port)
          .put("log", esc(com.offsec.nhterm.tools.RrecvManager.readLog().take(1000)))
          .toString()
        "start" -> {
          val (ok, msg) = com.offsec.nhterm.tools.RrecvManager.start(port)
          org.json.JSONObject().put("success", ok).put("message", esc(msg)).toString()
        }
        "stop" -> {
          val (ok, msg) = com.offsec.nhterm.tools.RrecvManager.stop(port)
          org.json.JSONObject().put("success", ok).put("message", esc(msg)).toString()
        }
        "payload" -> {
          val host = a.optString("host", "").trim()
          if (host.isEmpty()) return err("缺少 host")
          val style = a.optString("style", "bash")
          org.json.JSONObject().put("payload",
            com.offsec.nhterm.tools.RrecvManager.buildPayload(host, port.toString(), style)).toString()
        }
        else -> err("action 只能是 start/stop/status/payload")
      }
    }

    "history_search" -> {
      val q = a.optString("query").trim()
      val all = KaliHistory.load()
      val hits = if (q.isEmpty()) all.takeLast(30)
      else all.asReversed().filter { it.contains(q, ignoreCase = true) }.take(30)
      "{\"count\":${hits.size},\"commands\":[" +
        hits.joinToString(",") { "\"${esc(it.take(300))}\"" } + "]}"
    }

    // ==================== 文件喵 ====================
    "fs_list" -> {
      val path = a.optString("path", "/root").ifBlank { "/root" }
      val dir = resolveChrootPath(path)
      if (!dir.isDirectory) return err("不是目录或不存在: $path")
      val entries = dir.listFiles()?.sortedBy { it.name } ?: emptyList()
      val show = entries.take(200)
      "{\"path\":\"${esc(path)}\",\"count\":${entries.size},\"entries\":[" +
        show.joinToString(",") { f ->
          "{\"name\":\"${esc(f.name)}\",\"dir\":${f.isDirectory}," +
            "\"size\":${if (f.isFile) f.length() else 0}}"
        } + "]}"
    }

    "fs_read" -> {
      val path = a.optString("path").trim()
      if (path.isEmpty()) return err("缺少 path")
      val f = resolveChrootPath(path)
      if (!f.isFile) return err("不是文件或不存在: $path")
      val max = a.optInt("max_chars", 8000).coerceIn(200, 20000)
      val size = f.length()
      if (size > 4L * 1024 * 1024) return err("文件太大（${size / 1024}KB），请用 shell_exec 配合 head/tail 读")
      val text = runCatching { f.readText() }.getOrElse { return err("读取失败: ${it.message}") }
      val body = if (text.length > max) text.take(max) + "\n…(已截断)" else text
      "{\"path\":\"${esc(path)}\",\"size\":$size,\"content\":\"${esc(body)}\"}"
    }

    "fs_write" -> {
      val path = a.optString("path").trim()
      val content = a.optString("content")
      if (path.isEmpty()) return err("缺少 path")
      val f = resolveChrootPath(path)
      runCatching {
        f.parentFile?.mkdirs()
        f.writeText(content)
      }.getOrElse { return err("写入失败: ${it.message}") }
      "{\"success\":true,\"path\":\"${esc(path)}\",\"bytes\":${content.toByteArray().size}}"
    }

    // ==================== 导航喵 ====================
    "nav_list" -> "{\"pages\":\"" + esc(AgentNav.describe()) + "\"}"

    "open_page" -> {
      val key = a.optString("page").trim()
      val page = AgentNav.find(key) ?: return err("没有这个页面: $key（用 nav_list 查可用值）")
      val ok = navigate(page.className)
      "{\"success\":$ok,\"page\":\"${page.key}\",\"label\":\"${esc(page.labelZh)}\"}"
    }

    // ==================== 硬件喵 ====================
    "hw_status" -> hardwareStatus()

    "nfc_read" -> {
      val ok = navigate("com.offsec.nhterm.dolphy.nfc.NfcToolsActivity")
      "{\"success\":$ok,\"hint\":\"已打开 NFC 工具页，请把卡片贴到手机背面\"}"
    }

    "ir_send" -> {
      val freq = a.optInt("frequency", 38000)
      val pattern = a.optString("pattern").trim()
      if (pattern.isEmpty()) return err("缺少 pattern")
      val nums = pattern.split(",").mapNotNull { it.trim().toIntOrNull() }
      if (nums.isEmpty()) return err("pattern 必须是逗号分隔的整数")
      val ok = runCatching {
        val m = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? android.hardware.ConsumerIrManager
          ?: return err("这台设备没有红外发射器")
        if (!m.hasIrEmitter()) return err("这台设备没有红外发射器")
        m.transmit(freq, nums.toIntArray())
        true
      }.getOrElse { return err("红外发送失败: ${it.message}") }
      "{\"success\":$ok,\"frequency\":$freq,\"pulses\":${nums.size}}"
    }

    // ==================== 系统喵 ====================
    "sys_info" -> {
      val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
      "{\"app_version\":\"${pkg.versionName}\"," +
        "\"android\":\"${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\"," +
        "\"abi\":\"${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}\"," +
        "\"device\":\"${Build.MANUFACTURER} ${Build.MODEL}\"," +
        "\"root\":${ChrootManager.hasRoot()}," +
        "\"chroot\":\"${esc(ChrootManager.CHROOT)}\"," +
        "\"mounted\":${ChrootManager.isMounted()}," +
        "\"lang\":\"${LocaleHelper.current()}\"}"
    }

    "ai_settings" -> {
      val ok = navigate("com.offsec.nhterm.ai.AiSettingsActivity")
      "{\"success\":$ok,\"hint\":\"已打开 AI 设置页\"}"
    }

    // ==================== 外观与设置喵 ====================
    "appearance_get" -> {
      org.json.JSONObject()
        .put("theme", com.offsec.nhterm.tools.ThemeManager.mode())
        .put("alpha", com.offsec.nhterm.tools.PanelAppearance.alpha())
        .put("icon_dp", com.offsec.nhterm.tools.PanelAppearance.iconDp())
        .put("item_height", com.offsec.nhterm.tools.PanelAppearance.itemHeightDp())
        .put("text_size", com.offsec.nhterm.tools.PanelAppearance.textSizeSp())
        .put("lang", com.offsec.nhterm.tools.LocaleHelper.current())
        .toString()
    }

    "appearance_set" -> {
      val changed = org.json.JSONArray()
      if (a.has("alpha")) {
        val v = a.optInt("alpha").coerceIn(
          com.offsec.nhterm.tools.PanelAppearance.ALPHA_MIN,
          com.offsec.nhterm.tools.PanelAppearance.ALPHA_MAX)
        com.offsec.nhterm.tools.PanelAppearance.setAlpha(v)
        changed.put("alpha=$v")
      }
      if (a.has("icon_dp")) {
        val v = a.optInt("icon_dp").coerceIn(
          com.offsec.nhterm.tools.PanelAppearance.ICON_MIN,
          com.offsec.nhterm.tools.PanelAppearance.ICON_MAX)
        com.offsec.nhterm.tools.PanelAppearance.setIconDp(v)
        changed.put("icon_dp=$v")
      }
      if (a.has("item_height")) {
        val v = a.optInt("item_height").coerceIn(
          com.offsec.nhterm.tools.PanelAppearance.HEIGHT_MIN,
          com.offsec.nhterm.tools.PanelAppearance.HEIGHT_MAX)
        com.offsec.nhterm.tools.PanelAppearance.setItemHeightDp(v)
        changed.put("item_height=$v")
      }
      if (a.has("text_size")) {
        val v = a.optInt("text_size").coerceIn(
          com.offsec.nhterm.tools.PanelAppearance.TEXT_MIN,
          com.offsec.nhterm.tools.PanelAppearance.TEXT_MAX)
        com.offsec.nhterm.tools.PanelAppearance.setTextSizeSp(v)
        changed.put("text_size=$v")
      }
      if (a.has("theme")) {
        val t = a.optString("theme", "glass")
        com.offsec.nhterm.tools.ThemeManager.set(
          if (t == "classic") com.offsec.nhterm.tools.ThemeManager.CLASSIC
          else com.offsec.nhterm.tools.ThemeManager.GLASS)
        changed.put("theme=$t")
      }
      if (a.has("lang")) {
        val l = a.optString("lang", "zh")
        com.offsec.nhterm.tools.LocaleHelper.applyLocale(if (l == "en") "en" else "zh")
        changed.put("lang=$l")
      }
      AgentHostBridge.requestRecreate()
      org.json.JSONObject()
        .put("success", changed.length() > 0)
        .put("changed", changed)
        .put("note", if (changed.length() == 0) "没有传任何参数" else "已生效，界面会重建")
        .toString()
    }

    "appearance_reset" -> {
      com.offsec.nhterm.tools.PanelAppearance.reset()
      AgentHostBridge.requestRecreate()
      org.json.JSONObject().put("success", true).put("note", "外观已恢复默认").toString()
    }

    // ==================== 任意设置读写喵 ====================
    "settings_get" -> {
      val key = a.optString("key", "").trim()
      if (key.isEmpty()) {
        org.json.JSONObject().put("settings", AppSettings.getAll(context)).toString()
      } else {
        // API 密钥永不回显喵
        if (key == "api_key") {
          org.json.JSONObject().put("key", "api_key")
            .put("set", AiConfig.apiKey(context).isNotBlank())
            .put("note", "密钥不回显，用 ai_api_key_set 修改").toString()
        } else {
          val v = AppSettings.get(context, key)
          org.json.JSONObject().put("key", key).put("value", v).toString()
        }
      }
    }

    "settings_schema" -> {
      val arr = AppSettings.specJson()
      // 附上每项当前值，模型不用再查一遍喵
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        o.put("current", AppSettings.get(context, o.optString("key")))
      }
      org.json.JSONObject()
        .put("count", arr.length())
        .put("settings", arr)
        .put("note", "改设置: settings_set(key, value)；布尔用 true/false，枚举用 choices 里的值")
        .toString()
    }

    "settings_set" -> {
      val key = a.optString("key", "").trim()
      if (key.isEmpty()) return err("缺少 key")
      val value = if (a.has("value")) a.opt("value").toString() else return err("缺少 value")
      if (key == "api_key") {
        // 走专用工具，避免密钥被回显喵
        if (value.isBlank()) return err("密钥不能为空")
        AiConfig.setApiKey(context, value)
        return org.json.JSONObject().put("success", true).put("key", "api_key")
          .put("note", "密钥已更新（不回显）").toString()
      }
      val r = AppSettings.set(context, key, value)
      if (r != "ok") return err(r)
      AgentHostBridge.requestRecreate()
      org.json.JSONObject().put("success", true).put("key", key).put("value", value)
        .put("note", "已写入，界面会重建生效").toString()
    }

    "settings_reset" -> {
      AppSettings.resetAll(context)
      AgentHostBridge.requestRecreate()
      org.json.JSONObject().put("success", true)
        .put("note", "终端偏好 + 外观 + 背景已恢复默认").toString()
    }

    "ai_config_set" -> {
      val changed = org.json.JSONArray()
      val presetId = a.optString("preset", "").trim()
      if (presetId.isNotEmpty()) {
        val preset = AiConfig.PRESETS.firstOrNull { it.id == presetId }
          ?: return err("没有这个预设: $presetId（可选 whitegavin/openai/deepseek/custom）")
        AiConfig.applyPreset(context, preset)
        changed.put("preset=$presetId")
      }
      if (a.has("base_url")) {
        val v = a.optString("base_url").trim()
        if (v.isEmpty()) return err("base_url 不能为空")
        AiConfig.setBaseUrl(context, v); changed.put("base_url=$v")
      }
      if (a.has("model")) {
        val v = a.optString("model").trim()
        if (v.isEmpty()) return err("model 不能为空")
        AiConfig.setModel(context, v); changed.put("model=$v")
      }
      if (a.has("bubble_enabled")) {
        val b = a.optBoolean("bubble_enabled", true)
        AiConfig.setBubbleEnabled(context, b); changed.put("bubble_enabled=$b")
      }
      if (a.has("agent_enabled")) {
        val b = a.optBoolean("agent_enabled", true)
        AiConfig.setAgentEnabled(context, b); changed.put("agent_enabled=$b")
      }
      if (a.has("confirm_dangerous")) {
        val b = a.optBoolean("confirm_dangerous", true)
        AiConfig.setConfirmDangerous(context, b); changed.put("confirm_dangerous=$b")
      }
      org.json.JSONObject().put("success", changed.length() > 0).put("changed", changed)
        .put("note", if (changed.length() == 0) "没有传任何参数" else "已生效").toString()
    }

    "ai_api_key_set" -> {
      val key = a.optString("key", "").trim()
      if (key.isEmpty()) return err("缺少 key")
      AiConfig.setApiKey(context, key)
      org.json.JSONObject().put("success", true).put("note", "密钥已更新（不回显）").toString()
    }

    "theme_toggle" -> {
      val mode = com.offsec.nhterm.tools.ThemeManager.toggle()
      AgentHostBridge.requestRecreate()
      org.json.JSONObject().put("success", true).put("theme", mode).toString()
    }

    "lang_toggle" -> {
      val lang = com.offsec.nhterm.tools.LocaleHelper.toggle(context)
      AgentHostBridge.requestRecreate()
      org.json.JSONObject().put("success", true).put("lang", lang).toString()
    }

    "color_scheme_list" -> {
      AgentHostBridge.colorSchemesJson()
    }

    "color_scheme_apply" -> {
      val name = a.optString("name").trim()
      if (name.isEmpty()) return err("缺少 name")
      val ok = AgentHostBridge.applyColorScheme(name)
      org.json.JSONObject().put("success", ok).put("name", name).toString()
    }

    "font_size_set" -> {
      val size = a.optInt("size", 14).coerceIn(8, 32)
      val ok = AgentHostBridge.setFontSize(size)
      org.json.JSONObject().put("success", ok).put("size", size).toString()
    }

    // ==================== AI 会话喵 ====================
    "ai_session_list" -> {
      val list = AiSessionStore.list(context)
      val arr = org.json.JSONArray()
      for (m in list) {
        arr.put(
          org.json.JSONObject()
            .put("id", m["id"]?.toString() ?: "")
            .put("title", m["title"]?.toString() ?: "")
            .put("messages", m["messages"] ?: 0)
        )
      }
      org.json.JSONObject().put("sessions", arr).toString()
    }

    // ==================== chroot 备份/查找喵 ====================
    "chroot_backup" -> {
      val dest = "/sdcard/kali-backup-" + System.currentTimeMillis() / 1000 + ".tar.xz"
      val bb = busybox()
      val shellCmd = "tar -cJpf $dest --exclude=./proc --exclude=./sys --exclude=./dev . 2>&1"
      val (code, out) = NhScripts.suRaw(chrootCmd(shellCmd))
      org.json.JSONObject()
        .put("success", code == 0)
        .put("path", dest)
        .put("output", out.trim().take(300))
        .toString()
    }

    "chroot_find" -> {
      val found = ArrayList<String>()
      runCatching {
        val root = java.io.File("/data/local/nhsystem")
        if (root.isDirectory) {
          root.listFiles()?.forEach { d ->
            if (java.io.File(d, "bin/bash").exists()) found.add(d.absolutePath)
          }
        }
      }
      val arr = org.json.JSONArray()
      found.forEach { arr.put(it) }
      org.json.JSONObject().put("chroots", arr).toString()
    }

    // ==================== 进程与网络喵 ====================
    "ps_list" -> {
      val limit = a.optInt("limit", 20).coerceIn(1, 100)
      val shellCmd = "ps -eo pid,user,pcpu,pmem,comm --sort=-pcpu | head -n $limit"
      val (_, out) = NhScripts.suRaw(
        chrootCmd(shellCmd))
      org.json.JSONObject().put("output", out.trim().take(4000)).toString()
    }

    "net_connections" -> {
      val (_, out) = NhScripts.suRaw(
        chrootCmd("ss -tunap 2>/dev/null || netstat -tunap 2>/dev/null"))
      org.json.JSONObject().put("output", out.trim().take(4000)).toString()
    }

    "net_ping" -> {
      val host = a.optString("host").trim()
      if (host.isEmpty()) return err("缺少 host")
      val count = a.optInt("count", 3).coerceIn(1, 10)
      val (_, out) = NhScripts.suRaw("${busybox()} ping -c $count -W 2 " + shQuote(host))
      org.json.JSONObject().put("host", host).put("output", out.trim().take(2000)).toString()
    }

    "net_request" -> {
      val url = a.optString("url").trim()
      if (url.isEmpty()) return err("缺少 url")
      val method = a.optString("method", "GET").uppercase()
      val (code, out) = NhScripts.suRaw(
        "${busybox()} curl -sS -L -m 30 -X $method " + shQuote(url))
      org.json.JSONObject().put("status", code).put("output", out.trim().take(4000)).toString()
    }

    // ==================== 系统操作喵 ====================
    "sys_reboot" -> {
      NhScripts.suRaw("pkill -f 'chroot ${ChrootManager.CHROOT}' 2>/dev/null; true")
      val ok = ChrootManager.healAll().first
      org.json.JSONObject().put("success", ok).put("message", "环境已重启").toString()
    }

    "clipboard_read" -> {
      val text = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val clip = cm?.primaryClip
        if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.toString() ?: "" else ""
      }.getOrDefault("")
      org.json.JSONObject().put("text", text.take(4000)).toString()
    }

    "clipboard_write" -> {
      val text = a.optString("text")
      val ok = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("AI", text))
        cm != null
      }.getOrDefault(false)
      org.json.JSONObject().put("success", ok).put("length", text.length).toString()
    }

    "speak" -> {
      val text = a.optString("text")
      if (text.isBlank()) return err("缺少 text")
      val ok = runCatching { AgentSpeech.speak(context, text) }.getOrDefault(false)
      org.json.JSONObject().put("success", ok).toString()
    }

    "notify" -> {
      val title = a.optString("title", "AI Agent")
      val msg = a.optString("message")
      val ok = AgentNotifications.post(context, title, msg)
      org.json.JSONObject().put("success", ok).toString()
    }

    "share_text" -> {
      val text = a.optString("text")
      val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      runCatching {
        context.startActivity(Intent.createChooser(intent, "分享").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
      }
      org.json.JSONObject().put("success", true).toString()
    }

    "open_url" -> {
      val url = a.optString("url").trim()
      if (!url.startsWith("http://") && !url.startsWith("https://")) {
        return err("URL 必须以 http:// 或 https:// 开头")
      }
      val ok = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        true
      }.getOrDefault(false)
      org.json.JSONObject().put("success", ok).put("url", url).toString()
    }

    // ==================== 文件增强喵 ====================
    "fs_copy", "fs_move", "fs_delete" -> {
      val from = a.optString("from", "").ifBlank { a.optString("path", "") }
      val to = a.optString("to", "")
      val src = resolveChrootPath(from)
      when (name) {
        "fs_copy" -> {
          if (to.isBlank()) return err("缺少 to")
          val dst = resolveChrootPath(to)
          if (!src.isFile) return err("源文件不存在: $from")
          runCatching {
            dst.parentFile?.mkdirs()
            src.copyTo(dst, overwrite = true)
          }.getOrElse { return err("复制失败: ${it.message}") }
          org.json.JSONObject().put("success", true).put("to", to).toString()
        }
        "fs_move" -> {
          if (to.isBlank()) return err("缺少 to")
          val dst = resolveChrootPath(to)
          if (!src.exists()) return err("源不存在: $from")
          runCatching {
            dst.parentFile?.mkdirs()
            if (!src.renameTo(dst)) {
              src.copyTo(dst, overwrite = true)
              src.deleteRecursively()
            }
          }.getOrElse { return err("移动失败: ${it.message}") }
          org.json.JSONObject().put("success", true).put("to", to).toString()
        }
        else -> {
          if (!src.exists()) return err("不存在: $from")
          val ok = runCatching { src.deleteRecursively() }.getOrDefault(false)
          org.json.JSONObject().put("success", ok).put("path", from).toString()
        }
      }
    }

    "fs_search" -> {
      val q = a.optString("query").trim()
      if (q.isEmpty()) return err("缺少 query")
      val dir = resolveChrootPath(a.optString("dir", "/root"))
      if (!dir.isDirectory) return err("不是目录")
      val hits = ArrayList<String>()
      fun walk(d: java.io.File, depth: Int) {
        if (depth > 6 || hits.size >= 100) return
        runCatching {
          d.listFiles()?.forEach { f ->
            if (f.name.contains(q, ignoreCase = true)) {
              hits.add(f.absolutePath.removePrefix(ChrootManager.CHROOT))
            }
            if (f.isDirectory && f.name !in listOf("proc", "sys", "dev", "node_modules")) {
              walk(f, depth + 1)
            }
          }
        }
      }
      walk(dir, 0)
      val arr = org.json.JSONArray()
      hits.forEach { arr.put(it) }
      org.json.JSONObject().put("count", hits.size).put("files", arr).toString()
    }

    // ==================== 设备状态喵 ====================
    "device_status" -> {
      val bm = context.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
      val level = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
      val charging = bm?.isCharging == true
      val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
      val mem = android.app.ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
      val stat = android.os.StatFs("/data")
      val freeGb = stat.availableBytes / (1024.0 * 1024 * 1024)
      org.json.JSONObject()
        .put("battery", level)
        .put("charging", charging)
        .put("mem_available_mb", mem.availMem / (1024 * 1024))
        .put("mem_low", mem.lowMemory)
        .put("free_gb", String.format("%.1f", freeGb))
        .toString()
    }

    // ==================== 文件扩展喵 ====================
    "fs_append" -> {
      val path = a.optString("path").trim()
      val content = a.optString("content")
      if (path.isEmpty()) return err("缺少 path")
      val f = resolveChrootPath(path)
      runCatching {
        f.parentFile?.mkdirs()
        f.appendText(content)
      }.getOrElse { return err("追加失败: ${it.message}") }
      org.json.JSONObject().put("success", true)
        .put("path", path).put("appended", content.length).toString()
    }

    "fs_mkdir" -> {
      val path = a.optString("path").trim()
      if (path.isEmpty()) return err("缺少 path")
      val ok = runCatching { resolveChrootPath(path).mkdirs() }.getOrDefault(false)
      org.json.JSONObject().put("success", ok).put("path", path).toString()
    }

    "fs_stat" -> {
      val path = a.optString("path").trim()
      if (path.isEmpty()) return err("缺少 path")
      val f = resolveChrootPath(path)
      if (!f.exists()) return err("不存在: $path")
      org.json.JSONObject()
        .put("path", path)
        .put("exists", true)
        .put("is_dir", f.isDirectory)
        .put("size", f.length())
        .put("mtime", f.lastModified())
        .put("readable", f.canRead())
        .put("writable", f.canWrite())
        .put("executable", f.canExecute())
        .toString()
    }

    "fs_chmod" -> {
      val path = a.optString("path").trim()
      val mode = a.optString("mode", "644").trim()
      if (path.isEmpty()) return err("缺少 path")
      val (code, out) = NhScripts.suRaw(
        chrootCmd("chmod $mode " + shQuote(path)))
      org.json.JSONObject().put("success", code == 0).put("output", out.trim().take(200)).toString()
    }

    // ==================== 硬件模块页面联动喵 ====================
    "bt_scan" -> {
      val ok = navigate("com.offsec.nhterm.dolphy.bt.BleScanActivity")
      org.json.JSONObject().put("success", ok).put("hint", "已打开蓝牙扫描页").toString()
    }

    "ir_library_search" -> {
      val q = a.optString("query").trim()
      val ok = navigate("com.offsec.nhterm.dolphy.ir.IrLibraryActivity")
      org.json.JSONObject().put("success", ok)
        .put("query", q)
        .put("hint", "已打开红外码库，请在页面里搜索「$q」").toString()
    }

    "lan_scan" -> {
      val target = a.optString("target", "").trim()
      val ok = navigate("com.offsec.nhterm.dolphy.net.LanScanActivity")
      org.json.JSONObject().put("success", ok)
        .put("target", target)
        .put("hint", "已打开局域网扫描页").toString()
    }

    "nfc_write" -> {
      val ok = navigate("com.offsec.nhterm.dolphy.nfc.NfcWriteActivity")
      org.json.JSONObject().put("success", ok).put("hint", "已打开 NFC 写卡页").toString()
    }

    "qr_generate" -> {
      val content = a.optString("content", "")
      val ok = navigate("com.offsec.nhterm.dolphy.qr.QrToolsActivity")
      org.json.JSONObject().put("success", ok)
        .put("content", content)
        .put("hint", "已打开二维码工具页").toString()
    }

    else -> err("未知工具: $name")
  } }

  // ==================== 辅助喵 ====================

  /** 硬件能力探测喵 */
  private fun hardwareStatus(): String {
    val ir = runCatching {
      val m = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? android.hardware.ConsumerIrManager
      m?.hasIrEmitter() == true
    }.getOrDefault(false)

    val nfc = runCatching {
      val m = context.getSystemService(Context.NFC_SERVICE) as? android.nfc.NfcManager
      m?.defaultAdapter != null
    }.getOrDefault(false)

    val nfcOn = runCatching {
      val m = context.getSystemService(Context.NFC_SERVICE) as? android.nfc.NfcManager
      m?.defaultAdapter?.isEnabled == true
    }.getOrDefault(false)

    val bt = runCatching {
      val m = context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
      m?.adapter != null
    }.getOrDefault(false)

    val btOn = runCatching {
      val m = context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
      m?.adapter?.isEnabled == true
    }.getOrDefault(false)

    val wifi = runCatching {
      val m = context.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
      m?.isWifiEnabled == true
    }.getOrDefault(false)

    return "{\"ir_emitter\":$ir,\"nfc_available\":$nfc,\"nfc_enabled\":$nfcOn," +
      "\"bluetooth_available\":$bt,\"bluetooth_enabled\":$btOn,\"wifi_enabled\":$wifi}"
  }

  /** 把 chroot 相对路径解析成真实 File 喵 */
  private fun resolveChrootPath(path: String): File {
    val clean = path.trim().trimStart('/')
    // 防目录穿越喵
    val safe = clean.split('/').filter { it.isNotEmpty() && it != ".." }.joinToString("/")
    return File(ChrootManager.CHROOT, safe)
  }

  /** 找 busybox 喵 */
  private fun busybox(): String {
    val candidates = listOf(
      "/data/adb/ksu/bin/busybox_nh",
      "/data/adb/ksu/bin/busybox",
      "/data/adb/magisk/busybox",
      "/system/xbin/busybox",
    )
    return candidates.firstOrNull { File(it).exists() } ?: "busybox"
  }

  /** shell 单引号转义喵 */
  private fun shQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

  /**
   * 在 chroot 里干净执行命令喵。
   * sh -lc 是 login shell，会 source /etc/profile —— 本机 Kali 的 profile
   * 在 PATH 就绪前调用 id / 用 [ 比较数字，冒出 id: not found 噪声喵。
   * 改用 sh -c + 显式 export PATH，与 KaliServices / GraphicTools 一致喵。
   */
  private fun chrootCmd(cmd: String): String {
    val withPath = "export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; $cmd"
    return "${busybox()} chroot ${ChrootManager.CHROOT} /bin/sh -c " + shQuote(withPath)
  }

  /** JSON 字符串转义喵 */
  private fun esc(s: String): String = buildString {
    for (c in s) {
      when (c) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> if (c.code < 0x20) append(' ') else append(c)
      }
    }
  }

  /** 统一错误返回喵 */
  private fun err(msg: String) = "{\"error\":\"${esc(msg)}\"}"
}

/**
 * 会话/页面相关的宿主桥接喵。
 *
 * 为什么要这层喵：
 *   工具执行器不该直接依赖 Activity（会泄漏 Context），
 *   但「新建会话」这种事只有 Activity 能做喵。
 *   所以用一个可替换的桥：Activity 在 onResume 时注册自己，
 *   onPause 时注销，工具层只管调喵。
 */
object AgentHostBridge {
  /** 由 NeoTermActivity 注入喵 */
  var sessionLister: (() -> String)? = null
  var sessionCreator: ((String) -> String)? = null

  /** 让当前 Activity 重建，应用外观/语言变更喵 */
  var recreator: (() -> Unit)? = null
  /** 列配色方案喵 */
  var colorSchemeLister: (() -> String)? = null
  /** 应用配色方案喵 */
  var colorSchemeApplier: ((String) -> Boolean)? = null
  /** 设置终端字号喵 */
  var fontSizeSetter: ((Int) -> Boolean)? = null

  fun sessionsJson(): String =
    sessionLister?.invoke() ?: "{\"sessions\":[],\"note\":\"当前没有终端页面在前台\"}"

  fun newSession(type: String): String =
    sessionCreator?.invoke(type) ?: "{\"error\":\"终端页面不在前台，无法新建会话\"}"

  fun requestRecreate() {
    recreator?.invoke()
  }

  fun colorSchemesJson(): String =
    colorSchemeLister?.invoke() ?: "{\"schemes\":[],\"note\":\"终端页面不在前台\"}"

  fun applyColorScheme(name: String): Boolean =
    colorSchemeApplier?.invoke(name) ?: false

  fun setFontSize(size: Int): Boolean =
    fontSizeSetter?.invoke(size) ?: false
}
