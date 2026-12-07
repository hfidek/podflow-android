package com.podflow.app.player

import android.content.Context
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import com.podflow.app.R
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.EpisodeWithPodcast
import com.podflow.app.data.local.PodcastDao
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.data.model.PodcastSettingsResolver
import com.podflow.app.ui.Formatters

/**
 * Builds the browsable Media3 MediaLibrary tree for Android Auto and Bluetooth/car clients:
 *
 * Root (podflow_root)
 *  ├── Up Next (podflow_tab_queue)         -> Queued episodes (with resume timestamps)
 *  ├── Latest (podflow_tab_latest)         -> Recent episodes (respecting length filters)
 *  ├── Shows (podflow_tab_shows) [Grid]    -> Subscribed podcasts -> Podcast episodes
 *  └── Downloads (podflow_tab_downloads)   -> Offline-ready downloaded episodes
 */
object PodcastAutoCatalog {

  const val ROOT_ID = "podflow_root"
  const val TAB_QUEUE = "podflow_tab_queue"
  const val TAB_LATEST = "podflow_tab_latest"
  const val TAB_SHOWS = "podflow_tab_shows"
  const val TAB_DOWNLOADS = "podflow_tab_downloads"
  const val PODCAST_PREFIX = "podflow_show::"

  fun isPodcastNodeId(mediaId: String): Boolean = mediaId.startsWith(PODCAST_PREFIX)

  fun podcastNodeId(feedUrl: String): String = "$PODCAST_PREFIX$feedUrl"

  fun extractFeedUrl(podcastNodeId: String): String = podcastNodeId.removePrefix(PODCAST_PREFIX)

  fun rootMediaItem(): MediaItem =
    browsableItem(
      mediaId = ROOT_ID,
      title = "PodFlow",
      mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
      browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
      playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
    )

  fun rootTabs(context: Context? = null): List<MediaItem> =
    listOf(
      browsableItem(
        mediaId = TAB_QUEUE,
        title = context?.getString(R.string.auto_tab_queue) ?: "Up Next",
        subtitle = context?.getString(R.string.auto_tab_queue_sub) ?: "Queued & resume episodes",
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
      ),
      browsableItem(
        mediaId = TAB_LATEST,
        title = context?.getString(R.string.auto_tab_latest) ?: "Latest",
        subtitle = context?.getString(R.string.auto_tab_latest_sub) ?: "Newest episodes",
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
      ),
      browsableItem(
        mediaId = TAB_SHOWS,
        title = context?.getString(R.string.auto_tab_shows) ?: "Shows",
        subtitle = context?.getString(R.string.auto_tab_shows_sub) ?: "Subscribed podcasts",
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS,
        browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
      ),
      browsableItem(
        mediaId = TAB_DOWNLOADS,
        title = context?.getString(R.string.auto_tab_downloads) ?: "Downloads",
        subtitle = context?.getString(R.string.auto_tab_downloads_sub) ?: "Offline episodes",
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
      ),
    )

  suspend fun getChildren(
    parentId: String,
    dao: PodcastDao,
    globalSettings: GlobalPodcastSettings,
    context: Context? = null,
  ): List<MediaItem> =
    when {
      parentId == ROOT_ID -> rootTabs(context)
      parentId == TAB_QUEUE -> {
        dao.getQueueItems().map { queued ->
          val item = queued.episodeWithPodcast
          playableEpisodeItem(item.episode, item.podcast, includeResumeHint = true, context = context)
        }
      }
      parentId == TAB_LATEST -> {
        dao
          .getRecentEpisodes(limit = 50)
          .filter { item ->
            val effective = PodcastSettingsResolver.resolve(item.podcast, globalSettings)
            DownloadFilterPolicy.isEligible(
              episodeDurationSeconds = item.episode.durationSeconds,
              filterEnabled = effective.downloadFilterEnabled,
              minDurationMinutes = effective.minDownloadDurationMinutes,
            )
          }
          .map { item -> playableEpisodeItem(item.episode, item.podcast, includeResumeHint = true, context = context) }
      }
      parentId == TAB_SHOWS -> {
        dao.getAllPodcasts().sortedByDescending { it.subscribedAt }.map { podcast ->
          browsablePodcastItem(podcast)
        }
      }
      parentId == TAB_DOWNLOADS -> {
        dao.getDownloadedEpisodes().map { item ->
          playableEpisodeItem(item.episode, item.podcast, includeResumeHint = true, context = context)
        }
      }
      isPodcastNodeId(parentId) -> {
        val feedUrl = extractFeedUrl(parentId)
        val podcast = dao.getPodcast(feedUrl) ?: return emptyList()
        val effective = PodcastSettingsResolver.resolve(podcast, globalSettings)
        dao
          .getEpisodesForPodcast(feedUrl)
          .filter { ep ->
            DownloadFilterPolicy.isEligible(
              episodeDurationSeconds = ep.durationSeconds,
              filterEnabled = effective.downloadFilterEnabled,
              minDurationMinutes = effective.minDownloadDurationMinutes,
            )
          }
          .take(50)
          .map { ep -> playableEpisodeItem(ep, podcast, includeResumeHint = true, context = context) }
      }
      else -> emptyList()
    }

