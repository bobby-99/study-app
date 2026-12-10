package com.studyapp.core

data class FolderEntry(val path: String, val color: String?, val id: String?)

class ImportResult(
    val files: List<VaultFile>,
    val folders: List<FolderEntry>,
    val fixes: List<String>,       // safe normalisations that were applied
    val warnings: List<String>,    // things to look at, each with a JSON path where possible
    val errors: List<String>,      // things that stopped part or all of the import
)

object Importer {
    private class Ctx(val fx: Fixes, val warn: Fixes) {
        val usedIds = HashSet<String>()
        val blockIds = HashSet<String>()
    }

    private val defaultFolder = mapOf("note" to "Imported", "interview" to "Interview", "coding" to "Interview/Coding", "roadmap" to "Roadmaps")
    private val stateful = setOf("quiz", "stepper", "tabs", "flashcards", "checklist", "interactive", "simulation", "collapsible", "fillblank", "matching", "ordering")

    /** Parses and validates a whole batch. Nothing is stored here, so the caller can apply it in one transaction. */
    fun importText(text: String): ImportResult {
        val fx = Fixes(); val warn = Fixes(); val errors = ArrayList<String>()
        if (text.length > Limits.MAX_INPUT) return ImportResult(emptyList(), emptyList(), emptyList(), emptyList(), listOf("Input is larger than ${Limits.MAX_INPUT / 1_000_000} MB. Split it into smaller files."))
        val values = try { Lenient.parse(text, fx) } catch (e: JsonLimit) {
            return ImportResult(emptyList(), emptyList(), fx.list(), emptyList(), listOf(e.message ?: "JSON too deeply nested"))
        }
        if (values.isEmpty()) return ImportResult(emptyList(), emptyList(), fx.list(), warn.list(), listOf("No JSON found. Paste a JSON object or array."))
        val objs = ArrayList<Pair<JObj, Int?>>(); val folders = ArrayList<FolderEntry>()
        fun collect(v: JV, envVersion: Int?) {
            when (v) {
                is JObj -> {
                    val inner = v.a("files") ?: v.a("batch") ?: v.a("documents")
                    if (inner != null && v.s("type") == null) {
                        val ver = v.map["schemaVersion"].intOrNull() ?: v.map["version"].intOrNull() ?: envVersion
                        inner.forEach { collect(it, ver) }
                        v.a("folders")?.forEach { f ->
                            when (f) {
                                is JStr -> Paths.normalize(f.s).takeIf { it.isNotEmpty() }?.let { folders.add(FolderEntry(it, null, null)) }
                                is JObj -> Paths.normalize(f.s("path")).takeIf { it.isNotEmpty() }?.let { folders.add(FolderEntry(it, f.s("color"), f.s("id"))) }
                                else -> {}
                            }
                        }
                    } else objs.add(v to envVersion)
                }
                is JArr -> v.list.forEach { collect(it, envVersion) }
                else -> warn.add("Skipped a top-level value that is not an object")
            }
        }
        values.forEach { collect(it, null) }
        if (objs.size > Limits.MAX_FILES) errors.add("More than ${Limits.MAX_FILES} files in one import. Split the batch.")
        val ctx = Ctx(fx, warn)
        val files = ArrayList<VaultFile>()
        if (errors.isEmpty()) objs.forEachIndexed { idx, (o, ev) ->
            try { files.add(normalizeFile(o, ctx, ev, idx)) } catch (e: JsonLimit) { errors.add("files[$idx]: ${e.message}") } catch (e: Exception) { errors.add("files[$idx] skipped: ${e.message ?: e.javaClass.simpleName}") }
        }
        if (files.isEmpty() && errors.isEmpty()) errors.add("Nothing importable was found.")
        return ImportResult(files, folders.distinctBy { it.path }, fx.list(), warn.list(), errors)
    }

    // ---------- file level ----------

