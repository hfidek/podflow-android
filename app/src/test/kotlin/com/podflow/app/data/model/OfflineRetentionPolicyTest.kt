package com.podflow.app.data.model

import com.podflow.app.data.local.EpisodeEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineRetentionPolicyTest {

  private val dayMs = 86_400_000L
  private val now = 1_800_000_000_000L

  private fun episode(
    id: String,
    daysAgo: Long,
    status: DownloadStatus = DownloadStatus.DOWNLOADED,
  ): EpisodeEntity =
    EpisodeEntity(
      id = id,
      podcastFeedUrl = "https://example.com/feed.xml",
      title = "Episode $id",
      description = "",
      audioUrl = "https://example.com/$id.mp3",
      artworkUrl = "",
      publishedAt = now - daysAgo * dayMs,
      durationSeconds = 3600L,
      downloadStatus = status,
      localFilePath = "/tmp/$id.audio",
    )

  @Test
  fun unlimitedMode_prunesNothing() {
    val episodes = listOf(episode("1", 1), episode("2", 10), episode("3", 90))
    val pruned =
      OfflineRetentionPolicy.episodesToPrune(
        episodes = episodes,
        mode = OfflineRetentionMode.UNLIMITED,
        maxCount = 1,
        maxDays = 1,
        nowMillis = now,
      )
    assertTrue(pruned.isEmpty())
  }

  @Test
  fun byQuantity_keepsNewestEpisodesAndProtectsActiveEpisode() {
    val episodes =
      listOf(
        episode("old", daysAgo = 20),
        episode("newest", daysAgo = 1),
        episode("mid", daysAgo = 5),
        episode("oldest", daysAgo = 40),
        episode("not_downloaded", daysAgo = 2, status = DownloadStatus.NOT_DOWNLOADED),
      )

    val pruned =
      OfflineRetentionPolicy.episodesToPrune(
        episodes = episodes,
        mode = OfflineRetentionMode.BY_QUANTITY,
        maxCount = 2,
        maxDays = 30,
        nowMillis = now,
      )
    assertEquals(listOf("old", "oldest"), pruned.map { it.id })

    val prunedProtected =
      OfflineRetentionPolicy.episodesToPrune(
        episodes = episodes,
        mode = OfflineRetentionMode.BY_QUANTITY,
        maxCount = 2,
        maxDays = 30,
        nowMillis = now,
        protectedEpisodeId = "oldest",
      )
    assertEquals(listOf("old"), prunedProtected.map { it.id })
  }

  @Test
  fun byDaysOld_prunesOnlyEpisodesOlderThanThreshold() {
    val episodes =
      listOf(
        episode("fresh", daysAgo = 2),
        episode("edge", daysAgo = 14),
        episode("stale", daysAgo = 15),
        episode("ancient", daysAgo = 60),
      )

    val pruned =
      OfflineRetentionPolicy.episodesToPrune(
        episodes = episodes,
        mode = OfflineRetentionMode.BY_DAYS_OLD,
        maxCount = 10,
        maxDays = 14,
        nowMillis = now,
      )
    assertEquals(listOf("stale", "ancient"), pruned.map { it.id })
  }

  @Test
  fun isWithinRetentionAge_checksDaysOldModeOnly() {
    assertTrue(
      OfflineRetentionPolicy.isWithinRetentionAge(
        episodePublishedAt = now - 5 * dayMs,
        mode = OfflineRetentionMode.BY_DAYS_OLD,
        maxDays = 7,
        nowMillis = now,
      )
    )
    assertFalse(
      OfflineRetentionPolicy.isWithinRetentionAge(
        episodePublishedAt = now - 10 * dayMs,
        mode = OfflineRetentionMode.BY_DAYS_OLD,
        maxDays = 7,
        nowMillis = now,
      )
    )
    assertTrue(
      OfflineRetentionPolicy.isWithinRetentionAge(
        episodePublishedAt = now - 100 * dayMs,
        mode = OfflineRetentionMode.BY_QUANTITY,
        maxDays = 7,
        nowMillis = now,
      )
    )
  }
}
