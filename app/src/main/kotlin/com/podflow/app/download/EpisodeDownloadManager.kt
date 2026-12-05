package com.podflow.app.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastDao
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.data.model.DownloadStatus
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
)

class EpisodeDownloadManager(
  private val context: Context,
  private val dao: PodcastDao,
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

    if (!bypassDurationFilter) {
      val eligibility =
        DownloadFilterPolicy.evaluate(
          episodeDurationSeconds = episode.durationSeconds,
          filterEnabled = podcast.downloadFilterEnabled,
          minDurationMinutes = podcast.minDownloadDurationMinutes,
        )
      if (eligibility != DownloadFilterPolicy.Eligibility.ELIGIBLE) {
        return DownloadRequestResult.BlockedByDurationFilter(
          minDurationMinutes = podcast.minDownloadDurationMinutes,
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
    var enqueued = 0
    var skippedShort = 0
    var skippedUnknown = 0

    for (episode in episodes) {
      if (enqueued >= maxToEnqueue) break
      if (episode.isPlayed) continue
      if (episode.downloadStatus == DownloadStatus.DOWNLOADED && hasLocalFile(episode)) continue
      if (episode.downloadStatus == DownloadStatus.DOWNLOADING || episode.downloadStatus == DownloadStatus.QUEUED) continue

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
    )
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
