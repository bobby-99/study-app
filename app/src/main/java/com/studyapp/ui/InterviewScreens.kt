package com.studyapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.core.*

private val statusNames = listOf("Not started", "Learning", "Confident")
private val problemNames = listOf("Todo", "Attempted", "Solved")

private fun priorityColor(p: String) = when (p) { "P0" -> C.Danger; "P1" -> C.Warn; else -> C.Dim }
private fun difficultyColor(d: String) = when (d) { "Easy" -> C.Done; "Hard" -> C.Danger; else -> C.Warn }
private fun statusColor(s: Int) = when (s) { 2 -> C.Done; 1 -> C.Warn; else -> C.Dim }

@Composable
fun InterviewScreen(vm: VaultViewModel) {
    val vault by vm.vault.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val path = vm.interviewPath
    val filter = vm.filter

    val colors = remember(folders) { folders.associate { it.path to it.color } }
    val itemFolders = remember(vault) { vault.questions.map { it.folder } + vault.problems.map { it.folder } }
    val explicit = remember(folders) { folders.map { it.path }.filter { Paths.isUnder(it, "Interview") } + InterviewLogic.defaultFolders }
    val subs = remember(path, itemFolders, explicit) { InterviewLogic.subfolders(path, itemFolders, explicit) }

    // With a filter on, show every match under this folder as one list. Otherwise browse one level at a time.
    val qs = remember(vault, filter, path, progress) {
        vault.questions.filter { if (filter.active) Paths.isUnder(it.folder, path) else it.folder == path }
            .filter { InterviewLogic.matches(it, progress[it.key] ?: Progress(), filter) }
    }
    val ps = remember(vault, filter, path, progress) {
        vault.problems.filter { if (filter.active) Paths.isUnder(it.folder, path) else it.folder == path }
            .filter { InterviewLogic.matches(it, progress[it.key] ?: Progress(), filter) }
    }
    val total = remember(vault, path, progress) { InterviewLogic.count(path, vault.questions, vault.problems, progress) }

    Column(Modifier.fillMaxSize()) {
        TopRow("Interview") {
            RoundBtn(Icons.Default.Search, "Search", { vm.push(Screen.SearchS) })
            RoundBtn(Icons.Default.Settings, "Settings", { vm.push(Screen.SettingsS) })
        }
        Breadcrumbs(null, path, colors) { vm.interviewPath = it.ifEmpty { "Interview" } }
        FilterBar(filter) { vm.filter = it }
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 140.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (total.total > 0) item(key = "summary") { Text("${total.total} items here · ${total.done} confident or solved", style = T.small, modifier = Modifier.padding(start = 4.dp)) }
            if (!filter.active) {
                items(subs, key = { "f-" + it.path }) { row ->
                    val c = InterviewLogic.count(row.path, vault.questions, vault.problems, progress)
                    Row(Modifier.fillMaxWidth().clip(R16).background(C.Card).tap({ vm.interviewPath = row.path }).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        FolderGlyph(folderTint(colors[row.path] ?: FolderColors.defaultFor(row.path, colors[Paths.parent(row.path)])))
                        Column(Modifier.weight(1f)) {
                            Text(row.name, style = T.row, maxLines = 1)
                            Text(if (c.total == 0) "Empty" else "${c.total} items · ${c.done} confident", style = T.small)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = C.Dim)
                    }
                }
            }
            items(qs, key = { "q-" + it.key }) { q -> QuestionRow(q, progress[q.key] ?: Progress()) { vm.push(Screen.QuestionS(q.key)) } }
            items(ps, key = { "p-" + it.key }) { p -> ProblemRow(p, progress[p.key] ?: Progress()) { vm.push(Screen.ProblemS(p.key)) } }
            if (vm.ready && qs.isEmpty() && ps.isEmpty() && (filter.active || subs.isEmpty())) item(key = "empty") {
                Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChatGlyph(C.Dim, 48.dp)
                    Text(if (filter.active) "Nothing matches these filters" else "No questions here yet", style = T.h3)
                    if (filter.active) GhostButton("Clear filters", { vm.filter = QFilter() }) else {
                        Text("Import interview or coding JSON. Settings has a prompt to give a chatbot.", style = T.small)
                        LitButton("Import JSON", { vm.resetImport(); vm.push(Screen.ImportS) })
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterBar(f: QFilter, onChange: (QFilter) -> Unit) {
    fun <T> Set<T>.flip(x: T) = if (x in this) this - x else this + x
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterToggle("P0 not confident", f.p0NotConfident) { onChange(f.copy(p0NotConfident = !f.p0NotConfident)) }
        FilterToggle("Starred", f.starredOnly) { onChange(f.copy(starredOnly = !f.starredOnly)) }
        listOf("P0", "P1", "P2").forEach { p -> FilterToggle(p, p in f.priorities) { onChange(f.copy(priorities = f.priorities.flip(p))) } }
        listOf("L1", "L2", "L3").forEach { d -> FilterToggle(d, d in f.depths) { onChange(f.copy(depths = f.depths.flip(d))) } }
        statusNames.forEachIndexed { i, n -> FilterToggle(n, i in f.statuses) { onChange(f.copy(statuses = f.statuses.flip(i))) } }
    }
}

@Composable
private fun StatusDot(status: Int, names: List<String>) {
    Chip(names[status.coerceIn(0, 2)], statusColor(status))
}

@Composable
private fun QuestionRow(q: QuestionItem, p: Progress, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).tap(onOpen).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(q.q, style = T.row.copy(lineHeight = 22.sp), maxLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip(q.priority, priorityColor(q.priority)); Chip(q.depth, C.Dim); StatusDot(p.status, statusNames)
            Spacer(Modifier.weight(1f))
            if (p.starred) Icon(Icons.Default.Star, "Starred", tint = C.Warn)
        }
    }
}

@Composable
private fun ProblemRow(x: ProblemItem, p: Progress, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).tap(onOpen).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(x.title, style = T.row, maxLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip(x.difficulty, difficultyColor(x.difficulty)); StatusDot(p.status, problemNames)
            Spacer(Modifier.weight(1f))
            if (p.starred) Icon(Icons.Default.Star, "Starred", tint = C.Warn)
        }
    }
}

