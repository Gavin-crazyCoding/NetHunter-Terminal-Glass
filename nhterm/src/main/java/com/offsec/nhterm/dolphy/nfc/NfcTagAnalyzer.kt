package com.offsec.nhterm.dolphy.nfc

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.Ndef
import android.nfc.tech.NfcA
import java.util.Locale

/**
 * NFC 标签分析器喵（移植自 Dolphy 的 `NfcTagAnalyzer.kt`）。
 *
 * 一次扫描能拿到：
 *   - UID / 技术列表 / 是否可写 / 容量
 *   - NDEF 内容（文本 / URI / 原始十六进制）
 *   - NTAG21x 型号与密码保护状态
 *   - EMV 银行卡检测（PPSE 探测）
 *   - 结合 [CardCatalog] 反查这是什么卡喵
 *
 * 与原版的差异：
 *   1. 去掉 kotlinx.coroutines —— 改成同步方法，调用方自己丢线程喵；
 *   2. 去掉 Room 实体 —— 用纯数据类 [NfcScan]喵；
 *   3. 修正原版里的乱码字符串（原文件有明显编码损坏）喵。
 */
data class NfcScan(
  val scannedAtMillis: Long = System.currentTimeMillis(),
  val uidHex: String = "",
  val type: String = "",
  val techListCsv: String = "",
  val writable: Boolean? = null,
  val maxSizeBytes: Int? = null,
  val ndefRecordType: String? = null,
  val ndefContent: String? = null,
  val ndefHex: String? = null,
  val ntagType: String? = null,
  val isReadOnly: Boolean? = null,
  val passwordProtectionSupported: Boolean? = null,
  val passwordProtectionEnabled: Boolean? = null,
  val analysisVerdict: String = "",
  val emvDetected: Boolean = false,
  val emvInfo: String? = null,
  /** 卡库里匹配到的卡名喵 */
  val matchedCards: List<String> = emptyList(),
)

object NfcTagAnalyzer {

