package com.podflow.app.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.podflow.app.PodFlowApplication
import com.podflow.app.R
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.model.AppLanguageManager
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

      // Promote to a foreground data-sync worker so Android won't kill long podcast downloads at 10 min
      runCatching { setForeground(createForegroundInfo(episode.title, 0)) }

      val existingPartBytes = if (partFile.exists()) partFile.length().coerceAtLeast(0L) else 0L

      dao.updateDownloadState(
        episodeId = episodeId,
        status = DownloadStatus.DOWNLOADING,
        progress = 0,
        localFilePath = null,
        fileSizeBytes = existingPartBytes,
      )

      try {
        val requestBuilder = Request.Builder().url(episode.audioUrl).get()
        if (existingPartBytes > 0L) {
          requestBuilder.header("Range", "bytes=$existingPartBytes-")
        }

        NetworkClient.okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
          // Handle stale/corrupt partial file if server rejects Range
          if (response.code == 416 && existingPartBytes > 0L) {
            partFile.delete()
            return@withContext if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
          }
          if (!response.isSuccessful) {
            throw HttpStatusException(response.code, "HTTP ${response.code} while downloading episode")
          }

          val body = response.body ?: throw IOException("Empty audio response body")
          val isResuming = response.code == 206 && existingPartBytes > 0L
          val remainingBytes = body.contentLength()
          val totalLength =
            if (remainingBytes > 0L) {
              if (isResuming) existingPartBytes + remainingBytes else remainingBytes
            } else {
              -1L
            }

          // Guard against filling up device storage
          val neededBytes = (if (remainingBytes > 0L) remainingBytes else 0L) + MIN_FREE_SPACE_BUFFER_BYTES
          if (downloadsDir.usableSpace < neededBytes) {
            throw InsufficientStorageException("Not enough free storage space to download episode")
          }

          var downloadedBytes = if (isResuming) existingPartBytes else 0L
          var lastReportedProgress = -1
          var lastUpdateMs = 0L

          body.byteStream().use { input ->
            FileOutputStream(partFile, /* append= */ isResuming).use { output ->
              val buffer = ByteArray(32 * 1024)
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
                  if (totalLength > 0L) {
                    ((downloadedBytes * 100L) / totalLength).toInt().coerceIn(0, 99)
                  } else {
                    0
                  }
                if (progress != lastReportedProgress && (progress - lastReportedProgress >= 2 || now - lastUpdateMs >= 750L)) {
                  lastReportedProgress = progress
                  lastUpdateMs = now
                  dao.updateDownloadState(
                    episodeId = episodeId,
                    status = DownloadStatus.DOWNLOADING,
                    progress = progress,
                    localFilePath = null,
                    fileSizeBytes = downloadedBytes,
                  )
                  runCatching { setForeground(createForegroundInfo(episode.title, progress)) }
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

          // Enforce per-podcast offline retention using the shared app container manager
          val podcast = dao.getPodcast(episode.podcastFeedUrl)
          if (podcast != null) {
            val manager =
              (applicationContext as? PodFlowApplication)?.container?.downloadManager
                ?: EpisodeDownloadManager(applicationContext, dao)
            manager.enforceRetentionPolicy(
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
      } catch (e: IOException) {
        val isRetryableHttp = (e as? HttpStatusException)?.let { it.code >= 500 || it.code == 429 || it.code == 408 } ?: true
        if (isRetryableHttp && runAttemptCount < MAX_RETRY_ATTEMPTS) {
          // Keep partFile on disk so the retry resumes via HTTP Range
          dao.updateDownloadState(
            episodeId = episodeId,
            status = DownloadStatus.QUEUED,
            progress = 0,
            localFilePath = null,
            fileSizeBytes = partFile.takeIf { it.exists() }?.length() ?: 0L,
          )
          Result.retry()
        } else {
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

  private fun createForegroundInfo(episodeTitle: String, progress: Int): ForegroundInfo {
    val localized = AppLanguageManager.createLocalizedContext(applicationContext)
    ensureNotificationChannel(localized)
    val notification =
      NotificationCompat.Builder(applicationContext, DOWNLOAD_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_widget_podcast)
        .setContentTitle(localized.getString(R.string.download_notif_title))
        .setContentText(episodeTitle)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setProgress(100, progress, progress <= 0)
        .build()

    val notificationId = NOTIFICATION_ID_BASE + (id.hashCode() and 0x0FFF)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
      ForegroundInfo(notificationId, notification)
    }
  }

  private fun ensureNotificationChannel(localized: Context) {
    val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (manager.getNotificationChannel(DOWNLOAD_CHANNEL_ID) != null) return
    val channel =
      NotificationChannel(
        DOWNLOAD_CHANNEL_ID,
        localized.getString(R.string.download_notif_channel_name),
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = localized.getString(R.string.download_notif_channel_desc)
      }
    manager.createNotificationChannel(channel)
  }

  private class HttpStatusException(val code: Int, message: String) : IOException(message)

  private class InsufficientStorageException(message: String) : Exception(message)

  companion object {
    const val KEY_EPISODE_ID = "episode_id"
    const val DOWNLOADS_FOLDER = "podcast_downloads"
    private const val DOWNLOAD_CHANNEL_ID = "podflow_downloads"
    private const val NOTIFICATION_ID_BASE = 4100
    private const val MAX_RETRY_ATTEMPTS = 3
    private const val MIN_FREE_SPACE_BUFFER_BYTES = 50L * 1024L * 1024L

    fun uniqueWorkName(episodeId: String): String = "podflow_download_$episodeId"
  }
}
