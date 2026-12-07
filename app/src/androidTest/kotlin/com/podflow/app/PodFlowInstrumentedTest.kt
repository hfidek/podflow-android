package com.podflow.app

import android.content.ComponentName
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.Player
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.podflow.app.data.model.AppLanguage
import com.podflow.app.player.PodcastAutoCatalog
import com.podflow.app.player.PodcastPlaybackService
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end Android instrumented tests running on a real device/emulator.
 * Catches real runtime issues that JVM unit tests cannot see:
 *  - Activity / CompositionLocal wiring (e.g. LocalActivityResultRegistryOwner, LocalResources)
 *  - Live French / English / System language switching inside Global Settings
 *  - Real Media3 MediaLibraryService <-> MediaController / MediaBrowser Binder permissions
 */
@RunWith(AndroidJUnit4::class)
class PodFlowInstrumentedTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun launchesMainActivityAndNavigatesAllTabsWithoutCrashing() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val store = (context.applicationContext as PodFlowApplication).container.globalSettingsStore
    val previousLang = store.current().appLanguage
    try {
      store.updateLanguage(AppLanguage.ENGLISH)
      composeRule.waitForIdle()

      composeRule.onNodeWithText("PodFlow").assertIsDisplayed()
      composeRule.onNodeWithText("Discover").performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithText("Add RSS").assertIsDisplayed()

      composeRule.onNodeWithText("Queue").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithText("Downloads").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithText("Library").performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithText("PodFlow").assertIsDisplayed()
    } finally {
      store.updateLanguage(previousLang)
    }
  }

  @Test
  fun globalSettingsLanguageSwitch_updatesUiLiveBetweenFrenchAndEnglish() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val store = (context.applicationContext as PodFlowApplication).container.globalSettingsStore
    val previousLang = store.current().appLanguage
    try {
      store.updateLanguage(AppLanguage.ENGLISH)
      composeRule.waitForIdle()

      // Open Global Settings bottom sheet
      composeRule.onNodeWithContentDescription("Global settings").performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithText("Global Settings").assertIsDisplayed()
      composeRule.onNodeWithText("App Language").assertIsDisplayed()

      // Switch to French and assert live UI translation
      composeRule.onNodeWithText("Français").performClick()
      composeRule.waitUntil(timeoutMillis = 5_000L) {
        composeRule.onAllNodesWithText("Paramètres généraux").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.onNodeWithText("Paramètres généraux").assertIsDisplayed()
      composeRule.onNodeWithText("Langue de l'application").assertIsDisplayed()

      // Switch back to English and assert live UI translation
      composeRule.onNodeWithText("English").performClick()
      composeRule.waitUntil(timeoutMillis = 5_000L) {
        composeRule.onAllNodesWithText("Global Settings").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.onNodeWithText("Global Settings").assertIsDisplayed()
    } finally {
      store.updateLanguage(previousLang)
    }
  }

  @Test
  fun mediaLibraryService_grantsFullPlaybackCommandsAndAutoBrowseTree() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val token = SessionToken(context, ComponentName(context, PodcastPlaybackService::class.java))

    // 1. Verify MediaController receives real playback commands (prevents Media3 onConnect regressions)
    val controller = MediaController.Builder(context, token).buildAsync().get(10, TimeUnit.SECONDS)
    try {
      var connected = false
      var canSetMediaItem = false
      var canChangeMediaItems = false
      var canPrepare = false
      var canPlayPause = false
      var canSetSpeed = false

      InstrumentationRegistry.getInstrumentation().runOnMainSync {
        connected = controller.isConnected
        canSetMediaItem = controller.isCommandAvailable(Player.COMMAND_SET_MEDIA_ITEM)
        canChangeMediaItems = controller.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)
        canPrepare = controller.isCommandAvailable(Player.COMMAND_PREPARE)
        canPlayPause = controller.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)
        canSetSpeed = controller.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)
      }

      assertTrue("MediaController must be connected", connected)
      assertTrue("COMMAND_SET_MEDIA_ITEM must be granted", canSetMediaItem)
      assertTrue("COMMAND_CHANGE_MEDIA_ITEMS must be granted", canChangeMediaItems)
      assertTrue("COMMAND_PREPARE must be granted", canPrepare)
      assertTrue("COMMAND_PLAY_PAUSE must be granted", canPlayPause)
      assertTrue("COMMAND_SET_SPEED_AND_PITCH must be granted", canSetSpeed)
    } finally {
      InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.release() }
    }

    // 2. Verify Android Auto MediaBrowser root & 4 tabs are browsable
    val browser = MediaBrowser.Builder(context, token).buildAsync().get(10, TimeUnit.SECONDS)
    try {
      lateinit var rootFuture: com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.LibraryResult<androidx.media3.common.MediaItem>>
      InstrumentationRegistry.getInstrumentation().runOnMainSync {
        rootFuture = browser.getLibraryRoot(/* params= */ null)
      }
      val rootResult = rootFuture.get(10, TimeUnit.SECONDS)
      assertEquals(PodcastAutoCatalog.ROOT_ID, rootResult.value?.mediaId)

      lateinit var childrenFuture: com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.LibraryResult<com.google.common.collect.ImmutableList<androidx.media3.common.MediaItem>>>
      InstrumentationRegistry.getInstrumentation().runOnMainSync {
        childrenFuture = browser.getChildren(PodcastAutoCatalog.ROOT_ID, 0, 10, null)
      }
      val childrenResult = childrenFuture.get(10, TimeUnit.SECONDS)
      val tabIds = childrenResult.value?.map { it.mediaId }.orEmpty()
      assertEquals(
        listOf(
          PodcastAutoCatalog.TAB_QUEUE,
          PodcastAutoCatalog.TAB_LATEST,
          PodcastAutoCatalog.TAB_SHOWS,
          PodcastAutoCatalog.TAB_DOWNLOADS,
        ),
        tabIds,
      )
    } finally {
      InstrumentationRegistry.getInstrumentation().runOnMainSync { browser.release() }
    }
  }
}
