package com.offsec.nhterm.ui.term

import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.appcompat.widget.Toolbar
import com.offsec.nhterm.NeoGLView
import com.offsec.nhterm.R
import com.offsec.nhterm.component.ComponentManager
import com.offsec.nhterm.component.colorscheme.ColorSchemeComponent
import com.offsec.nhterm.component.completion.OnAutoCompleteListener
import com.offsec.nhterm.component.config.DefaultValues
import com.offsec.nhterm.component.config.NeoPreference
import com.offsec.nhterm.component.session.XSession
import com.offsec.nhterm.frontend.session.terminal.*
import com.offsec.nhterm.frontend.session.view.TerminalView
import com.offsec.nhterm.frontend.session.view.extrakey.ExtraKeysView
import com.offsec.nhterm.utils.Terminals
import de.mrapp.android.tabswitcher.Tab
import de.mrapp.android.tabswitcher.TabSwitcher
import de.mrapp.android.tabswitcher.TabSwitcherDecorator
import org.greenrobot.eventbus.EventBus
import java.util.WeakHashMap

/**
 * @author kiva
 */
open class NeoTab(title: CharSequence) : Tab(title) {
  open fun onPause() {}
  open fun onResume() {}
  open fun onStart() {}
  open fun onStop() {}
  open fun onWindowFocusChanged(hasFocus: Boolean) {}
  open fun onDestroy() {}
  open fun onConfigurationChanged(newConfig: Configuration) {}
}

class NeoTabDecorator(val context: NeoTermActivity) : TabSwitcherDecorator() {
  companion object {
    private var VIEW_TYPE_COUNT = 0
    private val VIEW_TYPE_TERM = VIEW_TYPE_COUNT++
    private val VIEW_TYPE_X = VIEW_TYPE_COUNT++
  }

  private fun setViewLayerType(view: View?) = view?.setLayerType(View.LAYER_TYPE_NONE, null)

  /**
   * 按用户设置调整终端黑底的透明度喵。
   * 0% = 完全透出背景，100% = 纯黑（默认 30%，兼顾可读与美观）。
   */
  private fun applyTerminalAlpha(terminalView: TerminalView) {
    val alpha = com.offsec.nhterm.tools.BackgroundManager.termAlpha()
    // 只有真的用了背景才让终端变透，否则保持原样喵
    if (com.offsec.nhterm.tools.BackgroundManager.type() == com.offsec.nhterm.tools.BackgroundManager.TYPE_NONE) {
      terminalView.setBackgroundResource(R.color.terminal_background)
      return
    }
    val a = alpha.coerceIn(0, 100) * 255 / 100
    terminalView.setBackgroundColor(android.graphics.Color.argb(a, 0, 0, 0))
  }

