package com.podflow.app.data

import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.EpisodeWithPodcast
import com.podflow.app.data.local.PodcastDao
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.data.model.PodcastSearchResult
import com.podflow.app.data.remote.ItunesSearchService
import com.podflow.app.data.remote.RssFeedParser
import com.podflow.app.download.BatchDownloadResult
import com.podflow.app.download.DownloadRequestResult
import com.podflow.app.download.EpisodeDownloadManager
import kotlinx.coroutines.flow.Flow

data class RefreshPodcastResult(
  val podcast: PodcastEntity,
  val totalEpisodes: Int,
  val autoDownloadResult: BatchDownloadResult? = null,
)

class PodcastRepository(
  private val dao: PodcastDao,
  private val searchService: ItunesSearchService,
  private val rssFeedParser: RssFeedParser,
  private val downloadManager: EpisodeDownloadManager,
) {
  fun observeSubscribedPodcasts(): Flow<List<PodcastEntity>> = dao.observePodcasts()

  fun observePodcast(feedUrl: String): Flow<PodcastEntity?> = dao.observePodcast(feedUrl)

  fun observeEpisodes(feedUrl: String): Flow<List<EpisodeEntity>> = dao.observeEpisodesForPodcast(feedUrl)

  fun observeRecentEpisodes(): Flow<List<EpisodeWithPodcast>> = dao.observeRecentEpisodes()

  fun observeDownloads(): Flow<List<EpisodeWithPodcast>> = dao.observeDownloads()

  suspend fun searchPodcasts(query: String): Result<List<PodcastSearchResult>> =
    searchService.searchPodcasts(query)

  suspend fun subscribeByFeedUrl(
    feedUrl: String,
    fallbackArtworkUrl: String = "",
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
        )
      dao.upsertPodcast(podcastEntity)

      val existingById = dao.getEpisodesForPodcast(feed.feedUrl).associateBy { it.id }
      val mergedEpisodes =
        feed.episodes.map { parsed ->
          val existing = existingById[parsed.id]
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
            downloadStatus = existing?.downloadStatus ?: DownloadStatus.NOT_DOWNLOADED,
            downloadProgress = existing?.downloadProgress ?: 0,
            localFilePath = existing?.localFilePath,
            fileSizeBytes = existing?.fileSizeBytes ?: 0L,
          )
        }
      dao.upsertEpisodes(mergedEpisodes)

      val autoDownloadResult =
        if (podcastEntity.autoDownloadEnabled) {
          downloadManager.downloadMatchingEpisodes(
            podcast = podcastEntity,
            episodes = mergedEpisodes.sortedByDescending { it.publishedAt },
            maxToEnqueue = 3,
          )
        } else {
          null
        }

      RefreshPodcastResult(
        podcast = podcastEntity,
        totalEpisodes = mergedEpisodes.size,
        autoDownloadResult = autoDownloadResult,
      )
    }
  }

  suspend fun refreshPodcast(feedUrl: String): Result<RefreshPodcastResult> =
    subscribeByFeedUrl(feedUrl)

  suspend fun refreshAllPodcasts(): Int {
    val podcasts = dao.getAllPodcasts()
    var refreshedCount = 0
    for (podcast in podcasts) {
      if (refreshPodcast(podcast.feedUrl).isSuccess) {
        refreshedCount++
      }
    }
    return refreshedCount
  }

  suspend fun unsubscribe(feedUrl: String) {
    downloadManager.deleteAllForPodcast(feedUrl)
    dao.deletePodcast(feedUrl)
  }

  suspend fun updateDownloadFilterSettings(
    feedUrl: String,
    filterEnabled: Boolean,
    minDurationMinutes: Int,
    autoDownloadEnabled: Boolean,
  ) {
    dao.updateDownloadSettings(
      feedUrl = feedUrl,
      filterEnabled = filterEnabled,
      minDurationMinutes = minDurationMinutes.coerceIn(0, 600),
      autoDownloadEnabled = autoDownloadEnabled,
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
  }
}
