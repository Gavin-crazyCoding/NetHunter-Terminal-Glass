package com.offsec.nhterm.ssh

import com.offsec.nhterm.tools.NhScripts
import java.io.File

/**
 * SSH 私钥路径解析喵。
 *
 * 用户可以直接填 Kali chroot 里的私钥路径，比如：
 *   /root/.ssh/id_ed25519
 *   ~/.ssh/id_rsa
 * 这些路径 App 自己读不了（root 权限 600），所以用 su 读出来，
 * 落到 App 自己的临时文件，再交给 JSch 的 addIdentity 喵。
 */
object SshKeyResolver {

  private const val CHROOT = "/data/local/nhsystem/kali-arm64"

  /**
   * 把用户填的私钥路径解析成「App 可读的本地文件路径」喵。
   *
   * 返回 null 表示解析失败（路径不存在 / 读不出来）喵。
   *
   * @param keyPath 用户填的路径，可能是：
   *                - chroot 绝对路径 /root/.ssh/id_ed25519
   *                - ~ 开头的 ~/.ssh/id_ed25519
   *                - 普通 /sdcard/xxx
   *                - App 内部路径
   */
  fun resolve(context: android.content.Context, keyPath: String): String? {
        if (keyPath.isBlank()) return null

    // 展开 ~ 喵
    var path = keyPath.trim()
    if (path.startsWith("~")) {
      path = "/root" + path.removePrefix("~")
    }

    val chrootPath: String
    val isChroot: Boolean

    if (path.startsWith(CHROOT)) {
      // 已经是完整 chroot 路径喵
      chrootPath = path
      isChroot = true
    } else if (path.startsWith("/root/") || path.startsWith("/home/") || path.startsWith("/etc/ssh/")) {
      // Kali 里的绝对路径 —— 前面拼 chroot 喵
      chrootPath = CHROOT + path
      isChroot = true
    } else if (path.startsWith("/sdcard") || path.startsWith("/storage/") ||
      path.startsWith(context.filesDir.absolutePath)
    ) {
      // App 能直接读的普通路径喵
      return if (File(path).exists()) path else null
    } else {
      // 其它绝对路径：先试 chroot，再试直接读喵
      chrootPath = CHROOT + path
      isChroot = true
    }

    if (!isChroot) return null

    // 用 su 检查存在并把内容读出来喵
    val normalized = chrootPath.replace("//", "/")
    val check = NhScripts.suRaw("[ -f '$normalized' ] && echo ok || echo no").second.trim()
    if (check != "ok") return null

    // 读内容喵（用 base64 避免换行/特殊字符丢失）
    val b64 = NhScripts.suRaw("base64 -w0 '$normalized' 2>/dev/null").second.trim()
    if (b64.isBlank()) return null

    val bytes = runCatching {
      android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
    }.getOrNull() ?: return null

    // 落到 App 私有临时文件，权限设为只有自己能读喵
    val name = "ssh_key_" + normalized.substringAfterLast('/') + "_" + System.currentTimeMillis()
    val out = File(context.cacheDir, name)
    out.writeBytes(bytes)
    out.setReadable(true, true)
    out.setWritable(true, true)
    runCatching { out.deleteOnExit() }
    return out.absolutePath
  }
}
