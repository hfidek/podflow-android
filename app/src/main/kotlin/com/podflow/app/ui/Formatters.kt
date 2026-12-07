package com.podflow.app.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object Formatters {
  private val dateFormatters = ConcurrentHashMap<Locale, DateTimeFormatter>()
  private val dateTimeFormatters = ConcurrentHashMap<Locale, DateTimeFormatter>()

  private fun isFrench(locale: Locale = Locale.getDefault()): Boolean =
    locale.language.equals("fr", ignoreCase = true)

  private fun dateFormatterFor(locale: Locale): DateTimeFormatter =
    dateFormatters.computeIfAbsent(locale) { loc ->
      val pattern = if (isFrench(loc)) "d MMM yyyy" else "MMM d, yyyy"
      DateTimeFormatter.ofPattern(pattern, loc)
    }

  private fun dateTimeFormatterFor(locale: Locale): DateTimeFormatter =
    dateTimeFormatters.computeIfAbsent(locale) { loc ->
      val pattern = if (isFrench(loc)) "d MMM yyyy • HH:mm" else "MMM d, yyyy • h:mm a"
      DateTimeFormatter.ofPattern(pattern, loc)
    }

  fun formatDurationSeconds(seconds: Long, locale: Locale = Locale.getDefault()): String {
    if (seconds <= 0L) return if (isFrench(locale)) "Durée inconnue" else "Unknown length"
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

  fun formatHoursDecimal(millis: Long, locale: Locale = Locale.getDefault()): String {
    val hours = millis.coerceAtLeast(0L) / 3_600_000.0
    val unit = if (isFrench(locale)) "h" else "hrs"
    return if (hours >= 10.0) {
      String.format(locale, "%.1f %s", hours, unit)
    } else if (hours >= 0.1) {
      String.format(locale, "%.2f %s", hours, unit)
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

  fun formatDate(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
    if (epochMillis <= 0L) return ""
    return Instant.ofEpochMilli(epochMillis)
      .atZone(ZoneId.systemDefault())
      .format(dateFormatterFor(locale))
  }

  fun formatDateTime(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
    if (epochMillis <= 0L) return ""
    return Instant.ofEpochMilli(epochMillis)
      .atZone(ZoneId.systemDefault())
      .format(dateTimeFormatterFor(locale))
  }

  fun formatFileSize(bytes: Long, locale: Locale = Locale.getDefault()): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    val mbUnit = if (isFrench(locale)) "Mo" else "MB"
    val kbUnit = if (isFrench(locale)) "Ko" else "KB"
    return if (mb >= 1.0) {
      String.format(locale, "%.1f %s", mb, mbUnit)
    } else {
      String.format(locale, "%d %s", (bytes / 1024L).coerceAtLeast(1L), kbUnit)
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
