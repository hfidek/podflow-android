package com.podflow.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastAutoCatalogTest {

  @Test
  fun podcastNodeIds_roundTripFeedUrlsCleanly() {
    val feedUrl = "https://feeds.megaphone.fm/hubermanlab?token=abc"
    val nodeId = PodcastAutoCatalog.podcastNodeId(feedUrl)

    assertTrue(PodcastAutoCatalog.isPodcastNodeId(nodeId))
    assertEquals(feedUrl, PodcastAutoCatalog.extractFeedUrl(nodeId))
    assertFalse(PodcastAutoCatalog.isPodcastNodeId(PodcastAutoCatalog.TAB_QUEUE))
    assertFalse(PodcastAutoCatalog.isPodcastNodeId("episode-id-123"))
  }
}
