package com.offsec.nhterm.tools

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.View
import kotlin.math.roundToInt

/**
 * 液态玻璃背景（对背景透明版）喵。
 *
 * 做法（对齐 iOS Liquid Glass 的材质方程，但不依赖 Compose）：
 *   1. 从窗口根 View 抓一张当前画面（PixelCopy 更好，但 drawToBitmap 对 View 树够用）；
 *   2. 降采样到 1/6 再 Stack Blur —— 这就是"背景采样 + 模糊"；
 *   3. 裁出面板所在区域，给模糊图叠一层冷色 tint + 饱和度提升；
 *   4. 画一条沿左上→右下的高光斜带（specular）与边缘折射亮线；
 *   5. 作为面板背景 drawable 设置上去。
 *
 * 结果：面板透出的是**模糊后的终端背景**，文字不可读，但能感受到底下有内容 ——
 * 这正是用户要的"对背景透明的流体玻璃"喵。
 *
 * 降级：API < 31 或低端设备时采样步长更大、模糊半径更小，
 * 代价是模糊更糙，但绝不影响终端输入喵。
 */
object GlassBackdrop {

  /**
   * 抓取背景并为面板生成玻璃底喵。
   * @param anchor 面板视图（用来算自己在窗口中的位置）
   * @param onReady 生成好的 Bitmap 由调用方包成 drawable 设置
   */
  @SuppressLint("ClickableViewAccessibility")
  fun capture(
    activity: Activity,
    anchor: View,
    onReady: (Bitmap) -> Unit,
  ) {
    // 抽屉关闭时被平移到屏幕外，getDrawingRect 的 left 是负值；
    // 但它最终滑出后贴左边缘（gravity=start），所以目标是 x=0。
    // y 坐标不受水平平移影响，用屏幕绝对坐标才准喵。
    val location = IntArray(2)
    anchor.getLocationOnScreen(location)
    captureRect(
      activity,
      panelLeft = 0,
      panelTop = location[1],
      panelW = anchor.width.coerceAtLeast(1),
      panelH = anchor.height.coerceAtLeast(1),
      cornerPx = 26f,
      onReady = onReady,
    )
  }

