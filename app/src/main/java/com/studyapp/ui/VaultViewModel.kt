package com.studyapp.ui

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.studyapp.StudyApp
import com.studyapp.core.*
import com.studyapp.data.ImportSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data class NoteS(val id: String) : Screen
    data class QuestionS(val key: String) : Screen
    data class ProblemS(val key: String) : Screen
    data object SearchS : Screen
    data object ImportS : Screen
    data object SettingsS : Screen
}

class PreviewRow(val file: VaultFile, val status: String, val note: String)

sealed interface ImportUi {
    data object Idle : ImportUi
    data object Working : ImportUi
    class Preview(val result: ImportResult, val rows: List<PreviewRow>) : ImportUi
    class Done(val summary: ImportSummary, val result: ImportResult) : ImportUi
}

class VaultViewModel(private val app: Application) : AndroidViewModel(app) {
    private val repo = (app as StudyApp).repo
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var ready by mutableStateOf(false)
        private set

    val files: StateFlow<List<VaultFile>> = repo.files.onEach { ready = true }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val folders: StateFlow<List<FolderMeta>> = repo.folders.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val starred: StateFlow<Set<String>> = repo.starred.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val recents: StateFlow<List<String>> = repo.recents.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val progress: StateFlow<Map<String, Progress>> = repo.progress.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    val vault: StateFlow<Vault> = files.map { Vault(it) }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, Vault(emptyList()))

    // ---- navigation (lives here so it survives rotation) ----
    val stack = mutableStateListOf<Screen>()
    var tab by mutableStateOf(0)
    var notesPath by mutableStateOf("")
    var interviewPath by mutableStateOf("Interview")
    var filter by mutableStateOf(QFilter())
    fun push(s: Screen) { stack.add(s) }
    fun pop(): Boolean { if (stack.isEmpty()) return false; stack.removeAt(stack.size - 1); return true }
    fun openNote(id: String) { push(Screen.NoteS(id)); viewModelScope.launch { repo.touch(id) } }
    fun openTarget(t: LinkTarget) = when (t) {
        is NoteT -> openNote(t.file.id)
        is QuestionT -> push(Screen.QuestionS(t.item.key))
        is ProblemT -> push(Screen.ProblemS(t.item.key))
    }
    fun setStatus(key: String, status: Int) = viewModelScope.launch { repo.setStatus(key, status) }
    fun toggleItemStar(key: String) = viewModelScope.launch { repo.toggleItemStar(key) }

    // ---- settings ----
    var loadImages by mutableStateOf(prefs.getBoolean("loadImages", true))
        private set
    fun updateLoadImages(v: Boolean) { loadImages = v; prefs.edit().putBoolean("loadImages", v).apply() }

    fun toast(msg: String) = Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
    fun asset(name: String): String = app.assets.open(name).bufferedReader().use { it.readText() }

    // ---- import: parse -> preview -> confirm (one transaction) ----
    var importUi by mutableStateOf<ImportUi>(ImportUi.Idle)
        private set
    fun resetImport() { importUi = ImportUi.Idle }

    fun preview(text: String) {
        importUi = ImportUi.Working
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) { Importer.importText(text) }
            val existing = repo.existing()
            val rows = r.files.map { f ->
                val t = existing[f.id]
                val fallback = NoteParser.takeIf { f.type == "note" }?.blocks(f)?.count { it is UnknownBlock } ?: 0
                val extra = if (fallback > 0) " · $fallback block(s) shown with a fallback" else ""
                when {
                    t == null -> PreviewRow(f, "New", "Adds to ${f.folder.ifEmpty { "root" }}$extra")
                    t == f.type -> PreviewRow(f, "Update", "Replaces content, keeps your stars and history$extra")
                    else -> PreviewRow(f, "Conflict", "Id already used by a $t, imported with a new id$extra")
                }
            }
            importUi = ImportUi.Preview(r, rows)
        }
    }

    fun confirmImport() {
        val p = importUi as? ImportUi.Preview ?: return
        viewModelScope.launch { importUi = ImportUi.Done(repo.apply(p.result.files, p.result.folders), p.result) }
    }

    fun loadSample() = viewModelScope.launch {
        val r = withContext(Dispatchers.Default) { Importer.importText(asset("sample_vault.json")) }
        val s = repo.apply(r.files, r.folders)
        toast("Sample vault added: ${s.added} new, ${s.updated} updated")
    }

    // ---- vault operations ----
    fun createFolder(path: String) = viewModelScope.launch { repo.createFolder(Paths.normalize(path)) }

    fun createNote(title: String, folder: String, open: Boolean = true) = viewModelScope.launch {
        val n = repo.createNote(title, folder, files.value.map { it.id }.toSet())
        if (open) openNote(n.id)
    }
    fun renameFile(f: VaultFile, title: String) = viewModelScope.launch { repo.renameFile(f, title) }
    fun moveFile(f: VaultFile, folder: String) = viewModelScope.launch { repo.moveFile(f, Paths.normalize(folder)) }
    fun deleteFile(f: VaultFile) = viewModelScope.launch { repo.deleteFiles(listOf(f.id)) }
    fun moveFolder(from: String, to: String) = viewModelScope.launch {
        val dest = Paths.normalize(to)
        if (dest.isEmpty() || dest == from || Paths.isUnder(dest, from)) { toast("Can't move a folder into itself"); return@launch }
        repo.moveFolder(files.value, from, dest)
        if (Paths.isUnder(notesPath, from)) notesPath = dest + notesPath.removePrefix(from)
    }
    fun deleteFolder(path: String) = viewModelScope.launch {
        repo.deleteFolder(files.value, path)
        if (Paths.isUnder(notesPath, path)) notesPath = Paths.parent(path)
    }
    fun setFolderColor(path: String, color: String?) = viewModelScope.launch { repo.setFolderColor(path, color) }
    fun toggleStar(id: String) = viewModelScope.launch { repo.setStarred(id, id !in starred.value) }

    // ---- export ----
    fun exportFile(f: VaultFile): String = Exporter.file(f)
    fun exportFolder(path: String): String = Exporter.folder(path, files.value, folders.value)
    fun exportAll(): String = Exporter.wrapper(files.value, folders.value)
}
