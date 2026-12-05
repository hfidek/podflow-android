package com.podflow.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.podflow.app.AppContainer
import com.podflow.app.data.PodcastRepository
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.EpisodeWithPodcast
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.data.model.PodcastSearchResult
import com.podflow.app.data.remote.ItunesSearchService
import com.podflow.app.download.DownloadRequestResult
import com.podflow.app.player.PlaybackController
import com.podflow.app.player.PlaybackUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PendingFilterOverride(
  val episode: EpisodeEntity,
  val podcast: PodcastEntity,
  val minDurationMinutes: Int,
  val eligibility: DownloadFilterPolicy.Eligibility,
)

data class DiscoverUiState(
  val query: String = "",
  val isSearching: Boolean = false,
  val results: List<PodcastSearchResult> = emptyList(),
  val featured: List<PodcastSearchResult> = ItunesSearchService.featuredPodcasts,
  val subscribingFeedUrls: Set<String> = emptySet(),
  val errorMessage: String? = null,
)

class PodFlowViewModel(
  private val repository: PodcastRepository,
  val playbackController: PlaybackController,
) : ViewModel() {

  val subscribedPodcasts: StateFlow<List<PodcastEntity>> =
    repository
      .observeSubscribedPodcasts()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val recentEpisodes: StateFlow<List<EpisodeWithPodcast>> =
    repository
      .observeRecentEpisodes()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val downloadedEpisodes: StateFlow<List<EpisodeWithPodcast>> =
    repository
      .observeDownloads()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val playbackState: StateFlow<PlaybackUiState> = playbackController.uiState

  private val _discoverState = MutableStateFlow(DiscoverUiState())
  val discoverState: StateFlow<DiscoverUiState> = _discoverState.asStateFlow()

  private val _isRefreshing = MutableStateFlow(false)
  val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

  private val _pendingFilterOverride = MutableStateFlow<PendingFilterOverride?>(null)
  val pendingFilterOverride: StateFlow<PendingFilterOverride?> = _pendingFilterOverride.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val messages = _messages.asSharedFlow()

  init {
    viewModelScope.launch {
      runCatching { playbackController.ensureConnected() }
    }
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
      val count = repository.refreshAllPodcasts()
      _isRefreshing.value = false
      _messages.tryEmit(
        if (count > 0) "Refreshed $count podcast${if (count == 1) "" else "s"}" else "No podcasts to refresh"
      )
    }
  }

  fun refreshPodcast(feedUrl: String) {
    if (_isRefreshing.value) return
    viewModelScope.launch {
      _isRefreshing.value = true
      repository
        .refreshPodcast(feedUrl)
        .onSuccess { result ->
          val autoInfo =
            result.autoDownloadResult?.takeIf { it.enqueuedCount > 0 }?.let {
              " • Auto-downloading ${it.enqueuedCount} matching"
            }.orEmpty()
          _messages.tryEmit("Updated ${result.podcast.title}$autoInfo")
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

  fun saveDownloadFilterSettings(
    feedUrl: String,
    filterEnabled: Boolean,
    minDurationMinutes: Int,
    autoDownloadEnabled: Boolean,
    downloadMatchingNow: Boolean = false,
  ) {
    viewModelScope.launch {
      repository.updateDownloadFilterSettings(
        feedUrl = feedUrl,
        filterEnabled = filterEnabled,
        minDurationMinutes = minDurationMinutes,
        autoDownloadEnabled = autoDownloadEnabled,
      )
      if (downloadMatchingNow) {
        val batch = repository.downloadMatchingEpisodesForPodcast(feedUrl)
        val skipped = batch.skippedTooShortCount + batch.skippedUnknownDurationCount
        val summary =
          buildString {
            append("Filter saved • Queued ${batch.enqueuedCount} episode")
            if (batch.enqueuedCount != 1) append("s")
            if (skipped > 0 && filterEnabled) {
              append(" (skipped $skipped under ${minDurationMinutes}m)")
            }
          }
        _messages.tryEmit(summary)
      } else {
        val label =
          if (filterEnabled && minDurationMinutes > 0) {
            "Download filter set: only episodes ≥ ${minDurationMinutes} min"
          } else {
            "Download length filter turned off"
          }
        _messages.tryEmit(label)
      }
    }
  }

  fun downloadMatchingForPodcast(feedUrl: String) {
    viewModelScope.launch {
      val batch = repository.downloadMatchingEpisodesForPodcast(feedUrl)
      val skipped = batch.skippedTooShortCount + batch.skippedUnknownDurationCount
      val message =
        when {
          batch.enqueuedCount > 0 && skipped > 0 ->
            "Queued ${batch.enqueuedCount} matching episodes (skipped $skipped by length filter)"
          batch.enqueuedCount > 0 -> "Queued ${batch.enqueuedCount} episodes for offline playback"
          skipped > 0 -> "No matching unplayed episodes ($skipped skipped by length filter)"
          else -> "All eligible episodes are already downloaded or played"
        }
      _messages.tryEmit(message)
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
    playbackController.playEpisode(episode, podcastTitle)
  }

  companion object {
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
