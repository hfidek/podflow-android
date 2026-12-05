package com.podflow.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
  entities = [PodcastEntity::class, EpisodeEntity::class],
  version = 1,
  exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class PodFlowDatabase : RoomDatabase() {
  abstract fun podcastDao(): PodcastDao

  companion object {
    @Volatile private var instance: PodFlowDatabase? = null

    fun getInstance(context: Context): PodFlowDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                PodFlowDatabase::class.java,
                "podflow.db",
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { instance = it }
        }
  }
}
