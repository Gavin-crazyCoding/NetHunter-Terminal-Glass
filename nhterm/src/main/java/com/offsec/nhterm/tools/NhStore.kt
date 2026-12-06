package com.offsec.nhterm.tools

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Kali 服务与自定义命令的持久化 store 喵。
 *
 * 用 JSON 存在 SharedPreferences 里，避免为了两张表引入 Room/SQLite 的构建负担。
 * 结构与官方 SQLite 表字段保持一致，便于以后迁移喵。
 */
object NhStore {

  private const val PREF = "nh_glass_store"
  private const val KEY_SERVICES = "kali_services"
  private const val KEY_COMMANDS = "custom_commands"

  private fun prefs(context: Context) =
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

  // ==================== Kali 服务喵 ====================

  fun loadServices(context: Context): MutableList<KaliService> {
    val raw = prefs(context).getString(KEY_SERVICES, null)
    if (raw.isNullOrBlank()) {
      val defaults = NhPresets.kaliservices()
      saveServices(context, defaults)
      return defaults
    }
    return runCatching {
      val arr = JSONArray(raw)
      MutableList(arr.length()) { i ->
        val o = arr.getJSONObject(i)
        KaliService(
          id = o.optLong("id", i.toLong()),
          name = o.optString("name"),
          description = o.optString("description"),
          commandForStart = o.optString("start"),
          commandForStop = o.optString("stop"),
          runOnChrootStart = o.optBoolean("runOnStart"),
          status = o.optString("status"),
        )
      }
    }.getOrElse { NhPresets.kaliservices() }
  }

  fun saveServices(context: Context, list: List<KaliService>) {
    val arr = JSONArray()
    list.forEachIndexed { i, s ->
      arr.put(JSONObject().apply {
        put("id", if (s.id == 0L) i.toLong() else s.id)
        put("name", s.name)
        put("description", s.description)
        put("start", s.commandForStart)
        put("stop", s.commandForStop)
        put("runOnStart", s.runOnChrootStart)
        put("status", s.status)
      })
    }
    prefs(context).edit().putString(KEY_SERVICES, arr.toString()).apply()
  }

  // ==================== 自定义命令喵 ====================

  fun loadCommands(context: Context): MutableList<CustomCommand> {
    val raw = prefs(context).getString(KEY_COMMANDS, null)
    if (raw.isNullOrBlank()) {
      val defaults = NhPresets.customCommands()
      saveCommands(context, defaults)
      return defaults
    }
    return runCatching {
      val arr = JSONArray(raw)
      MutableList(arr.length()) { i ->
        val o = arr.getJSONObject(i)
        CustomCommand(
          id = o.optLong("id", i.toLong()),
          command = o.optString("command"),
          sendTo = o.optString("sendTo", "kali"),
          runOnChrootStart = o.optBoolean("runOnStart"),
          execAsRoot = o.optBoolean("asRoot"),
          status = o.optString("status"),
        )
      }
    }.getOrElse { NhPresets.customCommands() }
  }

  fun saveCommands(context: Context, list: List<CustomCommand>) {
    val arr = JSONArray()
    list.forEachIndexed { i, c ->
      arr.put(JSONObject().apply {
        put("id", if (c.id == 0L) i.toLong() else c.id)
        put("command", c.command)
        put("sendTo", c.sendTo)
        put("runOnStart", c.runOnChrootStart)
        put("asRoot", c.execAsRoot)
        put("status", c.status)
      })
    }
    prefs(context).edit().putString(KEY_COMMANDS, arr.toString()).apply()
  }
}

/**
 * 服务与命令的执行器喵。
 *
 * 官方做法（`KaliServicesExecutor.START_SERVICE_FOR_ITEM`）：
 *   把命令丢进 chroot 跑，**用退出码 0 判断成功**：
 *     busybox_nh chroot $MNT /usr/bin/sudo -E PATH=$PATH su -c "<cmd>"
 *
 * 这里完全照抄这条路径，保证和官方行为一致喵。
 */
object NhRunner {

  private const val CHROOT = "/data/local/nhsystem/kali-arm64"
  private const val SUDO = "/usr/bin/sudo"
  private const val KALI_PATH =
    "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"

  /** chroot 内执行一条命令，返回 (退出码, 输出)喵 */
  fun runInChroot(cmd: String): Pair<Int, String> =
    NhScripts.suRaw(
      "chroot $CHROOT $SUDO -E PATH=$KALI_PATH su -c " + shellQuote(cmd)
    )

  /** 宿主执行一条命令（可提权）喵 */
  fun runOnHost(cmd: String, asRoot: Boolean): Pair<Int, String> =
    NhScripts.suRaw(if (asRoot) cmd else "sh -c " + shellQuote(cmd))

  /** 启动一个服务喵 */
  fun startService(svc: KaliService): Pair<Boolean, String> {
    if (svc.commandForStart.isBlank()) return false to "命令为空"
    val (code, out) = runInChroot(svc.commandForStart)
    return (code == 0) to out
  }

  /** 停止一个服务喵 */
  fun stopService(svc: KaliService): Pair<Boolean, String> {
    val cmd = svc.commandForStop.ifBlank {
      // 没有停止命令时按进程名兜底 kill喵
      "pkill -f " + shellQuote(svc.name.lowercase())
    }
    val (code, out) = runInChroot(cmd)
    return (code == 0) to out
  }

  /** 查询服务是否在跑喵 */
  fun queryService(svc: KaliService): Boolean {
    if (svc.commandForStart.isBlank()) return false
    // 官方 GETITEMSTATUS 的做法：跑一次 start 命令看返回码（多数 init 脚本幂等）喵
    val (code, _) = runInChroot(svc.commandForStart)
    return code == 0
  }

  /** 执行一条自定义命令喵 */
  fun runCommand(c: CustomCommand): Pair<Boolean, String> {
    val (code, out) = if (c.isKali) {
      runInChroot(c.command)
    } else {
      runOnHost(c.command, c.execAsRoot)
    }
    return (code == 0) to out
  }

  /** 把字符串包成安全的 shell 单引号参数喵 */
  fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
