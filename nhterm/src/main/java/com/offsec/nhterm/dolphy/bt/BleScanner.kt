package com.offsec.nhterm.dolphy.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build

/**
 * BLE 扫描器喵（移植自 Dolphy 的 `bluetooth/whisperpair/Scanner.kt`）。
 *
 * 去掉了 FastPairDevice 依赖，改成一个轻量数据类；
 * 不需要任何第三方库，只用系统蓝牙 API喵。
 */
data class BleDevice(
  val name: String?,
  val address: String,
  val rssi: Int,
  val connectable: Boolean,
  /** 是否广播了 Fast Pair 服务 UUID喵 */
  val fastPair: Boolean,
  /** 厂商 ID（来自广播数据）喵 */
  val manufacturerId: Int? = null,
)

class BleScanner(
  private val context: Context,
  private val onFound: (BleDevice) -> Unit,
  private val onError: (String) -> Unit = {},
) {

  companion object {
    /** Fast Pair 的服务 UUID喵 */
    val FAST_PAIR_UUID: java.util.UUID =
      java.util.UUID.fromString("0000fe2c-0000-1000-8000-00805f9b34fb")
  }

  private val adapter: BluetoothAdapter? =
    (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

  var isScanning = false
    private set

  /** 是否可用喵 */
  fun available(): Boolean = adapter?.isEnabled == true

  @SuppressLint("MissingPermission")
  fun start() {
    val a = adapter
    if (a == null || !a.isEnabled) {
      onError("蓝牙未开启或不可用")
      return
    }
    val scanner = a.bluetoothLeScanner
    if (scanner == null) {
      onError("此设备不支持 BLE 扫描")
      return
    }
    if (isScanning) return
    isScanning = true
    runCatching {
      val settings = ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        .apply {
          if (Build.VERSION.SDK_INT >= 23) {
            setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
          }
        }
        .build()
      scanner.startScan(null, settings, callback)
    }.onFailure {
      isScanning = false
      onError(it.message ?: "扫描启动失败")
    }
  }

  @SuppressLint("MissingPermission")
  fun stop() {
    if (!isScanning) return
    isScanning = false
    runCatching { adapter?.bluetoothLeScanner?.stopScan(callback) }
  }

  private val callback = object : ScanCallback() {
    @SuppressLint("MissingPermission")
    override fun onScanResult(callbackType: Int, result: ScanResult) {
      val rec = result.scanRecord
      val fastPair = rec?.serviceUuids?.any { it.uuid == FAST_PAIR_UUID } == true
      val mfrId = rec?.manufacturerSpecificData?.let { data ->
        if (data.size() > 0) data.keyAt(0) else null
      }
      onFound(
        BleDevice(
          name = result.device?.name ?: rec?.deviceName,
          address = result.device?.address ?: "",
          rssi = result.rssi,
          connectable = result.isConnectable,
          fastPair = fastPair,
          manufacturerId = mfrId,
        )
      )
    }

    override fun onScanFailed(errorCode: Int) {
      isScanning = false
      onError("扫描失败，错误码 $errorCode")
    }
  }
}
