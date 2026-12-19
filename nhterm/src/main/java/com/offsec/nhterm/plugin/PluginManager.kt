package com.offsec.nhterm.plugin

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import dalvik.system.DexClassLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 插件加载中心喵。
 *
 * 让第三方开发者**不用改 App 源码**就能给 Agent 增加工具喵：
 *   1. 写一个 jar（入口类按 [PluginApi] 约定实现 onLoad/execute/onUnload）
 *   2. 连同 plugin.json 放进 `filesDir/plugins/<插件 id>/`
 *   3. 在 AI 设置里启用，工具立刻出现在 Agent 的工具表里喵
 *
 * 支持两种 action 喵：
 *   - `dex`      ：调用插件入口类的 execute(action, argsJson) 喵
 *   - `shell`    ：直接执行一条 shell 命令（无代码插件，用 {arg} 占位替换参数）喵
 *
 * 加载流程喵：
 *   scan() → 解析 plugin.json → 校验字段 → 建 DexClassLoader → 反射入口类
 *   → onLoad(appContext) → 工具并入 AgentToolRegistry → 模型可调用喵
 *
 * 稳定性喵：
 *   - 任何插件崩溃都被 catch 住，返回 {"error":...}，绝不带崩主 App 喵
 *   - 禁用/卸载回调 onUnload，并释放 classloader 引用喵
 *   - 插件 jar 只从 App 私有目录加载，不读外部存储喵
 */
object PluginManager {

  private const val TAG = "PluginManager"
  private const val PREF = "nhterm_plugins"
  private const val KEY_ENABLED = "enabled"
  private const val KEY_DISABLED = "disabled"

  private var ctx: Context? = null
  private var prefs: SharedPreferences? = null

  /** 插件根目录喵 */
  fun dir(context: Context): File =
    File(context.filesDir, "plugins").also { it.mkdirs() }

  fun init(context: Context) {
    ctx = context.applicationContext
    prefs = ctx!!.getSharedPreferences(PREF, Context.MODE_PRIVATE)
  }

  // ==================== 数据模型喵 ====================

  /** 插件里声明的一个工具喵 */
  data class ToolSpec(
    val name: String,
    val description: String,
    val params: List<ParamSpec> = emptyList(),
    val actionType: String = "dex",
    val actionName: String = "",
    val shell: String = "",
  )

  data class ParamSpec(
    val name: String,
    val type: String = "string",
    val description: String = "",
    val required: Boolean = false,
  )

  /** 一个已加载的插件喵 */
  data class Plugin(
    val id: String,
    val name: String,
    val version: String = "1.0",
    val author: String = "",
    val description: String = "",
    val entry: String = "",
    val dex: String = "",
    val tools: List<ToolSpec> = emptyList(),
    val path: File,
    @Volatile var enabled: Boolean = true,
    @Volatile var instance: Any? = null,
    @Volatile var loader: DexClassLoader? = null,
    @Volatile var error: String = "",
  )

  /** 已加载插件表（id → plugin）喵 */
  private val plugins = LinkedHashMap<String, Plugin>()
  private val lock = Any()

  // ==================== 启用状态喵 ====================

  private fun enabledSet(): MutableSet<String> =
    prefs?.getStringSet(KEY_ENABLED, emptySet())?.toMutableSet() ?: mutableSetOf()

  private fun disabledSet(): MutableSet<String> =
    prefs?.getStringSet(KEY_DISABLED, emptySet())?.toMutableSet() ?: mutableSetOf()

  fun isEnabled(id: String): Boolean {
    val on = enabledSet()
    val off = disabledSet()
    return when {
      off.contains(id) -> false
      on.contains(id) -> true
      else -> true // 默认启用喵
    }
  }

  fun setEnabled(id: String, enable: Boolean) {
    val on = enabledSet(); val off = disabledSet()
    if (enable) { on.add(id); off.remove(id) }
    else { on.remove(id); off.add(id) }
    prefs?.edit {
      putStringSet(KEY_ENABLED, on)
      putStringSet(KEY_DISABLED, off)
    }
    synchronized(lock) {
      val p = plugins[id] ?: return@synchronized
      if (!enable) {
        runCatching { p.instance?.javaClass?.getMethod("onUnload")?.invoke(p.instance) }
        p.instance = null
        p.loader = null
      }
      p.enabled = enable
    }
  }

