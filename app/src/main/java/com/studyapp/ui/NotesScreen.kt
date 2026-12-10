package com.studyapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.core.*

private sealed interface Menu {
    data class Folder(val row: FolderRow) : Menu
    data class File(val f: VaultFile) : Menu
    data object Plus : Menu
}
private sealed interface Prompt {
    data object NewFolder : Prompt
    data object NewNote : Prompt
    data class RenameFile(val f: VaultFile) : Prompt
    data class MoveFile(val f: VaultFile) : Prompt
    data class RenameFolder(val path: String) : Prompt
    data class MoveFolder(val path: String) : Prompt
}
private sealed interface Confirm {
    data class DeleteFile(val f: VaultFile) : Confirm
    data class DeleteFolder(val row: FolderRow) : Confirm
}

@Composable
fun NotesScreen(vm: VaultViewModel) {
    val ctx = LocalContext.current
    val files by vm.files.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val starred by vm.starred.collectAsStateWithLifecycle()
    val recents by vm.recents.collectAsStateWithLifecycle()
    val path = vm.notesPath

    val notes = remember(files) { files.filter { it.type == "note" } }
    // Interview/coding/roadmap folders hold no notes, so keep them out of the Notes browser.
    val shownFolders = remember(files, folders) {
        folders.filter { f -> notes.any { Paths.isUnder(it.folder, f.path) } || files.none { it.type != "note" && Paths.isUnder(it.folder, f.path) } }
    }
    val colors = remember(folders) { folders.associate { it.path to it.color } }
    val listing = remember(notes, shownFolders, path) { FolderTree.list(path, notes, shownFolders.map { it.path }) }

    var menu by remember { mutableStateOf<Menu?>(null) }
    var prompt by remember { mutableStateOf<Prompt?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopRow("Notes") {
                RoundBtn(Icons.Default.Search, "Search", { vm.push(Screen.SearchS) })
                RoundBtn(Icons.Default.Settings, "Settings", { vm.push(Screen.SettingsS) })
            }
            Breadcrumbs("Notes", path, colors) { vm.notesPath = it }
            val recentNotes = remember(recents, notes) { recents.mapNotNull { id -> notes.firstOrNull { it.id == id } }.take(3) }
            LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 180.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (path.isEmpty() && recentNotes.isNotEmpty()) {
                    item(key = "recent-label") { SectionLabel("Recent") }
                    items(recentNotes, key = { "recent-" + it.id }) { f -> FileRow(f, f.id in starred, { vm.openNote(f.id) }, { menu = Menu.File(f) }) }
                    item(key = "all-label") { SectionLabel("All notes") }
                }
                items(listing.folders, key = { "folder-" + it.path }) { row ->
                    FolderRowView(row, colors[row.path] ?: "slate", { vm.notesPath = row.path }, { menu = Menu.Folder(row) })
                }
                items(listing.files, key = { "file-" + it.id }) { f -> FileRow(f, f.id in starred, { vm.openNote(f.id) }, { menu = Menu.File(f) }) }
                if (vm.ready && listing.folders.isEmpty() && listing.files.isEmpty()) item(key = "empty") { EmptyState(vm, path.isEmpty() && files.isEmpty(), { prompt = Prompt.NewFolder }) }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 20.dp, bottom = 100.dp)) {
            RoundBtn(Icons.Default.Add, "Add", { menu = Menu.Plus }, lit = true)
        }
    }

    menu?.let { m ->
        when (m) {
            Menu.Plus -> ActionSheet("Add", listOf(
                SheetAction("New folder") { prompt = Prompt.NewFolder },
                SheetAction("New note") { prompt = Prompt.NewNote },
                SheetAction("Import JSON") { vm.resetImport(); vm.push(Screen.ImportS) },
            ), { menu = null })
            is Menu.Folder -> ActionSheet(m.row.name, listOf(
                SheetAction("Rename") { prompt = Prompt.RenameFolder(m.row.path) },
                SheetAction("Move") { prompt = Prompt.MoveFolder(m.row.path) },
                SheetAction("Export folder") { shareJson(ctx, m.row.name + ".json", vm.exportFolder(m.row.path)) },
                SheetAction("Delete", danger = true) { confirm = Confirm.DeleteFolder(m.row) },
            ), { menu = null }) { ColorPalette(colors[m.row.path] ?: "slate") { vm.setFolderColor(m.row.path, it) } }
            is Menu.File -> ActionSheet(m.f.title, listOf(
                SheetAction("Open") { vm.openNote(m.f.id) },
                SheetAction(if (m.f.id in starred) "Remove star" else "Star") { vm.toggleStar(m.f.id) },
                SheetAction("Rename") { prompt = Prompt.RenameFile(m.f) },
                SheetAction("Move") { prompt = Prompt.MoveFile(m.f) },
                SheetAction("Export") { shareJson(ctx, m.f.id + ".json", vm.exportFile(m.f)) },
                SheetAction("Delete", danger = true) { confirm = Confirm.DeleteFile(m.f) },
            ), { menu = null })
        }
    }

    prompt?.let { p ->
        val done = { prompt = null }
        when (p) {
            Prompt.NewFolder -> TextPrompt("New folder", "", "Create", "Name (use / for subfolders)", { vm.createFolder(Paths.join(path, it)); done() }, done)
            Prompt.NewNote -> TextPrompt("New note", "", "Create", "Title", { vm.createNote(it, path); done() }, done)
            is Prompt.RenameFile -> TextPrompt("Rename note", p.f.title, "Rename", "Title", { vm.renameFile(p.f, it); done() }, done)
            is Prompt.MoveFile -> TextPrompt("Move note", p.f.folder, "Move", "Folder path, e.g. Java/OOP", { vm.moveFile(p.f, it); done() }, done)
            is Prompt.RenameFolder -> TextPrompt("Rename folder", Paths.name(p.path), "Rename", "Name", { vm.moveFolder(p.path, Paths.join(Paths.parent(p.path), it)); done() }, done)
            is Prompt.MoveFolder -> TextPrompt("Move folder", Paths.parent(p.path), "Move", "Parent folder path (empty = top level)", { vm.moveFolder(p.path, Paths.join(it, Paths.name(p.path))); done() }, done)
        }
    }
    confirm?.let { c ->
        when (c) {
            is Confirm.DeleteFile -> ConfirmDialog("Delete note?", "“${c.f.title}” will be removed from this device.", "Delete", { vm.deleteFile(c.f) }, { confirm = null })
            is Confirm.DeleteFolder -> ConfirmDialog("Delete folder?", "“${c.row.name}” and the ${c.row.count} note(s) inside it will be removed from this device.", "Delete", { vm.deleteFolder(c.row.path) }, { confirm = null })
        }
    }
}

