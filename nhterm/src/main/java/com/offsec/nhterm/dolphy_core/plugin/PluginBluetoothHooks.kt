package com.offsec.nhterm.dolphy_core.plugin

import android.bluetooth.le.AdvertiseData
import org.json.JSONObject

/**
 * 插件 hook 的最小实现喵。
 *
 * 原版依赖完整的 PluginManager（Rhino JS 引擎），这里没有那套插件系统，
 * 所以做一个"透传"实现：所有 action 都返回未处理，
 * 让 BleSpamRuntime / 各 Spammer 的核心逻辑原样跑起来喵。
 */
data class PluginActionDecision(
  val cancelled: Boolean = false,
  val handled: Boolean = false,
  val payloadJson: String = "{}",
)

data class PluginBluetoothAdvertiseDecision(
  val skipNative: Boolean,
  val advertiseData: AdvertiseData,
  val scanResponse: AdvertiseData?,
)

object PluginBluetoothHooks {
  fun action(action: String, payload: JSONObject = JSONObject()): PluginActionDecision =
    PluginActionDecision()

  fun interceptAdvertising(
    advertiseData: AdvertiseData,
    scanResponse: AdvertiseData?,
    metadata: JSONObject = JSONObject(),
  ): PluginBluetoothAdvertiseDecision =
    PluginBluetoothAdvertiseDecision(false, advertiseData, scanResponse)
}
