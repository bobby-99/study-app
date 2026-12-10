package com.studyapp.core

object Paths {
    fun normalize(p: String?): String =
        (p ?: "").replace('\\', '/').replace('>', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." && it != ".." }.joinToString("/")
    fun parent(p: String): String = p.substringBeforeLast('/', "")
    fun name(p: String): String = p.substringAfterLast('/')
    fun join(a: String, b: String): String = normalize("$a/$b")
    fun isUnder(path: String, folder: String): Boolean = folder.isEmpty() || path == folder || path.startsWith("$folder/")
    /** Breadcrumb segments as (label, path). */
    fun crumbs(p: String): List<Pair<String, String>> {
        val parts = normalize(p).split('/').filter { it.isNotEmpty() }
        return parts.indices.map { i -> parts[i] to parts.subList(0, i + 1).joinToString("/") }
    }
}

data class FolderMeta(val id: String, val path: String, val color: String)
data class FolderRow(val name: String, val path: String, val count: Int)
data class Listing(val folders: List<FolderRow>, val files: List<VaultFile>)

object FolderTree {
    /** Contents of one folder level, like a file manager. [files] should already be filtered to what this tab shows. */
    fun list(path: String, files: List<VaultFile>, explicit: Collection<String>): Listing {
        val here = Paths.normalize(path)
        val prefix = if (here.isEmpty()) "" else "$here/"
        val names = LinkedHashSet<String>()
        for (f in files) if (f.folder.startsWith(prefix) && f.folder != here) names.add(f.folder.removePrefix(prefix).substringBefore('/'))
        for (e in explicit) if (e.startsWith(prefix) && e != here) names.add(e.removePrefix(prefix).substringBefore('/'))
        val rows = names.map { n ->
            val p = if (here.isEmpty()) n else "$here/$n"
            FolderRow(n, p, files.count { Paths.isUnder(it.folder, p) })
        }.sortedBy { it.name.lowercase() }
        return Listing(rows, files.filter { it.folder == here }.sortedBy { it.title.lowercase() })
    }
}

object FolderColors {
    val keys = listOf("amber", "moss", "slate", "lavender", "teal", "coral", "rose")
    fun valid(k: String?): Boolean = k != null && k in keys
    /** New folders inherit the parent's colour; top-level ones get a stable pick from the palette. */
    fun defaultFor(path: String, parentColor: String?): String =
        if (valid(parentColor)) parentColor!! else keys[(Fnv.hex(path).toLong(16) % keys.size).toInt()]
}

object FileOps {
    private fun edit(f: VaultFile, change: (JObj) -> Unit): VaultFile {
        val root = Lenient.parse(f.json, Fixes()).firstOrNull() as? JObj ?: return f
        change(root)
        return f.copy(json = JsonOut.write(root))
    }
    fun withTitle(f: VaultFile, title: String): VaultFile = edit(f) { it.map["title"] = JStr(title) }.copy(title = title)
    fun withId(f: VaultFile, id: String): VaultFile = edit(f) { it.map["id"] = JStr(id) }.copy(id = id)
    fun withFolder(f: VaultFile, folder: String): VaultFile = edit(f) { it.map["folder"] = JStr(folder) }.copy(folder = folder)

    /** Moves or renames a folder: every file under [from] gets a new path. */
    fun moveFolder(files: List<VaultFile>, from: String, to: String): List<VaultFile> =
        files.filter { Paths.isUnder(it.folder, from) }.map { withFolder(it, to + it.folder.removePrefix(from)) }

    fun blankNote(title: String, folder: String, usedIds: Set<String>): VaultFile {
        val used = usedIds.toMutableSet()
        val id = Slug.unique(Slug.of(title).ifBlank { "note" }, used)
        val root = jobj(
            "type" to jstr("note"), "id" to jstr(id), "title" to jstr(title), "folder" to jstr(folder),
            "tags" to jarr(emptyList()), "links" to jarr(emptyList()),
            "blocks" to jarr(listOf(jobj("kind" to jstr("markdown"), "text" to jstr("")))),
        )
        return VaultFile(id, "note", title, folder, emptyList(), emptyList(), JsonOut.write(root), SearchText.of(root))
    }
}

class LinkGraph(val files: List<VaultFile>) {
    private val byId = files.associateBy { it.id }
    private val byTitle = HashMap<String, VaultFile>().also { m -> files.forEach { m.putIfAbsent(norm(it.title), it) } }
    private val bySlug = HashMap<String, VaultFile>().also { m -> files.forEach { m.putIfAbsent(Slug.of(it.title), it) } }
    private fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")

    /** Resolve by id first, then title, then title slug. */
    fun byIdOrNull(target: String): VaultFile? = byId[target.trim()]
    fun resolve(target: String): VaultFile? =
        byId[target.trim()] ?: byTitle[norm(target)] ?: bySlug[Slug.of(target)]

    private val incoming: Map<String, List<VaultFile>> = HashMap<String, MutableList<VaultFile>>().also { m ->
        for (f in files) for (t in f.links) {
            val r = resolve(t) ?: continue
            if (r.id != f.id) { val l = m.getOrPut(r.id) { ArrayList() }; if (l.none { it.id == f.id }) l.add(f) }
        }
    }

    fun backlinks(id: String): List<VaultFile> = (incoming[id] ?: emptyList()).sortedBy { it.title.lowercase() }
    fun outgoing(f: VaultFile): List<VaultFile> = f.links.mapNotNull { resolve(it) }.filter { it.id != f.id }.distinctBy { it.id }
    fun missing(f: VaultFile): List<String> = f.links.filter { resolve(it) == null }.distinct()
}

data class SearchHit(val file: VaultFile, val score: Int)

object Search {
    fun query(files: List<VaultFile>, q: String): List<SearchHit> {
        val words = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return files.mapNotNull { f ->
            val title = f.title.lowercase(); val tags = f.tags.joinToString(" ").lowercase(); val body = f.searchText.lowercase()
            var score = 0
            for (w in words) {
                val s = (if (title.contains(w)) 3 else 0) + (if (tags.contains(w)) 2 else 0) + (if (body.contains(w)) 1 else 0)
                if (s == 0) return@mapNotNull null
                score += s
            }
            SearchHit(f, score)
        }.sortedWith(compareByDescending<SearchHit> { it.score }.thenBy { it.file.title.lowercase() })
    }
}
