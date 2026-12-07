package com.podflow.app.data.model

import com.podflow.app.data.backup.PodFlowBackupCodec
import com.podflow.app.ui.Formatters
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguageManagerTest {

  @Test
  fun systemPreference_resolvesFrenchWhenAndroidSystemIsFrench() {
    assertEquals(
      AppLanguage.FRENCH,
      AppLanguageManager.resolveEffectiveLanguage(AppLanguage.SYSTEM, Locale.FRANCE),
    )
    assertEquals(
      AppLanguage.FRENCH,
      AppLanguageManager.resolveEffectiveLanguage(AppLanguage.SYSTEM, Locale.CANADA_FRENCH),
    )
    val locale = AppLanguageManager.resolveLocale(AppLanguage.SYSTEM, Locale.CANADA_FRENCH)
    assertEquals("fr", locale.language)
  }

  @Test
  fun systemPreference_fallsBackToEnglishForNonFrenchLocales() {
    assertEquals(
      AppLanguage.ENGLISH,
      AppLanguageManager.resolveEffectiveLanguage(AppLanguage.SYSTEM, Locale.US),
    )
    assertEquals(
      AppLanguage.ENGLISH,
      AppLanguageManager.resolveEffectiveLanguage(AppLanguage.SYSTEM, Locale.GERMANY),
    )
  }

  @Test
  fun explicitLanguagePreference_overridesSystemLocale() {
    assertEquals(
      AppLanguage.FRENCH,
      AppLanguageManager.resolveEffectiveLanguage(AppLanguage.FRENCH, Locale.US),
    )
    assertEquals(
      AppLanguage.ENGLISH,
      AppLanguageManager.resolveEffectiveLanguage(AppLanguage.ENGLISH, Locale.FRANCE),
    )
  }

  @Test
  fun formatters_respectFrenchAndEnglishLocales() {
    assertEquals("Durée inconnue", Formatters.formatDurationSeconds(0L, Locale.FRENCH))
    assertEquals("Unknown length", Formatters.formatDurationSeconds(0L, Locale.ENGLISH))
    assertTrue(Formatters.formatFileSize(5L * 1024L * 1024L, Locale.FRENCH).endsWith("Mo"))
    assertTrue(Formatters.formatFileSize(5L * 1024L * 1024L, Locale.ENGLISH).endsWith("MB"))
  }

  @Test
  fun backupCodec_roundTripsAppLanguagePreference() {
    val json =
      PodFlowBackupCodec.encode(
        globalSettings = GlobalPodcastSettings(appLanguage = AppLanguage.FRENCH),
        archivedStats = ArchivedStats(),
        podcasts = emptyList(),
        episodesWithProgress = emptyList(),
        queueEpisodeIds = emptyList(),
      )
    val decoded = PodFlowBackupCodec.decode(json).getOrThrow()
    val restored = PodFlowBackupCodec.toGlobalSettings(decoded.globalSettings)
    assertEquals(AppLanguage.FRENCH, restored.appLanguage)
  }
}
