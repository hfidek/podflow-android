package com.podflow.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podflow.app.R
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.EpisodeWithPodcast
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.AppLanguage
import com.podflow.app.data.model.GlobalListeningStats
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.data.model.PodcastSettingsResolver
import com.podflow.app.player.PlaybackUiState
import com.podflow.app.ui.components.EpisodeRow
import com.podflow.app.ui.components.FilterBadgePill
import com.podflow.app.ui.components.GlobalSettingsBottomSheet
import com.podflow.app.ui.components.ListeningStatsBottomSheet
import com.podflow.app.ui.components.PodcastArtwork
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
  podcasts: List<PodcastEntity>,
  recentEpisodes: List<EpisodeWithPodcast>,
  globalSettings: GlobalPodcastSettings,
  listeningStats: GlobalListeningStats,
  linkedBackupUri: String?,
  autoBackupEnabled: Boolean,
  lastBackupTimeMs: Long,
  lastBackupError: String?,
  isBackupBusy: Boolean,
  playbackState: PlaybackUiState,
  isRefreshing: Boolean,
  onRefreshAll: () -> Unit,
  onAppLanguageChange: (AppLanguage) -> Unit,
  onSaveGlobalSettings: (GlobalPodcastSettings, Boolean) -> Unit,
  onAutoBackupEnabledChange: (Boolean) -> Unit,
  onExportBackup: (uriString: String, writeText: suspend (String) -> Unit) -> Unit,
  onRestoreBackup: (uriString: String, readText: suspend () -> String) -> Unit,
  onPodcastClick: (String) -> Unit,
  onGoToDiscover: () -> Unit,
  onPlayEpisode: (EpisodeEntity, String) -> Unit,
  onPlayNextEpisode: (EpisodeEntity) -> Unit,
  onDownloadEpisode: (EpisodeEntity, PodcastEntity) -> Unit,
  onCancelDownload: (String) -> Unit,
  onDeleteDownload: (String) -> Unit,
  onTogglePlayed: (EpisodeEntity) -> Unit,
) {
  var selectedSection by rememberSaveable { mutableIntStateOf(0) }
  var showGlobalSettingsSheet by remember { mutableStateOf(false) }
  var showStatsSheet by remember { mutableStateOf(false) }
  val context = LocalContext.current

  val writeUri: (Uri) -> Unit = { uri ->
    runCatching {
      context.contentResolver.takePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
      )
    }
    onExportBackup(uri.toString()) { jsonText ->
      withContext(Dispatchers.IO) {
        val stream =
          context.contentResolver.openOutputStream(uri, "wt")
            ?: context.contentResolver.openOutputStream(uri)
            ?: error("Could not open backup destination for writing")
        stream.use { out ->
          out.write(jsonText.toByteArray(Charsets.UTF_8))
          out.flush()
        }
      }
    }
  }

  val createBackupLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
      if (uri != null) {
        writeUri(uri)
      }
    }

  val restoreBackupLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
          )
        }
        onRestoreBackup(uri.toString()) {
          withContext(Dispatchers.IO) {
            val stream =
              context.contentResolver.openInputStream(uri)
                ?: error("Could not open selected backup file")
            stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
          }
        }
      }
    }

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = {
        Text(
          text = stringResource(R.string.app_name),
          fontWeight = FontWeight.Bold,
        )
      },
      actions = {
        IconButton(onClick = { showStatsSheet = true }) {
          Icon(
            imageVector = Icons.Default.BarChart,
            contentDescription = stringResource(R.string.cd_listening_stats),
          )
        }
        IconButton(onClick = { showGlobalSettingsSheet = true }) {
          Icon(
            imageVector = Icons.Default.Settings,
            contentDescription = stringResource(R.string.cd_global_settings),
          )
        }
      },
    )

    if (podcasts.isEmpty()) {
      EmptyLibraryState(
        onGoToDiscover = onGoToDiscover,
        onOpenRestore = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
      )
    } else {
      SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
      ) {
        val options =
          listOf(
            stringResource(R.string.library_shows_count, podcasts.size),
            stringResource(R.string.library_latest_episodes),
          )
        options.forEachIndexed { index, label ->
          SegmentedButton(
            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            onClick = { selectedSection = index },
            selected = selectedSection == index,
          ) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefreshAll,
        modifier = Modifier.fillMaxSize(),
      ) {
        if (selectedSection == 0) {
          LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 152.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
          ) {
            items(podcasts, key = { it.feedUrl }) { podcast ->
              val effective = PodcastSettingsResolver.resolve(podcast, globalSettings)
              PodcastGridCard(
                podcast = podcast,
                effectiveFilterMinutes =
                  if (effective.downloadFilterEnabled && effective.minDownloadDurationMinutes > 0) {
                    effective.minDownloadDurationMinutes
                  } else {
                    null
                  },
                onClick = { onPodcastClick(podcast.feedUrl) },
              )
            }
          }
        } else {
          LazyColumn(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
          ) {
            items(recentEpisodes, key = { it.episode.id }) { item ->
              val isCurrent = playbackState.currentEpisode?.id == item.episode.id
              EpisodeRow(
                episode = item.episode,
                podcast = item.podcast,
                globalSettings = globalSettings,
                isCurrentlyPlaying = isCurrent && playbackState.isPlaying,
                isCurrentEpisode = isCurrent,
                showPodcastName = true,
                onPlayClick = { onPlayEpisode(item.episode, item.podcast.title) },
                onPlayNextClick = { onPlayNextEpisode(item.episode) },
                onDownloadClick = { onDownloadEpisode(item.episode, item.podcast) },
                onCancelDownloadClick = { onCancelDownload(item.episode.id) },
                onDeleteDownloadClick = { onDeleteDownload(item.episode.id) },
                onTogglePlayedClick = { onTogglePlayed(item.episode) },
              )
            }
          }
        }
      }
    }
  }

  if (showGlobalSettingsSheet) {
    GlobalSettingsBottomSheet(
      currentSettings = globalSettings,
      totalPodcastCount = podcasts.size,
      customOverrideCount = podcasts.count { it.useCustomSettings },
      hasLinkedBackup = !linkedBackupUri.isNullOrBlank(),
      autoBackupEnabled = autoBackupEnabled,
      lastBackupTimeMs = lastBackupTimeMs,
      lastBackupError = lastBackupError,
      isBackupBusy = isBackupBusy,
      onDismiss = { showGlobalSettingsSheet = false },
      onAppLanguageChange = onAppLanguageChange,
      onSave = { updated, downloadNow ->
        showGlobalSettingsSheet = false
        onSaveGlobalSettings(updated, downloadNow)
      },
      onAutoBackupEnabledChange = onAutoBackupEnabledChange,
      onOpenStats = {
        showGlobalSettingsSheet = false
        showStatsSheet = true
      },
      onBackupToCloudNewFile = {
        val dateStamp = LocalDate.now().toString()
        createBackupLauncher.launch("podflow-backup-$dateStamp.json")
      },
      onQuickSyncLinkedBackup = {
        val target = linkedBackupUri?.let { Uri.parse(it) }
        if (target != null) {
          writeUri(target)
        } else {
          val dateStamp = LocalDate.now().toString()
          createBackupLauncher.launch("podflow-backup-$dateStamp.json")
        }
      },
      onRestoreFromCloud = {
        restoreBackupLauncher.launch(arrayOf("application/json", "*/*"))
      },
    )
  }

  if (showStatsSheet) {
    ListeningStatsBottomSheet(
      stats = listeningStats,
      onDismiss = { showStatsSheet = false },
    )
  }
}

