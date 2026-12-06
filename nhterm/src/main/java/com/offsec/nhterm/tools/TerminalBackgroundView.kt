package com.offsec.nhterm.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.util.AttributeSet
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import kotlin.math.max

/**
 * 终端背景容器喵：纯色 / 图片 / 视频三合一。
 *
 * 结构：
 *   FrameLayout
 *     ├─ TextureView（仅视频模式显示，循环静音播放）
 *     └─ DimOverlay（自绘压暗层 + 图片/纯色绘制）
 *
 * 选这个结构的原因：TextureView 的 onDraw 是 final 不能重写，
 * 所以把"画东西"的职责放到一个并列的自绘 View 上喵。
 */
class TerminalBackgroundView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

  private val texture: TextureView
  private val painter: Painter

  private var player: MediaPlayer? = null
  private var stRef: SurfaceTexture? = null

  init {
    texture = TextureView(context).apply {
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
      visibility = GONE
      surfaceTextureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
          stRef = st
          if (BackgroundManager.type() == BackgroundManager.TYPE_VIDEO) startVideo()
        }
        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
          stRef = null
          stopVideo()
          return true
        }
        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
      }
    }
    painter = Painter(context)
    addView(texture)
    addView(painter, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
  }

  fun apply() {
    BackgroundManager.init(context)
    stopVideo()
    painter.loadImage()

    if (BackgroundManager.type() == BackgroundManager.TYPE_VIDEO) {
      texture.visibility = VISIBLE
      if (stRef != null) startVideo()
    } else {
      texture.visibility = GONE
    }
    painter.invalidate()
  }

  private fun startVideo() {
    val uri: Uri = BackgroundManager.resolvedUri() ?: return
    val st = stRef ?: return
    runCatching {
      player?.release()
      player = MediaPlayer().apply {
        setDataSource(context, uri)
        setSurface(Surface(st))
        isLooping = true
        setVolume(0f, 0f)   // 静音，不抢音频焦点喵
        setOnPreparedListener { it.start() }
        prepareAsync()
      }
    }.onFailure {
      runCatching { player?.release() }
      player = null
    }
  }

  private fun stopVideo() {
    runCatching { player?.stop() }
    runCatching { player?.release() }
    player = null
  }

  fun release() {
    stopVideo()
    painter.release()
  }

  /** 负责画图片/纯色 + 压暗层喵 */
  private class Painter(context: Context) : android.view.View(context) {
    private var bitmap: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint()

    fun loadImage() {
      bitmap?.recycle()
      bitmap = null
      if (BackgroundManager.type() == BackgroundManager.TYPE_IMAGE) {
        val uri = BackgroundManager.resolvedUri() ?: return
        bitmap = runCatching {
          context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
      }
    }

    fun release() {
      bitmap?.recycle()
      bitmap = null
    }

    override fun onDraw(canvas: Canvas) {
      BackgroundManager.init(context)
      val w = width.toFloat()
      val h = height.toFloat()
      if (w <= 0f || h <= 0f) return

      when (BackgroundManager.type()) {
        BackgroundManager.TYPE_COLOR -> canvas.drawColor(BackgroundManager.color())
        BackgroundManager.TYPE_IMAGE -> {
          val bmp = bitmap
          if (bmp != null) {
            val scale = max(w / bmp.width, h / bmp.height)
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val left = (w - dw) / 2f
            val top = (h - dh) / 2f
            canvas.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), paint)
          } else {
            canvas.drawColor(Color.BLACK)
          }
        }
        BackgroundManager.TYPE_VIDEO -> Unit   // 视频层可见时这里透明喵
        else -> canvas.drawColor(Color.BLACK)
      }

      val dim = BackgroundManager.dim()
      if (dim > 0 && BackgroundManager.type() != BackgroundManager.TYPE_NONE) {
        dimPaint.color = Color.argb(dim * 255 / 100, 0, 0, 0)
        canvas.drawRect(0f, 0f, w, h, dimPaint)
      }
    }
  }
}
