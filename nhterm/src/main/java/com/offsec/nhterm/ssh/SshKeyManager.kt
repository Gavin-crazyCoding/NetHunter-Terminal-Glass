package com.offsec.nhterm.ssh

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import android.util.Base64

/**
 * SSH 密钥统一管理喵。
 *
 * 对齐 ZeroTermux-Next 的密钥管理逻辑喵：
 *   - 生成新密钥（Ed25519 / ECDSA P-384 / RSA 4096，口令可选）
 *   - 从文件导入（PEM / OpenSSH 私钥）
 *   - 显示公钥（可复制/分享）、指纹、用于几台主机
 *   - 重命名、删除
 *
 * 私钥内容存在 App 私有目录，不放进 SharedPreferences 明文喵。
 */
object SshKeyManager {
  private const val PREF = "nhterm_ssh_keys"
  private const val KEY_DIR = "ssh_keys"

  data class SshKeyInfo(
    val id: String,
    val name: String,
    val type: String,       // ed25519 / ecdsa / rsa
    val bits: Int,
    val fingerprint: String, // SHA256:xxxx
    val publicKey: String,   // authorized_keys 格式
    val hasPassphrase: Boolean,
  )

  private fun prefs(c: Context): SharedPreferences =
    c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

  private fun dir(c: Context): File = File(c.filesDir, KEY_DIR).apply { mkdirs() }

  private fun privateFile(c: Context, id: String): File = File(dir(c), "$id.key")

  private fun readList(c: Context): JSONArray =
    runCatching { JSONArray(prefs(c).getString("keys", "[]") ?: "[]") }.getOrDefault(JSONArray())

  private fun writeList(c: Context, arr: JSONArray) {
    prefs(c).edit { putString("keys", arr.toString()) }
  }

