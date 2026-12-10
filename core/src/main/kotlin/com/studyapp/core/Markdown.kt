package com.studyapp.core

sealed class Inline
data class TextI(val s: String) : Inline()
data class BoldI(val c: List<Inline>) : Inline()
data class ItalicI(val c: List<Inline>) : Inline()
data class StrikeI(val c: List<Inline>) : Inline()
data class CodeI(val s: String) : Inline()
data class LinkI(val label: List<Inline>, val url: String) : Inline()
data class MathI(val latex: String) : Inline()
data class WikiI(val target: String, val label: String) : Inline()

sealed class Md
data class HeadingMd(val level: Int, val c: List<Inline>) : Md()
data class ParaMd(val c: List<Inline>) : Md()
data class ListItemMd(val level: Int, val ordered: Boolean, val number: Int, val c: List<Inline>)
data class ListMd(val items: List<ListItemMd>) : Md()
data class QuoteMd(val blocks: List<Md>) : Md()
data class CodeMd(val lang: String, val code: String) : Md()
data class TableMd(val headers: List<List<Inline>>, val rows: List<List<List<Inline>>>) : Md()
data class MathMd(val latex: String) : Md()
object RuleMd : Md()

object Markdown {
    private val headingRx = Regex("^\\s{0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val ruleRx = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val listRx = Regex("^(\\s*)([-*+]|\\d+[.)])\\s+(.*)$")
    private val sepRx = Regex("^\\s*\\|?\\s*:?-{1,}:?\\s*(\\|\\s*:?-{1,}:?\\s*)*\\|?\\s*$")
    private val fenceRx = Regex("^\\s{0,3}(```|~~~)\\s*([A-Za-z0-9_+#.-]*).*$")

    fun parse(text: String): List<Md> = blocks(text.replace("\r\n", "\n").split('\n'))

    private fun startsBlock(l: String): Boolean =
        l.isBlank() || l.trim().startsWith("$$") || fenceRx.matches(l) || headingRx.matches(l) || ruleRx.matches(l) || l.trimStart().startsWith(">") || listRx.matches(l)

    private fun cells(line: String): List<String> {
        var t = line.trim()
        if (t.startsWith("|")) t = t.substring(1)
        if (t.endsWith("|")) t = t.dropLast(1)
        return t.split('|').map { it.trim() }
    }