    private fun detectType(o: JObj, c: Ctx, at: String): String {
        val t = o.s("type")?.trim()?.lowercase()?.replace(Regex("[^a-z]"), "")
        when (t) {
            "note", "notes" -> return "note"
            "interview", "interviews", "interviewquestions" -> return "interview"
            "coding", "code", "codingproblems", "codingquestions" -> return "coding"
            "roadmap", "roadmaps" -> return "roadmap"
        }
        val inferred = when {
            o.map.containsKey("blocks") -> "note"
            o.map.containsKey("questions") -> "interview"
            o.map.containsKey("problems") -> "coding"
            o.map.containsKey("nodes") -> "roadmap"
            else -> "note"
        }
        if (t.isNullOrEmpty()) c.fx.add("Guessed missing file type from its fields") else c.warn.add("$at.type: unknown type \"$t\" treated as $inferred")
        return inferred
    }

    private fun strList(v: JV?): List<String> = when (v) {
        is JArr -> v.list.mapNotNull { it.text()?.trim()?.takeIf { s -> s.isNotEmpty() } }
        is JStr -> v.s.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }

    private fun normalizeFile(o: JObj, c: Ctx, envVersion: Int?, index: Int): VaultFile {
        val at = "files[$index]"
        c.blockIds.clear()
        val type = detectType(o, c, at)
        val version = o.map["schemaVersion"].intOrNull() ?: envVersion ?: 1
        if (version > Schema.VERSION) c.warn.add("$at.schemaVersion: document uses version $version, this app reads ${Schema.VERSION}. Unknown parts are kept but may not render.")
        val rawFolder = o.s("folder")
        if (rawFolder != null && rawFolder.replace('\\', '/').split('/').any { it.trim() == ".." }) c.warn.add("$at.folder: removed unsafe \"..\" parts")
        var folder = Paths.normalize(rawFolder)
        if (folder.isEmpty()) { folder = defaultFolder.getValue(type); c.fx.add("Filed items without a folder under their default folder") }
        val known = setOf("type", "schemaVersion", "id", "title", "folder", "tags", "links") + when (type) { "note" -> setOf("blocks", "content", "body", "text", "markdown"); "interview" -> setOf("questions", "items"); "coding" -> setOf("problems", "items"); else -> setOf("nodes") }
        val extra = o.map.keys.filter { it !in known }
        if (extra.isNotEmpty()) c.fx.add("Ignored unknown file fields: " + extra.take(4).joinToString(", ") + if (extra.size > 4) "…" else "")

        var titleGuess: String? = o.s("title")?.trim()?.takeIf { it.isNotEmpty() }
        val bodyKey: String; val bodyVal: JV
        when (type) {
            "note" -> {
                val blocks = normBlocks(noteSource(o, c, at), c, "$at.blocks", 0)
                if (titleGuess == null) titleGuess = blocks.firstNotNullOfOrNull { b -> (b as? JObj)?.takeIf { it.s("kind") == "markdown" }?.s("text")?.lines()?.firstOrNull { l -> l.startsWith("#") }?.trimStart('#', ' ') }
                bodyKey = "blocks"; bodyVal = jarr(blocks)
            }
            "interview" -> { bodyKey = "questions"; bodyVal = jarr(normQuestions(o, c, at)) }
            "coding" -> { bodyKey = "problems"; bodyVal = jarr(normProblems(o, c, at)) }
            else -> { bodyKey = "nodes"; bodyVal = jarr(normNodes(o.a("nodes") ?: emptyList(), c, HashSet())) }
        }
        val title = titleGuess ?: run {
            c.fx.add("Generated missing titles")
            when (type) {
                "interview" -> Paths.name(folder).ifEmpty { "Interview" } + " questions"
                "coding" -> Paths.name(folder).ifEmpty { "Coding" } + " problems"
                else -> o.s("id")?.replace('-', ' ') ?: "Untitled"
            }
        }
        val givenId = o.s("id")?.trim()?.takeIf { it.isNotEmpty() }
        val prefix = when (type) { "interview" -> "interview-"; "coding" -> "coding-"; "roadmap" -> "roadmap-"; else -> "" }
        val baseId = givenId ?: run { c.fx.add("Generated missing ids"); prefix + Slug.of(if (type == "interview" || type == "coding") folder else title) }
        var id = baseId
        if (!c.usedIds.add(id)) { id = Slug.unique(baseId, c.usedIds); c.warn.add("$at.id: duplicate id \"$baseId\" in one import, renamed to \"$id\"") }

        val tags = strList(o.map["tags"])
        val temp = JObj(LinkedHashMap()).also { it.map[bodyKey] = bodyVal }
        val links = (strList(o.map["links"]) + LinkExtract.of(temp)).distinct()
        val root = JObj(LinkedHashMap())
        root.map["type"] = JStr(type); root.map["schemaVersion"] = JNum(version.toString())
        root.map["id"] = JStr(id); root.map["title"] = JStr(title); root.map["folder"] = JStr(folder)
        root.map["tags"] = jstrs(tags); root.map["links"] = jstrs(links); root.map[bodyKey] = bodyVal
        return VaultFile(id, type, title, folder, tags, links, JsonOut.write(root), SearchText.of(root))
    }

