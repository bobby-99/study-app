package com.studyapp.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.core.*

@Composable
private fun tfColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = C.Accent, unfocusedBorderColor = C.SurfaceHi, focusedTextColor = C.Text, unfocusedTextColor = C.Text,
    cursorColor = C.Accent, focusedContainerColor = C.Card, unfocusedContainerColor = C.Card, focusedLabelColor = C.Accent, unfocusedLabelColor = C.Dim,
    focusedPlaceholderColor = C.Dim, unfocusedPlaceholderColor = C.Dim,
)

// ------------------------------------------------------------------ note viewer

@Composable
fun RelatedRows(vault: Vault, items: List<LinkTarget>, onOpen: (LinkTarget) -> Unit) {
    items.forEach { b ->
        Row(Modifier.fillMaxWidth().clip(R16).background(C.Card).tap({ onOpen(b) }).padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (b is NoteT) DocGlyph(C.Accent) else ChatGlyph(C.Accent)
            Column(Modifier.weight(1f)) { Text(b.title, style = T.row, maxLines = 2); Text(kindLabel(b) + " · " + b.folder.ifEmpty { "Notes" }, style = T.small) }
        }
    }
}

@Composable
fun NoteScreen(vm: VaultViewModel, id: String) {
    val files by vm.files.collectAsStateWithLifecycle()
    val vault by vm.vault.collectAsStateWithLifecycle()
    val starred by vm.starred.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val f = vault.note(id)
    if (f == null) { LaunchedEffect(vm.ready, files.size) { if (vm.ready) vm.pop() }; return }

    var missing by remember { mutableStateOf<String?>(null) }
    val blocks = remember(f.json) { NoteParser.blocks(f) }
    val bctx = remember(vault, vm.loadImages, f.id) {
        val links = LinkCtx(
            resolves = { vault.resolve(it) != null },
            onWiki = { t -> val r = vault.resolve(t); if (r != null) vm.openTarget(r) else missing = t },
            onUrl = { u -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
        )
        BlockCtx(links, vm.loadImages, { vault.resolve(it) }, { vm.openTarget(it) }, { missing = it })
    }
    val backlinks = remember(vault, f.id) { vault.backlinks(NoteT(f)) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 64.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundBtn(Icons.AutoMirrored.Filled.ArrowBack, "Back", { vm.pop() })
                Spacer(Modifier.weight(1f))
                RoundBtn(if (f.id in starred) Icons.Default.Star else Icons.Outlined.Star, if (f.id in starred) "Remove star" else "Star", { vm.toggleStar(f.id) })
                RoundBtn(Icons.Default.Share, "Export", { shareJson(ctx, f.id + ".json", vm.exportFile(f)) })
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(f.title, style = T.title.copy(lineHeight = 34.sp))
                Text(f.folder.ifEmpty { "Notes" }.replace("/", "  ›  "), style = T.small)
                if (f.tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { f.tags.take(5).forEach { Chip("#$it") } }
            }
        }
        items(blocks.size, key = { it }) { BlockView(blocks[it], bctx) }
        if (backlinks.isNotEmpty()) {
            item { SectionLabel("Backlinks", Modifier.padding(top = 12.dp)) }
            item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { RelatedRows(vault, backlinks) { vm.openTarget(it) } } }
        }
    }
    missing?.let { t ->
        AlertDialog(
            onDismissRequest = { missing = null }, containerColor = C.Surface,
            title = { Text("Not found", style = T.h3) },
            text = { Text("“$t” doesn't exist yet. Create a note with that title in ${f.folder.ifEmpty { "Notes" }}?", style = T.body.copy(fontSize = 15.sp)) },
            confirmButton = { TextButton({ vm.createNote(t, f.folder); missing = null }) { Text("Create", color = C.Accent) } },
            dismissButton = { TextButton({ missing = null }) { Text("Cancel", color = C.Dim) } },
        )
    }
}

// ------------------------------------------------------------------ search (notes, questions and problems together)