@Composable
fun Breadcrumbs(root: String?, path: String, colors: Map<String, String>, onGo: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        val crumbs = Paths.crumbs(path)
        if (root != null) Text(root, style = T.small.copy(color = if (crumbs.isEmpty()) C.Text else C.Accent), modifier = Modifier.tap({ onGo("") }).padding(vertical = 14.dp, horizontal = 4.dp))
        crumbs.forEachIndexed { i, (name, p) ->
            if (root != null || i > 0) Text("›", style = T.small, modifier = Modifier.padding(horizontal = 2.dp))
            Box(Modifier.size(8.dp).clip(CircleShape).background(folderTint(colors[p] ?: "slate")))
            Text(name, style = T.small.copy(color = if (i == crumbs.lastIndex) C.Text else C.Accent), modifier = Modifier.tap({ onGo(p) }).padding(vertical = 14.dp, horizontal = 6.dp))
        }
    }
}

@Composable
private fun FolderRowView(row: FolderRow, color: String, onOpen: () -> Unit, onMenu: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(R16).background(C.Card).tap(onOpen, onMenu).padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        FolderGlyph(folderTint(color))
        Text(row.name, style = T.row, modifier = Modifier.weight(1f), maxLines = 1)
        Text("${row.count}", style = T.small)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = C.Dim)
    }
}

@Composable
private fun FileRow(f: VaultFile, starred: Boolean, onOpen: () -> Unit, onMenu: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(R16).background(C.Card).tap(onOpen, onMenu).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        DocGlyph()
        Column(Modifier.weight(1f)) {
            Text(f.title, style = T.row, maxLines = 2)
            if (f.tags.isNotEmpty()) Text(f.tags.joinToString("  ") { "#$it" }, style = T.small, maxLines = 1)
        }
        if (starred) Icon(Icons.Default.Star, "Starred", tint = C.Warn)
    }
}

@Composable
private fun EmptyState(vm: VaultViewModel, vaultEmpty: Boolean, onNewFolder: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        DocGlyph(C.Dim, 56.dp)
        Text(if (vaultEmpty) "Your vault is empty" else "Nothing in this folder", style = T.h3)
        Text("Paste JSON from a chatbot, or start by hand.", style = T.small)
        LitButton("Import JSON", { vm.resetImport(); vm.push(Screen.ImportS) })
        GhostButton("New folder", onNewFolder)
        if (vaultEmpty) GhostButton("Load sample vault", { vm.loadSample() })
    }
}