    private fun blocks(lines: List<String>): List<Md> {
        val out = ArrayList<Md>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) { i++; continue }
            val fm = fenceRx.matchEntire(line)
            if (fm != null) {
                val fence = fm.groupValues[1]; val lang = fm.groupValues[2]
                val body = ArrayList<String>(); i++
                while (i < lines.size && !lines[i].trimStart().startsWith(fence)) { body.add(lines[i]); i++ }
                i++ // closing fence (or EOF)
                out.add(CodeMd(lang, body.joinToString("\n"))); continue
            }
            val tl = line.trim()
            if (tl.startsWith("$$")) {
                if (tl.length > 4 && tl.endsWith("$$")) { out.add(MathMd(tl.substring(2, tl.length - 2).trim())); i++; continue }
                val body = ArrayList<String>()
                val first = tl.removePrefix("$$").trim()
                if (first.isNotEmpty()) body.add(first)
                i++
                while (i < lines.size && !lines[i].contains("$$")) { body.add(lines[i].trim()); i++ }
                if (i < lines.size) { val before = lines[i].substringBefore("$$").trim(); if (before.isNotEmpty()) body.add(before); i++ }
                out.add(MathMd(body.joinToString(" ").trim())); continue
            }
            val hm = headingRx.matchEntire(line)
            if (hm != null) { out.add(HeadingMd(hm.groupValues[1].length, inline(hm.groupValues[2]))); i++; continue }
            if (ruleRx.matches(line)) { out.add(RuleMd); i++; continue }
            if (line.contains('|') && i + 1 < lines.size && sepRx.matches(lines[i + 1]) && lines[i + 1].contains('-')) {
                val headers = cells(line).map { inline(it) }
                i += 2
                val rows = ArrayList<List<List<Inline>>>()
                while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                    val cs = cells(lines[i]).map { inline(it) }
                    rows.add(cs + List(maxOf(0, headers.size - cs.size)) { emptyList<Inline>() }); i++
                }
                out.add(TableMd(headers, rows)); continue
            }
            if (line.trimStart().startsWith(">")) {
                val inner = ArrayList<String>()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) { inner.add(lines[i].trimStart().removePrefix(">").removePrefix(" ")); i++ }
                out.add(QuoteMd(blocks(inner))); continue
            }
            if (listRx.matches(line)) {
                val items = ArrayList<ListItemMd>()
                while (i < lines.size) {
                    val m = listRx.matchEntire(lines[i])
                    if (m == null) {
                        // continuation of the previous item: indented, non-empty, not a new block
                        if (lines[i].isNotBlank() && lines[i].startsWith("  ") && items.isNotEmpty() && !fenceRx.matches(lines[i])) {
                            val last = items.removeAt(items.size - 1)
                            items.add(last.copy(c = last.c + TextI(" ") + inline(lines[i].trim()))); i++; continue
                        }
                        break
                    }
                    val indent = m.groupValues[1].replace("\t", "    ").length
                    val marker = m.groupValues[2]
                    val ordered = marker[0].isDigit()
                    items.add(ListItemMd(indent / 2, ordered, if (ordered) marker.dropLast(1).toIntOrNull() ?: 1 else 0, inline(m.groupValues[3]))); i++
                }
                out.add(ListMd(items)); continue
            }
            val para = ArrayList<String>()
            while (i < lines.size && !(para.isNotEmpty() && startsBlock(lines[i])) && lines[i].isNotBlank()) { para.add(lines[i].trim()); i++ }
            out.add(ParaMd(inline(para.joinToString(" "))))
        }
        return out
    }

    private val urlRx = Regex("^https?://[^\\s<>)\\]]+")

    fun inline(s: String): List<Inline> {
        val out = ArrayList<Inline>()
        val sb = StringBuilder()
        fun flush() { if (sb.isNotEmpty()) { out.add(TextI(sb.toString())); sb.clear() } }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length && s[i + 1] in "\\`*_{}[]()#+-.!|~<>") { sb.append(s[i + 1]); i += 2; continue }
            if (c == '`') {
                var ticks = 0; while (i + ticks < s.length && s[i + ticks] == '`') ticks++
                val close = s.indexOf("`".repeat(ticks), i + ticks)
                if (close > 0) { flush(); out.add(CodeI(s.substring(i + ticks, close).trim())); i = close + ticks; continue }
            }
            if (c == '[' && s.startsWith("[[", i)) {
                val e = s.indexOf("]]", i + 2)
                if (e > 0 && !s.substring(i + 2, e).contains('[')) {
                    val parts = s.substring(i + 2, e).split('|', limit = 2)
                    flush(); out.add(WikiI(parts[0].trim(), (parts.getOrNull(1) ?: parts[0]).trim())); i = e + 2; continue
                }
            }
            if (c == '[') {
                val e = s.indexOf("](", i + 1)
                if (e > 0 && !s.substring(i + 1, e).contains('\n')) {
                    val close = s.indexOf(')', e + 2)
                    if (close > 0) { flush(); out.add(LinkI(inline(s.substring(i + 1, e)), s.substring(e + 2, close).trim())); i = close + 1; continue }
                }
            }
            if ((c == '*' || c == '_') && s.startsWith("$c$c", i)) {
                val e = s.indexOf("$c$c", i + 2)
                if (e > i + 2) { flush(); out.add(BoldI(inline(s.substring(i + 2, e)))); i = e + 2; continue }
            }
            if (c == '~' && s.startsWith("~~", i)) {
                val e = s.indexOf("~~", i + 2)
                if (e > i + 2) { flush(); out.add(StrikeI(inline(s.substring(i + 2, e)))); i = e + 2; continue }
            }
            if ((c == '*' || c == '_') && i + 1 < s.length && !s[i + 1].isWhitespace() && s[i + 1] != c) {
                val prevOk = c == '*' || i == 0 || !s[i - 1].isLetterOrDigit()
                if (prevOk) {
                    var e = i + 1
                    while (e < s.length) {
                        e = s.indexOf(c, e)
                        if (e < 0) break
                        val nextOk = c == '*' || e + 1 >= s.length || !s[e + 1].isLetterOrDigit()
                        if (!s[e - 1].isWhitespace() && nextOk && (e + 1 >= s.length || s[e + 1] != c)) break
                        e++
                    }
                    if (e > i + 1 && e < s.length) { flush(); out.add(ItalicI(inline(s.substring(i + 1, e)))); i = e + 1; continue }
                }
            }
            if (c == '$') {
                val dbl = s.startsWith("$$", i)
                val open = if (dbl) 2 else 1
                val close = s.indexOf(if (dbl) "$$" else "$", i + open)
                if (close > i + open && !s.substring(i + open, close).contains('\n') && !s[i + open].isWhitespace() && !s[close - 1].isWhitespace() &&
                    (close + open >= s.length || !s[close + open].isDigit())) {
                    flush(); out.add(MathI(s.substring(i + open, close))); i = close + open; continue
                }
            }
            if (c == 'h' && (i == 0 || !s[i - 1].isLetterOrDigit())) {
                val m = urlRx.find(s.substring(i))
                if (m != null) {
                    var u = m.value.trimEnd('.', ',', ';', ':', '!', '?')
                    flush(); out.add(LinkI(listOf(TextI(u)), u)); i += u.length; continue
                }
            }
            sb.append(c); i++
        }
        flush()
        return out
    }

    fun plain(inl: List<Inline>): String = inl.joinToString("") {
        when (it) {
            is TextI -> it.s; is CodeI -> it.s; is BoldI -> plain(it.c); is ItalicI -> plain(it.c); is StrikeI -> plain(it.c)
            is LinkI -> plain(it.label); is WikiI -> it.label; is MathI -> MathText.toReadable(it.latex)
        }
    }
}

