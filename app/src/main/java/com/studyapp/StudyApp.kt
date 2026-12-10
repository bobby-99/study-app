package com.studyapp

import android.app.Application
import androidx.room.Room
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.studyapp.data.MIGRATION_1_2
import com.studyapp.data.Repo
import com.studyapp.data.VaultDb

class StudyApp : Application(), ImageLoaderFactory {
    lateinit var repo: Repo
        private set

    override fun onCreate() {
        super.onCreate()
        val db = Room.databaseBuilder(this, VaultDb::class.java, "vault.db").addMigrations(MIGRATION_1_2).build()
        repo = Repo(db)
    }

    /** Images fetched once stay in app-managed storage (not the system cache), so they keep working offline. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.2).build() }
        .diskCache { DiskCache.Builder().directory(filesDir.resolve("image_cache")).maxSizeBytes(300L * 1024 * 1024).build() }
        .respectCacheHeaders(false)
        .crossfade(true)
        .build()
}
