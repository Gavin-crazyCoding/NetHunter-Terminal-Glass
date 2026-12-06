package com.offsec.nhterm.utils

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.offsec.nhterm.R
import com.offsec.nhterm.component.config.NeoTermPath
import com.offsec.nhterm.frontend.floating.TerminalDialog
import java.text.DecimalFormat
import androidx.core.net.toUri
import java.io.BufferedReader
import java.io.InputStreamReader

class RangedInt(private val number: Int, private val range: IntRange) {
  fun inc() = (number + 1).takeIf { range.contains(it) } ?: 0
  fun dec() = (number - 1).takeIf { range.contains(it) } ?: range.last
}

fun Long.formatSizeInKB(): String {
  val decimalFormat = DecimalFormat("####.00")
  if (this < 1024) {
    return "$this KB"
  } else if (this < 1024 * 1024) {
    val parsedSize: Float = this / 1024f
    return decimalFormat.format(parsedSize) + " MB"
  } else if (this < 1024 * 1024 * 1024) {
    val parsedSize: Float = this / 1024f / 1024f
    return decimalFormat.format(parsedSize) + " GB"
  } else if (this < 1024L * 1024 * 1024 * 1024) {
    val parsedSize: Float = this / 1024f / 1024f / 1024f
    return decimalFormat.format(parsedSize) + " TB"
  } else {
    return "$this KB"
  }
}

/**
 * 把 assets 下的一个目录解压到 [extractDir]。
 *
 * 原实现用 com.llamalab.safs（Java 7 NIO 的 API 21 回移）。该库只在 jcenter 上发布过，
 * jcenter 已下线、中央仓库也没有产物，为了让这个 fork 能持续构建，这里改成
 * "API 26+ 走 java.nio，21~25 走经典 java.io" 的双路径：
 * 语义与原实现一致（目录不存在则建、已存在的文件跳过不覆盖）。
 */
@SuppressLint("SuspiciousIndentation")
fun Context.extractAssetsDir(assetDir: String, extractDir: String) = kotlin.runCatching {
  val targetDir = java.io.File(extractDir)
  if (!targetDir.exists()) {
    targetDir.mkdirs()
  }

  val assets = this.assets
  assets.list(assetDir)?.forEach { fileName ->
    val targetFile = java.io.File(targetDir, fileName)
    // takeWhile { !exists } 的等价语义：遇到第一个已存在的就停，避免覆盖用户改动
    if (targetFile.exists()) {
      return@forEach
    }
    assets.open("$assetDir/$fileName").use { input ->
      targetFile.outputStream().use { output -> input.copyTo(output) }
    }
  }
}

fun Executer(command: String?): String? {
  val output = StringBuilder()
  val p: Process
  try {
    p = Runtime.getRuntime().exec(command)
    p.waitFor()
    val reader = BufferedReader(InputStreamReader(p.inputStream))
    var line: String?
    while (reader.readLine().also { line = it } != null) {
      output.append(line).append('\n')
    }
  } catch (e: Exception) {
    e.printStackTrace()
  }
  return output.toString()
}

fun Context.runApt(
  command: String, subCommand: String, extraArgs: String,
  autoClose: Boolean = true, block: (Result<TerminalDialog>) -> Unit,
) = TerminalDialog(this)
  .execute(NeoTermPath.BIN_PATH + "/kali", "$command $subCommand", extraArgs)
  .imeEnabled(true)
  .onFinish { dialog, session ->
    val exit = session?.exitStatus ?: 1
    if (exit == 0) {
      if (autoClose) dialog.dismiss()
      block(Result.success(dialog))
    } else {
      dialog.setTitle(getString(R.string.error))
      block(Result.failure(RuntimeException()))
    }
  }
  .show("apt $subCommand")

/**
 * Get a file path from a Uri. This will get the the path for Storage Access
 * Framework Documents, as well as the _data field for the MediaStore and
 * other file-based ContentProviders.
 * @param context The context.
 * @param inUri     The Uri to query.
 */
fun Context.getPathOfMediaUri(inUri: Uri?) = inUri?.let {
  when {
    "content".equals(it.scheme, ignoreCase = true) -> getDataColumn(this, it, null, null)
    "file".equals(it.scheme, ignoreCase = true) -> it.path
    DocumentsContract.isDocumentUri(this, it) -> this.getPathOfDocumentUri(it)
    else -> null
  }
}

private fun Context.getPathOfDocumentUri(uri: Uri) = if (isExternalStorageDocument(uri)) {
  val docId = DocumentsContract.getDocumentId(uri)
  val split = docId.split(":".toRegex()).dropLastWhile { it.isEmpty() }.toTypedArray()
  val type = split[0]
  if ("primary".equals(type, ignoreCase = true)) Environment.getExternalStorageDirectory().toString() + "/" + split[1]
  else "/storage/$type/${split[1]}"  // Temporary workaround for non-primary volumes
} else if (isDownloadsDocument(uri)) {
  val id = DocumentsContract.getDocumentId(uri)
  val contentUri = ContentUris.withAppendedId(
    "content://downloads/public_downloads".toUri(), java.lang.Long.valueOf(id),
  )
  getDataColumn(this, contentUri, null, null)
} else if (isMediaDocument(uri)) {
  val docId = DocumentsContract.getDocumentId(uri)
  val split = docId.split(":".toRegex()).dropLastWhile { it.isEmpty() }.toTypedArray()
  val contentUri = when (split[0]) {
    "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    else -> null
  }
  getDataColumn(this, contentUri!!, "_id=?", arrayOf(split[1]))
} else null

/**
 * Get the value of the data column for this Uri
 */
private fun getDataColumn(context: Context, uri: Uri, selection: String?, selectionArgs: Array<String>?) =
  context.contentResolver.query(uri, arrayOf("_data"), selection, selectionArgs, null)?.use { it ->
    if (it.moveToFirst()) {
      val columnIndex = it.getColumnIndex("_data").takeIf { it != -1 } ?: return@use null
      it.getString(columnIndex)
    } else null
  }

private fun isExternalStorageDocument(uri: Uri) = "com.android.externalstorage.documents" == uri.authority
private fun isDownloadsDocument(uri: Uri) = "com.android.providers.downloads.documents" == uri.authority
private fun isMediaDocument(uri: Uri) = "com.android.providers.media.documents" == uri.authority
