package com.podflow.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.data.model.OfflineRetentionMode
import kotlinx.coroutines.flow.Flow

@Dao
interface PodcastDao {

  @Query("SELECT * FROM podcasts ORDER BY subscribedAt DESC")
  fun observePodcasts(): Flow<List<PodcastEntity>>

  @Query("SELECT * FROM podcasts WHERE feedUrl = :feedUrl LIMIT 1")
  fun observePodcast(feedUrl: String): Flow<PodcastEntity?>

  @Query("SELECT * FROM podcasts WHERE feedUrl = :feedUrl LIMIT 1")
  suspend fun getPodcast(feedUrl: String): PodcastEntity?

  @Query("SELECT * FROM podcasts")
  suspend fun getAllPodcasts(): List<PodcastEntity>

  @Upsert
  suspend fun upsertPodcast(podcast: PodcastEntity)

  @Query(
    """
    UPDATE podcasts
    SET downloadFilterEnabled = :filterEnabled,
        minDownloadDurationMinutes = :minDurationMinutes,
        autoDownloadEnabled = :autoDownloadEnabled,
        retentionMode = :retentionMode,
        retentionMaxCount = :retentionMaxCount,
        retentionMaxDays = :retentionMaxDays,
        useCustomSettings = :useCustomSettings
    WHERE feedUrl = :feedUrl
    """
  )
  suspend fun updateDownloadSettings(
    feedUrl: String,
    filterEnabled: Boolean,
    minDurationMinutes: Int,
    autoDownloadEnabled: Boolean,
    retentionMode: OfflineRetentionMode,
    retentionMaxCount: Int,
    retentionMaxDays: Int,
    useCustomSettings: Boolean,
  )

  @Query("SELECT COUNT(*) FROM episodes WHERE isPlayed = 1")
  fun observeCompletedEpisodeCount(): Flow<Int>

  @Query("SELECT * FROM episodes WHERE playbackPositionMs > 0 OR isPlayed = 1")
  suspend fun getEpisodesWithProgress(): List<EpisodeEntity>

  @Query(
    """
    UPDATE podcasts
    SET listeningTimeMs = listeningTimeMs + :listeningDeltaMs,
        timeSavedSkippingMs = timeSavedSkippingMs + :skipSavedDeltaMs,
        timeSavedSpeedMs = timeSavedSpeedMs + :speedSavedDeltaMs
    WHERE feedUrl = :feedUrl
    """
  )
  suspend fun addPodcastStats(
    feedUrl: String,
    listeningDeltaMs: Long,
    skipSavedDeltaMs: Long,
    speedSavedDeltaMs: Long,
  )

  @Query("DELETE FROM podcasts WHERE feedUrl = :feedUrl")
  suspend fun deletePodcast(feedUrl: String)

  @Query("SELECT * FROM episodes WHERE podcastFeedUrl = :feedUrl ORDER BY publishedAt DESC")
  fun observeEpisodesForPodcast(feedUrl: String): Flow<List<EpisodeEntity>>

  @Query("SELECT * FROM episodes WHERE podcastFeedUrl = :feedUrl ORDER BY publishedAt DESC")
  suspend fun getEpisodesForPodcast(feedUrl: String): List<EpisodeEntity>

  @Query("SELECT * FROM episodes WHERE id = :episodeId LIMIT 1")
  fun observeEpisode(episodeId: String): Flow<EpisodeEntity?>

  @Query("SELECT * FROM episodes WHERE id = :episodeId LIMIT 1")
  suspend fun getEpisode(episodeId: String): EpisodeEntity?

  @Transaction
  @Query("SELECT * FROM episodes WHERE id = :episodeId LIMIT 1")
  suspend fun getEpisodeWithPodcast(episodeId: String): EpisodeWithPodcast?

