package com.podflow.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueOrdererTest {

  @Test
  fun switchingFromUnfinishedEpisode_placesPreviousAtFrontOfQueue() {
    val updated =
      QueueOrderer.onSwitchEpisode(
        currentQueueIds = listOf("ep3", "ep4"),
        previousEpisodeId = "ep1",
        newEpisodeId = "ep2",
        previousPositionMs = 600_000L,
        previousDurationMs = 3_600_000L,
        previousIsPlayed = false,
      )
    assertEquals(listOf("ep1", "ep3", "ep4"), updated)
  }

  @Test
  fun switchingMultipleTimes_stacksPreviousEpisodesInResumeOrder() {
    val afterFirstSwitch =
      QueueOrderer.onSwitchEpisode(
        currentQueueIds = emptyList(),
        previousEpisodeId = "epA",
        newEpisodeId = "epB",
        previousPositionMs = 300_000L,
        previousDurationMs = 1_800_000L,
        previousIsPlayed = false,
      )
    assertEquals(listOf("epA"), afterFirstSwitch)

    val afterSecondSwitch =
      QueueOrderer.onSwitchEpisode(
        currentQueueIds = afterFirstSwitch,
        previousEpisodeId = "epB",
        newEpisodeId = "epC",
        previousPositionMs = 120_000L,
        previousDurationMs = 1_800_000L,
        previousIsPlayed = false,
      )
    assertEquals(listOf("epB", "epA"), afterSecondSwitch)

    val (firstResume, remaining1) = QueueOrderer.popNext(afterSecondSwitch)
    assertEquals("epB", firstResume)
    val (secondResume, remaining2) = QueueOrderer.popNext(remaining1)
    assertEquals("epA", secondResume)
    val (thirdResume, _) = QueueOrderer.popNext(remaining2)
    assertNull(thirdResume)
  }

  @Test
  fun switchingFromFinishedEpisode_doesNotRequeuePrevious() {
    val updated =
      QueueOrderer.onSwitchEpisode(
        currentQueueIds = listOf("ep3"),
        previousEpisodeId = "ep1",
        newEpisodeId = "ep2",
        previousPositionMs = 3_590_000L,
        previousDurationMs = 3_600_000L,
        previousIsPlayed = false,
      )
    assertEquals(listOf("ep3"), updated)
  }

  @Test
  fun playNext_insertsAtFrontAndDeduplicates() {
    val q1 = QueueOrderer.playNext(listOf("ep2", "ep3"), "ep4", currentlyPlayingEpisodeId = "ep1")
    assertEquals(listOf("ep4", "ep2", "ep3"), q1)

    val q2 = QueueOrderer.playNext(q1, "ep3", currentlyPlayingEpisodeId = "ep1")
    assertEquals(listOf("ep3", "ep4", "ep2"), q2)

    val q3 = QueueOrderer.playNext(q2, "ep1", currentlyPlayingEpisodeId = "ep1")
    assertEquals(listOf("ep3", "ep4", "ep2"), q3)
  }

  @Test
  fun moveAndRemove_reorderQueueSafely() {
    val moved = QueueOrderer.move(listOf("a", "b", "c"), fromIndex = 2, toIndex = 0)
    assertEquals(listOf("c", "a", "b"), moved)

    val removed = QueueOrderer.remove(moved, "a")
    assertEquals(listOf("c", "b"), removed)
  }
}
