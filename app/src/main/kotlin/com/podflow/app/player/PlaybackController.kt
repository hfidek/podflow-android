package com.podflow.app.player

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.podflow.app.R
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastDao
import com.podflow.app.data.model.AppLanguageManager
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.data.model.QueueOrderer
import com.podflow.app.download.EpisodeDownloadManager
import com.podflow.app.widget.PodcastWidgetUpdater
import com.podflow.app.widget.WidgetPlaybackSnapshot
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object PlaybackPrefs {
  private const val PREFS_NAME = "podflow_playback_prefs"
  private const val KEY_SPEED = "playback_speed"

  fun loadSpeed(context: Context): Float =
    context.applicationContext
      .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getFloat(KEY_SPEED, 1.0f)
      .coerceIn(0.5f, 3.0f)

  fun saveSpeed(context: Context, speed: Float) {
    val clamped = speed.coerceIn(0.5f, 3.0f)
    context.applicationContext
      .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putFloat(KEY_SPEED, clamped)
      .apply()
  }
}

/**
 * Slow-changing playback state observed across the app without triggering 500ms recompositions.
 */
data class PlaybackUiState(
  val currentEpisode: EpisodeEntity? = null,
  val currentPodcastTitle: String = "",
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val playbackSpeed: Float = 1.0f,
  val isPlayingOffline: Boolean = false,
  val errorMessage: String? = null,
)

/**
 * Fast-changing playback progress state observed only by components that render live seek/time bars.
 */
data class PlaybackPositionState(
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
)

