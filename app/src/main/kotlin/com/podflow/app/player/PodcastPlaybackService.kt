package com.podflow.app.player

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.podflow.app.MainActivity
import com.podflow.app.PodFlowApplication
import com.podflow.app.data.backup.CloudAutoBackupManager
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.model.ListeningStatsAggregator
import com.podflow.app.data.model.QueueOrderer
import com.podflow.app.widget.PodcastWidgetUpdater
import com.podflow.app.widget.WidgetPlaybackSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PodcastPlaybackService : MediaSessionService() {

  private var mediaSession: MediaSession? = null
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private var statsTickerJob: Job? = null
  private var lastStatsTickRealtimeMs: Long = 0L
  private var activeEpisodeIdForStats: String? = null
  private var pendingListeningMs: Long = 0L
  private var pendingSpeedSavedMs: Long = 0L

  @OptIn(UnstableApi::class)
  override fun onCreate() {
    super.onCreate()
    val audioAttributes =
      AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
        .build()

    val player =
      ExoPlayer.Builder(this)
        .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
        .setHandleAudioBecomingNoisy(true)
        .setSeekBackIncrementMs(15_000L)
        .setSeekForwardIncrementMs(30_000L)
        .build()

    player.addListener(
      object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
          if (isPlaying) {
            startStatsTracking(player)
          } else {
            stopAndFlushStats(player)
            if (player.playbackState != Player.STATE_ENDED) {
              persistCurrentPosition(player)
            }
          }
          syncWidgetFromPlayer(player)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          if (playbackState == Player.STATE_ENDED) {
            stopAndFlushStats(player)
            handleEpisodeEnded(player)
          } else if (playbackState == Player.STATE_READY) {
            syncWidgetFromPlayer(player)
          }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
          flushPendingStats()
          activeEpisodeIdForStats = mediaItem?.mediaId?.takeIf { it.isNotBlank() }
          lastStatsTickRealtimeMs = SystemClock.elapsedRealtime()
          if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
            persistCurrentPosition(player)
          }
          syncWidgetFromPlayer(player)
        }

        override fun onPositionDiscontinuity(
          oldPosition: Player.PositionInfo,
          newPosition: Player.PositionInfo,
          reason: Int,
        ) {
          if (reason == Player.DISCONTINUITY_REASON_SEEK && oldPosition.mediaItemIndex == newPosition.mediaItemIndex) {
            val episodeId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
            val deltaMs = newPosition.positionMs - oldPosition.positionMs
            // Count forward skips >= 3 seconds (e.g. +30s skip, ad skips from app/widget/lock screen)
            if (deltaMs >= 3_000L) {
              val cappedDelta = deltaMs.coerceAtMost(MAX_SINGLE_SKIP_CREDIT_MS)
              recordSkipTimeSaved(episodeId, cappedDelta)
            }
          }
        }
      }
    )

    val launchIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val sessionActivityPendingIntent =
      PendingIntent.getActivity(
        this,
        0,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    mediaSession =
      MediaSession.Builder(this, player)
        .setSessionActivity(sessionActivityPendingIntent)
        .build()
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

  override fun onTaskRemoved(rootIntent: Intent?) {
    val player = mediaSession?.player
    if (player != null) {
      stopAndFlushStats(player)
      persistCurrentPosition(player)
      if (!player.playWhenReady || player.mediaItemCount == 0) {
        stopSelf()
      }
    }
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    mediaSession?.let { session ->
      stopAndFlushStats(session.player)
      persistCurrentPosition(session.player)
      session.player.release()
      session.release()
    }
    mediaSession = null
    statsTickerJob?.cancel()
    mainScope.cancel()
    serviceScope.cancel()
    super.onDestroy()
  }

  private fun startStatsTracking(player: Player) {
    activeEpisodeIdForStats = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
    lastStatsTickRealtimeMs = SystemClock.elapsedRealtime()
    statsTickerJob?.cancel()
    statsTickerJob =
      mainScope.launch {
        var ticksSinceFlush = 0
        while (isActive) {
          delay(2_000L)
          if (!player.isPlaying) continue
          val now = SystemClock.elapsedRealtime()
          val elapsed = (now - lastStatsTickRealtimeMs).coerceIn(0L, 10_000L)
          lastStatsTickRealtimeMs = now
          val currentId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
          if (currentId != activeEpisodeIdForStats) {
            flushPendingStats()
            activeEpisodeIdForStats = currentId
          }
          if (elapsed > 0L && currentId != null) {
            pendingListeningMs += elapsed
            pendingSpeedSavedMs +=
              ListeningStatsAggregator.computeSpeedSavedMs(
                wallElapsedMs = elapsed,
                playbackSpeed = player.playbackParameters.speed,
              )
            ticksSinceFlush++
            if (ticksSinceFlush >= 3) {
              ticksSinceFlush = 0
              flushPendingStats()
            }
          }
        }
      }
  }

  private fun stopAndFlushStats(player: Player) {
    if (lastStatsTickRealtimeMs > 0L && player.isPlaying) {
      val elapsed = (SystemClock.elapsedRealtime() - lastStatsTickRealtimeMs).coerceIn(0L, 10_000L)
      pendingListeningMs += elapsed
      pendingSpeedSavedMs +=
        ListeningStatsAggregator.computeSpeedSavedMs(elapsed, player.playbackParameters.speed)
    }
    statsTickerJob?.cancel()
    statsTickerJob = null
    lastStatsTickRealtimeMs = 0L
    flushPendingStats()
  }

  private fun flushPendingStats() {
    val episodeId = activeEpisodeIdForStats ?: return
    val listenDelta = pendingListeningMs
    val speedDelta = pendingSpeedSavedMs
    if (listenDelta <= 0L && speedDelta <= 0L) return
    pendingListeningMs = 0L
    pendingSpeedSavedMs = 0L

    val dao = PodFlowDatabase.getInstance(applicationContext).podcastDao()
    serviceScope.launch {
      val episode = dao.getEpisode(episodeId) ?: return@launch
      dao.addPodcastStats(
        feedUrl = episode.podcastFeedUrl,
        listeningDeltaMs = listenDelta,
        skipSavedDeltaMs = 0L,
        speedSavedDeltaMs = speedDelta,
      )
    }
  }

  private fun recordSkipTimeSaved(episodeId: String, skippedMs: Long) {
    val dao = PodFlowDatabase.getInstance(applicationContext).podcastDao()
    serviceScope.launch {
      val episode = dao.getEpisode(episodeId) ?: return@launch
      dao.addPodcastStats(
        feedUrl = episode.podcastFeedUrl,
        listeningDeltaMs = 0L,
        skipSavedDeltaMs = skippedMs,
        speedSavedDeltaMs = 0L,
      )
    }
  }

  private fun handleEpisodeEnded(player: Player) {
    val finishedId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
    val durationMs = player.duration.takeIf { it > 0L } ?: 0L
    val currentSpeed = player.playbackParameters.speed

    serviceScope.launch {
      val dao = PodFlowDatabase.getInstance(applicationContext).podcastDao()
      if (finishedId != null) {
        dao.updatePlaybackProgress(
          episodeId = finishedId,
          positionMs = durationMs,
          isPlayed = true,
        )
      }

      // Pop next episode from the Up Next queue (e.g., previously paused episode or Play Next item)
      var nextWithPodcast: com.podflow.app.data.local.EpisodeWithPodcast? = null
      var queueIds = dao.getQueueEpisodeIds()
      while (queueIds.isNotEmpty() && nextWithPodcast == null) {
        val (candidateId, remaining) = QueueOrderer.popNext(queueIds)
        queueIds = remaining
        dao.replaceQueue(remaining)
        if (candidateId != null) {
          nextWithPodcast = dao.getEpisodeWithPodcast(candidateId)
        }
      }

      val target = nextWithPodcast
      if (target == null) {
        withContext(Dispatchers.Main) { syncWidgetFromPlayer(player) }
        return@launch
      }
      val prepared = EpisodeMediaFactory.build(target.episode, target.podcast.title)

      withContext(Dispatchers.Main) {
        if (mediaSession == null) return@withContext
        player.setMediaItem(prepared.mediaItem, prepared.startPositionMs)
        player.setPlaybackSpeed(currentSpeed)
        player.prepare()
        player.play()
        syncWidgetFromPlayer(player)
      }
    }
  }

  private fun syncWidgetFromPlayer(player: Player) {
    val episodeId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
    val isPlaying = player.isPlaying
    val positionMs = player.currentPosition.coerceAtLeast(0L)
    val durationMs = player.duration.takeIf { it > 0L } ?: 0L
    val dao = PodFlowDatabase.getInstance(applicationContext).podcastDao()

    serviceScope.launch {
      val withPodcast = dao.getEpisodeWithPodcast(episodeId) ?: return@launch
      val hasUpNext = dao.getQueueEpisodeIds().isNotEmpty()
      val snapshot =
        WidgetPlaybackSnapshot(
          episodeId = withPodcast.episode.id,
          episodeTitle = withPodcast.episode.title,
          podcastTitle = withPodcast.podcast.title,
          artworkUrl = withPodcast.episode.artworkUrl.ifBlank { withPodcast.podcast.artworkUrl },
          isPlaying = isPlaying,
          positionMs = durationMs.takeIf { it > 0L }?.let { positionMs.coerceAtMost(it) } ?: positionMs,
          durationMs = durationMs.takeIf { it > 0L } ?: (withPodcast.episode.durationSeconds * 1000L),
          hasUpNext = hasUpNext,
        )
      PodcastWidgetUpdater.updateAllWidgetsAsync(applicationContext, snapshot)
    }
  }

  private fun persistCurrentPosition(player: Player, markPlayed: Boolean = false) {
    val episodeId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
    val positionMs = player.currentPosition.coerceAtLeast(0L)
    val durationMs = player.duration.takeIf { it > 0L } ?: 0L
    val reachedEnd = markPlayed || (durationMs > 0L && positionMs >= durationMs - 15_000L)
    val dao = PodFlowDatabase.getInstance(applicationContext).podcastDao()
    serviceScope.launch {
      dao.updatePlaybackProgress(
        episodeId = episodeId,
        positionMs = if (reachedEnd) durationMs else positionMs,
        isPlayed = reachedEnd,
      )
      (application as? PodFlowApplication)
        ?.container
        ?.cloudAutoBackupManager
        ?.scheduleSync(CloudAutoBackupManager.PLAYBACK_DEBOUNCE_MS)
    }
  }

  companion object {
    private const val MAX_SINGLE_SKIP_CREDIT_MS = 10 * 60_000L
  }
}
