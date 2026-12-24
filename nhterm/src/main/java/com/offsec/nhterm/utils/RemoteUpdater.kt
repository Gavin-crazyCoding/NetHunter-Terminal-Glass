package com.offsec.nhterm.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * 远程 Release 检查与自动更新喵。
 *
 * 两套机制并存喵：
 *   1. **官网 JSON** —— 原有的 `xheishou.com/update/latest_version_nhterm.json`，
 *      由 [AppUpdateChecker] 负责，保持不变喵。
 *   2. **GitHub Release** —— 本模块，直接读仓库的 releases API，
 *      能拿到版本号、说明、APK 直链，支持**自动下载并拉起安装器**喵。
 *
 * 为什么要两套喵：
 *   官网 JSON 是手动维护的、可控；
 *   GitHub Release 是自动发布流程产出的、永远是最新的喵。
 *   两个都查，哪个版本新用哪个喵。
 */
object RemoteUpdater {

  /** 仓库坐标喵 */
  private const val OWNER = "Gavin-crazyCoding"
  private const val REPO = "NetHunter-Terminal-Glass"

  /** 查最新 release 的接口喵 */
  private const val API = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"

  /** 备用：走官网镜像（防 API 限频）喵 */
  private const val MIRROR = "https://xheishou.com/update/xheishou-download/update/latest_version_nhterm.json"

  private val executor = Executors.newSingleThreadExecutor()
  private val main = Handler(Looper.getMainLooper())

  /** 一条 release 信息喵 */
  data class ReleaseInfo(
    val version: String,
    val tagName: String,
    /** APK 直链（优先 release 版）喵 */
    val apkUrl: String?,
    val apkName: String?,
    val apkSize: Long,
    val notes: String,
    val pageUrl: String,
  )

  /** 回调喵 */
  interface Listener {
    /** 检查开始喵 */
    fun onChecking() {}
    /**
     * 发现新版本喵。
     *
     * @param fromGithub true = 来自 GitHub（可能要走加速器）喵
     */
    fun onFound(info: ReleaseInfo, fromGithub: Boolean)
    /** 已是最新喵 */
    fun onUpToDate(current: String) {}
    /** 出错喵 */
    fun onError(message: String) {}
  }

  /** 下载进度回调喵 */
  interface DownloadListener {
    fun onProgress(bytes: Long, total: Long)
    fun onDone(file: File)
    fun onError(message: String)
  }

