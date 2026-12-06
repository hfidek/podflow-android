package com.podflow.app.data.model

import com.podflow.app.data.local.PodcastEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastSettingsResolverTest {

  private fun basePodcast(useCustom: Boolean) =
    PodcastEntity(
      feedUrl = "https://example.com/feed.xml",
      title = "Sample Show",
      author = "Host",
      description = "",
      artworkUrl = "",
      subscribedAt = 1L,
      lastRefreshedAt = 1L,
      downloadFilterEnabled = true,
      minDownloadDurationMinutes = 60,
      autoDownloadEnabled = false,
      retentionMode = OfflineRetentionMode.BY_DAYS_OLD,
      retentionMaxCount = 10,
      retentionMaxDays = 14,
      useCustomSettings = useCustom,
    )

  private val global =
    GlobalPodcastSettings(
      downloadFilterEnabled = true,
      minDownloadDurationMinutes = 30,
      autoDownloadEnabled = true,
      retentionMode = OfflineRetentionMode.BY_QUANTITY,
      retentionMaxCount = 5,
      retentionMaxDays = 30,
    )

  @Test
  fun podcastWithoutCustomOverride_inheritsGlobalSettings() {
    val resolved = PodcastSettingsResolver.resolve(basePodcast(useCustom = false), global)

    assertFalse(resolved.isCustomOverride)
    assertTrue(resolved.downloadFilterEnabled)
    assertEquals(30, resolved.minDownloadDurationMinutes)
    assertTrue(resolved.autoDownloadEnabled)
    assertEquals(OfflineRetentionMode.BY_QUANTITY, resolved.retentionMode)
    assertEquals(5, resolved.retentionMaxCount)
    assertEquals(30, resolved.retentionMaxDays)
  }

  @Test
  fun podcastWithCustomOverride_usesPerPodcastSettings() {
    val resolved = PodcastSettingsResolver.resolve(basePodcast(useCustom = true), global)

    assertTrue(resolved.isCustomOverride)
    assertTrue(resolved.downloadFilterEnabled)
    assertEquals(60, resolved.minDownloadDurationMinutes)
    assertFalse(resolved.autoDownloadEnabled)
    assertEquals(OfflineRetentionMode.BY_DAYS_OLD, resolved.retentionMode)
    assertEquals(10, resolved.retentionMaxCount)
    assertEquals(14, resolved.retentionMaxDays)
  }
}
