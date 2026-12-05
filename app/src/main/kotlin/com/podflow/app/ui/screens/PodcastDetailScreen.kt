package com.podflow.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.player.PlaybackUiState
import com.podflow.app.ui.components.EpisodeRow
import com.podflow.app.ui.components.PodcastArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastDetailScreen(
  podcast: PodcastEntity?,
  episodes: List<EpisodeEntity>,
  playbackState: PlaybackUiState,
  isRefreshing: Boolean,
  onBackClick: () -> Unit,
  onRefreshClick: () -> Unit,
  onUnsubscribeClick: () -> Unit,
  onSaveFilterSettings: (
    filterEnabled: Boolean,
    minDurationMinutes: Int,
    autoDownloadEnabled: Boolean,
    downloadMatchingNow: Boolean,
  ) -> Unit,
  onDownloadMatchingClick: () -> Unit,
  onPlayEpisode: (EpisodeEntity, String) -> Unit,
  onDownloadEpisode: (EpisodeEntity, PodcastEntity) -> Unit,
  onCancelDownload: (String) -> Unit,
  onDeleteDownload: (String) -> Unit,
  onTogglePlayed: (EpisodeEntity) -> Unit,
) {
  var showFilterSheet by remember { mutableStateOf(false) }
  var showUnsubscribeDialog by remember { mutableStateOf(false) }
  var onlyShowMatchingFilter by remember { mutableStateOf(false) }

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = {
        Text(
          text = podcast?.title ?: "Podcast",
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      },
      navigationIcon = {
        IconButton(onClick = onBackClick) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
      },
      actions = {
        IconButton(onClick = onRefreshClick, enabled = !isRefreshing) {
          if (isRefreshing) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
          } else {
            Icon(Icons.Default.Refresh, contentDescription = "Refresh podcast")
          }
        }
        IconButton(onClick = { showUnsubscribeDialog = true }) {
          Icon(Icons.Default.DeleteOutline, contentDescription = "Unsubscribe")
        }
      },
    )

    if (podcast == null) {
      Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        CircularProgressIndicator()
      }
      return
    }

    val matchingCount =
      remember(episodes, podcast.downloadFilterEnabled, podcast.minDownloadDurationMinutes) {
        episodes.count {
          DownloadFilterPolicy.isEligible(
            episodeDurationSeconds = it.durationSeconds,
            filterEnabled = podcast.downloadFilterEnabled,
            minDurationMinutes = podcast.minDownloadDurationMinutes,
          )
        }
      }

    val visibleEpisodes =
      if (onlyShowMatchingFilter && podcast.downloadFilterEnabled) {
        episodes.filter {
          DownloadFilterPolicy.isEligible(
            episodeDurationSeconds = it.durationSeconds,
            filterEnabled = podcast.downloadFilterEnabled,
            minDurationMinutes = podcast.minDownloadDurationMinutes,
          )
        }
      } else {
        episodes
      }

    LazyColumn(
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      item(key = "header") {
        PodcastHeaderSection(podcast = podcast)
      }

      item(key = "download_filter_card") {
        PerPodcastDownloadFilterCard(
          podcast = podcast,
          matchingCount = matchingCount,
          totalCount = episodes.size,
          onConfigureClick = { showFilterSheet = true },
          onDownloadMatchingClick = onDownloadMatchingClick,
        )
      }

      item(key = "episodes_header") {
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Episodes (${visibleEpisodes.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          if (podcast.downloadFilterEnabled) {
            FilterChip(
              selected = onlyShowMatchingFilter,
              onClick = { onlyShowMatchingFilter = !onlyShowMatchingFilter },
              label = { Text("≥ ${podcast.minDownloadDurationMinutes}m only") },
            )
          }
        }
      }

      items(visibleEpisodes, key = { it.id }) { episode ->
        val isCurrent = playbackState.currentEpisode?.id == episode.id
        EpisodeRow(
          episode = episode,
          podcast = podcast,
          isCurrentlyPlaying = isCurrent && playbackState.isPlaying,
          isCurrentEpisode = isCurrent,
          showPodcastName = false,
          onPlayClick = { onPlayEpisode(episode, podcast.title) },
          onDownloadClick = { onDownloadEpisode(episode, podcast) },
          onCancelDownloadClick = { onCancelDownload(episode.id) },
          onDeleteDownloadClick = { onDeleteDownload(episode.id) },
          onTogglePlayedClick = { onTogglePlayed(episode) },
        )
      }
    }

    if (showFilterSheet) {
      DownloadFilterBottomSheet(
        podcast = podcast,
        episodes = episodes,
        onDismiss = { showFilterSheet = false },
        onSave = { filterEnabled, minMinutes, autoDownload, downloadNow ->
          showFilterSheet = false
          onSaveFilterSettings(filterEnabled, minMinutes, autoDownload, downloadNow)
        },
      )
    }

    if (showUnsubscribeDialog) {
      AlertDialog(
        onDismissRequest = { showUnsubscribeDialog = false },
        title = { Text("Unsubscribe?") },
        text = {
          Text(
            "Unsubscribe from \"${podcast.title}\"? Any offline episode downloads for this podcast will also be removed."
          )
        },
        confirmButton = {
          TextButton(
            onClick = {
              showUnsubscribeDialog = false
              onUnsubscribeClick()
            }
          ) {
            Text("Unsubscribe", color = MaterialTheme.colorScheme.error)
          }
        },
        dismissButton = {
          TextButton(onClick = { showUnsubscribeDialog = false }) { Text("Cancel") }
        },
      )
    }
  }
}

