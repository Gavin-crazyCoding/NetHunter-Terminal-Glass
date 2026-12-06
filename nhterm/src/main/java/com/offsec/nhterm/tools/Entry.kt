package com.offsec.nhterm.tools

/**
 * chroot 里的一个文件/目录条目喵。
 *
 * 独立成文件是刻意的：之前它定义在 ChrootFs.kt 尾部，
 * 与对象内的同名引用互相干扰，编译期报 Unresolved reference 喵。
 */
data class Entry(
  val name: String,
  val path: String,
  val isDir: Boolean,
  val isLink: Boolean,
  val size: Long,
  val perms: String,
)
