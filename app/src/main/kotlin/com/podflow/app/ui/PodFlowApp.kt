package com.podflow.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.podflow.app.R
import com.podflow.app.data.model.AppLanguageManager
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.ui.components.MiniPlayerBar
import com.podflow.app.ui.components.NowPlayingSheet
import com.podflow.app.ui.screens.DiscoverScreen
import com.podflow.app.ui.screens.DownloadsScreen
import com.podflow.app.ui.screens.LibraryScreen
import com.podflow.app.ui.screens.PodcastDetailScreen
import com.podflow.app.ui.screens.QueueScreen

enum class PodFlowTab(val labelRes: Int) {
  LIBRARY(R.string.tab_library),
  DISCOVER(R.string.tab_discover),
  QUEUE(R.string.tab_queue),
  DOWNLOADS(R.string.tab_downloads),
}

@Composable
fun PodFlowApp(viewModel: PodFlowViewModel) {
  val globalSettings by viewModel.globalSettings.collectAsStateWithLifecycle()
  val baseContext = LocalContext.current
  val baseConfig = LocalConfiguration.current
  val localizedContext =
    remember(globalSettings.appLanguage, baseConfig) {
      AppLanguageManager.createLocalizedContext(baseContext, globalSettings.appLanguage)
    }
  val localizedConfig =
    remember(localizedContext) {
      localizedContext.resources.configuration
    }

  CompositionLocalProvider(
    LocalContext provides localizedContext,
    LocalConfiguration provides localizedConfig,
    LocalResources provides localizedContext.resources,
  ) {
    PodFlowAppContent(viewModel = viewModel)
  }
}

