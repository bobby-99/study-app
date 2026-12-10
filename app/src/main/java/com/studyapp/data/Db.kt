package com.studyapp.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "files")
data class FileEntity(
    @PrimaryKey val id: String,
    val type: String,
    val title: String,
    val folder: String,
    val tagsText: String,
    val linksText: String,
    val json: String,
    val searchText: String,
    val updatedAt: Long,
)

/** Folder identity lives in [id], so renaming or moving a folder keeps its colour. */
@Entity(tableName = "folders", indices = [Index(value = ["path"], unique = true)])
data class FolderEntity(@PrimaryKey val id: String, val path: String, val color: String)

/** Everything the user does to content lives here, never in the content itself, so re-import can't wipe it. */
@Entity(tableName = "user_data")
data class UserDataEntity(@PrimaryKey val fileId: String, val starred: Boolean = false, val lastOpened: Long = 0)

/** Status and star for interview questions and coding problems. Keyed by "fileId#itemId", so it survives re-import. */
@Entity(tableName = "item_progress")
data class ItemProgressEntity(@PrimaryKey val itemKey: String, val status: Int, val starred: Boolean)

@Dao
interface VaultDao {
    @Query("SELECT * FROM item_progress") fun progress(): Flow<List<ItemProgressEntity>>
    @Query("SELECT * FROM item_progress") suspend fun progressNow(): List<ItemProgressEntity>
    @Query("SELECT * FROM item_progress WHERE itemKey = :k") suspend fun progressOf(k: String): ItemProgressEntity?
    @Upsert suspend fun upsertProgress(p: ItemProgressEntity)
    @Query("DELETE FROM item_progress WHERE itemKey IN (:keys)") suspend fun deleteProgress(keys: List<String>)
    @Query("SELECT * FROM files") fun files(): Flow<List<FileEntity>>
    @Query("SELECT * FROM folders") fun folders(): Flow<List<FolderEntity>>
    @Query("SELECT * FROM user_data") fun userData(): Flow<List<UserDataEntity>>
    @Query("SELECT id, type FROM files") suspend fun idTypes(): List<IdType>
    @Query("SELECT * FROM folders") suspend fun foldersNow(): List<FolderEntity>
    @Query("SELECT * FROM user_data WHERE fileId = :id") suspend fun user(id: String): UserDataEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertFiles(list: List<FileEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertFolders(list: List<FolderEntity>)
    @Update suspend fun updateFolders(list: List<FolderEntity>)
    @Query("DELETE FROM files WHERE id IN (:ids)") suspend fun deleteFiles(ids: List<String>)
    @Query("DELETE FROM user_data WHERE fileId IN (:ids)") suspend fun deleteUserData(ids: List<String>)
    @Query("DELETE FROM folders WHERE id IN (:ids)") suspend fun deleteFolders(ids: List<String>)
    @Upsert suspend fun upsertUser(u: UserDataEntity)
}

data class IdType(val id: String, val type: String)

@Database(entities = [FileEntity::class, FolderEntity::class, UserDataEntity::class, ItemProgressEntity::class], version = 2, exportSchema = false)
abstract class VaultDb : RoomDatabase() { abstract fun dao(): VaultDao }

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `item_progress` (`itemKey` TEXT NOT NULL, `status` INTEGER NOT NULL, `starred` INTEGER NOT NULL, PRIMARY KEY(`itemKey`))")
    }
}
