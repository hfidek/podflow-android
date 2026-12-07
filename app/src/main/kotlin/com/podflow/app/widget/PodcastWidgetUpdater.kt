package com.podflow.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.util.LruCache
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.podflow.app.MainActivity
import com.podflow.app.R
import com.podflow.app.data.model.AppLanguageManager
import com.podflow.app.data.remote.NetworkClient
import com.podflow.app.ui.Formatters
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request

data class WidgetPlaybackSnapshot(
  val episodeId: String = "",
  val episodeTitle: String = "",
  val podcastTitle: String = "",
  val artworkUrl: String = "",
  val isPlaying: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val hasUpNext: Boolean = false,
)

object PodcastWidgetState {
  private const val PREFS_NAME = "podflow_widget_state"
  private const val KEY_EPISODE_ID = "episode_id"
  private const val KEY_EPISODE_TITLE = "episode_title"
  private const val KEY_PODCAST_TITLE = "podcast_title"
  private const val KEY_ARTWORK_URL = "artwork_url"
  private const val KEY_IS_PLAYING = "is_playing"
  private const val KEY_POSITION_MS = "position_ms"
  private const val KEY_DURATION_MS = "duration_ms"
  private const val KEY_HAS_UP_NEXT = "has_up_next"

  fun save(context: Context, snapshot: WidgetPlaybackSnapshot) {
    context
      .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_EPISODE_ID, snapshot.episodeId)
      .putString(KEY_EPISODE_TITLE, snapshot.episodeTitle)
      .putString(KEY_PODCAST_TITLE, snapshot.podcastTitle)
      .putString(KEY_ARTWORK_URL, snapshot.artworkUrl)
      .putBoolean(KEY_IS_PLAYING, snapshot.isPlaying)
      .putLong(KEY_POSITION_MS, snapshot.positionMs)
      .putLong(KEY_DURATION_MS, snapshot.durationMs)
      .putBoolean(KEY_HAS_UP_NEXT, snapshot.hasUpNext)
      .apply()
  }

  fun load(context: Context): WidgetPlaybackSnapshot {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return WidgetPlaybackSnapshot(
      episodeId = prefs.getString(KEY_EPISODE_ID, "").orEmpty(),
      episodeTitle = prefs.getString(KEY_EPISODE_TITLE, "").orEmpty(),
      podcastTitle = prefs.getString(KEY_PODCAST_TITLE, "").orEmpty(),
      artworkUrl = prefs.getString(KEY_ARTWORK_URL, "").orEmpty(),
      isPlaying = prefs.getBoolean(KEY_IS_PLAYING, false),
      positionMs = prefs.getLong(KEY_POSITION_MS, 0L),
      durationMs = prefs.getLong(KEY_DURATION_MS, 0L),
      hasUpNext = prefs.getBoolean(KEY_HAS_UP_NEXT, false),
    )
  }
}

object PodcastWidgetUpdater {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val updateMutex = Mutex()
  private val pendingSnapshot = AtomicReference<WidgetPlaybackSnapshot?>(null)
  private val memoryArtworkCache = LruCache<String, Bitmap>(8)

  private const val ARTWORK_SIZE_PX = 256
  private const val ARTWORK_CORNER_RADIUS_PX = 32f
  private const val ARTWORK_CACHE_DIR = "widget_artwork"
  private const val MAX_DISK_CACHE_FILES = 30

  fun updateAllWidgetsAsync(
    context: Context,
    snapshot: WidgetPlaybackSnapshot? = null,
    skipIfScreenOff: Boolean = false,
  ) {
    val appContext = context.applicationContext
    val state =
      if (snapshot != null) {
        PodcastWidgetState.save(appContext, snapshot)
        snapshot
      } else {
        PodcastWidgetState.load(appContext)
      }

    if (skipIfScreenOff && !isScreenInteractive(appContext)) {
      return
    }

    // Coalesce rapid updates so concurrent launches never overwrite newer state with stale state
    val hadPending = pendingSnapshot.getAndSet(state) != null
    if (hadPending) return

    scope.launch {
      updateMutex.withLock {
        while (true) {
          val next = pendingSnapshot.getAndSet(null) ?: break
          updateAllWidgetsNow(appContext, next)
        }
      }
    }
  }

