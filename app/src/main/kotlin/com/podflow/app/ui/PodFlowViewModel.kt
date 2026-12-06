package com.podflow.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.podflow.app.AppContainer
import com.podflow.app.data.PodcastRepository
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.EpisodeWithPodcast
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.local.QueueItemWithEpisode
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.data.model.GlobalListeningStats
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.data.model.OfflineRetentionMode
import com.podflow.app.data.model.ParsedPodcastFeed
import com.podflow.app.data.model.PodcastSearchResult
import com.podflow.app.data.model.PodcastSettingsResolver
import com.podflow.app.data.remote.ItunesSearchService
import com.podflow.app.download.DownloadRequestResult
import com.podflow.app.player.PlaybackController
import com.podflow.app.player.PlaybackPositionState
import com.podflow.app.player.PlaybackUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PendingFilterOverride(
  val episode: EpisodeEntity,
  val podcast: PodcastEntity,
  val minDurationMinutes: Int,
  val eligibility: DownloadFilterPolicy.Eligibility,
)

data class DiscoverPreviewState(
  val podcast: PodcastSearchResult,
  val isLoading: Boolean = true,
  val parsedFeed: ParsedPodcastFeed? = null,
  val errorMessage: String? = null,
)

data class DiscoverUiState(
  val query: String = "",
  val isSearching: Boolean = false,
  val results: List<PodcastSearchResult> = emptyList(),
  val featured: List<PodcastSearchResult> = ItunesSearchService.featuredPodcasts,
  val subscribingFeedUrls: Set<String> = emptySet(),
  val errorMessage: String? = null,
  val preview: DiscoverPreviewState? = null,
)

