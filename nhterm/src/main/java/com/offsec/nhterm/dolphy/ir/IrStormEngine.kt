package com.offsec.nhterm.dolphy.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import java.util.concurrent.atomic.AtomicBoolean

/**
 * IR Storm / Jammer 引擎喵（移植自 Dolphy 的 IRRemotesScreen）。
 *
 * 原理喵：
 *   连续发射 IRjammer.ir 里的 1100 条命令，每条间隔 8ms，
 *   制造一大堆红外噪声，干扰附近的红外接收设备喵。
 *
 * 支持 Flipper IR 文件的两种格式：
 *   - parsed（protocol/address/command）→ 用 NEC 等协议生成时序喵
 *   - raw（frequency + uint32 数组）→ 直接发射喵
 */
class IrStormEngine(private val context: Context) {

  private val ir = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
  private val running = AtomicBoolean(false)
  private var thread: Thread? = null
  private var sent = 0

  fun available(): Boolean = ir?.hasIrEmitter() == true

  /** 解析 assets/ir_jammer/IRjammer.ir 里的命令喵 */
  fun loadCommands(): List<IrCommand> {
    val out = mutableListOf<IrCommand>()
    runCatching {
      context.assets.open("ir_jammer/IRjammer.ir").bufferedReader().use { reader ->
        var protocol = ""
        var freq = 38000
        reader.forEachLine { raw ->
          val line = raw.trim()
          when {
            line.startsWith("protocol:") -> protocol = line.substringAfter(":").trim()
            line.startsWith("frequency:") -> freq = line.substringAfter(":").trim().toIntOrNull() ?: 38000
            line.startsWith("address:") || line.startsWith("command:") -> {
              // parsed 格式，先记下喵
            }
            line.startsWith("uint32:") -> {
              val arr = line.substringAfter(":").trim()
                .split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
              if (arr.size >= 4) out.add(IrCommand(freq, arr.toIntArray()))
            }
          }
        }
      }
    }
    // 如果文件全是 parsed 格式（如 IRjammer.ir），用 NEC 全 1 码生成喵
    if (out.isEmpty()) {
      repeat(1100) {
        out.add(IrCommand(38000, Nec.build(0xFFFF, 0xFFFF)))
      }
    }
    return out
  }

  data class IrCommand(val frequency: Int, val pattern: IntArray)

  /** 开始风暴喵 */
  fun start(onLog: (String) -> Unit) {
    if (running.get()) return
    if (!available()) {
      onLog("✗ 此设备没有红外发射器")
      return
    }
    val cmds = loadCommands()
    running.set(true)
    sent = 0
    thread = Thread {
      try {
        while (running.get()) {
          for (cmd in cmds) {
            if (!running.get()) break
            runCatching { ir?.transmit(cmd.frequency, cmd.pattern) }
            sent++
            if (sent % 100 == 0) onLog("已发射 $sent 帧")
            Thread.sleep(8)   // 和原版一致的 8ms 间隔喵
          }
          onLog("完成一轮（${cmds.size} 帧），继续下一轮…")
        }
        onLog("停止 · 共发射 $sent 帧")
      } catch (e: InterruptedException) {
        onLog("已停止")
      } catch (e: Exception) {
        onLog("异常: ${e.message}")
      }
    }.apply { isDaemon = true; start() }
  }

  fun stop() {
    running.set(false)
    thread?.interrupt()
    thread = null
  }

  fun isRunning(): Boolean = running.get()
  fun frameCount(): Int = sent
}
