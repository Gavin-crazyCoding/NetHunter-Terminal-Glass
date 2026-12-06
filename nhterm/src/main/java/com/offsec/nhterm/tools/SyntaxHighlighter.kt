package com.offsec.nhterm.tools

import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.graphics.Typeface

/**
 * 轻量语法高亮引擎喵。
 *
 * 不用 heavyweight 的 tree-sitter / highlight.js——在手机上做行内 token 高亮，
 * 用「正则分层匹配 + 优先级覆盖」就够，而且对超长文件也能保持流畅喵。
 *
 * 分层顺序（先匹配的优先级高，后匹配的会被已上色区域跳过）：
 *   注释 > 字符串 > 数字 > 关键字 > 内置函数 > 运算符
 */
object SyntaxHighlighter {

  /** 各语言的配色喵（深色主题） */
  private object C {
    const val KEYWORD = 0xFFFF7B72.toInt()   // 红橙
    const val STRING = 0xFF7EE787.toInt()    // 绿
    const val COMMENT = 0xFF8B949E.toInt()   // 灰
    const val NUMBER = 0xFF79C0FF.toInt()    // 蓝
    const val FUNC = 0xFFD2A8FF.toInt()      // 紫
    const val OPERATOR = 0xFFFFA657.toInt()  // 橙
    const val TAG = 0xFF7EE787.toInt()
    const val ATTR = 0xFF79C0FF.toInt()
  }

  /** 语言定义喵 */
  private data class Lang(
    val keywords: Set<String>,
    val builtins: Set<String> = emptySet(),
    val lineComment: List<String> = emptyList(),
    val blockComment: Pair<String, String>? = null,
    val stringQuotes: List<Char> = listOf('"', '\''),
    val caseSensitive: Boolean = true,
    val tripleQuote: Boolean = false,
  )

  private val SHELL_KEYS = setOf(
    "if", "then", "else", "elif", "fi", "for", "while", "until", "do", "done",
    "case", "esac", "function", "in", "return", "local", "export", "readonly",
    "declare", "unset", "shift", "source", "alias", "echo", "exit", "break", "continue",
  )
  private val SHELL_BUILTIN = setOf(
    "cd", "ls", "cat", "grep", "sed", "awk", "find", "chmod", "chown", "curl", "wget",
    "nmap", "sqlmap", "python3", "sudo", "su", "apt", "git", "mount", "tar", "ssh",
  )

