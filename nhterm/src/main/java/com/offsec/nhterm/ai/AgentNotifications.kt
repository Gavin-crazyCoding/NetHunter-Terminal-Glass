package com.offsec.nhterm.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * 通知辅助喵。
 */
object AgentNotifications {
  private const val CHANNEL = "nhterm_ai_agent"

  fun post(context: Context, title: String, message: String): Boolean {
        return runCatching {
      val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      if (Build.VERSION.SDK_INT >= 26) {
        val ch = NotificationChannel(CHANNEL, "AI Agent", NotificationManager.IMPORTANCE_DEFAULT)
        nm.createNotificationChannel(ch)
      }
      val builder = if (Build.VERSION.SDK_INT >= 26) {
        android.app.Notification.Builder(context, CHANNEL)
      } else {
        @Suppress("DEPRECATION")
        android.app.Notification.Builder(context)
      }
      val n = builder
        .setContentTitle(title)
        .setContentText(message)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setAutoCancel(true)
        .build()
      nm.notify(System.currentTimeMillis().toInt(), n)
      true
    }.getOrDefault(false)
  }
}
