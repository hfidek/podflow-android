package com.podflow.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.podflow.app.data.PodcastRepository
import com.podflow.app.data.backup.CloudAutoBackupManager
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.model.GlobalSettingsStore
import com.podflow.app.data.model.StatsAndBackupPrefs
import com.podflow.app.data.remote.ItunesSearchService
import com.podflow.app.data.remote.NetworkClient
import com.podflow.app.data.remote.RssFeedParser
import com.podflow.app.download.EpisodeDownloadManager
import com.podflow.app.player.PlaybackController

class AppContainer(application: Application) {
  val database: PodFlowDatabase = PodFlowDatabase.getInstance(application)
  private val podcastDao = database.podcastDao()
  private val searchService = ItunesSearchService()
  private val rssFeedParser = RssFeedParser()
  val globalSettingsStore = GlobalSettingsStore(application)
  val statsAndBackupPrefs = StatsAndBackupPrefs(application)
  val downloadManager = EpisodeDownloadManager(application, podcastDao, globalSettingsStore)
  val repository =
    PodcastRepository(
      dao = podcastDao,
      searchService = searchService,
      rssFeedParser = rssFeedParser,
      downloadManager = downloadManager,
      globalSettingsStore = globalSettingsStore,
      statsAndBackupPrefs = statsAndBackupPrefs,
    )
  val cloudAutoBackupManager =
    CloudAutoBackupManager(
      context = application,
      prefs = statsAndBackupPrefs,
      exportJsonProvider = { repository.exportBackupJson() },
    )
  val playbackController = PlaybackController(application, podcastDao)

  init {
    repository.onBackupDataChanged = { cloudAutoBackupManager.scheduleSync() }
  }
}

class PodFlowApplication : Application(), ImageLoaderFactory {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }

  override fun newImageLoader(): ImageLoader =
    ImageLoader.Builder(this)
      .okHttpClient { NetworkClient.okHttpClient }
      .crossfade(true)
      .build()
}
