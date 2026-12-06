package com.podflow.app.data.model

import android.content.Context
import com.podflow.app.data.local.PodcastEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stores archived lifetime listening totals (from podcasts the user later unsubscribed from)
 * and the persisted Google Drive / cloud backup document URI for one-tap backups.
 */
data class ArchivedStats(
  val listeningTimeMs: Long = 0L,
  val timeSavedSkippingMs: Long = 0L,
  val timeSavedSpeedMs: Long = 0L,
)

data class GlobalListeningStats(
  val totalListeningTimeMs: Long,
  val totalTimeSavedSkippingMs: Long,
  val totalTimeSavedSpeedMs: Long,
  val completedEpisodesCount: Int,
  val perPodcast: List<PodcastListeningStat>,
)

data class PodcastListeningStat(
  val feedUrl: String,
  val title: String,
  val author: String,
  val artworkUrl: String,
  val listeningTimeMs: Long,
  val timeSavedSkippingMs: Long,
  val timeSavedSpeedMs: Long,
)

object ListeningStatsAggregator {
  fun aggregate(
    podcasts: List<PodcastEntity>,
    completedEpisodesCount: Int,
    archived: ArchivedStats = ArchivedStats(),
  ): GlobalListeningStats {
    val activeListening = podcasts.sumOf { it.listeningTimeMs.coerceAtLeast(0L) }
    val activeSkipSaved = podcasts.sumOf { it.timeSavedSkippingMs.coerceAtLeast(0L) }
    val activeSpeedSaved = podcasts.sumOf { it.timeSavedSpeedMs.coerceAtLeast(0L) }

    val perPodcast =
      podcasts
        .map { pod ->
          PodcastListeningStat(
            feedUrl = pod.feedUrl,
            title = pod.title,
            author = pod.author,
            artworkUrl = pod.artworkUrl,
            listeningTimeMs = pod.listeningTimeMs.coerceAtLeast(0L),
            timeSavedSkippingMs = pod.timeSavedSkippingMs.coerceAtLeast(0L),
            timeSavedSpeedMs = pod.timeSavedSpeedMs.coerceAtLeast(0L),
          )
        }
        .sortedByDescending { it.listeningTimeMs + it.timeSavedSkippingMs }

    return GlobalListeningStats(
      totalListeningTimeMs = activeListening + archived.listeningTimeMs.coerceAtLeast(0L),
      totalTimeSavedSkippingMs = activeSkipSaved + archived.timeSavedSkippingMs.coerceAtLeast(0L),
      totalTimeSavedSpeedMs = activeSpeedSaved + archived.timeSavedSpeedMs.coerceAtLeast(0L),
      completedEpisodesCount = completedEpisodesCount.coerceAtLeast(0),
      perPodcast = perPodcast,
    )
  }

  /**
   * Computes time saved by playback speed (> 1.0x) over a real elapsed interval.
   * Example: 10 seconds of wall-clock playback at 1.5x covers 15s of audio -> 5s saved.
   */
  fun computeSpeedSavedMs(wallElapsedMs: Long, playbackSpeed: Float): Long {
    if (wallElapsedMs <= 0L || playbackSpeed <= 1.01f) return 0L
    return (wallElapsedMs * (playbackSpeed - 1.0f)).toLong().coerceAtLeast(0L)
  }
}

class StatsAndBackupPrefs(context: Context) {
  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _archivedStats = MutableStateFlow(readArchived())
  val archivedStats: StateFlow<ArchivedStats> = _archivedStats.asStateFlow()

  private val _linkedBackupUri = MutableStateFlow(prefs.getString(KEY_BACKUP_URI, null))
  val linkedBackupUri: StateFlow<String?> = _linkedBackupUri.asStateFlow()

  private val _lastBackupTimeMs = MutableStateFlow(prefs.getLong(KEY_LAST_BACKUP_MS, 0L))
  val lastBackupTimeMs: StateFlow<Long> = _lastBackupTimeMs.asStateFlow()

  private val _autoBackupEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, true))
  val autoBackupEnabled: StateFlow<Boolean> = _autoBackupEnabled.asStateFlow()

  private val _lastBackupError = MutableStateFlow<String?>(null)
  val lastBackupError: StateFlow<String?> = _lastBackupError.asStateFlow()

  fun currentArchived(): ArchivedStats = _archivedStats.value

  fun currentLinkedBackupUri(): String? = _linkedBackupUri.value

  fun isAutoBackupEnabled(): Boolean = _autoBackupEnabled.value

  fun setAutoBackupEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled).apply()
    _autoBackupEnabled.value = enabled
  }

  fun setLastBackupError(error: String?) {
    _lastBackupError.value = error
  }

  fun addToArchived(listeningMs: Long, skipSavedMs: Long, speedSavedMs: Long) {
    val cur = _archivedStats.value
    setArchived(
      ArchivedStats(
        listeningTimeMs = cur.listeningTimeMs + listeningMs.coerceAtLeast(0L),
        timeSavedSkippingMs = cur.timeSavedSkippingMs + skipSavedMs.coerceAtLeast(0L),
        timeSavedSpeedMs = cur.timeSavedSpeedMs + speedSavedMs.coerceAtLeast(0L),
      )
    )
  }

  fun setArchived(stats: ArchivedStats) {
    prefs
      .edit()
      .putLong(KEY_ARCHIVED_LISTENING, stats.listeningTimeMs.coerceAtLeast(0L))
      .putLong(KEY_ARCHIVED_SKIP, stats.timeSavedSkippingMs.coerceAtLeast(0L))
      .putLong(KEY_ARCHIVED_SPEED, stats.timeSavedSpeedMs.coerceAtLeast(0L))
      .apply()
    _archivedStats.value = stats
  }

  fun setLinkedBackup(uriString: String?, timestampMs: Long = System.currentTimeMillis()) {
    prefs
      .edit()
      .putString(KEY_BACKUP_URI, uriString)
      .putLong(KEY_LAST_BACKUP_MS, timestampMs)
      .apply()
    _linkedBackupUri.value = uriString
    _lastBackupTimeMs.value = timestampMs
    _lastBackupError.value = null
  }

  private fun readArchived(): ArchivedStats =
    ArchivedStats(
      listeningTimeMs = prefs.getLong(KEY_ARCHIVED_LISTENING, 0L),
      timeSavedSkippingMs = prefs.getLong(KEY_ARCHIVED_SKIP, 0L),
      timeSavedSpeedMs = prefs.getLong(KEY_ARCHIVED_SPEED, 0L),
    )

  companion object {
    private const val PREFS_NAME = "podflow_stats_backup_prefs"
    private const val KEY_ARCHIVED_LISTENING = "archived_listening_ms"
    private const val KEY_ARCHIVED_SKIP = "archived_skip_ms"
    private const val KEY_ARCHIVED_SPEED = "archived_speed_ms"
    private const val KEY_BACKUP_URI = "linked_backup_uri"
    private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
    private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
  }
}