  /**
   * 抓取指定屏幕矩形并生成玻璃底喵。
   *
   * 给 AI 悬浮面板这类**不贴边**的圆角卡片用喵：矩形可以任意，
   * 圆角按调用方给的像素半径裁切，其余光学处理与侧边栏完全一致喵。
   */
  @SuppressLint("ClickableViewAccessibility")
  fun captureRect(
    activity: Activity,
    panelLeft: Int,
    panelTop: Int,
    panelW: Int,
    panelH: Int,
    cornerPx: Float,
    onReady: (Bitmap) -> Unit,
  ) {
    val root = activity.window.decorView.rootView
    val full = Bitmap.createBitmap(
      root.width.coerceAtLeast(1),
      root.height.coerceAtLeast(1),
      Bitmap.Config.ARGB_8888,
    )
    val canvas = Canvas(full)
    root.draw(canvas)

    // 降采样采样（低端设备步长更大）
    val lowEnd = Build.VERSION.SDK_INT < 31 ||
      activity.resources.configuration.smallestScreenWidthDp < 360
    val downscale = if (lowEnd) 8 else 6
    val bw = (panelW / downscale).coerceAtLeast(1)
    val bh = (panelH / downscale).coerceAtLeast(1)

    val srcLeft = panelLeft.coerceAtLeast(0)
    val srcTop = panelTop.coerceAtLeast(0)
    val sample = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val sampleCanvas = Canvas(sample)
    val samplePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val srcRect = Rect(
      srcLeft,
      srcTop,
      (srcLeft + panelW).coerceAtMost(full.width),
      (srcTop + panelH).coerceAtMost(full.height),
    )
    val dstRect = Rect(0, 0, bw, bh)
    sampleCanvas.drawBitmap(full, srcRect, dstRect, samplePaint)

    val radius = if (lowEnd) 4 else 8
    // 尺寸过小（面板刚布局完 width/height 还是 0）时直接跳过模糊，避免越界喵
    if (bw < 2 || bh < 2) {
      full.recycle(); sample.recycle()
      return
    }
    val blurredRaw = StackBlur.blur(sample, radius)

    // ---- 光学扭曲喵 ----
    // 先做边缘折射（背景被"吸"进玻璃），再做色散（RGB 错位）喵。
    // 只在边缘带内计算，中间直接拷贝，开销可控喵。
    val cornerSample = (bw * 26f / 320f).coerceAtLeast(3f)  // 面板圆角按比例缩到采样图
    val refractionBand = (bw * 0.14f).toInt().coerceIn(3, bw / 3)
    val refractionStrength = if (lowEnd) 2.2f else 3.6f
    val refracted = GlassRefraction.apply(
      blurredRaw, refractionBand, refractionStrength, cornerSample
    )
    val blurred = GlassRefraction.chromaticEdge(
      refracted, refractionBand, if (lowEnd) 0.5f else 0.9f, cornerSample
    )

    // 放大回面板尺寸，叠 tint / 高光 / 折射边
    val glass = Bitmap.createBitmap(panelW, panelH, Bitmap.Config.ARGB_8888)
    val g = Canvas(glass)
    val upPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    g.drawBitmap(blurred, dstRect, Rect(0, 0, panelW, panelH), upPaint)

    // 冷色 glass tint：透明度调高（0x42 ≈ 26%），让模糊背景更透出来喵。
    // 之前是 0x86（52%）太厚，看起来像纯色块而不是玻璃喵。
    // tint 透明度由用户的外观设置决定喵（PanelAppearance.alpha）
    PanelAppearance.init(activity)
    val userTint = PanelAppearance.tintAlpha()
    val tint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(userTint, 0x18, 0x24, 0x3A)
      xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }
    // 关键修复喵：tint 层必须用 SRC_OVER 正常盖住模糊底，
    // 而不是 SRC_ATOP（那样只改 alpha 不改颜色，越叠越白）。
    tint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
    g.drawRect(RectF(0f, 0f, panelW.toFloat(), panelH.toFloat()), tint)
    tint.xfermode = null

    // 亮度校验喵：tint 很轻时（面板通透），高光层要相应减弱，
    // 否则白色高光相对占比过大，看起来就是"发白没质感"喵。
    // 这里算一个 0..1 的高光缩放因子 = tint 越重 → 高光可越强。
    val hiliteScale = (userTint / 216f).coerceIn(0.35f, 1f)

    // ================= 果冻质感喵 =================
    // 真玻璃不是"一层白"，它有厚度：顶部边缘有一道厚高光（光从上方来），
    // 底部有内阴影（厚度造成的暗部），四周有内侧倒角渐变。
    // 这三层叠起来才有"一小滩果冻粘在手机上"的立体感喵。

    val rOuter = RectF(0f, 0f, panelW.toFloat(), panelH.toFloat())