enum class Tok { KEYWORD, STRING, COMMENT, NUMBER, TYPE, ANNOTATION }
data class Span(val start: Int, val end: Int, val type: Tok)

object Highlighter {
    private val java = "abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for goto if implements import instanceof int interface long native new package private protected public return short static strictfp super switch synchronized this throw throws transient try void volatile while var record sealed permits yield true false null".split(' ').toSet()
    private val kotlin = "as break class continue do else false for fun if in interface is null object package return super this throw true try typealias typeof val var when while by catch constructor delegate dynamic field file finally get import init param property receiver set setparam value where abstract actual annotation companion const crossinline data enum expect external final infix inline inner internal lateinit noinline open operator out override private protected public reified sealed suspend tailrec vararg".split(' ').toSet()
    private val python = "False None True and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield self print".split(' ').toSet()
    private val sql = "select from where group by order having join inner left right full outer cross on as and or not in is null like between exists union all distinct insert into values update set delete create table alter drop index view primary key foreign references default constraint limit offset case when then else end count sum avg min max asc desc with over partition".split(' ').toSet()
    private val js = "async await break case catch class const continue debugger default delete do else export extends false finally for function if import in instanceof let new null of return super switch this throw true try typeof undefined var void while with yield interface type enum implements".split(' ').toSet()

    fun spans(lang: String, code: String): List<Span> {
        val l = lang.lowercase()
        val kw: Set<String>; val lineC: List<String>; val blockC: Boolean; val ci: Boolean
        when (l) {
            "java", "c", "cpp", "c++", "csharp", "cs" -> { kw = java; lineC = listOf("//"); blockC = true; ci = false }
            "kotlin", "kt" -> { kw = kotlin; lineC = listOf("//"); blockC = true; ci = false }
            "python", "py" -> { kw = python; lineC = listOf("#"); blockC = false; ci = false }
            "sql" -> { kw = sql; lineC = listOf("--"); blockC = true; ci = true }
            "js", "javascript", "ts", "typescript", "json" -> { kw = js; lineC = listOf("//"); blockC = true; ci = false }
            "bash", "sh", "shell", "yaml", "yml", "toml" -> { kw = emptySet(); lineC = listOf("#"); blockC = false; ci = false }
            else -> return emptyList()
        }
        val out = ArrayList<Span>()
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]
            if (lineC.any { code.startsWith(it, i) }) { val e = code.indexOf('\n', i).let { if (it < 0) n else it }; out.add(Span(i, e, Tok.COMMENT)); i = e; continue }
            if (blockC && code.startsWith("/*", i)) { val e = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }; out.add(Span(i, e, Tok.COMMENT)); i = e; continue }
            if (c == '"' || c == '\'' || (c == '`' && l.startsWith("js"))) {
                if (l.startsWith("py") && code.startsWith("\"\"\"", i)) { val e = code.indexOf("\"\"\"", i + 3).let { if (it < 0) n else it + 3 }; out.add(Span(i, e, Tok.STRING)); i = e; continue }
                var e = i + 1
                while (e < n && code[e] != c && code[e] != '\n') { if (code[e] == '\\') e++; e++ }
                e = minOf(e + 1, n); out.add(Span(i, e, Tok.STRING)); i = e; continue
            }
            if (c == '@' && i + 1 < n && code[i + 1].isLetter()) { var e = i + 1; while (e < n && (code[e].isLetterOrDigit() || code[e] == '_')) e++; out.add(Span(i, e, Tok.ANNOTATION)); i = e; continue }
            if (c.isDigit()) { var e = i; while (e < n && (code[e].isLetterOrDigit() || code[e] == '.' || code[e] == '_')) e++; out.add(Span(i, e, Tok.NUMBER)); i = e; continue }
            if (c.isLetter() || c == '_') {
                var e = i; while (e < n && (code[e].isLetterOrDigit() || code[e] == '_')) e++
                val w = code.substring(i, e)
                if ((if (ci) w.lowercase() else w) in kw) out.add(Span(i, e, Tok.KEYWORD))
                else if (w[0].isUpperCase() && w.length > 1 && l !in setOf("sql", "bash", "sh", "yaml", "yml", "toml")) out.add(Span(i, e, Tok.TYPE))
                i = e; continue
            }
            i++
        }
        return out
    }
}
