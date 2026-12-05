package com.podflow.app.data.remote

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

object NetworkClient {
  val okHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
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