    // ① 内侧倒角：从边缘向内 22px 的渐变，模拟玻璃厚度带来的暗角喵
    val bevelIn = maxOf(14f, panelW * 0.045f)
    val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = LinearGradient(
        0f, 0f, 0f, bevelIn,
        intArrayOf(
          Color.argb(0x1C, 0x00, 0x00, 0x00),   // 顶部内侧略暗
          Color.argb(0x00, 0x00, 0x00, 0x00),
        ),
        null, Shader.TileMode.CLAMP
      )
    }
    g.drawRect(rOuter, bevelPaint)

    // ② 顶部厚高光：模拟光透过玻璃上缘的亮带（果冻的"肉感"来源）喵
    val topHLHeight = maxOf(20f, panelH * 0.035f)
    val topHL = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = LinearGradient(
        0f, 0f, 0f, topHLHeight,
        intArrayOf(
          Color.argb((0x5A * hiliteScale).toInt(), 0xFF, 0xFF, 0xFF),
          Color.argb((0x22 * hiliteScale).toInt(), 0xFF, 0xFF, 0xFF),
          Color.argb(0x00, 0xFF, 0xFF, 0xFF),
        ),
        floatArrayOf(0f, 0.35f, 1f),
        Shader.TileMode.CLAMP
      )
      xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    g.drawRect(
      RectF(0f, 0f, panelW.toFloat(), topHLHeight), topHL
    )
    topHL.xfermode = null

    // ③ 斜向大面积高光（原来的 specular，弱化但保留）喵
    val spec = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = LinearGradient(
        0f, 0f, panelW * 0.9f, panelH * 0.75f,
        intArrayOf(
          Color.argb((0x24 * hiliteScale).toInt(), 0xFF, 0xFF, 0xFF),
          Color.argb((0x0A * hiliteScale).toInt(), 0xFF, 0xFF, 0xFF),
          Color.argb(0x00, 0xFF, 0xFF, 0xFF),
        ),
        floatArrayOf(0f, 0.4f, 1f),
        Shader.TileMode.CLAMP,
      )
      xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    g.drawRect(rOuter, spec)
    spec.xfermode = null

    // ④ 底部内阴影：玻璃厚度的暗部，让"滩"有了落地感喵
    val bottomShHeight = maxOf(26f, panelH * 0.045f)
    val bottomSh = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = LinearGradient(
        0f, panelH - bottomShHeight, 0f, panelH.toFloat(),
        intArrayOf(
          Color.argb(0x00, 0x00, 0x00, 0x00),
          Color.argb(0x30, 0x00, 0x00, 0x00),
        ),
        null, Shader.TileMode.CLAMP
      )
    }
    g.drawRect(
      RectF(0f, panelH - bottomShHeight, panelW.toFloat(), panelH.toFloat()), bottomSh
    )

    // ⑤ 双线边缘：外亮线 + 内暗线 = 玻璃厚度的"切割面"喵
    val edgeOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = maxOf(1.5f, panelW * 0.004f)
      color = Color.argb(0x66, 0xFF, 0xFF, 0xFF)
    }
    val rr = RectF(1.2f, 1.2f, panelW - 1.2f, panelH - 1.2f)
    g.drawRoundRect(rr, cornerPx, cornerPx, edgeOuter)

    val edgeInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1f
      color = Color.argb(0x1A, 0x00, 0x00, 0x00)
    }
    val rr2 = RectF(3.2f, 3.2f, panelW - 3.2f, panelH - 3.2f)
    g.drawRoundRect(rr2, (cornerPx - 2f).coerceAtLeast(0f), (cornerPx - 2f).coerceAtLeast(0f), edgeInner)

    // ⑥ 左上角一枚柔和高光斑点（果冻表面的反光点）喵
    val glint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = android.graphics.RadialGradient(
        panelW * 0.22f, panelH * 0.08f,
        maxOf(panelW * 0.42f, panelH * 0.16f),
        intArrayOf(
          Color.argb((0x38 * hiliteScale).toInt(), 0xFF, 0xFF, 0xFF),
          Color.argb(0x00, 0xFF, 0xFF, 0xFF),
        ),
        null, Shader.TileMode.CLAMP
      )
      xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    g.drawRect(rOuter, glint)
    glint.xfermode = null

    // ⑦ 最后把整块玻璃裁成圆角矩形 —— 让它像"一滩"而不是一块方板喵
    val clipPath = Path().apply {
      addRoundRect(
        RectF(0f, 0f, panelW.toFloat(), panelH.toFloat()),
        cornerPx, cornerPx, Path.Direction.CW
      )
    }
    val clipped = Bitmap.createBitmap(panelW, panelH, Bitmap.Config.ARGB_8888)
    val cc = Canvas(clipped)
    cc.clipPath(clipPath)
    cc.drawBitmap(glass, 0f, 0f, null)
    glass.recycle()

    full.recycle()
    sample.recycle()
    if (blurredRaw !== blurred) blurredRaw.recycle()
    if (refracted !== blurred && refracted !== blurredRaw) refracted.recycle()
    if (blurred !== sample) blurred.recycle()

    onReady(clipped)
  }
}