  @Transaction
  @Query(
    """
    SELECT * FROM episodes
    WHERE downloadStatus IN ('DOWNLOADED', 'DOWNLOADING', 'QUEUED', 'FAILED')
    ORDER BY
      CASE downloadStatus
        WHEN 'DOWNLOADING' THEN 0
        WHEN 'QUEUED' THEN 1
        WHEN 'FAILED' THEN 2
        ELSE 3
      END,
      publishedAt DESC
    """
  )
  fun observeDownloads(): Flow<List<EpisodeWithPodcast>>

  @Transaction
  @Query("SELECT * FROM episodes ORDER BY publishedAt DESC LIMIT :limit")
  suspend fun getRecentEpisodes(limit: Int = 60): List<EpisodeWithPodcast>

  @Transaction
  @Query(
    """
    SELECT * FROM episodes
    WHERE downloadStatus = 'DOWNLOADED'
    ORDER BY publishedAt DESC
    """
  )
  suspend fun getDownloadedEpisodes(): List<EpisodeWithPodcast>

  @Transaction
  @Query(
    """
    SELECT episodes.* FROM episodes
    INNER JOIN podcasts ON episodes.podcastFeedUrl = podcasts.feedUrl
    WHERE episodes.title LIKE '%' || :query || '%'
       OR podcasts.title LIKE '%' || :query || '%'
       OR podcasts.author LIKE '%' || :query || '%'
    ORDER BY episodes.publishedAt DESC
    LIMIT :limit
    """
  )
  suspend fun searchLocalEpisodes(query: String, limit: Int = 30): List<EpisodeWithPodcast>

  @Transaction
  @Query("SELECT * FROM episodes ORDER BY publishedAt DESC LIMIT :limit")
  fun observeRecentEpisodes(limit: Int = 60): Flow<List<EpisodeWithPodcast>>

  @Upsert
  suspend fun upsertEpisodes(episodes: List<EpisodeEntity>)

  @Query(
    """
    UPDATE episodes
    SET playbackPositionMs = :positionMs,
        isPlayed = :isPlayed
    WHERE id = :episodeId
    """
  )
  suspend fun updatePlaybackProgress(
    episodeId: String,
    positionMs: Long,
    isPlayed: Boolean,
  )

  @Query(
    """
    UPDATE episodes
    SET downloadStatus = :status,
        downloadProgress = :progress,
        localFilePath = :localFilePath,
        fileSizeBytes = :fileSizeBytes
    WHERE id = :episodeId
    """
  )
  suspend fun updateDownloadState(
    episodeId: String,
    status: DownloadStatus,
    progress: Int,
    localFilePath: String?,
    fileSizeBytes: Long,
  )

  @Query(
    """
    UPDATE episodes
    SET downloadStatus = 'NOT_DOWNLOADED',
        downloadProgress = 0,
        localFilePath = NULL,
        fileSizeBytes = 0
    WHERE id = :episodeId
    """
  )
  suspend fun clearDownload(episodeId: String)

  // Queue queries
  @Transaction
  @Query("SELECT * FROM queue_items ORDER BY position ASC")
  fun observeQueue(): Flow<List<QueueItemWithEpisode>>

  @Transaction
  @Query("SELECT * FROM queue_items ORDER BY position ASC")
  suspend fun getQueueItems(): List<QueueItemWithEpisode>

  @Query("SELECT episodeId FROM queue_items ORDER BY position ASC")
  suspend fun getQueueEpisodeIds(): List<String>

  @Query("DELETE FROM queue_items")
  suspend fun clearQueue()

  @Query("DELETE FROM queue_items WHERE episodeId = :episodeId")
  suspend fun removeFromQueue(episodeId: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertQueueItems(items: List<QueueItemEntity>)

  @Transaction
  suspend fun replaceQueue(episodeIds: List<String>, nowMillis: Long = System.currentTimeMillis()) {
    clearQueue()
    if (episodeIds.isNotEmpty()) {
      insertQueueItems(
        episodeIds.mapIndexed { index, id ->
          QueueItemEntity(episodeId = id, position = index, addedAt = nowMillis)
        }
      )
    }
  }
}
