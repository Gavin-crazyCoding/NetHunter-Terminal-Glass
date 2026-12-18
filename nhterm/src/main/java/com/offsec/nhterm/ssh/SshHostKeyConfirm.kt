package com.offsec.nhterm.ssh

import android.app.Activity
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 主机密钥确认喵。
 *
 * SSH 连接在后台线程进行，但确认对话框必须在 UI 线程弹出喵。
 */
interface SshHostKeyConfirm {
  /** 首次遇到这台主机：返回是否信任喵 */
  fun onFirstSeen(type: String, fingerprint: String): Boolean

  /** 指纹变了：返回是否信任新的喵 */
  fun onChanged(type: String, newFingerprint: String, oldFingerprint: String): Boolean
}

/**
 * 用 Activity 弹阻塞式确认对话框的实现喵。
 *
 * 关键喵：latch 必须在**后台线程** awaited，不能阻塞 UI 线程 ——
 * 否则对话框按钮永远不会被点到（死等）喵。
 */
class ActivityHostKeyConfirm(
  private val activity: Activity,
) : SshHostKeyConfirm {

  private val main = Handler(Looper.getMainLooper())

  override fun onFirstSeen(type: String, fingerprint: String): Boolean =
    block { latch, setResult ->
      val d = AlertDialog.Builder(activity)
        .setTitle("首次连接此主机")
        .setMessage(
          "主机密钥算法：$type\n\n" +
            "SHA256 指纹：\n$fingerprint\n\n" +
            "请核对指纹与主机上显示的一致后再信任喵。"
        )
        .setPositiveButton("信任并连接") { _, _ -> setResult(true); latch.countDown() }
        .setNegativeButton("不连接") { _, _ -> setResult(false); latch.countDown() }
        .setOnCancelListener { setResult(false); latch.countDown() }
        .create()
      d.setCanceledOnTouchOutside(false)
      d.setCancelable(false)
      d.show()
      // 对话框被外部关掉（Activity 结束等）时也要解锁喵
      activity.window?.decorView?.postDelayed({
        if (!activity.isFinishing) return@postDelayed
        if (latch.count > 0) { setResult(false); latch.countDown() }
      }, 500)
      d
    }

  override fun onChanged(type: String, newFingerprint: String, oldFingerprint: String): Boolean =
    block { latch, setResult ->
      val d = AlertDialog.Builder(activity)
        .setTitle("主机密钥已改变")
        .setMessage(
          "这台主机的主机密钥和上次保存的不一样，可能是有人冒充主机喵。\n\n" +
            "算法：$type\n\n" +
            "上次指纹：\n$oldFingerprint\n\n" +
            "这次指纹：\n$newFingerprint\n\n" +
            "确认是主机重装或密钥更新后才信任喵。"
        )
        .setPositiveButton("信任新的密钥") { _, _ -> setResult(true); latch.countDown() }
        .setNegativeButton("不连接") { _, _ -> setResult(false); latch.countDown() }
        .setOnCancelListener { setResult(false); latch.countDown() }
        .create()
      d.setCanceledOnTouchOutside(false)
      d.setCancelable(false)
      d.show()
      d
    }

  /**
   * 在 UI 线程弹框，但**阻塞调用方（后台线程）**等待结果喵。
   */
  private fun block(build: (CountDownLatch, (Boolean) -> Unit) -> AlertDialog): Boolean {
    if (Looper.myLooper() == Looper.getMainLooper()) {
      // 不应该在 UI 线程阻塞；直接返回 false 避免死锁喵
      return false
    }
    val latch = CountDownLatch(1)
    var result = false
    val setResult = { b: Boolean -> result = b }
    main.post {
      val dialog =
        try {
          build(latch, setResult)
        } catch (t: Throwable) {
          null
        }
      if (dialog == null) {
        result = false
        latch.countDown()
        return@post
      }
      // 等用户点击，2 分钟后超时关闭喵
      main.postDelayed({
        if (latch.count > 0) {
          result = false
          latch.countDown()
          runCatching { dialog.dismiss() }
        }
      }, 120_000)
    }
    latch.await(150, TimeUnit.SECONDS)
    return result
  }
}
