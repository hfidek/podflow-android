package com.podflow.app.data.model

import com.podflow.app.data.local.EpisodeEntity

/**
 * Determines which downloaded episodes should be pruned from device storage
 * based on a podcast's per-podcast offline retention setting (keep by quantity
 * or keep by maximum age in days).
 */
object OfflineRetentionPolicy {
  private const val MILLIS_PER_DAY = 86_400_000L

  fun episodesToPrune(
    episodes: List<EpisodeEntity>,
    mode: OfflineRetentionMode,
    maxCount: Int,
    maxDays: Int,
    nowMillis: Long = System.currentTimeMillis(),
    protectedEpisodeId: String? = null,
  ): List<EpisodeEntity> {
    val downloaded =
      episodes
        .filter { it.downloadStatus == DownloadStatus.DOWNLOADED }
        .sortedByDescending { it.publishedAt }

    if (downloaded.isEmpty()) return emptyList()

    val candidates =
      when (mode) {
        OfflineRetentionMode.UNLIMITED -> emptyList()
        OfflineRetentionMode.BY_QUANTITY -> {
          val keep = maxCount.coerceAtLeast(1)
          if (downloaded.size <= keep) emptyList() else downloaded.drop(keep)
        }
        OfflineRetentionMode.BY_DAYS_OLD -> {
          val days = maxDays.coerceAtLeast(1)
          val cutoffMillis = nowMillis - (days.toLong() * MILLIS_PER_DAY)
          downloaded.filter { it.publishedAt > 0L && it.publishedAt < cutoffMillis }
        }
      }

    return if (protectedEpisodeId != null) {
      candidates.filterNot { it.id == protectedEpisodeId }
    } else {
      candidates
    }
  }

  fun isWithinRetentionAge(
    episodePublishedAt: Long,
    mode: OfflineRetentionMode,
    maxDays: Int,
    nowMillis: Long = System.currentTimeMillis(),
  ): Boolean {
    if (mode != OfflineRetentionMode.BY_DAYS_OLD) return true
    if (episodePublishedAt <= 0L) return true
    val cutoffMillis = nowMillis - (maxDays.coerceAtLeast(1).toLong() * MILLIS_PER_DAY)
    return episodePublishedAt >= cutoffMillis
  }

  fun maxBatchDownloadCount(
    mode: OfflineRetentionMode,
    maxCount: Int,
    defaultLimit: Int = 5,
  ): Int =
    when (mode) {
      OfflineRetentionMode.BY_QUANTITY -> maxCount.coerceAtLeast(1)
      OfflineRetentionMode.UNLIMITED,
      OfflineRetentionMode.BY_DAYS_OLD -> defaultLimit
    }
}
