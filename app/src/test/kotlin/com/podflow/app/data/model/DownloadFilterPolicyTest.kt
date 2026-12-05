package com.podflow.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFilterPolicyTest {

  @Test
  fun filterDisabled_allowsAnyDurationIncludingShortAndUnknown() {
    assertTrue(
      DownloadFilterPolicy.isEligible(
        episodeDurationSeconds = 120L,
        filterEnabled = false,
        minDurationMinutes = 45,
      )
    )
    assertTrue(
      DownloadFilterPolicy.isEligible(
        episodeDurationSeconds = 0L,
        filterEnabled = false,
        minDurationMinutes = 45,
      )
    )
  }

  @Test
  fun filterEnabled_allowsEpisodesAtOrAboveMinimumMinutes() {
    assertEquals(
      DownloadFilterPolicy.Eligibility.ELIGIBLE,
      DownloadFilterPolicy.evaluate(
        episodeDurationSeconds = 30L * 60L,
        filterEnabled = true,
        minDurationMinutes = 30,
      ),
    )
    assertEquals(
      DownloadFilterPolicy.Eligibility.ELIGIBLE,
      DownloadFilterPolicy.evaluate(
        episodeDurationSeconds = 65L * 60L,
        filterEnabled = true,
        minDurationMinutes = 45,
      ),
    )
  }

  @Test
  fun filterEnabled_rejectsShorterEpisodes() {
    assertEquals(
      DownloadFilterPolicy.Eligibility.TOO_SHORT,
      DownloadFilterPolicy.evaluate(
        episodeDurationSeconds = 29L * 60L + 59L,
        filterEnabled = true,
        minDurationMinutes = 30,
      ),
    )
    assertFalse(
      DownloadFilterPolicy.isEligible(
        episodeDurationSeconds = 5L * 60L,
        filterEnabled = true,
        minDurationMinutes = 30,
      )
    )
  }

  @Test
  fun filterEnabled_flagsUnknownDuration() {
    assertEquals(
      DownloadFilterPolicy.Eligibility.UNKNOWN_DURATION,
      DownloadFilterPolicy.evaluate(
        episodeDurationSeconds = 0L,
        filterEnabled = true,
        minDurationMinutes = 20,
      ),
    )
  }
}
