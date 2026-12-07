package com.podflow.app.data

import com.podflow.app.data.backup.BackupRestoreSummary
import com.podflow.app.data.backup.PodFlowBackupCodec
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.EpisodeWithPodcast
import com.podflow.app.data.local.PodcastDao
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.local.QueueItemWithEpisode
import com.podflow.app.data.model.AppLanguage
import com.podflow.app.data.model.ArchivedStats
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.data.model.GlobalListeningStats
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.data.model.GlobalSettingsStore
import com.podflow.app.data.model.ListeningStatsAggregator
import com.podflow.app.data.model.OfflineRetentionMode
import com.podflow.app.data.model.ParsedPodcastFeed
import com.podflow.app.data.model.PodcastSearchResult
import com.podflow.app.data.model.PodcastSettingsResolver
import com.podflow.app.data.model.QueueOrderer
import com.podflow.app.data.model.StatsAndBackupPrefs
import com.podflow.app.data.remote.ItunesSearchService
import com.podflow.app.data.remote.RssFeedParser
import com.podflow.app.download.BatchDownloadResult
import com.podflow.app.download.DownloadRequestResult
import com.podflow.app.download.EpisodeDownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class RefreshPodcastResult(
  val podcast: PodcastEntity,
  val totalEpisodes: Int,
  val newEpisodesCount: Int = 0,
  val autoDownloadResult: BatchDownloadResult? = null,
  val prunedDownloadsCount: Int = 0,
)

data class RefreshAllResult(
  val refreshedPodcasts: Int,
  val totalNewEpisodes: Int,
)

