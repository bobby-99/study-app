import com.studyapp.core.*

var failed = 0
var passed = 0
fun check(name: String, cond: Boolean, detail: () -> String = { "" }) {
    if (cond) passed++ else { failed++; println("FAIL: $name ${detail()}") }
}

fun main() {
    // 1. messy ChatGPT-style output
    val messy = """
Here is your note!
```json
{
  // comment
  type: 'note',
  "id": "java-inheritance",
  "title": "Inheritance in Java",
  "folder": "Java\\OOP",
  "tags": "java, oop",
  "links": ["java-polymorphism",],
  "blocks": [
    {"kind":"markdown","text":"Line one
line two with [[Polymorphism]] link"},
    {"kind":"explanation","title":"Idea","text":"A child reuses a parent."}
    {"kind":"explanation","n":1,"title":"Detail","text":"He said "hello" to me, ok"},
    {"kind":"code","lang":"Java","code":"class A {}\nclass B extends A {}"},
    {"kind":"timeline","title":"Weird","text":"unknown kind"},
    {"kind":"stepper","title":"Run","code":"int x=1;","steps":[{"lines":[1,1],"title":"t","text":"x"}]},
    "just a string block",
  ],
  "extra": 1
}
```
Hope this helps
"""
    val r = Importer.importText(messy)
    check("messy: no errors", r.errors.isEmpty()) { r.errors.toString() }
    check("messy: one file", r.files.size == 1) { r.files.size.toString() }
    val f = r.files[0]
    check("messy: folder normalised", f.folder == "Java/OOP") { f.folder }
    check("messy: tags split", f.tags == listOf("java", "oop")) { f.tags.toString() }
    check("messy: wiki+links merged", f.links.containsAll(listOf("java-polymorphism", "Polymorphism"))) { f.links.toString() }
    val blocks = NoteParser.blocks(f)
    check("messy: 7 blocks", blocks.size == 7) { blocks.size.toString() + " " + blocks }
    check("messy: raw newline kept", (blocks[0] as MarkdownBlock).text.contains("one\nline two"))
    check("messy: explanations renumbered 1,2", blocks.filterIsInstance<ExplanationBlock>().map { it.n } == listOf(1, 2)) { blocks.filterIsInstance<ExplanationBlock>().map { it.n }.toString() }
    check("messy: stray quotes", (blocks[2] as ExplanationBlock).text == "He said \"hello\" to me, ok") { (blocks[2] as ExplanationBlock).text }
    check("messy: lang lowercased", (blocks[3] as CodeBlock).lang == "java")
    check("messy: unknown kind kept, not discarded", blocks[4] is UnknownBlock && (blocks[4] as UnknownBlock).kind == "timeline" && f.json.contains("\"timeline\""))
    check("messy: stepper becomes native block with stable id", blocks[5] is StepperBlock && (blocks[5] as StepperBlock).m.id.startsWith("stepper-") && f.json.contains("\"id\":\"stepper-"))
    check("messy: string -> markdown", (blocks[6] as MarkdownBlock).text == "just a string block")
    check("messy: report mentions fence", r.fixes.any { it.contains("code fence") }) { r.fixes.toString() }
    check("messy: report mentions trailing commas", r.fixes.any { it.contains("trailing commas") }) { r.fixes.toString() }
    check("messy: report mentions unknown fields", r.fixes.any { it.contains("unknown file fields") }) { r.fixes.toString() }

    // 2. truncated output is repaired instead of rejected
    val trunc = Importer.importText("""{"type":"note","title":"Cut off","blocks":[{"kind":"markdown","text":"half a note""")
    check("truncated: imports", trunc.files.size == 1 && trunc.errors.isEmpty()) { trunc.errors.toString() }
    check("truncated: text kept", trunc.files.firstOrNull()?.let { (NoteParser.blocks(it)[0] as MarkdownBlock).text } == "half a note")

    // 3. missing everything
    val bare = Importer.importText("""{"title":"No id or folder","content":"# Heading\nbody"}""")
    check("bare: id from title", bare.files[0].id == "no-id-or-folder") { bare.files[0].id }
    check("bare: default folder", bare.files[0].folder == "Imported")
    check("bare: wrapped markdown", NoteParser.blocks(bare.files[0]).size == 1)

    // 4. duplicate ids in one import
    val dup = Importer.importText("""[{"type":"note","id":"a","title":"A1"},{"type":"note","id":"a","title":"A2"}]""")
    check("dup: renamed", dup.files.map { it.id } == listOf("a", "a-2")) { dup.files.map { it.id }.toString() }

    // 5. interview, coding, roadmap
    val iv = Importer.importText("""{"type":"interview","folder":"Interview/Java","questions":[{"q":"super vs this?","say":"s","know":"k","trap":"t","priority":"p0","depth":"L2","links":["java-inheritance"]},{"question":"What is a JVM?"}]}""")
    check("interview: file", iv.files.size == 1 && iv.files[0].type == "interview") { iv.errors.toString() }
    check("interview: ids generated", iv.files[0].json.contains("q-super-vs-this"))
    check("interview: defaults", iv.files[0].json.contains("\"priority\":\"P1\""))
    check("interview: link collected", iv.files[0].links.contains("java-inheritance"))
    val cd = Importer.importText("""{"type":"coding","folder":"Interview/Coding/Arrays","problems":[{"title":"Two Sum","difficulty":"easy","statement":"s","solution":{"lang":"java","code":"x","explanation":"e"}}]}""")
    check("coding: normalised", cd.files[0].json.contains("\"difficulty\":\"Easy\"") && cd.files[0].json.contains("c-two-sum"))
    val rm = Importer.importText("""{"type":"roadmap","id":"backend","title":"Backend","nodes":[{"id":"java","title":"Java","note":"java-inheritance","children":[{"title":"OOP"}]}]}""")
    check("roadmap: stored", rm.files[0].type == "roadmap" && rm.files[0].json.contains("\"children\"") && rm.files[0].links.contains("java-inheritance"))

    // 6. garbage in
    val bad = Importer.importText("this is not json at all")
    check("garbage: friendly error", bad.files.isEmpty() && bad.errors.isNotEmpty())

    // 7. folders
    val files = listOf(
        Importer.importText("""{"type":"note","id":"n1","title":"One","folder":"Java/OOP"}""").files[0],
        Importer.importText("""{"type":"note","id":"n2","title":"Two","folder":"Java"}""").files[0],
        Importer.importText("""{"type":"note","id":"n3","title":"Three","folder":"SQL/Joins"}""").files[0],
    )
    val root = FolderTree.list("", files, listOf("Empty"))
    check("tree: root folders", root.folders.map { it.name } == listOf("Empty", "Java", "SQL")) { root.folders.map { it.name }.toString() }
    check("tree: counts", root.folders.first { it.name == "Java" }.count == 2)
    val java = FolderTree.list("Java", files, emptyList())
    check("tree: java children", java.folders.map { it.name } == listOf("OOP") && java.files.map { it.id } == listOf("n2"))
    val moved = FileOps.moveFolder(files, "Java", "Languages/Java")
    check("tree: move folder", moved.map { it.folder }.toSet() == setOf("Languages/Java/OOP", "Languages/Java")) { moved.map { it.folder }.toString() }
    check("tree: move updates json", moved[0].json.contains("Languages/Java/OOP"))
    check("paths: crumbs", Paths.crumbs("Java/OOP") == listOf("Java" to "Java", "OOP" to "Java/OOP"))
    check("paths: normalize", Paths.normalize(" Java > OOP \\ ") == "Java/OOP")

    // 8. links
    val a = Importer.importText("""{"type":"note","id":"a","title":"Alpha","blocks":[{"kind":"markdown","text":"see [[Beta]] and [[Ghost]]"}]}""").files[0]
    val b = Importer.importText("""{"type":"note","id":"b","title":"Beta"}""").files[0]
    val g = LinkGraph(listOf(a, b))
    check("links: resolve by title", g.resolve("beta")?.id == "b")
    check("links: resolve by id", g.resolve("a")?.id == "a")
    check("links: backlinks", g.backlinks("b").map { it.id } == listOf("a"))
    check("links: missing", g.missing(a) == listOf("Ghost"))

    check("links: code spans ignored", LinkExtract.wikiTargets("use `[[nope]]` and [[yes]]\n```\n[[no]]\n```") == listOf("yes"))

    // 9. markdown
    val md = Markdown.parse("# Title\n\nSome **bold** and *italic* and `code` and snake_case_name and [site](https://x.dev) and [[Beta|the beta]].\n\n- one\n- two\n  - nested\n1. first\n\n| A | B |\n|---|---|\n| 1 | 2 |\n\n```java\nint x = 1;\n```\n> quote\n\n---\n")
    check("md: heading", md[0] is HeadingMd && (md[0] as HeadingMd).level == 1)
    val para = (md[1] as ParaMd).c
    check("md: bold", para.any { it is BoldI })
    check("md: italic", para.any { it is ItalicI })
    check("md: code", para.any { it is CodeI })
    check("md: snake_case untouched", para.none { it is ItalicI && Markdown.plain(listOf(it)).contains("case") }) { para.toString() }
    check("md: link", para.any { it is LinkI && it.url == "https://x.dev" })
    check("md: wiki label", para.any { it is WikiI && it.target == "Beta" && it.label == "the beta" })
    val list = md.filterIsInstance<ListMd>()
    check("md: lists", list.size == 1 && list[0].items.size == 4 && list[0].items[2].level == 1 && list[0].items[3].ordered) { list.toString() }
    check("md: table", md.any { it is TableMd && it.headers.size == 2 && it.rows.size == 1 })
    check("md: code fence", md.any { it is CodeMd && it.lang == "java" && it.code == "int x = 1;" })
    check("md: quote", md.any { it is QuoteMd })
    check("md: rule", md.any { it is RuleMd })
    check("md: bare url", Markdown.inline("see https://a.io/x.").any { it is LinkI && it.url == "https://a.io/x" })

    // 10. highlighter
    val sp = Highlighter.spans("java", "public class A { // hi\n String s = \"x\"; int n = 42; }")
    check("hl: keyword", sp.any { it.type == Tok.KEYWORD })
    check("hl: comment/string/number", sp.any { it.type == Tok.COMMENT } && sp.any { it.type == Tok.STRING } && sp.any { it.type == Tok.NUMBER })
    check("hl: sql case-insensitive", Highlighter.spans("sql", "SELECT * FROM t").count { it.type == Tok.KEYWORD } == 2)
    check("hl: unknown lang plain", Highlighter.spans("brainfuck", "+++").isEmpty())

    // 11. export -> import round trip keeps ids and folders
    val out = Exporter.wrapper(listOf(f, iv.files[0]), listOf(FolderMeta("f-1", "Empty", "teal")))
    val back = Importer.importText(out)
    check("roundtrip: files", back.files.map { it.id } == listOf(f.id, iv.files[0].id)) { back.files.map { it.id }.toString() }
    check("roundtrip: folders", back.folders.map { it.path to it.color to it.id } == listOf(("Empty" to "teal") to "f-1") && back.files[0].folder == "Java/OOP") { back.folders.toString() }
    check("roundtrip: no fixes needed", back.fixes.isEmpty() && back.warnings.size <= 1) { back.fixes.toString() }
    check("roundtrip: single file export reimports", Importer.importText(Exporter.file(f)).files[0].id == f.id)

    // 12. search
    val hits = Search.query(listOf(a, b), "beta")
    check("search: title hit first", hits.first().file.id == "b" && hits.size == 2) { hits.map { it.file.id }.toString() }
    check("search: all words must match", Search.query(listOf(a, b), "beta zzz").isEmpty())

    // 13. blank note
    val bn = FileOps.blankNote("My New Note", "Java", setOf("my-new-note"))
    check("blank: unique id", bn.id == "my-new-note-2") { bn.id }
    check("blank: title edit", FileOps.withTitle(bn, "Renamed").json.contains("Renamed"))

    // 14. schema version, stable ids, validation paths, limits, safety, math
    val v = Importer.importText("""{"type":"note","schemaVersion":2,"id":"v","title":"V","blocks":[
      {"kind":"quiz","questions":[{"q":"a","options":["x","y"],"answer":5}]},
      {"kind":"stepper","code":"a\nb","steps":[{"lines":[1,9],"text":"t"}]},
      {"kind":"quiz","questions":[{"q":"a","options":["x","y"],"answer":0}]},
      {"kind":"tabs","tabs":[{"label":"A","blocks":[{"kind":"CodeBlock","code":"x","language":"Kotlin"},{"kind":"quiz","questions":[]}]}]}]}""")
    check("schema: newer version warned", v.warnings.any { it.contains("schemaVersion") && it.contains("version 2") }) { v.warnings.toString() }
    check("validate: quiz answer path", v.warnings.any { it.startsWith("files[0].blocks[0].questions[0].answer") }) { v.warnings.toString() }
    check("validate: stepper lines path", v.warnings.any { it.startsWith("files[0].blocks[1].steps[0].lines") && it.contains("1..2") })
    check("tabs: nested blocks normalised", v.files[0].json.contains("\"lang\":\"kotlin\""))
    val ids = Regex("\"id\":\"((quiz|stepper|tabs)-[^\"]+)\"").findAll(v.files[0].json).map { it.groupValues[1] }.toList()
    check("ids: unique stable ids incl. nested", ids.size == 5 && ids.toSet().size == 5) { ids.toString() }
    val v2 = Importer.importText("""{"type":"note","id":"v","title":"V","blocks":[{"kind":"quiz","questions":[{"q":"a","options":["x","y"],"answer":0}]}]}""")
    val v3 = Importer.importText("""{"type":"note","id":"v","title":"V","blocks":[{"kind":"markdown","text":"new first"},{"kind":"quiz","questions":[{"q":"a","options":["x","y"],"answer":0}]}]}""")
    val idOf = { r: ImportResult -> Regex("quiz-[0-9a-f]{8}").find(r.files[0].json)!!.value }
    check("ids: same content keeps id after reorder", idOf(v2) == idOf(v3))
    val deep = "[".repeat(200) + "]".repeat(200)
    val dr = Importer.importText(deep)
    check("limits: deep nesting is an error, not a crash", dr.errors.isNotEmpty() && dr.files.isEmpty()) { dr.errors.toString() }
    check("limits: huge input rejected", Importer.importText("x".repeat(Limits.MAX_INPUT + 1)).errors.isNotEmpty())
    check("safe: link schemes", Safe.link("javascript:alert(1)") == null && Safe.link("data:text/html,x") == null && Safe.link("https://a.io") == "https://a.io" && Safe.link("intent://x") == null && Safe.link("file:///etc/passwd") == null)
    check("safe: image sources", Safe.image("https://x.io/a.png") is RemoteImage && Safe.image("http://x.io/a.png") === BlockedImage && Safe.image("asset:fig-1.png") is LocalAsset && Safe.image("asset:../x") === BlockedImage && Safe.image("") === NoImage)
    check("paths: dotdot removed", Paths.normalize("../a/../b") == "a/b")
    check("math: readable", MathText.toReadable("x^2 + \\frac{a}{b} \\le \\sqrt{n} + \\alpha_1") == "x² + a/b ≤ √(n) + α₁") { MathText.toReadable("x^2 + \\frac{a}{b} \\le \\sqrt{n} + \\alpha_1") }
    check("math: unsupported kept readable", MathText.toReadable("\\weird{z}^{k+1}") == "weird z^(k+1)" || MathText.toReadable("\\weird{z}^{k+1}").contains("weird")) { MathText.toReadable("\\weird{z}^{k+1}") }
    val mm = Markdown.parse("Cost is \$5 and \$10 but \$x^2\$ is math.\n\n\$\$\nE = mc^2\n\$\$\n\n\$\$a+b\$\$")
    val pi = (mm[0] as ParaMd).c
    check("md: currency not math", pi.count { it is MathI } == 1 && pi.filterIsInstance<MathI>()[0].latex == "x^2") { pi.toString() }
    check("md: display math", mm.filterIsInstance<MathMd>().map { it.latex } == listOf("E = mc^2", "a+b")) { mm.toString() }
    val cp = CorrectionPrompt.build(listOf("files[0]: skipped"), listOf("files[0].blocks[1].kind: unknown"))
    check("correction prompt", cp.contains("schemaVersion 1") && cp.contains("files[0].blocks[1].kind"))
    val env = Importer.importText("""{"schemaVersion":1,"batch":[{"type":"note","id":"b1","title":"B1"},{"type":"note","id":"b2","title":"B2"}],"folders":["X",{"path":"Y/Z","color":"rose","id":"f9"}]}""")
    check("batch envelope", env.files.size == 2 && env.folders.map { it.path } == listOf("X", "Y/Z") && env.folders[1].color == "rose" && env.folders[1].id == "f9") { env.folders.toString() }
    val mb = Importer.importText("""{"type":"note","id":"m","blocks":[{"kind":"math","latex":"a^2+b^2=c^2"},{"kind":"equation","tex":"x"}]}""")
    check("math block + alias", NoteParser.blocks(mb.files[0]).all { it is MathBlock })

    // 15. phase 2: interview, coding, interactive blocks, cross-type links
    val ivf = Importer.importText("""{"type":"interview","folder":"Interview/Java","questions":[
      {"id":"q-super","q":"Difference between super and this?","say":"s","know":"k","trap":"t","priority":"P0","depth":"L1","links":["java-inheritance"]},
      {"id":"q-gc","q":"How does GC work?","priority":"P1","depth":"L3"},
      {"id":"q-jvm","q":"What is the JVM?","priority":"P0","depth":"L2"}]}""").files[0]
    val sqlf = Importer.importText("""{"type":"interview","folder":"Interview/SQL","questions":[{"id":"q-join","q":"INNER vs LEFT join?","priority":"P2"}]}""").files[0]
    val cf = Importer.importText("""{"type":"coding","folder":"Interview/Coding/Arrays","problems":[{"id":"c-two","title":"Two Sum","difficulty":"Easy","statement":"s","hint":"h","solution":{"lang":"java","code":"x","explanation":"e"},"links":["q-super"]}]}""").files[0]
    val noteInh = Importer.importText("""{"type":"note","id":"java-inheritance","title":"Inheritance in Java","blocks":[{"kind":"markdown","text":"See [[q-super]] and [[Two Sum]] and [[Ghost]]"}]}""").files[0]
    val vault = Vault(listOf(ivf, sqlf, cf, noteInh))
    check("items: questions parsed", vault.questions.size == 4 && vault.questions[0].key == "${ivf.id}#q-super") { vault.questions.map { it.key }.toString() }
    check("items: problem parsed", vault.problems.single().difficulty == "Easy" && vault.problems.single().code == "x")
    check("items: only matching types", Items.questions(cf).isEmpty() && Items.problems(ivf).isEmpty())
    val prog = mapOf(vault.questions[0].key to Progress(2, false), vault.questions[2].key to Progress(1, true))
    val p0 = QFilter(p0NotConfident = true)
    check("filter: P0 not confident", vault.questions.filter { InterviewLogic.matches(it, prog[it.key] ?: Progress(), p0) }.map { it.id } == listOf("q-jvm")) // q-super is confident
    check("filter: starred", vault.questions.filter { InterviewLogic.matches(it, prog[it.key] ?: Progress(), QFilter(starredOnly = true)) }.map { it.id } == listOf("q-jvm"))
    check("filter: priority+depth", vault.questions.filter { InterviewLogic.matches(it, Progress(), QFilter(priorities = setOf("P0"), depths = setOf("L2"))) }.map { it.id } == listOf("q-jvm"))
    check("filter: problems hidden by priority filter", !InterviewLogic.matches(vault.problems[0], Progress(), QFilter(priorities = setOf("P0"))) && InterviewLogic.matches(vault.problems[0], Progress(2), QFilter(statuses = setOf(2))))
    val cnt = InterviewLogic.count("Interview", vault.questions, vault.problems, prog)
    check("counts: folder totals", cnt.total == 5 && cnt.done == 1) { cnt.toString() }
    val javaCnt = InterviewLogic.count("Interview/Java", vault.questions, vault.problems, prog)
    check("counts: sub folder", javaCnt.total == 3 && javaCnt.done == 1)
    val subs = InterviewLogic.subfolders("Interview", (vault.questions.map { it.folder } + vault.problems.map { it.folder }), InterviewLogic.defaultFolders)
    check("subfolders: defaults merged", subs.map { it.name } == listOf("Coding", "Java", "Spring Boot", "SQL") && subs.first { it.name == "Coding" }.count == 1 && subs.first { it.name == "Spring Boot" }.count == 0) { subs.toString() }
    check("resolve: question by id, problem by title", vault.resolve("q-super") is QuestionT && vault.resolve("two sum") is ProblemT && vault.resolve("Inheritance in Java") is NoteT)
    check("resolve: question by text", vault.resolve("how does gc work?") is QuestionT)
    check("resolve: missing", vault.resolve("Ghost") == null && vault.missing(NoteT(noteInh)) == listOf("Ghost"))
    val qSuper = QuestionT(vault.questions[0])
    check("backlinks: question has note and problem", vault.backlinks(qSuper).map { it.key }.toSet() == setOf("n:java-inheritance", "p:${cf.id}#c-two")) { vault.backlinks(qSuper).map { it.key }.toString() }
    check("backlinks: note has question", vault.backlinks(NoteT(noteInh)).map { it.key } == listOf("q:${ivf.id}#q-super"))
    check("outgoing: question to note", vault.outgoing(qSuper).map { it.key } == listOf("n:java-inheritance"))
    check("search: across types", vault.search("join").map { it.target.key } == listOf("q:${sqlf.id}#q-join") && vault.search("two").any { it.target is ProblemT } && vault.search("inheritance").any { it.target is NoteT })
    val st = Interactive.stepper(Lenient.parse("""{"kind":"stepper","code":"a\nb\nc","steps":[{"lines":[2,99],"title":"t","text":"x"},{"lines":[0,1],"text":"y"},{"text":"z"}]}""", Fixes())[0] as JObj)!!
    check("stepper: lines clamped", st.steps[0].from == 2 && st.steps[0].to == 3 && st.steps[1].from == 1 && st.steps[1].to == 1 && st.steps[2].from == 0)
    check("stepper: needs steps and code", Interactive.stepper(JObj(LinkedHashMap())) == null)
    val qz = Interactive.quiz(Lenient.parse("""{"kind":"quiz","questions":[{"q":"a","options":["x","y"],"answer":1,"why":"w"},{"q":"b","options":["x","y"],"answer":9},{"q":"c","options":["only"]}]}""", Fixes())[0] as JObj)!!
    check("quiz: invalid answer unscored, 1-option dropped", qz.questions.size == 2 && qz.questions[1].answer == -1)
    check("quiz: score ignores unscored", Interactive.score(qz, mapOf(0 to 1, 1 to 0)) == (1 to 1) && Interactive.score(qz, mapOf(0 to 0)) == (0 to 1))
    val tb = Importer.importText("""{"type":"note","id":"t","blocks":[{"kind":"tabs","tabs":[{"label":"Java","blocks":[{"kind":"code","lang":"java","code":"x"}]},{"label":"Kotlin","blocks":[{"kind":"markdown","text":"hi"}]}]}]}""").files[0]
    val tbb = NoteParser.blocks(tb)[0] as TabsBlock
    check("tabs: native with nested blocks", tbb.m.tabs.map { it.label } == listOf("Java", "Kotlin") && tbb.m.tabs[0].blocks[0] is CodeBlock && tbb.m.id.startsWith("tabs-"))
    check("fallback: broken stepper still shows", NoteParser.block(Lenient.parse("""{"kind":"stepper","title":"x"}""", Fixes())[0] as JObj) is UnknownBlock)

    check("colors: inherit parent", FolderColors.defaultFor("A/B", "rose") == "rose")
    check("colors: stable pick", FolderColors.defaultFor("Java", null) == FolderColors.defaultFor("Java", null) && FolderColors.valid(FolderColors.defaultFor("Java", null)))
    check("colors: invalid parent ignored", FolderColors.valid(FolderColors.defaultFor("X", "puce")))
    check("fileops: withId", FileOps.withId(bn, "zzz").json.contains("\"id\":\"zzz\""))
    println("passed=$passed failed=$failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
