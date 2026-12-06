package com.podflow.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.podflow.app.MainActivity
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.model.QueueOrderer
import com.podflow.app.player.EpisodeMediaFactory
import com.podflow.app.player.PodcastPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

open class PodcastWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    PodcastWidgetUpdater.updateAllWidgetsAsync(context)
  }

  override fun onAppWidgetOptionsChanged(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    newOptions: Bundle,
  ) {
    PodcastWidgetUpdater.updateAllWidgetsAsync(context)
  }

  override fun onReceive(context: Context, intent: Intent) {
    super.onReceive(context, intent)
    val action = intent.action ?: return
    if (action !in SUPPORTED_ACTIONS) return

    val pendingResult = goAsync()
    val appContext = context.applicationContext
    widgetScope.launch {
      try {
        // Stay safely below Android's 10-second BroadcastReceiver ANR timeout
        withTimeoutOrNull(7_000L) {
          handlePlaybackAction(appContext, action)
        }
      } finally {
        pendingResult.finish()
      }
    }
  }

  private suspend fun handlePlaybackAction(context: Context, action: String) {
    val dao = PodFlowDatabase.getInstance(context).podcastDao()
    val token = SessionToken(context, ComponentName(context, PodcastPlaybackService::class.java))
    val controller =
      runCatching {
        withContext(Dispatchers.Main) {
          MediaController.Builder(context, token).buildAsync().await()
        }
      }.getOrNull() ?: return

    try {
      withContext(Dispatchers.Main) {
        when (action) {
          ACTION_PLAY_PAUSE -> {
            if (controller.currentMediaItem != null && controller.playbackState != Player.STATE_IDLE) {
              if (controller.isPlaying) {
                controller.pause()
              } else {
                if (controller.playbackState == Player.STATE_ENDED) {
                  controller.seekTo(0L)
                }
                controller.play()
              }
            } else {
              // Cold start from widget: load last played episode (or first queued/recent episode)
              val saved = PodcastWidgetState.load(context)
              val episodeWithPodcast =
                withContext(Dispatchers.IO) {
                  saved.episodeId.takeIf { it.isNotBlank() }?.let { dao.getEpisodeWithPodcast(it) }
                    ?: dao.getQueueEpisodeIds().firstOrNull()?.let { dao.getEpisodeWithPodcast(it) }
                }
              if (episodeWithPodcast != null) {
                val prepared = EpisodeMediaFactory.build(episodeWithPodcast.episode, episodeWithPodcast.podcast.title)
                controller.setMediaItem(prepared.mediaItem, prepared.startPositionMs)
                controller.prepare()
                controller.play()
              } else {
                val openIntent =
                  Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                  }
                context.startActivity(openIntent)
              }
            }
          }
          ACTION_SKIP_BACK -> {
            if (controller.currentMediaItem != null) {
              val target = (controller.currentPosition - 15_000L).coerceAtLeast(0L)
              controller.seekTo(target)
            }
          }
          ACTION_SKIP_FORWARD -> {
            if (controller.currentMediaItem != null) {
              val duration = controller.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
              val target = (controller.currentPosition + 30_000L).coerceAtMost(duration)
              controller.seekTo(target)
            }
          }
          ACTION_SKIP_NEXT -> {
            val next =
              withContext(Dispatchers.IO) {
                val queue = dao.getQueueEpisodeIds()
                val (nextId, remaining) = QueueOrderer.popNext(queue)
                if (nextId == null) return@withContext null
                dao.replaceQueue(remaining)
                dao.getEpisodeWithPodcast(nextId)
              }
            if (next != null) {
              val prepared = EpisodeMediaFactory.build(next.episode, next.podcast.title)
              controller.setMediaItem(prepared.mediaItem, prepared.startPositionMs)
              controller.prepare()
              controller.play()
            }
          }
        }
      }

      // Immediately refresh widget UI with the latest state (single main-thread hop)
      val playerSnapshot =
        withContext(Dispatchers.Main) {
          val id = controller.currentMediaItem?.mediaId
          if (id.isNullOrBlank()) {
            null
          } else {
            PlayerSnapshot(
              activeId = id,
              isPlaying = controller.playWhenReady && controller.playbackState != Player.STATE_ENDED,
              posMs = controller.currentPosition.coerceAtLeast(0L),
              durMs = controller.duration.takeIf { it > 0L } ?: 0L,
            )
          }
        }

      if (playerSnapshot != null) {
        val (withPodcast, hasUpNext) =
          withContext(Dispatchers.IO) {
            dao.getEpisodeWithPodcast(playerSnapshot.activeId) to dao.getQueueEpisodeIds().isNotEmpty()
          }
        if (withPodcast != null) {
          val snapshot =
            WidgetPlaybackSnapshot(
              episodeId = withPodcast.episode.id,
              episodeTitle = withPodcast.episode.title,
              podcastTitle = withPodcast.podcast.title,
              artworkUrl = withPodcast.episode.artworkUrl.ifBlank { withPodcast.podcast.artworkUrl },
              isPlaying = playerSnapshot.isPlaying,
              positionMs = playerSnapshot.posMs,
              durationMs = playerSnapshot.durMs.takeIf { it > 0L } ?: (withPodcast.episode.durationSeconds * 1000L),
              hasUpNext = hasUpNext,
            )
          PodcastWidgetState.save(context, snapshot)
          PodcastWidgetUpdater.updateAllWidgetsNow(context, snapshot)
        }
      }
    } finally {
      withContext(Dispatchers.Main) {
        controller.release()
      }
    }
  }

  private data class PlayerSnapshot(
    val activeId: String,
    val isPlaying: Boolean,
    val posMs: Long,
    val durMs: Long,
  )

  companion object {
    const val ACTION_PLAY_PAUSE = "com.podflow.app.widget.ACTION_PLAY_PAUSE"
    const val ACTION_SKIP_BACK = "com.podflow.app.widget.ACTION_SKIP_BACK"
    const val ACTION_SKIP_FORWARD = "com.podflow.app.widget.ACTION_SKIP_FORWARD"
    const val ACTION_SKIP_NEXT = "com.podflow.app.widget.ACTION_SKIP_NEXT"

    private val SUPPORTED_ACTIONS =
      setOf(ACTION_PLAY_PAUSE, ACTION_SKIP_BACK, ACTION_SKIP_FORWARD, ACTION_SKIP_NEXT)
    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }
}

class CompactPodcastWidgetProvider : PodcastWidgetProvider()