class PodcastRepository(
  private val dao: PodcastDao,
  private val searchService: ItunesSearchService,
  private val rssFeedParser: RssFeedParser,
  private val downloadManager: EpisodeDownloadManager,
  private val globalSettingsStore: GlobalSettingsStore,
  private val statsAndBackupPrefs: StatsAndBackupPrefs,
) {
  val globalSettings: StateFlow<GlobalPodcastSettings> = globalSettingsStore.settings
  val linkedBackupUri: StateFlow<String?> = statsAndBackupPrefs.linkedBackupUri
  val lastBackupTimeMs: StateFlow<Long> = statsAndBackupPrefs.lastBackupTimeMs
  val autoBackupEnabled: StateFlow<Boolean> = statsAndBackupPrefs.autoBackupEnabled
  val lastBackupError: StateFlow<String?> = statsAndBackupPrefs.lastBackupError

  var onBackupDataChanged: (() -> Unit)? = null

  fun setAutoBackupEnabled(enabled: Boolean) {
    statsAndBackupPrefs.setAutoBackupEnabled(enabled)
    if (enabled) {
      onBackupDataChanged?.invoke()
    }
  }

  fun observeSubscribedPodcasts(): Flow<List<PodcastEntity>> = dao.observePodcasts()

  fun observePodcast(feedUrl: String): Flow<PodcastEntity?> = dao.observePodcast(feedUrl)

  fun observeEpisodes(feedUrl: String): Flow<List<EpisodeEntity>> = dao.observeEpisodesForPodcast(feedUrl)

  fun observeRecentEpisodes(): Flow<List<EpisodeWithPodcast>> = dao.observeRecentEpisodes()

  fun observeDownloads(): Flow<List<EpisodeWithPodcast>> = dao.observeDownloads()

  fun observeQueue(): Flow<List<QueueItemWithEpisode>> = dao.observeQueue()

  fun observeListeningStats(): Flow<GlobalListeningStats> =
    combine(
      dao.observePodcasts(),
      dao.observeCompletedEpisodeCount(),
      statsAndBackupPrefs.archivedStats,
    ) { podcasts, completedCount, archived ->
      ListeningStatsAggregator.aggregate(
        podcasts = podcasts,
        completedEpisodesCount = completedCount,
        archived = archived,
      )
    }

  suspend fun enqueuePlayNext(episodeId: String, currentlyPlayingEpisodeId: String?) {
    val current = dao.getQueueEpisodeIds()
    val updated = QueueOrderer.playNext(current, episodeId, currentlyPlayingEpisodeId)
    dao.replaceQueue(updated)
    onBackupDataChanged?.invoke()
  }

  suspend fun removeFromQueue(episodeId: String) {
    val current = dao.getQueueEpisodeIds()
    dao.replaceQueue(QueueOrderer.remove(current, episodeId))
    onBackupDataChanged?.invoke()
  }

  suspend fun moveQueueItem(fromIndex: Int, toIndex: Int) {
    val current = dao.getQueueEpisodeIds()
    dao.replaceQueue(QueueOrderer.move(current, fromIndex, toIndex))
    onBackupDataChanged?.invoke()
  }

  suspend fun clearQueue() {
    dao.clearQueue()
    onBackupDataChanged?.invoke()
  }

  suspend fun searchPodcasts(query: String): Result<List<PodcastSearchResult>> =
    searchService.searchPodcasts(query)

  suspend fun fetchFeaturedPodcasts(): Result<List<PodcastSearchResult>> =
    searchService.fetchFeaturedPodcasts()

  suspend fun previewPodcastFeed(feedUrl: String): Result<ParsedPodcastFeed> =
    rssFeedParser.fetchAndParse(feedUrl)

  suspend fun subscribeByFeedUrl(
    feedUrl: String,
    fallbackArtworkUrl: String = "",
    triggerAutoBackupIfNew: Boolean = true,
  ): Result<RefreshPodcastResult> {
    val normalized = feedUrl.trim()
    val parsedResult = rssFeedParser.fetchAndParse(normalized)
    return parsedResult.map { feed ->
      val now = System.currentTimeMillis()
      val existingPodcast = dao.getPodcast(feed.feedUrl)
      val podcastEntity =
        PodcastEntity(
          feedUrl = feed.feedUrl,
          title = feed.title,
          author = feed.author,
          description = feed.description,
          artworkUrl = feed.artworkUrl.ifBlank { fallbackArtworkUrl },
          subscribedAt = existingPodcast?.subscribedAt ?: now,
          lastRefreshedAt = now,
          downloadFilterEnabled = existingPodcast?.downloadFilterEnabled ?: false,
          minDownloadDurationMinutes = existingPodcast?.minDownloadDurationMinutes ?: 30,
          autoDownloadEnabled = existingPodcast?.autoDownloadEnabled ?: false,
          retentionMode = existingPodcast?.retentionMode ?: OfflineRetentionMode.UNLIMITED,
          retentionMaxCount = existingPodcast?.retentionMaxCount ?: 5,
          retentionMaxDays = existingPodcast?.retentionMaxDays ?: 30,
          useCustomSettings = existingPodcast?.useCustomSettings ?: false,
          listeningTimeMs = existingPodcast?.listeningTimeMs ?: 0L,
          timeSavedSkippingMs = existingPodcast?.timeSavedSkippingMs ?: 0L,
          timeSavedSpeedMs = existingPodcast?.timeSavedSpeedMs ?: 0L,
        )
      dao.upsertPodcast(podcastEntity)

      val existingById = dao.getEpisodesForPodcast(feed.feedUrl).associateBy { it.id }
      val maxExistingPublishedAt = existingById.values.maxOfOrNull { it.publishedAt } ?: 0L
      val downloadedFilesById = downloadManager.listDownloadedFilesById()
      val mergedEpisodes =
        feed.episodes.map { parsed ->
          val existing = existingById[parsed.id]
          val recoveredFile =
            if (existing == null || existing.downloadStatus == DownloadStatus.NOT_DOWNLOADED) {
              downloadedFilesById[parsed.id]
            } else {
              null
            }
          EpisodeEntity(
            id = parsed.id,
            podcastFeedUrl = feed.feedUrl,
            title = parsed.title,
            description = parsed.description,
            audioUrl = parsed.audioUrl,
            artworkUrl = parsed.artworkUrl.ifBlank { podcastEntity.artworkUrl },
            publishedAt = parsed.publishedAt,
            durationSeconds = parsed.durationSeconds,
            playbackPositionMs = existing?.playbackPositionMs ?: 0L,
            isPlayed = existing?.isPlayed ?: false,
            downloadStatus =
              when {
                recoveredFile != null -> DownloadStatus.DOWNLOADED
                else -> existing?.downloadStatus ?: DownloadStatus.NOT_DOWNLOADED
              },
            downloadProgress =
              when {
                recoveredFile != null -> 100
                else -> existing?.downloadProgress ?: 0
              },
            localFilePath = recoveredFile?.absolutePath ?: existing?.localFilePath,
            fileSizeBytes = recoveredFile?.length() ?: existing?.fileSizeBytes ?: 0L,
          )
        }
      dao.upsertEpisodes(mergedEpisodes)

      val newEpisodes =
        if (existingPodcast != null && existingPodcast.lastRefreshedAt > 0L) {
          mergedEpisodes.filter { ep ->
            ep.id !in existingById &&
              (maxExistingPublishedAt == 0L || ep.publishedAt > maxExistingPublishedAt)
          }
        } else {
          emptyList()
        }

      val effective = PodcastSettingsResolver.resolve(podcastEntity, globalSettingsStore.current())

      val autoDownloadResult =
        if (effective.autoDownloadEnabled && newEpisodes.isNotEmpty()) {
          downloadManager.downloadMatchingEpisodes(
            podcast = podcastEntity,
            episodes = newEpisodes.sortedByDescending { it.publishedAt },
            maxToEnqueue = newEpisodes.size.coerceAtMost(5),
          )
        } else {
          null
        }

      val prunedCount = downloadManager.enforceRetentionPolicy(podcastEntity)

      if (existingPodcast == null && triggerAutoBackupIfNew) {
        onBackupDataChanged?.invoke()
      }

      RefreshPodcastResult(
        podcast = podcastEntity,
        totalEpisodes = mergedEpisodes.size,
        newEpisodesCount = newEpisodes.size,
        autoDownloadResult = autoDownloadResult,
        prunedDownloadsCount = prunedCount,
      )
    }
  }

  suspend fun refreshPodcast(feedUrl: String): Result<RefreshPodcastResult> =
    subscribeByFeedUrl(feedUrl)

  suspend fun refreshAllPodcasts(): RefreshAllResult {
    val podcasts = dao.getAllPodcasts()
    if (podcasts.isEmpty()) return RefreshAllResult(0, 0)
    val semaphore = Semaphore(MAX_CONCURRENT_FEED_REFRESHES)
    val results =
      coroutineScope {
        podcasts.map { podcast ->
          async(Dispatchers.IO) {
            semaphore.withPermit {
              refreshPodcast(podcast.feedUrl).getOrNull()
            }
          }
        }.awaitAll()
      }
    var refreshedCount = 0
    var totalNewEpisodes = 0
    for (result in results) {
      if (result != null) {
        refreshedCount++
        totalNewEpisodes += result.newEpisodesCount
      }
    }
    return RefreshAllResult(
      refreshedPodcasts = refreshedCount,
      totalNewEpisodes = totalNewEpisodes,
    )
  }

  suspend fun unsubscribe(feedUrl: String) {
    // Archive this podcast's stats so global lifetime stats are preserved
    dao.getPodcast(feedUrl)?.let { pod ->
      statsAndBackupPrefs.addToArchived(
        listeningMs = pod.listeningTimeMs,
        skipSavedMs = pod.timeSavedSkippingMs,
        speedSavedMs = pod.timeSavedSpeedMs,
      )
    }
    downloadManager.deleteAllForPodcast(feedUrl)
    dao.deletePodcast(feedUrl)
    onBackupDataChanged?.invoke()
  }

  suspend fun exportBackupJson(): String =
    withContext(Dispatchers.IO) {
      val podcasts = dao.getAllPodcasts()
      val progressEpisodes = dao.getEpisodesWithProgress()
      val queueIds = dao.getQueueEpisodeIds()
      PodFlowBackupCodec.encode(
        globalSettings = globalSettingsStore.current(),
        archivedStats = statsAndBackupPrefs.currentArchived(),
        podcasts = podcasts,
        episodesWithProgress = progressEpisodes,
        queueEpisodeIds = queueIds,
      )
    }

  suspend fun restoreFromBackupJson(rawJson: String): Result<BackupRestoreSummary> =
    withContext(Dispatchers.IO) {
      PodFlowBackupCodec.decode(rawJson).map { backup ->
        val now = System.currentTimeMillis()
        globalSettingsStore.update(PodFlowBackupCodec.toGlobalSettings(backup.globalSettings))
        statsAndBackupPrefs.setArchived(PodFlowBackupCodec.toArchivedStats(backup.archivedStats))

        var customOverrides = 0
        for (podDto in backup.podcasts) {
          val entity = PodFlowBackupCodec.toPodcastEntity(podDto, now)
          if (entity.useCustomSettings) customOverrides++
          dao.upsertPodcast(entity)
        }

        // Fetch RSS episodes in parallel (bounded) so library restore finishes quickly
        val semaphore = Semaphore(MAX_CONCURRENT_FEED_REFRESHES)
        val feedsRefreshed =
          coroutineScope {
            backup.podcasts.map { podDto ->
              async(Dispatchers.IO) {
                semaphore.withPermit {
                  subscribeByFeedUrl(podDto.feedUrl, podDto.artworkUrl, triggerAutoBackupIfNew = false).isSuccess
                }
              }
            }.awaitAll().count { it }
          }

        // Re-apply saved episode playback positions and played states
        var progressRestored = 0
        for (prog in backup.episodeProgress) {
          val existing = dao.getEpisode(prog.episodeId)
          if (existing != null) {
            dao.updatePlaybackProgress(
              episodeId = prog.episodeId,
              positionMs = prog.playbackPositionMs.coerceAtLeast(0L),
              isPlayed = prog.isPlayed,
            )
            progressRestored++
          }
        }

        // Restore Up Next queue for episodes present in the database
        val validQueueIds = backup.queueEpisodeIds.filter { dao.getEpisode(it) != null }
        if (validQueueIds.isNotEmpty()) {
          dao.replaceQueue(validQueueIds)
        }

        BackupRestoreSummary(
          podcastsRestored = backup.podcasts.size,
          customOverridesRestored = customOverrides,
          progressRestored = progressRestored,
          feedsRefreshed = feedsRefreshed,
        )
      }
    }

  fun recordLinkedBackupUri(uriString: String?) {
    statsAndBackupPrefs.setLinkedBackup(uriString)
  }

  fun updateAppLanguage(language: AppLanguage) {
    globalSettingsStore.updateLanguage(language)
    onBackupDataChanged?.invoke()
  }

  suspend fun updateGlobalSettings(
    settings: GlobalPodcastSettings,
    protectedEpisodeId: String? = null,
  ): Int {
    globalSettingsStore.update(settings)
    var totalPruned = 0
    val podcasts = dao.getAllPodcasts().filter { !it.useCustomSettings }
    for (podcast in podcasts) {
      totalPruned += downloadManager.enforceRetentionPolicy(podcast, protectedEpisodeId)
    }
    onBackupDataChanged?.invoke()
    return totalPruned
  }

  suspend fun downloadMatchingForGlobalPodcasts(maxPerPodcast: Int = 3): BatchDownloadResult {
    val podcasts = dao.getAllPodcasts().filter { !it.useCustomSettings }
    var enqueued = 0
    var skippedShort = 0
    var skippedUnknown = 0
    var skippedOld = 0
    for (podcast in podcasts) {
      val episodes = dao.getEpisodesForPodcast(podcast.feedUrl)
      val batch =
        downloadManager.downloadMatchingEpisodes(
          podcast = podcast,
          episodes = episodes,
          maxToEnqueue = maxPerPodcast,
        )
      enqueued += batch.enqueuedCount
      skippedShort += batch.skippedTooShortCount
      skippedUnknown += batch.skippedUnknownDurationCount
      skippedOld += batch.skippedTooOldCount
    }
    return BatchDownloadResult(
      enqueuedCount = enqueued,
      skippedTooShortCount = skippedShort,
      skippedUnknownDurationCount = skippedUnknown,
      skippedTooOldCount = skippedOld,
    )
  }

  suspend fun updatePodcastDownloadSettings(
    feedUrl: String,
    useCustomSettings: Boolean,
    filterEnabled: Boolean,
    minDurationMinutes: Int,
    autoDownloadEnabled: Boolean,
    retentionMode: OfflineRetentionMode,
    retentionMaxCount: Int,
    retentionMaxDays: Int,
    protectedEpisodeId: String? = null,
  ): Int {
    val clampedMinutes = minDurationMinutes.coerceIn(0, 600)
    val clampedCount = retentionMaxCount.coerceIn(1, 200)
    val clampedDays = retentionMaxDays.coerceIn(1, 365)

    dao.updateDownloadSettings(
      feedUrl = feedUrl,
      filterEnabled = filterEnabled,
      minDurationMinutes = clampedMinutes,
      autoDownloadEnabled = autoDownloadEnabled,
      retentionMode = retentionMode,
      retentionMaxCount = clampedCount,
      retentionMaxDays = clampedDays,
      useCustomSettings = useCustomSettings,
    )

    val updatedPodcast = dao.getPodcast(feedUrl) ?: return 0
    onBackupDataChanged?.invoke()
    return downloadManager.enforceRetentionPolicy(
      podcast = updatedPodcast,
      protectedEpisodeId = protectedEpisodeId,
    )
  }

  suspend fun requestEpisodeDownload(
    episode: EpisodeEntity,
    podcast: PodcastEntity,
    bypassDurationFilter: Boolean = false,
  ): DownloadRequestResult =
    downloadManager.enqueueDownload(
      episode = episode,
      podcast = podcast,
      bypassDurationFilter = bypassDurationFilter,
    )

  suspend fun downloadMatchingEpisodesForPodcast(
    feedUrl: String,
    maxToEnqueue: Int = 5,
  ): BatchDownloadResult {
    val podcast = dao.getPodcast(feedUrl) ?: return BatchDownloadResult(0, 0, 0)
    val episodes = dao.getEpisodesForPodcast(feedUrl)
    return downloadManager.downloadMatchingEpisodes(
      podcast = podcast,
      episodes = episodes,
      maxToEnqueue = maxToEnqueue,
    )
  }

  suspend fun cancelDownload(episodeId: String) = downloadManager.cancelDownload(episodeId)

  suspend fun deleteDownload(episodeId: String) = downloadManager.deleteDownload(episodeId)

  suspend fun markEpisodePlayed(episodeId: String, played: Boolean) {
    val episode = dao.getEpisode(episodeId) ?: return
    val pos = if (played) episode.durationSeconds * 1000L else 0L
    dao.updatePlaybackProgress(episodeId = episodeId, positionMs = pos, isPlayed = played)
    onBackupDataChanged?.invoke()
  }

  companion object {
    private const val MAX_CONCURRENT_FEED_REFRESHES = 4
  }
}
