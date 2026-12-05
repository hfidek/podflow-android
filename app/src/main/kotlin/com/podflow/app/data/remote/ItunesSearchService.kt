package com.podflow.app.data.remote

import com.podflow.app.data.model.PodcastSearchResult
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class ItunesSearchResponse(
  val resultCount: Int = 0,
  val results: List<ItunesPodcastDto> = emptyList(),
)

@Serializable
private data class ItunesPodcastDto(
  val collectionName: String? = null,
  val trackName: String? = null,
  val artistName: String? = null,
  val feedUrl: String? = null,
  val artworkUrl600: String? = null,
  val artworkUrl100: String? = null,
  val primaryGenreName: String? = null,
  val trackCount: Int = 0,
)

class ItunesSearchService(
  private val client: OkHttpClient = NetworkClient.okHttpClient,
) {
  private val json = Json { ignoreUnknownKeys = true }

  suspend fun searchPodcasts(query: String): Result<List<PodcastSearchResult>> =
    withContext(Dispatchers.IO) {
      val trimmed = query.trim()
      if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

      runCatching {
        val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
        val url = "https://itunes.apple.com/search?media=podcast&limit=25&term=$encoded"
        val request = Request.Builder().url(url).get().build()

        client.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            throw IOException("iTunes Search failed with HTTP ${response.code}")
          }
          val body = response.body?.string().orEmpty()
          val parsed = json.decodeFromString<ItunesSearchResponse>(body)
          parsed.results.mapNotNull { dto ->
            val feedUrl = dto.feedUrl?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            PodcastSearchResult(
              feedUrl = feedUrl,
              title = dto.collectionName ?: dto.trackName ?: "Untitled Podcast",
              author = dto.artistName ?: "Unknown Author",
              artworkUrl = dto.artworkUrl600 ?: dto.artworkUrl100 ?: "",
              genre = dto.primaryGenreName ?: "",
              episodeCount = dto.trackCount,
            )
          }
        }
      }
    }

  companion object {
    val featuredPodcasts: List<PodcastSearchResult> =
      listOf(
        PodcastSearchResult(
          feedUrl = "https://feeds.feedburner.com/blogspot/AndroidDevelopersBackstage",
          title = "Android Developers Backstage",
          author = "Android Developers",
          artworkUrl = "https://storage.googleapis.com/androiddevelopers/android_developers_backstage/adb.png",
          genre = "Technology",
        ),
        PodcastSearchResult(
          feedUrl = "https://feeds.simplecast.com/54nAGcIl",
          title = "The Daily",
          author = "The New York Times",
          artworkUrl = "",
          genre = "News",
        ),
        PodcastSearchResult(
          feedUrl = "https://feeds.megaphone.fm/VMP5705694065",
          title = "Waveform: The MKBHD Podcast",
          author = "Vox Media Podcast Network",
          artworkUrl = "",
          genre = "Technology",
        ),
        PodcastSearchResult(
          feedUrl = "https://feeds.npr.org/510289/podcast.xml",
          title = "Planet Money",
          author = "NPR",
          artworkUrl = "",
          genre = "Business",
        ),
        PodcastSearchResult(
          feedUrl = "https://feeds.simplecast.com/BqbsxVfO",
          title = "99% Invisible",
          author = "Roman Mars",
          artworkUrl = "",
          genre = "Design",
        ),
        PodcastSearchResult(
          feedUrl = "https://feeds.megaphone.fm/darknetdiaries",
          title = "Darknet Diaries",
          author = "Jack Rhysider",
          artworkUrl = "",
          genre = "True Crime / Tech",
        ),
      )
  }
}
