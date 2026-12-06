package com.podflow.app.download

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastDao
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.data.model.GlobalSettingsStore
import com.podflow.app.data.model.OfflineRetentionMode
import com.podflow.app.data.model.OfflineRetentionPolicy
import com.podflow.app.data.model.PodcastSettingsResolver
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface DownloadRequestResult {
  data object Enqueued : DownloadRequestResult

  data object AlreadyDownloaded : DownloadRequestResult

  data class BlockedByDurationFilter(
    val minDurationMinutes: Int,
    val eligibility: DownloadFilterPolicy.Eligibility,
  ) : DownloadRequestResult
}

data class BatchDownloadResult(
  val enqueuedCount: Int,
  val skippedTooShortCount: Int,
  val skippedUnknownDurationCount: Int,
  val skippedTooOldCount: Int = 0,
)

class EpisodeDownloadManager(
  private val context: Context,
  private val dao: PodcastDao,
  private val globalSettingsStore: GlobalSettingsStore = GlobalSettingsStore(context),
) {
  private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

  suspend fun enqueueDownload(
    episode: EpisodeEntity,
    podcast: PodcastEntity,
    bypassDurationFilter: Boolean = false,
  ): DownloadRequestResult {
    if (episode.downloadStatus == DownloadStatus.DOWNLOADED && hasLocalFile(episode)) {
      return DownloadRequestResult.AlreadyDownloaded
    }

    val effective = PodcastSettingsResolver.resolve(podcast, globalSettingsStore.current())

    if (!bypassDurationFilter) {
      val eligibility =
        DownloadFilterPolicy.evaluate(
          episodeDurationSeconds = episode.durationSeconds,
          filterEnabled = effective.downloadFilterEnabled,
          minDurationMinutes = effective.minDownloadDurationMinutes,
        )
      if (eligibility != DownloadFilterPolicy.Eligibility.ELIGIBLE) {
        return DownloadRequestResult.BlockedByDurationFilter(
          minDurationMinutes = effective.minDownloadDurationMinutes,
          eligibility = eligibility,
        )
      }
    }

    dao.updateDownloadState(
      episodeId = episode.id,
      status = DownloadStatus.QUEUED,
      progress = 0,
      localFilePath = null,
      fileSizeBytes = 0L,
    )

    val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    val request =
      OneTimeWorkRequestBuilder<EpisodeDownloadWorker>()
        .setConstraints(constraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .setInputData(workDataOf(EpisodeDownloadWorker.KEY_EPISODE_ID to episode.id))
        .addTag(TAG_EPISODE_DOWNLOAD)
        .build()

    workManager.enqueueUniqueWork(
      EpisodeDownloadWorker.uniqueWorkName(episode.id),
      ExistingWorkPolicy.REPLACE,
      request,
    )
    return DownloadRequestResult.Enqueued
  }

  suspend fun downloadMatchingEpisodes(
    podcast: PodcastEntity,
    episodes: List<EpisodeEntity>,
    maxToEnqueue: Int = 5,
  ): BatchDownloadResult {
    val effective = PodcastSettingsResolver.resolve(podcast, globalSettingsStore.current())
    val sortedEpisodes = episodes.sortedByDescending { it.publishedAt }
    val limit =
      if (effective.retentionMode == OfflineRetentionMode.BY_QUANTITY) {
        val activeCount =
          sortedEpisodes.count {
            (it.downloadStatus == DownloadStatus.DOWNLOADED && hasLocalFile(it)) ||
              it.downloadStatus == DownloadStatus.DOWNLOADING ||
              it.downloadStatus == DownloadStatus.QUEUED
          }
        (effective.retentionMaxCount.coerceAtLeast(1) - activeCount).coerceAtLeast(0)
      } else {
        OfflineRetentionPolicy.maxBatchDownloadCount(
          mode = effective.retentionMode,
          maxCount = effective.retentionMaxCount,
          defaultLimit = maxToEnqueue,
        )
      }

    var enqueued = 0
    var skippedShort = 0
    var skippedUnknown = 0
    var skippedTooOld = 0
    val now = System.currentTimeMillis()

    for (episode in sortedEpisodes) {
      if (enqueued >= limit) break
      if (episode.isPlayed) continue
      if (episode.downloadStatus == DownloadStatus.DOWNLOADED && hasLocalFile(episode)) continue
      if (episode.downloadStatus == DownloadStatus.DOWNLOADING || episode.downloadStatus == DownloadStatus.QUEUED) continue

      if (
        !OfflineRetentionPolicy.isWithinRetentionAge(
          episodePublishedAt = episode.publishedAt,
          mode = effective.retentionMode,
          maxDays = effective.retentionMaxDays,
          nowMillis = now,
        )
      ) {
        skippedTooOld++
        continue
      }

      when (
        val result =
          enqueueDownload(
            episode = episode,
            podcast = podcast,
            bypassDurationFilter = false,
          )
      ) {
        is DownloadRequestResult.Enqueued -> enqueued++
        is DownloadRequestResult.AlreadyDownloaded -> Unit
        is DownloadRequestResult.BlockedByDurationFilter -> {
          when (result.eligibility) {
            DownloadFilterPolicy.Eligibility.TOO_SHORT -> skippedShort++
            DownloadFilterPolicy.Eligibility.UNKNOWN_DURATION -> skippedUnknown++
            DownloadFilterPolicy.Eligibility.ELIGIBLE -> Unit
          }
        }
      }
    }

    return BatchDownloadResult(
      enqueuedCount = enqueued,
      skippedTooShortCount = skippedShort,
      skippedUnknownDurationCount = skippedUnknown,
      skippedTooOldCount = skippedTooOld,
    )
  }

  suspend fun enforceRetentionPolicy(
    podcast: PodcastEntity,
    protectedEpisodeId: String? = null,
  ): Int {
    val effective = PodcastSettingsResolver.resolve(podcast, globalSettingsStore.current())
    if (effective.retentionMode == OfflineRetentionMode.UNLIMITED) return 0
    val episodes = dao.getEpisodesForPodcast(podcast.feedUrl)
    val toPrune =
      OfflineRetentionPolicy.episodesToPrune(
        episodes = episodes,
        mode = effective.retentionMode,
        maxCount = effective.retentionMaxCount,
        maxDays = effective.retentionMaxDays,
        protectedEpisodeId = protectedEpisodeId,
      )
    for (episode in toPrune) {
      deleteDownload(episode.id)
    }
    return toPrune.size
  }

  suspend fun cancelDownload(episodeId: String) {
    workManager.cancelUniqueWork(EpisodeDownloadWorker.uniqueWorkName(episodeId))
    deleteLocalFiles(episodeId, dao.getEpisode(episodeId)?.localFilePath)
    dao.clearDownload(episodeId)
  }

  suspend fun deleteDownload(episodeId: String) {
    val episode = dao.getEpisode(episodeId)
    workManager.cancelUniqueWork(EpisodeDownloadWorker.uniqueWorkName(episodeId))
    deleteLocalFiles(episodeId, episode?.localFilePath)
    dao.clearDownload(episodeId)
  }

  suspend fun deleteAllForPodcast(feedUrl: String) {
    val episodes = dao.getEpisodesForPodcast(feedUrl)
    for (episode in episodes) {
      workManager.cancelUniqueWork(EpisodeDownloadWorker.uniqueWorkName(episode.id))
      deleteLocalFiles(episode.id, episode.localFilePath)
    }
  }

  fun findExistingDownloadedFile(episodeId: String): File? {
    val dir = File(context.filesDir, EpisodeDownloadWorker.DOWNLOADS_FOLDER)
    val file = File(dir, "$episodeId.audio")
    return if (file.exists() && file.length() > 0L) file else null
  }

  /**
   * Scans the offline downloads directory once and returns a map of episodeId -> non-empty audio File.
   * Avoids hundreds/thousands of per-episode File.exists() syscalls during RSS feed refreshes.
   */
  suspend fun listDownloadedFilesById(): Map<String, File> =
    withContext(Dispatchers.IO) {
      val dir = File(context.filesDir, EpisodeDownloadWorker.DOWNLOADS_FOLDER)
      val files = dir.listFiles() ?: return@withContext emptyMap()
      val result = HashMap<String, File>(files.size)
      for (file in files) {
        val name = file.name
        if (name.endsWith(".audio") && file.isFile && file.length() > 0L) {
          result[name.removeSuffix(".audio")] = file
        }
      }
      result
    }

  private suspend fun deleteLocalFiles(episodeId: String, localFilePath: String?) =
    withContext(Dispatchers.IO) {
      localFilePath?.let { runCatching { File(it).delete() } }
      val dir = File(context.filesDir, EpisodeDownloadWorker.DOWNLOADS_FOLDER)
      runCatching { File(dir, "$episodeId.audio").delete() }
      runCatching { File(dir, "$episodeId.audio.part").delete() }
    }

  companion object {
    const val TAG_EPISODE_DOWNLOAD = "podflow_episode_download"

    fun hasLocalFile(episode: EpisodeEntity): Boolean {
      val path = episode.localFilePath ?: return false
      val file = File(path)
      return file.exists() && file.length() > 0L
    }
  }
}
