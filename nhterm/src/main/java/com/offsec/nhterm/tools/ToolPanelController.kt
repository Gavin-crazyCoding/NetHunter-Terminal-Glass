package com.offsec.nhterm.tools

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.text.Editable
import android.view.MotionEvent
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.offsec.nhterm.R
import com.offsec.nhterm.tools.JellyTouch

/**
 * 工具面板的视图控制器（Phase 1）。
 *
 * 只做三件事：
 *   1. 把 [ToolRepository] 的数据喂给两个 RecyclerView（分类 chip + 工具列表）；
 *   2. 把点击事件交给外部回调（由 NeoTermActivity 决定用哪个 TerminalSession 执行）；
 *   3. 维护搜索 / 收藏两个纯 UI 状态。
 *
 * 刻意不持有 Activity 引用：宿主把 [Callbacks] 传进来即可，
 * 面板本身可以被抽成独立 Fragment 而不改一行代码（Phase 3 会这么做）。
 */
class ToolPanelController(
  private val root: View,
  private val callbacks: Callbacks,
) {
  interface Callbacks {
    /** 点工具。返回 true 表示已就地写入会话，false 表示走了新建会话的兜底 */
    fun onToolInvoked(tool: ToolEntry): Boolean
    /** 点图形化功能卡片：宿主负责弹表单对话框喵 */
    fun onGraphicTool(tool: GraphicTools.GraphicTool)
    /** chroot 挂载设置喵 */
    fun onChrootSettings()
    fun onNhCenter()
    fun onDolphyCenter()
    /** 玻璃/经典外观切换喵 */
    fun onThemeToggled()
    /** 侧边栏外观调节（透明度/图标大小等）喵 */
    fun onAppearanceRequested()
    /** AI 设置页喵 */
    fun onAiSettings()
    /** 切换悬浮球开关喵 */
    fun onAiBubbleToggled()
    /** 直接打开 Agent 面板（不依赖悬浮窗权限）喵 */
    fun onOpenAiAgent()
    /** 打开图形化代码编辑器喵 */
    fun onOpenEditor()
    /** 打开 SSH 连接页喵 */
    fun onOpenSsh()
    fun onCloseRequested()
  }

  private val titleView: TextView = root.findViewById(R.id.tool_panel_title)
  private val subtitle: TextView = root.findViewById(R.id.tool_panel_subtitle)
  private val footer: TextView = root.findViewById(R.id.tool_panel_footer)
  private val langButton: TextView = root.findViewById(R.id.tool_panel_lang)
  private val themeButton: TextView = root.findViewById(R.id.tool_panel_theme)
  private val appearanceButton: TextView = root.findViewById(R.id.tool_panel_appearance)
  private val aiSettingsButton: TextView = root.findViewById(R.id.tool_panel_ai_settings)
  private val aiBubbleButton: TextView = root.findViewById(R.id.tool_panel_ai_bubble)
  private val aiAgentButton: TextView = root.findViewById(R.id.tool_panel_ai_agent)
  private val sshButton: TextView = root.findViewById(R.id.tool_panel_ssh)
  private val aiAppearanceScroll: android.widget.HorizontalScrollView? =
    root.findViewById(R.id.tool_panel_chip_scroll)
  private val searchInput: EditText = root.findViewById(R.id.tool_search)
  private val searchClear: ImageView = root.findViewById(R.id.tool_search_clear)
  private val emptyView: TextView = root.findViewById(R.id.tool_empty)
  private val categoryList: RecyclerView = root.findViewById(R.id.tool_categories)
  private val toolList: RecyclerView = root.findViewById(R.id.tool_list)

  private val categoryAdapter = CategoryAdapter { selectCategory(it) }
  private val toolAdapter = ToolAdapter(
    onInvoke = { callbacks.onToolInvoked(it) },
    onToggleFavourite = { toggleFavourite(it) },
  )

  private var selectedCategory: Int = ToolCategories.FAVOURITE_ID
  private var query: String = ""

  fun bind() {
    ToolRepository.init(root.context)
    ToolI18n.init(root.context)

    // ===== 头部圆形按钮：点击逻辑 + Q 弹动效合一喵 =====
    // 注意：JellyTouch 自己处理触摸，所以这里不再 setOnClickListener，
    // 否则同一次点击会被触发两次喵。
    root.findViewById<View>(R.id.tool_panel_close)?.let {
      JellyTouch.attach(it)
      it.setOnClickListener { callbacks.onCloseRequested() }
    }

    langButton.text = ToolI18n.langLabel()
    JellyTouch.attach(langButton)
    langButton.setOnClickListener {
      ToolI18n.toggle()
      langButton.text = ToolI18n.langLabel()
      applyTexts()
      categoryAdapter.submit(buildChips(), selectedCategory)
      refreshTools()
    }

    ThemeManager.init(root.context)
    themeButton.text = if (ThemeManager.isGlass()) "◐" else "◆"
    JellyTouch.attach(themeButton)
    themeButton.setOnClickListener {
      callbacks.onThemeToggled()
      themeButton.text = if (ThemeManager.isGlass()) "◐" else "◆"
    }

    // 侧边栏外观调节入口喵
    PanelAppearance.init(root.context)
    JellyTouch.attach(appearanceButton)
    appearanceButton.setOnClickListener { callbacks.onAppearanceRequested() }
    JellyTouch.attach(aiSettingsButton)
    aiSettingsButton.setOnClickListener { callbacks.onAiSettings() }
    JellyTouch.attach(aiBubbleButton)
    aiBubbleButton.setOnClickListener { callbacks.onAiBubbleToggled() }
    JellyTouch.attach(aiAgentButton)
    aiAgentButton.setOnClickListener { callbacks.onOpenAiAgent() }
    JellyTouch.attach(sshButton)
    sshButton.setOnClickListener { callbacks.onOpenSsh() }

    refreshAiBubbleChip()

    // 分类栏横向滑动喵：禁止父 View 拦截触摸，否则滑到一半就被 DrawerLayout 抢走；
    // 同时在触摸时禁用 DrawerLayout 的边缘滑动，让分类能顺畅左右滑。
    categoryList.layoutManager =
      LinearLayoutManager(root.context, LinearLayoutManager.HORIZONTAL, false)
    categoryList.adapter = categoryAdapter
    categoryList.itemAnimator = null
    categoryList.setHasFixedSize(true)
    categoryList.setOnTouchListener { v, event ->
      // 递归禁止所有祖先拦截触摸喵：DrawerLayout 会把横向滑动当成"关闭抽屉"，
      // 只禁止直接 parent 不够，必须一路禁止到根，分类栏才能真正左右滑喵。
      fun disallow(intercept: Boolean) {
        var p = v.parent
        while (p != null) {
          p.requestDisallowInterceptTouchEvent(intercept)
          p = p.parent
        }
      }
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> disallow(true)
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> disallow(false)
      }
      false
    }

    toolList.layoutManager = LinearLayoutManager(root.context)
    toolList.adapter = toolAdapter
    toolList.itemAnimator = null

    searchInput.addTextChangedListener(object : TextWatcher {
      override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
      override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
      override fun afterTextChanged(s: Editable?) {
        query = s?.toString().orEmpty()
        searchClear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
        refreshTools()
      }
    })
    searchClear.setOnClickListener {
      searchInput.setText("")
      searchInput.clearFocus()
    }

    val total = ToolRepository.all().size
    val cats = ToolCategories.NAMES.size
    applyTexts()

    // NHLauncher 的行为：有收藏时默认落在收藏夹，否则落在第一个分类
    selectedCategory = if (ToolRepository.favourites().isEmpty()) {
      ToolCategories.NAMES.keys.first()
    } else {
      ToolCategories.FAVOURITE_ID
    }

    categoryAdapter.submit(buildChips())
    refreshTools()
  }

  /** 应用当前语言的全部文案喵 */
  private fun applyTexts() {
    val total = ToolRepository.all().size
    val cats = ToolCategories.NAMES.size
    titleView.text = ToolI18n.title()
    subtitle.text = ToolI18n.subtitle(total, cats)
    searchInput.hint = ToolI18n.searchHint()
    langButton.text = ToolI18n.langLabel()
  }

  private fun buildChips(): List<ChipModel> {
    val counts = ToolRepository.counts()
    val chips = ArrayList<ChipModel>(ToolCategories.NAMES.size + 1)
    chips.add(
      ChipModel(
        id = ToolCategories.FAVOURITE_ID,
        label = ToolI18n.categoryName(ToolCategories.FAVOURITE_ID),
        count = ToolRepository.favourites().size,
      )
    )
    ToolCategories.NAMES.keys.forEach { id ->
      chips.add(ChipModel(id = id, label = ToolI18n.categoryName(id), count = counts[id] ?: 0))
    }
    return chips
  }

  private fun selectCategory(id: Int) {
    if (selectedCategory == id) return
    selectedCategory = id
    categoryAdapter.select(id)
    refreshTools()
  }

  private fun toggleFavourite(tool: ToolEntry) {
    val nowFavourite = ToolRepository.toggleFavourite(tool.name)
    val msg = if (nowFavourite) ToolI18n.favouriteAdded(tool.name) else ToolI18n.favouriteRemoved(tool.name)
    Toast.makeText(root.context, msg, Toast.LENGTH_SHORT).show()

    // 收藏数变了，chip 上的角标要跟着走；正在看收藏夹时列表也要重排
    categoryAdapter.submit(buildChips(), selectedCategory)
    refreshTools()
  }

  private fun refreshTools() {
    // 图形化功能分类：显示表单功能卡片喵
    if (selectedCategory == ToolCategories.GRAPHIC_ID && query.isBlank()) {
      val graphicAdapter = GraphicAdapter(
        onClick = { callbacks.onGraphicTool(it) },
        onChrootSettings = { callbacks.onChrootSettings() },
        onNhCenter = { callbacks.onNhCenter() },
        onDolphyCenter = { callbacks.onDolphyCenter() },
      )
      toolList.adapter = graphicAdapter
      graphicAdapter.submit(GraphicTools.TOOLS)
      footer.text = ToolI18n.footer(GraphicTools.TOOLS.size)
      emptyView.visibility = View.GONE
      toolList.visibility = View.VISIBLE
      return
    }

    val list = if (query.isNotBlank()) {
      ToolRepository.search(query)
    } else {
      ToolRepository.toolsIn(selectedCategory)
    }

    toolList.adapter = toolAdapter
    toolAdapter.submit(list)
    footer.text = ToolI18n.footer(list.size)

    emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    emptyView.text = if (query.isNotBlank()) {
      ToolI18n.emptySearch(query)
    } else {
      ToolI18n.emptyCategory()
    }
    toolList.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
  }

  /** 外部（Activity）切回前台时刷新一次，收藏可能在别处被改过 */
  fun refresh() {
    if (ToolRepository.all().isEmpty()) return
    applyTexts()
    categoryAdapter.submit(buildChips(), selectedCategory)
    refreshTools()
  }

  fun clearSearchFocus() {
    searchInput.clearFocus()
  }

  /**
   * 打开面板前调用：抓一张当前终端画面，糊成玻璃底喵。
   *
   * 关键点：必须在面板还没露出来时抓，否则抓到的就是面板自己。
   * 因此由 Activity 在 openDrawer 之前调用本方法，绘制完成后再滑出。
   */
  /**
   * 刷新悬浮球 chip 的文字（开/关状态）喵。
   */
  fun refreshAiBubbleChip() {
    val on = com.offsec.nhterm.ai.AiConfig.bubbleEnabled(root.context)
    aiBubbleButton.text = root.context.getString(
      if (on) com.offsec.nhterm.R.string.ai_bubble_on
      else com.offsec.nhterm.R.string.ai_bubble_off
    )
  }

  /**
   * 只调整当前玻璃底的不透明度，不重新抓背景喵。
   *
   * 拖动透明度滑杆时用这个：面板已经打开，重抓会把面板自己抓进背景喵。
   */
  fun updateGlassAlpha() {
    PanelAppearance.init(root.context)
    val bg = root.background
    if (bg is BitmapDrawable) {
      bg.alpha = (PanelAppearance.alpha() * 255 / 100).coerceIn(0, 255)
      root.invalidate()
    }
  }

  fun applyGlassBackdrop(activity: Activity) {
    ThemeManager.init(activity)
    PanelAppearance.init(activity)
    if (!ThemeManager.isGlass()) {
      // 经典模式：用不透明纯色底，不抓背景喵
      root.setBackgroundColor(
        androidx.core.content.ContextCompat.getColor(activity, R.color.tool_panel_background_classic)
      )
      return
    }
    // 玻璃模式：同步抓背景糊成玻璃底，必须在 openDrawer 之前喵
    GlassBackdrop.capture(activity, root) { bitmap: Bitmap ->
      val drawable = BitmapDrawable(root.resources, bitmap)
      // 透明度滑杆直接作用于整块玻璃底喵：
      // alpha 100% → 完全不透明；alpha 15% → 85% 透明，能看穿到终端喵
      drawable.alpha = (PanelAppearance.alpha() * 255 / 100).coerceIn(0, 255)
      root.background = drawable
    }
  }

  // ================= 分类 chip =================

  data class ChipModel(val id: Int, val label: String, val count: Int)

  private class CategoryAdapter(
    private val onClick: (Int) -> Unit,
  ) : RecyclerView.Adapter<CategoryAdapter.Holder>() {

    private val items = ArrayList<ChipModel>()
    private var selectedId: Int = ToolCategories.FAVOURITE_ID

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<ChipModel>, selected: Int = selectedId) {
      items.clear()
      items.addAll(list)
      selectedId = selected
      notifyDataSetChanged()
    }

    @SuppressLint("NotifyDataSetChanged")
    fun select(id: Int) {
      selectedId = id
      notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
      val view = LayoutInflater.from(parent.context)
        .inflate(R.layout.item_category_chip, parent, false) as TextView
      return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
      val chip = items[position]
      val selected = chip.id == selectedId
      holder.text.text = if (chip.count > 0) "${chip.label} ${chip.count}" else chip.label
      holder.text.setBackgroundResource(
        if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
      )
      holder.text.setTextColor(
        ContextCompat.getColor(
          holder.text.context,
          if (selected) R.color.glass_on_surface else R.color.glass_on_surface_muted
        )
      )
      // Q 弹只做视觉；点击每次 bind 都重设，
      // 否则 RecyclerView 复用时闭包停留在旧 item，点A跳B喵。
      JellyTouch.attach(holder.text)
      holder.text.setOnClickListener { onClick(chip.id) }
      // 选中的 chip 弹一下，强调"就是我"喵
      if (selected) {
        holder.text.scaleX = 1.06f
        holder.text.scaleY = 0.96f
        holder.text.animate()
          .scaleX(1f).scaleY(1f)
          .setDuration(300)
          .setInterpolator(android.view.animation.OvershootInterpolator(3f))
          .start()
      } else {
        holder.text.scaleX = 1f
        holder.text.scaleY = 1f
      }
    }

    override fun getItemCount() = items.size

    class Holder(val text: TextView) : RecyclerView.ViewHolder(text)
  }

  // ================= 工具列表 =================

  private class ToolAdapter(
    private val onInvoke: (ToolEntry) -> Unit,
    private val onToggleFavourite: (ToolEntry) -> Unit,
  ) : RecyclerView.Adapter<ToolAdapter.Holder>() {

    private val items = ArrayList<ToolEntry>()

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<ToolEntry>) {
      items.clear()
      items.addAll(list)
      notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
      val view = LayoutInflater.from(parent.context).inflate(R.layout.item_tool, parent, false)
      return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
      holder.bind(items[position], onInvoke, onToggleFavourite)
    }

    override fun getItemCount() = items.size

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
      private val icon: ImageView = view.findViewById(R.id.tool_item_icon)
      private val name: TextView = view.findViewById(R.id.tool_item_name)
      private val desc: TextView = view.findViewById(R.id.tool_item_desc)
      private val cmd: TextView = view.findViewById(R.id.tool_item_cmd)
      private val fav: ImageButton = view.findViewById(R.id.tool_item_fav)

      fun bind(
        tool: ToolEntry,
        onInvoke: (ToolEntry) -> Unit,
        onToggleFavourite: (ToolEntry) -> Unit,
      ) {
        name.text = tool.name
        desc.text = tool.description
        cmd.text = tool.commandPreview

        // 用分类色的字母徽章，视觉对齐原生 NHLauncher 的多彩图标喵
        icon.setImageDrawable(ToolBadge.get(tool, itemView.resources.displayMetrics.density))

        // 外观参数：图标尺寸 / 文字大小 / 条目高度喵
        applyAppearance()

        val favourite = ToolRepository.isFavourite(tool.name)
        fav.setImageResource(if (favourite) R.drawable.ic_star_filled else R.drawable.ic_star_outline)
        fav.imageTintList = ContextCompat.getColorStateList(
          itemView.context,
          if (favourite) R.color.glass_accent else R.color.glass_on_surface_muted
        )

        itemView.setOnClickListener { onInvoke(tool) }
        fav.setOnClickListener { onToggleFavourite(tool) }
      }

      /** 应用侧边栏外观设置喵（图标尺寸 / 字号 / 条目高度） */
      private fun applyAppearance() {
        val d = itemView.resources.displayMetrics.density
        val iconPx = (PanelAppearance.iconDp() * d).toInt()
        icon.layoutParams = icon.layoutParams.apply {
          width = iconPx
          height = iconPx
        }
        val textSp = PanelAppearance.textSizeSp()
        name.textSize = textSp.toFloat()
        desc.textSize = (textSp - 3).coerceAtLeast(8).toFloat()
        cmd.textSize = (textSp - 4).coerceAtLeast(7).toFloat()
        // 条目高度喵
        val hPx = (PanelAppearance.itemHeightDp() * d).toInt()
        itemView.layoutParams = itemView.layoutParams.apply { height = hPx }
      }
    }
  }

  /** 图形化功能卡片列表喵（点开弹表单，没有收藏星标；末项是 chroot 挂载设置） */
  private class GraphicAdapter(
    private val onClick: (GraphicTools.GraphicTool) -> Unit,
    private val onChrootSettings: () -> Unit,
    private val onNhCenter: () -> Unit,
    private val onDolphyCenter: () -> Unit,
  ) : RecyclerView.Adapter<GraphicAdapter.Holder>() {

    private val items = ArrayList<GraphicTools.GraphicTool>()
    // 首项是 NetHunter 功能中心入口，末项是 chroot 设置喵
    private val nhCenterRow = 0
    private val dolphyRow = 1
    private val chrootRow: Int get() = items.size + 2

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<GraphicTools.GraphicTool>) {
      items.clear()
      items.addAll(list)
      notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
      val view = LayoutInflater.from(parent.context).inflate(R.layout.item_tool, parent, false)
      return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
      when (position) {
        nhCenterRow -> holder.bindNhCenter(onNhCenter)
        dolphyRow -> holder.bindDolphy(onDolphyCenter)
        chrootRow -> holder.bindChroot(onChrootSettings)
        else -> holder.bind(items[position - 2], onClick)
      }
    }

    override fun getItemCount() = items.size + 3  // 两个入口 + 工具 + chroot喵

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
      private val icon: ImageView = view.findViewById(R.id.tool_item_icon)
      private val name: TextView = view.findViewById(R.id.tool_item_name)
      private val desc: TextView = view.findViewById(R.id.tool_item_desc)
      private val cmd: TextView = view.findViewById(R.id.tool_item_cmd)
      private val fav: ImageButton = view.findViewById(R.id.tool_item_fav)

      fun bind(tool: GraphicTools.GraphicTool, onClick: (GraphicTools.GraphicTool) -> Unit) {
        val english = ToolI18n.isEnglish()
        name.text = GraphicTools.nameOf(tool, english)
        desc.text = GraphicTools.descOf(tool, english)
        cmd.text = "▸ " + if (english) "Open form" else "打开表单"
        icon.setImageResource(R.drawable.ic_tools_panel)
        fav.visibility = View.GONE
        applyAppearance(icon, name, desc, cmd)
        itemView.setOnClickListener { onClick(tool) }
      }

      /** NetHunter 图形化功能总入口喵 */
      fun bindNhCenter(onClick: () -> Unit) {
        val english = ToolI18n.isEnglish()
        name.text = if (english) "NetHunter Features" else "NetHunter 功能中心"
        desc.text = if (english) {
          "Chroot / services / wireless / USB / scanners"
        } else {
          "容器 · 服务 · 无线 · USB · 扫描，全部图形化"
        }
        cmd.text = "▸ " + if (english) "Open" else "打开"
        icon.setImageResource(R.drawable.ic_tools_panel)
        fav.visibility = View.GONE
        applyAppearance(icon, name, desc, cmd)
        itemView.setOnClickListener { onClick() }
      }

      /** Dolphy 功能中心入口喵 */
      fun bindDolphy(onClick: () -> Unit) {
        val english = ToolI18n.isEnglish()
        name.text = if (english) "Dolphy Features" else "Dolphy 功能中心"
        desc.text = if (english) {
          "NFC / RFID · IR · Bluetooth · Network · Tools"
        } else {
          "NFC 卡库 · 红外遥控 · 蓝牙 · 网络 · 工具"
        }
        cmd.text = "▸ " + if (english) "Open" else "打开"
        icon.setImageResource(R.drawable.ic_tools_panel)
        fav.visibility = View.GONE
        applyAppearance(icon, name, desc, cmd)
        itemView.setOnClickListener { onClick() }
      }

      fun bindChroot(onClick: () -> Unit) {
        val english = ToolI18n.isEnglish()
        name.text = if (english) "Kali Chroot Mount" else "Kali Chroot 挂载"
        desc.text = if (english) "Auto / ask / never mount on startup" else "启动时自动 / 询问 / 不挂载"
        cmd.text = "▸ " + if (ChrootManager.isMounted()) {
          if (english) "mounted" else "已挂载"
        } else {
          if (english) "not mounted" else "未挂载"
        }
        icon.setImageResource(R.drawable.ic_tools_panel)
        fav.visibility = View.GONE
        applyAppearance(icon, name, desc, cmd)
        itemView.setOnClickListener { onClick() }
      }

      /** 应用外观设置喵 */
      private fun applyAppearance(
        icon: ImageView, name: TextView, desc: TextView, cmd: TextView,
      ) {
        val d = itemView.resources.displayMetrics.density
        val iconPx = (PanelAppearance.iconDp() * d).toInt()
        icon.layoutParams = icon.layoutParams.apply { width = iconPx; height = iconPx }
        val textSp = PanelAppearance.textSizeSp()
        name.textSize = textSp.toFloat()
        desc.textSize = (textSp - 3).coerceAtLeast(8).toFloat()
        cmd.textSize = (textSp - 4).coerceAtLeast(7).toFloat()
        val hPx = (PanelAppearance.itemHeightDp() * d).toInt()
        itemView.layoutParams = itemView.layoutParams.apply { height = hPx }
      }
    }
  }
}
