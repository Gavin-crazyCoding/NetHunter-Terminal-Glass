package com.offsec.nhterm.tools

import java.io.File

/**
 * 语法高亮语言识别喵。
 *
 * 按文件后缀判断语言；没有后缀按 Shell 脚本处理喵。
 * （二进制文件也在普通编辑器里当 Shell 显示——这是产品决定：
 *   二进制无法在文本编辑器里编辑，退化成 Shell 视图至少能看、能跑喵。）
 */
enum class CodeLanguage(
  val displayZh: String,
  val displayEn: String,
  val extensions: List<String>,
) {
  SHELL("Shell", "Shell", listOf("sh", "bash", "zsh", "fish", "ksh")),
  PYTHON("Python", "Python", listOf("py", "pyw", "pyi")),
  JAVASCRIPT("JavaScript", "JavaScript", listOf("js", "mjs", "cjs", "jsx")),
  TYPESCRIPT("TypeScript", "TypeScript", listOf("ts", "tsx")),
  KOTLIN("Kotlin", "Kotlin", listOf("kt", "kts")),
  JAVA("Java", "Java", listOf("java")),
  C("C", "C", listOf("c", "h")),
  CPP("C++", "C++", listOf("cpp", "cc", "cxx", "hpp", "hxx")),
  RUST("Rust", "Rust", listOf("rs")),
  GO("Go", "Go", listOf("go")),
  RUBY("Ruby", "Ruby", listOf("rb")),
  PHP("PHP", "PHP", listOf("php", "phtml")),
  LUA("Lua", "Lua", listOf("lua")),
  PERL("Perl", "Perl", listOf("pl", "pm")),
  SQL("SQL", "SQL", listOf("sql")),
  HTML("HTML", "HTML", listOf("html", "htm", "xhtml")),
  CSS("CSS", "CSS", listOf("css", "scss", "sass", "less")),
  XML("XML", "XML", listOf("xml", "svg", "plist", "manifest")),
  JSON("JSON", "JSON", listOf("json", "jsonc")),
  YAML("YAML", "YAML", listOf("yml", "yaml")),
  MARKDOWN("Markdown", "Markdown", listOf("md", "markdown")),
  DOCKERFILE("Dockerfile", "Dockerfile", listOf("dockerfile")),
  MAKEFILE("Makefile", "Makefile", listOf("mk", "make")),
  TEXT("纯文本", "Plain text", listOf("txt", "log", "conf", "ini", "cfg")),
  BINARY("二进制（按 Shell 显示）", "Binary (as Shell)", emptyList());

  fun label(english: Boolean) = if (english) displayEn else displayZh

  companion object {
    /** 按文件名/后缀判定语言喵 */
    fun fromFileName(name: String): CodeLanguage {
      val lower = name.lowercase()
      val dot = lower.lastIndexOf('.')
      if (dot < 0 || dot == lower.length - 1) {
        // 没有后缀：按 Shell 处理喵（主人明确要求）
        return SHELL
      }
      val ext = lower.substring(dot + 1)
      // 特殊文件名喵
      if (lower == "dockerfile" || lower.startsWith("dockerfile.")) return DOCKERFILE
      if (lower == "makefile" || lower.endsWith(".make")) return MAKEFILE
      entries.forEach { lang ->
        if (ext in lang.extensions) return lang
      }
      return SHELL
    }

    fun fromFile(file: File): CodeLanguage = fromFileName(file.name)
  }
}
