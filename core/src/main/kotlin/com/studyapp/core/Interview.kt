package com.studyapp.core

data class QuestionItem(
    val fileId: String, val folder: String, val id: String, val q: String,
    val say: String, val know: String, val trap: String, val priority: String, val depth: String, val links: List<String>,
) { val key: String get() = "$fileId#$id" }

data class ProblemItem(
    val fileId: String, val folder: String, val id: String, val title: String, val difficulty: String, val statement: String,
    val hint: String, val lang: String, val code: String, val explanation: String, val links: List<String>,
) { val key: String get() = "$fileId#$id" }

/** Status codes: questions 0 Not started, 1 Learning, 2 Confident. Problems 0 Todo, 1 Attempted, 2 Solved. */
data class Progress(val status: Int = 0, val starred: Boolean = false)

object Items {
    private fun root(f: VaultFile): JObj? = Lenient.parse(f.json, Fixes()).firstOrNull() as? JObj

    fun questions(f: VaultFile): List<QuestionItem> {
        if (f.type != "interview") return emptyList()
        val r = root(f) ?: return emptyList()
        return (r.a("questions") ?: emptyList()).mapNotNull { v ->
            val o = v as? JObj ?: return@mapNotNull null
            val id = o.s("id") ?: return@mapNotNull null
            QuestionItem(f.id, f.folder, id, o.s("q") ?: "", o.s("say") ?: "", o.s("know") ?: "", o.s("trap") ?: "",
                o.s("priority") ?: "P1", o.s("depth") ?: "L1", (o.a("links") ?: emptyList()).mapNotNull { it.text() })
        }
    }

    fun problems(f: VaultFile): List<ProblemItem> {
        if (f.type != "coding") return emptyList()
        val r = root(f) ?: return emptyList()
        return (r.a("problems") ?: emptyList()).mapNotNull { v ->
            val o = v as? JObj ?: return@mapNotNull null
            val id = o.s("id") ?: return@mapNotNull null
            val sol = o.o("solution")
            ProblemItem(f.id, f.folder, id, o.s("title") ?: "", o.s("difficulty") ?: "Medium", o.s("statement") ?: "", o.s("hint") ?: "",
                sol?.s("lang") ?: "java", sol?.s("code") ?: "", sol?.s("explanation") ?: "", (o.a("links") ?: emptyList()).mapNotNull { it.text() })
        }
    }
}

data class QFilter(
    val priorities: Set<String> = emptySet(), val depths: Set<String> = emptySet(), val statuses: Set<Int> = emptySet(),
    val starredOnly: Boolean = false, val p0NotConfident: Boolean = false,
) {
    val active: Boolean get() = priorities.isNotEmpty() || depths.isNotEmpty() || statuses.isNotEmpty() || starredOnly || p0NotConfident
}

object InterviewLogic {
    fun matches(q: QuestionItem, p: Progress, f: QFilter): Boolean {
        if (f.p0NotConfident && !(q.priority == "P0" && p.status != 2)) return false
        if (f.priorities.isNotEmpty() && q.priority !in f.priorities) return false
        if (f.depths.isNotEmpty() && q.depth !in f.depths) return false
        if (f.statuses.isNotEmpty() && p.status !in f.statuses) return false
        if (f.starredOnly && !p.starred) return false
        return true
    }

    /** Problems have no priority or depth, so those filters hide them; the quick P0 filter does too. */
    fun matches(x: ProblemItem, p: Progress, f: QFilter): Boolean {
        if (f.p0NotConfident || f.priorities.isNotEmpty() || f.depths.isNotEmpty()) return false
        if (f.statuses.isNotEmpty() && p.status !in f.statuses) return false
        if (f.starredOnly && !p.starred) return false
        return true
    }

    data class Count(val total: Int, val done: Int)

    fun count(path: String, qs: List<QuestionItem>, ps: List<ProblemItem>, progress: Map<String, Progress>): Count {
        val q = qs.filter { Paths.isUnder(it.folder, path) }
        val p = ps.filter { Paths.isUnder(it.folder, path) }
        return Count(q.size + p.size, q.count { progress[it.key]?.status == 2 } + p.count { progress[it.key]?.status == 2 })
    }

    /** Sub-folders one level below [path], from item folders plus any empty folders. Counts are items, not files. */
    fun subfolders(path: String, itemFolders: List<String>, explicit: Collection<String>): List<FolderRow> {
        val here = Paths.normalize(path)
        val prefix = if (here.isEmpty()) "" else "$here/"
        val names = LinkedHashSet<String>()
        for (f in itemFolders) if (f.startsWith(prefix) && f != here) names.add(f.removePrefix(prefix).substringBefore('/'))
        for (e in explicit) if (e.startsWith(prefix) && e != here) names.add(e.removePrefix(prefix).substringBefore('/'))
        return names.map { n -> val p = if (here.isEmpty()) n else "$here/$n"; FolderRow(n, p, itemFolders.count { Paths.isUnder(it, p) }) }.sortedBy { it.name.lowercase() }
    }

    val defaultFolders = listOf("Interview/Java", "Interview/SQL", "Interview/Spring Boot", "Interview/Coding")
}