    private fun noteSource(o: JObj, c: Ctx, at: String): List<JV> {
        o.a("blocks")?.let { return it }
        val md = listOf("content", "body", "text", "markdown").firstNotNullOfOrNull { o.s(it) }
        if (md != null) { c.fx.add("Wrapped loose text into a Markdown block"); return listOf(jobj("kind" to jstr("markdown"), "text" to jstr(md))) }
        c.warn.add("$at: note has no content")
        return emptyList()
    }

    // ---------- note blocks ----------

    private val kindAlias = mapOf(
        "text" to "markdown", "md" to "markdown", "paragraph" to "markdown", "prose" to "markdown", "quote" to "markdown",
        "codeblock" to "code", "snippet" to "code", "img" to "image", "picture" to "image", "figure" to "image",
        "tip" to "callout", "warning" to "callout", "admonition" to "callout", "note" to "callout",
        "equation" to "math", "latex" to "math",
    )
    private val knownKinds = setOf("markdown", "explanation", "code", "image", "callout", "table", "link", "math", "stepper", "quiz", "tabs")

    private fun normBlocks(src: List<JV>, c: Ctx, path: String, depth: Int): List<JV> {
        var list = src
        if (list.size > Limits.MAX_BLOCKS) { c.warn.add("$path: more than ${Limits.MAX_BLOCKS} blocks, the rest were dropped"); list = list.take(Limits.MAX_BLOCKS) }
        val out = ArrayList<JV>()
        list.forEachIndexed { i, b ->
            val p = "$path[$i]"
            when (b) {
                is JStr -> { out.add(jobj("kind" to jstr("markdown"), "text" to jstr(b.s))); c.fx.add("Turned plain strings into Markdown blocks") }
                is JObj -> out.add(normBlock(b, c, p, depth))
                else -> c.warn.add("$p: skipped, a block must be an object")
            }
        }
        if (depth == 0) renumber(out, c)
        assignIds(out, c, path)
        return out
    }

    private fun renumber(blocks: List<JV>, c: Ctx) {
        val ex = blocks.mapNotNull { (it as? JObj)?.takeIf { b -> b.s("kind") == "explanation" } }
        val ns = ex.map { it.map["n"].intOrNull() }
        val ok = ns.all { it != null } && ns.zipWithNext().all { (a, b) -> a!! < b!! }
        if (!ok && ex.isNotEmpty()) { ex.forEachIndexed { i, b -> b.map["n"] = JNum((i + 1).toString()) }; c.fx.add("Numbered explanation blocks in order") }
    }

    /** Stateful blocks get a stable id: kept if given, else a content hash, so progress can be matched after re-import. */
    private fun assignIds(blocks: List<JV>, c: Ctx, path: String) {
        for ((i, b) in blocks.withIndex()) {
            val o = b as? JObj ?: continue
            val kind = o.s("kind") ?: continue
            if (kind !in stateful) continue
            val given = o.s("id")?.trim()?.takeIf { it.isNotEmpty() }
            val base = given ?: run { c.fx.add("Generated stable block ids"); kind + "-" + Fnv.hex(JsonOut.write(o)) }
            val id = Slug.unique(base, c.blockIds)
            if (given != null && id != given) c.warn.add("$path[$i].id: duplicate block id \"$given\", renamed to \"$id\"")
            val rest = LinkedHashMap(o.map); rest.remove("kind"); rest.remove("id")
            o.map.clear(); o.map["kind"] = JStr(kind); o.map["id"] = JStr(id); o.map.putAll(rest)
        }
    }

