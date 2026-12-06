package com.podflow.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.podflow.app.data.PodcastRepository
import com.podflow.app.data.local.PodFlowDatabase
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
  val downloadManager = EpisodeDownloadManager(application, podcastDao)
  val repository =
    PodcastRepository(
      dao = podcastDao,
      searchService = searchService,
      rssFeedParser = rssFeedParser,
      downloadManager = downloadManager,
    )
  val playbackController = PlaybackController(application, podcastDao)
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