  override fun onInflateView(inflater: LayoutInflater, parent: ViewGroup?, viewType: Int): View {
    return when (viewType) {
      VIEW_TYPE_TERM -> {
        val view = inflater.inflate(R.layout.ui_term, parent, false)
        val terminalView = view.findViewById<TerminalView>(R.id.terminal_view)
        val extraKeysView = view.findViewById<ExtraKeysView>(R.id.extra_keys)
        Terminals.setupTerminalView(terminalView)
        Terminals.setupExtraKeysView(extraKeysView)

        val colorSchemeManager = ComponentManager.getComponent<ColorSchemeComponent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          colorSchemeManager.applyColorScheme(
            terminalView, extraKeysView,
            colorSchemeManager.getCurrentColorScheme()
          )
        }

        // 背景美化喵：图片/视频/纯色背景 + 终端黑底透明度
        com.offsec.nhterm.tools.BackgroundManager.init(context)
        val bgView = view.findViewById<com.offsec.nhterm.tools.TerminalBackgroundView>(R.id.term_background)
        bgView?.apply()
        applyTerminalAlpha(terminalView)

        view
      }

      VIEW_TYPE_X -> {
        inflater.inflate(R.layout.ui_xorg, parent, false)
      }

      else -> {
        throw RuntimeException("Unknown view type")
      }
    }
  }

  @RequiresApi(Build.VERSION_CODES.N)
  override fun onShowTab(
    context: Context, tabSwitcher: TabSwitcher,
    view: View, tab: Tab, index: Int, viewType: Int, savedInstanceState: Bundle?
  ) {
    val t0 = System.nanoTime()

    val toolbar = this@NeoTabDecorator.context.toolbar
    toolbar.title = if (tabSwitcher.isSwitcherShown) null else tab.title

    val isQuickPreview = tabSwitcher.selectedTabIndex != index

    when (viewType) {
      VIEW_TYPE_TERM -> {
        val termTab = tab as TermTab
        termTab.toolbar = toolbar

        // 性能喵：原来这里连续调用三次 findViewById，
        // 每次都从根节点深度遍历整棵树；再加上每次切换都无条件
        // 重新 apply 背景、重设透明度、重绑终端视图 ——
        // 标签一多、视图一复杂，切换就会明显卡顿喵。
        // 现在：用缓存标签取一次，且**同一会话已经绑过就不重复绑**喵。
        val terminalView = findViewByIdCached<TerminalView>(view, R.id.terminal_view)
          ?: return

        if (isQuickPreview) {
          bindTerminalView(termTab, terminalView, null)
        } else {
          // 只在首次显示这个会话时才做重活喵
          val alreadyBound = termTab.boundTerminalView === terminalView
          if (!alreadyBound) {
            val bg = findViewByIdCached<com.offsec.nhterm.tools.TerminalBackgroundView>(
              view, R.id.term_background)
            bg?.apply()
            applyTerminalAlpha(terminalView)

            val extraKeysView = findViewByIdCached<ExtraKeysView>(view, R.id.extra_keys)
            bindTerminalView(termTab, terminalView, extraKeysView)
            termTab.boundTerminalView = terminalView
          }
          terminalView.requestFocus()
        }
      }

      VIEW_TYPE_X -> {
        toolbar.visibility = View.GONE
        bindXSessionView(tab as XSessionTab)
      }
    }

    // 切换耗时埋点喵：写文件，方便判断卡顿是否出在这里喵
    runCatching {
      val ms = (System.nanoTime() - t0) / 1_000_000
      java.io.File(this@NeoTabDecorator.context.filesDir, "tab_switch.log")
        .appendText("${System.currentTimeMillis()} onShowTab index=$index " +
          "preview=$isQuickPreview ms=$ms\n")
    }
  }

  /** 每个 View 一棵缓存，避免反复深度遍历喵 */
  private val viewCache = HashMap<Int, WeakHashMap<View, View>>()

  /**
   * 带缓存的 findViewById 喵。
   *
   * 切换标签时同一个 View 上会反复找相同的子控件，
   * 每次都走一遍 findViewTraversal 很浪费喵。
   */
  @Suppress("UNCHECKED_CAST")
  private fun <T : View> findViewByIdCached(root: View, id: Int): T? {
    val perRoot = viewCache.getOrPut(id) { WeakHashMap() }
    (perRoot[root] as? T)?.let { return it }
    val found = root.findViewById<T>(id)
    if (found != null) perRoot[root] = found
    return found
  }

  @RequiresApi(Build.VERSION_CODES.N)
  private fun bindXSessionView(tab: XSessionTab) {
    val sessionData = tab.sessionData ?: return

    if (sessionData.videoLayout == null) {
      val videoLayout = findViewById<FrameLayout>(R.id.xorg_video_layout)
      sessionData.videoLayout = videoLayout
      setViewLayerType(videoLayout)
    }

    val videoLayout = sessionData.videoLayout!!

    if (sessionData.glView == null) {
      Thread {
        sessionData.client?.runOnUiThread {
          sessionData.glView = NeoGLView(sessionData.client)
          sessionData.glView?.isFocusableInTouchMode = true
          sessionData.glView?.isFocusable = true
          sessionData.glView?.requestFocus()

          setViewLayerType(sessionData.glView)
          videoLayout.addView(
            sessionData.glView,
            FrameLayout.LayoutParams(
              FrameLayout.LayoutParams.MATCH_PARENT,
              FrameLayout.LayoutParams.MATCH_PARENT
            )
          )

          sessionData.glView?.pointerIcon =
            android.view.PointerIcon.getSystemIcon(
              context,
              android.view.PointerIcon.TYPE_NULL
            )

          val r = Rect()
          videoLayout.getWindowVisibleDisplayFrame(r)
          sessionData.glView?.callNativeScreenVisibleRect(r.left, r.top, r.right, r.bottom)
          videoLayout.viewTreeObserver.addOnGlobalLayoutListener {
            val r = Rect()
            videoLayout.getWindowVisibleDisplayFrame(r)
            val heightDiff = videoLayout.rootView.height - videoLayout.height // Take system bar into consideration
            val widthDiff = videoLayout.rootView.width - videoLayout.width // Nexus 5 has system bar at the right side
            Log.v(
              "SDL",
              "Main window visible region changed: " + r.left + ":" + r.top + ":" + r.width() + ":" + r.height()
            )
            videoLayout.postDelayed(
              {
                sessionData.glView?.callNativeScreenVisibleRect(
                  r.left + widthDiff,
                  r.top + heightDiff,
                  r.width(),
                  r.height()
                )
              },
              300
            )
            videoLayout.postDelayed(
              {
                sessionData.glView?.callNativeScreenVisibleRect(
                  r.left + widthDiff,
                  r.top + heightDiff,
                  r.width(),
                  r.height()
                )
              },
              600
            )
          }
        }
      }.start()
    }
  }

  private fun bindTerminalView(
      tab: TermTab, view: TerminalView?,
      extraKeysView: ExtraKeysView?
  ) {
    val termView = view ?: return
    val termData = tab.termData

    termData.initializeViewWith(tab, termView, extraKeysView)
    termView.setEnableWordBasedIme(termData.profile?.enableWordBasedIme ?: DefaultValues.enableWordBasedIme)
    termView.setTerminalViewClient(termData.viewClient)
    termView.attachSession(termData.termSession)

    if (NeoPreference.loadBoolean(R.string.key_general_auto_completion, false)) {
      if (termData.onAutoCompleteListener == null) {
        termData.onAutoCompleteListener = createAutoCompleteListener(termView)
      }
      termView.onAutoCompleteListener = termData.onAutoCompleteListener
    }

    if (termData.termSession != null) {
      termData.viewClient?.updateExtraKeys(termData.termSession?.title, true)
    }
  }

  private fun createAutoCompleteListener(view: TerminalView): OnAutoCompleteListener {
    return TermCompleteListener(view)
  }

  override fun getViewTypeCount(): Int {
    return VIEW_TYPE_COUNT
  }

  override fun getViewType(tab: Tab, index: Int): Int {
    if (tab is TermTab) {
      return VIEW_TYPE_TERM
    } else if (tab is XSessionTab) {
      return VIEW_TYPE_X
    }
    return -1
  }
}

