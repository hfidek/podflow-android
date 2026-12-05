package com.podflow.app.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.data.remote.NetworkClient
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

class EpisodeDownloadWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result =
    withContext(Dispatchers.IO) {
      val episodeId = inputData.getString(KEY_EPISODE_ID) ?: return@withContext Result.failure()
      val dao = PodFlowDatabase.getInstance(applicationContext).podcastDao()
      val episode = dao.getEpisode(episodeId) ?: return@withContext Result.failure()

      val downloadsDir = File(applicationContext.filesDir, DOWNLOADS_FOLDER).apply { mkdirs() }
      val targetFile = File(downloadsDir, "$episodeId.audio")
      val partFile = File(downloadsDir, "$episodeId.audio.part")

      dao.updateDownloadState(
        episodeId = episodeId,
        status = DownloadStatus.DOWNLOADING,
        progress = 0,
        localFilePath = null,
        fileSizeBytes = 0L,
      )

      try {
        val request = Request.Builder().url(episode.audioUrl).get().build()
        NetworkClient.okHttpClient.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code} while downloading episode")
          }
          val body = response.body ?: throw IOException("Empty audio response body")
          val contentLength = body.contentLength()
          var downloadedBytes = 0L
          var lastReportedProgress = -1
          var lastUpdateMs = 0L

          body.byteStream().use { input ->
            FileOutputStream(partFile).use { output ->
              val buffer = ByteArray(16 * 1024)
              while (true) {
                if (isStopped) {
                  throw CancellationException("Download stopped by user")
                }
                val bytesRead = input.read(buffer)
                if (bytesRead == -1) break
                output.write(buffer, 0, bytesRead)
                downloadedBytes += bytesRead

                val now = System.currentTimeMillis()
                val progress =
                  if (contentLength > 0L) {
                    ((downloadedBytes * 100L) / contentLength).toInt().coerceIn(0, 99)
                  } else {
                    0
                  }
                if (progress != lastReportedProgress && (progress - lastReportedProgress >= 2 || now - lastUpdateMs >= 500L)) {
                  lastReportedProgress = progress
                  lastUpdateMs = now
                  dao.updateDownloadState(
                    episodeId = episodeId,
                    status = DownloadStatus.DOWNLOADING,
                    progress = progress,
                    localFilePath = null,
                    fileSizeBytes = downloadedBytes,
                  )
                }
              }
              output.flush()
            }
          }

          if (targetFile.exists()) {
            targetFile.delete()
          }
          if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
          }

          dao.updateDownloadState(
            episodeId = episodeId,
            status = DownloadStatus.DOWNLOADED,
            progress = 100,
            localFilePath = targetFile.absolutePath,
            fileSizeBytes = targetFile.length(),
          )

          // Enforce per-podcast offline retention (keep by quantity or days old)
          val podcast = dao.getPodcast(episode.podcastFeedUrl)
          if (podcast != null) {
            EpisodeDownloadManager(applicationContext, dao).enforceRetentionPolicy(
              podcast = podcast,
              protectedEpisodeId = episodeId,
            )
          }
        }
        Result.success()
      } catch (cancelled: CancellationException) {
        partFile.delete()
        dao.clearDownload(episodeId)
        throw cancelled
      } catch (_: Exception) {
        partFile.delete()
        dao.updateDownloadState(
          episodeId = episodeId,
          status = DownloadStatus.FAILED,
          progress = 0,
          localFilePath = null,
          fileSizeBytes = 0L,
        )
        Result.failure()
      }
    }

  companion object {
    const val KEY_EPISODE_ID = "episode_id"
    const val DOWNLOADS_FOLDER = "podcast_downloads"

    fun uniqueWorkName(episodeId: String): String = "podflow_download_$episodeId"
  }
}
