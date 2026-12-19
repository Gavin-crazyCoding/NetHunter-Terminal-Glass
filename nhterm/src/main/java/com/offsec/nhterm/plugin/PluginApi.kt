package com.offsec.nhterm.plugin

import android.content.Context
import org.json.JSONObject

/**
 * 插件开发接口喵。
 *
 * 这是给**第三方开发者**看的契约 —— 插件 jar 不需要把本类打包进去，
 * 只要按下面约定的方法签名实现，宿主用反射调用即可（避免 dex 里出现重复类喵）。
 *
 * ────────────────────────────────────────────────────────────
 * 约定喵：
 *
 * 1. 入口类（在 plugin.json 的 `entry` 里写全限定名）必须有一个无参构造喵。
 * 2. 入口类实现下面三个方法（名字/签名必须完全一致，返回 String 是 JSON 文本）喵：
 *
 *      fun onLoad(ctx: Context)                      // 可选，加载时调一次
 *      fun execute(action: String, argsJson: String): String  // 必填，干活
 *      fun onUnload()                                // 可选，卸载/禁用时调
 *
 * 3. `execute` 返回一段 JSON 字符串，例如：
 *      {"ok":true,"result":"..."}
 *      出错就返回 {"error":"原因"}
 *    宿主会自动识别 error 字段喵。
 *
 * 4. `action` 是 plugin.json 里 tools[].action.name 的值，
 *    `argsJson` 是模型传进来的参数 JSON 原文喵。
 *
 * ────────────────────────────────────────────────────────────
 * 最小示例（Kotlin / Java 都可以，编译成 jar 放进插件目录即可）喵：
 *
 * ```kotlin
 * package com.example.myplugin
 * import org.json.JSONObject
 *
 * class PluginMain {
 *   fun onLoad(ctx: android.content.Context) { }
 *   fun execute(action: String, argsJson: String): String {
 *     return if (action == "hello") {
 *       val name = JSONObject(argsJson).optString("name", "主人")
 *       JSONObject().put("ok", true).put("result", "你好 $name").toString()
 *     } else JSONObject().put("error", "未知 action: $action").toString()
 *   }
 *   fun onUnload() { }
 * }
 * ```
 *
 * 对应的 plugin.json 喵：
 * ```json
 * {
 *   "id": "com.example.myplugin",
 *   "name": "我的插件",
 *   "version": "1.0",
 *   "author": "开发者",
 *   "description": "一个示例插件",
 *   "entry": "com.example.myplugin.PluginMain",
 *   "dex": "plugin.jar",
 *   "tools": [{
 *     "name": "my_hello",
 *     "description": "向指定的人打招呼",
 *     "params": [{"name":"name","type":"string","description":"名字"}],
 *     "action": {"type":"dex","name":"hello"}
 *   }]
 * }
 * ```
 *
 * 一个 jar 可以依赖 android.jar + org.json（系统自带），
 * 不需要引用本 App 的任何类喵。
 */
object PluginApi {
  /** 宿主传给插件的 API 版本喵 */
  const val API_VERSION = 1

  /** 插件清单文件名喵 */
  const val MANIFEST = "plugin.json"

  /** 判断一段 JSON 是不是合法的宿主返回结果喵 */
  fun looksLikeError(result: String): Boolean =
    result.contains("\"error\"")
}
