package com.podflow.app.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.podflow.app.MainActivity
import com.podflow.app.PodFlowApplication
import com.podflow.app.R
import com.podflow.app.data.backup.CloudAutoBackupManager
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.model.AppLanguageManager
import com.podflow.app.data.model.GlobalSettingsStore
import com.podflow.app.data.model.ListeningStatsAggregator
import com.podflow.app.data.model.QueueOrderer
import com.podflow.app.ui.Formatters
import com.podflow.app.widget.PodcastWidgetState
import com.podflow.app.widget.PodcastWidgetUpdater
import com.podflow.app.widget.WidgetPlaybackSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
class PodcastPlaybackService : MediaLibraryService() {

  private var mediaLibrarySession: MediaLibrarySession? = null
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private var periodicCheckpointJob: Job? = null
  private var lastStatsMarkRealtimeMs: Long = 0L
  private var activeEpisodeIdForStats: String? = null
  private var activePlaybackSpeed: Float = 1.0f
  private var pendingListeningMs: Long = 0L
  private var pendingSpeedSavedMs: Long = 0L

  @Volatile private var cachedSearchQuery: String = ""
  @Volatile private var cachedSearchResults: List<MediaItem> = emptyList()
  @Volatile private var cachedSearchAtMs: Long = 0L

  private val dao by lazy { PodFlowDatabase.getInstance(applicationContext).podcastDao() }
  private val globalSettingsStore by lazy {
    (application as? PodFlowApplication)?.container?.globalSettingsStore
      ?: GlobalSettingsStore(applicationContext)
  }

  override fun onCreate() {
    super.onCreate()
    val audioAttributes =
      AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
        .build()

    val savedSpeed = PlaybackPrefs.loadSpeed(this)
    activePlaybackSpeed = savedSpeed

    val player =
      ExoPlayer.Builder(this)
        .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSeekBackIncrementMs(15_000L)
        .setSeekForwardIncrementMs(30_000L)
        .build()

    if (savedSpeed != 1.0f) {
      player.setPlaybackSpeed(savedSpeed)
    }

    player.addListener(
      object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
          if (isPlaying) {
            startPeriodicCheckpoints(player)
          } else {
            stopAndFlushStats(player, useShutdownScope = false)
            if (player.playbackState != Player.STATE_ENDED) {
              persistCurrentPosition(player, useShutdownScope = false)
            }
          }
          syncWidgetFromPlayer(player, skipIfScreenOff = false)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          if (playbackState == Player.STATE_ENDED) {
            stopAndFlushStats(player, useShutdownScope = false)
            handleEpisodeEnded(player)
          } else if (playbackState == Player.STATE_READY) {
            syncWidgetFromPlayer(player, skipIfScreenOff = false)
          }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
          // Accrue elapsed time at the previous speed before switching speeds
          if (player.isPlaying) {
            accumulateElapsedStats()
          }
          activePlaybackSpeed = playbackParameters.speed
          PlaybackPrefs.saveSpeed(this@PodcastPlaybackService, playbackParameters.speed)
          updateCustomCarButtons(playbackParameters.speed)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
          if (player.isPlaying) {
            accumulateElapsedStats()
          }
          flushPendingStats(useShutdownScope = false)
          activeEpisodeIdForStats = mediaItem?.mediaId?.takeIf { it.isNotBlank() }
          lastStatsMarkRealtimeMs = if (player.isPlaying) SystemClock.elapsedRealtime() else 0L
          if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
            persistCurrentPosition(player, useShutdownScope = false)
          }
          syncWidgetFromPlayer(player, skipIfScreenOff = false)
        }

