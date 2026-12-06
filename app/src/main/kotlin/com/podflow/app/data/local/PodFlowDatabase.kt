package com.podflow.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [PodcastEntity::class, EpisodeEntity::class, QueueItemEntity::class],
  version = 3,
  exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class PodFlowDatabase : RoomDatabase() {
  abstract fun podcastDao(): PodcastDao

  companion object {
    @Volatile private var instance: PodFlowDatabase? = null

    private val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE podcasts ADD COLUMN retentionMode TEXT NOT NULL DEFAULT 'UNLIMITED'"
          )
          db.execSQL(
            "ALTER TABLE podcasts ADD COLUMN retentionMaxCount INTEGER NOT NULL DEFAULT 5"
          )
          db.execSQL(
            "ALTER TABLE podcasts ADD COLUMN retentionMaxDays INTEGER NOT NULL DEFAULT 30"
          )
        }
      }

    private val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `queue_items` (
              `episodeId` TEXT NOT NULL,
              `position` INTEGER NOT NULL,
              `addedAt` INTEGER NOT NULL,
              PRIMARY KEY(`episodeId`),
              FOREIGN KEY(`episodeId`) REFERENCES `episodes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_queue_items_position` ON `queue_items` (`position`)"
          )
        }
      }

    fun getInstance(context: Context): PodFlowDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                PodFlowDatabase::class.java,
                "podflow.db",
              )
              .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { instance = it }
        }
  }
}