@Composable
private fun PodcastHeaderSection(podcast: PodcastEntity) {
  var expandDescription by remember { mutableStateOf(false) }

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      PodcastArtwork(
        imageUrl = podcast.artworkUrl,
        contentDescription = podcast.title,
        modifier = Modifier.size(96.dp),
        cornerRadius = 18.dp,
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = podcast.title,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = podcast.author,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (podcast.description.isNotBlank()) {
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = podcast.description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (expandDescription) 20 else 3,
        overflow = TextOverflow.Ellipsis,
      )
      if (podcast.description.length > 140) {
        TextButton(
          onClick = { expandDescription = !expandDescription },
          contentPadding = PaddingValues(0.dp),
        ) {
          Text(if (expandDescription) "Show less" else "Read more")
        }
      }
    }
  }
}

@Composable
private fun PerPodcastDownloadFilterCard(
  podcast: PodcastEntity,
  matchingCount: Int,
  totalCount: Int,
  onConfigureClick: () -> Unit,
  onDownloadMatchingClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Default.FilterAlt,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.secondary,
        )
        Text(
          text = "Offline Download Length Filter",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
      }
      Spacer(modifier = Modifier.height(6.dp))
      val summary =
        if (podcast.downloadFilterEnabled && podcast.minDownloadDurationMinutes > 0) {
          "Only download episodes ≥ ${podcast.minDownloadDurationMinutes} min ($matchingCount of $totalCount episodes match)" +
            if (podcast.autoDownloadEnabled) " • Auto-download ON" else ""
        } else {
          "Off — all episode lengths allowed for this podcast" +
            if (podcast.autoDownloadEnabled) " • Auto-download ON" else ""
        }
      Text(
        text = summary,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(10.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilledTonalButton(onClick = onConfigureClick, modifier = Modifier.weight(1f)) {
          Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Filter Settings")
        }
        OutlinedButton(onClick = onDownloadMatchingClick, modifier = Modifier.weight(1f)) {
          Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Download Top")
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DownloadFilterBottomSheet(
  podcast: PodcastEntity,
  episodes: List<EpisodeEntity>,
  onDismiss: () -> Unit,
  onSave: (
    filterEnabled: Boolean,
    minDurationMinutes: Int,
    autoDownloadEnabled: Boolean,
    downloadMatchingNow: Boolean,
  ) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var filterEnabled by remember(podcast.feedUrl) { mutableStateOf(podcast.downloadFilterEnabled) }
  var minMinutes by remember(podcast.feedUrl) {
    mutableIntStateOf(podcast.minDownloadDurationMinutes.coerceAtLeast(1))
  }
  var customMinutesInput by remember(podcast.feedUrl) {
    mutableStateOf(podcast.minDownloadDurationMinutes.coerceAtLeast(1).toString())
  }
  var autoDownloadEnabled by remember(podcast.feedUrl) { mutableStateOf(podcast.autoDownloadEnabled) }

  val matchingCount =
    remember(episodes, filterEnabled, minMinutes) {
      episodes.count {
        DownloadFilterPolicy.isEligible(
          episodeDurationSeconds = it.durationSeconds,
          filterEnabled = filterEnabled,
          minDurationMinutes = minMinutes,
        )
      }
    }

  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "Download Filter for ${podcast.title}",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "This setting applies only to this podcast.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text(
            text = "Only download episodes longer than...",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "Skip trailers, clips, and short announcements when downloading offline",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = filterEnabled,
          onCheckedChange = { filterEnabled = it },
        )
      }

      if (filterEnabled) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "Minimum episode length",
                style = MaterialTheme.typography.labelLarge,
              )
              Text(
                text = "$minMinutes min",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
            }

            Slider(
              value = minMinutes.toFloat().coerceIn(5f, 180f),
              onValueChange = {
                val rounded = ((it / 5f).toInt() * 5).coerceIn(5, 180)
                minMinutes = rounded
                customMinutesInput = rounded.toString()
              },
              valueRange = 5f..180f,
            )

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              listOf(10, 15, 30, 45, 60, 90, 120).forEach { preset ->
                FilterChip(
                  selected = minMinutes == preset,
                  onClick = {
                    minMinutes = preset
                    customMinutesInput = preset.toString()
                  },
                  label = { Text("${preset}m") },
                )
              }
            }

            OutlinedTextField(
              value = customMinutesInput,
              onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(3)
                customMinutesInput = digits
                digits.toIntOrNull()?.takeIf { it > 0 }?.let { minMinutes = it.coerceIn(1, 600) }
              },
              label = { Text("Custom minimum (minutes)") },
              suffix = { Text("min") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier.fillMaxWidth(),
            )

            Text(
              text = "$matchingCount of ${episodes.size} episodes in this feed match (≥ $minMinutes min)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.secondary,
              fontWeight = FontWeight.Medium,
            )
          }
        }
      }

      HorizontalDivider()

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text(
            text = "Auto-download on refresh",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text =
              if (filterEnabled) {
                "Automatically download new episodes ≥ $minMinutes min when refreshing this show"
              } else {
                "Automatically download new episodes when refreshing this show"
              },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = autoDownloadEnabled,
          onCheckedChange = { autoDownloadEnabled = it },
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = { onSave(filterEnabled, minMinutes, autoDownloadEnabled, false) },
          modifier = Modifier.weight(1f),
        ) {
          Text("Save Filter")
        }
        Button(
          onClick = { onSave(filterEnabled, minMinutes, autoDownloadEnabled, true) },
          modifier = Modifier.weight(1f),
        ) {
          Text("Save & Download")
        }
      }
    }
  }
}
