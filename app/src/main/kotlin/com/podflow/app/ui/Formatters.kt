package com.podflow.app.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Formatters {
  private val dateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())

  private val dateTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy • h:mm a", Locale.getDefault())

  fun formatDurationSeconds(seconds: Long): String {
    if (seconds <= 0L) return "Unknown length"
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    val secs = seconds % 60L
    return when {
      hours > 0L -> "${hours}h ${minutes}m"
      minutes > 0L -> "${minutes} min"
      else -> "${secs}s"
    }
  }

  fun formatListeningDurationMs(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val secs = totalSeconds % 60L
    return when {
      hours > 0L -> "${hours}h ${minutes}m"
      minutes > 0L -> "${minutes}m"
      secs > 0L -> "${secs}s"
      else -> "0m"
    }
  }

  fun formatHoursDecimal(millis: Long): String {
    val hours = millis.coerceAtLeast(0L) / 3_600_000.0
    return if (hours >= 10.0) {
      String.format(Locale.US, "%.1f hrs", hours)
    } else if (hours >= 0.1) {
      String.format(Locale.US, "%.2f hrs", hours)
    } else {
      formatListeningDurationMs(millis)
    }
  }

  fun formatTimestampMs(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
      String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
  }

  fun formatDate(epochMillis: Long): String {
    if (epochMillis <= 0L) return ""
    return Instant.ofEpochMilli(epochMillis)
      .atZone(ZoneId.systemDefault())
      .format(dateFormatter)
  }

  fun formatDateTime(epochMillis: Long): String {
    if (epochMillis <= 0L) return ""
    return Instant.ofEpochMilli(epochMillis)
      .atZone(ZoneId.systemDefault())
      .format(dateTimeFormatter)
  }

  fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
      String.format(Locale.US, "%.1f MB", mb)
    } else {
      String.format(Locale.US, "%d KB", (bytes / 1024L).coerceAtLeast(1L))
    }
  }

  fun formatSpeed(speed: Float): String {
    val rounded = kotlin.math.round(speed * 100f) / 100f
    return if (rounded == rounded.toInt().toFloat()) {
      "${rounded.toInt()}.0x"
    } else {
      "${rounded}x"
    }
  }
}
