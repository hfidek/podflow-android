package com.podflow.app.data.remote

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.Cache
import okhttp3.OkHttpClient

object NetworkClient {
  private const val HTTP_CACHE_DIR = "http_cache"
  private const val HTTP_CACHE_SIZE_BYTES = 15L * 1024L * 1024L

  @Volatile private var cacheDir: File? = null

  fun initialize(context: Context) {
    cacheDir = File(context.applicationContext.cacheDir, HTTP_CACHE_DIR)
  }

  val okHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .retryOnConnectionFailure(true)
      .followRedirects(true)
      .followSslRedirects(true)
      .apply {
        cacheDir?.let { dir ->
          cache(Cache(dir, HTTP_CACHE_SIZE_BYTES))
        }
      }
      .addInterceptor { chain ->
        val request =
          chain
            .request()
            .newBuilder()
            .header("User-Agent", "PodFlow/1.0 (Android Podcast Client)")
            .build()
        chain.proceed(request)
      }
      .build()
  }
}
