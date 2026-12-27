package com.offsec.nhterm.ui.term

import android.Manifest
import android.annotation.SuppressLint
import android.content.*
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.*
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.drawerlayout.widget.DrawerLayout
import androidx.core.view.GravityCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.OnApplyWindowInsetsListener
import androidx.core.view.ViewCompat
import androidx.preference.PreferenceManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.offsec.nhterm.App
import com.offsec.nhterm.R
import com.offsec.nhterm.backend.TerminalSession
import com.offsec.nhterm.component.ComponentManager
import com.offsec.nhterm.component.config.NeoPreference
import com.offsec.nhterm.component.profile.ProfileComponent
import com.offsec.nhterm.component.session.ShellParameter
import com.offsec.nhterm.component.session.ShellProfile
import com.offsec.nhterm.component.session.XParameter
import com.offsec.nhterm.component.session.XSession
import com.offsec.nhterm.frontend.session.terminal.*
import com.offsec.nhterm.services.NeoTermService
import com.offsec.nhterm.tools.BackgroundManager
import com.offsec.nhterm.tools.ChrootManager
import com.offsec.nhterm.tools.KaliSession
import com.offsec.nhterm.tools.GlassStyle
import com.offsec.nhterm.tools.JellyTouch
import com.offsec.nhterm.tools.GraphicToolDialog
import com.offsec.nhterm.tools.GraphicTools
import com.offsec.nhterm.tools.PanelAppearance
import com.offsec.nhterm.tools.PanelAppearanceDialog
import com.offsec.nhterm.tools.ToolCategories
import com.offsec.nhterm.tools.ToolEntry
import com.offsec.nhterm.tools.ToolExecutor
import com.offsec.nhterm.tools.ToolI18n
import com.offsec.nhterm.tools.ToolPanelController
import com.offsec.nhterm.tools.ToolRepository
import com.offsec.nhterm.tools.ThemeManager
import com.offsec.nhterm.tools.LocaleHelper
import com.offsec.nhterm.ui.pm.PackageManagerActivity
import com.offsec.nhterm.ui.settings.SettingActivity
import com.offsec.nhterm.utils.AppUpdateChecker
import com.offsec.nhterm.utils.FullScreenHelper
import com.offsec.nhterm.utils.NeoPermission
import com.offsec.nhterm.utils.RangedInt
import de.mrapp.android.tabswitcher.*
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode


class NeoTermActivity : AppCompatActivity(), ServiceConnection, SharedPreferences.OnSharedPreferenceChangeListener {
  companion object {
    const val KEY_NO_RESTORE = "no_restore"
    const val REQUEST_SETUP = 22313

    /** 果冻动画时长喵 —— 比默认略短，避免「慢」的错觉喵 */
    private const val JELLY_DURATION_MS = 320L

    /** 回弹张力喵：1.0 以上会明显过冲，0.9 刚好有弹性但不夸张喵 */
    private const val JELLY_TENSION = 0.9f
  }

  lateinit var tabSwitcher: TabSwitcher
  private lateinit var fullScreenHelper: FullScreenHelper
  lateinit var toolbar: Toolbar

  /** NHLauncher 汉堡菜单的落点（Phase 1：DrawerLayout 侧滑） */
  private lateinit var mainDrawer: DrawerLayout
  private lateinit var editorLauncher: androidx.activity.result.ActivityResultLauncher<Intent>
  private lateinit var toolPanel: ToolPanelController

  var addSessionListener = createAddSessionListener()
  private var termService: NeoTermService? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val SDCARD_PERMISSIONS_REQUEST_WRITE_EXTERNAL_STORAGE = 1

    NeoPermission.initAppPermission(this, NeoPermission.REQUEST_APP_PERMISSION)