    private fun normBlock(b: JObj, c: Ctx, p: String, depth: Int): JV {
        var kind = b.s("kind")?.trim()?.lowercase()
        if (kind == null) {
            kind = when {
                b.map.containsKey("code") -> "code"
                b.map.containsKey("url") -> "image"
                b.map.containsKey("steps") -> "stepper"
                b.map.containsKey("questions") -> "quiz"
                b.map.containsKey("tabs") -> "tabs"
                b.map.containsKey("rows") -> "table"
                b.map.containsKey("latex") -> "math"
                else -> "markdown"
            }
            c.fx.add("Guessed missing block kinds")
        }
        val orig = kind
        kind = kindAlias[kind] ?: kind
        if (kind !in knownKinds) {
            c.warn.add("$p.kind: unknown kind \"$orig\" kept in storage, shown with a fallback")
            return JObj(LinkedHashMap(b.map).also { it["kind"] = JStr(orig) })
        }
        return when (kind) {
            "markdown" -> jobj("kind" to jstr("markdown"), "text" to jstr(b.s("text") ?: b.s("content") ?: b.s("markdown") ?: ""))
            "explanation" -> jobj("kind" to jstr("explanation"), "n" to b.map["n"]?.intOrNull()?.let { JNum(it.toString()) }, "title" to jstr(b.s("title") ?: ""), "text" to jstr(b.s("text") ?: b.s("content") ?: ""))
            "code" -> jobj("kind" to jstr("code"), "lang" to jstr((b.s("lang") ?: b.s("language") ?: "text").lowercase()), "caption" to jstr(b.s("caption") ?: ""), "code" to jstr(b.s("code") ?: b.s("text") ?: ""))
            "image" -> jobj("kind" to jstr("image"), "url" to jstr(b.s("url") ?: b.s("src") ?: ""), "caption" to jstr(b.s("caption") ?: b.s("alt") ?: ""))
            "math" -> jobj("kind" to jstr("math"), "latex" to jstr(b.s("latex") ?: b.s("tex") ?: b.s("text") ?: ""), "caption" to jstr(b.s("caption") ?: ""))
            "callout" -> {
                val t = (b.s("tone") ?: (if (orig == "warning") "warn" else if (orig == "tip") "tip" else "info")).lowercase()
                val tone = when { t.startsWith("warn") || t == "danger" || t == "caution" -> "warn"; t == "tip" || t == "success" || t == "hint" -> "tip"; else -> "info" }
                jobj("kind" to jstr("callout"), "tone" to jstr(tone), "text" to jstr(b.s("text") ?: b.s("content") ?: ""))
            }
            "table" -> {
                val rowsSrc = b.a("rows") ?: emptyList()
                val headers = (b.a("headers") ?: emptyList()).map { jstr(it.text() ?: "") }
                val width = maxOf(headers.size, rowsSrc.maxOfOrNull { ((it as? JArr)?.list?.size) ?: 1 } ?: 0)
                val rows = rowsSrc.map { r ->
                    val cells = ((r as? JArr)?.list ?: listOf(r)).map { jstr(it.text() ?: "") }
                    if (cells.size != width) c.fx.add("Padded uneven table rows")
                    jarr(cells + List(maxOf(0, width - cells.size)) { jstr("") })
                }
                jobj("kind" to jstr("table"), "headers" to jarr(headers + List(maxOf(0, width - headers.size)) { jstr("") }), "rows" to jarr(rows))
            }
            "link" -> jobj("kind" to jstr("link"), "target" to jstr(b.s("target") ?: b.s("id") ?: b.s("url") ?: ""), "label" to jstr(b.s("label") ?: b.s("title") ?: ""))
            "quiz" -> { validateQuiz(b, c, p); JObj(LinkedHashMap(b.map).also { it["kind"] = JStr("quiz") }) }
            "stepper" -> { validateStepper(b, c, p); JObj(LinkedHashMap(b.map).also { it["kind"] = JStr("stepper") }) }
            else -> normTabs(b, c, p, depth)
        }
    }

