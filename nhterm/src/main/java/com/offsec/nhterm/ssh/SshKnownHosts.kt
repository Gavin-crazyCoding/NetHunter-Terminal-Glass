package com.offsec.nhterm.ssh

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.core.content.edit
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.UserInfo
import java.security.MessageDigest

/**
 * 已知主机密钥存储喵。
 *
 * 对齐 ZeroTermux-Next 的主机密钥校验逻辑喵：
 *   - 第一次连接某主机时，显示对方主机密钥的算法与 SHA256 指纹，
 *     用户确认后才信任并保存；
 *   - 以后指纹一致就直接连接，不再询问；
 *   - 指纹变了（可能是有人冒充主机），显示「主机密钥已改变」，
 *     列出上次与这次的指纹，默认不连接。
 */
object SshKnownHosts {
  private const val PREF = "nhterm_ssh_known_hosts"

  data class Known(
    val host: String,
    val type: String,
    /** OpenSSH 风格的 SHA256:xxxx 指纹喵 */
    val fingerprint: String,
    /** 原始主机密钥 base64 喵 */
    val key: String,
  )

  private fun prefs(context: Context): SharedPreferences =
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

  /** host:port 作为键（22 端口只写 host，和 OpenSSH 习惯一致）喵 */
  fun hostId(host: String, port: Int): String =
    if (port == 22 || port <= 0) host else "$host:$port"

  fun get(context: Context, host: String, port: Int): Known? {
    val raw = prefs(context).getString("k:" + hostId(host, port), null) ?: return null
    val parts = raw.split('\u0000')
    if (parts.size < 4) return null
    return Known(parts[0], parts[1], parts[2], parts[3])
  }

  fun put(context: Context, host: String, port: Int, hk: HostKey) {
    val fp = fingerprint(hk.key)
    val raw = listOf(hostId(host, port), hk.type ?: "", fp, hk.key ?: "").joinToString("\u0000")
    prefs(context).edit { putString("k:" + hostId(host, port), raw) }
  }

  /** SHA-256 指纹（和 ssh-keygen 显示的 SHA256:xxxx 一致）喵 */
  fun fingerprint(keyBase64: String): String {
    val blob = runCatching { Base64.decode(keyBase64, Base64.DEFAULT) }.getOrNull() ?: return ""
    val md = MessageDigest.getInstance("SHA-256").digest(blob)
    return "SHA256:" + Base64.encodeToString(md, Base64.NO_WRAP or Base64.NO_PADDING)
  }

  fun clear(context: Context, host: String, port: Int) {
    prefs(context).edit { remove("k:" + hostId(host, port)) }
  }
}

/**
 * JSch 的主机密钥校验仓库喵。
 *
 * JSch 在连接时调用 [check]：
 *   - 返回 [HostKeyRepository.OK] → 继续连接
 *   - 返回 [HostKeyRepository.NOT_INCLUDED] → 首次遇到且用户拒绝 → 抛 UnknownHostKey
 *   - 返回 [HostKeyRepository.CHANGED] → 指纹变了且用户拒绝 → 抛 HostKey has been changed
 *
 * 用户确认通过 [confirm] 回调在后台线程阻塞完成（内部切到 UI 线程弹框）喵。
 */
class SshHostKeyRepository(
  private val context: Context,
  private val targetHost: String,
  private val targetPort: Int,
) : HostKeyRepository {

  /** 用户确认回调：参数为 (算法, 指纹)，返回是否信任喵 */
  var confirmFirstSeen: ((String, String) -> Boolean)? = null

  /** 指纹变化回调：参数为 (算法, 新指纹, 旧指纹)，返回是否信任新的喵 */
  var confirmChanged: ((String, String, String) -> Boolean)? = null

  /** 本次连接是否弹过确认框（用于在终端里给出提示）喵 */
  @Volatile var didConfirm = false

  override fun check(host: String, key: ByteArray): Int {
    if (key.isEmpty()) return HostKeyRepository.NOT_INCLUDED
    val hk = runCatching { HostKey(host, key) }.getOrNull() ?: return HostKeyRepository.NOT_INCLUDED
    val known = SshKnownHosts.get(context, targetHost, targetPort)
    val fp = SshKnownHosts.fingerprint(hk.key ?: return HostKeyRepository.NOT_INCLUDED)
    val type = hk.type ?: ""

    if (known != null) {
      if (known.key == hk.key) return HostKeyRepository.OK
      didConfirm = true
      val trust = confirmChanged?.invoke(type, fp, known.fingerprint) ?: false
      if (trust) {
        SshKnownHosts.put(context, targetHost, targetPort, hk)
        return HostKeyRepository.OK
      }
      return HostKeyRepository.CHANGED
    }

    // 第一次遇到这台主机喵
    didConfirm = true
    val trust = confirmFirstSeen?.invoke(type, fp) ?: false
    if (trust) {
      SshKnownHosts.put(context, targetHost, targetPort, hk)
      return HostKeyRepository.OK
    }
    return HostKeyRepository.NOT_INCLUDED
  }

  override fun add(hostkey: HostKey?, ui: UserInfo?) {
    hostkey ?: return
    SshKnownHosts.put(context, targetHost, targetPort, hostkey)
  }

  override fun remove(host: String?, type: String?) {
    SshKnownHosts.clear(context, targetHost, targetPort)
  }

  override fun remove(host: String?, type: String?, key: ByteArray?) {
    SshKnownHosts.clear(context, targetHost, targetPort)
  }

  override fun getKnownHostsRepositoryID(): String = "nhterm"

  override fun getHostKey(): Array<HostKey> = emptyArray()

  override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
}