        override fun onPositionDiscontinuity(
          oldPosition: Player.PositionInfo,
          newPosition: Player.PositionInfo,
          reason: Int,
        ) {
          if (reason == Player.DISCONTINUITY_REASON_SEEK && oldPosition.mediaItemIndex == newPosition.mediaItemIndex) {
            val episodeId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
            val deltaMs = newPosition.positionMs - oldPosition.positionMs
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

    mediaLibrarySession =
      MediaLibrarySession.Builder(this, player, PodFlowLibraryCallback())
        .setSessionActivity(sessionActivityPendingIntent)
        .setMediaButtonPreferences(buildCarButtons(player.playbackParameters.speed))
        .build()

    observeAutoBrowseTreeChanges()
  }

  private fun observeAutoBrowseTreeChanges() {
    serviceScope.launch {
      dao.observeQueue().drop(1).conflate().collect {
        mediaLibrarySession?.notifyChildrenChanged(PodcastAutoCatalog.TAB_QUEUE, Int.MAX_VALUE, null)
      }
    }
    serviceScope.launch {
      dao.observeDownloads().drop(1).conflate().collect {
        mediaLibrarySession?.notifyChildrenChanged(PodcastAutoCatalog.TAB_DOWNLOADS, Int.MAX_VALUE, null)
      }
    }
    serviceScope.launch {
      dao.observePodcasts().drop(1).conflate().collect {
        mediaLibrarySession?.notifyChildrenChanged(PodcastAutoCatalog.TAB_SHOWS, Int.MAX_VALUE, null)
        mediaLibrarySession?.notifyChildrenChanged(PodcastAutoCatalog.TAB_LATEST, Int.MAX_VALUE, null)
      }
    }
    serviceScope.launch {
      globalSettingsStore.settings.map { it.appLanguage }.distinctUntilChanged().drop(1).collect {
        withContext(Dispatchers.Main) {
          val speed = mediaLibrarySession?.player?.playbackParameters?.speed ?: activePlaybackSpeed
          updateCustomCarButtons(speed)
        }
        mediaLibrarySession?.notifyChildrenChanged(PodcastAutoCatalog.ROOT_ID, Int.MAX_VALUE, null)
        mediaLibrarySession?.notifyChildrenChanged(PodcastAutoCatalog.TAB_QUEUE, Int.MAX_VALUE, null)
        mediaLibrarySession?.notifyChildrenChanged(PodcastAutoCatalog.TAB_LATEST, Int.MAX_VALUE, null)
        mediaLibrarySession?.notifyChildrenChanged(PodcastAutoCatalog.TAB_DOWNLOADS, Int.MAX_VALUE, null)
      }
    }
  }

  private fun localizedContext(): Context =
    AppLanguageManager.createLocalizedContext(applicationContext, globalSettingsStore.current().appLanguage)

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
    mediaLibrarySession

  override fun onTaskRemoved(rootIntent: Intent?) {
    val player = mediaLibrarySession?.player
    if (player != null) {
      stopAndFlushStats(player, useShutdownScope = true)
      persistCurrentPosition(player, useShutdownScope = true)
      if (!player.playWhenReady || player.mediaItemCount == 0) {
        stopSelf()
      }
    }
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    mediaLibrarySession?.let { session ->
      // Dispatch final saves onto shutdownSafeScope so serviceScope.cancel() cannot abort them
      stopAndFlushStats(session.player, useShutdownScope = true)
      persistCurrentPosition(session.player, useShutdownScope = true)
      session.player.release()
      session.release()
    }
    mediaLibrarySession = null
    periodicCheckpointJob?.cancel()
    mainScope.cancel()
    serviceScope.cancel()
    super.onDestroy()
  }

  private fun buildCarButtons(speed: Float): List<CommandButton> {
    val ctx = localizedContext()
    return listOf(
      CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD)
        .setDisplayName(ctx.getString(R.string.auto_btn_next_queue))
        .setSessionCommand(CMD_SKIP_NEXT)
        .setCustomIconResId(R.drawable.ic_widget_skip_next)
        .build(),
      CommandButton.Builder(CommandButton.ICON_UNDEFINED)
        .setDisplayName(ctx.getString(R.string.auto_btn_speed, Formatters.formatSpeed(speed)))
        .setSessionCommand(CMD_CYCLE_SPEED)
        .setCustomIconResId(R.drawable.ic_widget_speed)
        .build(),
    )
  }

  private fun updateCustomCarButtons(speed: Float) {
    mediaLibrarySession?.setMediaButtonPreferences(buildCarButtons(speed))
  }