    private fun normTabs(b: JObj, c: Ctx, p: String, depth: Int): JV {
        val tabs = b.a("tabs")
        if (tabs == null) { c.warn.add("$p.tabs: missing tab list"); return JObj(LinkedHashMap(b.map).also { it["kind"] = JStr("tabs") }) }
        if (depth >= Limits.MAX_TAB_DEPTH) { c.warn.add("$p: tabs nested deeper than ${Limits.MAX_TAB_DEPTH}, left as written"); return JObj(LinkedHashMap(b.map).also { it["kind"] = JStr("tabs") }) }
        val outTabs = tabs.mapIndexedNotNull { i, t ->
            val to = t as? JObj ?: run { c.warn.add("$p.tabs[$i]: skipped, a tab must be an object"); return@mapIndexedNotNull null }
            jobj("label" to jstr(to.s("label") ?: to.s("title") ?: "Tab ${i + 1}"), "blocks" to jarr(normBlocks(to.a("blocks") ?: emptyList(), c, "$p.tabs[$i].blocks", depth + 1)))
        }
        val m = LinkedHashMap(b.map); m["kind"] = JStr("tabs"); m["tabs"] = jarr(outTabs)
        return JObj(m)
    }

    private fun validateQuiz(b: JObj, c: Ctx, p: String) {
        val qs = b.a("questions") ?: run { c.warn.add("$p.questions: missing"); return }
        qs.forEachIndexed { j, q ->
            val qo = q as? JObj ?: run { c.warn.add("$p.questions[$j]: must be an object"); return@forEachIndexed }
            val opts = qo.a("options") ?: emptyList()
            val ans = qo.map["answer"].intOrNull()
            if (opts.size < 2) c.warn.add("$p.questions[$j].options: needs at least 2 options")
            if (ans == null || ans !in opts.indices) c.warn.add("$p.questions[$j].answer: ${ans ?: "missing"} is not a zero-based option index (0..${opts.size - 1})")
        }
    }

    private fun validateStepper(b: JObj, c: Ctx, p: String) {
        val lines = (b.s("code") ?: "").split('\n').size
        val steps = b.a("steps") ?: run { c.warn.add("$p.steps: missing"); return }
        steps.forEachIndexed { j, s ->
            val so = s as? JObj ?: run { c.warn.add("$p.steps[$j]: must be an object"); return@forEachIndexed }
            val ln = so.a("lines")?.map { it.intOrNull() }
            if (ln == null || ln.size != 2 || ln[0] == null || ln[1] == null || ln[0]!! < 1 || ln[1]!! < ln[0]!! || ln[1]!! > lines)
                c.warn.add("$p.steps[$j].lines: expected [start, end], one-based and inclusive, within 1..$lines")
        }
    }

    // ---------- interview, coding, roadmap ----------

    private fun normQuestions(o: JObj, c: Ctx, at: String): List<JV> {
        val used = HashSet<String>()
        val out = ArrayList<JV>()
        (o.a("questions") ?: o.a("items") ?: emptyList()).forEachIndexed { idx, q ->
            val qo = if (q is JStr) jobj("q" to q) else q as? JObj ?: return@forEachIndexed
            val text = qo.s("q") ?: qo.s("question") ?: qo.s("title")
            if (text == null) { c.warn.add("$at.questions[$idx]: skipped, no question text"); return@forEachIndexed }
            val given = qo.s("id")?.trim()?.takeIf { it.isNotEmpty() }
            if (given == null) c.fx.add("Generated missing question ids")
            val id = Slug.unique(given ?: ("q-" + Slug.of(text, 40)), used)
            val pr = Regex("[Pp]\\s*([0-2])").find(qo.s("priority") ?: "")?.groupValues?.get(1)?.let { "P$it" } ?: "P1".also { c.fx.add("Set default priority P1") }
            val dp = Regex("[Ll]\\s*([1-3])").find(qo.s("depth") ?: "")?.groupValues?.get(1)?.let { "L$it" } ?: "L1".also { c.fx.add("Set default depth L1") }
            out.add(jobj("id" to jstr(id), "q" to jstr(text), "say" to jstr(qo.s("say") ?: ""), "know" to jstr(qo.s("know") ?: ""), "trap" to jstr(qo.s("trap") ?: ""),
                "priority" to jstr(pr), "depth" to jstr(dp), "links" to jstrs(strList(qo.map["links"]))))
        }
        return out
    }