class PodFlowViewModel(
  private val repository: PodcastRepository,
  val playbackController: PlaybackController,
) : ViewModel() {

  val globalSettings: StateFlow<GlobalPodcastSettings> = repository.globalSettings
  val linkedBackupUri: StateFlow<String?> = repository.linkedBackupUri
  val lastBackupTimeMs: StateFlow<Long> = repository.lastBackupTimeMs
  val autoBackupEnabled: StateFlow<Boolean> = repository.autoBackupEnabled
  val lastBackupError: StateFlow<String?> = repository.lastBackupError

  val listeningStats: StateFlow<GlobalListeningStats> =
    repository
      .observeListeningStats()
      .stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        GlobalListeningStats(0L, 0L, 0L, 0, emptyList()),
      )

  private val _isBackupBusy = MutableStateFlow(false)
  val isBackupBusy: StateFlow<Boolean> = _isBackupBusy.asStateFlow()

  val subscribedPodcasts: StateFlow<List<PodcastEntity>> =
    repository
      .observeSubscribedPodcasts()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val recentEpisodes: StateFlow<List<EpisodeWithPodcast>> =
    combine(repository.observeRecentEpisodes(), repository.globalSettings) { list, global ->
      list.filter { item ->
        val effective = PodcastSettingsResolver.resolve(item.podcast, global)
        DownloadFilterPolicy.isEligible(
          episodeDurationSeconds = item.episode.durationSeconds,
          filterEnabled = effective.downloadFilterEnabled,
          minDurationMinutes = effective.minDownloadDurationMinutes,
        )
      }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val downloadedEpisodes: StateFlow<List<EpisodeWithPodcast>> =
    repository
      .observeDownloads()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val queueItems: StateFlow<List<QueueItemWithEpisode>> =
    repository
      .observeQueue()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val playbackState: StateFlow<PlaybackUiState> = playbackController.uiState
  val playbackPosition: StateFlow<PlaybackPositionState> = playbackController.positionState

  private val _discoverState = MutableStateFlow(DiscoverUiState())
  val discoverState: StateFlow<DiscoverUiState> = _discoverState.asStateFlow()

  private val _isRefreshing = MutableStateFlow(false)
  val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

  private val _pendingFilterOverride = MutableStateFlow<PendingFilterOverride?>(null)
  val pendingFilterOverride: StateFlow<PendingFilterOverride?> = _pendingFilterOverride.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val messages = _messages.asSharedFlow()

  private var hasLoadedLiveFeatured = false

  private val previewCache =
    object : LinkedHashMap<String, ParsedPodcastFeed>(16, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ParsedPodcastFeed>?): Boolean =
        size > MAX_PREVIEW_CACHE_ENTRIES
    }

  init {
    viewModelScope.launch {
      runCatching { playbackController.ensureConnected() }
    }
  }

  fun ensureFeaturedLoaded() {
    if (hasLoadedLiveFeatured) return
    hasLoadedLiveFeatured = true
    viewModelScope.launch {
      repository.fetchFeaturedPodcasts().onSuccess { liveFeatured ->
        if (liveFeatured.isNotEmpty()) {
          _discoverState.update { it.copy(featured = liveFeatured) }
        }
      }.onFailure {
        hasLoadedLiveFeatured = false
      }
    }
  }

  fun openDiscoverPreview(podcast: PodcastSearchResult) {
    val cached = previewCache[podcast.feedUrl]
    if (cached != null) {
      _discoverState.update {
        it.copy(preview = DiscoverPreviewState(podcast = podcast, isLoading = false, parsedFeed = cached))
      }
      return
    }

    _discoverState.update {
      it.copy(preview = DiscoverPreviewState(podcast = podcast, isLoading = true))
    }

    viewModelScope.launch {
      repository
        .previewPodcastFeed(podcast.feedUrl)
        .onSuccess { feed ->
          val trimmedFeed = feed.copy(episodes = feed.episodes.take(10))
          previewCache[podcast.feedUrl] = trimmedFeed
          _discoverState.update { current ->
            if (current.preview?.podcast?.feedUrl == podcast.feedUrl) {
              current.copy(
                preview = DiscoverPreviewState(podcast = podcast, isLoading = false, parsedFeed = trimmedFeed)
              )
            } else {
              current
            }
          }
        }
        .onFailure { err ->
          _discoverState.update { current ->
            if (current.preview?.podcast?.feedUrl == podcast.feedUrl) {
              current.copy(
                preview =
                  DiscoverPreviewState(
                    podcast = podcast,
                    isLoading = false,
                    errorMessage = err.localizedMessage ?: "Couldn't load podcast description",
                  )
              )
            } else {
              current
            }
          }
        }
    }
  }

  fun dismissDiscoverPreview() {
    _discoverState.update { it.copy(preview = null) }
  }

  fun observePodcast(feedUrl: String): Flow<PodcastEntity?> = repository.observePodcast(feedUrl)

  fun observeEpisodes(feedUrl: String): Flow<List<EpisodeEntity>> = repository.observeEpisodes(feedUrl)

  fun updateSearchQuery(query: String) {
    _discoverState.update { it.copy(query = query, errorMessage = null) }
    if (query.isBlank()) {
      _discoverState.update { it.copy(results = emptyList(), isSearching = false) }
    }
  }

  fun searchPodcasts() {
    val query = _discoverState.value.query.trim()
    if (query.isEmpty()) return
    viewModelScope.launch {
      _discoverState.update { it.copy(isSearching = true, errorMessage = null) }
      repository
        .searchPodcasts(query)
        .onSuccess { list ->
          _discoverState.update { it.copy(isSearching = false, results = list) }
        }
        .onFailure { err ->
          _discoverState.update {
            it.copy(
              isSearching = false,
              errorMessage = err.localizedMessage ?: "Search failed. Check your internet connection.",
            )
          }
        }
    }
  }

  fun subscribe(feedUrl: String, fallbackArtworkUrl: String = "", onSubscribed: ((String) -> Unit)? = null) {
    val normalized = feedUrl.trim()
    if (normalized.isEmpty()) return
    viewModelScope.launch {
      _discoverState.update { it.copy(subscribingFeedUrls = it.subscribingFeedUrls + normalized) }
      repository
        .subscribeByFeedUrl(normalized, fallbackArtworkUrl)
        .onSuccess { result ->
          _messages.tryEmit("Subscribed to ${result.podcast.title} (${result.totalEpisodes} episodes)")
          onSubscribed?.invoke(result.podcast.feedUrl)
        }
        .onFailure { err ->
          _messages.tryEmit(err.localizedMessage ?: "Failed to load RSS feed")
        }
      _discoverState.update { it.copy(subscribingFeedUrls = it.subscribingFeedUrls - normalized) }
    }
  }

  fun refreshAllPodcasts() {
    if (_isRefreshing.value) return
    viewModelScope.launch {
      _isRefreshing.value = true
      val result = repository.refreshAllPodcasts()
      _isRefreshing.value = false
      val msg =
        when {
          result.refreshedPodcasts == 0 -> "No podcasts to refresh"
          result.totalNewEpisodes > 0 ->
            "Refreshed ${result.refreshedPodcasts} podcast${if (result.refreshedPodcasts == 1) "" else "s"} • ${result.totalNewEpisodes} new episode${if (result.totalNewEpisodes == 1) "" else "s"}"
          else -> "All podcasts up to date"
        }
      _messages.tryEmit(msg)
    }
  }

  fun refreshPodcast(feedUrl: String) {
    if (_isRefreshing.value) return
    viewModelScope.launch {
      _isRefreshing.value = true
      repository
        .refreshPodcast(feedUrl)
        .onSuccess { result ->
          val msg =
            when {
              result.newEpisodesCount > 0 -> {
                val autoInfo =
                  result.autoDownloadResult?.takeIf { it.enqueuedCount > 0 }?.let {
                    " • Downloading ${it.enqueuedCount}"
                  }.orEmpty()
                "${result.newEpisodesCount} new episode${if (result.newEpisodesCount == 1) "" else "s"}$autoInfo"
              }
              else -> "${result.podcast.title} is up to date"
            }
          _messages.tryEmit(msg)
        }
        .onFailure { err ->
          _messages.tryEmit(err.localizedMessage ?: "Refresh failed")
        }
      _isRefreshing.value = false
    }
  }

  fun unsubscribe(feedUrl: String, onComplete: () -> Unit = {}) {
    viewModelScope.launch {
      repository.unsubscribe(feedUrl)
      _messages.tryEmit("Unsubscribed from podcast")
      onComplete()
    }
  }

  fun saveGlobalSettings(
    settings: GlobalPodcastSettings,
    downloadMatchingNow: Boolean = false,
  ) {
    viewModelScope.launch {
      val prunedCount =
        repository.updateGlobalSettings(
          settings = settings,
          protectedEpisodeId = playbackState.value.currentEpisode?.id,
        )
      if (downloadMatchingNow) {
        val batch = repository.downloadMatchingForGlobalPodcasts()
        val parts = buildList {
          add("Global settings saved")
          if (batch.enqueuedCount > 0) {
            add("Queued ${batch.enqueuedCount} episode${if (batch.enqueuedCount == 1) "" else "s"}")
          }
          if (prunedCount > 0) {
            add("Removed $prunedCount old offline")
          }
        }
        _messages.tryEmit(parts.joinToString(" • "))
      } else {
        val parts = buildList {
          add("Global settings saved")
          if (prunedCount > 0) {
            add("Removed $prunedCount old offline episode${if (prunedCount == 1) "" else "s"}")
          }
        }
        _messages.tryEmit(parts.joinToString(" • "))
      }
    }
  }

  fun savePodcastSettings(
    feedUrl: String,
    useCustomSettings: Boolean,
    filterEnabled: Boolean,
    minDurationMinutes: Int,
    autoDownloadEnabled: Boolean,
    retentionMode: OfflineRetentionMode,
    retentionMaxCount: Int,
    retentionMaxDays: Int,
    downloadMatchingNow: Boolean = false,
  ) {
    viewModelScope.launch {
      val prunedCount =
        repository.updatePodcastDownloadSettings(
          feedUrl = feedUrl,
          useCustomSettings = useCustomSettings,
          filterEnabled = filterEnabled,
          minDurationMinutes = minDurationMinutes,
          autoDownloadEnabled = autoDownloadEnabled,
          retentionMode = retentionMode,
          retentionMaxCount = retentionMaxCount,
          retentionMaxDays = retentionMaxDays,
          protectedEpisodeId = playbackState.value.currentEpisode?.id,
        )

      if (downloadMatchingNow) {
        val batch = repository.downloadMatchingEpisodesForPodcast(feedUrl)
        val parts = buildList {
          add(if (useCustomSettings) "Custom settings saved" else "Using global settings")
          if (batch.enqueuedCount > 0) {
            add("Queued ${batch.enqueuedCount} episode${if (batch.enqueuedCount == 1) "" else "s"}")
          }
          if (prunedCount > 0) {
            add("Removed $prunedCount old offline")
          }
        }
        _messages.tryEmit(parts.joinToString(" • "))
      } else {
        val parts = buildList {
          add(if (useCustomSettings) "Custom podcast settings saved" else "Reset to global settings")
          if (prunedCount > 0) {
            add("Removed $prunedCount old offline episode${if (prunedCount == 1) "" else "s"}")
          }
        }
        _messages.tryEmit(parts.joinToString(" • "))
      }
    }
  }

  fun requestEpisodeDownload(
    episode: EpisodeEntity,
    podcast: PodcastEntity,
    bypassFilter: Boolean = false,
  ) {
    viewModelScope.launch {
      when (val result = repository.requestEpisodeDownload(episode, podcast, bypassFilter)) {
        is DownloadRequestResult.Enqueued -> _messages.tryEmit("Downloading \"${episode.title}\"")
        is DownloadRequestResult.AlreadyDownloaded -> _messages.tryEmit("Already downloaded")
        is DownloadRequestResult.BlockedByDurationFilter -> {
          _pendingFilterOverride.value =
            PendingFilterOverride(
              episode = episode,
              podcast = podcast,
              minDurationMinutes = result.minDurationMinutes,
              eligibility = result.eligibility,
            )
        }
      }
    }
  }

  fun confirmOverrideDownload() {
    val pending = _pendingFilterOverride.value ?: return
    _pendingFilterOverride.value = null
    requestEpisodeDownload(pending.episode, pending.podcast, bypassFilter = true)
  }

  fun dismissOverrideDownload() {
    _pendingFilterOverride.value = null
  }

  fun cancelDownload(episodeId: String) {
    viewModelScope.launch {
      repository.cancelDownload(episodeId)
      _messages.tryEmit("Download canceled")
    }
  }

  fun deleteDownload(episodeId: String) {
    viewModelScope.launch {
      repository.deleteDownload(episodeId)
      _messages.tryEmit("Removed offline download")
    }
  }

  fun togglePlayed(episode: EpisodeEntity) {
    viewModelScope.launch {
      repository.markEpisodePlayed(episode.id, !episode.isPlayed)
    }
  }

  fun playEpisode(episode: EpisodeEntity, podcastTitle: String) {
    val previous = playbackState.value.currentEpisode
    val pos = playbackPosition.value
    val switchingFromDifferentUnfinished =
      previous != null &&
        previous.id != episode.id &&
        !previous.isPlayed &&
        (pos.durationMs <= 0L || pos.positionMs < pos.durationMs - 15_000L)
    playbackController.playEpisode(episode, podcastTitle)
    if (switchingFromDifferentUnfinished) {
      _messages.tryEmit("Queued \"${previous.title}\" to resume next")
    }
  }

  fun playNext(episode: EpisodeEntity) {
    val currentId = playbackState.value.currentEpisode?.id
    if (episode.id == currentId) {
      _messages.tryEmit("Already playing")
      return
    }
    viewModelScope.launch {
      repository.enqueuePlayNext(episode.id, currentId)
      _messages.tryEmit("Play Next: \"${episode.title}\"")
    }
  }

  fun removeFromQueue(episodeId: String) {
    viewModelScope.launch {
      repository.removeFromQueue(episodeId)
    }
  }

  fun moveQueueItem(fromIndex: Int, toIndex: Int) {
    viewModelScope.launch {
      repository.moveQueueItem(fromIndex, toIndex)
    }
  }

  fun clearQueue() {
    viewModelScope.launch {
      repository.clearQueue()
      _messages.tryEmit("Queue cleared")
    }
  }

  fun skipToNextInQueue() {
    playbackController.skipToNextInQueue()
  }

  fun exportBackupToWriter(
    uriString: String,
    writeText: suspend (String) -> Unit,
  ) {
    if (_isBackupBusy.value) return
    viewModelScope.launch {
      _isBackupBusy.value = true
      runCatching {
        val json = repository.exportBackupJson()
        writeText(json)
        repository.recordLinkedBackupUri(uriString)
      }
        .onSuccess {
          _messages.tryEmit("Backup saved to cloud storage")
        }
        .onFailure { err ->
          _messages.tryEmit(err.localizedMessage ?: "Failed to save backup")
        }
      _isBackupBusy.value = false
    }
  }

  fun setAutoBackupEnabled(enabled: Boolean) {
    repository.setAutoBackupEnabled(enabled)
  }

  fun restoreBackupFromReader(
    uriString: String? = null,
    readText: suspend () -> String,
  ) {
    if (_isBackupBusy.value) return
    viewModelScope.launch {
      _isBackupBusy.value = true
      runCatching {
        val raw = readText()
        repository.restoreFromBackupJson(raw).getOrThrow()
      }
        .onSuccess { summary ->
          if (!uriString.isNullOrBlank()) {
            repository.recordLinkedBackupUri(uriString)
          }
          val msg =
            "Restored ${summary.podcastsRestored} podcast${if (summary.podcastsRestored == 1) "" else "s"}" +
              (if (summary.customOverridesRestored > 0) " (${summary.customOverridesRestored} custom)" else "") +
              " & ${summary.progressRestored} progress item${if (summary.progressRestored == 1) "" else "s"}"
          _messages.tryEmit(msg)
        }
        .onFailure { err ->
          _messages.tryEmit(err.localizedMessage ?: "Failed to restore backup file")
        }
      _isBackupBusy.value = false
    }
  }

  fun emitMessage(message: String) {
    _messages.tryEmit(message)
  }

  companion object {
    private const val MAX_PREVIEW_CACHE_ENTRIES = 10

    fun factory(container: AppContainer): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          PodFlowViewModel(
            repository = container.repository,
            playbackController = container.playbackController,
          ) as T
      }
  }
}