    if (ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.READ_EXTERNAL_STORAGE,
      ) != PackageManager.PERMISSION_GRANTED
    ) {
      ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), SDCARD_PERMISSIONS_REQUEST_WRITE_EXTERNAL_STORAGE)
    }

    val fullscreen = NeoPreference.isFullScreenEnabled()
    if (fullscreen) {
      window.setFlags(
        WindowManager.LayoutParams.FLAG_FULLSCREEN,
        WindowManager.LayoutParams.FLAG_FULLSCREEN,
      )
    }

    setContentView(R.layout.ui_main)

    toolbar = findViewById(R.id.terminal_toolbar)
    setSupportActionBar(toolbar)

    fullScreenHelper = FullScreenHelper.injectActivity(this, fullscreen, peekRecreating())
    fullScreenHelper.setKeyBoardListener(
      object : FullScreenHelper.KeyBoardListener {
        override fun onKeyboardChange(isShow: Boolean, keyboardHeight: Int) {
          if (tabSwitcher.selectedTab is TermTab) {
            val tab = tabSwitcher.selectedTab as TermTab
            // isShow -> toolbarHide
            toggleToolbar(tab.toolbar, !isShow)

            // When minimizing kb in nano the colors get changed to default value
            // Updating colors here fixes this issue
            update_colors()
            // 键盘弹出/收起都会走到这里，背景要一起同步喵
            syncTerminalBackground()
          }
        }
      },
    )

    tabSwitcher = findViewById(R.id.tab_switcher)
    tabSwitcher.decorator = NeoTabDecorator(this)
    ViewCompat.setOnApplyWindowInsetsListener(tabSwitcher, createWindowInsetsListener())
    tabSwitcher.showToolbars(false)

    setupToolPanel()
    // 初始就锁成 CLOSED：DrawerLayout 不参与手势，TabSwitcher 才能正常翻页喵
    if (this::mainDrawer.isInitialized) {
      mainDrawer.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED, GravityCompat.START)
    }
    applyToolbarTheme()
    editorLauncher = registerForActivityResult(
      androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
      // 编辑器返回了要执行的命令 → 写进当前终端喵
      if (result.resultCode == RESULT_OK) {
        val cmd = result.data?.getStringExtra("cmd") ?: return@registerForActivityResult
        val entry = ToolEntry(1, "14", "editor", "", cmd, "", 0)
        ToolExecutor.run(this, activeSession(), entry)
      }
    }

    // 启动时处理 Kali chroot 挂载喵：自动 / 询问 / 不挂载
    maybeMountChroot()

    val serviceIntent = Intent(this, NeoTermService::class.java)
    startService(serviceIntent)
    bindService(serviceIntent, this, 0)

    checkAppUpdateOnStartup()
  }

  /**
   * 启动时自动检查更新喵。
   *
   * 走 [RemoteUpdater] —— **官网 + GitHub 并行查**，
   * 和「AI 设置 → 检查更新」是同一条逻辑，两边结果一致喵。
   * 检查是静默的：没新版本不打扰，出错也不弹，只有真的发现新版本才提示喵。
   */
  private fun checkAppUpdateOnStartup() {
    // 启动检查诊断喵：写文件比 logcat 可靠（部分 ROM 限制 app log 输出）喵
    runCatching {
      java.io.File(filesDir, "update_check.log").appendText(
        "${System.currentTimeMillis()} startup check invoked\n"
      )
    }
    com.offsec.nhterm.utils.RemoteUpdater.check(
      this,
      object : com.offsec.nhterm.utils.RemoteUpdater.Listener {
        override fun onFound(
          info: com.offsec.nhterm.utils.RemoteUpdater.ReleaseInfo,
          fromGithub: Boolean,
        ) {
          runCatching {
            java.io.File(filesDir, "update_check.log").appendText(
              "${System.currentTimeMillis()} FOUND ${info.version} fromGithub=$fromGithub\n"
            )
          }
          if (isFinishing || isDestroyed) return
          runOnUiThread { showStartupUpdateDialog(info, fromGithub) }
        }

        // 已是最新 / 出错 —— 启动时不打扰用户喵
        override fun onUpToDate(current: String) {
          runCatching {
            java.io.File(filesDir, "update_check.log").appendText(
              "${System.currentTimeMillis()} up-to-date $current\n"
            )
          }
        }

        override fun onError(message: String) {
          runCatching {
            java.io.File(filesDir, "update_check.log").appendText(
              "${System.currentTimeMillis()} error $message\n"
            )
          }
        }
      }
    )
  }

  /** 启动时发现新版本的对话框喵 */
  private fun showStartupUpdateDialog(
    info: com.offsec.nhterm.utils.RemoteUpdater.ReleaseInfo,
    fromGithub: Boolean,
  ) {
    val hasApk = !info.apkUrl.isNullOrBlank()
    val msg = buildString {
      if (fromGithub) {
        appendLine(getString(R.string.ai_settings_github_hint))
        appendLine()
      }
      appendLine(info.notes.take(2000))
    }

    // release 说明可能很长 —— 放进可滚动的 TextView，
    // 否则对话框会把内容截掉，用户看不到完整的更新内容喵。
    val msgView = android.widget.TextView(this).apply {
      text = msg
      textSize = 14f
      setPadding(
        (20 * resources.displayMetrics.density).toInt(),
        (8 * resources.displayMetrics.density).toInt(),
        (20 * resources.displayMetrics.density).toInt(),
        (8 * resources.displayMetrics.density).toInt(),
      )
      setTextIsSelectable(true)
    }
    val scroll = android.widget.ScrollView(this).apply {
      addView(msgView)
      // 限制最大高度，避免超长说明把对话框撑出屏幕喵
      layoutParams = android.view.ViewGroup.LayoutParams(
        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        (resources.displayMetrics.heightPixels * 0.45).toInt(),
      )
    }

    val builder = MaterialAlertDialogBuilder(this)
      .setTitle("发现新版本 ${info.version}")
      .setView(scroll)
      .setNegativeButton("稍后再说", null)

    if (hasApk) {
      // 有直链就给「自动更新」——下载完走 root 静默安装喵
      builder.setPositiveButton("自动更新") { _, _ ->
        val progress = android.app.ProgressDialog(this).apply {
          setTitle(getString(R.string.ai_settings_downloading))
          setMessage(getString(R.string.ai_settings_starting))
          setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL)
          max = 100
          setCancelable(false)
          show()
        }
        com.offsec.nhterm.utils.RemoteUpdater.downloadAndInstall(
          this, info,
          object : com.offsec.nhterm.utils.RemoteUpdater.DownloadListener {
            override fun onProgress(bytes: Long, total: Long) {
              if (total > 0) {
                progress.progress = ((bytes * 100) / total).toInt().coerceIn(0, 100)
                progress.setMessage(
                  getString(R.string.ai_settings_progress, bytes / 1048576, total / 1048576)
                )
              }
            }

            override fun onDone(file: java.io.File) {
              progress.dismiss()
              Toast.makeText(
                this@NeoTermActivity,
                getString(R.string.ai_settings_install_hint),
                Toast.LENGTH_SHORT,
              ).show()
            }

            override fun onError(message: String) {
              progress.dismiss()
              Toast.makeText(
                this@NeoTermActivity,
                getString(R.string.ai_settings_download_failed, message.take(80)),
                Toast.LENGTH_LONG,
              ).show()
            }
          }
        )
      }
    } else {
      // 只有发布页 —— 打开浏览器喵
      builder.setPositiveButton("查看发布页") { _, _ ->
        runCatching {
          startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(info.pageUrl)))
        }
      }
    }

    builder.show()
  }

  /**
   * 启动时按用户偏好处理 chroot 挂载喵。
   *
   * - 已挂载：跳过
   * - MODE_AUTO：后台自动挂载，Toast 提示结果
   * - MODE_ASK：弹确认框，用户点头再挂
   * - MODE_NEVER：不动
   */
  private fun maybeMountChroot() {
    ChrootManager.init(this)
    // 关键喵：先自愈 /proc，再判断是否已挂载喵。
    // 顺序不能反：isMounted() 现在会检查 /proc 是否有内容，
    // 如果 /proc 是空的，isMounted() 就是 false，
    // 于是会跳过 mount() —— 而 mount() 里才有 ensureProc()，
    // 就形成了「永远修不好」的死循环喵。
    runCatching { ChrootManager.ensureProc() }
    // 诊断日志写到 App 自己的目录，方便用 /proc/<pid>/root 读喵
    runCatching {
      java.io.File(filesDir, "kali_diag.log").writeText(
        "maybeMountChroot: mounted=${ChrootManager.isMounted()} mode=${ChrootManager.mode()}\n"
      )
    }
    android.util.Log.i("NhKali", "maybeMountChroot: mounted=${ChrootManager.isMounted()} mode=${ChrootManager.mode()}")
    // 已挂载：确保终端环境也切到 Kali（可能是上次挂了但没切）喵
    if (ChrootManager.isMounted()) {
      ensureKaliTerminal()
      return
    }

    when (ChrootManager.mode()) {
      ChrootManager.MODE_AUTO -> {
        val result = ChrootManager.mount()
        Toast.makeText(this, result.second, Toast.LENGTH_SHORT).show()
        if (result.first) ensureKaliTerminal()
      }
      ChrootManager.MODE_ASK -> {
        MaterialAlertDialogBuilder(this, R.style.DialogStyle)
          .setTitle(R.string.chroot_mount_title)
          .setMessage(R.string.chroot_mount_message)
          .setPositiveButton(R.string.chroot_mount_ok) { _, _ ->
            val result = ChrootManager.mount()
            Toast.makeText(this, result.second, Toast.LENGTH_SHORT).show()
            if (result.first) ensureKaliTerminal()
          }
          .setNeutralButton(R.string.chroot_mount_always) { _, _ ->
            ChrootManager.setMode(ChrootManager.MODE_AUTO)
            val result = ChrootManager.mount()
            Toast.makeText(this, result.second, Toast.LENGTH_SHORT).show()
            if (result.first) ensureKaliTerminal()
          }
          .setNegativeButton(android.R.string.no, null)
          .show()
      }
      ChrootManager.MODE_NEVER -> Unit
    }
  }

  /**
   * 确保新会话进的是 Kali 环境而不是 Android shell 喵。
   *
   * 这是官方 NHLauncher 的第二步（`assets/bin_aarch64/kali`）喵：
   * 挂载只解决"文件系统在不在"，不解决"会话是不是 Kali"——
   * 后者才是 `claude` 报 `Path "/root" does not exist` 的根因喵。
   */
  private fun ensureKaliTerminal() {
    // 关键喵：每次都先确保 chroot 的 /proc 真的有内容喵。
    // /proc 空了的话，chroot 里就没有 /proc/self/cwd，
    // claude（Node SEA）靠它定位工作目录，拿不到就报
    // "Can't access working directory /root" 喵。
    runCatching { ChrootManager.ensureProc() }

    // 关键喵：先把历史遗留的「初始命令」清掉喵。
    // 早期版本把 chroot 切换写进了初始命令，导致每次开终端都刷一长串
    // export，还会引用本 ROM 上不存在的 /system/bin/chroot，
    // 终端直接报 "no such file or directory" 然后退出（代码 127）喵。
    // 官方走的是 executablePath + assets/bin_<arch>/kali 脚本，
    // 初始命令必须始终为空喵。
    val cleaned = KaliSession.cleanupLegacyInitialCommand(this)
    if (cleaned) {
      android.util.Log.i("NhKali", "legacy initial command cleaned")
    }

    if (!ChrootManager.isMounted()) return
    // sdcard 偶尔会被别的流程解掉，顺手补一下喵
    ChrootManager.ensureSdcard()
    val applied = KaliSession.enableKaliTerminal(this)
    android.util.Log.i("NhKali", "enableKaliTerminal -> $applied")
    if (applied && !KaliSession.isEnabled(this)) {
      Toast.makeText(this, R.string.kali_term_switched, Toast.LENGTH_SHORT).show()
    }
  }

  /** chroot 挂载设置对话框喵：自动 / 询问 / 不挂载 / 立即挂载 / 卸载 */
  private fun showChrootSettingsDialog() {
    ChrootManager.init(this)
    val modes = arrayOf("自动挂载", "每次询问", "不挂载", "立即挂载", "立即卸载")
    val mountState = if (ChrootManager.isMounted()) "已挂载" else "未挂载"
    MaterialAlertDialogBuilder(this, R.style.DialogStyle)
      .setTitle("Kali Chroot 挂载（当前：$mountState）")
      .setItems(modes) { _, which ->
        when (which) {
          0 -> ChrootManager.setMode(ChrootManager.MODE_AUTO)
          1 -> ChrootManager.setMode(ChrootManager.MODE_ASK)
          2 -> ChrootManager.setMode(ChrootManager.MODE_NEVER)
          3 -> {
            val r = ChrootManager.mount()
            Toast.makeText(this, r.second, Toast.LENGTH_SHORT).show()
          }
          4 -> {
            val r = ChrootManager.unmount()
            Toast.makeText(this, r.second, Toast.LENGTH_SHORT).show()
          }
        }
        toolPanel.refresh()
      }
      .setNegativeButton(android.R.string.no, null)
      .show()
  }

  // ===================== 工具侧滑面板（NHLauncher 移植） =====================

  /**
   * 挂载工具面板。
   *
   * 面板本身不碰终端：它只把"用户点了哪个工具"回传上来，
   * 由 [activeSession] 取当前 TermTab 的 TerminalSession，交给 [ToolExecutor] 执行。
   * 这样终端渲染链路（TerminalView / TerminalRenderer / pty）一行都不用改。
   */
  private fun setupToolPanel() {
    mainDrawer = findViewById(R.id.main_drawer)
    ToolRepository.init(this)

    toolPanel = ToolPanelController(findViewById(R.id.tool_drawer), object : ToolPanelController.Callbacks {
      override fun onToolInvoked(tool: ToolEntry): Boolean {
        val written = ToolExecutor.run(this@NeoTermActivity, activeSession(), tool)
        // 就地写入时把面板收起来，让用户直接看到命令在终端里跑
        if (written) {
          closeToolPanel()
        }
        return written
      }

      override fun onGraphicTool(tool: GraphicTools.GraphicTool) {
        // 反弹 Shell 接收端喵：不走「把命令送进当前终端」那条路喵。
        //
        // 为什么喵：rrecv 用 stdin/stdout 跟 socket 双向转发，
        // **必须独占一个真终端**。用 setsid 把它扔后台，它拿不到
        // 可读的 stdin，目标机连上来也没法交互，而且当前终端会立刻
        // 回到提示符，看起来像「什么都没发生」喵。
        // 所以这里新开一个专用 Kali 会话，让 rrecv 在前台跑喵。
        if (tool.id == "rrecv") {
          startRrecvSession()
          return
        }
        // 代码编辑器走独立 Activity 喵
        if (tool.id == "editor") {
          val intent = Intent(this@NeoTermActivity, com.offsec.nhterm.ui.editor.EditorActivity::class.java)
          editorLauncher.launch(intent)
          return
        }
        // 弹图形化表单，填好后把生成的命令送进终端喵
        GraphicToolDialog(this@NeoTermActivity, tool) { cmd ->
          val entry = ToolEntry(
            system = 1,
            category = ToolCategories.GRAPHIC_ID.toString(),
            name = GraphicTools.nameOf(tool, ToolI18n.isEnglish()),
            description = "",
            command = cmd,
            icon = "",
            usage = 0,
          )
          if (ToolExecutor.run(this@NeoTermActivity, activeSession(), entry)) {
            closeToolPanel()
          }
        }.show()
      }

      override fun onNhCenter() {
        // 打开 NetHunter 图形化功能中心喵
        startActivity(android.content.Intent(
          this@NeoTermActivity,
          com.offsec.nhterm.ui.nh.NhCenterActivity::class.java,
        ))
      }

      override fun onDolphyCenter() {
        startActivity(android.content.Intent(
          this@NeoTermActivity,
          com.offsec.nhterm.dolphy.DolphyCenterActivity::class.java,
        ))
      }

      override fun onChrootSettings() {
        showChrootSettingsDialog()
      }

      override fun onOpenSsh() {
        closeToolPanel()
        startActivity(Intent(this@NeoTermActivity, com.offsec.nhterm.ssh.SshConnectActivity::class.java))
      }

      override fun onOpenEditor() {
        closeToolPanel()
        editorLauncher.launch(
          Intent(this@NeoTermActivity, com.offsec.nhterm.ui.editor.EditorActivity::class.java)
        )
      }

      override fun onAppearanceRequested() {
        PanelAppearanceDialog(this@NeoTermActivity) {
          // 只重建列表 + 调整已有玻璃底的 alpha，不重抓背景喵。
          // 原因：此时面板是打开状态，再抓一次会把面板自己抓进背景，
          // 造成"越调越花"的假象喵。
          toolPanel.refresh()
          toolPanel.updateGlassAlpha()
          applyToolPanelFabVisibility()
        }.show()
      }

      override fun onAiSettings() {
        // AI 设置放在汉堡菜单里，和背景设置并排喵
        startActivity(Intent(this@NeoTermActivity, com.offsec.nhterm.ai.AiSettingsActivity::class.java))
      }

      override fun onOpenAiAgent() {
        // 工具箱里的兜底入口喵：没悬浮窗权限也能开面板喵
        com.offsec.nhterm.ai.AiOverlayHost.openPanelDirect(this@NeoTermActivity)
      }

      override fun onAiBubbleToggled() {
        val on = !com.offsec.nhterm.ai.AiConfig.bubbleEnabled(this@NeoTermActivity)
        com.offsec.nhterm.ai.AiConfig.setBubbleEnabled(this@NeoTermActivity, on)
        com.offsec.nhterm.ai.AiOverlayHost.applyBubbleToggle(this@NeoTermActivity)
        toolPanel.refreshAiBubbleChip()
        Toast.makeText(
          this@NeoTermActivity,
          if (on) "AI 悬浮球已开启" else "AI 悬浮球已关闭",
          Toast.LENGTH_SHORT,
        ).show()
      }

      override fun onThemeToggled() {
        val mode = ThemeManager.toggle()
        applyToolbarTheme()
        val msg = if (mode == ThemeManager.GLASS) "已切换到液态玻璃界面" else "已切换到经典 NetHunter 界面"
        Toast.makeText(this@NeoTermActivity, msg, Toast.LENGTH_SHORT).show()
      }

      override fun onCloseRequested() {
        closeToolPanel()
      }
    })
    toolPanel.bind()

    findViewById<View>(R.id.tool_panel_button).setOnClickListener { openToolPanel() }
    applyToolPanelFabVisibility()

    // 抽屉滑出时先把输入法收起来，避免软键盘顶在面板上
    mainDrawer.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
      override fun onDrawerOpened(drawerView: View) {
        currentFocus?.clearFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(drawerView.windowToken, InputMethodManager.HIDE_NOT_ALWAYS)
        // 抽屉打开时锁住拖拽喵。
        //
        // 为什么必须锁喵：
        //   DrawerLayout 的 onInterceptTouchEvent 在子 View 之前执行，
        //   chips / 分类栏的 requestDisallowInterceptTouchEvent 只能挡住
        //   MOVE，挡不住父级已经做出的拦截判断 —— 表现就是
        //   「第一次横滑被抽屉吃掉，得先左滑再右滑才滑得动」喵。
        //   LOCK_MODE_LOCKED_OPEN 让 DrawerLayout 放弃拖拽判定，
        //   手势完整交给内部的横向滚动容器喵。
        //
        // 抽屉仍可用 X 按钮或点击遮罩关闭喵。
        mainDrawer.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_OPEN, GravityCompat.START)
      }

      override fun onDrawerClosed(drawerView: View) {
        // 关键修复喵：抽屉关闭后设为 LOCK_MODE_LOCKED_CLOSED，
        // 让 DrawerLayout 完全不参与手势分发。
        // 否则它会持续尝试截获屏幕左缘的横向滑动，
        // 把 TabSwitcher 的标签翻页手势抢走 —— 标签就划不动了喵。
        mainDrawer.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED, GravityCompat.START)
        toolPanel.clearSearchFocus()
        // 回到终端时把焦点还给 TerminalView，否则要再点一次才能敲字
        (tabSwitcher.selectedTab as? TermTab)?.termData?.termView?.requestFocus()
      }
    })
  }

  /** 按设置显示/隐藏悬浮工具箱按钮喵 */
  private fun applyToolPanelFabVisibility() {
    val btn = findViewById<View>(R.id.tool_panel_button) ?: return
    PanelAppearance.init(this)
    btn.visibility = if (PanelAppearance.showFab()) View.VISIBLE else View.GONE
  }

  // 左缘右滑打开工具箱的触摸跟踪喵
  private var drawerEdgeDownX = 0f
  private var drawerEdgeDownY = 0f
  private var drawerEdgeTracking = false
  private var drawerEdgeOpened = false
  private var gestureExclusionApplied = false

  /**
   * 左缘右滑拉出侧边栏喵。
   *
   * 注意喵：安卓全面屏手势的「返回」优先识别屏幕最左缘的一条窄带，
   * 之前只把判定区设成 20dp，99% 会被系统侧边返回抢走，甚至直接退出 App 喵。
   *
   * 现在这样处理喵：
   *   1. 判定区扩大到「顶部工具栏整条」+「左上角 60dp x 180dp」；
   *   2. 通过 WindowInsets 的 systemGestureExclusionRects 把左上角
   *      这块告诉系统「这里请交给 App 处理」，等于给侧滑开了一扇门喵；
   *   3. 0~200dp 是安卓允许的最大 exclusion 高度，正好覆盖工具栏喵。
   */
  // ==================== 双击屏幕快捷命令菜单喵 ====================

  private var quickCmdOverlay: com.offsec.nhterm.tools.QuickCommandOverlay? = null
  private var lastTapTime = 0L
  private var lastTapX = 0f
  private var lastTapY = 0f

  /** 把命令直接输入当前终端会话并执行（带换行）喵 */
  private fun sendQuickCommandToTerminal(cmd: String) {
    val tab = tabSwitcher.selectedTab as? TermTab
    val session = tab?.termData?.termSession
    if (session != null) {
      runCatching {
        val bytes = (cmd + "\n").toByteArray(Charsets.UTF_8)
        session.write(bytes, 0, bytes.size)
        tab.termData.termView?.requestFocus()
      }.onFailure {
        android.widget.Toast.makeText(this, "命令输入失败: ${it.message}", android.widget.Toast.LENGTH_SHORT).show()
      }
    } else {
      // 当前不是终端会话 → 提示并新建一个 Kali 会话执行喵
      android.widget.Toast.makeText(this, "当前不是终端会话，请先切到终端标签", android.widget.Toast.LENGTH_SHORT).show()
    }
  }

  /** 检测双击（间隔 < 300ms，位移 < 36px，且不在工具栏区域）喵 */
  private fun trackDoubleTap(ev: MotionEvent) {
    if (ev.actionMasked != MotionEvent.ACTION_DOWN) return
    val now = android.os.SystemClock.uptimeMillis()
    val dx = ev.x - lastTapX
    val dy = ev.y - lastTapY
    val dist2 = dx * dx + dy * dy
    val isDouble = (now - lastTapTime) < 300L && dist2 < 36f * 36f &&
      !(toolbar.visibility == View.VISIBLE && ev.y <= toolbar.height + 16f)
    lastTapTime = now
    lastTapX = ev.x
    lastTapY = ev.y
    if (isDouble) {
      lastTapTime = 0L
      if (quickCmdOverlay == null) {
        quickCmdOverlay = com.offsec.nhterm.tools.QuickCommandOverlay(this) { cmd ->
          sendQuickCommandToTerminal(cmd)
        }
      }
      quickCmdOverlay?.toggle()
    }
  }

  override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
    runCatching { trackDoubleTap(ev) }
    val density = resources.displayMetrics.density
    val toolbarPx = if (toolbar.visibility == View.VISIBLE && toolbar.height > 0) {
      toolbar.height.toFloat()
    } else {
      64f * density
    }
    val edgePx = 60f * density
    val topLeftHeightPx = 180f * density

    val inTopToolbar = ev.y <= toolbarPx + 8f * density
    val inTopLeftEdge = ev.x <= edgePx && ev.y <= topLeftHeightPx
    val drawerOpen = this::mainDrawer.isInitialized &&
      mainDrawer.isDrawerOpen(GravityCompat.START)

    when (ev.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        drawerEdgeDownX = ev.x
        drawerEdgeDownY = ev.y
        drawerEdgeTracking = (inTopToolbar || inTopLeftEdge) && !drawerOpen
        drawerEdgeOpened = false
      }
      MotionEvent.ACTION_MOVE -> {
        if (drawerEdgeTracking && !drawerEdgeOpened) {
          val dx = ev.x - drawerEdgeDownX
          val dy = ev.y - drawerEdgeDownY
          if (dx > 60f * density && dx > kotlin.math.abs(dy) * 1.3f) {
            drawerEdgeOpened = true
            openToolPanel()
            return true
          }
        }
      }
      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
        drawerEdgeTracking = false
      }
    }
    return super.dispatchTouchEvent(ev)
  }

  /**
   * 把左上角一块区域注册为「系统手势排除区」喵。
   *
   * 只有 Android 10(API 29)+ 支持；在 Android 10 以下没有系统侧滑返回，
   * 不需要处理喵。
   */
  private fun applySystemGestureExclusion() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
    if (gestureExclusionApplied) return
    val density = resources.displayMetrics.density
    val decor = window.decorView
    decor.post {
      if (gestureExclusionApplied) return@post
      runCatching {
        // 左上角 60dp x 180dp：覆盖侧滑判定区 + 顶部工具栏喵
        val rect = android.graphics.Rect(
          0, 0,
          (60 * density).toInt(),
          (180 * density).toInt(),
        )
        decor.setSystemGestureExclusionRects(listOf(rect))
        gestureExclusionApplied = true
      }
    }
  }

  private fun openToolPanel() {
    if (!this::mainDrawer.isInitialized) return
    toolPanel.refresh()
    // 先抓背景生成玻璃底，再滑出面板喵
    toolPanel.applyGlassBackdrop(this)
    // LOCK_MODE_LOCKED_CLOSED 下 openDrawer 不生效，先临时解锁喵
    mainDrawer.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START)
    mainDrawer.openDrawer(GravityCompat.START)
  }

  /**
   * 应用当前外观模式到 toolbar 喵。
   * 玻璃模式：半透明玻璃底 + 玻璃字；经典模式：原生 #111111 + 白字。
   */
  private fun applyToolbarTheme() {
    ThemeManager.init(this)
    // 全局玻璃底：整个窗口也铺一层，让工具栏/菜单透出喵
    GlassStyle.applyWindowGlass(this)
    if (ThemeManager.isGlass()) {
      toolbar.setBackgroundResource(R.color.glass_toolbar_background)
      toolbar.setTitleTextColor(
        androidx.core.content.ContextCompat.getColor(this, R.color.glass_on_surface)
      )
    } else {
      toolbar.setBackgroundResource(R.color.colorPrimary)
      toolbar.setTitleTextColor(
        androidx.core.content.ContextCompat.getColor(this, R.color.textColor)
      )
    }
  }

  private fun closeToolPanel() {
    if (!this::mainDrawer.isInitialized) return
    if (mainDrawer.isDrawerOpen(GravityCompat.START)) {
      // 先解锁再关，避免 LOCK_MODE_LOCKED_OPEN 下 closeDrawer 不生效喵
      mainDrawer.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START)
      mainDrawer.closeDrawer(GravityCompat.START)
    }
  }

  /**
   * 取"当前应该被写入命令"的会话。
   *
   * 只有 TermTab（真终端）有 TerminalSession；X 会话和标签总览页返回 null，
   * 此时 ToolExecutor 会自动退回 Bridge Intent 新建会话。
   */
  /** 当前标签页的终端视图喵（用于搜索等只读操作）喵 */
  private fun activeTerminalView(): com.offsec.nhterm.frontend.session.view.TerminalView? {
    val tab = tabSwitcher.selectedTab as? TermTab ?: return null
    return tab.termData.termView
  }

  private fun activeSession(): TerminalSession? {
    val tab = tabSwitcher.selectedTab as? TermTab ?: return null
    val session = tab.termData.termSession ?: return null
    return if (session.isRunning) session else null
  }

  private fun toggleToolbar(toolbar: Toolbar?, visible: Boolean) {
    if (toolbar == null) {
      return
    }

    if (NeoPreference.isFullScreenEnabled()
      || NeoPreference.isHideToolbarEnabled()
    ) {
      val toolbarHeight = toolbar.height.toFloat()
      val translationY = if (visible) 0.toFloat() else -toolbarHeight
      if (visible) {
        toolbar.visibility = View.VISIBLE
        toolbar.animate()
          .translationY(translationY)
          .start()
      } else {
        toolbar.animate()
          .translationY(translationY)
          .withEndAction {
            toolbar.visibility = View.GONE
          }
          .start()
      }
    }
  }

  /** JSON 字符串转义喵（给 Agent 会话列表用）喵 */
  private fun escJson(s: String): String =
    s.replace("\\", "\\\\").replace("\"", "\\\"")
      .replace("\n", "\\n").replace("\r", "\\r")

  override fun onCreateOptionsMenu(menu: Menu?): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      menuInflater.inflate(R.menu.menu_main, menu)
    } else {
      menuInflater.inflate(R.menu.older_menu_main, menu)
    }

    // 同步悬浮球开关的勾选状态喵
    menu?.findItem(R.id.menu_item_ai_bubble)?.isChecked =
      com.offsec.nhterm.ai.AiConfig.bubbleEnabled(this)

    // 玻璃模式：彻底关掉系统 overflow，改用自己的玻璃菜单喵。
    // 系统菜单的窗口背景由 framework 绘制，改不成"透下层的玻璃"，
    // 所以只能整个替换掉 —— 否则永远会有黑底菜单喵。
    if (GlassStyle.enabled(this)) {
      menu?.let { m ->
        for (i in 0 until m.size()) {
          val item = m.getItem(i)
          // 关键喵：只隐藏 overflow 里的纯文本项，
          // **绝不能隐藏多会话切换按钮**（TabSwitcherButton）——
          // 它是 toolbar 上那个显示会话数的小方块，经典模式一直都在喵。
          // 判断要按 id 来，不能靠 actionView ——
          // AppCompat 是在本方法返回之后才把 actionLayout inflate 成 actionView，
          // 那时 actionView 还是 null 喵。
          val isTabSwitcher = item.itemId == R.id.toggle_tab_switcher_menu_item
          if (!isTabSwitcher) item.isVisible = false
        }
      }
      toolbar.post { overlayGlassOverflow() }
    }

    // 系统 overflow 保留原样（功能完整），玻璃化通过主题与
    // GlassStyle 统一处理，避免自绘按钮与系统按钮位置冲突喵。

    TabSwitcher.setupWithMenu(
      tabSwitcher, toolbar.menu,
      {
        if (!tabSwitcher.isSwitcherShown) {
          val imm = this@NeoTermActivity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
          if (imm.isActive && tabSwitcher.selectedTab is TermTab) {
            val tab = tabSwitcher.selectedTab as TermTab
            tab.requireHideIme()
          }
          toggleSwitcher(showSwitcher = true, easterEgg = true)
        } else {
          toggleSwitcher(showSwitcher = false, easterEgg = true)
        }
      },
    )
    return true
  }

  /**
   * 在 toolbar 上放一个自绘的三点按钮，点开是玻璃菜单喵。
   *
   * 为什么必须自绘：系统 overflow 的窗口背景由 framework 控制，
   * 无法做成"透出下层的玻璃"，只能自己用 PopupWindow 画喵。
   */
  /**
   * 用自绘玻璃按钮"覆盖"系统三点喵。
   *
   * 为什么不直接隐藏系统菜单：
   *   ActionBar 的 overflow 是本 App 唯一能弹出菜单的途径
   *   （menu_main 里有多级子菜单），完全自绘要重写整套菜单逻辑；
   *   而系统 overflow 的窗口背景是 framework 画的，改不成玻璃喵。
   *
   * 折中方案：系统三点的图标设为透明（点不到看不见），
   * 在它上面叠一个自绘玻璃按钮，视觉与交互都变成我们的喵。
   */
  /**
   * 玻璃模式下的三点按钮喵。
   *
   * 系统 overflow 已被整体隐藏（见 onCreateOptionsMenu），
   * 这里只放一个自绘的玻璃按钮，点开是 GlassMenuPopup喵。
   */
  private fun overlayGlassOverflow() {
    if (!GlassStyle.enabled(this)) return
    if (toolbar.findViewWithTag<View>("glass_overflow_overlay") != null) return

    val glassBtn = android.widget.ImageView(this).apply {
      tag = "glass_overflow_overlay"
      setImageResource(R.drawable.ic_glass_more)
      setColorFilter(
        androidx.core.content.ContextCompat.getColor(this@NeoTermActivity, R.color.glass_on_surface)
      )
      val p = GlassStyle.dp(this@NeoTermActivity, 11)
      setPadding(p, p, p, p)
      setOnClickListener { showGlassOverflow(it) }
    }
    JellyTouch.attach(glassBtn)
    val lp = androidx.appcompat.widget.Toolbar.LayoutParams(
      GlassStyle.dp(this@NeoTermActivity, 42),
      GlassStyle.dp(this@NeoTermActivity, 42),
    )
    lp.gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
    toolbar.addView(glassBtn, lp)
  }

  private fun installGlassOverflowButton() {
    if (!GlassStyle.enabled(this)) return
    if (toolbar.findViewWithTag<View>("glass_overflow") != null) return

    val btn = android.widget.ImageView(this).apply {
      tag = "glass_overflow"
      setImageResource(R.drawable.ic_glass_more)
      setColorFilter(
        androidx.core.content.ContextCompat.getColor(this@NeoTermActivity, R.color.glass_on_surface)
      )
      val p = GlassStyle.dp(this@NeoTermActivity, 11)
      setPadding(p, p, p, p)
      setOnClickListener { showGlassOverflow(it) }
    }
    JellyTouch.attach(btn)
    val lp = androidx.appcompat.widget.Toolbar.LayoutParams(
      GlassStyle.dp(this@NeoTermActivity, 42),
      GlassStyle.dp(this@NeoTermActivity, 42),
    )
    lp.gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
    toolbar.addView(btn, lp)
  }

  private var glassOverflow: com.offsec.nhterm.tools.GlassMenuPopup? = null

  private fun showGlassOverflow(anchor: View) {
    val items = listOf(
      com.offsec.nhterm.tools.GlassMenuPopup.Item(1, getString(R.string.new_session), "＋"),
      com.offsec.nhterm.tools.GlassMenuPopup.Item(2, getString(R.string.new_emergency_session), "⚡"),
      com.offsec.nhterm.tools.GlassMenuPopup.Item(3, getString(R.string.new_bash_session), "＞"),
      com.offsec.nhterm.tools.GlassMenuPopup.Item(4, getString(R.string.new_root_session), "＃"),
      com.offsec.nhterm.tools.GlassMenuPopup.Item(5, getString(R.string.package_settings), "▣"),
      // 悬浮球开关喵（AI 设置本身在「设置」页里）喵
      com.offsec.nhterm.tools.GlassMenuPopup.Item(
        8,
        getString(
          if (com.offsec.nhterm.ai.AiConfig.bubbleEnabled(this)) R.string.ai_bubble_on
          else R.string.ai_bubble_off
        ),
        "◉",
      ),
      // AI 助手喵：直接开面板，不依赖悬浮球开关喵
      com.offsec.nhterm.tools.GlassMenuPopup.Item(
        9,
        getString(R.string.menu_ai_agent),
        "✦",
      ),
      com.offsec.nhterm.tools.GlassMenuPopup.Item(6, getString(R.string.settings), "⚙"),
    )
    glassOverflow?.dismiss()
    glassOverflow = com.offsec.nhterm.tools.GlassMenuPopup(this, anchor).also { popup ->
      popup.show(items) { id ->
        when (id) {
          1 -> addNewNetHunterSession("Kali Shell")
          2 -> addNewEmergencySession("Emergency Shell")
          3 -> addNewAndroidSession("Android Shell")
          4 -> addNewRootSession("Root Shell")
          5 -> startActivity(Intent(this, PackageManagerActivity::class.java))
          6 -> startActivity(Intent(this, SettingActivity::class.java))
          9 -> {
            // 直接从菜单开 Agent 面板 —— 没悬浮窗权限也能用喵
            com.offsec.nhterm.ai.AiOverlayHost.openPanelDirect(this)
          }
          8 -> {
            val on = !com.offsec.nhterm.ai.AiConfig.bubbleEnabled(this)
            com.offsec.nhterm.ai.AiConfig.setBubbleEnabled(this, on)
            com.offsec.nhterm.ai.AiOverlayHost.applyBubbleToggle(this)
            Toast.makeText(
              this,
              if (on) "AI 悬浮球已开启" else "AI 悬浮球已关闭",
              Toast.LENGTH_SHORT,
            ).show()
          }
        }
      }
    }
  }

  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    return when (item.itemId) {
      R.id.menu_item_ai_agent -> {
        com.offsec.nhterm.ai.AiOverlayHost.openPanelDirect(this)
        true
      }
      R.id.menu_item_ai_bubble -> {
        // 切换悬浮球开关喵（菜单项带勾选状态）喵
        val on = !com.offsec.nhterm.ai.AiConfig.bubbleEnabled(this)
        com.offsec.nhterm.ai.AiConfig.setBubbleEnabled(this, on)
        com.offsec.nhterm.ai.AiOverlayHost.applyBubbleToggle(this)
        item.isChecked = on
        Toast.makeText(
          this,
          if (on) "AI 悬浮球已开启" else "AI 悬浮球已关闭",
          Toast.LENGTH_SHORT,
        ).show()
        true
      }
      R.id.menu_item_settings -> {
        startActivity(Intent(this, SettingActivity::class.java))
        true
      }
      R.id.menu_item_new_session -> {
        addNewNetHunterSession("Kali Shell")
        true
      }
      R.id.menu_item_new_emergency_session -> {
        addNewEmergencySession("Emergency Shell")
        true
      }
      R.id.menu_item_new_bash_session -> {
        addNewAndroidSession("Android Shell")
        true
      }
      R.id.menu_item_new_root_session -> {
        addNewRootSession("Root Shell")
        true
      }
      R.id.menu_item_search_output -> {
        // 搜索当前会话的滚动缓冲区喵
        val view = activeTerminalView()
        if (view != null) {
          view.showSearchDialog()
        } else {
          Toast.makeText(this, R.string.search_no_session, Toast.LENGTH_SHORT).show()
        }
        true
      }
      R.id.menu_item_package_settings -> {
        startActivity(Intent(this, PackageManagerActivity::class.java))
        true
      }
      else -> item.let { super.onOptionsItemSelected(it) }
    }
  }

  override fun onPause() {
    quickCmdOverlay?.dismiss()
    super.onPause()
    com.offsec.nhterm.ai.AiOverlayHost.unbind(this)
    val tab = tabSwitcher.selectedTab as NeoTab?
    tab?.onPause()
  }

  override fun onResume() {
    applySystemGestureExclusion()
    super.onResume()
    // AI Agent 的会话桥接喵：让模型能列出/新建会话喵
    com.offsec.nhterm.ai.AgentHostBridge.sessionLister = {
      buildString {
        append("{\"sessions\":[")
        val sessions = termService?.sessions ?: emptyList()
        append(sessions.mapIndexed { i, sess ->
          "{\"id\":\"${escJson(sess.mHandle)}\",\"name\":\"${escJson(sess.mSessionName)}\",\"running\":${sess.isRunning}}"
        }.joinToString(","))
        append("],\"count\":").append(sessions.size).append("}")
      }
    }
    com.offsec.nhterm.ai.AgentHostBridge.sessionCreator = { type ->
      try {
        when (type) {
          "android" -> addNewAndroidSession("Android Shell")
          "root" -> addNewRootSession("Root Shell")
          else -> addNewNetHunterSession("Kali Shell")
        }
        "{\"success\":true,\"type\":\"$type\"}"
      } catch (e: Throwable) {
        "{\"error\":\"${escJson(e.message ?: "新建会话失败")}\"}"
      }
    }
    // 让 AI 能触发界面重建（应用外观/语言变更）喵
    com.offsec.nhterm.ai.AgentHostBridge.recreator = {
      runOnUiThread { recreate() }
    }
    // 让 AI 能列/换配色方案喵
    com.offsec.nhterm.ai.AgentHostBridge.colorSchemeLister = {
      try {
        val comp = ComponentManager.getComponent<
          com.offsec.nhterm.component.colorscheme.ColorSchemeComponent>()
        val names = comp.getColorSchemeNames()
        val arr = org.json.JSONArray()
        names.forEach { arr.put(it) }
        org.json.JSONObject()
          .put("schemes", arr)
          .put("current", comp.getCurrentColorSchemeName())
          .toString()
      } catch (e: Throwable) {
        "{\"schemes\":[],\"note\":\"${escJson(e.message ?: "取配色失败")}\"}"
      }
    }
    com.offsec.nhterm.ai.AgentHostBridge.colorSchemeApplier = { name ->
      try {
        val comp = ComponentManager.getComponent<
          com.offsec.nhterm.component.colorscheme.ColorSchemeComponent>()
        comp.setCurrentColorScheme(name)
        runOnUiThread { recreate() }
        true
      } catch (e: Throwable) {
        false
      }
    }
    // 让 AI 能改终端字号喵
    com.offsec.nhterm.ai.AgentHostBridge.fontSizeSetter = { size ->
      try {
        PreferenceManager.getDefaultSharedPreferences(this)
          .edit()
          .putInt(com.offsec.nhterm.component.config.NeoPreference.KEY_FONT_SIZE, size)
          .apply()
        runOnUiThread { recreate() }
        true
      } catch (e: Throwable) {
        false
      }
    }
    com.offsec.nhterm.ai.AiOverlayHost.bind(this)
    PreferenceManager.getDefaultSharedPreferences(this)
      .registerOnSharedPreferenceChangeListener(this)
    tabSwitcher.addListener(
      object : TabSwitcherListener {
        override fun onSwitcherShown(tabSwitcher: TabSwitcher) {
          toolbar.setNavigationIcon(R.drawable.ic_add_box_white_24dp)
          toolbar.setNavigationOnClickListener(addSessionListener)
          toolbar.setBackgroundResource(android.R.color.transparent)
          toolbar.animate().alpha(0f).setDuration(300).withEndAction {
            toolbar.alpha = 1f
          }.start()
        }

        override fun onSwitcherHidden(tabSwitcher: TabSwitcher) {
          toolbar.navigationIcon = null
          toolbar.setNavigationOnClickListener(null)
          applyToolbarTheme()
        }

        override fun onSelectionChanged(tabSwitcher: TabSwitcher, selectedTabIndex: Int, selectedTab: Tab?) {
          if (selectedTab is TermTab && selectedTab.termData.termSession != null) {
            NeoPreference.storeCurrentSession(selectedTab.termData.termSession!!)
          }
        }

        override fun onTabAdded(tabSwitcher: TabSwitcher, index: Int, tab: Tab, animation: Animation) {
          update_colors()
        }

        override fun onTabRemoved(tabSwitcher: TabSwitcher, index: Int, tab: Tab, animation: Animation) {
          if (tab is TermTab) {
            SessionRemover.removeSession(termService, tab)
          } else if (tab is XSessionTab) {
            SessionRemover.removeXSession(termService, tab)
          }
        }

        override fun onAllTabsRemoved(tabSwitcher: TabSwitcher, tabs: Array<out Tab>, animation: Animation) {
        }
      },
    )

    val tab = tabSwitcher.selectedTab as NeoTab?
    tab?.onResume()
  }

  override fun onStart() {
    super.onStart()
    EventBus.getDefault().register(this)
    (tabSwitcher.selectedTab as NeoTab?)?.onStart()
  }

  override fun onStop() {
    super.onStop()
    // After stopped, window locations may changed
    // Rebind it at next time.
    forEachTab<TermTab> { it.resetAutoCompleteStatus() }
    val tab = tabSwitcher.selectedTab as NeoTab?
    tab?.onStop()
    EventBus.getDefault().unregister(this)
  }

  override fun onDestroy() {
    super.onDestroy()
    val tab = tabSwitcher.selectedTab as NeoTab?
    tab?.onDestroy()
    PreferenceManager.getDefaultSharedPreferences(this)
      .unregisterOnSharedPreferenceChangeListener(this)

    if (termService != null) {
      if (termService!!.sessions.isEmpty()) {
        termService!!.stopSelf()
      }
      termService = null
    }
    unbindService(this)
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    val tab = tabSwitcher.selectedTab as NeoTab?
    tab?.onWindowFocusChanged(hasFocus)
  }

  override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
    when (keyCode) {
      KeyEvent.KEYCODE_BACK -> {
        // 侧滑面板开着时，返回键先收面板，不要直接退到标签总览
        if (this::mainDrawer.isInitialized &&
          mainDrawer.isDrawerOpen(GravityCompat.START)
        ) {
          closeToolPanel()
          return true
        }
        if (event?.action == KeyEvent.ACTION_DOWN && tabSwitcher.isSwitcherShown && tabSwitcher.count > 0) {
          toggleSwitcher(showSwitcher = false, easterEgg = false)
          return true
        }
      }
      KeyEvent.KEYCODE_MENU -> {
        if (toolbar.isOverflowMenuShowing) {
          toolbar.hideOverflowMenu()
        } else {
          toolbar.showOverflowMenu()
        }
        return true
      }
    }
    return super.onKeyDown(keyCode, event)
  }

  override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    when (requestCode) {
      NeoPermission.REQUEST_APP_PERMISSION -> {
        if (grantResults.isEmpty()
          || grantResults[0] != PackageManager.PERMISSION_GRANTED
        ) {
          MaterialAlertDialogBuilder(this, R.style.DialogStyle)
            .setMessage(R.string.permission_denied)
            .setPositiveButton(
              android.R.string.ok,
            ) { _: DialogInterface, _: Int ->
              finish()
            }
            .show()
        }
        return
      }
    }
  }

  override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
    if (key == getString(R.string.key_ui_fullscreen)) {
      setFullScreenMode(NeoPreference.isFullScreenEnabled())
    } else if (key == getString(R.string.key_customization_color_scheme)) {
      if (tabSwitcher.count > 0) {
        val tab = tabSwitcher.selectedTab
        if (tab is TermTab) {
          tab.updateColorScheme()
        }
      }
    }
  }

  override fun onServiceDisconnected(name: ComponentName?) {
    if (termService != null) {
      finish()
    }
  }

  @RequiresApi(Build.VERSION_CODES.P)
  override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
    termService = (service as NeoTermService.NeoTermBinder).service
    if (termService == null) {
      finish()
      return
    }

    if (!isRecreating()) {
      enterMain()
      update_colors()
    }
  }

  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    when (requestCode) {
      REQUEST_SETUP -> {
        when (resultCode) {
          RESULT_OK -> enterMain()
          RESULT_CANCELED -> {
            setSystemShellMode(true)
            forceAddSystemSession()
          }
        }
      }
    }
    super.onActivityResult(requestCode, resultCode, data)
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)

    // When rotate the screen, extra keys may get updated.
    forEachTab<NeoTab> {
      it.onConfigurationChanged(newConfig)
      if (it is TermTab) {
        it.resetStatus()
      }
    }
  }

  private fun forceAddSystemSession() {
    if (!tabSwitcher.isSwitcherShown) {
      toggleSwitcher(showSwitcher = true, easterEgg = false)
    }

    // Fore system shell mode to be enabled.
    addNewSession(null, true, createRevealAnimation())
  }

  private fun enterMain() {
    setSystemShellMode(false)

    if (termService!!.sessions.isNotEmpty()) {
      val lastSession = getStoredCurrentSessionOrLast()

      // 关键喵：chroot 挂载正常时，恢复的旧会话可能是「修复前创建的坏会话」——
      // 那些会话的 shell 指向失效的 /system/bin/chroot，进程早已死掉，
      // 恢复它们只会得到一片空白、或再次报 "Path /root does not exist" 喵。
      // 所以这里改成重建一个全新的 Kali 会话，而不是复活旧进程喵。
      // 关键喵：旧的会话进程早就死掉了（它们是在修复前创建的），
      // 恢复它们只会得到一片空白、而且完全无法输入喵。
      // 所以这里**一律重建**一个全新的 Kali 会话，不复活旧进程喵。
      //
      // 但要注意：App 启动时挂载可能还没完成（异步），
      // 所以先看看能不能建起来；建不起来就等挂载好了再建喵。
      val chrootHealthy = ChrootManager.isMounted()
      // 关键喵：如果恢复的会话进程还活着（例如刚被 NetHunter 远程接口创建、
      // 还等着执行 initialCommand），就不能把它杀掉重建，
      // 否则命令丢失，NetHunter 缓存的 session handle 也会失效喵。
      if ((chrootHealthy || ChrootManager.hasRoot()) && lastSession?.isRunning() != true) {
        android.util.Log.i("NhKali", "enterMain: recreating a fresh Kali session")
        val stale = termService!!.sessions.toList()
        for (session in stale) {
          runCatching { session.finishIfRunning() }
        }
        addNewSession(null, false, createRevealAnimation())
        // 挂载还没好的话，等挂好再建一个喵。
        // 关键：会话必须**在 chroot 挂好之后**才建，
        // 否则 bash kali 里的 su 会因为找不到 chroot 而立刻退出，
        // 终端就是一片空白、而且完全无法输入喵。
        if (!chrootHealthy) {
          Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
              if (ChrootManager.isMounted()) return@runCatching
              ChrootManager.mount()
              if (ChrootManager.isMounted()) {
                // 把刚才那个失败的会话换掉喵
                val dead = termService!!.sessions.toList()
                for (session in dead) runCatching { session.finishIfRunning() }
                addNewSession(null, false, createRevealAnimation())
              }
            }
          }, 2500)
        }
        return
      }

      for (session in termService!!.sessions) {
        addNewSessionFromExisting(session)
      }

      for (session in termService!!.xSessions) {
        addXSession(session)
      }

      if (intent?.action == Intent.ACTION_RUN) {
        // app shortcuts
        addNewSession(
          null,
          false, createRevealAnimation(),
        )
      } else if (intent?.action == com.offsec.nhterm.ssh.SshConnectActivity.ACTION_SSH_TERMINAL) {
        // SSH 连接喵：开一个新的 SSH 终端标签页
        addSshSessionFromIntent()
        switchToSession(lastSession)
      } else {
        switchToSession(lastSession)
      }

    } else {
      toggleSwitcher(showSwitcher = true, easterEgg = false)
      // Fore system shell mode to be disabled.
      addNewSession(null, false, createRevealAnimation())
    }
  }

  override fun recreate() {
    NeoPreference.store(KEY_NO_RESTORE, true)
    saveCurrentStatus()
    super.recreate()
  }

  private fun isRecreating(): Boolean {
    val result = peekRecreating()
    if (result) {
      NeoPreference.store(KEY_NO_RESTORE, !result)
    }
    return result
  }

  private fun saveCurrentStatus() {
    setSystemShellMode(getSystemShellMode())
  }

  private fun peekRecreating(): Boolean {
    return NeoPreference.loadBoolean(KEY_NO_RESTORE, false)
  }

  private fun setFullScreenMode(fullScreen: Boolean) {
    fullScreenHelper.fullScreen = fullScreen
    if (tabSwitcher.selectedTab is TermTab) {
      val tab = tabSwitcher.selectedTab as TermTab
      tab.requireHideIme()
      tab.onFullScreenModeChanged(fullScreen)
    }
    NeoPreference.store(R.string.key_ui_fullscreen, fullScreen)
    this@NeoTermActivity.recreate()
  }

  private fun showProfileDialog() {
    val profileComponent = ComponentManager.getComponent<ProfileComponent>()
    val profiles = profileComponent.getProfiles(ShellProfile.PROFILE_META_NAME)
    val profilesShell = profiles.filterIsInstance<ShellProfile>()

    if (profiles.isEmpty()) {
      MaterialAlertDialogBuilder(this, R.style.DialogStyle)
        .setTitle(R.string.error)
        .setMessage(R.string.no_profile_available)
        .setPositiveButton(android.R.string.yes, null)
        .show()
      return
    }

    MaterialAlertDialogBuilder(this, R.style.DialogStyle)
      .setTitle(R.string.new_session_with_profile)
      .setItems(
        profiles.map { it.profileName }.toTypedArray(),
      ) { _, which ->
        val selectedProfile = profilesShell[which]
        addNewSessionWithProfile(selectedProfile)
      }
      .setPositiveButton(android.R.string.no, null)
      .show()
  }

  private fun addNewSession() {
    addNewNetHunterSession("Kali Shell")
  }

  private fun addNewSession(sessionName: String?, systemShell: Boolean, animation: Animation) {
    addNewNetHunterSession("Kali Shell")
  }

  private fun addNewSessionWithProfile(profile: ShellProfile) {
    if (!tabSwitcher.isSwitcherShown) {
      toggleSwitcher(showSwitcher = true, easterEgg = false)
    }
    addNewSessionWithProfile(
      null, getSystemShellMode(),
      createRevealAnimation(), profile,
    )
  }

  private fun addNewSessionWithProfile(
    sessionName: String?, systemShell: Boolean,
    animation: Animation, profile: ShellProfile,
  ) {
    val sessionCallback = TermSessionCallback()
    val viewClient = TermViewClient(this)

    val parameter = ShellParameter()
      .callback(sessionCallback)
      .systemShell(systemShell)
      .profile(profile)
    val session = termService!!.createTermSession(parameter)

    session.mSessionName = sessionName ?: generateSessionName("Kali Shell")

    val tab = createTab(session.mSessionName) as TermTab
    tab.termData.initializeSessionWith(session, sessionCallback, viewClient)

    addNewTab(tab, animation)
    switchToSession(tab)
  }

  @SuppressLint("SdCardPath")
  private fun addNewEmergencySession(sessionName: String?) {
    val sessionCallback = TermSessionCallback()
    val viewClient = TermViewClient(this)

    val parameter = ShellParameter()
      .callback(sessionCallback)
      .executablePath("/system/bin/sh")
      .systemShell(true)

    val session = termService!!.createTermSession(parameter)

    session.mSessionName = sessionName ?: generateSessionName("Emergency Shell")

    val tab = createTab(session.mSessionName) as TermTab
    tab.termData.initializeSessionWith(session, sessionCallback, viewClient)

    addNewTab(tab, createRevealAnimation())
    switchToSession(tab)
  }
  
  @SuppressLint("SdCardPath")
  private fun addNewAndroidSession(sessionName: String?) {
    val sysarch = System.getProperty("os.arch")
    val sessionCallback = TermSessionCallback()
    val viewClient = TermViewClient(this)

    val parameter = ShellParameter()
      .callback(sessionCallback)
      .executablePath("/data/data/com.offsec.nhterm/files/usr/bin_$sysarch/bash")
      .systemShell(true)

    val session = termService!!.createTermSession(parameter)

    session.mSessionName = sessionName ?: generateSessionName("Android Shell")

    val tab = createTab(session.mSessionName) as TermTab
    tab.termData.initializeSessionWith(session, sessionCallback, viewClient)

    addNewTab(tab, createRevealAnimation())
    switchToSession(tab)
  }

  /**
   * 开一个专用会话跑 rrecv 喵。
   *
   * rrecv 必须前台独占终端才能双向转发，所以这里：
   *   1. 先把二进制部署进 chroot（异步，失败就提示）
   *   2. 新建一个 Kali 会话，initialCommand 直接前台执行 rrecv
   * 这样目标机连上来就能像 nc -lvnp 一样直接敲命令喵。
   */
  private fun startRrecvSession() {
    com.offsec.nhterm.tools.RrecvManager.ensureDeployed(this) { ok, msg ->
      if (!ok) {
        androidx.appcompat.app.AlertDialog.Builder(this)
          .setTitle("接收端部署失败")
          .setMessage(msg)
          .setPositiveButton("知道了", null)
          .show()
        return@ensureDeployed
      }
      createRrecvTab()
    }
  }

  /** 真正创建那个前台跑 rrecv 的标签页喵 */
  private fun createRrecvTab() {
    val sysarch = System.getProperty("os.arch")
    val sessionCallback = TermSessionCallback()
    val viewClient = TermViewClient(this)
    val port = com.offsec.nhterm.tools.RrecvManager.DEFAULT_PORT

    val parameter = ShellParameter()
      .callback(sessionCallback)
      .executablePath("/data/data/com.offsec.nhterm/files/usr/bin_$sysarch/kali")
      // 关键喵：initialCommand 会在会话启动后写进终端，
      // rrecv 就绑在这个会话的 pty 上，stdin/stdout 都是真的终端喵。
      .initialCommand(
        "export PATH=/usr/bin:/bin:/usr/sbin:/sbin; " +
          // 先清掉可能还占着端口的残留进程喵 ——
          // 上一次会话被强杀时 rrecv 可能还挂着，直接启动会 Bind 失败喵。
          "echo '[*] 清理端口 $port 占用...'; " +
          // 只杀「正好是 /tmp/rrecv」的进程喵。
          // 用 pkill -f 会把包含这串字符的父 shell 一起杀掉，
          // 结果连带把自己的会话也干掉（实测被 SIGKILL）喵。
          "pkill -9 -x rrecv 2>/dev/null; " +
          // 再按端口清理残党，同样用 -x 精确匹配喵
          "(command -v fuser >/dev/null && fuser -k -9 $port/tcp 2>/dev/null) || true; " +
          "sleep 1; " +
          "cd /tmp && exec /tmp/rrecv $port"
      )

    val session = termService!!.createTermSession(parameter)
    session.mSessionName = "rrecv :$port"

    val tab = createTab(session.mSessionName) as TermTab
    tab.termData.initializeSessionWith(session, sessionCallback, viewClient)

    addNewTab(tab, createRevealAnimation())
    switchToSession(tab)

    Toast.makeText(
      this,
      "rrecv 已在前台监听 $port 端口，目标机反弹过来即可交互",
      Toast.LENGTH_LONG,
    ).show()
  }

  private fun addNewNetHunterSession(sessionName: String?) {
    val sysarch = System.getProperty("os.arch")
    val sessionCallback = TermSessionCallback()
    val viewClient = TermViewClient(this)

    val parameter = ShellParameter()
      .callback(sessionCallback)
      .executablePath("/data/data/com.offsec.nhterm/files/usr/bin_$sysarch/kali")
    val session = termService!!.createTermSession(parameter)

    session.mSessionName = sessionName ?: generateSessionName("Kali Shell")

    val tab = createTab(session.mSessionName) as TermTab
    tab.termData.initializeSessionWith(session, sessionCallback, viewClient)

    addNewTab(tab, createRevealAnimation())
    switchToSession(tab)
  }

  @SuppressLint("SdCardPath")
  private fun addNewRootSession(sessionName: String?) {
    val sysarch = System.getProperty("os.arch")
    val sessionCallback = TermSessionCallback()
    val viewClient = TermViewClient(this)

    val parameter = ShellParameter()
      .callback(sessionCallback)
      .executablePath("/data/data/com.offsec.nhterm/files/usr/bin_$sysarch/android-su")
      .systemShell(true)

    val session = termService!!.createTermSession(parameter)
    generateSessionName("Android")

    session.mSessionName = sessionName ?: generateSessionName("Root Shell")

    val tab = createTab(session.mSessionName) as TermTab
    tab.termData.initializeSessionWith(session, sessionCallback, viewClient)

    addNewTab(tab, createRevealAnimation())
    switchToSession(tab)
  }

  /**
   * 从 intent 里的 SSH 参数开一个 SSH 终端标签页喵。
   *
   * 会话不是 pty 进程，而是 [com.offsec.nhterm.ssh.SshTermSession] ——
   * 它用 JSch 连远端 shell，把字节流喂给终端模拟器喵。
   */
  override fun onNewIntent(intent: Intent?) {
    super.onNewIntent(intent)
    setIntent(intent)
    // 从 SSH 配置页回来时，如果终端页已经在跑，就补建一个 SSH 会话喵
    if (intent?.action == com.offsec.nhterm.ssh.SshConnectActivity.ACTION_SSH_TERMINAL) {
      runCatching { addSshSessionFromIntent() }
    }
  }

  private fun addSshSessionFromIntent() {
    val host = intent?.getStringExtra("ssh_host") ?: return
    val port = intent?.getIntExtra("ssh_port", 22) ?: 22
    val user = intent?.getStringExtra("ssh_user") ?: return
    val pass = intent?.getStringExtra("ssh_pass") ?: ""
    val key = intent?.getStringExtra("ssh_key") ?: ""
    val keyPath = intent?.getStringExtra("ssh_key_path") ?: ""
    val name = intent?.getStringExtra("ssh_name") ?: "$user@$host"

    val target = com.offsec.nhterm.ssh.SshTarget(
      host = host, port = port, user = user,
      password = pass, privateKey = key, keyPath = keyPath, name = name,
    )
    addSshSession(target)
  }

  /**
   * 创建 SSH 会话并挂成新标签页喵。
   *
   * 注意喵：SSH 会话不走 [NeoTermService]（那是给本地 pty 用的），
   * 它直接作为 TerminalSession 子类挂到标签页上喵。
   */
  private fun addSshSession(target: com.offsec.nhterm.ssh.SshTarget) {
    val sessionCallback = TermSessionCallback()
    val viewClient = TermViewClient(this)

    val session = com.offsec.nhterm.ssh.SshTermSession(target, sessionCallback, this)
    session.mSessionName = target.title

    val tab = createTab(session.mSessionName) as TermTab
    tab.termData.initializeSessionWith(session, sessionCallback, viewClient)

    addNewTab(tab, createRevealAnimation())
    switchToSession(tab)

    Toast.makeText(this, "SSH 会话已创建：${target.title}", Toast.LENGTH_SHORT).show()
  }

  private fun addNewSessionFromExisting(session: TerminalSession?) {
    if (session == null) {
      return
    }

    // Do not add the same session again
    // Or app will crash when rotate
    val tabCount = tabSwitcher.count
    (0 until tabCount)
      .map { tabSwitcher.getTab(it) }
      .filter { it is TermTab && it.termData.termSession == session }
      .forEach { _ -> return }

    val sessionCallback = session.sessionChangedCallback as TermSessionCallback
    val viewClient = TermViewClient(this)

    val tab = createTab(session.title) as TermTab
    tab.termData.initializeSessionWith(session, sessionCallback, viewClient)

    addNewTab(tab, createRevealAnimation())
    switchToSession(tab)
  }

  private fun addXSession() {
    if (!tabSwitcher.isSwitcherShown) {
      toggleSwitcher(showSwitcher = true, easterEgg = false)
    }

    val parameter = XParameter()
    val session = termService!!.createXSession(this, parameter)

    session.mSessionName = generateXSessionName("X")
    val tab = createXTab(session.mSessionName) as XSessionTab
    tab.session = session

    addNewTab(tab, createRevealAnimation())
    switchToSession(tab)
  }

  private fun addXSession(session: XSession?) {
    if (session == null) {
      return
    }

    // Do not add the same session again
    // Or app will crash when rotate
    val tabCount = tabSwitcher.count
    (0 until tabCount)
      .map { tabSwitcher.getTab(it) }
      .filter { it is XSessionTab && it.session == session }
      .forEach { _ -> return }

    val tab = createXTab(session.mSessionName) as XSessionTab

    addNewTab(tab, createRevealAnimation())
    switchToSession(tab)
  }

  private fun generateSessionName(prefix: String): String {
    return "$prefix #${termService!!.sessions.size}"
  }

  private fun generateXSessionName(prefix: String): String {
    return "$prefix #${termService!!.xSessions.size}"
  }

  private fun switchToSession(session: TerminalSession?) {
    if (session == null) {
      return
    }

    for (i in 0 until tabSwitcher.count) {
      val tab = tabSwitcher.getTab(i)
      if (tab is TermTab && tab.termData.termSession == session) {
        switchToSession(tab)
        break
      }
    }
  }

  private fun switchToSession(tab: Tab?) {
    if (tab == null) {
      return
    }
    tabSwitcher.selectTab(tab)
  }

  private fun addNewTab(tab: Tab, animation: Animation) {
    tabSwitcher.addTab(tab, 0, animation)
  }

  private fun getStoredCurrentSessionOrLast(): TerminalSession? {
    val stored = NeoPreference.getCurrentSession(termService)
    if (stored != null) return stored
    val numberOfSessions = termService!!.sessions.size
    if (numberOfSessions == 0) return null
    return termService!!.sessions[numberOfSessions - 1]
  }

  private fun createAddSessionListener(): View.OnClickListener {
    return View.OnClickListener {
      addNewSession()
    }
  }

  private fun createTab(tabTitle: String?): Tab {
    return postTabCreated(TermTab(tabTitle ?: "Android"))
  }

  private fun createXTab(tabTitle: String?): Tab {
    return postTabCreated(XSessionTab(tabTitle ?: "Kali Shell"))
  }

  private fun <T : NeoTab> postTabCreated(tab: T): T {
    // We must create a Bundle for each tab
    // tabs can use them to store status.
    tab.parameters = Bundle()

    tab.setBackgroundColor(ContextCompat.getColor(this, R.color.tab_background_color))
    tab.setTitleTextColor(ContextCompat.getColor(this, R.color.tab_title_text_color))
    return tab
  }

  private fun createRevealAnimation(): Animation {
    var x = 0f
    var y = 0f
    val view = getNavigationMenuItem()

    if (view != null) {
      val location = IntArray(2)
      view.getLocationInWindow(location)
      x = location[0] + view.width / 2f
      y = location[1] + view.height / 2f
    }

    // 果冻质感喵：
    //   默认 RevealAnimation 用系统默认时长和线性/减速插值，展开时有点「硬」，
    //   和整个 App 的流体玻璃调性不搭喵。
    //   这里换成带轻微回弹的弹性曲线，配合缩短一点的时长，
    //   既 Q 弹又不拖沓 —— 弹过头会显得廉价，所以张力只给 0.9 喵。
    return RevealAnimation.Builder()
      .setX(x)
      .setY(y)
      .setDuration(JELLY_DURATION_MS)
      .setInterpolator(android.view.animation.OvershootInterpolator(JELLY_TENSION))
      .create()
  }


  private fun getNavigationMenuItem(): View? {
    val toolbars = tabSwitcher.toolbars

    if (toolbars != null) {
      val toolbar = if (toolbars.size > 1) toolbars[1] else toolbars[0]
      val size = toolbar.childCount

      (0 until size)
        .map { toolbar.getChildAt(it) }
        .filterIsInstance<ImageButton>()
        .forEach { return it }
    }

    return null
  }

  private fun createWindowInsetsListener(): OnApplyWindowInsetsListener {
    return OnApplyWindowInsetsListener { _, insets ->
      tabSwitcher.setPadding(
        insets.systemWindowInsetLeft,
        insets.systemWindowInsetTop, insets.systemWindowInsetRight,
        insets.systemWindowInsetBottom,
      )
      insets
    }
  }

  private fun toggleSwitcher(showSwitcher: Boolean, easterEgg: Boolean) {
    if (tabSwitcher.count == 0 && easterEgg) {
      App.get().easterEgg(this, "Stop! You don't know what you are doing!")
      return
    }

    if (showSwitcher) {
      tabSwitcher.showSwitcher()
    } else {
      tabSwitcher.hideSwitcher()
    }
  }

  private fun setSystemShellMode(systemShell: Boolean) {
    NeoPreference.store(NeoPreference.KEY_SYSTEM_SHELL, systemShell)
  }

  private fun getSystemShellMode(): Boolean {
    return NeoPreference.loadBoolean(NeoPreference.KEY_SYSTEM_SHELL, true)
  }

  private inline fun <reified T> forEachTab(callback: (T) -> Unit) {
    (0 until tabSwitcher.count)
      .map { tabSwitcher.getTab(it) }
      .filterIsInstance(T::class.java)
      .forEach(callback)
  }

  @Suppress("unused")
  @Subscribe(threadMode = ThreadMode.MAIN)
  fun onTabCloseEvent(tabCloseEvent: TabCloseEvent) {
    val tab = tabCloseEvent.termTab
    toggleSwitcher(showSwitcher = true, easterEgg = false)
    tabSwitcher.removeTab(tab)

    if (tabSwitcher.count > 1) {
      var index = tabSwitcher.indexOf(tab)
      if (NeoPreference.isNextTabEnabled()) {
        // 关闭当前窗口后，向下一个窗口切换
        if (--index < 0) index = tabSwitcher.count - 1
      } else {
        // 关闭当前窗口后，向上一个窗口切换
        if (++index >= tabSwitcher.count) index = 0
      }
      switchToSession(tabSwitcher.getTab(index))
    }
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  @Subscribe(threadMode = ThreadMode.MAIN)
  fun onToggleFullScreenEvent(toggleFullScreenEvent: ToggleFullScreenEvent) {
    val fullScreen = fullScreenHelper.fullScreen
    setFullScreenMode(!fullScreen)
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  @Subscribe(threadMode = ThreadMode.MAIN)
  fun onToggleImeEvent(toggleImeEvent: ToggleImeEvent) {
    if (!tabSwitcher.isSwitcherShown) {
      val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
      imm.toggleSoftInput(InputMethodManager.SHOW_IMPLICIT, 0)
    }
  }

  @Subscribe(threadMode = ThreadMode.MAIN)
  fun onTitleChangedEvent(titleChangedEvent: TitleChangedEvent) {
    if (!tabSwitcher.isSwitcherShown) {
      toolbar.title = titleChangedEvent.title
    }
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  @Subscribe(threadMode = ThreadMode.MAIN)
  fun onCreateNewSessionEvent(createNewSessionEvent: CreateNewSessionEvent) {
    addNewSession()
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  @Subscribe(threadMode = ThreadMode.MAIN)
  fun onSwitchSessionEvent(switchSessionEvent: SwitchSessionEvent) {
    if (tabSwitcher.count < 2) {
      return
    }

    val rangedInt = RangedInt(tabSwitcher.selectedTabIndex, (0 until tabSwitcher.count))
    val nextIndex = if (switchSessionEvent.toNext) rangedInt.inc() else rangedInt.dec()
    if (!tabSwitcher.isSwitcherShown) {
      tabSwitcher.showSwitcher()
    }
    switchToSession(tabSwitcher.getTab(nextIndex))
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  @Subscribe(threadMode = ThreadMode.MAIN)
  fun onSwitchIndexedSessionEvent(switchIndexedSessionEvent: SwitchIndexedSessionEvent) {
    val nextIndex = switchIndexedSessionEvent.index - 1
    if (nextIndex in (0 until tabSwitcher.count) && nextIndex != tabSwitcher.selectedTabIndex) {
      // Do not show animation here, users may get tired
      switchToSession(tabSwitcher.getTab(nextIndex))
    }
  }

  fun update_colors() {
    // Simple fix to bug on custom color
    Handler(Looper.getMainLooper()).postDelayed(
      {
        if (tabSwitcher.count > 0) {
          val tab = tabSwitcher.selectedTab
          if (tab is TermTab) {
            tab.updateColorScheme()
            // 兜底喵：配色刷新后立刻把终端背景同步回"带透明度的黑"，
            // 否则设了图片/视频背景时，键盘一弹背景就没了喵。
            syncTerminalBackground()
          }
        }
      },
      100,
    )
  }

  /**
   * 把当前 Tab 的终端背景同步成用户设置的状态喵。
   *
   * 无背景 → 纯黑（保持原有观感）
   * 有背景 → 半透明黑，透出下层背景视图
   */
  private fun syncTerminalBackground() {
    val tab = tabSwitcher.selectedTab as? TermTab ?: return
    val view = tab.termData.termView ?: return
    BackgroundManager.init(this)
    if (BackgroundManager.type() == BackgroundManager.TYPE_NONE) {
      view.setBackgroundResource(R.color.terminal_background)
    } else {
      val a = BackgroundManager.termAlpha().coerceIn(0, 100) * 255 / 100
      view.setBackgroundColor(android.graphics.Color.argb(a, 0, 0, 0))
    }
  }
}
