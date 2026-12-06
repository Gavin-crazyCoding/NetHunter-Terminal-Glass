package com.offsec.nhterm.dolphy_core

/**
 * 极简统计桩喵。
 * 原版 BleSpamRuntime 是 Compose App 的运行时胶水（通知/前台服务/插件 hook），
 * 各 Spammer 只用到它的 trackSentPackets 统计。这里保留这个 API，
 * 让完整的 Spammer 攻击逻辑原样编译运行喵。
 */
object BleSpamRuntime {
  @Volatile
  var totalPackets: Int = 0
    private set

  fun trackSentPackets(count: Int = 1) {
    totalPackets += count
  }
}
