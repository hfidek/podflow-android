package com.podflow.app.data.model

enum class DownloadStatus {
  NOT_DOWNLOADED,
  QUEUED,
  DOWNLOADING,
  DOWNLOADED,
  FAILED,
}

enum class OfflineRetentionMode {
  UNLIMITED,
  BY_QUANTITY,
  BY_DAYS_OLD,
}

data class PodcastSearchResult(
  val feedUrl: String,
  val title: String,
  val author: String,
  val artworkUrl: String,
  val genre: String = "",
  val episodeCount: Int = 0,
)

data class ParsedPodcastFeed(
  val feedUrl: String,
  val title: String,
  val author: String,
  val description: String,
  val artworkUrl: String,
  val episodes: List<ParsedEpisode>,
)

data class ParsedEpisode(
  val id: String,
  val title: String,
  val description: String,
  val audioUrl: String,
  val artworkUrl: String,
  val publishedAt: Long,
  val durationSeconds: Long,
)