class PlaybackController(
  private val context: Context,
  private val dao: PodcastDao,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val commandMutex = Mutex()

  private val _uiState = MutableStateFlow(PlaybackUiState(playbackSpeed = PlaybackPrefs.loadSpeed(context)))
  val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

  private val _positionState = MutableStateFlow(PlaybackPositionState())
  val positionState: StateFlow<PlaybackPositionState> = _positionState.asStateFlow()

  private var mediaController: MediaController? = null
  private var tickerJob: Job? = null
  private var isForegroundActive: Boolean = false

  private val playerListener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        _uiState.update { it.copy(isPlaying = isPlaying, errorMessage = null) }
        syncPositionFromController()
        if (isPlaying && isForegroundActive) {
          startProgressTicker()
        } else {
          stopProgressTicker()
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        val controller = mediaController ?: return
        val duration = controller.duration.takeIf { it > 0L } ?: _positionState.value.durationMs
        _positionState.update {
          it.copy(
            positionMs = controller.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
          )
        }
        _uiState.update {
          it.copy(
            isBuffering = playbackState == Player.STATE_BUFFERING,
          )
        }
      }

      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val nextId = mediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
        if (_uiState.value.currentEpisode?.id == nextId) return
        val controller = mediaController ?: return
        scope.launch {
          syncStateFromMediaId(controller, nextId)
        }
      }

      override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        _uiState.update { it.copy(playbackSpeed = playbackParameters.speed) }
      }

      override fun onPlayerError(error: PlaybackException) {
        val fallback = AppLanguageManager.createLocalizedContext(context).getString(R.string.msg_playback_failed)
        _uiState.update {
          it.copy(
            isPlaying = false,
            isBuffering = false,
            errorMessage = error.localizedMessage ?: fallback,
          )
        }
      }
    }

  /**
   * Controls whether the 500ms UI progress ticker is allowed to run.
   * Stopping it when PodFlow moves to the background eliminates unnecessary CPU wakeups.
   */
  fun setForegroundActive(active: Boolean) {
    isForegroundActive = active
    if (active) {
      syncPositionFromController()
      if (mediaController?.isPlaying == true) {
        startProgressTicker()
      }
    } else {
      stopProgressTicker()
    }
  }

  suspend fun ensureConnected(): MediaController {
    mediaController?.let { if (it.isConnected) return it }
    val token = SessionToken(context, ComponentName(context, PodcastPlaybackService::class.java))
    val controller = MediaController.Builder(context, token).buildAsync().await()
    controller.addListener(playerListener)
    mediaController = controller

    val activeId = controller.currentMediaItem?.mediaId
    if (!activeId.isNullOrBlank()) {
      syncStateFromMediaId(controller, activeId)
    } else {
      _uiState.update { it.copy(playbackSpeed = controller.playbackParameters.speed) }
    }
    return controller
  }

  private suspend fun syncStateFromMediaId(controller: MediaController, episodeId: String) {
    val withPodcast = withContext(Dispatchers.IO) { dao.getEpisodeWithPodcast(episodeId) } ?: return
    val durationMs =
      controller.duration.takeIf { d -> d > 0L }
        ?: (withPodcast.episode.durationSeconds * 1000L)
    _positionState.value =
      PlaybackPositionState(
        positionMs = controller.currentPosition.coerceAtLeast(0L),
        durationMs = durationMs,
      )
    _uiState.update {
      it.copy(
        currentEpisode = withPodcast.episode,
        currentPodcastTitle = withPodcast.podcast.title,
        isPlaying = controller.isPlaying,
        isBuffering = controller.playbackState == Player.STATE_BUFFERING,
        playbackSpeed = controller.playbackParameters.speed,
        isPlayingOffline =
          withPodcast.episode.downloadStatus == DownloadStatus.DOWNLOADED &&
            EpisodeDownloadManager.hasLocalFile(withPodcast.episode),
        errorMessage = null,
      )
    }
    if (controller.isPlaying && isForegroundActive) {
      startProgressTicker()
    }
  }

  /**
   * Plays [episode]. If a different unfinished episode was currently active, saves its
   * exact playback position and places it at the front of the Up Next queue so playback
   * automatically resumes where the user left off when [episode] finishes.
   */
  fun playEpisode(
    episode: EpisodeEntity,
    podcastTitle: String,
    requeuePreviousIfUnfinished: Boolean = true,
  ) {
    scope.launch {
      commandMutex.withLock {
        playEpisodeLocked(episode, podcastTitle, requeuePreviousIfUnfinished)
      }
    }
  }

  private suspend fun playEpisodeLocked(
    episode: EpisodeEntity,
    podcastTitle: String,
    requeuePreviousIfUnfinished: Boolean,
  ) {
    val controller =
      runCatching { ensureConnected() }
        .onFailure { err ->
          val fallback = AppLanguageManager.createLocalizedContext(context).getString(R.string.msg_player_connect_failed)
          _uiState.update { it.copy(errorMessage = err.localizedMessage ?: fallback) }
        }
        .getOrNull() ?: return

    // If tapping the currently loaded episode, toggle play/pause
    if (controller.currentMediaItem?.mediaId == episode.id && controller.playbackState != Player.STATE_IDLE) {
      if (controller.isPlaying) controller.pause() else controller.play()
      return
    }

    val previousId = controller.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
    val previousPosMs = controller.currentPosition.coerceAtLeast(0L)
    val previousDurMs =
      controller.duration.takeIf { it > 0L }
        ?: ((_uiState.value.currentEpisode?.durationSeconds ?: 0L) * 1000L)
    val previousReachedEnd =
      controller.playbackState == Player.STATE_ENDED ||
        (previousDurMs > 0L && previousPosMs >= previousDurMs - 15_000L)

    // Persist previous episode position and update queue atomically before switching
    val freshEpisode =
      withContext(Dispatchers.IO) {
        if (previousId != null) {
          dao.updatePlaybackProgress(
            episodeId = previousId,
            positionMs = if (previousReachedEnd) previousDurMs else previousPosMs,
            isPlayed = previousReachedEnd,
          )
        }

        val currentQueue = dao.getQueueEpisodeIds()
        val updatedQueue =
          if (requeuePreviousIfUnfinished) {
            QueueOrderer.onSwitchEpisode(
              currentQueueIds = currentQueue,
              previousEpisodeId = previousId,
              newEpisodeId = episode.id,
              previousPositionMs = previousPosMs,
              previousDurationMs = previousDurMs,
              previousIsPlayed = previousReachedEnd,
            )
          } else {
            QueueOrderer.remove(currentQueue, episode.id)
          }
        dao.replaceQueue(updatedQueue)
        dao.getEpisode(episode.id) ?: episode
      }

    val prepared = EpisodeMediaFactory.build(freshEpisode, podcastTitle)

    _positionState.value =
      PlaybackPositionState(
        positionMs = prepared.startPositionMs,
        durationMs = freshEpisode.durationSeconds * 1000L,
      )
    _uiState.update {
      it.copy(
        currentEpisode = freshEpisode,
        currentPodcastTitle = podcastTitle,
        isBuffering = true,
        isPlayingOffline = prepared.isOffline,
        errorMessage = null,
      )
    }

    if (!controller.isCommandAvailable(Player.COMMAND_SET_MEDIA_ITEM)) {
      val msg = AppLanguageManager.createLocalizedContext(context).getString(R.string.msg_player_unavailable)
      _uiState.update {
        it.copy(
          isBuffering = false,
          errorMessage = msg,
        )
      }
      return
    }

    controller.setMediaItem(prepared.mediaItem, prepared.startPositionMs)
    controller.setPlaybackSpeed(_uiState.value.playbackSpeed)
    controller.prepare()
    controller.play()
  }

  fun skipToNextInQueue() {
    scope.launch {
      commandMutex.withLock {
        val next =
          withContext(Dispatchers.IO) {
            val queue = dao.getQueueEpisodeIds()
            val (nextId, remaining) = QueueOrderer.popNext(queue)
            if (nextId == null) return@withContext null
            dao.replaceQueue(remaining)
            dao.getEpisodeWithPodcast(nextId)
          } ?: return@withLock

        playEpisodeLocked(
          episode = next.episode,
          podcastTitle = next.podcast.title,
          requeuePreviousIfUnfinished = false,
        )
      }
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
    _positionState.update { it.copy(positionMs = clamped) }
    persistSeekProgress(clamped)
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
    PlaybackPrefs.saveSpeed(context, clamped)
    mediaController?.setPlaybackSpeed(clamped)
    _uiState.update { it.copy(playbackSpeed = clamped) }
  }

  private fun syncPositionFromController() {
    val controller = mediaController ?: return
    if (!controller.isConnected) return
    val pos = controller.currentPosition.coerceAtLeast(0L)
    val dur = controller.duration.takeIf { it > 0L } ?: _positionState.value.durationMs
    _positionState.value = PlaybackPositionState(positionMs = pos, durationMs = dur)
  }

  private fun startProgressTicker() {
    if (!isForegroundActive) return
    tickerJob?.cancel()
    tickerJob =
      scope.launch {
        while (isActive && isForegroundActive) {
          syncPositionFromController()
          delay(500L)
        }
      }
  }

  private fun stopProgressTicker() {
    tickerJob?.cancel()
    tickerJob = null
  }

  private fun persistSeekProgress(positionMs: Long) {
    val controller = mediaController ?: return
    val episode = _uiState.value.currentEpisode ?: return
    val durationMs = controller.duration.takeIf { it > 0L } ?: (episode.durationSeconds * 1000L)
    val reachedEnd = durationMs > 0L && positionMs >= durationMs - 15_000L

    scope.launch(Dispatchers.IO) {
      dao.updatePlaybackProgress(
        episodeId = episode.id,
        positionMs = if (reachedEnd) durationMs else positionMs,
        isPlayed = reachedEnd,
      )
      val hasUpNext = dao.getQueueEpisodeIds().isNotEmpty()
      val state = _uiState.value
      PodcastWidgetUpdater.updateAllWidgetsAsync(
        context = context,
        snapshot =
          WidgetPlaybackSnapshot(
            episodeId = episode.id,
            episodeTitle = episode.title,
            podcastTitle = state.currentPodcastTitle,
            artworkUrl = episode.artworkUrl,
            isPlaying = state.isPlaying && !reachedEnd,
            positionMs = if (reachedEnd) durationMs else positionMs,
            durationMs = durationMs,
            hasUpNext = hasUpNext,
          ),
      )
    }
  }

  companion object {
    val SUPPORTED_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
  }
}