  private fun isScreenInteractive(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isInteractive
  }

  suspend fun updateAllWidgetsNow(context: Context, snapshot: WidgetPlaybackSnapshot) {
    val appContext = context.applicationContext
    val manager = AppWidgetManager.getInstance(appContext)

    val playerIds = manager.getAppWidgetIds(ComponentName(appContext, PodcastWidgetProvider::class.java))
    val compactIds = manager.getAppWidgetIds(ComponentName(appContext, CompactPodcastWidgetProvider::class.java))
    if (playerIds.isEmpty() && compactIds.isEmpty()) return

    val artworkBitmap =
      if (snapshot.artworkUrl.isNotBlank()) {
        loadOrFetchRoundedArtwork(appContext, snapshot.artworkUrl)
      } else {
        null
      }

    for (widgetId in playerIds) {
      val views = buildResponsiveRemoteViews(appContext, manager, widgetId, snapshot, artworkBitmap)
      manager.updateAppWidget(widgetId, views)
    }
    for (widgetId in compactIds) {
      val views = buildResponsiveRemoteViews(appContext, manager, widgetId, snapshot, artworkBitmap)
      manager.updateAppWidget(widgetId, views)
    }
  }

  private fun buildResponsiveRemoteViews(
    context: Context,
    manager: AppWidgetManager,
    widgetId: Int,
    snapshot: WidgetPlaybackSnapshot,
    artwork: Bitmap?,
  ): RemoteViews {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val compact = buildSingleLayout(context, R.layout.widget_podflow_compact, snapshot, artwork, includeExtraControls = false, includeProgress = false)
      val medium = buildSingleLayout(context, R.layout.widget_podflow_medium, snapshot, artwork, includeExtraControls = true, includeProgress = false)
      val large = buildSingleLayout(context, R.layout.widget_podflow_large, snapshot, artwork, includeExtraControls = true, includeProgress = true)
      RemoteViews(
        mapOf(
          SizeF(110f, 56f) to compact,
          SizeF(250f, 56f) to medium,
          SizeF(250f, 130f) to large,
        )
      )
    } else {
      val options = manager.getAppWidgetOptions(widgetId)
      val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
      val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
      when {
        minWidth >= 240 && minHeight >= 115 ->
          buildSingleLayout(context, R.layout.widget_podflow_large, snapshot, artwork, includeExtraControls = true, includeProgress = true)
        minWidth >= 220 ->
          buildSingleLayout(context, R.layout.widget_podflow_medium, snapshot, artwork, includeExtraControls = true, includeProgress = false)
        else ->
          buildSingleLayout(context, R.layout.widget_podflow_compact, snapshot, artwork, includeExtraControls = false, includeProgress = false)
      }
    }
  }

  private fun buildSingleLayout(
    context: Context,
    layoutResId: Int,
    snapshot: WidgetPlaybackSnapshot,
    artwork: Bitmap?,
    includeExtraControls: Boolean,
    includeProgress: Boolean,
  ): RemoteViews {
    val localized = AppLanguageManager.createLocalizedContext(context)
    val views = RemoteViews(context.packageName, layoutResId)

    val title = snapshot.episodeTitle.ifBlank { localized.getString(R.string.widget_idle_title) }
    val subtitle = snapshot.podcastTitle.ifBlank { localized.getString(R.string.widget_idle_subtitle) }
    views.setTextViewText(R.id.widget_episode_title, title)
    views.setTextViewText(R.id.widget_podcast_title, subtitle)

    if (artwork != null) {
      views.setImageViewBitmap(R.id.widget_artwork, artwork)
    } else {
      views.setImageViewResource(R.id.widget_artwork, R.drawable.ic_widget_podcast)
    }

    views.setImageViewResource(
      R.id.widget_play_pause,
      if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
    )

    // Tap root container to open PodFlow
    val openAppIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val openAppPendingIntent =
      PendingIntent.getActivity(
        context,
        100,
        openAppIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)

    // Play / Pause control
    views.setOnClickPendingIntent(
      R.id.widget_play_pause,
      actionPendingIntent(context, PodcastWidgetProvider.ACTION_PLAY_PAUSE, 201),
    )

    if (includeExtraControls) {
      views.setOnClickPendingIntent(
        R.id.widget_skip_back,
        actionPendingIntent(context, PodcastWidgetProvider.ACTION_SKIP_BACK, 202),
      )
      views.setOnClickPendingIntent(
        R.id.widget_skip_forward,
        actionPendingIntent(context, PodcastWidgetProvider.ACTION_SKIP_FORWARD, 203),
      )
    }

    if (includeProgress) {
      val progressValue =
        if (snapshot.durationMs > 0L) {
          ((snapshot.positionMs * 1000L) / snapshot.durationMs).toInt().coerceIn(0, 1000)
        } else {
          0
        }
      views.setProgressBar(R.id.widget_progress, 1000, progressValue, false)
      val timeText =
        if (snapshot.durationMs > 0L) {
          "${Formatters.formatTimestampMs(snapshot.positionMs)} / ${Formatters.formatTimestampMs(snapshot.durationMs)}"
        } else {
          localized.getString(R.string.widget_idle_subtitle)
        }
      views.setTextViewText(R.id.widget_time_label, timeText)
      views.setViewVisibility(
        R.id.widget_skip_next,
        if (snapshot.hasUpNext) View.VISIBLE else View.GONE,
      )
      views.setOnClickPendingIntent(
        R.id.widget_skip_next,
        actionPendingIntent(context, PodcastWidgetProvider.ACTION_SKIP_NEXT, 204),
      )
    }

    return views
  }

  private fun actionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
    val intent =
      Intent(context, PodcastWidgetProvider::class.java).apply {
        this.action = action
      }
    return PendingIntent.getBroadcast(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private suspend fun loadOrFetchRoundedArtwork(context: Context, url: String): Bitmap? =
    withContext(Dispatchers.IO) {
      runCatching {
        val key = sha256Short(url)
        memoryArtworkCache.get(key)?.takeIf { !it.isRecycled }?.let { return@runCatching it }

        val dir = File(context.cacheDir, ARTWORK_CACHE_DIR).apply { mkdirs() }
        val cachedFile = File(dir, "$key.png")

        if (cachedFile.exists() && cachedFile.length() > 0L) {
          BitmapFactory.decodeFile(cachedFile.absolutePath)?.let { decoded ->
            cachedFile.setLastModified(System.currentTimeMillis())
            memoryArtworkCache.put(key, decoded)
            return@runCatching decoded
          }
        }

        val request = Request.Builder().url(url).get().build()
        val rawBytes =
          NetworkClient.okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching null
            response.body?.bytes()
          } ?: return@runCatching null

        val decoded = decodeSampledBitmap(rawBytes, ARTWORK_SIZE_PX) ?: return@runCatching null
        val rounded = createRoundedSquareBitmap(decoded, ARTWORK_SIZE_PX, ARTWORK_CORNER_RADIUS_PX)
        if (decoded !== rounded) {
          decoded.recycle()
        }

        memoryArtworkCache.put(key, rounded)

        runCatching {
          FileOutputStream(cachedFile).use { out ->
            rounded.compress(Bitmap.CompressFormat.PNG, 95, out)
          }
          trimDiskCache(dir)
        }
        rounded
      }.getOrNull()
    }

  private fun trimDiskCache(dir: File) {
    val files = dir.listFiles() ?: return
    if (files.size <= MAX_DISK_CACHE_FILES) return
    files
      .sortedBy { it.lastModified() }
      .take(files.size - MAX_DISK_CACHE_FILES)
      .forEach { it.delete() }
  }

  private fun decodeSampledBitmap(bytes: ByteArray, targetSize: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var inSampleSize = 1
    while (bounds.outWidth / inSampleSize > targetSize * 2 && bounds.outHeight / inSampleSize > targetSize * 2) {
      inSampleSize *= 2
    }
    val opts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
  }

  private fun createRoundedSquareBitmap(source: Bitmap, sizePx: Int, radiusPx: Float): Bitmap {
    val scaled = Bitmap.createScaledBitmap(source, sizePx, sizePx, true)
    val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
      }
    canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), radiusPx, radiusPx, paint)
    if (scaled !== source) {
      scaled.recycle()
    }
    return output
  }

  private fun sha256Short(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.take(12).joinToString("") { "%02x".format(it) }
  }
}