  private val LANG_MAP: Map<CodeLanguage, Lang> = mapOf(
    CodeLanguage.SHELL to Lang(
      SHELL_KEYS, SHELL_BUILTIN, listOf("#"), null, listOf('"', '\''), true
    ),
    CodeLanguage.PYTHON to Lang(
      setOf(
        "def", "class", "import", "from", "as", "if", "elif", "else", "for", "while",
        "try", "except", "finally", "with", "return", "yield", "lambda", "pass", "break",
        "continue", "raise", "global", "nonlocal", "assert", "del", "in", "is", "not",
        "and", "or", "None", "True", "False", "async", "await", "match", "case",
      ),
      setOf("print", "len", "range", "str", "int", "float", "list", "dict", "set", "open",
        "enumerate", "zip", "map", "filter", "sum", "min", "max", "abs", "sorted", "type"),
      listOf("#"), null, listOf('"', '\''), true, true
    ),
    CodeLanguage.JAVASCRIPT to Lang(
      setOf(
        "function", "const", "let", "var", "if", "else", "for", "while", "do", "switch",
        "case", "default", "break", "continue", "return", "class", "extends", "new",
        "this", "super", "try", "catch", "finally", "throw", "async", "await", "import",
        "export", "from", "of", "in", "typeof", "instanceof", "null", "undefined", "true", "false",
      ),
      setOf("console", "log", "document", "window", "JSON", "Math", "Array", "Object",
        "String", "Number", "Boolean", "Promise", "require", "module", "exports"),
      listOf("//"), "/*" to "*/", listOf('"', '\'', '`'), true
    ),
    CodeLanguage.TYPESCRIPT to Lang(
      setOf(
        "function", "const", "let", "var", "if", "else", "for", "while", "do", "switch",
        "case", "default", "break", "continue", "return", "class", "extends", "implements",
        "interface", "type", "enum", "namespace", "new", "this", "super", "try", "catch",
        "finally", "throw", "async", "await", "import", "export", "from", "of", "in",
        "typeof", "instanceof", "public", "private", "protected", "readonly", "static",
        "null", "undefined", "true", "false", "as", "declare",
      ),
      setOf("console", "document", "window", "JSON", "Math", "Promise", "require"),
      listOf("//"), "/*" to "*/", listOf('"', '\'', '`'), true
    ),
    CodeLanguage.KOTLIN to Lang(
      setOf(
        "fun", "val", "var", "class", "object", "interface", "data", "sealed", "enum",
        "if", "else", "when", "for", "while", "do", "return", "break", "continue",
        "try", "catch", "finally", "throw", "import", "package", "as", "is", "in",
        "null", "true", "false", "this", "super", "override", "open", "private",
        "public", "protected", "internal", "companion", "init", "constructor", "by",
        "suspend", "inline", "lateinit", "const", "abstract", "annotation",
      ),
      setOf("println", "listOf", "mapOf", "setOf", "arrayOf", "mutableListOf", "let", "run",
        "apply", "also", "with", "size", "length", "toString"),
      listOf("//"), "/*" to "*/", listOf('"', '\'', '`'), true
    ),
    CodeLanguage.JAVA to Lang(
      setOf(
        "public", "private", "protected", "class", "interface", "enum", "extends",
        "implements", "static", "final", "abstract", "void", "int", "long", "double",
        "float", "boolean", "char", "byte", "short", "if", "else", "for", "while",
        "do", "switch", "case", "default", "break", "continue", "return", "try",
        "catch", "finally", "throw", "throws", "new", "this", "super", "null", "true",
        "false", "import", "package", "instanceof", "synchronized", "volatile", "transient",
      ),
      setOf("System", "String", "Integer", "Long", "Double", "Math", "Object", "List",
        "Map", "Set", "println", "out"),
      listOf("//"), "/*" to "*/", listOf('"', '\''), true
    ),
    CodeLanguage.C to Lang(
      setOf(
        "int", "char", "float", "double", "void", "long", "short", "unsigned", "signed",
        "struct", "union", "enum", "typedef", "static", "const", "extern", "if", "else",
        "for", "while", "do", "switch", "case", "default", "break", "continue", "return",
        "sizeof", "goto", "volatile", "register", "inline",
      ),
      setOf("printf", "scanf", "malloc", "free", "strlen", "strcpy", "memcpy", "memset",
        "fopen", "fclose", "fread", "fwrite", "exit"),
      listOf("//"), "/*" to "*/", listOf('"', '\''), true
    ),
    CodeLanguage.CPP to Lang(
      setOf(
        "int", "char", "float", "double", "void", "long", "short", "unsigned", "signed",
        "bool", "class", "struct", "union", "enum", "namespace", "using", "template",
        "typename", "public", "private", "protected", "virtual", "override", "final",
        "static", "const", "constexpr", "extern", "if", "else", "for", "while", "do",
        "switch", "case", "default", "break", "continue", "return", "new", "delete",
        "this", "nullptr", "true", "false", "try", "catch", "throw", "auto", "inline",
      ),
      setOf("std", "cout", "cin", "endl", "string", "vector", "map", "set", "printf"),
      listOf("//"), "/*" to "*/", listOf('"', '\''), true
    ),
    CodeLanguage.RUST to Lang(
      setOf(
        "fn", "let", "mut", "const", "static", "struct", "enum", "trait", "impl", "for",
        "while", "loop", "if", "else", "match", "return", "break", "continue", "use",
        "mod", "pub", "crate", "self", "super", "as", "in", "where", "unsafe", "async",
        "await", "move", "dyn", "true", "false", "Some", "None", "Ok", "Err",
      ),
      setOf("println", "print", "format", "vec", "String", "Vec", "Option", "Result"),
      listOf("//"), "/*" to "*/", listOf('"', '\''), true
    ),
    CodeLanguage.GO to Lang(
      setOf(
        "func", "var", "const", "type", "struct", "interface", "map", "chan", "go",
        "defer", "select", "case", "default", "if", "else", "for", "range", "switch",
        "return", "break", "continue", "package", "import", "nil", "true", "false",
        "make", "new", "len", "cap", "append", "copy", "delete",
      ),
      setOf("fmt", "Println", "Printf", "Sprintf", "Errorf", "string", "int", "byte"),
      listOf("//"), "/*" to "*/", listOf('"', '`'), true
    ),
    CodeLanguage.RUBY to Lang(
      setOf(
        "def", "class", "module", "if", "elsif", "else", "unless", "while", "until",
        "for", "do", "end", "return", "yield", "begin", "rescue", "ensure", "raise",
        "require", "include", "attr_accessor", "nil", "true", "false", "self", "super",
      ),
      setOf("puts", "print", "p", "gets", "each", "map", "select", "reject", "length"),
      listOf("#"), null, listOf('"', '\''), true
    ),
    CodeLanguage.PHP to Lang(
      setOf(
        "function", "class", "interface", "trait", "extends", "implements", "public",
        "private", "protected", "static", "const", "if", "else", "elseif", "for",
        "foreach", "while", "do", "switch", "case", "default", "break", "continue",
        "return", "echo", "print", "new", "try", "catch", "finally", "throw", "null",
        "true", "false", "use", "namespace", "require", "include",
      ),
      setOf("strlen", "count", "array_map", "array_filter", "implode", "explode", "var_dump"),
      listOf("//", "#"), "/*" to "*/", listOf('"', '\''), true
    ),
    CodeLanguage.LUA to Lang(
      setOf(
        "function", "local", "if", "then", "else", "elseif", "end", "for", "while",
        "repeat", "until", "do", "return", "break", "in", "and", "or", "not", "nil",
        "true", "false",
      ),
      setOf("print", "pairs", "ipairs", "type", "tostring", "tonumber", "table", "string"),
      listOf("--"), "--[[" to "]]", listOf('"', '\''), true
    ),
    CodeLanguage.PERL to Lang(
      setOf(
        "my", "our", "sub", "if", "else", "elsif", "unless", "while", "until", "for",
        "foreach", "do", "return", "last", "next", "use", "require", "package", "print",
        "undef",
      ),
      setOf("shift", "push", "pop", "keys", "values", "sort", "map", "grep", "join", "split"),
      listOf("#"), null, listOf('"', '\''), true
    ),
    CodeLanguage.SQL to Lang(
      setOf(
        "select", "from", "where", "insert", "into", "values", "update", "set", "delete",
        "create", "table", "drop", "alter", "add", "index", "join", "inner", "left",
        "right", "outer", "on", "group", "by", "order", "having", "limit", "offset",
        "and", "or", "not", "null", "as", "distinct", "union", "all", "case", "when",
        "then", "else", "end", "primary", "key", "foreign", "references", "default",
      ),
      setOf("count", "sum", "avg", "min", "max", "coalesce", "cast", "now"),
      listOf("--"), "/*" to "*/", listOf('"', '\''), false
    ),
    CodeLanguage.JSON to Lang(
      setOf("true", "false", "null"),
      emptySet(), listOf("//"), null, listOf('"'), true
    ),
    CodeLanguage.YAML to Lang(
      setOf("true", "false", "null", "yes", "no", "on", "off"),
      emptySet(), listOf("#"), null, listOf('"', '\''), true
    ),
    CodeLanguage.CSS to Lang(
      emptySet(),
      emptySet(), emptyList(), "/*" to "*/", listOf('"', '\''), true
    ),
    CodeLanguage.MARKDOWN to Lang(
      emptySet(),
      emptySet(), emptyList(), null, listOf('"'), true
    ),
  )

