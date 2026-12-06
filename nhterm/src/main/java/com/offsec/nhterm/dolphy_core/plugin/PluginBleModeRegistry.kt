package com.offsec.nhterm.dolphy_core.plugin

/** BLE 模式注册表的空实现喵（没有插件系统，透传即可） */
object PluginBleModeRegistry {
  fun delayChanged(delayMs: Int) {}
  fun modeChanged(mode: String) {}
  fun register(id: String, mode: Any) {}
  fun unregister(id: String) {}
  fun allModes(): List<Any> = emptyList()
}