@Composable
private fun PodcastGridCard(
  podcast: PodcastEntity,
  effectiveFilterMinutes: Int?,
  onClick: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
  ) {
    Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
      PodcastArtwork(
        imageUrl = podcast.artworkUrl,
        contentDescription = podcast.title,
        modifier = Modifier.fillMaxSize(),
        cornerRadius = 16.dp,
      )
      if (effectiveFilterMinutes != null) {
        FilterBadgePill(
          minMinutes = effectiveFilterMinutes,
          modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = podcast.title,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = podcast.author,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun EmptyLibraryState(
  onGoToDiscover: () -> Unit,
  onOpenRestore: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxSize().padding(32.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.primaryContainer,
      modifier = Modifier.size(80.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Default.Podcasts,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.size(40.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(20.dp))
    Text(
      text = stringResource(R.string.library_empty_title),
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = stringResource(R.string.library_empty_subtitle),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(24.dp))
    Button(onClick = onGoToDiscover) {
      Icon(imageVector = Icons.Default.Explore, contentDescription = null)
      Spacer(modifier = Modifier.size(8.dp))
      Text(stringResource(R.string.library_discover_podcasts))
    }
    Spacer(modifier = Modifier.height(10.dp))
    androidx.compose.material3.OutlinedButton(onClick = onOpenRestore) {
      Text(stringResource(R.string.library_restore_drive))
    }
  }
}