/** Hidden until tapped, so you can try recalling first. */
@Composable
private fun Reveal(label: String, hint: String, ctx: LinkCtx, content: @Composable () -> Unit) {
    var open by rememberSaveable(label) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(R16).background(C.Card)) {
        Row(Modifier.fillMaxWidth().tap({ open = !open }).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(label, style = T.row); Text(hint, style = T.small) }
            Text(if (open) "Hide" else "Show", style = T.small.copy(color = C.Accent, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
        }
        if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { content() }
    }
}

@Composable
private fun ItemScaffold(vm: VaultViewModel, starred: Boolean, onStar: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundBtn(Icons.AutoMirrored.Filled.ArrowBack, "Back", { vm.pop() })
            Spacer(Modifier.weight(1f))
            RoundBtn(if (starred) Icons.Default.Star else Icons.Outlined.Star, if (starred) "Remove star" else "Star", onStar)
        }
        body()
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun linkCtx(vm: VaultViewModel, vault: Vault, ctx: android.content.Context): LinkCtx = LinkCtx(
    resolves = { vault.resolve(it) != null },
    onWiki = { t -> vault.resolve(t)?.let { vm.openTarget(it) } },
    onUrl = { u -> runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } },
)

@Composable
private fun RelatedSection(vm: VaultViewModel, vault: Vault, t: LinkTarget) {
    val out = remember(vault, t.key) { vault.outgoing(t) }
    val back = remember(vault, t.key) { vault.backlinks(t) }
    val all = remember(out, back) { (out + back).distinctBy { it.key } }
    val missing = remember(vault, t.key) { vault.missing(t) }
    if (all.isNotEmpty()) { SectionLabel("Related"); Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { RelatedRows(vault, all) { vm.openTarget(it) } } }
    if (missing.isNotEmpty()) Text("Missing links: " + missing.joinToString(", "), style = T.small.copy(color = C.Danger))
}

@Composable
fun QuestionScreen(vm: VaultViewModel, key: String) {
    val vault by vm.vault.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val files by vm.files.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val q = vault.question(key)
    if (q == null) { LaunchedEffect(vm.ready, files.size) { if (vm.ready) vm.pop() }; return }
    val p = progress[key] ?: Progress()
    val lc = linkCtx(vm, vault, ctx)
    ItemScaffold(vm, p.starred, { vm.toggleItemStar(key) }) {
        Text(q.folder.replace("/", "  ›  "), style = T.small)
        Text(q.q, style = T.h2.copy(lineHeight = 30.sp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Chip(q.priority, priorityColor(q.priority)); Chip(q.depth, C.Dim) }
        Text("Try answering out loud first, then reveal.", style = T.small)
        Reveal("Say", "The 30-second spoken answer", lc) { MarkdownView(q.say.ifBlank { "_Nothing written yet._" }, lc) }
        Reveal("Know", "Deeper details to stay safe", lc) { MarkdownView(q.know.ifBlank { "_Nothing written yet._" }, lc) }
        Reveal("Trap", "The follow-up they usually ask", lc) { MarkdownView(q.trap.ifBlank { "_Nothing written yet._" }, lc) }
        SectionLabel("How well do you know it")
        Segmented(statusNames, p.status, { vm.setStatus(key, it) })
        RelatedSection(vm, vault, QuestionT(q))
    }
}

@Composable
fun ProblemScreen(vm: VaultViewModel, key: String) {
    val vault by vm.vault.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val files by vm.files.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val x = vault.problem(key)
    if (x == null) { LaunchedEffect(vm.ready, files.size) { if (vm.ready) vm.pop() }; return }
    val p = progress[key] ?: Progress()
    val lc = linkCtx(vm, vault, ctx)
    ItemScaffold(vm, p.starred, { vm.toggleItemStar(key) }) {
        Text(x.folder.replace("/", "  ›  "), style = T.small)
        Text(x.title, style = T.h2)
        Chip(x.difficulty, difficultyColor(x.difficulty))
        MarkdownView(x.statement, lc)
        if (x.hint.isNotBlank()) Reveal("Hint", "A nudge, not the answer", lc) { MarkdownView(x.hint, lc) }
        Reveal("Solution", "Code and explanation", lc) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (x.code.isNotBlank()) CodeCard(x.lang, x.code, "")
                if (x.explanation.isNotBlank()) MarkdownView(x.explanation, lc)
            }
        }
        SectionLabel("Status")
        Segmented(problemNames, p.status, { vm.setStatus(key, it) })
        RelatedSection(vm, vault, ProblemT(x))
    }
}
