package com.podflow.app.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import androidx.room.TypeConverter
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.data.model.OfflineRetentionMode

@Entity(tableName = "podcasts")
data class PodcastEntity(
  @PrimaryKey val feedUrl: String,
  val title: String,
  val author: String,
  val description: String,
  val artworkUrl: String,
  val subscribedAt: Long,
  val lastRefreshedAt: Long,
  val downloadFilterEnabled: Boolean = false,
  val minDownloadDurationMinutes: Int = 30,
  val autoDownloadEnabled: Boolean = false,
  val retentionMode: OfflineRetentionMode = OfflineRetentionMode.UNLIMITED,
  val retentionMaxCount: Int = 5,
  val retentionMaxDays: Int = 30,
  val useCustomSettings: Boolean = false,
  val listeningTimeMs: Long = 0L,
  val timeSavedSkippingMs: Long = 0L,
  val timeSavedSpeedMs: Long = 0L,
)

@Entity(
  tableName = "episodes",
  foreignKeys = [
    ForeignKey(
      entity = PodcastEntity::class,
      parentColumns = ["feedUrl"],
      childColumns = ["podcastFeedUrl"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [
    Index(value = ["podcastFeedUrl"]),
    Index(value = ["publishedAt"]),
    Index(value = ["downloadStatus"]),
  ],
)
data class EpisodeEntity(
  @PrimaryKey val id: String,
  val podcastFeedUrl: String,
  val title: String,
  val description: String,
  val audioUrl: String,
  val artworkUrl: String,
  val publishedAt: Long,
  val durationSeconds: Long,
  val playbackPositionMs: Long = 0L,
  val isPlayed: Boolean = false,
  val downloadStatus: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
  val downloadProgress: Int = 0,
  val localFilePath: String? = null,
  val fileSizeBytes: Long = 0L,
)

@Entity(
  tableName = "queue_items",
  foreignKeys = [
    ForeignKey(
      entity = EpisodeEntity::class,
      parentColumns = ["id"],
      childColumns = ["episodeId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["position"])],
)
data class QueueItemEntity(
  @PrimaryKey val episodeId: String,
  val position: Int,
  val addedAt: Long,
)

data class EpisodeWithPodcast(
  @Embedded val episode: EpisodeEntity,
  @Relation(
    parentColumn = "podcastFeedUrl",
    entityColumn = "feedUrl",
  )
  val podcast: PodcastEntity,
)

data class QueueItemWithEpisode(
  @Embedded val queueItem: QueueItemEntity,
  @Relation(
    entity = EpisodeEntity::class,
    parentColumn = "episodeId",
    entityColumn = "id",
  )
  val episodeWithPodcast: EpisodeWithPodcast,
)

class Converters {
  @TypeConverter
  fun fromDownloadStatus(status: DownloadStatus): String = status.name

  @TypeConverter
  fun toDownloadStatus(value: String): DownloadStatus =
    runCatching { DownloadStatus.valueOf(value) }.getOrDefault(DownloadStatus.NOT_DOWNLOADED)

  @TypeConverter
  fun fromRetentionMode(mode: OfflineRetentionMode): String = mode.name

  @TypeConverter
  fun toRetentionMode(value: String): OfflineRetentionMode =
    runCatching { OfflineRetentionMode.valueOf(value) }.getOrDefault(OfflineRetentionMode.UNLIMITED)
}
