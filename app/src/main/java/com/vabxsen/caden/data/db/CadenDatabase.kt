package com.vabxsen.caden.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Caden's library. The schema is exported to `app/schemas` so later versions can migrate it.
 * Version 2 (Phase 5) adds the folders granted in Browse; version 3 (Phase 6) the EPUB reading position.
 */
@Database(
    entities = [RecentFile::class, GrantedFolder::class],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class CadenDatabase : RoomDatabase() {
    abstract fun recentFiles(): RecentFileDao

    abstract fun grantedFolders(): GrantedFolderDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): CadenDatabase =
        Room.databaseBuilder(context, CadenDatabase::class.java, "caden.db").build()

    @Provides
    fun recentFileDao(database: CadenDatabase): RecentFileDao = database.recentFiles()

    @Provides
    fun grantedFolderDao(database: CadenDatabase): GrantedFolderDao = database.grantedFolders()
}
