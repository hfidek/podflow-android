package com.podflow.app.data.backup

import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.ArchivedStats
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.data.model.ListeningStatsAggregator
import com.podflow.app.data.model.OfflineRetentionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupAndStatsTest {

  @Test
  fun backupCodec_roundTripsGlobalAndPerPodcastSettingsStatsProgressAndQueue() {
    val global =
      GlobalPodcastSettings(
        downloadFilterEnabled = true,
        minDownloadDurationMinutes = 35,
        autoDownloadEnabled = true,
        retentionMode = OfflineRetentionMode.BY_QUANTITY,
        retentionMaxCount = 7,
        retentionMaxDays = 21,
      )
    val archived =
      ArchivedStats(
        listeningTimeMs = 7_200_000L,
        timeSavedSkippingMs = 300_000L,
        timeSavedSpeedMs = 600_000L,
      )
    val podcasts =
      listOf(
        PodcastEntity(
          feedUrl = "https://example.com/a.xml",
          title = "Show A",
          author = "Alice",
          description = "About A",
          artworkUrl = "https://example.com/a.jpg",
          subscribedAt = 1000L,
          lastRefreshedAt = 2000L,
          useCustomSettings = true,
          downloadFilterEnabled = true,
          minDownloadDurationMinutes = 60,
          autoDownloadEnabled = false,
          retentionMode = OfflineRetentionMode.BY_DAYS_OLD,
          retentionMaxCount = 3,
          retentionMaxDays = 14,
          listeningTimeMs = 3_600_000L,
          timeSavedSkippingMs = 180_000L,
          timeSavedSpeedMs = 90_000L,
        ),
        PodcastEntity(
          feedUrl = "https://example.com/b.xml",
          title = "Show B",
          author = "Bob",
          description = "About B",
          artworkUrl = "",
          subscribedAt = 1500L,
          lastRefreshedAt = 2500L,
          useCustomSettings = false,
          listeningTimeMs = 1_800_000L,
          timeSavedSkippingMs = 60_000L,
        ),
      )
    val episodesWithProgress =
      listOf(
        EpisodeEntity(
          id = "ep-1",
          podcastFeedUrl = "https://example.com/a.xml",
          title = "Episode 1",
          description = "",
          audioUrl = "https://example.com/ep1.mp3",
          artworkUrl = "",
          publishedAt = 1000L,
          durationSeconds = 3600L,
          playbackPositionMs = 900_000L,
          isPlayed = false,
        )
      )

    val json =
      PodFlowBackupCodec.encode(
        globalSettings = global,
        archivedStats = archived,
        podcasts = podcasts,
        episodesWithProgress = episodesWithProgress,
        queueEpisodeIds = listOf("ep-1"),
        nowMillis = 9999L,
      )

    val decoded = PodFlowBackupCodec.decode(json).getOrThrow()
    val restoredGlobal = PodFlowBackupCodec.toGlobalSettings(decoded.globalSettings)
    val restoredArchived = PodFlowBackupCodec.toArchivedStats(decoded.archivedStats)
    val restoredPodcastA = PodFlowBackupCodec.toPodcastEntity(decoded.podcasts[0], 5000L)
    val restoredPodcastB = PodFlowBackupCodec.toPodcastEntity(decoded.podcasts[1], 5000L)

    assertEquals(global, restoredGlobal)
    assertEquals(archived, restoredArchived)
    assertEquals(2, decoded.podcasts.size)
    assertTrue(restoredPodcastA.useCustomSettings)
    assertEquals(60, restoredPodcastA.minDownloadDurationMinutes)
    assertEquals(OfflineRetentionMode.BY_DAYS_OLD, restoredPodcastA.retentionMode)
    assertEquals(14, restoredPodcastA.retentionMaxDays)
    assertEquals(3_600_000L, restoredPodcastA.listeningTimeMs)
    assertEquals(180_000L, restoredPodcastA.timeSavedSkippingMs)
    assertFalse(restoredPodcastB.useCustomSettings)
    assertEquals(listOf("ep-1"), decoded.queueEpisodeIds)
    assertEquals(900_000L, decoded.episodeProgress.first().playbackPositionMs)
  }

  @Test
  fun listeningStatsAggregator_sumsActiveAndArchivedAndComputesSpeedSavings() {
    val pods =
      listOf(
        PodcastEntity(
          feedUrl = "a",
          title = "A",
          author = "",
          description = "",
          artworkUrl = "",
          subscribedAt = 0L,
          lastRefreshedAt = 0L,
          listeningTimeMs = 1_000_000L,
          timeSavedSkippingMs = 60_000L,
          timeSavedSpeedMs = 30_000L,
        ),
        PodcastEntity(
          feedUrl = "b",
          title = "B",
          author = "",
          description = "",
          artworkUrl = "",
          subscribedAt = 0L,
          lastRefreshedAt = 0L,
          listeningTimeMs = 3_000_000L,
          timeSavedSkippingMs = 120_000L,
          timeSavedSpeedMs = 0L,
        ),
      )

    val stats =
      ListeningStatsAggregator.aggregate(
        podcasts = pods,
        completedEpisodesCount = 12,
        archived = ArchivedStats(500_000L, 20_000L, 10_000L),
      )

    assertEquals(4_500_000L, stats.totalListeningTimeMs)
    assertEquals(200_000L, stats.totalTimeSavedSkippingMs)
    assertEquals(40_000L, stats.totalTimeSavedSpeedMs)
    assertEquals(12, stats.completedEpisodesCount)
    assertEquals("B", stats.perPodcast.first().title)

    assertEquals(5_000L, ListeningStatsAggregator.computeSpeedSavedMs(10_000L, 1.5f))
    assertEquals(0L, ListeningStatsAggregator.computeSpeedSavedMs(10_000L, 1.0f))
    assertEquals(0L, ListeningStatsAggregator.computeSpeedSavedMs(10_000L, 0.75f))
  }
}
