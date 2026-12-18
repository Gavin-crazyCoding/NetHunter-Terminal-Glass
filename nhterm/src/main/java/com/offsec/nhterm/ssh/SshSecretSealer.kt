package com.offsec.nhterm.ssh

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * SSH 敏感数据封存器喵。
 *
 * 对齐 ZeroTermux-Next 的 Android Keystore 封存逻辑喵：
 *   密码、私钥这类敏感内容不再以明文写进 SharedPreferences，
 *   而是用 AndroidKeyStore 里不可导出的 AES-256 密钥做 AES-GCM 加密喵。
 *
 * 降级喵：
 *   Android 6.0 (API 23) 以下没有 AES-GCM，直接返回 null 表示不能封存，
 *   调用方按原有方式存明文（minSdk 21 的老设备仍可用）喵。
 */
object SshSecretSealer {
  private const val ANDROID_KEY_STORE = "AndroidKeyStore"
  private const val ALIAS = "nhterm_ssh_secret_key"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val GCM_IV_LENGTH = 12
  private const val GCM_TAG_BITS = 128

  private fun supported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M

  private fun getKey(): SecretKey {
    val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
    (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE).apply {
      init(
        KeyGenParameterSpec.Builder(ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(256)
          .build()
      )
    }.generateKey()
  }

  /** 加密成 base64（iv + ciphertext）喵；不支持或失败返回 null 喵 */
  fun seal(plain: String): String? {
    if (!supported() || plain.isEmpty()) return null
    return runCatching {
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, getKey())
      val iv = cipher.iv
      val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
      Base64.encodeToString(iv + ct, Base64.NO_WRAP)
    }.getOrNull()
  }

  /** 解密喵；失败返回 null 喵 */
  fun open(sealed: String): String? {
    if (!supported() || sealed.isEmpty()) return null
    return runCatching {
      val raw = Base64.decode(sealed, Base64.NO_WRAP)
      if (raw.size <= GCM_IV_LENGTH) return@runCatching null
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(GCM_TAG_BITS, raw, 0, GCM_IV_LENGTH))
      String(cipher.doFinal(raw, GCM_IV_LENGTH, raw.size - GCM_IV_LENGTH), Charsets.UTF_8)
    }.getOrNull()
  }

  /** 已封存值的标记头喵，用来区分明文和密文喵 */
  const val SEALED_PREFIX = "enc:"

  fun encode(plain: String): String {
    if (plain.isEmpty()) return ""
    val sealed = seal(plain)
    return if (sealed != null) SEALED_PREFIX + sealed else plain
  }

  fun decode(stored: String): String {
    if (stored.isEmpty()) return ""
    if (!stored.startsWith(SEALED_PREFIX)) return stored
    return open(stored.removePrefix(SEALED_PREFIX)) ?: ""
  }
}
