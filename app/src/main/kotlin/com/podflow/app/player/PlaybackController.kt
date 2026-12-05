package com.podflow.app.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastDao
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.download.EpisodeDownloadManager
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
  val currentEpisode: EpisodeEntity? = null,
  val currentPodcastTitle: String = "",
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val playbackSpeed: Float = 1.0f,
  val isPlayingOffline: Boolean = false,
  val errorMessage: String? = null,
)

class PlaybackController(
  private val context: Context,
  private val dao: PodcastDao,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val _uiState = MutableStateFlow(PlaybackUiState())
  val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

  private var mediaController: MediaController? = null
  private var tickerJob: Job? = null
  private var lastSavedAtMs: Long = 0L

  private val playerListener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        _uiState.update { it.copy(isPlaying = isPlaying, errorMessage = null) }
        if (isPlaying) {
          startProgressTicker()
        } else {
          stopProgressTicker()
          persistProgressNow()
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        val controller = mediaController ?: return
        val duration = controller.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
        _uiState.update {
          it.copy(
            isBuffering = playbackState == Player.STATE_BUFFERING,
            durationMs = duration,
          )
        }
        if (playbackState == Player.STATE_ENDED) {
          persistProgressNow(forcePlayed = true)
        }
      }

      override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        _uiState.update { it.copy(playbackSpeed = playbackParameters.speed) }
      }

      override fun onPlayerError(error: PlaybackException) {
        _uiState.update {
          it.copy(
            isPlaying = false,
            isBuffering = false,
            errorMessage = error.localizedMessage ?: "Audio playback failed",
          )
        }
      }
    }

  suspend fun ensureConnected(): MediaController {
    mediaController?.let { if (it.isConnected) return it }
    val token = SessionToken(context, ComponentName(context, PodcastPlaybackService::class.java))
    val controller = MediaController.Builder(context, token).buildAsync().await()
    controller.addListener(playerListener)
    mediaController = controller

    // Restore state if a session was already active in the background
    val activeId = controller.currentMediaItem?.mediaId
    if (!activeId.isNullOrBlank()) {
      val withPodcast = dao.getEpisodeWithPodcast(activeId)
      if (withPodcast != null) {
        _uiState.update {
          it.copy(
            currentEpisode = withPodcast.episode,
            currentPodcastTitle = withPodcast.podcast.title,
            isPlaying = controller.isPlaying,
            isBuffering = controller.playbackState == Player.STATE_BUFFERING,
            positionMs = controller.currentPosition.coerceAtLeast(0L),
            durationMs =
              controller.duration.takeIf { d -> d > 0L }
                ?: (withPodcast.episode.durationSeconds * 1000L),
            playbackSpeed = controller.playbackParameters.speed,
            isPlayingOffline =
              withPodcast.episode.downloadStatus == DownloadStatus.DOWNLOADED &&
                EpisodeDownloadManager.hasLocalFile(withPodcast.episode),
          )
        }
        if (controller.isPlaying) startProgressTicker()
      }
    }
    return controller
  }

  fun playEpisode(episode: EpisodeEntity, podcastTitle: String) {
    scope.launch {
      val controller =
        runCatching { ensureConnected() }
          .onFailure { err ->
            _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Could not connect to player") }
          }
          .getOrNull() ?: return@launch

      // If tapping the currently loaded episode, toggle play/pause
      if (controller.currentMediaItem?.mediaId == episode.id && controller.playbackState != Player.STATE_IDLE) {
        if (controller.isPlaying) controller.pause() else controller.play()
        return@launch
      }

      // Persist previous episode's progress before switching
      persistProgressNow()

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
        if (episode.isPlayed || (durationMs > 0L && episode.playbackPositionMs >= durationMs - 15_000L)) {
          0L
        } else {
          episode.playbackPositionMs.coerceAtLeast(0L)
        }

      _uiState.update {
        it.copy(
          currentEpisode = episode,
          currentPodcastTitle = podcastTitle,
          isBuffering = true,
          positionMs = startPosition,
          durationMs = durationMs,
          isPlayingOffline = localAvailable,
          errorMessage = null,
        )
      }

      controller.setMediaItem(mediaItem, startPosition)
      controller.setPlaybackSpeed(_uiState.value.playbackSpeed)
      controller.prepare()
      controller.play()
    }
  }

  fun togglePlayPause() {
    val controller = mediaController ?: return
    if (controller.isPlaying) {
      controller.pause()
    } else {
      if (controller.playbackState == Player.STATE_ENDED) {
        controller.seekTo(0L)
      }
      controller.play()
    }
  }

  fun seekTo(positionMs: Long) {
    val controller = mediaController ?: return
    val clamped = positionMs.coerceAtLeast(0L)
    controller.seekTo(clamped)
    _uiState.update { it.copy(positionMs = clamped) }
    persistProgressNow()
  }

  fun skipBackward(millis: Long = 15_000L) {
    val controller = mediaController ?: return
    val target = (controller.currentPosition - millis).coerceAtLeast(0L)
    seekTo(target)
  }

  fun skipForward(millis: Long = 30_000L) {
    val controller = mediaController ?: return
    val duration = controller.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
    val target = (controller.currentPosition + millis).coerceAtMost(duration)
    seekTo(target)
  }

  fun setPlaybackSpeed(speed: Float) {
    val clamped = speed.coerceIn(0.5f, 3.0f)
    mediaController?.setPlaybackSpeed(clamped)
    _uiState.update { it.copy(playbackSpeed = clamped) }
  }

  fun cyclePlaybackSpeed() {
    val speeds = SUPPORTED_SPEEDS
    val current = _uiState.value.playbackSpeed
    val nextIndex = (speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.05f } + 1) % speeds.size
    setPlaybackSpeed(speeds[nextIndex])
  }

  fun clearError() {
    _uiState.update { it.copy(errorMessage = null) }
  }

  private fun startProgressTicker() {
    tickerJob?.cancel()
    tickerJob =
      scope.launch {
        while (isActive) {
          val controller = mediaController
          if (controller != null && controller.isConnected) {
            val pos = controller.currentPosition.coerceAtLeast(0L)
            val dur = controller.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
            _uiState.update { it.copy(positionMs = pos, durationMs = dur) }
            val now = System.currentTimeMillis()
            if (now - lastSavedAtMs >= 5_000L) {
              lastSavedAtMs = now
              persistProgressNow()
            }
          }
          delay(500L)
        }
      }
  }

  private fun stopProgressTicker() {
    tickerJob?.cancel()
    tickerJob = null
  }

  private fun persistProgressNow(forcePlayed: Boolean = false) {
    val controller = mediaController ?: return
    val episode = _uiState.value.currentEpisode ?: return
    val positionMs = controller.currentPosition.coerceAtLeast(0L)
    val durationMs = controller.duration.takeIf { it > 0L } ?: (episode.durationSeconds * 1000L)
    val reachedEnd = forcePlayed || (durationMs > 0L && positionMs >= durationMs - 15_000L)

    scope.launch(Dispatchers.IO) {
      dao.updatePlaybackProgress(
        episodeId = episode.id,
        positionMs = if (reachedEnd) durationMs else positionMs,
        isPlayed = reachedEnd,
      )
    }
  }

  companion object {
    val SUPPORTED_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
  }
}
