package com.podflow.app.player

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.download.EpisodeDownloadManager
import java.io.File

data class PreparedEpisodeMedia(
  val mediaItem: MediaItem,
  val startPositionMs: Long,
  val isOffline: Boolean,
)

object EpisodeMediaFactory {
  private const val COMPLETED_MARGIN_MS = 15_000L

  fun build(episode: EpisodeEntity, podcastTitle: String): PreparedEpisodeMedia {
    val localAvailable =
      episode.downloadStatus == DownloadStatus.DOWNLOADED && EpisodeDownloadManager.hasLocalFile(episode)
    val mediaUri: Uri =
      if (localAvailable) {
        Uri.fromFile(File(episode.localFilePath!!))
      } else {
        episode.audioUrl.toUri()
      }

    val metadata =
      MediaMetadata.Builder()
        .setTitle(episode.title)
        .setArtist(podcastTitle)
        .setAlbumTitle(podcastTitle)
        .apply {
          if (episode.artworkUrl.isNotBlank()) {
            setArtworkUri(episode.artworkUrl.toUri())
          }
        }
        .build()

    val mediaItem =
      MediaItem.Builder()
        .setMediaId(episode.id)
        .setUri(mediaUri)
        .setMediaMetadata(metadata)
        .build()

    val durationMs = episode.durationSeconds * 1000L
    val startPosition =
      if (episode.isPlayed || (durationMs > 0L && episode.playbackPositionMs >= durationMs - COMPLETED_MARGIN_MS)) {
        0L
      } else {
        episode.playbackPositionMs.coerceAtLeast(0L)
      }

    return PreparedEpisodeMedia(
      mediaItem = mediaItem,
      startPositionMs = startPosition,
      isOffline = localAvailable,
    )
  }
}