@Composable
fun SearchScreen(vm: VaultViewModel) {
    val vault by vm.vault.collectAsStateWithLifecycle()
    val recents by vm.recents.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    val hits = remember(q, vault) { vault.search(q) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.padding(20.dp, 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundBtn(Icons.AutoMirrored.Filled.ArrowBack, "Back", { vm.pop() })
            OutlinedTextField(q, { q = it }, Modifier.weight(1f).focusRequester(focus), singleLine = true, placeholder = { Text("Search notes, questions, problems") }, shape = Pill, colors = tfColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        }
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (q.isBlank()) {
                val rec = recents.mapNotNull { id -> vault.note(id) }.take(8).map { NoteT(it) }
                if (rec.isNotEmpty()) item { SectionLabel("Recent") }
                items(rec, key = { "r-" + it.key }) { SearchRow(it, null) { vm.openTarget(it) } }
            } else {
                if (hits.isEmpty()) item { Text("No results", style = T.small, modifier = Modifier.padding(top = 24.dp)) }
                val groups = hits.groupBy { it.target.folder.ifEmpty { "Notes" } }
                groups.forEach { (folder, list) ->
                    item(key = "g-$folder") { SectionLabel(folder.replace("/", " › ")) }
                    items(list, key = { "h-" + it.target.key }) { h -> SearchRow(h.target, snippet(vault.bodyOf(h.target), q)) { vm.openTarget(h.target) } }
                }
            }
        }
    }
}

private fun snippet(text: String, q: String): String {
    val w = q.lowercase().split(Regex("\\s+")).firstOrNull { it.isNotEmpty() } ?: return ""
    val i = text.lowercase().indexOf(w)
    if (i < 0) return ""
    val s = maxOf(0, i - 30); val e = minOf(text.length, i + w.length + 60)
    return (if (s > 0) "…" else "") + text.substring(s, e) + (if (e < text.length) "…" else "")
}

@Composable
private fun SearchRow(t: LinkTarget, snip: String?, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).tap(onOpen).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(kindLabel(t), if (t is NoteT) C.Accent else C.Warn)
            Text(t.title, style = T.row, maxLines = 2, modifier = Modifier.weight(1f))
        }
        if (!snip.isNullOrBlank()) Text(snip, style = T.small, maxLines = 2)
    }
}

// ------------------------------------------------------------------ import

@Composable
fun ImportScreen(vm: VaultViewModel) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    val state = vm.importUi
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()?.let { text = it; vm.preview(it) } ?: vm.toast("Could not read that file")
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundBtn(Icons.AutoMirrored.Filled.ArrowBack, "Back", { vm.resetImport(); vm.pop() })
            Text("Import JSON", style = T.title)
        }
        when (state) {
            ImportUi.Idle, ImportUi.Working -> {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().height(260.dp), placeholder = { Text("Paste JSON here. Code fences and small mistakes are fixed for you.") },
                    textStyle = T.body.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp), shape = R16, colors = tfColors())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("Pick file", { picker.launch(arrayOf("application/json", "text/plain", "*/*")) }, Modifier.weight(1f))
                    LitButton(if (state == ImportUi.Working) "Reading…" else "Preview", { vm.preview(text) }, Modifier.weight(1f), enabled = text.isNotBlank() && state != ImportUi.Working)
                }
            }
            is ImportUi.Preview -> PreviewView(vm, state)
            is ImportUi.Done -> {
                Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Imported", style = T.h2)
                    Text("${state.summary.added} new, ${state.summary.updated} updated" + if (state.summary.renamed > 0) ", ${state.summary.renamed} got a new id" else "", style = T.body)
                    Text("Your stars, recents and folder colours were left as they were.", style = T.small)
                }
                LitButton("Open Notes", { vm.resetImport(); vm.pop() }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PreviewView(vm: VaultViewModel, p: ImportUi.Preview) {
    val ctx = LocalContext.current
    val r = p.result
    val n = r.files.size
    Text(if (n == 0) "Nothing to import" else "$n file(s) ready. Nothing is saved until you confirm.", style = T.body)
    p.rows.forEach { row ->
        Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(row.status, when (row.status) { "New" -> C.Done; "Update" -> C.Accent; else -> C.Warn })
                Text(row.file.title, style = T.row, maxLines = 1, modifier = Modifier.weight(1f))
            }
            Text(row.note, style = T.small)
        }
    }
    Report("Errors", r.errors, C.Danger)
    Report("Warnings", r.warnings, C.Warn)
    Report("Auto-fixed", r.fixes, C.Done)
    if (r.errors.isNotEmpty() || r.warnings.isNotEmpty()) {
        GhostButton("Copy correction prompt for the chatbot", { copyText(ctx, "correction", CorrectionPrompt.build(r.errors, r.warnings)); vm.toast("Copied") }, Modifier.fillMaxWidth())
    }
    LitButton("Import $n file(s)", { vm.confirmImport() }, Modifier.fillMaxWidth(), enabled = n > 0)
    GhostButton("Back", { vm.resetImport() }, Modifier.fillMaxWidth())
}