  private inner class PodFlowLibraryCallback : MediaLibrarySession.Callback {

    override fun onConnect(
      session: MediaSession,
      controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
      val defaultResult =
        MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build()
      val sessionCommands =
        defaultResult.availableSessionCommands
          .buildUpon()
          .add(CMD_SKIP_NEXT)
          .add(CMD_CYCLE_SPEED)
          .build()
      return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
        .setAvailableSessionCommands(sessionCommands)
        .setAvailablePlayerCommands(defaultResult.availablePlayerCommands)
        .build()
    }

    override fun onCustomCommand(
      session: MediaSession,
      controller: MediaSession.ControllerInfo,
      customCommand: SessionCommand,
      args: Bundle,
    ): ListenableFuture<SessionResult> {
      val player = session.player
      return when (customCommand.customAction) {
        ACTION_AUTO_SKIP_NEXT -> {
          serviceScope.launch {
            playNextFromQueue(player)
          }
          Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        ACTION_AUTO_CYCLE_SPEED -> {
          val speeds = PlaybackController.SUPPORTED_SPEEDS
          val current = player.playbackParameters.speed
          val nextIndex = (speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.05f } + 1) % speeds.size
          val nextSpeed = speeds[nextIndex]
          player.setPlaybackSpeed(nextSpeed)
          updateCustomCarButtons(nextSpeed)
          Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        else -> super.onCustomCommand(session, controller, customCommand, args)
      }
    }

    override fun onGetLibraryRoot(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> =
      Futures.immediateFuture(LibraryResult.ofItem(PodcastAutoCatalog.rootMediaItem(), params))

    override fun onGetChildren(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      parentId: String,
      page: Int,
      pageSize: Int,
      params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
      serviceScope.future {
        val all = PodcastAutoCatalog.getChildren(parentId, dao, globalSettingsStore.current(), localizedContext())
        val paged = paginate(all, page, pageSize)
        LibraryResult.ofItemList(ImmutableList.copyOf(paged), params)
      }

    override fun onGetItem(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> =
      serviceScope.future {
        val item = PodcastAutoCatalog.getItem(mediaId, dao, localizedContext())
        if (item != null) {
          LibraryResult.ofItem(item, null)
        } else {
          LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
      }

    override fun onSearch(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      query: String,
      params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> =
      serviceScope.future {
        val results = PodcastAutoCatalog.search(query, dao, globalSettingsStore.current(), localizedContext())
        cachedSearchQuery = query
        cachedSearchResults = results
        cachedSearchAtMs = SystemClock.elapsedRealtime()
        session.notifySearchResultChanged(browser, query, results.size, params)
        LibraryResult.ofVoid()
      }

    override fun onGetSearchResult(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      query: String,
      page: Int,
      pageSize: Int,
      params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
      serviceScope.future {
        val now = SystemClock.elapsedRealtime()
        val results =
          if (query == cachedSearchQuery && now - cachedSearchAtMs <= SEARCH_CACHE_TTL_MS) {
            cachedSearchResults
          } else {
            PodcastAutoCatalog.search(query, dao, globalSettingsStore.current(), localizedContext()).also {
              cachedSearchQuery = query
              cachedSearchResults = it
              cachedSearchAtMs = now
            }
          }
        val paged = paginate(results, page, pageSize)
        LibraryResult.ofItemList(ImmutableList.copyOf(paged), params)
      }

    override fun onSetMediaItems(
      mediaSession: MediaSession,
      controller: MediaSession.ControllerInfo,
      mediaItems: MutableList<MediaItem>,
      startIndex: Int,
      startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
      val first = mediaItems.firstOrNull()
      // Items sent from our own in-app PlaybackController/widget already have localConfiguration (URI).
      // Items tapped on Android Auto only have mediaId, so resolve from Room with auto-queue & resume!
      if (first == null || first.localConfiguration != null) {
        return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
      }

      val isExternalController = controller.packageName != packageName
      val player = mediaSession.player
      val prevId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
      val prevPos = player.currentPosition.coerceAtLeast(0L)
      val prevDur = player.duration.takeIf { it > 0L } ?: 0L
      val prevEnded =
        player.playbackState == Player.STATE_ENDED ||
          (prevDur > 0L && prevPos >= prevDur - 15_000L)

      return serviceScope.future {
        val targetId = first.mediaId
        // Only auto-requeue here for external controllers (e.g. Android Auto);
        // in-app PlaybackController and widgets manage queue transitions themselves.
        if (isExternalController && prevId != null && prevId != targetId) {
          dao.updatePlaybackProgress(
            episodeId = prevId,
            positionMs = if (prevEnded) prevDur else prevPos,
            isPlayed = prevEnded,
          )
          val updatedQueue =
            QueueOrderer.onSwitchEpisode(
              currentQueueIds = dao.getQueueEpisodeIds(),
              previousEpisodeId = prevId,
              newEpisodeId = targetId,
              previousPositionMs = prevPos,
              previousDurationMs = prevDur,
              previousIsPlayed = prevEnded,
            )
          dao.replaceQueue(updatedQueue)
        }

        val withPodcast = dao.getEpisodeWithPodcast(targetId)
        if (withPodcast == null) {
          MediaSession.MediaItemsWithStartPosition(emptyList(), C.INDEX_UNSET, C.TIME_UNSET)
        } else {
          val prepared = EpisodeMediaFactory.build(withPodcast.episode, withPodcast.podcast.title)
          val resolvedStartPos =
            if (startPositionMs != C.TIME_UNSET && startPositionMs >= 0L) {
              startPositionMs
            } else {
              prepared.startPositionMs
            }
          MediaSession.MediaItemsWithStartPosition(
            listOf(prepared.mediaItem),
            0,
            resolvedStartPos,
          )
        }
      }
    }

    override fun onPlaybackResumption(
      mediaSession: MediaSession,
      controller: MediaSession.ControllerInfo,
      isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
      serviceScope.future {
        val saved = PodcastWidgetState.load(applicationContext)
        val withPodcast =
          saved.episodeId.takeIf { it.isNotBlank() }?.let { dao.getEpisodeWithPodcast(it) }
            ?: dao.getQueueEpisodeIds().firstOrNull()?.let { dao.getEpisodeWithPodcast(it) }
            ?: dao.getRecentEpisodes(limit = 1).firstOrNull()

        if (withPodcast == null) {
          MediaSession.MediaItemsWithStartPosition(emptyList(), C.INDEX_UNSET, C.TIME_UNSET)
        } else {
          val prepared = EpisodeMediaFactory.build(withPodcast.episode, withPodcast.podcast.title)
          MediaSession.MediaItemsWithStartPosition(
            listOf(prepared.mediaItem),
            0,
            prepared.startPositionMs,
          )
        }
      }
  }

  private fun paginate(items: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
    if (pageSize <= 0 || items.isEmpty()) return items
    val from = (page * pageSize).coerceAtLeast(0)
    if (from >= items.size) return emptyList()
    val to = (from + pageSize).coerceAtMost(items.size)
    return items.subList(from, to)
  }

  private fun startPeriodicCheckpoints(player: Player) {
    activeEpisodeIdForStats = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
    activePlaybackSpeed = player.playbackParameters.speed
    lastStatsMarkRealtimeMs = SystemClock.elapsedRealtime()
    periodicCheckpointJob?.cancel()
    periodicCheckpointJob =
      mainScope.launch {
        while (isActive) {
          delay(CHECKPOINT_INTERVAL_MS)
          if (!player.isPlaying) continue
          val currentId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
          if (currentId != activeEpisodeIdForStats) {
            flushPendingStats(useShutdownScope = false)
            activeEpisodeIdForStats = currentId
          }
          accumulateElapsedStats()
          flushPendingStats(useShutdownScope = false)
          persistCurrentPosition(player, triggerCloudBackup = false, useShutdownScope = false)
          syncWidgetFromPlayer(player, skipIfScreenOff = true)
        }
      }
  }

  private fun accumulateElapsedStats() {
    val mark = lastStatsMarkRealtimeMs
    if (mark <= 0L) return
    val now = SystemClock.elapsedRealtime()
    val elapsed = (now - mark).coerceIn(0L, CHECKPOINT_INTERVAL_MS * 2)
    lastStatsMarkRealtimeMs = now
    if (elapsed > 0L && activeEpisodeIdForStats != null) {
      pendingListeningMs += elapsed
      pendingSpeedSavedMs +=
        ListeningStatsAggregator.computeSpeedSavedMs(
          wallElapsedMs = elapsed,
          playbackSpeed = activePlaybackSpeed,
        )
    }
  }

  private fun stopAndFlushStats(player: Player, useShutdownScope: Boolean) {
    if (lastStatsMarkRealtimeMs > 0L && player.isPlaying) {
      accumulateElapsedStats()
    }
    periodicCheckpointJob?.cancel()
    periodicCheckpointJob = null
    lastStatsMarkRealtimeMs = 0L
    flushPendingStats(useShutdownScope = useShutdownScope)
  }

  private fun flushPendingStats(useShutdownScope: Boolean) {
    val episodeId = activeEpisodeIdForStats ?: return
    val listenDelta = pendingListeningMs
    val speedDelta = pendingSpeedSavedMs
    if (listenDelta <= 0L && speedDelta <= 0L) return
    pendingListeningMs = 0L
    pendingSpeedSavedMs = 0L

    val targetScope = if (useShutdownScope) shutdownSafeIoScope else serviceScope
    targetScope.launch {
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

    serviceScope.launch {
      if (finishedId != null) {
        dao.updatePlaybackProgress(
          episodeId = finishedId,
          positionMs = durationMs,
          isPlayed = true,
        )
        (application as? PodFlowApplication)
          ?.container
          ?.cloudAutoBackupManager
          ?.scheduleSync(CloudAutoBackupManager.PLAYBACK_DEBOUNCE_MS)
      }
      playNextFromQueue(player)
    }
  }

  private suspend fun playNextFromQueue(player: Player) {
    val currentSpeed = withContext(Dispatchers.Main) { player.playbackParameters.speed }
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
      withContext(Dispatchers.Main) { syncWidgetFromPlayer(player, skipIfScreenOff = false) }
      return
    }
    val prepared = EpisodeMediaFactory.build(target.episode, target.podcast.title)

    withContext(Dispatchers.Main) {
      if (mediaLibrarySession == null) return@withContext
      player.setMediaItem(prepared.mediaItem, prepared.startPositionMs)
      player.setPlaybackSpeed(currentSpeed)
      player.prepare()
      player.play()
      syncWidgetFromPlayer(player, skipIfScreenOff = false)
    }
  }

  private fun syncWidgetFromPlayer(player: Player, skipIfScreenOff: Boolean) {
    val episodeId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
    val isPlaying = player.isPlaying
    val positionMs = player.currentPosition.coerceAtLeast(0L)
    val durationMs = player.duration.takeIf { it > 0L } ?: 0L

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
      PodcastWidgetUpdater.updateAllWidgetsAsync(
        context = applicationContext,
        snapshot = snapshot,
        skipIfScreenOff = skipIfScreenOff,
      )
    }
  }

  private fun persistCurrentPosition(
    player: Player,
    markPlayed: Boolean = false,
    triggerCloudBackup: Boolean = true,
    useShutdownScope: Boolean = false,
  ) {
    val episodeId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
    val positionMs = player.currentPosition.coerceAtLeast(0L)
    val durationMs = player.duration.takeIf { it > 0L } ?: 0L
    val reachedEnd = markPlayed || (durationMs > 0L && positionMs >= durationMs - 15_000L)

    val targetScope = if (useShutdownScope) shutdownSafeIoScope else serviceScope
    targetScope.launch {
      dao.updatePlaybackProgress(
        episodeId = episodeId,
        positionMs = if (reachedEnd) durationMs else positionMs,
        isPlayed = reachedEnd,
      )
      if (triggerCloudBackup) {
        (application as? PodFlowApplication)
          ?.container
          ?.cloudAutoBackupManager
          ?.scheduleSync(CloudAutoBackupManager.PLAYBACK_DEBOUNCE_MS)
      }
    }
  }

  companion object {
    private val shutdownSafeIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private const val CHECKPOINT_INTERVAL_MS = 30_000L
    private const val SEARCH_CACHE_TTL_MS = 15_000L
    private const val MAX_SINGLE_SKIP_CREDIT_MS = 10 * 60_000L
    private const val ACTION_AUTO_SKIP_NEXT = "com.podflow.app.AUTO_SKIP_NEXT"
    private const val ACTION_AUTO_CYCLE_SPEED = "com.podflow.app.AUTO_CYCLE_SPEED"

    private val CMD_SKIP_NEXT = SessionCommand(ACTION_AUTO_SKIP_NEXT, Bundle.EMPTY)
    private val CMD_CYCLE_SPEED = SessionCommand(ACTION_AUTO_CYCLE_SPEED, Bundle.EMPTY)
  }
}