class XSessionTab(title: CharSequence) : NeoTab(title) {
  var session: XSession? = null
  val sessionData
    get() = session?.mSessionData

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (!hasFocus) {
      onPause()
    } else {
      onResume()
    }
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    session?.updateScreenOrientation()
  }

  override fun onPause() {
    session?.onPause()
    super.onPause()
  }

  override fun onDestroy() {
    super.onDestroy()
    session?.onDestroy()
  }

  override fun onResume() {
    super.onResume()
    session?.onResume()
  }
}

class TermTab(title: CharSequence) : NeoTab(title), TermUiPresenter {
  companion object {
    val PARAMETER_SHOW_EKS = "show_eks"
  }

  var termData = TermSessionData()
  var toolbar: Toolbar? = null

  /**
   * 已经绑定过的 TerminalView 喵。
   *
   * 切换标签时如果还是同一个 View，就跳过重绑 ——
   * 重绑会重新设置 emulator、重置缩放、重算尺寸，很费时间喵。
   */
  var boundTerminalView: TerminalView? = null

  fun updateColorScheme() {
    val colorSchemeManager = ComponentManager.getComponent<ColorSchemeComponent>()
    colorSchemeManager.applyColorScheme(
      termData.termView, termData.extraKeysView,
      colorSchemeManager.getCurrentColorScheme()
    )
  }

  fun cleanup() {
    termData.cleanup()
    toolbar = null
  }

  fun onFullScreenModeChanged(fullScreen: Boolean) {
    // Window token changed, we need to recreate PopupWindow
    resetAutoCompleteStatus()
  }

  override fun requireHideIme() {
    val terminalView = termData.termView
    if (terminalView != null) {
      val imm = terminalView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
      if (imm.isActive) {
        imm.hideSoftInputFromWindow(terminalView.windowToken, InputMethodManager.HIDE_NOT_ALWAYS)
      }
    }
  }

  override fun requireFinishAutoCompletion(): Boolean {
    return termData.onAutoCompleteListener?.onFinishCompletion() ?: false
  }

  override fun requireToggleFullScreen() {
    EventBus.getDefault().post(ToggleFullScreenEvent())
  }

  override fun requirePaste() {
    termData.termView?.pasteFromClipboard()
  }

  override fun requireClose() {
    requireHideIme()
    EventBus.getDefault().post(TabCloseEvent(this))
  }

  override fun requireUpdateTitle(title: String?) {
    if (!title.isNullOrEmpty()) {
      this.title = title
      EventBus.getDefault().post(TitleChangedEvent(title))
      termData.viewClient?.updateExtraKeys(title)
    }
  }

  override fun requireOnSessionFinished() {
    // do nothing
  }

  override fun requireCreateNew() {
    EventBus.getDefault().post(CreateNewSessionEvent())
  }

  override fun requireSwitchToPrevious() {
    EventBus.getDefault().post(SwitchSessionEvent(toNext = false))
  }

  override fun requireSwitchToNext() {
    EventBus.getDefault().post(SwitchSessionEvent(toNext = true))
  }

  override fun requireSwitchTo(index: Int) {
    EventBus.getDefault().post(SwitchIndexedSessionEvent(index))
  }

  fun resetAutoCompleteStatus() {
    termData.onAutoCompleteListener?.onCleanUp()
    termData.onAutoCompleteListener = null
  }

  fun resetStatus() {
    resetAutoCompleteStatus()
    termData.extraKeysView?.updateButtons()
    termData.termView?.updateSize()
    termData.termView?.onScreenUpdated()
  }
}
