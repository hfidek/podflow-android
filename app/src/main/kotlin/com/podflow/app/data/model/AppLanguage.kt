package com.podflow.app.data.model

import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

enum class AppLanguage(val languageTag: String?) {
  SYSTEM(null),
  ENGLISH("en"),
  FRENCH("fr");

  companion object {
    fun fromStored(value: String?): AppLanguage =
      entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SYSTEM
  }
}

object AppLanguageManager {

  /**
   * Queries the current Android system language (independent of any in-app override).
   */
  fun querySystemLocale(): Locale {
    val systemLocales = runCatching { Resources.getSystem().configuration.locales }.getOrNull()
    if (systemLocales != null && !systemLocales.isEmpty) {
      return systemLocales[0]
    }
    return Locale.getDefault()
  }

  /**
   * Queries the Android system language (and on Android 13+, any per-app OS locale if set)
   * to determine what language Android wants the app to use when set to [AppLanguage.SYSTEM].
   */
  fun queryAndroidLanguage(context: Context? = null): Locale {
    if (context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val localeManager = context.getSystemService(LocaleManager::class.java)
      val appLocales = localeManager?.applicationLocales
      if (appLocales != null && !appLocales.isEmpty) {
        return appLocales[0]
      }
      val sysLocales = localeManager?.systemLocales
      if (sysLocales != null && !sysLocales.isEmpty) {
        return sysLocales[0]
      }
    }
    return querySystemLocale()
  }

  /**
   * Resolves a user [preference] + [systemLocale] into a concrete supported language
   * ([AppLanguage.FRENCH] or [AppLanguage.ENGLISH]).
   */
  fun resolveEffectiveLanguage(
    preference: AppLanguage,
    systemLocale: Locale = querySystemLocale(),
  ): AppLanguage =
    when (preference) {
      AppLanguage.ENGLISH -> AppLanguage.ENGLISH
      AppLanguage.FRENCH -> AppLanguage.FRENCH
      AppLanguage.SYSTEM ->
        if (systemLocale.language.equals("fr", ignoreCase = true)) {
          AppLanguage.FRENCH
        } else {
          AppLanguage.ENGLISH
        }
    }

  /**
   * Resolves the concrete [Locale] to apply to Resources and Formatters.
   */
  fun resolveLocale(
    preference: AppLanguage,
    systemLocale: Locale = querySystemLocale(),
  ): Locale {
    val effective = resolveEffectiveLanguage(preference, systemLocale)
    return when (effective) {
      AppLanguage.FRENCH ->
        if (systemLocale.language.equals("fr", ignoreCase = true)) systemLocale else Locale.FRENCH
      else ->
        if (systemLocale.language.equals("en", ignoreCase = true)) systemLocale else Locale.ENGLISH
    }
  }

  /**
   * Builds a [Configuration] bound to the resolved language locale.
   */
  fun buildLocalizedConfiguration(
    baseConfig: Configuration,
    preference: AppLanguage,
    contextForSystemQuery: Context? = null,
  ): Configuration {
    val systemLocale = queryAndroidLanguage(contextForSystemQuery)
    val targetLocale = resolveLocale(preference, systemLocale)
    return Configuration(baseConfig).apply {
      setLocales(LocaleList(targetLocale))
    }
  }

  /**
   * Returns a [Context] whose resources resolve strings in the active app language.
   * Wraps [baseContext] with a [ContextWrapper] so Activity interfaces (such as
   * ActivityResultRegistryOwner and OnBackPressedDispatcherOwner) remain discoverable.
   */
  fun createLocalizedContext(
    baseContext: Context,
    preference: AppLanguage = GlobalSettingsStore.readAppLanguage(baseContext),
  ): Context {
    val systemLocale = queryAndroidLanguage(baseContext)
    val targetLocale = resolveLocale(preference, systemLocale)
    Locale.setDefault(targetLocale)
    val config =
      Configuration(baseContext.resources.configuration).apply {
        setLocales(LocaleList(targetLocale))
      }
    val configContext = baseContext.createConfigurationContext(config)
    return LocalizedContextWrapper(baseContext, configContext.resources)
  }

  /**
   * Returns a standalone ConfigurationContext suitable for Activity.attachBaseContext.
   */
  fun createBaseActivityContext(
    baseContext: Context,
    preference: AppLanguage = GlobalSettingsStore.readAppLanguage(baseContext),
  ): Context {
    val systemLocale = queryAndroidLanguage(baseContext)
    val targetLocale = resolveLocale(preference, systemLocale)
    Locale.setDefault(targetLocale)
    val config =
      Configuration(baseContext.resources.configuration).apply {
        setLocales(LocaleList(targetLocale))
      }
    return baseContext.createConfigurationContext(config)
  }

  private class LocalizedContextWrapper(
    base: Context,
    private val localizedResources: Resources,
  ) : ContextWrapper(base) {
    override fun getResources(): Resources = localizedResources
  }

  /**
   * Updates JVM default [Locale] so date/number formatters immediately match the active language.
   */
  fun applyDefaultLocale(
    preference: AppLanguage,
    context: Context? = null,
  ): Locale {
    val systemLocale = queryAndroidLanguage(context)
    val targetLocale = resolveLocale(preference, systemLocale)
    Locale.setDefault(targetLocale)
    return targetLocale
  }
}
