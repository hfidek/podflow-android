package com.podflow.app.data.backup

import android.content.Context
import android.net.Uri
import com.podflow.app.R
import com.podflow.app.data.model.AppLanguageManager
import com.podflow.app.data.model.StatsAndBackupPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Debounced background writer that automatically syncs PodFlow's JSON backup
 * to the user's linked Google Drive / cloud storage document URI whenever
 * subscriptions, settings, queue, or playback progress/stats change.
 */
class CloudAutoBackupManager(
  private val context: Context,
  private val prefs: StatsAndBackupPrefs,
  private val exportJsonProvider: suspend () -> String,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val writeMutex = Mutex()
  private var pendingJob: Job? = null

  @Synchronized
  fun scheduleSync(debounceMs: Long = DEFAULT_DEBOUNCE_MS) {
    if (!prefs.isAutoBackupEnabled()) return
    val uriString = prefs.currentLinkedBackupUri()?.takeIf { it.isNotBlank() } ?: return

    pendingJob?.cancel()
    pendingJob =
      scope.launch {
        delay(debounceMs)
        syncNowInternal(uriString)
      }
  }

  private suspend fun syncNowInternal(uriString: String) {
    if (!prefs.isAutoBackupEnabled()) return
    writeMutex.withLock {
      runCatching {
        val json = exportJsonProvider()
        val uri = Uri.parse(uriString)
        val stream =
          context.contentResolver.openOutputStream(uri, "wt")
            ?: context.contentResolver.openOutputStream(uri)
            ?: error("Could not open linked backup file")
        stream.use { out ->
          out.write(json.toByteArray(Charsets.UTF_8))
          out.flush()
        }
        prefs.setLinkedBackup(uriString, System.currentTimeMillis())
      }.onFailure {
        val localized = AppLanguageManager.createLocalizedContext(context)
        prefs.setLastBackupError(localized.getString(R.string.backup_auto_sync_error))
      }
    }
  }

  companion object {
    const val DEFAULT_DEBOUNCE_MS = 2_500L
    const val PLAYBACK_DEBOUNCE_MS = 8_000L
  }
}