  suspend fun search(
    query: String,
    dao: PodcastDao,
    globalSettings: GlobalPodcastSettings,
    context: Context? = null,
  ): List<MediaItem> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return emptyList()
    return dao
      .searchLocalEpisodes(trimmed, limit = 25)
      .filter { item ->
        val effective = PodcastSettingsResolver.resolve(item.podcast, globalSettings)
        DownloadFilterPolicy.isEligible(
          episodeDurationSeconds = item.episode.durationSeconds,
          filterEnabled = effective.downloadFilterEnabled,
          minDurationMinutes = effective.minDownloadDurationMinutes,
        )
      }
      .map { item -> playableEpisodeItem(item.episode, item.podcast, includeResumeHint = true, context = context) }
  }

  suspend fun getItem(mediaId: String, dao: PodcastDao, context: Context? = null): MediaItem? =
    when {
      mediaId == ROOT_ID -> rootMediaItem()
      mediaId in setOf(TAB_QUEUE, TAB_LATEST, TAB_SHOWS, TAB_DOWNLOADS) ->
        rootTabs(context).firstOrNull { it.mediaId == mediaId }
      isPodcastNodeId(mediaId) -> dao.getPodcast(extractFeedUrl(mediaId))?.let { browsablePodcastItem(it) }
      else -> dao.getEpisodeWithPodcast(mediaId)?.let { playableEpisodeItem(it.episode, it.podcast, includeResumeHint = true, context = context) }
    }

  fun browsablePodcastItem(podcast: PodcastEntity): MediaItem =
    browsableItem(
      mediaId = podcastNodeId(podcast.feedUrl),
      title = podcast.title,
      subtitle = podcast.author,
      artworkUrl = podcast.artworkUrl,
      mediaType = MediaMetadata.MEDIA_TYPE_PODCAST,
      playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
    )

  fun playableEpisodeItem(
    episode: EpisodeEntity,
    podcast: PodcastEntity,
    includeResumeHint: Boolean = false,
    context: Context? = null,
  ): MediaItem {
    val subtitleParts = buildList {
      add(podcast.title)
      if (episode.durationSeconds > 0L) {
        add(Formatters.formatDurationSeconds(episode.durationSeconds))
      }
      if (includeResumeHint && episode.playbackPositionMs > 0L && !episode.isPlayed) {
        val ts = Formatters.formatTimestampMs(episode.playbackPositionMs)
        add(context?.getString(R.string.auto_resume_hint, ts) ?: "Resume $ts")
      }
    }

    val completionExtras =
      Bundle().apply {
        val status =
          when {
            episode.isPlayed -> MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED
            episode.playbackPositionMs > 0L -> MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED
            else -> MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_NOT_PLAYED
          }
        putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, status)
        val durationMs = episode.durationSeconds * 1000L
        if (durationMs > 0L && episode.playbackPositionMs > 0L && !episode.isPlayed) {
          val fraction = (episode.playbackPositionMs.toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)
          putDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE, fraction)
        }
      }

    val art = episode.artworkUrl.ifBlank { podcast.artworkUrl }
    val metadata =
      MediaMetadata.Builder()
        .setTitle(episode.title)
        .setSubtitle(subtitleParts.joinToString(" • "))
        .setArtist(podcast.title)
        .setAlbumTitle(podcast.title)
        .setIsBrowsable(false)
        .setIsPlayable(true)
        .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
        .setExtras(completionExtras)
        .apply {
          if (art.isNotBlank()) {
            setArtworkUri(art.toUri())
          }
        }
        .build()

    return MediaItem.Builder()
      .setMediaId(episode.id)
      .setMediaMetadata(metadata)
      .build()
  }

  private fun browsableItem(
    mediaId: String,
    title: String,
    subtitle: String? = null,
    artworkUrl: String = "",
    mediaType: Int,
    browsableStyle: Int = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
    playableStyle: Int = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
  ): MediaItem {
    val extras =
      Bundle().apply {
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, browsableStyle)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, playableStyle)
      }
    val metadata =
      MediaMetadata.Builder()
        .setTitle(title)
        .apply {
          if (!subtitle.isNullOrBlank()) setSubtitle(subtitle)
          if (artworkUrl.isNotBlank()) setArtworkUri(artworkUrl.toUri())
        }
        .setIsBrowsable(true)
        .setIsPlayable(false)
        .setMediaType(mediaType)
        .setExtras(extras)
        .build()

    return MediaItem.Builder()
      .setMediaId(mediaId)
      .setMediaMetadata(metadata)
      .build()
  }
}
