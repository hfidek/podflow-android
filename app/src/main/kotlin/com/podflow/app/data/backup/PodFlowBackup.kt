package com.podflow.app.data.backup

import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.AppLanguage
import com.podflow.app.data.model.ArchivedStats
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.data.model.OfflineRetentionMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PodFlowBackup(
  val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
  val exportedAtMillis: Long = 0L,
  val globalSettings: GlobalSettingsBackupDto = GlobalSettingsBackupDto(),
  val archivedStats: ArchivedStatsBackupDto = ArchivedStatsBackupDto(),
  val podcasts: List<PodcastBackupDto> = emptyList(),
  val episodeProgress: List<EpisodeProgressBackupDto> = emptyList(),
  val queueEpisodeIds: List<String> = emptyList(),
) {
  companion object {
    const val CURRENT_SCHEMA_VERSION = 1
  }
}

@Serializable
data class GlobalSettingsBackupDto(
  val downloadFilterEnabled: Boolean = false,
  val minDownloadDurationMinutes: Int = 30,
  val autoDownloadEnabled: Boolean = false,
  val retentionMode: String = OfflineRetentionMode.UNLIMITED.name,
  val retentionMaxCount: Int = 5,
  val retentionMaxDays: Int = 30,
  val appLanguage: String = AppLanguage.SYSTEM.name,
)

@Serializable
data class ArchivedStatsBackupDto(
  val listeningTimeMs: Long = 0L,
  val timeSavedSkippingMs: Long = 0L,
  val timeSavedSpeedMs: Long = 0L,
)

@Serializable
data class PodcastBackupDto(
  val feedUrl: String,
  val title: String,
  val author: String,
  val description: String = "",
  val artworkUrl: String = "",
  val subscribedAt: Long = 0L,
  val useCustomSettings: Boolean = false,
  val downloadFilterEnabled: Boolean = false,
  val minDownloadDurationMinutes: Int = 30,
  val autoDownloadEnabled: Boolean = false,
  val retentionMode: String = OfflineRetentionMode.UNLIMITED.name,
  val retentionMaxCount: Int = 5,
  val retentionMaxDays: Int = 30,
  val listeningTimeMs: Long = 0L,
  val timeSavedSkippingMs: Long = 0L,
  val timeSavedSpeedMs: Long = 0L,
)

@Serializable
data class EpisodeProgressBackupDto(
  val episodeId: String,
  val podcastFeedUrl: String,
  val playbackPositionMs: Long,
  val isPlayed: Boolean,
)

data class BackupRestoreSummary(
  val podcastsRestored: Int,
  val customOverridesRestored: Int,
  val progressRestored: Int,
  val feedsRefreshed: Int,
)

object PodFlowBackupCodec {
  private val json =
    Json {
      prettyPrint = true
      ignoreUnknownKeys = true
      encodeDefaults = true
    }

  fun encode(
    globalSettings: GlobalPodcastSettings,
    archivedStats: ArchivedStats,
    podcasts: List<PodcastEntity>,
    episodesWithProgress: List<EpisodeEntity>,
    queueEpisodeIds: List<String>,
    nowMillis: Long = System.currentTimeMillis(),
  ): String {
    val payload =
      PodFlowBackup(
        schemaVersion = PodFlowBackup.CURRENT_SCHEMA_VERSION,
        exportedAtMillis = nowMillis,
        globalSettings =
          GlobalSettingsBackupDto(
            downloadFilterEnabled = globalSettings.downloadFilterEnabled,
            minDownloadDurationMinutes = globalSettings.minDownloadDurationMinutes,
            autoDownloadEnabled = globalSettings.autoDownloadEnabled,
            retentionMode = globalSettings.retentionMode.name,
            retentionMaxCount = globalSettings.retentionMaxCount,
            retentionMaxDays = globalSettings.retentionMaxDays,
            appLanguage = globalSettings.appLanguage.name,
          ),
        archivedStats =
          ArchivedStatsBackupDto(
            listeningTimeMs = archivedStats.listeningTimeMs,
            timeSavedSkippingMs = archivedStats.timeSavedSkippingMs,
            timeSavedSpeedMs = archivedStats.timeSavedSpeedMs,
          ),
        podcasts =
          podcasts.map { p ->
            PodcastBackupDto(
              feedUrl = p.feedUrl,
              title = p.title,
              author = p.author,
              description = p.description,
              artworkUrl = p.artworkUrl,
              subscribedAt = p.subscribedAt,
              useCustomSettings = p.useCustomSettings,
              downloadFilterEnabled = p.downloadFilterEnabled,
              minDownloadDurationMinutes = p.minDownloadDurationMinutes,
              autoDownloadEnabled = p.autoDownloadEnabled,
              retentionMode = p.retentionMode.name,
              retentionMaxCount = p.retentionMaxCount,
              retentionMaxDays = p.retentionMaxDays,
              listeningTimeMs = p.listeningTimeMs,
              timeSavedSkippingMs = p.timeSavedSkippingMs,
              timeSavedSpeedMs = p.timeSavedSpeedMs,
            )
          },
        episodeProgress =
          episodesWithProgress.map { ep ->
            EpisodeProgressBackupDto(
              episodeId = ep.id,
              podcastFeedUrl = ep.podcastFeedUrl,
              playbackPositionMs = ep.playbackPositionMs,
              isPlayed = ep.isPlayed,
            )
          },
        queueEpisodeIds = queueEpisodeIds,
      )
    return json.encodeToString(payload)
  }

