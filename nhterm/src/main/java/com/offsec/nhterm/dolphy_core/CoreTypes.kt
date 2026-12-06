package com.offsec.nhterm.dolphy_core

/**
 * 从 Dolphy MainActivity 抽出来的核心类型喵。
 *
 * 原版把这些 enum 定义在 MainActivity.kt（含大量 Compose 代码）里，
 * 照搬核心逻辑时需要它们，所以单独拎出来喵。
 * 内容与原版完全一致喵。
 */

enum class SpamType {
  CONTINUITY, EASY_SETUP, FAST_PAIR, SWIFT_PAIR, XIAOMI, VIVO, PHANTOM
}

enum class BleSection(val title: String, val route: String) {
  IOS("iOS", "ios"),
  ANDROID("Android", "android"),
  SAMSUNG("Samsung", "samsung"),
  XIAOMI("Xiaomi", "xiaomi"),
  VIVO("Vivo", "vivo"),
  WINDOWS("Windows", "windows"),
  PHANTOM("Phantom", "phantom"),
}

fun bleSectionFromRoute(value: String): BleSection? =
  BleSection.values().firstOrNull { it.route == value }