@Composable
private fun Report(title: String, items: List<String>, tint: Color) {
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth().clip(R16).background(tint.copy(alpha = 0.08f)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title.uppercase() + " · ${items.size}", style = T.label.copy(color = tint))
        items.forEach { Text("• $it", style = T.small.copy(color = C.Text, fontSize = 13.sp)) }
    }
}

// ------------------------------------------------------------------ settings

@Composable
fun SettingsScreen(vm: VaultViewModel) {
    val ctx = LocalContext.current
    val files by vm.files.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundBtn(Icons.AutoMirrored.Filled.ArrowBack, "Back", { vm.pop() })
            Text("Settings", style = T.title)
        }
        SectionLabel("Data")
        SettingRow("Import JSON", "Paste or pick a file") { vm.resetImport(); vm.push(Screen.ImportS) }
        SettingRow("Export everything", "JSON with folders and folder colours") { shareJson(ctx, "study-vault-backup.json", vm.exportAll()) }
        SettingRow("Load sample vault", "5 example notes. Optional, never added automatically") { vm.loadSample() }
        SectionLabel("Images")
        Row(Modifier.fillMaxWidth().clip(R16).background(C.Card).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Load online images", style = T.row)
                Text("Off = only images already saved on this phone", style = T.small)
            }
            Switch(vm.loadImages, { vm.updateLoadImages(it) }, colors = SwitchDefaults.colors(checkedTrackColor = C.Accent, checkedThumbColor = Color.White, uncheckedTrackColor = C.SurfaceHi, uncheckedThumbColor = C.Dim, uncheckedBorderColor = Color.Transparent))
        }
        SectionLabel("Ask a chatbot for notes")
        SettingRow("Copy prompt: simple notes", "Default. Short, clean Markdown") { copyText(ctx, "prompt", vm.asset("prompt_simple.txt")); vm.toast("Prompt copied") }
        SettingRow("Copy prompt: detailed lesson", "Explanations, code, stepper, quiz and tabs") { copyText(ctx, "prompt", vm.asset("prompt_lesson.txt")); vm.toast("Prompt copied") }
        SettingRow("Copy prompt: interview questions", "Say, Know and Trap answers by priority") { copyText(ctx, "prompt", vm.asset("prompt_interview.txt")); vm.toast("Prompt copied") }
        SettingRow("Copy prompt: coding problems", "Statement, hint and solution") { copyText(ctx, "prompt", vm.asset("prompt_coding.txt")); vm.toast("Prompt copied") }
        SectionLabel("About")
        Text("Study Vault · phase 2 · schema ${Schema.VERSION}\n${files.size} file(s) · ${folders.size} folder(s) · stored only on this device", style = T.small, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun SettingRow(title: String, sub: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).tap(onClick).padding(16.dp)) {
        Text(title, style = T.row); Text(sub, style = T.small)
    }
}