  /** 从 Intent 解析标签并分析喵（同步，调用方放后台线程）喵 */
  fun analyzeIntent(intent: Intent, context: android.content.Context): NfcScan? {
    val action = intent.action ?: return null
    if (action != NfcAdapter.ACTION_TAG_DISCOVERED &&
      action != NfcAdapter.ACTION_TECH_DISCOVERED &&
      action != NfcAdapter.ACTION_NDEF_DISCOVERED
    ) return null

    val tag: Tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG) ?: return null
    return analyzeTag(tag, context)
  }

  /** 分析一个 Tag 对象喵 */
  fun analyzeTag(tag: Tag, context: android.content.Context?): NfcScan {
    val uidHex = tag.id?.toHexString(sep = " ")?.uppercase(Locale.US).orEmpty()
    val techSimple = tag.techList.orEmpty().map { it.substringAfterLast('.') }
    val techListCsv = techSimple.joinToString(", ")

    var writable: Boolean? = null
    var maxSizeBytes: Int? = null
    var ndefRecordType: String? = null
    var ndefContent: String? = null
    var ndefHex: String? = null

    // ---- NDEF 读取喵 ----
    Ndef.get(tag)?.let { ndef ->
      try {
        ndef.connect()
        writable = runCatching { ndef.isWritable }.getOrNull()
        maxSizeBytes = runCatching { ndef.maxSize }.getOrNull()
        val msg = runCatching { ndef.ndefMessage ?: ndef.cachedNdefMessage }.getOrNull()
        if (msg != null) {
          val summary = summarizeNdef(msg)
          ndefRecordType = summary.first
          ndefContent = summary.second
          ndefHex = summary.third
        }
      } catch (_: Exception) {
      } finally {
        runCatching { ndef.close() }
      }
    }

    // ---- NTAG21x 识别喵 ----
    val ntag = detectNtag21x(tag)
    val isReadOnly = writable?.not()

    // ---- EMV 银行卡探测喵 ----
    val emv = detectEmv(tag)

    val type = when {
      emv != null -> "EMV 银行卡"
      ndefRecordType != null -> "NDEF"
      techSimple.contains("IsoDep") -> "NFC Type 4"
      techSimple.contains("NfcA") -> "ISO 14443-A"
      techSimple.contains("NfcB") -> "ISO 14443-B"
      techSimple.contains("NfcF") -> "FeliCa"
      techSimple.contains("NfcV") -> "ISO 15693"
      else -> "未知"
    }

    val (passwordSupported, passwordEnabled) = if (ntag != null) {
      val cfg = readNtagConfig(tag, ntag.configStartPage, ntag.lastUserPage)
      true to cfg
    } else null to null

    // ---- 综合结论喵 ----
    val verdict = buildString {
      append(if (ntag != null) ntag.name else "未知卡型")
      if (isReadOnly == true) append(" · 只读")
      if (passwordSupported == true) {
        append(
          when (passwordEnabled) {
            true -> " · 密码保护：已启用"
            false -> " · 密码保护：未启用"
            null -> " · 密码保护：读取失败"
          }
        )
      }
      if (emv != null) append(" · EMV")
    }

    // ---- 卡库反查喵 ----
    val matched = if (context != null) {
      CardCatalog.identify(context, atqaOf(tag), sakOf(tag)).map { it.name }
    } else emptyList()

    return NfcScan(
      uidHex = uidHex,
      type = type,
      techListCsv = techListCsv,
      writable = writable,
      maxSizeBytes = maxSizeBytes,
      ndefRecordType = ndefRecordType,
      ndefContent = ndefContent,
      ndefHex = ndefHex,
      ntagType = ntag?.name,
      isReadOnly = isReadOnly,
      passwordProtectionSupported = passwordSupported,
      passwordProtectionEnabled = passwordEnabled,
      analysisVerdict = verdict,
      emvDetected = emv != null,
      emvInfo = emv,
      matchedCards = matched,
    )
  }

  // ==================== 内部实现喵 ====================

  private data class NtagInfo(
    val name: String,
    val configStartPage: Int,
    val lastUserPage: Int,
  )

  /** 读 NTAG21x 的存储大小，判断型号喵 */
  private fun detectNtag21x(tag: Tag): NtagInfo? {
    val nfcA = NfcA.get(tag) ?: return null
    return try {
      nfcA.connect()
      val resp = nfcA.transceive(byteArrayOf(0x60))
      if (resp.size < 7) return null
      when (resp[6].toInt() and 0xFF) {
        0x0F -> NtagInfo("NTAG213", 0x29, 0x27)
        0x11 -> NtagInfo("NTAG215", 0x83, 0x81)
        0x13 -> NtagInfo("NTAG216", 0xE3, 0xE1)
        else -> null
      }
    } catch (_: Exception) {
      null
    } finally {
      runCatching { nfcA.close() }
    }
  }

  /** 读 NTAG 配置页判断密码保护喵 */
  private fun readNtagConfig(tag: Tag, configPage: Int, lastUserPage: Int): Boolean? {
    val nfcA = NfcA.get(tag) ?: return null
    return try {
      nfcA.connect()
      val resp = nfcA.transceive(byteArrayOf(0x30, configPage.toByte()))
      if (resp.size < 4) return null
      val auth0 = resp[3].toInt() and 0xFF
      when {
        auth0 == 0xFF -> false
        auth0 <= lastUserPage -> true
        else -> false
      }
    } catch (_: Exception) {
      null
    } finally {
      runCatching { nfcA.close() }
    }
  }

  /** 用 PPSE 探测是否是 EMV 银行卡喵 */
  private fun detectEmv(tag: Tag): String? {
    val isoDep = IsoDep.get(tag) ?: return null
    return try {
      isoDep.connect()
      isoDep.timeout = 1200
      // SELECT PPSE: 2PAY.SYS.DDF01喵
      val ppse = byteArrayOf(
        0x00, 0xA4.toByte(), 0x04, 0x00, 0x0E,
        0x32, 0x50, 0x41, 0x59, 0x2E, 0x53, 0x59, 0x53,
        0x2E, 0x44, 0x44, 0x46, 0x30, 0x31, 0x00,
      )
      val resp = isoDep.transceive(ppse)
      if (resp.size < 2) return null
      val sw1 = resp[resp.size - 2].toInt() and 0xFF
      val sw2 = resp[resp.size - 1].toInt() and 0xFF
      if (sw1 == 0x90 && sw2 == 0x00) "PPSE 响应成功，是 EMV 银行卡" else null
    } catch (_: Exception) {
      null
    } finally {
      runCatching { isoDep.close() }
    }
  }

  /** 从 NfcA 取 ATQA（4 字节）喵 */
  private fun atqaOf(tag: Tag): String = runCatching {
    NfcA.get(tag)?.atqa?.toHexString() ?: ""
  }.getOrDefault("")

  /** 从 NfcA 取 SAK喵 */
  private fun sakOf(tag: Tag): String = runCatching {
    NfcA.get(tag)?.sak?.let { (it.toInt() and 0xFF).toString(16).uppercase() } ?: ""
  }.getOrDefault("")

  /** 汇总 NDEF：返回 (类型, 文本内容, 原始十六进制)喵 */
  private fun summarizeNdef(msg: android.nfc.NdefMessage): Triple<String?, String?, String?> {
    val record = msg.records.firstOrNull() ?: return Triple(null, null, null)
    val raw = runCatching { msg.toByteArray().toHexString(" ") }.getOrNull()
    val typeName = when {
      record.tnf == android.nfc.NdefRecord.TNF_WELL_KNOWN &&
        record.type?.contentEquals(android.nfc.NdefRecord.RTD_TEXT) == true -> "文本"
      record.tnf == android.nfc.NdefRecord.TNF_WELL_KNOWN &&
        record.type?.contentEquals(android.nfc.NdefRecord.RTD_URI) == true -> "URI"
      record.tnf == android.nfc.NdefRecord.TNF_MIME_MEDIA -> "MIME"
      else -> "其它"
    }
    val content = runCatching {
      val payload = record.payload ?: return@runCatching null
      when (typeName) {
        "文本" -> {
          // 状态字节：bit7=编码，bit0-5=语言码长度喵
          val status = payload[0].toInt() and 0xFF
          val langLen = status and 0x3F
          String(payload, 1 + langLen, payload.size - 1 - langLen, Charsets.UTF_8)
        }
        "URI" -> {
          val prefix = payload[0].toInt() and 0xFF
          val uriPrefix = listOf(
            "", "http://www.", "https://www.", "http://", "https://",
            "tel:", "mailto:", "ftp://anonymous:anonymous@", "ftp://ftp.",
          ).getOrElse(prefix) { "" }
          uriPrefix + String(payload, 1, payload.size - 1, Charsets.UTF_8)
        }
        else -> String(payload, Charsets.UTF_8)
      }
    }.getOrNull()
    return Triple(typeName, content, raw)
  }
}
