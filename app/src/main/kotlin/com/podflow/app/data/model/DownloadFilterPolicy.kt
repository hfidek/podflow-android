package com.podflow.app.data.model

/**
 * Evaluates whether an episode satisfies a podcast's per-podcast offline download
 * duration filter (e.g., "Only download episodes longer than 30 min").
 */
object DownloadFilterPolicy {

  enum class Eligibility {
    ELIGIBLE,
    TOO_SHORT,
    UNKNOWN_DURATION,
  }

  fun evaluate(
    episodeDurationSeconds: Long,
    filterEnabled: Boolean,
    minDurationMinutes: Int,
  ): Eligibility {
    if (!filterEnabled || minDurationMinutes <= 0) {
      return Eligibility.ELIGIBLE
    }
    if (episodeDurationSeconds <= 0L) {
      return Eligibility.UNKNOWN_DURATION
    }
    val thresholdSeconds = minDurationMinutes.toLong() * 60L
    return if (episodeDurationSeconds >= thresholdSeconds) {
      Eligibility.ELIGIBLE
    } else {
      Eligibility.TOO_SHORT
    }
  }

  fun isEligible(
    episodeDurationSeconds: Long,
    filterEnabled: Boolean,
    minDurationMinutes: Int,
  ): Boolean = evaluate(episodeDurationSeconds, filterEnabled, minDurationMinutes) == Eligibility.ELIGIBLE
}
