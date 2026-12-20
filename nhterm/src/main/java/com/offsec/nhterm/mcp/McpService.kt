package com.offsec.nhterm.mcp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * MCP 前台服务喵。
 *
 * 让 MCP HTTP 服务在后台常驻，不被系统杀掉喵。
 * 只有用户在设置里打开 MCP 开关才会启动喵。
 */
class McpService : Service() {

  override fun onCreate() {
    super.onCreate()
    createChannel()
    startForeground(1001, buildNotification())
    McpConfig.init(this)
    if (McpConfig.enabled(this)) McpServer.start(this)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    // 配置变了就重启喵
    if (intent?.action == ACTION_RESTART) McpServer.restart(this)
    return START_STICKY
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onDestroy() {
    McpServer.stop()
    super.onDestroy()
  }

  private fun createChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val ch = NotificationChannel(CHANNEL, "MCP 服务", NotificationManager.IMPORTANCE_LOW)
      getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
    }
  }

  private fun buildNotification(): Notification {
    val text = "MCP 服务运行中 · ${McpConfig.endpoint(this)}"
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Notification.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_menu_share)
        .setContentTitle("NetHunter MCP")
        .setContentText(text)
        .setOngoing(true)
        .build()
    } else {
      @Suppress("DEPRECATION")
      Notification.Builder(this)
        .setSmallIcon(android.R.drawable.ic_menu_share)
        .setContentTitle("NetHunter MCP")
        .setContentText(text)
        .setOngoing(true)
        .build()
    }
  }

  companion object {
    const val CHANNEL = "nhterm_mcp"
    const val ACTION_RESTART = "com.offsec.nhterm.mcp.RESTART"

    fun start(context: Context) {
      val intent = Intent(context, McpService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
      else context.startService(intent)
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, McpService::class.java))
    }

    /** 重启服务（配置变更后调用）喵 */
    fun restart(context: Context) {
      McpServer.restart(context)
      start(context)
    }
  }
}
