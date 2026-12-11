package com.offsec.nhterm.ai

import android.content.Context
import android.speech.tts.TextToSpeech

/**
 * TTS 朗读辅助喵。
 *
 * TextToSpeech 初始化是异步的，这里用一个短等待，
 * 让工具调用能同步返回结果喵。
 */
object AgentSpeech {
  @Volatile
  private var tts: TextToSpeech? = null

  fun speak(context: Context, text: String): Boolean {
        val ready = java.util.concurrent.CountDownLatch(1)
    var ok = false
    val instance = tts ?: runCatching {
      TextToSpeech(context.applicationContext) { status ->
        ok = status == TextToSpeech.SUCCESS
        ready.countDown()
      }
    }.getOrNull() ?: return false

    tts = instance
    if (instance.isSpeaking) instance.stop()

    runCatching {
      instance.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
        override fun onStart(id: String?) { }
        override fun onDone(id: String?) { }
        override fun onError(id: String?) { }
      })
      val result = instance.speak(
        text,
        TextToSpeech.QUEUE_FLUSH,
        null,
        "agent_${System.currentTimeMillis()}",
      )
      ok = result == TextToSpeech.SUCCESS
    }

    // TTS 若刚创建，等初始化完成喵
    ready.await(3, java.util.concurrent.TimeUnit.SECONDS)
    return ok
  }
}
