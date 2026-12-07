package com.podflow.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class ItunesSearchServiceTest {

  @Test
  fun parseSearchResults_deduplicatesIdenticalFeedUrls() {
    val json =
      """
      {
        "resultCount": 3,
        "results": [
          {
            "collectionName": "This Day in AI",
            "artistName": "Michael & Chris",
            "feedUrl": "https://rss.libsyn.com/shows/99373/destinations/520070.xml",
            "artworkUrl600": "https://example.com/1.jpg"
          },
          {
            "collectionName": "This Day in AI (Duplicate)",
            "artistName": "Michael & Chris",
            "feedUrl": "https://rss.libsyn.com/shows/99373/destinations/520070.xml",
            "artworkUrl600": "https://example.com/2.jpg"
          },
          {
            "collectionName": "Another AI Show",
            "artistName": "Host",
            "feedUrl": "https://example.com/other.xml",
            "artworkUrl600": "https://example.com/3.jpg"
          }
        ]
      }
      """.trimIndent()

    val results = ItunesSearchService().parseSearchResults(json)
    assertEquals(2, results.size)
    assertEquals("https://rss.libsyn.com/shows/99373/destinations/520070.xml", results[0].feedUrl)
    assertEquals("https://example.com/other.xml", results[1].feedUrl)
  }
}