@Composable
private fun PodFlowAppContent(viewModel: PodFlowViewModel) {
  val podcasts by viewModel.subscribedPodcasts.collectAsStateWithLifecycle()
  val recentEpisodes by viewModel.recentEpisodes.collectAsStateWithLifecycle()
  val downloads by viewModel.downloadedEpisodes.collectAsStateWithLifecycle()
  val queueItems by viewModel.queueItems.collectAsStateWithLifecycle()
  val globalSettings by viewModel.globalSettings.collectAsStateWithLifecycle()
  val listeningStats by viewModel.listeningStats.collectAsStateWithLifecycle()
  val linkedBackupUri by viewModel.linkedBackupUri.collectAsStateWithLifecycle()
  val autoBackupEnabled by viewModel.autoBackupEnabled.collectAsStateWithLifecycle()
  val lastBackupTimeMs by viewModel.lastBackupTimeMs.collectAsStateWithLifecycle()
  val lastBackupError by viewModel.lastBackupError.collectAsStateWithLifecycle()
  val isBackupBusy by viewModel.isBackupBusy.collectAsStateWithLifecycle()
  val discoverState by viewModel.discoverState.collectAsStateWithLifecycle()
  val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
  val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
  val pendingFilterOverride by viewModel.pendingFilterOverride.collectAsStateWithLifecycle()

  var currentTab by rememberSaveable { mutableStateOf(PodFlowTab.LIBRARY) }
  var selectedPodcastFeedUrl by rememberSaveable { mutableStateOf<String?>(null) }
  var showNowPlayingSheet by rememberSaveable { mutableStateOf(false) }

  BackHandler(enabled = selectedPodcastFeedUrl != null) {
    selectedPodcastFeedUrl = null
  }

  val snackbarHostState = remember { SnackbarHostState() }
  val lifecycleOwner = LocalLifecycleOwner.current

  // Pause the 500ms UI progress ticker whenever PodFlow leaves the foreground to save battery
  DisposableEffect(lifecycleOwner, viewModel.playbackController) {
    val observer =
      LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_START -> viewModel.playbackController.setForegroundActive(true)
          Lifecycle.Event.ON_STOP -> viewModel.playbackController.setForegroundActive(false)
          else -> Unit
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
      viewModel.playbackController.setForegroundActive(true)
    }
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      viewModel.playbackController.setForegroundActive(false)
    }
  }

  LaunchedEffect(Unit) {
    viewModel.messages.collect { message ->
      snackbarHostState.showSnackbar(message)
    }
  }

  val subscribedFeedUrls = remember(podcasts) { podcasts.map { it.feedUrl }.toSet() }

  Scaffold(
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(snackbarHostState) },
    bottomBar = {
      Column {
        if (playbackState.currentEpisode != null) {
          MiniPlayerBar(
            state = playbackState,
            positionFlow = viewModel.playbackPosition,
            onExpandClick = { showNowPlayingSheet = true },
            onPlayPauseClick = { viewModel.playbackController.togglePlayPause() },
            onSkipForwardClick = { viewModel.playbackController.skipForward() },
          )
        }

        if (selectedPodcastFeedUrl == null) {
          NavigationBar {
            NavigationBarItem(
              selected = currentTab == PodFlowTab.LIBRARY,
              onClick = { currentTab = PodFlowTab.LIBRARY },
              icon = { Icon(Icons.Default.Podcasts, contentDescription = null) },
              label = { Text(stringResource(PodFlowTab.LIBRARY.labelRes)) },
            )
            NavigationBarItem(
              selected = currentTab == PodFlowTab.DISCOVER,
              onClick = { currentTab = PodFlowTab.DISCOVER },
              icon = { Icon(Icons.Default.Explore, contentDescription = null) },
              label = { Text(stringResource(PodFlowTab.DISCOVER.labelRes)) },
            )
            NavigationBarItem(
              selected = currentTab == PodFlowTab.QUEUE,
              onClick = { currentTab = PodFlowTab.QUEUE },
              icon = {
                BadgedBox(
                  badge = {
                    if (queueItems.isNotEmpty()) {
                      Badge { Text(queueItems.size.toString()) }
                    }
                  }
                ) {
                  Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null)
                }
              },
              label = { Text(stringResource(PodFlowTab.QUEUE.labelRes)) },
            )
            NavigationBarItem(
              selected = currentTab == PodFlowTab.DOWNLOADS,
              onClick = { currentTab = PodFlowTab.DOWNLOADS },
              icon = { Icon(Icons.Default.DownloadForOffline, contentDescription = null) },
              label = { Text(stringResource(PodFlowTab.DOWNLOADS.labelRes)) },
            )
          }
        } else {
          Spacer(modifier = Modifier.navigationBarsPadding())
        }
      }
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      val detailFeedUrl = selectedPodcastFeedUrl
      if (detailFeedUrl != null) {
        val podcastFlow = remember(detailFeedUrl) { viewModel.observePodcast(detailFeedUrl) }
        val episodesFlow = remember(detailFeedUrl) { viewModel.observeEpisodes(detailFeedUrl) }
        val podcast by podcastFlow.collectAsStateWithLifecycle(initialValue = null)
        val episodes by episodesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

        PodcastDetailScreen(
          podcast = podcast,
          episodes = episodes,
          globalSettings = globalSettings,
          playbackState = playbackState,
          isRefreshing = isRefreshing,
          onBackClick = { selectedPodcastFeedUrl = null },
          onRefreshClick = { viewModel.refreshPodcast(detailFeedUrl) },
          onUnsubscribeClick = {
            viewModel.unsubscribe(detailFeedUrl) {
              selectedPodcastFeedUrl = null
            }
          },
          onSavePodcastSettings = {
            useCustom,
            filterEnabled,
            minMinutes,
            autoDownload,
            retentionMode,
            retentionMaxCount,
            retentionMaxDays,
            downloadNow ->
            viewModel.savePodcastSettings(
              feedUrl = detailFeedUrl,
              useCustomSettings = useCustom,
              filterEnabled = filterEnabled,
              minDurationMinutes = minMinutes,
              autoDownloadEnabled = autoDownload,
              retentionMode = retentionMode,
              retentionMaxCount = retentionMaxCount,
              retentionMaxDays = retentionMaxDays,
              downloadMatchingNow = downloadNow,
            )
          },
          onPlayEpisode = { ep, title -> viewModel.playEpisode(ep, title) },
          onPlayNextEpisode = { ep -> viewModel.playNext(ep) },
          onDownloadEpisode = { ep, pod -> viewModel.requestEpisodeDownload(ep, pod) },
          onCancelDownload = { viewModel.cancelDownload(it) },
          onDeleteDownload = { viewModel.deleteDownload(it) },
          onTogglePlayed = { viewModel.togglePlayed(it) },
        )
      } else {
        when (currentTab) {
          PodFlowTab.LIBRARY -> {
            LibraryScreen(
              podcasts = podcasts,
              recentEpisodes = recentEpisodes,
              globalSettings = globalSettings,
              listeningStats = listeningStats,
              linkedBackupUri = linkedBackupUri,
              autoBackupEnabled = autoBackupEnabled,
              lastBackupTimeMs = lastBackupTimeMs,
              lastBackupError = lastBackupError,
              isBackupBusy = isBackupBusy,
              playbackState = playbackState,
              isRefreshing = isRefreshing,
              onRefreshAll = { viewModel.refreshAllPodcasts() },
              onAppLanguageChange = { viewModel.setAppLanguage(it) },
              onSaveGlobalSettings = { updated, downloadNow ->
                viewModel.saveGlobalSettings(updated, downloadNow)
              },
              onAutoBackupEnabledChange = { viewModel.setAutoBackupEnabled(it) },
              onExportBackup = { uriString, writeText ->
                viewModel.exportBackupToWriter(uriString, writeText)
              },
              onRestoreBackup = { uriString, readText ->
                viewModel.restoreBackupFromReader(uriString, readText)
              },
              onPodcastClick = { feedUrl -> selectedPodcastFeedUrl = feedUrl },
              onGoToDiscover = { currentTab = PodFlowTab.DISCOVER },
              onPlayEpisode = { ep, title -> viewModel.playEpisode(ep, title) },
              onPlayNextEpisode = { ep -> viewModel.playNext(ep) },
              onDownloadEpisode = { ep, pod -> viewModel.requestEpisodeDownload(ep, pod) },
              onCancelDownload = { viewModel.cancelDownload(it) },
              onDeleteDownload = { viewModel.deleteDownload(it) },
              onTogglePlayed = { viewModel.togglePlayed(it) },
            )
          }
          PodFlowTab.DISCOVER -> {
            LaunchedEffect(Unit) {
              viewModel.ensureFeaturedLoaded()
            }
            DiscoverScreen(
              state = discoverState,
              subscribedFeedUrls = subscribedFeedUrls,
              onQueryChange = { viewModel.updateSearchQuery(it) },
              onSearchSubmit = { viewModel.searchPodcasts() },
              onPodcastCardClick = { viewModel.openDiscoverPreview(it) },
              onDismissPreview = { viewModel.dismissDiscoverPreview() },
              onSubscribe = { result ->
                viewModel.subscribe(
                  feedUrl = result.feedUrl,
                  fallbackArtworkUrl = result.artworkUrl,
                )
              },
              onSubscribeRssUrl = { rssUrl ->
                viewModel.subscribe(feedUrl = rssUrl) { subscribedUrl ->
                  selectedPodcastFeedUrl = subscribedUrl
                }
              },
              onOpenPodcast = { feedUrl -> selectedPodcastFeedUrl = feedUrl },
            )
          }
          PodFlowTab.QUEUE -> {
            QueueScreen(
              playbackState = playbackState,
              positionFlow = viewModel.playbackPosition,
              queueItems = queueItems,
              onPlayPauseCurrent = { viewModel.playbackController.togglePlayPause() },
              onSkipToNext = { viewModel.skipToNextInQueue() },
              onPlayQueuedEpisode = { ep, title -> viewModel.playEpisode(ep, title) },
              onMoveUp = { index -> viewModel.moveQueueItem(index, index - 1) },
              onMoveDown = { index -> viewModel.moveQueueItem(index, index + 1) },
              onRemoveFromQueue = { viewModel.removeFromQueue(it) },
              onClearQueue = { viewModel.clearQueue() },
            )
          }
          PodFlowTab.DOWNLOADS -> {
            DownloadsScreen(
              downloads = downloads,
              globalSettings = globalSettings,
              playbackState = playbackState,
              onPlayEpisode = { ep, title -> viewModel.playEpisode(ep, title) },
              onPlayNextEpisode = { ep -> viewModel.playNext(ep) },
              onDownloadEpisode = { ep, pod -> viewModel.requestEpisodeDownload(ep, pod) },
              onCancelDownload = { viewModel.cancelDownload(it) },
              onDeleteDownload = { viewModel.deleteDownload(it) },
              onTogglePlayed = { viewModel.togglePlayed(it) },
            )
          }
        }
      }
    }
  }

  if (showNowPlayingSheet && playbackState.currentEpisode != null) {
    NowPlayingSheet(
      state = playbackState,
      positionFlow = viewModel.playbackPosition,
      upNextItems = queueItems,
      onDismiss = { showNowPlayingSheet = false },
      onPlayPauseClick = { viewModel.playbackController.togglePlayPause() },
      onSeekTo = { viewModel.playbackController.seekTo(it) },
      onSkipBackward = { viewModel.playbackController.skipBackward() },
      onSkipForward = { viewModel.playbackController.skipForward() },
      onSkipToNext = { viewModel.skipToNextInQueue() },
      onPlayQueuedEpisode = { ep, title -> viewModel.playEpisode(ep, title) },
      onSpeedSelected = { viewModel.playbackController.setPlaybackSpeed(it) },
    )
  }

  pendingFilterOverride?.let { pending ->
    val reasonText =
      when (pending.eligibility) {
        DownloadFilterPolicy.Eligibility.TOO_SHORT ->
          stringResource(
            R.string.filter_dialog_too_short,
            pending.episode.title,
            Formatters.formatDurationSeconds(pending.episode.durationSeconds),
            pending.minDurationMinutes,
            pending.podcast.title,
          )
        DownloadFilterPolicy.Eligibility.UNKNOWN_DURATION ->
          stringResource(
            R.string.filter_dialog_unknown,
            pending.episode.title,
            pending.minDurationMinutes,
            pending.podcast.title,
          )
        DownloadFilterPolicy.Eligibility.ELIGIBLE -> ""
      }

    AlertDialog(
      onDismissRequest = { viewModel.dismissOverrideDownload() },
      title = { Text(stringResource(R.string.filter_dialog_title)) },
      text = { Text(stringResource(R.string.filter_dialog_prompt, reasonText)) },
      confirmButton = {
        TextButton(onClick = { viewModel.confirmOverrideDownload() }) {
          Text(stringResource(R.string.filter_dialog_download_anyway))
        }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.dismissOverrideDownload() }) {
          Text(stringResource(R.string.filter_dialog_skip))
        }
      },
    )
  }
}
