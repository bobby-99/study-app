package com.studyapp.data

import androidx.room.withTransaction
import com.studyapp.core.*
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class ImportSummary(val added: Int, val updated: Int, val renamed: Int)

class Repo(private val db: VaultDb) {
    private val dao = db.dao()

    val files: Flow<List<VaultFile>> = dao.files().map { l -> l.map { it.toCore() } }
    val folders: Flow<List<FolderMeta>> = dao.folders().map { l -> l.map { FolderMeta(it.id, it.path, it.color) } }
    val starred: Flow<Set<String>> = dao.userData().map { l -> l.filter { it.starred }.map { it.fileId }.toSet() }
    val recents: Flow<List<String>> = dao.userData().map { l -> l.filter { it.lastOpened > 0 }.sortedByDescending { it.lastOpened }.map { it.fileId } }

    val progress: Flow<Map<String, Progress>> = dao.progress().map { l -> l.associate { it.itemKey to Progress(it.status, it.starred) } }

    private fun FileEntity.toCore() = VaultFile(
        id, type, title, folder,
        tagsText.split('\n').filter { it.isNotEmpty() }, linksText.split('\n').filter { it.isNotEmpty() }, json, searchText,
    )
    private fun VaultFile.toEntity() = FileEntity(id, type, title, folder, tags.joinToString("\n"), links.joinToString("\n"), json, searchText, System.currentTimeMillis())

    suspend fun existing(): Map<String, String> = dao.idTypes().associate { it.id to it.type }

    /** Creates every missing folder on the way down. Existing folders are never touched, so colours survive re-import. */
    private suspend fun ensureFolders(paths: Collection<String>, given: Map<String, FolderEntry> = emptyMap()) {
        val have = dao.foldersNow()
        val byPath = have.associateBy { it.path }.toMutableMap()
        val ids = have.map { it.id }.toMutableSet()
        val add = ArrayList<FolderEntity>()
        val all = LinkedHashSet<String>()
        for (p in paths) {
            val parts = Paths.normalize(p).split('/').filter { it.isNotEmpty() }
            for (i in parts.indices) all.add(parts.subList(0, i + 1).joinToString("/"))
        }
        for (p in all.sortedBy { it.count { c -> c == '/' } }) {
            if (byPath.containsKey(p)) continue
            val g = given[p]
            val parentColor = byPath[Paths.parent(p)]?.color
            val color = if (FolderColors.valid(g?.color)) g!!.color!! else FolderColors.defaultFor(p, parentColor)
            val id = g?.id?.takeIf { it.isNotBlank() && it !in ids } ?: UUID.randomUUID().toString()
            ids.add(id)
            val e = FolderEntity(id, p, color); byPath[p] = e; add.add(e)
        }
        if (add.isNotEmpty()) dao.insertFolders(add)
    }

    /** One transaction for the whole batch. Same id + same type updates in place; user data is never touched. */
    suspend fun apply(files: List<VaultFile>, folders: List<FolderEntry>): ImportSummary = db.withTransaction {
        val existing = dao.idTypes().associate { it.id to it.type }
        val taken = HashSet(existing.keys); files.forEach { taken.add(it.id) }
        var added = 0; var updated = 0; var renamed = 0
        val out = files.map { f ->
            val t = existing[f.id]
            when {
                t == null -> { added++; f }
                t == f.type -> { updated++; f }
                else -> { renamed++; added++; FileOps.withId(f, Slug.unique(f.id, taken)) }
            }
        }
        dao.upsertFiles(out.map { it.toEntity() })
        ensureFolders(out.map { it.folder } + folders.map { it.path }, folders.associateBy { it.path })
        ImportSummary(added, updated, renamed)
    }

    suspend fun createFolder(path: String) = db.withTransaction { ensureFolders(listOf(path)) }

    suspend fun createNote(title: String, folder: String, usedIds: Set<String>): VaultFile = db.withTransaction {
        val n = FileOps.blankNote(title, folder, usedIds)
        dao.upsertFiles(listOf(n.toEntity())); ensureFolders(listOf(folder)); n
    }

    suspend fun renameFile(f: VaultFile, title: String) = dao.upsertFiles(listOf(FileOps.withTitle(f, title).toEntity()))
    suspend fun moveFile(f: VaultFile, folder: String) = db.withTransaction { dao.upsertFiles(listOf(FileOps.withFolder(f, folder).toEntity())); ensureFolders(listOf(folder)) }

    private suspend fun dropProgress(fileIds: List<String>) {
        val del = dao.progressNow().filter { r -> fileIds.any { r.itemKey.startsWith("$it#") } }.map { it.itemKey }
        if (del.isNotEmpty()) dao.deleteProgress(del)
    }

    suspend fun deleteFiles(ids: List<String>) = db.withTransaction { dao.deleteFiles(ids); dao.deleteUserData(ids); dropProgress(ids) }

    suspend fun setStatus(key: String, status: Int) {
        dao.upsertProgress(ItemProgressEntity(key, status, dao.progressOf(key)?.starred ?: false))
    }
    suspend fun toggleItemStar(key: String) {
        val cur = dao.progressOf(key)
        dao.upsertProgress(ItemProgressEntity(key, cur?.status ?: 0, !(cur?.starred ?: false)))
    }

    /** Rename and move are the same operation: the folder keeps its id and colour, only the path changes. */
    suspend fun moveFolder(all: List<VaultFile>, from: String, to: String) = db.withTransaction {
        dao.upsertFiles(FileOps.moveFolder(all, from, to).map { it.toEntity() })
        val moved = dao.foldersNow().filter { Paths.isUnder(it.path, from) }.map { it.copy(path = to + it.path.removePrefix(from)) }
        // same ids and colours, new paths (paths are unique, so the old rows go first)
        dao.deleteFolders(moved.map { it.id })
        dao.insertFolders(moved)
        ensureFolders(listOf(to))
    }

    suspend fun deleteFolder(all: List<VaultFile>, path: String) = db.withTransaction {
        val ids = all.filter { Paths.isUnder(it.folder, path) }.map { it.id }
        dao.deleteFiles(ids); dao.deleteUserData(ids); dropProgress(ids)
        dao.deleteFolders(dao.foldersNow().filter { Paths.isUnder(it.path, path) }.map { it.id })
    }

    /** [color] null means automatic: back to the inherited or palette default. */
    suspend fun setFolderColor(path: String, color: String?) = db.withTransaction {
        val all = dao.foldersNow()
        val f = all.firstOrNull { it.path == path } ?: return@withTransaction
        val parent = all.firstOrNull { it.path == Paths.parent(path) }?.color
        dao.updateFolders(listOf(f.copy(color = if (FolderColors.valid(color)) color!! else FolderColors.defaultFor(path, parent))))
    }

    suspend fun setStarred(id: String, starred: Boolean) {
        val u = dao.user(id) ?: UserDataEntity(id)
        dao.upsertUser(u.copy(starred = starred))
    }
    suspend fun touch(id: String) {
        val u = dao.user(id) ?: UserDataEntity(id)
        dao.upsertUser(u.copy(lastOpened = System.currentTimeMillis()))
    }
}
