package com.podflow.app.data.remote

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RssFeedParserTest {

  @Test
  fun parseDurationSeconds_handlesAllFormats() {
    assertEquals(3661L, RssFeedParser.parseDurationSeconds("01:01:01"))
    assertEquals(2730L, RssFeedParser.parseDurationSeconds("45:30"))
    assertEquals(1800L, RssFeedParser.parseDurationSeconds("1800"))
    assertEquals(0L, RssFeedParser.parseDurationSeconds(""))
    assertEquals(0L, RssFeedParser.parseDurationSeconds(null))
  }

  @Test
  fun parseRssFeed_extractsPodcastMetadataAndEpisodes() {
    val sampleXml =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
        <channel>
          <title>Kotlin &amp; Coffee</title>
          <itunes:author>Jane Doe</itunes:author>
          <description><![CDATA[<p>Deep dives into <b>Android</b> dev.</p>]]></description>
          <itunes:image href="https://example.com/cover.jpg" />
          <item>
            <guid>ep-2</guid>
            <title>Trailer</title>
            <description>Quick intro clip.</description>
            <pubDate>Tue, 10 Nov 2026 12:00:00 +0000</pubDate>
            <itunes:duration>03:30</itunes:duration>
            <enclosure url="https://example.com/trailer.mp3" type="audio/mpeg" length="12345" />
          </item>
          <item>
            <guid>ep-1</guid>
            <title>Media3 &amp; Compose Architecture</title>
            <description>Full length technical discussion.</description>
            <pubDate>Mon, 09 Nov 2026 09:30:00 +0000</pubDate>
            <itunes:duration>01:05:00</itunes:duration>
            <enclosure url="https://example.com/ep1.mp3" type="audio/mpeg" length="99999" />
          </item>
        </channel>
      </rss>
      """.trimIndent()

    val parser = RssFeedParser()
    val feed = parser.parse("https://example.com/feed.xml", ByteArrayInputStream(sampleXml.toByteArray()))

    assertEquals("Kotlin & Coffee", feed.title)
    assertEquals("Jane Doe", feed.author)
    assertEquals("https://example.com/cover.jpg", feed.artworkUrl)
    assertEquals("Deep dives into Android dev.", feed.description)
    assertEquals(2, feed.episodes.size)

    assertEquals("Trailer", feed.episodes[0].title)
    assertEquals(210L, feed.episodes[0].durationSeconds)
    assertEquals("https://example.com/trailer.mp3", feed.episodes[0].audioUrl)

    assertEquals("Media3 & Compose Architecture", feed.episodes[1].title)
    assertEquals(3900L, feed.episodes[1].durationSeconds)
    assertTrue(feed.episodes[1].publishedAt > 0L)
  }
}