  /**
   * 对 [text] 做高亮，返回带颜色的 Spannable喵。
   * 出于性能考虑，超长文本（> 200KB）直接原样返回不做高亮喵。
   */
  fun highlight(text: String, lang: CodeLanguage): CharSequence {
    if (text.length > 200_000) return text
    val sp = SpannableString(text)
    val def = LANG_MAP[lang] ?: return sp

    val covered = BooleanArray(text.length)

    fun paint(start: Int, end: Int, color: Int, bold: Boolean = false) {
      if (start < 0 || end > text.length || start >= end) return
      for (i in start until end) {
        if (covered[i]) return
      }
      for (i in start until end) covered[i] = true
      sp.setSpan(ForegroundColorSpan(color), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
      if (bold) {
        sp.setSpan(
          StyleSpan(Typeface.BOLD), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )
      }
    }

    // 1) 行注释喵
    for (mark in def.lineComment) {
      if (mark.isEmpty()) continue
      var idx = text.indexOf(mark)
      while (idx >= 0) {
        val lineEnd = text.indexOf('\n', idx).let { if (it < 0) text.length else it }
        // 行注释里如果出现字符串起点就截断（简化处理）喵
        paint(idx, lineEnd, C.COMMENT)
        idx = text.indexOf(mark, lineEnd)
      }
    }

    // 2) 块注释喵
    def.blockComment?.let { (open, close) ->
      var idx = text.indexOf(open)
      while (idx >= 0) {
        val end = text.indexOf(close, idx + open.length)
        val realEnd = if (end < 0) text.length else end + close.length
        paint(idx, realEnd, C.COMMENT)
        idx = text.indexOf(open, realEnd)
      }
    }

    // 3) 字符串喵
    def.stringQuotes.forEach { q ->
      var i = 0
      while (i < text.length) {
        if (text[i] == q && (i == 0 || text[i - 1] != '\\')) {
          var j = i + 1
          var closed = false
          while (j < text.length) {
            if (text[j] == '\\') {
              j += 2; continue
            }
            if (text[j] == q) {
              closed = true; break
            }
            if (text[j] == '\n' && !def.tripleQuote) break
            j++
          }
          if (closed) {
            paint(i, j + 1, C.STRING)
            i = j + 1
          } else i++
        } else i++
      }
    }

    // 4) 数字喵
    regexPaint(text, sp, covered, Regex("\\b\\d+(\\.\\d+)?\\b"), C.NUMBER)

    // 5) 关键字 / 内置喵
    val wordRe = Regex("\\b[A-Za-z_][A-Za-z0-9_]*\\b")
    wordRe.findAll(text).forEach { m ->
      val w = m.value
      val key = if (def.caseSensitive) w else w.lowercase()
      val isKey = if (def.caseSensitive) w in def.keywords else key in def.keywords
      if (isKey) {
        paint(m.range.first, m.range.last + 1, C.KEYWORD, true)
      } else if (w in def.builtins) {
        paint(m.range.first, m.range.last + 1, C.FUNC)
      }
    }

    // 6) 运算符喵
    regexPaint(text, sp, covered, Regex("[+\\-*/%=<>!&|^~?:]+"), C.OPERATOR)

    return sp
  }

  private fun regexPaint(
    text: String, sp: Spannable, covered: BooleanArray,
    re: Regex, color: Int,
  ) {
    re.findAll(text).forEach { m ->
      val s = m.range.first
      val e = m.range.last + 1
      var free = true
      for (i in s until e) if (covered[i]) { free = false; break }
      if (free) {
        for (i in s until e) covered[i] = true
        sp.setSpan(ForegroundColorSpan(color), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
      }
    }
  }
}
