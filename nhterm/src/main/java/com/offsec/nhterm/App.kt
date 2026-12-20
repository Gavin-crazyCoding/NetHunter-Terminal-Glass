package com.offsec.nhterm

import android.annotation.SuppressLint
import android.app.Application
import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.offsec.nhterm.component.NeoInitializer
import com.offsec.nhterm.component.config.NeoPreference
import com.offsec.nhterm.component.nethunter.NethunterComponent
import com.offsec.nhterm.ui.other.BonusActivity
import com.offsec.nhterm.utils.CrashHandler
import com.offsec.nhterm.tools.LocaleHelper
import androidx.core.net.toUri

/**
 * @author kiva
 */
class App : Application() {
  override fun onCreate() {
    super.onCreate()
    app = this

    // 应用用户选择的语言（中/英）喵
    LocaleHelper.init(this)

    NethunterComponent.init(this)
    NeoPreference.init(this)
    CrashHandler.init()
    NeoInitializer.init(this)

    // 插件系统喵：第三方开发者可通过插件给 App / Agent 增加能力喵
    runCatching {
      com.offsec.nhterm.plugin.PluginManager.init(this)
      com.offsec.nhterm.plugin.PluginManager.scan(this)
    }

    // MCP 服务喵：按配置拉起，让外部应用可远程控制本终端喵
    runCatching {
      com.offsec.nhterm.mcp.McpConfig.init(this)
      if (com.offsec.nhterm.mcp.McpConfig.enabled(this)) {
        com.offsec.nhterm.mcp.McpService.start(this)
      }
    }

    // 记录前台 Activity，供「浮层页面的自绘高斯模糊」抓下层画面喵
    registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
      override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: Bundle?) {}
      override fun onActivityStarted(activity: android.app.Activity) {}
      override fun onActivityResumed(activity: android.app.Activity) {
        com.offsec.nhterm.tools.FloatingBlur.onResumed(activity)
      }
      override fun onActivityPaused(activity: android.app.Activity) {}
      override fun onActivityStopped(activity: android.app.Activity) {}
      override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: Bundle) {}
      override fun onActivityDestroyed(activity: android.app.Activity) {}
    })
  }

  fun errorDialog(context: Context, message: Int, dismissCallback: (() -> Unit)?) {
    errorDialog(context, getString(message), dismissCallback)
  }

  fun errorDialog(context: Context, message: String, dismissCallback: (() -> Unit)?) {
    MaterialAlertDialogBuilder(context, R.style.DialogStyle)
      .setTitle(R.string.error)
      .setMessage(message)
      .setNegativeButton(android.R.string.no, null)
      .setPositiveButton(R.string.show_help) { _, _ ->
        openHelpLink()
      }
      .setOnDismissListener {
        dismissCallback?.invoke()
      }
      .show()
  }

  fun openHelpLink() {
    val intent = Intent(Intent.ACTION_VIEW, "https://neoterm.gitbooks.io/neoterm-wiki/content/".toUri())
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
  }

  fun easterEgg(context: Context, message: String) {
    val happyCount = NeoPreference.loadInt(NeoPreference.KEY_HAPPY_EGG, 0) + 1
    NeoPreference.store(NeoPreference.KEY_HAPPY_EGG, happyCount)

    val trigger = NeoPreference.VALUE_HAPPY_EGG_TRIGGER

    if (happyCount == trigger / 2) {
      @SuppressLint("ShowToast")
      val toast = Toast.makeText(this, message, Toast.LENGTH_LONG)
      toast.setGravity(Gravity.CENTER, 0, 0)
      toast.show()
    } else if (happyCount > trigger) {
      NeoPreference.store(NeoPreference.KEY_HAPPY_EGG, 0)
      context.startActivity(Intent(context, BonusActivity::class.java))
    }
  }

  companion object {
    private var app: App? = null

    fun get(): App {
      return app!!
    }
  }
}
