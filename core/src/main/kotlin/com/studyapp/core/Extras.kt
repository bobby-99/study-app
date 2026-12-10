package com.studyapp.core

object Schema { const val VERSION = 1 }

object Limits {
    const val MAX_INPUT = 5_000_000
    const val MAX_DEPTH = 64
    const val MAX_FILES = 1000
    const val MAX_BLOCKS = 2000
    const val MAX_TAB_DEPTH = 3
}

class JsonLimit(msg: String) : Exception(msg)

object Fnv {
    /** Small deterministic hash so generated block ids stay the same on every import of the same content. */
    fun hex(s: String): String {
        var h = 0x811C9DC5.toInt()
        for (c in s) { h = h xor c.code; h *= 16777619 }
        return "%08x".format(h)
    }
}

sealed class ImageSrc
data class RemoteImage(val url: String) : ImageSrc()
data class LocalAsset(val name: String) : ImageSrc()
object BlockedImage : ImageSrc()
object NoImage : ImageSrc()

/** Imported JSON is data, never trusted. Every URL is checked here before the UI uses it. */
object Safe {
    fun link(raw: String): String? {
        val u = raw.trim()
        if (u.isEmpty() || u.any { it.isISOControl() }) return null
        val l = u.lowercase()
        return if (l.startsWith("https://") || l.startsWith("http://") || l.startsWith("mailto:")) u else null
    }
    fun image(raw: String): ImageSrc {
        val u = raw.trim()
        if (u.isEmpty()) return NoImage
        val l = u.lowercase()
        if (u.any { it.isISOControl() || it == ' ' }) return BlockedImage
        if (l.startsWith("https://")) return RemoteImage(u)
        if (l.startsWith("asset:")) {
            val name = u.substring(6).trim()
            return if (name.matches(Regex("[A-Za-z0-9._-]{1,80}"))) LocalAsset(name) else BlockedImage
        }
        return BlockedImage
    }
}

/** Readable plain-text rendering of LaTeX. This is NOT typeset math; it keeps the source legible offline. */
object MathText {
    private val sym = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "theta" to "θ", "lambda" to "λ", "mu" to "μ",
        "pi" to "π", "sigma" to "σ", "phi" to "φ", "omega" to "ω", "Delta" to "Δ", "Sigma" to "Σ", "Omega" to "Ω", "Pi" to "Π", "Theta" to "Θ",
        "infty" to "∞", "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "neq" to "≠", "ne" to "≠", "approx" to "≈", "times" to "×",
        "cdot" to "·", "to" to "→", "rightarrow" to "→", "Rightarrow" to "⇒", "leftarrow" to "←", "Leftrightarrow" to "⇔", "in" to "∈", "notin" to "∉",
        "sum" to "∑", "prod" to "∏", "int" to "∫", "pm" to "±", "forall" to "∀", "exists" to "∃", "cup" to "∪", "cap" to "∩", "subset" to "⊂",
        "ldots" to "…", "dots" to "…", "cdots" to "⋯", "div" to "÷", "mod" to " mod ", "lfloor" to "⌊", "rfloor" to "⌋", "lceil" to "⌈", "rceil" to "⌉",
        "oplus" to "⊕", "land" to "∧", "lor" to "∨", "neg" to "¬", "equiv" to "≡", "sim" to "∼", "log" to "log", "ln" to "ln", "sin" to "sin",
        "cos" to "cos", "tan" to "tan", "max" to "max", "min" to "min", "lim" to "lim", "gcd" to "gcd",
    )
    private val sup = "0123456789+-=()ni".zip("⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ").toMap()
    private val sub = "0123456789+-=()aeoxhklmnpstijruv".zip("₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₐₑₒₓₕₖₗₘₙₚₛₜᵢⱼᵣᵤᵥ").toMap()

    fun toReadable(src: String): String = conv(src, 0)

    private class Group(val text: String, val next: Int)

    private fun group(s: String, start: Int): Group {
        var i = start
        while (i < s.length && s[i] == ' ') i++
        if (i >= s.length) return Group("", i)
        if (s[i] == '{') {
            var d = 0; var j = i
            while (j < s.length) {
                if (s[j] == '{') d++ else if (s[j] == '}') { d--; if (d == 0) break }
                j++
            }
            val end = if (j >= s.length) s.length else j
            return Group(s.substring(i + 1, end), minOf(end + 1, s.length))
        }
        if (s[i] == '\\') { var j = i + 1; while (j < s.length && s[j].isLetter()) j++; if (j == i + 1 && j < s.length) j++; return Group(s.substring(i, j), j) }
        return Group(s[i].toString(), i + 1)
    }

    private fun small(map: Map<Char, Char>, t: String): String? {
        if (t.isEmpty()) return ""
        val sb = StringBuilder()
        for (c in t) sb.append(map[c] ?: return null)
        return sb.toString()
    }

    private fun wrap(t: String) = if (t.length <= 1 || t.all { it.isLetterOrDigit() }) t else "($t)"

    private fun conv(s: String, depth: Int): String {
        if (depth > 20) return s
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' -> {
                    var j = i + 1
                    while (j < s.length && s[j].isLetter()) j++
                    if (j == i + 1) { // escaped symbol
                        if (j < s.length) { val ch = s[j]; if (ch in "{}%$&#_") sb.append(ch) else if (ch == ',' || ch == ';' || ch == ' ') sb.append(' '); j++ }
                        i = j; continue
                    }
                    val name = s.substring(i + 1, j)
                    when (name) {
                        "frac", "dfrac", "tfrac" -> {
                            val a = group(s, j); val b = group(s, a.next)
                            sb.append(wrap(conv(a.text, depth + 1))).append('/').append(wrap(conv(b.text, depth + 1))); i = b.next
                        }
                        "sqrt" -> { val a = group(s, j); sb.append("√(").append(conv(a.text, depth + 1)).append(')'); i = a.next }
                        "text", "mathrm", "mathbf", "mathit", "operatorname", "textbf", "mathbb", "mathcal" -> { val a = group(s, j); sb.append(conv(a.text, depth + 1)); i = a.next }
                        "left", "right", "big", "Big", "bigg" -> i = j
                        else -> { sb.append(sym[name] ?: name); i = j }
                    }
                }
                c == '^' || c == '_' -> {
                    val g = group(s, i + 1)
                    val t = conv(g.text, depth + 1)
                    val mapped = small(if (c == '^') sup else sub, t)
                    if (mapped != null) sb.append(mapped) else sb.append(c).append(wrap(t))
                    i = g.next
                }
                c == '{' || c == '}' -> i++
                else -> { sb.append(c); i++ }
            }
        }
        return sb.toString().replace(Regex(" {2,}"), " ").trim()
    }
}

object CorrectionPrompt {
    /** Text to paste back into a chatbot so it can repair its own JSON. */
    fun build(errors: List<String>, warnings: List<String>): String {
        val sb = StringBuilder()
        sb.append("The JSON you gave me was imported into my study app (schemaVersion ${Schema.VERSION}) with these problems:\n\n")
        (errors + warnings).take(40).forEach { sb.append("- ").append(it).append('\n') }
        sb.append("\nReturn ONE corrected JSON object in a single json code block, with no text outside it. ")
        sb.append("Keep the content the same and fix only the problems above. Use only these block kinds: markdown, explanation, code, image, callout, table, link, math. ")
        sb.append("Escape quotes and newlines inside strings, no trailing commas, no comments. Do not invent image URLs or note ids.")
        return sb.toString()
    }
}
