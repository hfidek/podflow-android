package com.podflow.app.player

import android.app.PendingIntent
import android.content.Intent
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
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.model.QueueOrderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PodcastPlaybackService : MediaSessionService() {

  private var mediaSession: MediaSession? = null
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
          if (!isPlaying && player.playbackState != Player.STATE_ENDED) {
            persistCurrentPosition(player)
          }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          if (playbackState == Player.STATE_ENDED) {
            handleEpisodeEnded(player)
          }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
          if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
            persistCurrentPosition(player)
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
      persistCurrentPosition(player)
      if (!player.playWhenReady || player.mediaItemCount == 0) {
        stopSelf()
      }
    }
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    mediaSession?.let { session ->
      persistCurrentPosition(session.player)
      session.player.release()
      session.release()
    }
    mediaSession = null
    serviceScope.cancel()
    super.onDestroy()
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

      val target = nextWithPodcast ?: return@launch
      val prepared = EpisodeMediaFactory.build(target.episode, target.podcast.title)

      withContext(Dispatchers.Main) {
        if (mediaSession == null) return@withContext
        player.setMediaItem(prepared.mediaItem, prepared.startPositionMs)
        player.setPlaybackSpeed(currentSpeed)
        player.prepare()
        player.play()
      }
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
    }
  }
}