  // ==================== 扫描与加载喵 ====================

  /** 扫描插件目录，加载所有插件喵 */
  fun scan(context: Context) {
    init(context)
    val root = dir(context)
    val found = ArrayList<Plugin>()

    root.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
      val manifest = File(dir, PluginApi.MANIFEST)
      if (!manifest.exists()) return@forEach
      val p = runCatching { parseManifest(manifest, dir) }
        .getOrElse {
          Log.w(TAG, "parse plugin manifest failed: ${dir.name}", it)
          return@forEach
        }
      found.add(p)
    }

    synchronized(lock) {
      // 先卸载不再存在的插件喵
      val ids = found.map { it.id }.toSet()
      plugins.keys.toList().filter { it !in ids }.forEach { id ->
        runCatching { plugins[id]?.instance?.javaClass?.getMethod("onUnload")?.invoke(plugins[id]?.instance) }
        plugins.remove(id)
      }
      // 装入新扫描的插件喵（保留已加载实例，避免重复 onLoad）喵
      found.forEach { p ->
        val old = plugins[p.id]
        if (old != null && old.instance != null && old.enabled) {
          p.instance = old.instance
          p.loader = old.loader
        }
        p.enabled = isEnabled(p.id)
        plugins[p.id] = p
      }
    }
  }

  private fun parseManifest(file: File, dir: File): Plugin {
    val json = JSONObject(file.readText(Charsets.UTF_8))
    val id = json.optString("id", "").ifBlank { dir.name }
    val tools = ArrayList<ToolSpec>()
    val arr = json.optJSONArray("tools") ?: JSONArray()
    for (i in 0 until arr.length()) {
      val t = arr.optJSONObject(i) ?: continue
      val name = t.optString("name", "")
      if (name.isBlank()) continue
      val params = ArrayList<ParamSpec>()
      val ps = t.optJSONArray("params") ?: JSONArray()
      for (j in 0 until ps.length()) {
        val p = ps.optJSONObject(j) ?: continue
        params.add(ParamSpec(
          name = p.optString("name", ""),
          type = p.optString("type", "string"),
          description = p.optString("description", ""),
          required = p.optBoolean("required", false),
        ))
      }
      val act = t.optJSONObject("action") ?: JSONObject()
      tools.add(ToolSpec(
        name = name,
        description = t.optString("description", "插件工具"),
        params = params,
        actionType = act.optString("type", "dex"),
        actionName = act.optString("name", name),
        shell = act.optString("shell", ""),
      ))
    }
    return Plugin(
      id = id,
      name = json.optString("name", id),
      version = json.optString("version", "1.0"),
      author = json.optString("author", ""),
      description = json.optString("description", ""),
      entry = json.optString("entry", ""),
      dex = json.optString("dex", ""),
      tools = tools,
      path = dir,
      enabled = isEnabled(id),
    )
  }

  /** 真正实例化一个插件（懒加载，用到时才建 classloader）喵 */
  private fun ensureInstance(p: Plugin): Any? {
    if (p.instance != null) return p.instance
    if (p.actionIsAllShell()) {
      // 纯 shell 插件没有入口类，用一个标记对象喵
      p.instance = SHELL_ONLY
      return p.instance
    }
    if (p.entry.isBlank()) {
      p.error = "缺少 entry 入口类"
      return null
    }
    val jar = if (p.dex.isBlank()) null else File(p.path, p.dex)
    if (jar == null || !jar.exists()) {
      p.error = "找不到 dex 文件: ${p.dex}"
      return null
    }
    val loader = DexClassLoader(
      jar.absolutePath,
      File(p.path, "optimized").absolutePath.also { File(it).mkdirs() },
      null,
      ctx?.classLoader,
    )
    val cls = runCatching { loader.loadClass(p.entry) }
      .getOrElse {
        p.error = "加载入口类失败: ${it.message}"
        return null
      }
    val inst = runCatching { cls.getDeclaredConstructor().newInstance() }
      .getOrElse {
        p.error = "实例化入口类失败: ${it.message}"
        return null
      }
    runCatching { cls.getMethod("onLoad", Context::class.java).invoke(inst, ctx) }
    runCatching { cls.getMethod("onLoad").invoke(inst) }
    p.loader = loader
    p.instance = inst
    p.error = ""
    return inst
  }

  private fun Plugin.actionIsAllShell(): Boolean =
    tools.isNotEmpty() && tools.all { it.actionType.equals("shell", true) }

  private object SHELL_ONLY

  // ==================== 工具表喵 ====================

  /** 给 AgentToolRegistry 用：所有已启用插件的工具喵 */
  fun enabledTools(): List<PluginTool> {
    synchronized(lock) {
      val out = ArrayList<PluginTool>()
      plugins.values.filter { it.enabled }.forEach { p ->
        p.tools.forEach { t -> out.add(PluginTool(p, t)) }
      }
      return out
    }
  }

  data class PluginTool(val plugin: Plugin, val spec: ToolSpec)

  /** 找某个插件工具喵 */
  fun findTool(name: String): PluginTool? = enabledTools().firstOrNull { it.spec.name == name }

  /** 插件列表（给 UI）喵 */
  fun list(): List<Plugin> = synchronized(lock) { plugins.values.toList() }

  // ==================== 执行喵 ====================

  /**
   * 执行一个插件工具喵。
   * @return JSON 字符串给模型喵
   */
  fun execute(name: String, argsJson: String): String {
    val t = findTool(name) ?: return "{\"error\":\"插件工具不存在: $name\"}"
    val p = t.plugin
    if (!p.enabled) return "{\"error\":\"插件 ${p.name} 已禁用\"}"

    return when (t.spec.actionType.lowercase()) {
      "shell" -> executeShell(t.spec, argsJson)
      "dex" -> executeDex(p, t.spec, argsJson)
      else -> "{\"error\":\"不支持的 action 类型: ${t.spec.actionType}\"}"
    }
  }

  private fun executeShell(spec: ToolSpec, argsJson: String): String {
    val args = runCatching { JSONObject(argsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
    var cmd = spec.shell
    val it = args.keys()
    while (it.hasNext()) {
      val k = it.next()
      cmd = cmd.replace("{$k}", args.opt(k).toString())
    }
    val out = runCatching {
      val proc = ProcessBuilder("su", "-c", cmd)
        .redirectErrorStream(true).start()
      val text = proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
      proc.waitFor()
      text
    }.getOrElse { return "{\"error\":\"shell 执行失败: ${it.message}\"}" }
    return JSONObject()
      .put("ok", true)
      .put("result", out.take(4000))
      .toString()
  }

  private fun executeDex(p: Plugin, spec: ToolSpec, argsJson: String): String {
    val inst = ensureInstance(p) ?: return "{\"error\":\"${p.error}\"}"
    if (inst === SHELL_ONLY) return "{\"error\":\"插件无入口类\"}"
    val method = runCatching {
      inst.javaClass.getMethod("execute", String::class.java, String::class.java)
    }.getOrElse {
      p.error = "插件缺少 execute(String,String) 方法"
      return "{\"error\":\"${p.error}\"}"
    }
    val r = runCatching { method.invoke(inst, spec.actionName, argsJson) }
      .getOrElse {
        p.error = "插件执行异常: ${it.message}"
        return "{\"error\":\"${p.error}\"}"
      }
    return (r as? String) ?: "{\"error\":\"插件返回类型不是 String\"}"
  }

  /** 卸载全部插件（App 退出时调，可选）喵 */
  fun shutdown() {
    synchronized(lock) {
      plugins.values.forEach { p ->
        runCatching { p.instance?.javaClass?.getMethod("onUnload")?.invoke(p.instance) }
        p.instance = null
        p.loader = null
      }
    }
  }

  /** 插件诊断信息喵 */
  fun debugInfo(): String = buildString {
    appendLine("插件系统 v${PluginApi.API_VERSION}，共 ${plugins.size} 个插件喵")
    plugins.values.forEach { p ->
      appendLine("- ${p.name} (${p.id}) ${p.version} ${if (p.enabled) "启用" else "禁用"}")
      appendLine("  工具: ${p.tools.joinToString { it.name }}")
      if (p.error.isNotBlank()) appendLine("  错误: ${p.error}")
    }
  }
}
