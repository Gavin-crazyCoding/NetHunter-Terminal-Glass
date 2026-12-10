package com.offsec.nhterm.component.completion

import com.offsec.nhterm.component.NeoComponent

class CompletionComponent : NeoComponent {
  override fun onServiceInit() {
    // 历史补全放最前面：ProviderDetector 取 providers[0]，
    // 而 canComplete 已经排除了路径类输入，所以不会抢文件补全喵
    CompletionManager.registerProvider(HistoryCompletionProvider())
    CompletionManager.registerProvider(FileCompletionProvider())
    CompletionManager.registerProvider(ProgramCompletionProvider())
  }

  override fun onServiceDestroy() {
  }

  override fun onServiceObtained() {
  }
}

object CompletionManager {
  private val candidateProviders = mutableMapOf<String, ICandidateProvider>()

  fun registerProvider(provider: ICandidateProvider) {
    this.candidateProviders[provider.providerName] = provider
  }

  private fun unregisterProvider(providerName: String) {
    this.candidateProviders.remove(providerName)
  }

  fun unregisterProvider(provider: ICandidateProvider) {
    unregisterProvider(provider.providerName)
  }

  fun getProvider(providerName: String): ICandidateProvider? {
    return candidateProviders[providerName]
  }

  fun tryCompleteFor(text: String): CompletionResult {
    val detector = detectProviders(text)
    val provider = detector.detectBest()

    val candidates = provider?.provideCandidates(text) ?: listOf()
    return CompletionResult(candidates, detector)
  }

  private fun detectProviders(text: String): ProviderDetector {
    return ProviderDetector(candidateProviders.values
      .takeWhile { it.canComplete(text) })
  }
}

class ProviderDetector(private val providers: List<ICandidateProvider>) : MarkScoreListener {
  private var detectedProvider: ICandidateProvider? = null

  override fun onMarkScore(score: Int) {
    // TODO: Save provider score
  }

  fun detectBest(): ICandidateProvider? {
    // TODO: detect best
    detectedProvider = if (providers.isEmpty())
      null
    else
      providers[0]

    return detectedProvider
  }
}
