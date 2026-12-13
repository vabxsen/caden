package com.vabxsen.caden.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Caden's library. The schema is exported to `app/schemas` so later versions can migrate it. */
@Database(entities = [RecentFile::class], version = 1, exportSchema = true)
abstract class CadenDatabase : RoomDatabase() {
    abstract fun recentFiles(): RecentFileDao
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
}
