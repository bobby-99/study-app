package com.studyapp.core

/** Minimal JSON tree. The app never depends on a strict JSON library because AI-written JSON is often broken. */
sealed class JV
class JObj(val map: LinkedHashMap<String, JV> = LinkedHashMap()) : JV()
class JArr(val list: MutableList<JV> = ArrayList()) : JV()
class JStr(val s: String) : JV()
class JNum(val raw: String) : JV()
class JBool(val b: Boolean) : JV()
object JNull : JV()

fun JV?.text(): String? = when (this) {
    is JStr -> s
    is JNum -> raw
    is JBool -> b.toString()
    is JArr -> if (list.isNotEmpty() && list.all { it is JStr }) list.joinToString("\n") { (it as JStr).s } else null
    else -> null
}
fun JObj.s(k: String): String? = map[k].text()
fun JObj.a(k: String): List<JV>? = (map[k] as? JArr)?.list
fun JObj.o(k: String): JObj? = map[k] as? JObj
fun JV?.intOrNull(): Int? = when (this) {
    is JNum -> raw.toDoubleOrNull()?.toInt()
    is JStr -> s.trim().toDoubleOrNull()?.toInt()
    else -> null
}
fun jobj(vararg p: Pair<String, JV?>): JObj {
    val m = LinkedHashMap<String, JV>()
    for ((k, v) in p) if (v != null) m[k] = v
    return JObj(m)
}
fun jstr(s: String): JV = JStr(s)
fun jarr(items: List<JV>): JArr = JArr(items.toMutableList())
fun jstrs(items: List<String>): JArr = JArr(items.map { JStr(it) as JV }.toMutableList())

/** Counts each distinct message so the report can say "(x3)". */
class Fixes {
    private val counts = LinkedHashMap<String, Int>()
    fun add(msg: String) { counts[msg] = (counts[msg] ?: 0) + 1 }
    fun list(): List<String> = counts.map { (m, c) -> if (c > 1) "$m (x$c)" else m }
    fun isEmpty() = counts.isEmpty()
}

class LenientJson(private val s: String, private val fx: Fixes) {
    private var i = 0
    private val n = s.length

    fun parseAll(): List<JV> {
        val out = ArrayList<JV>()
        while (true) {
            skipWs()
            if (i >= n) break
            val c = s[i]
            if (c == '{' || c == '[') out.add(value())
            else { if (out.isNotEmpty()) fx.add("Ignored text after the JSON"); break }
        }
        return out
    }

    private fun skipWs() {
        while (i < n) {
            val c = s[i]
            if (c.isWhitespace() || c == '\uFEFF') i++
            else if (c == '/' && i + 1 < n && s[i + 1] == '/') { fx.add("Removed comments"); while (i < n && s[i] != '\n') i++ }
            else if (c == '/' && i + 1 < n && s[i + 1] == '*') { fx.add("Removed comments"); val e = s.indexOf("*/", i + 2); i = if (e < 0) n else e + 2 }
            else break
        }
    }

    private fun value(): JV {
        skipWs()
        if (i >= n) return JNull
        val c = s[i]
        return when {
            c == '{' -> obj()
            c == '[' -> arr()
            c == '"' || c == '\'' || c == '\u201C' || c == '\u2018' -> JStr(str())
            c == '-' || c.isDigit() -> num()
            else -> word()
        }
    }

    private fun num(): JV {
        val st = i
        while (i < n && (s[i].isDigit() || s[i] in "+-.eE")) i++
        val raw = s.substring(st, i)
        return if (raw.toDoubleOrNull() != null) JNum(raw) else JStr(raw)
    }

    private fun word(): JV {
        val st = i
        while (i < n && (s[i].isLetterOrDigit() || s[i] == '_')) i++
        val w = s.substring(st, i)
        when (w) {
            "true" -> return JBool(true)
            "false" -> return JBool(false)
            "null" -> return JNull
            "True" -> { fx.add("Converted Python-style literals"); return JBool(true) }
            "False" -> { fx.add("Converted Python-style literals"); return JBool(false) }
            "None", "undefined" -> { fx.add("Converted Python-style literals"); return JNull }
        }
        // bare text: read to the next delimiter
        i = st
        while (i < n && s[i] != ',' && s[i] != '}' && s[i] != ']' && s[i] != '\n') i++
        if (i == st) i++
        fx.add("Quoted bare words")
        return JStr(s.substring(st, minOf(i, n)).trim())
    }