  fun decode(rawJson: String): Result<PodFlowBackup> =
    runCatching {
      val parsed = json.decodeFromString<PodFlowBackup>(rawJson.trim())
      require(parsed.schemaVersion >= 1) { "Unsupported backup format" }
      parsed
    }

  fun toGlobalSettings(dto: GlobalSettingsBackupDto): GlobalPodcastSettings =
    GlobalPodcastSettings(
      downloadFilterEnabled = dto.downloadFilterEnabled,
      minDownloadDurationMinutes = dto.minDownloadDurationMinutes.coerceIn(0, 600),
      autoDownloadEnabled = dto.autoDownloadEnabled,
      retentionMode =
        runCatching { OfflineRetentionMode.valueOf(dto.retentionMode) }
          .getOrDefault(OfflineRetentionMode.UNLIMITED),
      retentionMaxCount = dto.retentionMaxCount.coerceIn(1, 200),
      retentionMaxDays = dto.retentionMaxDays.coerceIn(1, 365),
      appLanguage = AppLanguage.fromStored(dto.appLanguage),
    )

  fun toArchivedStats(dto: ArchivedStatsBackupDto): ArchivedStats =
    ArchivedStats(
      listeningTimeMs = dto.listeningTimeMs.coerceAtLeast(0L),
      timeSavedSkippingMs = dto.timeSavedSkippingMs.coerceAtLeast(0L),
      timeSavedSpeedMs = dto.timeSavedSpeedMs.coerceAtLeast(0L),
    )

  fun toPodcastEntity(dto: PodcastBackupDto, nowMillis: Long): PodcastEntity =
    PodcastEntity(
      feedUrl = dto.feedUrl,
      title = dto.title,
      author = dto.author,
      description = dto.description,
      artworkUrl = dto.artworkUrl,
      subscribedAt = dto.subscribedAt.takeIf { it > 0L } ?: nowMillis,
      lastRefreshedAt = 0L,
      downloadFilterEnabled = dto.downloadFilterEnabled,
      minDownloadDurationMinutes = dto.minDownloadDurationMinutes.coerceIn(0, 600),
      autoDownloadEnabled = dto.autoDownloadEnabled,
      retentionMode =
        runCatching { OfflineRetentionMode.valueOf(dto.retentionMode) }
          .getOrDefault(OfflineRetentionMode.UNLIMITED),
      retentionMaxCount = dto.retentionMaxCount.coerceIn(1, 200),
      retentionMaxDays = dto.retentionMaxDays.coerceIn(1, 365),
      useCustomSettings = dto.useCustomSettings,
      listeningTimeMs = dto.listeningTimeMs.coerceAtLeast(0L),
      timeSavedSkippingMs = dto.timeSavedSkippingMs.coerceAtLeast(0L),
      timeSavedSpeedMs = dto.timeSavedSpeedMs.coerceAtLeast(0L),
    )
}
