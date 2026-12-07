package com.podflow.app.data.remote

import com.podflow.app.data.model.PodcastSearchResult
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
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

      val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
      fetchPodcastList("https://itunes.apple.com/search?media=podcast&limit=25&term=$encoded")
    }

  suspend fun fetchFeaturedPodcasts(): Result<List<PodcastSearchResult>> =
    withContext(Dispatchers.IO) {
      val ids = FEATURED_ITUNES_IDS.joinToString(",")
      fetchPodcastList("https://itunes.apple.com/lookup?id=$ids").map { live ->
        if (live.isEmpty()) {
          featuredPodcasts
        } else {
          // Keep Android Developers Backstage first alongside the live iTunes Lookup feeds
          (listOf(featuredPodcasts.first()) + live)
            .distinctBy { it.feedUrl.trim().lowercase(Locale.US) }
        }
      }
    }

  private fun fetchPodcastList(url: String): Result<List<PodcastSearchResult>> =
    runCatching {
      val request = Request.Builder().url(url).get().build()

      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          throw IOException("iTunes API failed with HTTP ${response.code}")
        }
        val body = response.body?.string().orEmpty()
        parseSearchResults(body)
      }
    }

  internal fun parseSearchResults(rawJson: String): List<PodcastSearchResult> {
    val parsed = json.decodeFromString<ItunesSearchResponse>(rawJson)
    return parsed.results
      .mapNotNull { dto ->
        val feedUrl = dto.feedUrl?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        PodcastSearchResult(
          feedUrl = feedUrl,
          title = dto.collectionName ?: dto.trackName ?: "Untitled Podcast",
          author = dto.artistName ?: "Unknown Author",
          artworkUrl = dto.artworkUrl600 ?: dto.artworkUrl100 ?: "",
          genre = dto.primaryGenreName ?: "",
          episodeCount = dto.trackCount,
        )
      }
      .distinctBy { it.feedUrl.lowercase(Locale.US) }
  }

  companion object {
    private val FEATURED_ITUNES_IDS =
      listOf(
        "1200361736", // The Daily
        "1474429475", // Waveform: The MKBHD Podcast
        "290783428", // Planet Money
        "394775318", // 99% Invisible
        "1296350485", // Darknet Diaries
        "1545953110", // Huberman Lab
      )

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
          feedUrl = "https://feeds.simplecast.com/Sl5CSM3S",
          title = "The Daily",
          author = "The New York Times",
          artworkUrl =
            "https://is1-ssl.mzstatic.com/image/thumb/Podcasts221/v4/ab/64/66/ab6466a9-9a7d-e20e-7a3d-bc5be37d29ce/mza_15084852813176276273.jpg/600x600bb.jpg",
          genre = "Daily News",
        ),
        PodcastSearchResult(
          feedUrl = "https://feeds.megaphone.fm/STU4418364045",
          title = "Waveform: The MKBHD Podcast",
          author = "MKBHD",
          artworkUrl =
            "https://is1-ssl.mzstatic.com/image/thumb/Podcasts221/v4/92/dd/8e/92dd8eed-43ec-dc47-50ae-c1ec7c0a3353/mza_3861776104886813687.jpg/600x600bb.jpg",
          genre = "Technology",
        ),
        PodcastSearchResult(
          feedUrl = "https://feeds.npr.org/510289/podcast.xml",
          title = "Planet Money",
          author = "NPR",
          artworkUrl =
            "https://is1-ssl.mzstatic.com/image/thumb/Podcasts211/v4/85/df/53/85df5334-0fae-28a9-2bc4-b97b81061d0e/mza_10839245066228881011.jpg/600x600bb.jpg",
          genre = "Business",
        ),
        PodcastSearchResult(
          feedUrl = "https://feeds.simplecast.com/BqbsxVfO",
          title = "99% Invisible",
          author = "Roman Mars",
          artworkUrl =
            "https://is1-ssl.mzstatic.com/image/thumb/Podcasts211/v4/79/d0/35/79d035ea-9043-b43e-7380-33cd47bd968b/mza_2606971010425550919.jpg/600x600bb.jpg",
          genre = "Design",
        ),
        PodcastSearchResult(
          feedUrl = "https://podcast.darknetdiaries.com",
          title = "Darknet Diaries",
          author = "Jack Rhysider",
          artworkUrl =
            "https://is1-ssl.mzstatic.com/image/thumb/Podcasts122/v4/3a/80/a7/3a80a7db-5620-f77b-9935-016e61cc2fbc/mza_9399859904175514567.jpg/600x600bb.jpg",
          genre = "Technology",
        ),
        PodcastSearchResult(
          feedUrl = "https://feeds.megaphone.fm/hubermanlab",
          title = "Huberman Lab",
          author = "Scicomm Media",
          artworkUrl =
            "https://is1-ssl.mzstatic.com/image/thumb/Podcasts221/v4/9a/d3/19/9ad31912-0b5a-a16e-2d7c-9fd074698b9c/mza_8994222203629500925.jpg/600x600bb.jpg",
          genre = "Health & Fitness",
        ),
      )
  }
}