    private fun str(): String {
        val q = s[i]; i++
        val close = when (q) { '\u201C' -> '\u201D'; '\u2018' -> '\u2019'; else -> q }
        if (q != '"') fx.add("Converted non-standard quotes")
        val sb = StringBuilder()
        while (i < n) {
            val c = s[i]
            if (c == '\\' && i + 1 < n) {
                val d = s[i + 1]; i += 2
                when (d) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> sb.append('\r')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    '"', '\\', '/' -> sb.append(d)
                    'u' -> {
                        val h = if (i + 4 <= n) s.substring(i, i + 4) else ""
                        val cp = if (h.length == 4) h.toIntOrNull(16) else null
                        if (cp != null) { sb.append(cp.toChar()); i += 4 } else { sb.append('u'); fx.add("Fixed invalid escapes") }
                    }
                    else -> { sb.append(d); fx.add("Fixed invalid escapes") }
                }
            } else if (c == close || (q == '\u201C' && c == '"')) {
                if (isTerminator()) { i++; return sb.toString() }
                sb.append(c); fx.add("Escaped stray quotes inside strings"); i++
            } else {
                if (c == '\n') fx.add("Allowed raw line breaks inside strings")
                sb.append(c); i++
            }
        }
        fx.add("Closed an unterminated string")
        return sb.toString()
    }

    /** Is the quote at [i] the real end of the string, or a stray quote inside the text? */
    private fun isTerminator(): Boolean {
        var j = i + 1
        var nl = false
        while (j < n && s[j].isWhitespace()) { if (s[j] == '\n') nl = true; j++ }
        if (j >= n) return true
        val c = s[j]
        if (c == ',' || c == '}' || c == ']' || c == ':') return true
        if (nl && (c == '"' || c == '\'')) return true
        if (c == '/' && j + 1 < n && (s[j + 1] == '/' || s[j + 1] == '*')) return true
        return false
    }

    private var depth = 0
    private fun enter() { if (++depth > Limits.MAX_DEPTH) throw JsonLimit("Nesting is deeper than ${Limits.MAX_DEPTH} levels") }
    private fun obj(): JObj { enter(); try { return objInner() } finally { depth-- } }
    private fun arr(): JArr { enter(); try { return arrInner() } finally { depth-- } }

    private fun objInner(): JObj {
        i++
        val m = LinkedHashMap<String, JV>()
        while (true) {
            skipWs()
            if (i >= n) { fx.add("Closed unterminated brackets"); break }
            val c = s[i]
            if (c == '}') { i++; break }
            if (c == ',') { i++; fx.add("Removed extra commas"); continue }
            val key = if (c == '"' || c == '\'' || c == '\u201C') str() else {
                val st = i
                while (i < n && s[i] != ':' && s[i] != ',' && s[i] != '}' && !s[i].isWhitespace()) i++
                fx.add("Quoted unquoted keys")
                s.substring(st, i)
            }
            skipWs()
            if (i < n && s[i] == ':') i++ else fx.add("Added missing colons")
            m[key] = value()
            skipWs()
            if (i < n && s[i] == ',') { i++; skipWs(); if (i < n && s[i] == '}') fx.add("Removed trailing commas") }
            else if (i < n && s[i] != '}') fx.add("Inserted missing commas")
        }
        return JObj(m)
    }

    private fun arrInner(): JArr {
        i++
        val l = ArrayList<JV>()
        while (true) {
            skipWs()
            if (i >= n) { fx.add("Closed unterminated brackets"); break }
            val c = s[i]
            if (c == ']') { i++; break }
            if (c == ',') { i++; fx.add("Removed extra commas"); continue }
            if (c == '}') { i++; fx.add("Fixed mismatched brackets"); break }
            l.add(value())
            skipWs()
            if (i < n && s[i] == ',') { i++; skipWs(); if (i < n && s[i] == ']') fx.add("Removed trailing commas") }
            else if (i < n && s[i] != ']') fx.add("Inserted missing commas")
        }
        return JArr(l)
    }
}

object Lenient {
    private val fenceRx = Regex("```[a-zA-Z0-9_+-]*[ \\t]*\\n?([\\s\\S]*?)(```|$)")

    /** Strips code fences and surrounding prose, then parses every top-level JSON value found. */
    fun parse(text: String, fx: Fixes): List<JV> {
        var t = text.removePrefix("\uFEFF")
        if (t.contains("```")) {
            val blocks = fenceRx.findAll(t).map { it.groupValues[1].trim() }
                .filter { it.startsWith("{") || it.startsWith("[") }.toList()
            if (blocks.isNotEmpty()) { t = blocks.joinToString("\n"); fx.add("Removed markdown code fence") }
        }
        val idx = t.indexOfFirst { it == '{' || it == '[' }
        if (idx < 0) return emptyList()
        if (t.substring(0, idx).isNotBlank()) fx.add("Removed text before the JSON")
        return LenientJson(t.substring(idx), fx).parseAll()
    }
}

object JsonOut {
    fun write(v: JV, pretty: Boolean = false): String { val sb = StringBuilder(); w(v, sb, pretty, 0); return sb.toString() }

    private fun esc(s: String, sb: StringBuilder) {
        sb.append('"')
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
        sb.append('"')
    }

    private fun nl(sb: StringBuilder, p: Boolean, d: Int) { if (p) { sb.append('\n'); repeat(d) { sb.append("  ") } } }

    private fun w(v: JV, sb: StringBuilder, p: Boolean, d: Int) {
        when (v) {
            is JObj -> {
                if (v.map.isEmpty()) { sb.append("{}"); return }
                sb.append('{')
                var first = true
                for ((k, x) in v.map) {
                    if (!first) sb.append(',')
                    first = false
                    nl(sb, p, d + 1); esc(k, sb); sb.append(if (p) ": " else ":"); w(x, sb, p, d + 1)
                }
                nl(sb, p, d); sb.append('}')
            }
            is JArr -> {
                if (v.list.isEmpty()) { sb.append("[]"); return }
                sb.append('[')
                var first = true
                for (x in v.list) {
                    if (!first) sb.append(',')
                    first = false
                    nl(sb, p, d + 1); w(x, sb, p, d + 1)
                }
                nl(sb, p, d); sb.append(']')
            }
            is JStr -> esc(v.s, sb)
            is JNum -> sb.append(v.raw)
            is JBool -> sb.append(v.b)
            JNull -> sb.append("null")
        }
    }
}