  /**
   * 检查 GitHub 上有没有比当前更新的 release 喵。
   */
  fun check(context: Context, listener: Listener) {
    listener.onChecking()
    executor.execute {
      val current = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
      }.getOrDefault("0").removePrefix("v")
      android.util.Log.i("RemoteUpdater", "check started, current=$current")
      fileLog(context, "check started, current=$current")

      // **两个源并行查**喵（主人的要求）：
      //   官网快、稳；GitHub 全、新。串行查要等两轮网络，
      //   并行查总耗时只等于慢的那个，切换页面时不会觉得卡喵。
      var official: ReleaseInfo? = null
      var github: ReleaseInfo? = null
      val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
      try {
        val fOfficial = pool.submit(java.util.concurrent.Callable { tryMirror() })
        val fGithub = pool.submit(java.util.concurrent.Callable {
          tryGithub() ?: tryLatestRedirect()
        })
        // 等两个都回来；get 带超时兜底，避免某一路挂死拖住整体喵
        official = runCatching {
          fOfficial.get(25, java.util.concurrent.TimeUnit.SECONDS)
        }.getOrNull()
        github = runCatching {
          fGithub.get(25, java.util.concurrent.TimeUnit.SECONDS)
        }.getOrNull()
      } finally {
        pool.shutdownNow()
      }

      if (official == null && github == null) {
        android.util.Log.w("RemoteUpdater", "both sources failed")
        fileLog(context, "both sources failed")
        post { listener.onError("无法连接更新服务器") }
        return@execute
      }

      // 决策规则喵：
      //   1. 只有官网 → 用官网
      //   2. 只有 GitHub → 用 GitHub
      //   3. 两个都有 → **版本号大的优先**；
      //      版本相同时**官网优先**（更快、不用加速器）喵
      val picked: ReleaseInfo
      val fromGithub: Boolean
      when {
        official != null && github != null -> {
          // 注意参数语义喵：isNewer(a, b) 问的是「b 是否比 a 新」喵。
          // 之前这里写反了 —— 官网 2026.6.2、GitHub 2026.6.3.4 时
          // 会误判成「官网更新」，于是永远提示已是最新喵。
          val githubIsNewer = isNewer(official.version, github.version)
          val officialIsNewer = isNewer(github.version, official.version)
          when {
            githubIsNewer -> { picked = github; fromGithub = true }
            officialIsNewer -> { picked = official; fromGithub = false }
            else -> {
              // 版本相同 —— 官网优先喵（更快、不用加速器）
              picked = official; fromGithub = false
            }
          }
        }
        official != null -> {
          // 官网有版本但 GitHub 里更新，那就还是用 GitHub 喵
          picked = official; fromGithub = false
        }
        else -> {
          picked = github!!; fromGithub = true
        }
      }

      // 官网只报了版本号、没给 APK 直链时，用 GitHub 的约定路径兜底喵
      var finalInfo = picked
      if (finalInfo.apkUrl.isNullOrBlank()) {
        val v = finalInfo.version
        val tag = finalInfo.tagName.ifBlank { "v$v" }
        val names = listOf(
          "nhterm-glass-$v-release.apk",
          "nhterm-glass-$tag-release.apk",
          "nhterm-release.apk",
        )
        var url: String? = null
        var nm: String? = null
        for (n in names) {
          val probe = "https://github.com/$OWNER/$REPO/releases/download/$tag/$n"
          if (headOk(probe)) { url = probe; nm = n; break }
        }
        finalInfo = finalInfo.copy(
          apkUrl = url,
          apkName = nm ?: finalInfo.apkName,
          pageUrl = finalInfo.pageUrl.ifBlank {
            "https://github.com/$OWNER/$REPO/releases/tag/$tag"
          },
        )
      }

      val detail = "done: current=$current official=${official?.version} " +
        "github=${github?.version} picked=${finalInfo.version} fromGithub=$fromGithub"
      android.util.Log.i("RemoteUpdater", detail)
      fileLog(context, detail)
      if (isNewer(current, finalInfo.version)) {
        post { listener.onFound(finalInfo, fromGithub) }
      } else {
        post { listener.onUpToDate(current) }
      }
    }
  }

  /**
   * 下载 APK 并拉起系统安装器喵。
   *
   * 为什么要这样喵：
   *   Android 7+ 不能直接 `startActivity(ACTION_VIEW file://...)`，
   *   必须用 FileProvider 给出 content:// URI 喵。
   *   Android 8+ 还要求用户先授予「安装未知应用」权限喵。
   */
  fun downloadAndInstall(
    activity: Activity,
    info: ReleaseInfo,
    listener: DownloadListener,
  ) {
    val url = info.apkUrl ?: run {
      listener.onError("这个 release 没有 APK 附件")
      return
    }

    // 「安装未知应用」权限**只在没有 root 时才需要**喵 ——
    // 有 root 的话走 pm install，完全绕开这个限制喵。
    val hasRoot = runCatching {
      val (c, o) = com.offsec.nhterm.tools.NhScripts.suRaw("id -u")
      c == 0 && o.contains("0")
    }.getOrDefault(false)

    if (!hasRoot && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      if (!activity.packageManager.canRequestPackageInstalls()) {
        runCatching {
          activity.startActivity(
            Intent(
              Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
              Uri.parse("package:${activity.packageName}"),
            )
          )
        }
        listener.onError("请先允许「安装未知应用」，再点一次更新")
        return
      }
    }

    executor.execute {
      try {
        val dir = File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: activity.cacheDir, "updates")
        dir.mkdirs()
        val target = File(dir, info.apkName ?: "nhterm-${info.version}.apk")
        // 已有完整文件就复用喵
        if (target.exists() && info.apkSize > 0 && target.length() == info.apkSize) {
          post { listener.onDone(target) }
          install(activity, target)
          return@execute
        }

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
          connectTimeout = 20000
          readTimeout = 60000
          instanceFollowRedirects = true
          setRequestProperty("Accept", "application/octet-stream")
        }
        conn.connect()
        if (conn.responseCode !in 200..299) {
          post { listener.onError("下载失败：HTTP ${conn.responseCode}") }
          return@execute
        }

        // 总长优先用响应头的，其次用 API 给的，都可能为 0（未知）喵
        val total = conn.contentLengthLong.takeIf { it > 0 }
          ?: info.apkSize.takeIf { it > 0 } ?: 0L
        var done = 0L
        var lastReport = 0L

        conn.inputStream.use { input ->
          FileOutputStream(target).use { output ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              val n = input.read(buf)
              if (n <= 0) break
              output.write(buf, 0, n)
              done += n
              val now = System.currentTimeMillis()
              if (now - lastReport > 300) {
                lastReport = now
                val d = done
                post { listener.onProgress(d, total) }
              }
            }
          }
        }
        conn.disconnect()

        post {
          listener.onProgress(done, done)
          listener.onDone(target)
        }
        install(activity, target)
      } catch (t: Throwable) {
        post { listener.onError(t.message ?: t.toString()) }
      }
    }
  }

  /**
   * 安装 APK 喵。
   *
   * 顺序喵：
   *   1. **root 兜底** —— 这个 App 本来就要 root 才能跑 Kali，
   *      所以直接 `su -c pm install -r` 最省事：不用「未知应用」权限、
   *      不用点安装器、不会因为厂商 ROM 的安装拦截失败喵。
   *   2. root 不可用时才走 FileProvider + 系统安装器喵。
   *
   * 注意喵：`pm install -r` 是**覆盖安装**，不会丢数据，
   * 也不会触发卸载重装（那样会丢失 root 授权）喵。
   */
  private fun install(activity: Activity, apk: File) {
    // ---- 路径 1：root 静默安装喵 ----
    if (installViaRoot(apk)) {
      runCatching {
        android.widget.Toast.makeText(
          activity,
          activity.getString(com.offsec.nhterm.R.string.ai_settings_install_root_done),
          android.widget.Toast.LENGTH_LONG,
        ).show()
      }
      return
    }

    // ---- 路径 2：系统安装器喵 ----
    runCatching {
      val uri = FileProvider.getUriForFile(
        activity, "${activity.packageName}.fileprovider", apk,
      )
      val i = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      activity.startActivity(i)
    }.onFailure {
      runCatching {
        android.widget.Toast.makeText(
          activity,
          activity.getString(
            com.offsec.nhterm.R.string.ai_settings_install_failed,
            it.message ?: "",
          ),
          android.widget.Toast.LENGTH_LONG,
        ).show()
      }
    }
  }

  /**
   * 用 root 跑 `pm install -r` 喵。
   *
   * @return true = 系统返回 Success 喵
   */
  private fun installViaRoot(apk: File): Boolean {
    // 先看有没有 root 喵
    val (probeCode, probeOut) = com.offsec.nhterm.tools.NhScripts.suRaw("id -u")
    if (probeCode != 0 || !probeOut.contains("0")) return false

    // pm install 必须能读到文件 —— 挪到 /data/local/tmp 再装喵
    val staged = "/data/local/tmp/" + apk.name
    val (cpCode, _) = com.offsec.nhterm.tools.NhScripts.suRaw(
      "cp -f '${apk.absolutePath}' '$staged' && chmod 644 '$staged'"
    )
    if (cpCode != 0) return false

    val (code, out) = com.offsec.nhterm.tools.NhScripts.suRaw(
      "pm install -r -d '$staged'"
    )
    runCatching { com.offsec.nhterm.tools.NhScripts.suRaw("rm -f '$staged'") }

    // pm 成功时输出里带 Success 喵
    return code == 0 && out.contains("Success", ignoreCase = true)
  }

  // ==================== 内部喵 ====================

  /** GitHub API 取最新 release 喵 */
  private fun tryGithub(): ReleaseInfo? = runCatching {
    val conn = (URL(API).openConnection() as HttpURLConnection).apply {
      connectTimeout = 12000
      readTimeout = 12000
      setRequestProperty("Accept", "application/vnd.github+json")
      setRequestProperty("User-Agent", "nhterm-glass")
    }
    if (conn.responseCode != 200) return null
    val body = conn.inputStream.bufferedReader().use { it.readText() }
    conn.disconnect()

    val o = JSONObject(body)
    val tag = o.optString("tag_name", "")
    // 版本号可能是 v2026.6.2 / 2026.6.2 / v2.1.0-glass 喵
    val version = normalizeVersion(tag)
    val notes = o.optString("body", "")
    val page = o.optString("html_url", "")

    // 从 assets 里挑 APK：优先 release，其次任意喵
    var apkUrl: String? = null
    var apkName: String? = null
    var apkSize = 0L
    val assets = o.optJSONArray("assets")
    if (assets != null) {
      val candidates = ArrayList<JSONObject>()
      for (i in 0 until assets.length()) {
        val a = assets.optJSONObject(i) ?: continue
        val name = a.optString("name", "")
        if (name.endsWith(".apk", ignoreCase = true)) candidates.add(a)
      }
      // 优先文件名含 release 的喵
      val picked = candidates.firstOrNull { it.optString("name").contains("release", true) }
        ?: candidates.firstOrNull()
      if (picked != null) {
        apkUrl = picked.optString("browser_download_url", null)
        apkName = picked.optString("name", null)
        apkSize = picked.optLong("size", 0L)
      }
    }

    ReleaseInfo(version, tag, apkUrl, apkName, apkSize, notes, page)
  }.getOrNull()

  /**
   * 走 `/releases/latest` 的重定向来拿 tag 喵。
   *
   * 为什么需要喵：
   *   GitHub API 未认证时限频很狠（60 次/小时，共用出口 IP 很容易打满），
   *   但 `releases/latest` 这个**网页**重定向不限频喵。
   *   它会 302 到 `/releases/tag/<tag>`，从 Location 头就能读出版本号喵。
   *   拿不到 assets 明细时，下载走约定路径 `<tag>/nhterm-glass-<ver>-release.apk`喵。
   */
  private fun tryLatestRedirect(): ReleaseInfo? = runCatching {
    val pageUrl = "https://github.com/$OWNER/$REPO/releases/latest"
    val conn = (URL(pageUrl).openConnection() as HttpURLConnection).apply {
      connectTimeout = 12000
      readTimeout = 12000
      instanceFollowRedirects = false      // 关键：不要跟随，直接读 Location 喵
      setRequestProperty("User-Agent", "Mozilla/5.0 nhterm-glass")
    }
    val code = conn.responseCode
    val location = conn.getHeaderField("Location")
    conn.disconnect()

    if (code !in 300..399 || location.isNullOrBlank()) return null
    // Location 形如 .../releases/tag/v2026.6.2 喵
    val tag = location.substringAfterLast("/tag/", "").ifBlank { return null }
    val version = normalizeVersion(tag)
    if (version.isBlank()) return null

    // 探测几种常见的资产命名（我们上传时用过的格式都列上）喵
    val candidates = listOf(
      "nhterm-glass-$version-release.apk",
      "nhterm-glass-v$version-release.apk",
      "nhterm-glass-$tag-release.apk",
      "nhterm-release.apk",
    )
    var pickedUrl: String? = null
    var pickedName: String? = null
    for (name in candidates.distinct()) {
      val probe = "https://github.com/$OWNER/$REPO/releases/download/$tag/$name"
      if (headOk(probe)) {
        pickedUrl = probe
        pickedName = name
        break
      }
    }

    // 一个都没探到也别放弃 —— 用最可能的那个，下载时再兜底喵
    // API 被限频时也要把 release 说明拉下来喵 ——
    // 走公开的 release 页面 HTML，把 markdown 正文抠出来喵。
    val notes = tryFetchReleaseNotes(tag).ifBlank { "版本 $version" }

    ReleaseInfo(
      version = version,
      tagName = tag,
      apkUrl = pickedUrl ?: "https://github.com/$OWNER/$REPO/releases/download/$tag/nhterm-glass-$version-release.apk",
      apkName = pickedName ?: "nhterm-glass-$version-release.apk",
      apkSize = 0L,
      notes = notes,
      pageUrl = "https://github.com/$OWNER/$REPO/releases/tag/$tag",
    )
  }.getOrNull()

  /**
   * 从 release 页面 HTML 里抠出说明正文喵。
   *
   * 为什么不用 API 喵：API 未认证只有 60 次/小时，
   * 这条路径本来就是「API 挂了才走」的兜底，所以用网页喵。
   * GitHub 把 release 正文放在 `<div class="markdown-body ...">` 里喵。
   */
  private fun tryFetchReleaseNotes(tag: String): String = runCatching {
    val url = "https://github.com/$OWNER/$REPO/releases/tag/$tag"
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
      connectTimeout = 12000
      readTimeout = 12000
      instanceFollowRedirects = true
      setRequestProperty("User-Agent", "Mozilla/5.0 nhterm-glass")
      setRequestProperty("Accept", "text/html")
    }
    if (conn.responseCode !in 200..299) {
      conn.disconnect()
      return ""
    }
    val html = conn.inputStream.bufferedReader().use { it.readText() }
    conn.disconnect()

    // 取第一个 markdown-body 区块喵
    val startMark = "markdown-body"
    val i = html.indexOf(startMark)
    if (i < 0) return ""
    val open = html.indexOf('>', i)
    if (open < 0) return ""
    // 从 open 之后按 div 层级配平找结束喵
    var depth = 1
    var j = open + 1
    var end = -1
    while (j < html.length) {
      val nextOpen = html.indexOf("<div", j)
      val nextClose = html.indexOf("</div", j)
      if (nextClose < 0) break
      if (nextOpen in 0 until nextClose) {
        depth++
        j = nextOpen + 4
      } else {
        depth--
        if (depth == 0) { end = nextClose; break }
        j = nextClose + 5
      }
    }
    if (end < 0) return ""
    stripHtml(html.substring(open + 1, end))
  }.getOrDefault("")

  /** 把 HTML 片段转成纯文本（保留换行和列表）喵 */
  private fun stripHtml(src: String): String {
    var t = src
    // 换行类标签先变行符喵
    t = t.replace(Regex("(?i)<br\\s*/?>"), "\n")
    t = t.replace(Regex("(?i)</(p|div|h[1-6]|li|tr)>"), "\n")
    t = t.replace(Regex("(?i)<li[^>]*>"), "- ")
    t = t.replace(Regex("(?i)<h[1-6][^>]*>"), "\n## ")
    // 去掉其余标签喵
    t = t.replace(Regex("<[^>]+>"), "")
    // HTML 实体喵
    t = t.replace("&nbsp;", " ")
      .replace("&amp;", "&")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
    // 压掉多余空行喵
    t = t.lines().map { it.trimEnd() }.joinToString("\n")
    t = t.replace(Regex("\n{3,}"), "\n\n")
    return t.trim().take(3000)
  }

  /** 快速 HEAD 探测资产是否存在喵 */
  private fun headOk(url: String): Boolean = runCatching {
    val c = (URL(url).openConnection() as HttpURLConnection).apply {
      requestMethod = "HEAD"
      connectTimeout = 6000
      readTimeout = 6000
      instanceFollowRedirects = true
      setRequestProperty("User-Agent", "Mozilla/5.0 nhterm-glass")
    }
    val code = c.responseCode
    c.disconnect()
    code in 200..299
  }.getOrDefault(false)

  /**
   * 官网服务器查询喵（**主路径**）喵。
   *
   * 为什么放第一喵：
   *   xheishou.com 是我们自己的服务器，响应快、无认证、无限频；
   *   GitHub 在国内慢，且未认证 API 只有 60 次/小时，经常被限喵。
   *
   * 字段做宽松兼容喵 —— 下面这些键名写法都认：
   *   版本：version / latestVersion / tag_name
   *   直链：apk_url / downloadUrl
   *   说明：notes / releaseNotes / changelog
   *   页面：page_url / detailsUrl
   */
  private fun tryMirror(): ReleaseInfo? {
    // 两个官网地址都试一下喵
    val urls = listOf(MIRROR)
    for (u in urls) {
      val info = runCatching {
        val conn = (URL(u).openConnection() as HttpURLConnection).apply {
          connectTimeout = 6000
          readTimeout = 6000
          setRequestProperty("User-Agent", "nhterm-glass")
        }
        if (conn.responseCode != 200) {
          conn.disconnect()
          return@runCatching null
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val o = JSONObject(body)

        val ver = normalizeVersion(
          o.optString("version").ifBlank { o.optString("latestVersion") }
            .ifBlank { o.optString("tag_name") }
        )
        if (ver.isBlank()) return@runCatching null

        val apk = o.optString("apk_url").ifBlank { o.optString("downloadUrl") }
        val notes = o.optString("notes").ifBlank { o.optString("releaseNotes") }
          .ifBlank { o.optString("changelog") }
        val page = o.optString("page_url").ifBlank { o.optString("detailsUrl") }

        ReleaseInfo(
          version = ver,
          tagName = o.optString("tag_name").ifBlank { "v$ver" },
          apkUrl = apk.ifBlank { null },
          apkName = o.optString("apk_name").ifBlank { "nhterm-glass-$ver-release.apk" },
          apkSize = o.optLong("apk_size", 0L),
          notes = notes,
          pageUrl = page.ifBlank { "https://xheishou.com" },
        )
      }.getOrNull()
      if (info != null) return info
    }
    return null
  }

  /**
   * 把 tag 洗成可比较的版本号喵。
   *
   * 例喵：
   *   `v2026.6.2`       -> `2026.6.2`
   *   `v2.1.0-glass`    -> `2.1.0`
   *   `2026121101`      -> `2026121101`
   */
  private fun normalizeVersion(raw: String): String {
    var v = raw.trim().removePrefix("v").removePrefix("V")
    // 去掉 -glass / -beta 这类后缀喵
    val dash = v.indexOf('-')
    if (dash > 0) v = v.substring(0, dash)
    return v
  }

  /** 比较版本喵：latest 比 current 新就返回 true 喵 */
  private fun isNewer(current: String, latest: String): Boolean {
    if (latest.isBlank()) return false
    val c = current.removePrefix("v").split('.')
    val l = latest.split('.')
    val n = maxOf(c.size, l.size)
    for (i in 0 until n) {
      val cv = c.getOrNull(i)?.toIntOrNull() ?: 0
      val lv = l.getOrNull(i)?.toIntOrNull() ?: 0
      if (lv > cv) return true
      if (lv < cv) return false
    }
    return false
  }

  /** 写文件日志（ROM 常限制 app 的 logcat 输出）喵 */
  private fun fileLog(context: Context, msg: String) {
    runCatching {
      java.io.File(context.filesDir, "remote_updater.log").appendText(
        "${System.currentTimeMillis()} $msg\n"
      )
    }
  }

  private fun post(block: () -> Unit) {
    main.post(block)
  }
}
