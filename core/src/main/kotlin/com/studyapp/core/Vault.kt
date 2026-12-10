package com.studyapp.core

sealed class LinkTarget {
    abstract val key: String
    abstract val title: String
    abstract val folder: String
}
data class NoteT(val file: VaultFile) : LinkTarget() { override val key get() = "n:${file.id}"; override val title get() = file.title; override val folder get() = file.folder }
data class QuestionT(val item: QuestionItem) : LinkTarget() { override val key get() = "q:${item.key}"; override val title get() = item.q; override val folder get() = item.folder }
data class ProblemT(val item: ProblemItem) : LinkTarget() { override val key get() = "p:${item.key}"; override val title get() = item.title; override val folder get() = item.folder }

data class Hit(val target: LinkTarget, val score: Int)

/** One view of the whole vault: notes, interview questions and coding problems, all linkable to each other. */
class Vault(val files: List<VaultFile>) {
    val graph = LinkGraph(files)
    val notes = files.filter { it.type == "note" }
    val questions = files.flatMap { Items.questions(it) }
    val problems = files.flatMap { Items.problems(it) }

    private val qById = HashMap<String, QuestionItem>().also { m -> questions.forEach { m.putIfAbsent(it.id, it) } }
    private val pById = HashMap<String, ProblemItem>().also { m -> problems.forEach { m.putIfAbsent(it.id, it) } }
    private fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
    private val qByText = HashMap<String, QuestionItem>().also { m -> questions.forEach { m.putIfAbsent(norm(it.q), it) } }
    private val pByTitle = HashMap<String, ProblemItem>().also { m -> problems.forEach { m.putIfAbsent(norm(it.title), it) } }
    private val noteByKey = notes.associateBy { it.id }

    fun note(id: String): VaultFile? = noteByKey[id]
    fun question(key: String): QuestionItem? = questions.firstOrNull { it.key == key }
    fun problem(key: String): ProblemItem? = problems.firstOrNull { it.key == key }

    /** Ids first (notes, questions, problems), then titles and question text. */
    fun resolve(raw: String): LinkTarget? {
        val t = raw.trim()
        graph.resolve(t)?.takeIf { it.type == "note" && graph.byIdOrNull(t) != null }?.let { return NoteT(it) }
        qById[t]?.let { return QuestionT(it) }
        pById[t]?.let { return ProblemT(it) }
        graph.resolve(t)?.takeIf { it.type == "note" }?.let { return NoteT(it) }
        qByText[norm(t)]?.let { return QuestionT(it) }
        pByTitle[norm(t)]?.let { return ProblemT(it) }
        return null
    }

    private fun linksOf(t: LinkTarget): List<String> = when (t) {
        is NoteT -> t.file.links
        is QuestionT -> t.item.links
        is ProblemT -> t.item.links
    }

    private val sources: List<LinkTarget> = notes.map { NoteT(it) } + questions.map { QuestionT(it) } + problems.map { ProblemT(it) }

    private val incoming: Map<String, List<LinkTarget>> = HashMap<String, MutableList<LinkTarget>>().also { m ->
        for (s in sources) for (raw in linksOf(s)) {
            val d = resolve(raw) ?: continue
            if (d.key == s.key) continue
            val l = m.getOrPut(d.key) { ArrayList() }
            if (l.none { it.key == s.key }) l.add(s)
        }
    }

    fun backlinks(t: LinkTarget): List<LinkTarget> = (incoming[t.key] ?: emptyList()).sortedBy { it.title.lowercase() }
    fun outgoing(t: LinkTarget): List<LinkTarget> = linksOf(t).mapNotNull { resolve(it) }.filter { it.key != t.key }.distinctBy { it.key }
    fun missing(t: LinkTarget): List<String> = linksOf(t).filter { resolve(it) == null }.distinct()

    // ---- search across everything ----
    private class Entry(val target: LinkTarget, val title: String, val tags: String, val body: String)
    private val entries: List<Entry> =
        notes.map { Entry(NoteT(it), it.title, it.tags.joinToString(" "), it.searchText) } +
        questions.map { Entry(QuestionT(it), it.q, it.priority + " " + it.depth, "${it.say} ${it.know} ${it.trap}") } +
        problems.map { Entry(ProblemT(it), it.title, it.difficulty, "${it.statement} ${it.hint} ${it.explanation}") }

    fun search(q: String): List<Hit> {
        val words = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return entries.mapNotNull { e ->
            val title = e.title.lowercase(); val tags = e.tags.lowercase(); val body = e.body.lowercase()
            var score = 0
            for (w in words) {
                val s = (if (title.contains(w)) 3 else 0) + (if (tags.contains(w)) 2 else 0) + (if (body.contains(w)) 1 else 0)
                if (s == 0) return@mapNotNull null
                score += s
            }
            Hit(e.target, score)
        }.sortedWith(compareByDescending<Hit> { it.score }.thenBy { it.target.title.lowercase() })
    }

    fun bodyOf(t: LinkTarget): String = entries.firstOrNull { it.target.key == t.key }?.body ?: ""
}
