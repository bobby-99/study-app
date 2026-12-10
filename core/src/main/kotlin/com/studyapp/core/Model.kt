package com.studyapp.core

/** One stored file. [json] is the normalised full file; the other fields are derived for fast lists and search. */
data class VaultFile(
    val id: String,
    val type: String,          // note | interview | coding | roadmap
    val title: String,
    val folder: String,        // "Java/OOP", empty = root
    val tags: List<String>,
    val links: List<String>,   // raw link targets (ids or titles), including [[wiki]] links
    val json: String,
    val searchText: String,
)

sealed class Block
data class MarkdownBlock(val text: String) : Block()
data class ExplanationBlock(val n: Int, val title: String, val text: String) : Block()
data class CodeBlock(val lang: String, val caption: String, val code: String) : Block()
data class ImageBlock(val url: String, val caption: String) : Block()
data class CalloutBlock(val tone: String, val text: String) : Block()
data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : Block()
data class MathBlock(val latex: String, val caption: String) : Block()
data class LinkBlock(val target: String, val label: String) : Block()
/** Unknown kinds, and interactive blocks with too little data, are stored untouched and shown with a Markdown fallback. */
data class UnknownBlock(val kind: String, val markdown: String) : Block()

object Slug {
    fun of(s: String, max: Int = 48): String {
        val r = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        return (if (r.length > max) r.substring(0, max).trim('-') else r)
    }
    fun unique(base: String, used: MutableSet<String>): String {
        var id = base.ifBlank { "item" }
        var k = 2
        while (!used.add(id)) { id = "$base-$k"; k++ }
        return id
    }
}

object SearchText {
    private val skip = setOf("id", "url", "kind", "lang", "tone", "type", "folder", "priority", "depth", "difficulty", "n", "links", "tags")
    fun of(root: JV): String { val sb = StringBuilder(); walk(root, sb); return sb.toString().replace(Regex("\\s+"), " ").trim() }
    private fun walk(v: JV, sb: StringBuilder) {
        when (v) {
            is JStr -> sb.append(v.s).append(' ')
            is JArr -> v.list.forEach { walk(it, sb) }
            is JObj -> for ((k, x) in v.map) if (k !in skip) walk(x, sb)
            else -> {}
        }
    }
}

object LinkExtract {
    private val textKeys = setOf("text", "say", "know", "trap", "statement", "explanation", "why", "hint", "caption", "note")
    val wikiRx = Regex("\\[\\[([^\\]|\\[]+)(?:\\|([^\\]]+))?\\]\\]")

    private val fenceStrip = Regex("```[\\s\\S]*?(```|$)")
    private val tickStrip = Regex("`[^`\n]*`")
    /** [[links]] inside code fences or inline code are examples, not links. */
    fun wikiTargets(text: String): List<String> =
        wikiRx.findAll(text.replace(fenceStrip, " ").replace(tickStrip, " ")).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()

    fun of(root: JObj): List<String> {
        val out = LinkedHashSet<String>()
        fun walk(v: JV, key: String?) {
            when (v) {
                is JStr -> if (key in textKeys) out.addAll(wikiTargets(v.s))
                is JArr -> v.list.forEach { walk(it, key) }
                is JObj -> for ((k, x) in v.map) {
                    if (k == "links" && x is JArr) x.list.forEach { it.text()?.trim()?.takeIf { s -> s.isNotEmpty() }?.let(out::add) }
                    else if (k == "target" || (k == "note" && x is JStr)) x.text()?.trim()?.takeIf { s -> s.isNotEmpty() }?.let(out::add)
                    else walk(x, k)
                }
                else -> {}
            }
        }
        walk(root, null)
        return out.toList()
    }
}

object NoteParser {
    fun blocks(file: VaultFile): List<Block> {
        val root = Lenient.parse(file.json, Fixes()).firstOrNull() as? JObj ?: return listOf(MarkdownBlock(file.json))
        return blocks(root)
    }

    fun blocks(root: JObj): List<Block> = blockList(root.a("blocks") ?: emptyList())
    fun blockList(list: List<JV>): List<Block> = list.mapNotNull { (it as? JObj)?.let(::block) }

    fun block(o: JObj): Block {
        val kind = o.s("kind") ?: "markdown"
        return when (kind) {
            "markdown" -> MarkdownBlock(o.s("text") ?: "")
            "explanation" -> ExplanationBlock(o.map["n"].intOrNull() ?: 0, o.s("title") ?: "", o.s("text") ?: "")
            "code" -> CodeBlock(o.s("lang") ?: "text", o.s("caption") ?: "", o.s("code") ?: "")
            "image" -> ImageBlock(o.s("url") ?: "", o.s("caption") ?: "")
            "callout" -> CalloutBlock(o.s("tone") ?: "info", o.s("text") ?: "")
            "table" -> TableBlock(
                (o.a("headers") ?: emptyList()).map { it.text() ?: "" },
                (o.a("rows") ?: emptyList()).map { r -> ((r as? JArr)?.list ?: emptyList()).map { it.text() ?: "" } },
            )
            "stepper" -> Interactive.stepper(o)?.let { StepperBlock(it) } ?: UnknownBlock(kind, o.s("fallback") ?: describe(o, kind))
            "quiz" -> Interactive.quiz(o)?.let { QuizBlock(it) } ?: UnknownBlock(kind, o.s("fallback") ?: describe(o, kind))
            "tabs" -> Interactive.tabs(o)?.let { TabsBlock(it) } ?: UnknownBlock(kind, o.s("fallback") ?: describe(o, kind))
            "math" -> MathBlock(o.s("latex") ?: o.s("tex") ?: o.s("text") ?: "", o.s("caption") ?: "")
            "link" -> LinkBlock(o.s("target") ?: "", o.s("label") ?: (o.s("target") ?: ""))
            else -> UnknownBlock(kind, o.s("fallback") ?: describe(o, kind))
        }
    }

    /** Best-effort readable Markdown for blocks the viewer can't draw yet. */
    fun describe(o: JObj, kind: String): String {
        val sb = StringBuilder()
        o.s("title")?.let { sb.append("**").append(it).append("**\n\n") }
        o.s("text")?.let { sb.append(it).append("\n\n") }
        for ((k, v) in o.map) if (k != "kind" && k != "title" && k != "text") bullets(k, v, sb, 0)
        return sb.toString().trim().ifEmpty { "(empty $kind block)" }
    }

    private fun bullets(label: String?, v: JV, sb: StringBuilder, d: Int) {
        val pad = "  ".repeat(d)
        when (v) {
            is JObj -> {
                if (label != null) sb.append(pad).append("- ").append(label).append('\n')
                for ((k, x) in v.map) bullets(k, x, sb, d + (if (label != null) 1 else 0))
            }
            is JArr -> {
                if (label != null) sb.append(pad).append("- ").append(label).append('\n')
                v.list.forEach { bullets(null, it, sb, d + (if (label != null) 1 else 0)) }
            }
            else -> {
                val t = v.text() ?: "null"
                sb.append(pad).append("- ").append(if (label != null) "$label: " else "").append(t.replace("\n", " ")).append('\n')
            }
        }
    }
}
