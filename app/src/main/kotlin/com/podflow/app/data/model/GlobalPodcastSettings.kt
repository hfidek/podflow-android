package com.podflow.app.data.model

import android.content.Context
import com.podflow.app.data.local.PodcastEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GlobalPodcastSettings(
  val downloadFilterEnabled: Boolean = false,
  val minDownloadDurationMinutes: Int = 30,
  val autoDownloadEnabled: Boolean = false,
  val retentionMode: OfflineRetentionMode = OfflineRetentionMode.UNLIMITED,
  val retentionMaxCount: Int = 5,
  val retentionMaxDays: Int = 30,
  val appLanguage: AppLanguage = AppLanguage.SYSTEM,
)

data class EffectivePodcastSettings(
  val downloadFilterEnabled: Boolean,
  val minDownloadDurationMinutes: Int,
  val autoDownloadEnabled: Boolean,
  val retentionMode: OfflineRetentionMode,
  val retentionMaxCount: Int,
  val retentionMaxDays: Int,
  val isCustomOverride: Boolean,
)

object PodcastSettingsResolver {
  fun resolve(
    podcast: PodcastEntity,
    global: GlobalPodcastSettings,
  ): EffectivePodcastSettings =
    if (podcast.useCustomSettings) {
      EffectivePodcastSettings(
        downloadFilterEnabled = podcast.downloadFilterEnabled,
        minDownloadDurationMinutes = podcast.minDownloadDurationMinutes,
        autoDownloadEnabled = podcast.autoDownloadEnabled,
        retentionMode = podcast.retentionMode,
        retentionMaxCount = podcast.retentionMaxCount,
        retentionMaxDays = podcast.retentionMaxDays,
        isCustomOverride = true,
      )
    } else {
      EffectivePodcastSettings(
        downloadFilterEnabled = global.downloadFilterEnabled,
        minDownloadDurationMinutes = global.minDownloadDurationMinutes,
        autoDownloadEnabled = global.autoDownloadEnabled,
        retentionMode = global.retentionMode,
        retentionMaxCount = global.retentionMaxCount,
        retentionMaxDays = global.retentionMaxDays,
        isCustomOverride = false,
      )
    }
}

class GlobalSettingsStore(context: Context) {
  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _settings = MutableStateFlow(readFromPrefs())
  val settings: StateFlow<GlobalPodcastSettings> = _settings.asStateFlow()

  fun current(): GlobalPodcastSettings = _settings.value

  fun update(newSettings: GlobalPodcastSettings) {
    val sanitized =
      newSettings.copy(
        minDownloadDurationMinutes = newSettings.minDownloadDurationMinutes.coerceIn(0, 600),
        retentionMaxCount = newSettings.retentionMaxCount.coerceIn(1, 200),
        retentionMaxDays = newSettings.retentionMaxDays.coerceIn(1, 365),
      )
    prefs
      .edit()
      .putBoolean(KEY_FILTER_ENABLED, sanitized.downloadFilterEnabled)
      .putInt(KEY_MIN_DURATION, sanitized.minDownloadDurationMinutes)
      .putBoolean(KEY_AUTO_DOWNLOAD, sanitized.autoDownloadEnabled)
      .putString(KEY_RETENTION_MODE, sanitized.retentionMode.name)
      .putInt(KEY_RETENTION_MAX_COUNT, sanitized.retentionMaxCount)
      .putInt(KEY_RETENTION_MAX_DAYS, sanitized.retentionMaxDays)
      .putString(KEY_APP_LANGUAGE, sanitized.appLanguage.name)
      .apply()
    _settings.value = sanitized
  }

  fun updateLanguage(language: AppLanguage) {
    update(_settings.value.copy(appLanguage = language))
  }

  private fun readFromPrefs(): GlobalPodcastSettings {
    val modeName = prefs.getString(KEY_RETENTION_MODE, OfflineRetentionMode.UNLIMITED.name).orEmpty()
    val mode =
      runCatching { OfflineRetentionMode.valueOf(modeName) }
        .getOrDefault(OfflineRetentionMode.UNLIMITED)
    val language = AppLanguage.fromStored(prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.name))
    return GlobalPodcastSettings(
      downloadFilterEnabled = prefs.getBoolean(KEY_FILTER_ENABLED, false),
      minDownloadDurationMinutes = prefs.getInt(KEY_MIN_DURATION, 30),
      autoDownloadEnabled = prefs.getBoolean(KEY_AUTO_DOWNLOAD, false),
      retentionMode = mode,
      retentionMaxCount = prefs.getInt(KEY_RETENTION_MAX_COUNT, 5),
      retentionMaxDays = prefs.getInt(KEY_RETENTION_MAX_DAYS, 30),
      appLanguage = language,
    )
  }

  companion object {
    private const val PREFS_NAME = "podflow_global_settings"
    private const val KEY_FILTER_ENABLED = "filter_enabled"
    private const val KEY_MIN_DURATION = "min_duration_minutes"
    private const val KEY_AUTO_DOWNLOAD = "auto_download"
    private const val KEY_RETENTION_MODE = "retention_mode"
    private const val KEY_RETENTION_MAX_COUNT = "retention_max_count"
    private const val KEY_RETENTION_MAX_DAYS = "retention_max_days"
    private const val KEY_APP_LANGUAGE = "app_language"

    fun readAppLanguage(context: Context): AppLanguage {
      val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      return AppLanguage.fromStored(prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.name))
    }
  }
}