  fun list(c: Context): List<SshKeyInfo> {
    val arr = readList(c)
    val out = ArrayList<SshKeyInfo>()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      out.add(
        SshKeyInfo(
          id = o.optString("id"),
          name = o.optString("name"),
          type = o.optString("type"),
          bits = o.optInt("bits"),
          fingerprint = o.optString("fingerprint"),
          publicKey = o.optString("pub"),
          hasPassphrase = o.optBoolean("pass"),
        )
      )
    }
    return out
  }

  fun find(c: Context, id: String): SshKeyInfo? = list(c).firstOrNull { it.id == id }

  /** 私钥文件路径（给 JSch addIdentity 用）喵 */
  fun privateKeyPath(c: Context, id: String): String? =
    privateFile(c, id).takeIf { it.exists() }?.absolutePath

  /**
   * 生成一把新密钥喵。
   *
   * @param type "ed25519" / "ecdsa" / "rsa"
   * @param passphrase 可选口令喵
   */
  /** 最近一次失败原因（给 UI 提示用）喵 */
  @Volatile var lastError: String = ""

  fun generate(c: Context, name: String, type: String, passphrase: String = ""): SshKeyInfo? =
    runCatching {
      android.util.Log.d("SshKeyManager", "generate start type=$type name=$name")
      val jch = JSch()
      val keyType = when (type) {
        "ed25519" -> KeyPair.ED25519
        "ecdsa" -> KeyPair.ECDSA
        "rsa" -> KeyPair.RSA
        else -> KeyPair.ED25519
      }
      val kp = if (type == "ecdsa") KeyPair.genKeyPair(jch, keyType, 384)
      else if (type == "rsa") KeyPair.genKeyPair(jch, keyType, 4096)
      else KeyPair.genKeyPair(jch, keyType)
      kp.publicKeyComment = "nhterm-$name"

      // 私钥写进私有文件（PEM）喵
      val id = java.util.UUID.randomUUID().toString()
      val privFile = privateFile(c, id)
      privFile.outputStream().use { out ->
        if (passphrase.isNotBlank()) {
          kp.writePrivateKey(out, passphrase.toByteArray())
        } else {
          kp.writePrivateKey(out)
        }
      }
      privFile.setReadable(true, true); privFile.setWritable(true, true)

      // 公钥（authorized_keys 格式）喵：直接用 publicKeyBlob 拼，
      // 避免 writePublicKey 在某些 JSch 版本上抛异常导致元数据没保存喵
      val typeName = when (type) {
        "ed25519" -> "ssh-ed25519"
        "ecdsa" -> "ecdsa-sha2-nistp384"
        "rsa" -> "ssh-rsa"
        else -> "ssh-ed25519"
      }
      val blobBytes = kp.publicKeyBlob ?: ByteArray(0)
      val blob = Base64.encodeToString(blobBytes, Base64.NO_WRAP)
      val pubLine = "$typeName $blob nhterm-$name"
      val fp = sha256Fingerprint(blob)

      val info = SshKeyInfo(
        id = id, name = name, type = type,
        bits = if (type == "ecdsa") 384 else if (type == "rsa") 4096 else 256,
        fingerprint = fp, publicKey = pubLine,
        hasPassphrase = passphrase.isNotBlank(),
      )
      save(c, info)
      kp.dispose()
      android.util.Log.d("SshKeyManager", "generate ok fp=$fp")
      runCatching {
        java.io.File(c.filesDir, "sshkey_debug.log")
          .appendText("${System.currentTimeMillis()} generate ok id=$id fp=$fp\n")
      }
      info
    }.onFailure {
      lastError = when {
        it.message?.contains("Ed25519", true) == true ||
          it.message?.contains("bouncycastle", true) == true ->
          "这版不支持 Ed25519 密钥（缺 BouncyCastle），请改用 ecdsa 或 rsa"
        it.message?.contains("RSA", true) == true -> "RSA 密钥生成失败"
        else -> it.message ?: it.javaClass.simpleName
      }
      android.util.Log.e("SshKeyManager", "generate failed", it)
      runCatching {
        java.io.File(c.filesDir, "sshkey_debug.log")
          .appendText("${System.currentTimeMillis()} generate failed: ${it.javaClass.simpleName}: ${it.message}\n" +
            it.stackTrace.take(6).joinToString("\n") { "  at $it" } + "\n")
      }
    }.getOrNull()

  /** 从内容导入私钥喵（PEM 文本） */
  fun importPem(c: Context, name: String, pem: String, passphrase: String = ""): SshKeyInfo? =
    runCatching {
      val id = java.util.UUID.randomUUID().toString()
      val f = privateFile(c, id)
      f.writeText(pem)
      f.setReadable(true, true); f.setWritable(true, true)

      // 用 JSch 读私钥得到公钥与类型喵
      val jch = JSch()
      if (passphrase.isNotBlank()) {
        jch.addIdentity(id, f.absolutePath, passphrase.toByteArray())
      } else {
        jch.addIdentity(id, f.absolutePath)
      }
      val ident = jch.getIdentityRepository().getIdentities().firstOrNull { it.name == id }
      val blob = ident?.publicKeyBlob
      val pubLine = if (blob != null) {
        val enc = Base64.encodeToString(blob, Base64.NO_WRAP)
        val typeName = when {
          pubLineStartsWith(blob, "ssh-ed25519") -> "ssh-ed25519"
          pubLineStartsWith(blob, "ecdsa-sha2-nistp384") -> "ecdsa-sha2-nistp384"
          pubLineStartsWith(blob, "ssh-rsa") -> "ssh-rsa"
          else -> "ssh-ed25519"
        }
        "$typeName $enc nhterm-$name"
      } else ""
      val fp = sha256Fingerprint(pubLine.split(" ").getOrNull(1) ?: "")
      val type = when {
        pubLine.startsWith("ssh-ed25519") -> "ed25519"
        pubLine.startsWith("ecdsa") -> "ecdsa"
        pubLine.startsWith("ssh-rsa") -> "rsa"
        else -> "ed25519"
      }
      val info = SshKeyInfo(
        id = id, name = name, type = type,
        bits = if (type == "rsa") 4096 else if (type == "ecdsa") 384 else 256,
        fingerprint = fp, publicKey = pubLine,
        hasPassphrase = passphrase.isNotBlank(),
      )
      save(c, info)
      info
    }.getOrNull()

  private fun pubLineStartsWith(blob: ByteArray, prefix: String): Boolean {
    // blob 是 SSH 公钥的二进制 wire 格式：uint32 长度 + 算法名，喵
    return blob.size > 4 && blob.size >= prefix.length + 4 &&
      String(blob, 4, prefix.length) == prefix
  }

  private fun sha256Fingerprint(blobBase64: String): String {
    if (blobBase64.isBlank()) return ""
    val blob = runCatching { Base64.decode(blobBase64, Base64.DEFAULT) }.getOrNull() ?: return ""
    val md = MessageDigest.getInstance("SHA-256").digest(blob)
    return "SHA256:" + Base64.encodeToString(md, Base64.NO_WRAP or Base64.NO_PADDING)
  }

  private fun save(c: Context, info: SshKeyInfo) {
    val arr = readList(c)
    // 更新已有的同 id 项喵
    var found = false
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") == info.id) { found = true; break }
    }
    if (!found) {
      val o = JSONObject()
        .put("id", info.id).put("name", info.name).put("type", info.type)
        .put("bits", info.bits).put("fingerprint", info.fingerprint)
        .put("pub", info.publicKey).put("pass", info.hasPassphrase)
      arr.put(o)
      writeList(c, arr)
    }
  }

  fun rename(c: Context, id: String, newName: String) {
    val arr = readList(c)
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") == id) { o.put("name", newName); break }
    }
    writeList(c, arr)
  }

  fun delete(c: Context, id: String) {
    val arr = readList(c)
    val next = JSONArray()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (o.optString("id") != id) next.put(o)
    }
    writeList(c, next)
    runCatching { privateFile(c, id).delete() }
  }
}
