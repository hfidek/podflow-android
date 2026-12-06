package com.podflow.app.data.model

/**
 * Pure queue ordering rules for PodFlow's Up Next queue:
 * - Switching from an unfinished episode to a new episode saves the previous episode
 *   at the front of the queue so playback automatically returns to it when the new episode finishes.
 * - "Play Next" (swipe right on an episode) inserts that episode at the front of the queue.
 * - Never keeps duplicates or the currently playing episode inside the queue.
 */
object QueueOrderer {

  private const val COMPLETED_MARGIN_MS = 15_000L

  fun shouldReturnToPreviousEpisode(
    previousEpisodeId: String?,
    newEpisodeId: String,
    previousPositionMs: Long,
    previousDurationMs: Long,
    previousIsPlayed: Boolean,
  ): Boolean {
    if (previousEpisodeId.isNullOrBlank()) return false
    if (previousEpisodeId == newEpisodeId) return false
    if (previousIsPlayed) return false
    if (previousDurationMs > 0L && previousPositionMs >= previousDurationMs - COMPLETED_MARGIN_MS) {
      return false
    }
    return true
  }

  fun onSwitchEpisode(
    currentQueueIds: List<String>,
    previousEpisodeId: String?,
    newEpisodeId: String,
    previousPositionMs: Long,
    previousDurationMs: Long,
    previousIsPlayed: Boolean,
  ): List<String> {
    val cleaned = currentQueueIds.filterNot { it == newEpisodeId || it == previousEpisodeId }
    return if (
      shouldReturnToPreviousEpisode(
        previousEpisodeId = previousEpisodeId,
        newEpisodeId = newEpisodeId,
        previousPositionMs = previousPositionMs,
        previousDurationMs = previousDurationMs,
        previousIsPlayed = previousIsPlayed,
      )
    ) {
      listOf(previousEpisodeId!!) + cleaned
    } else {
      cleaned
    }
  }

  fun playNext(
    currentQueueIds: List<String>,
    episodeId: String,
    currentlyPlayingEpisodeId: String?,
  ): List<String> {
    if (episodeId == currentlyPlayingEpisodeId) return currentQueueIds
    val withoutDuplicate = currentQueueIds.filterNot { it == episodeId }
    return listOf(episodeId) + withoutDuplicate
  }

  fun addToEnd(
    currentQueueIds: List<String>,
    episodeId: String,
    currentlyPlayingEpisodeId: String?,
  ): List<String> {
    if (episodeId == currentlyPlayingEpisodeId) return currentQueueIds
    if (episodeId in currentQueueIds) return currentQueueIds
    return currentQueueIds + episodeId
  }

  fun remove(currentQueueIds: List<String>, episodeId: String): List<String> =
    currentQueueIds.filterNot { it == episodeId }

  fun move(currentQueueIds: List<String>, fromIndex: Int, toIndex: Int): List<String> {
    if (fromIndex !in currentQueueIds.indices || toIndex !in currentQueueIds.indices || fromIndex == toIndex) {
      return currentQueueIds
    }
    val mutable = currentQueueIds.toMutableList()
    val item = mutable.removeAt(fromIndex)
    mutable.add(toIndex, item)
    return mutable
  }

  fun popNext(currentQueueIds: List<String>): Pair<String?, List<String>> =
    if (currentQueueIds.isEmpty()) {
      null to emptyList()
    } else {
      currentQueueIds.first() to currentQueueIds.drop(1)
    }
}