    private fun normProblems(o: JObj, c: Ctx, at: String): List<JV> {
        val used = HashSet<String>()
        val out = ArrayList<JV>()
        (o.a("problems") ?: o.a("items") ?: emptyList()).forEachIndexed { idx, p ->
            val po = p as? JObj ?: return@forEachIndexed
            val title = po.s("title") ?: po.s("name")
            if (title == null) { c.warn.add("$at.problems[$idx]: skipped, no title"); return@forEachIndexed }
            val given = po.s("id")?.trim()?.takeIf { it.isNotEmpty() }
            if (given == null) c.fx.add("Generated missing problem ids")
            val id = Slug.unique(given ?: ("c-" + Slug.of(title, 40)), used)
            val d = (po.s("difficulty") ?: "").lowercase()
            val diff = when { d.startsWith("e") -> "Easy"; d.startsWith("h") -> "Hard"; d.startsWith("m") -> "Medium"; else -> "Medium".also { c.fx.add("Set default difficulty Medium") } }
            val sol = when (val sr = po.map["solution"]) {
                is JObj -> jobj("lang" to jstr((sr.s("lang") ?: "java").lowercase()), "code" to jstr(sr.s("code") ?: ""), "explanation" to jstr(sr.s("explanation") ?: ""))
                is JStr -> jobj("lang" to jstr("java"), "code" to jstr(sr.s), "explanation" to jstr(""))
                else -> jobj("lang" to jstr("java"), "code" to jstr(""), "explanation" to jstr(""))
            }
            out.add(jobj("id" to jstr(id), "title" to jstr(title), "difficulty" to jstr(diff), "statement" to jstr(po.s("statement") ?: ""), "hint" to jstr(po.s("hint") ?: ""), "solution" to sol, "links" to jstrs(strList(po.map["links"]))))
        }
        return out
    }

    private fun normNodes(src: List<JV>, c: Ctx, used: MutableSet<String>): List<JV> = src.mapNotNull { n ->
        val no = (n as? JObj) ?: (n as? JStr)?.let { jobj("title" to it) } ?: return@mapNotNull null
        val title = no.s("title") ?: no.s("name") ?: return@mapNotNull null
        val given = no.s("id")?.trim()?.takeIf { it.isNotEmpty() }
        if (given == null) c.fx.add("Generated missing node ids")
        val id = Slug.unique(given ?: Slug.of(title, 40), used)
        jobj("id" to jstr(id), "title" to jstr(title), "note" to no.s("note")?.let { jstr(it) }, "children" to jarr(normNodes(no.a("children") ?: emptyList(), c, used)))
    }
}

object Exporter {
    fun file(f: VaultFile): String = pretty(f.json)

    fun wrapper(files: List<VaultFile>, folders: Collection<FolderMeta>): String {
        val arr = files.mapNotNull { Lenient.parse(it.json, Fixes()).firstOrNull() }
        val fl = folders.map { jobj("id" to jstr(it.id), "path" to jstr(it.path), "color" to jstr(it.color)) as JV }
        val root = jobj("format" to jstr("studyapp-vault"), "schemaVersion" to JNum(Schema.VERSION.toString()), "folders" to jarr(fl), "files" to jarr(arr))
        return JsonOut.write(root, true)
    }

    fun folder(path: String, files: List<VaultFile>, folders: Collection<FolderMeta>): String =
        wrapper(files.filter { Paths.isUnder(it.folder, path) }, folders.filter { Paths.isUnder(it.path, path) })

    private fun pretty(json: String): String = Lenient.parse(json, Fixes()).firstOrNull()?.let { JsonOut.write(it, true) } ?: json
}
