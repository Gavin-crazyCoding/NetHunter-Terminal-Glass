package com.offsec.nhterm.ai

import android.content.Context
import android.graphics.Typeface

/**
 * AI 模块的设计 token 喵。
 *
 * 依据 de-ai-ui 的四步规范重构，但**保留流体玻璃 + 果冻效果**喵：
 *   - Step 1 统一间距：全部 8px 栅格（4px 仅用于图标与紧邻文字）喵
 *   - Step 2 视觉降噪：中性灰阶做层次，单一主色只占极小面积喵
 *   - Step 3 图标去 Emoji：全部换成文字/几何符号，等宽数字喵
 *   - Step 4 文案提纯：去掉 AI 腔与感叹号喵
 *
 * 玻璃质感（背景模糊 + 折射 + 高光）沿用 GlassStyle / GlassRefraction，
 * 果冻动效沿用 JellyTouch —— 这里只负责"秩序"喵。
 */
object AiDesign {

  // ==================== 间距：严格 8px 栅格喵 ====================
  /** 紧凑（图标与文字之间）喵 */
  const val SPACE_TIGHT = 4
  /** 列表项内间距喵 */
  const val SPACE_SM = 8
  /** 模块内部间距喵 */
  const val SPACE_MD = 16
  /** 模块之间喵 */
  const val SPACE_LG = 24
  /** 页面外边距喵 */
  const val SPACE_XL = 32

  // ==================== 圆角阶梯：克制喵 ====================
  /** 小徽章/状态喵 */
  const val RADIUS_SM = 8
  /** 按钮/输入框喵 */
  const val RADIUS_MD = 12
  /** 卡片喵（≤20，不做胶囊）喵 */
  const val RADIUS_CARD = 20
  /** 面板喵 */
  const val RADIUS_PANEL = 24

  // ==================== 配色：中性灰阶 + 单主色喵 ====================
  // 90%：中性底色与文字喵
  const val BG_DEEP = "#0E1418"       // 面板底喵
  const val SURFACE = "#161E24"       // 卡片底喵
  const val SURFACE_ALT = "#1D272E"   // 输入/次级喵
  const val TEXT_PRIMARY = "#E6EDF2"  // 主文字喵
  const val TEXT_SECOND = "#A8B8C4"   // 次文字喵
  const val TEXT_MUTED = "#6E828F"    // 弱化文字喵
  const val BORDER = "#14FFFFFF"      // 极弱中性描边（8% 以内）喵
  // 8%：柔和中性填充喵
  const val FILL_SOFT = "#0AFFFFFF"
  // 2%：唯一主色（低饱和蓝）喵
  const val ACCENT = "#5B8DEF"
  const val ACCENT_SOFT = "#2A4A7A"
  // 语义色：低饱和，不抢戏喵
  const val STATUS_OK = "#5FA878"
  const val STATUS_WARN = "#B99550"
  const val STATUS_ERR = "#C46A62"

  // ==================== 字体喵 ====================
  /** 现代无衬线（中文用系统黑体）喵 */
  fun bodyFont(context: Context): Typeface {
    // 系统中文字体优先，避免默认宋体喵
    return runCatching {
      Typeface.createFromAsset(context.assets, "fonts/Geist.ttf")
    }.getOrDefault(Typeface.DEFAULT)
  }

  /** 等宽字体（数字、代码）喵 */
  fun monoFont(): Typeface = Typeface.MONOSPACE

  // ==================== 尺寸喵 ====================
  const val TEXT_TITLE = 16f
  const val TEXT_BODY = 14f
  const val TEXT_CAPTION = 12f
  const val TEXT_MICRO = 11f

  /** 头像/按钮尺寸喵 */
  const val ENTRY_SIZE = 48

  // ==================== 文案提纯喵 ====================
  // 去 AI 腔：不用「智能赋能 / 一键 / 强大 / ！」喵
  // 状态用真实业务词喵
  const val LABEL_ENABLED = "已启用"
  const val LABEL_DISABLED = "未启用"
  const val LABEL_RUNNING = "运行中"
  const val LABEL_STOPPED = "已停止"
  const val LABEL_PROCESSING = "处理中"
  const val LABEL_DONE = "完成"
  const val LABEL_FAILED = "失败"

  /**
   * 状态符号：用几何符号替代 Emoji 喵。
   *
   * 不用 ● ○ ✓ ✗ ⚙ 这些 emoji 味的字符，
   * 用更克制的方形/竖线符号喵。
   */
  object Symbol {
    /** 正常/激活：实心方块喵 */
    const val ON = "■"
    /** 未激活：空心方块喵 */
    const val OFF = "□"
    /** 进行中：竖线喵 */
    const val BUSY = "▌"
    /** 分隔点喵 */
    const val DOT = "·"
  }
}
