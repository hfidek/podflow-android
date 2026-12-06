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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.data.model.OfflineRetentionMode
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
  onSavePodcastSettings: (
    filterEnabled: Boolean,
    minDurationMinutes: Int,
    autoDownloadEnabled: Boolean,
    retentionMode: OfflineRetentionMode,
    retentionMaxCount: Int,
    retentionMaxDays: Int,
    downloadMatchingNow: Boolean,
  ) -> Unit,
  onPlayEpisode: (EpisodeEntity, String) -> Unit,
  onPlayNextEpisode: (EpisodeEntity) -> Unit,
  onDownloadEpisode: (EpisodeEntity, PodcastEntity) -> Unit,
  onCancelDownload: (String) -> Unit,
  onDeleteDownload: (String) -> Unit,
  onTogglePlayed: (EpisodeEntity) -> Unit,
) {
  var showSettingsSheet by remember { mutableStateOf(false) }
  var showUnsubscribeDialog by remember { mutableStateOf(false) }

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
        IconButton(onClick = { showSettingsSheet = true }) {
          Icon(
            imageVector = Icons.Default.Settings,
            contentDescription = "Podcast settings",
          )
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

    // Hide any episodes that do not pass this podcast's length filter
    val visibleEpisodes =
      remember(episodes, podcast.downloadFilterEnabled, podcast.minDownloadDurationMinutes) {
        if (podcast.downloadFilterEnabled && podcast.minDownloadDurationMinutes > 0) {
          episodes.filter {
            DownloadFilterPolicy.isEligible(
              episodeDurationSeconds = it.durationSeconds,
              filterEnabled = true,
              minDurationMinutes = podcast.minDownloadDurationMinutes,
            )
          }
        } else {
          episodes
        }
      }

    PullToRefreshBox(
      isRefreshing = isRefreshing,
      onRefresh = onRefreshClick,
      modifier = Modifier.fillMaxSize(),
    ) {
      LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
      ) {
        item(key = "header") {
          PodcastHeaderSection(podcast = podcast)
        }

        item(key = "episodes_header") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Episodes (${visibleEpisodes.size})",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            val activeSummary = buildActiveSettingsTag(podcast)
            if (activeSummary != null) {
              Text(
                text = activeSummary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Medium,
              )
            }
          }
        }

        if (visibleEpisodes.isEmpty() && episodes.isNotEmpty() && podcast.downloadFilterEnabled) {
          item(key = "all_filtered_empty") {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            ) {
              Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.FilterAlt,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = "No episodes match your ≥ ${podcast.minDownloadDurationMinutes} min filter",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  textAlign = TextAlign.Center,
                )
                Text(
                  text = "Open the settings menu in the top right to lower or turn off the length filter.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
                FilledTonalButton(onClick = { showSettingsSheet = true }) {
                  Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Open Settings")
                }
              }
            }
          }
        } else {
          items(visibleEpisodes, key = { it.id }) { episode ->
            val isCurrent = playbackState.currentEpisode?.id == episode.id
            EpisodeRow(
              episode = episode,
              podcast = podcast,
              isCurrentlyPlaying = isCurrent && playbackState.isPlaying,
              isCurrentEpisode = isCurrent,
              showPodcastName = false,
              onPlayClick = { onPlayEpisode(episode, podcast.title) },
              onPlayNextClick = { onPlayNextEpisode(episode) },
              onDownloadClick = { onDownloadEpisode(episode, podcast) },
              onCancelDownloadClick = { onCancelDownload(episode.id) },
              onDeleteDownloadClick = { onDeleteDownload(episode.id) },
              onTogglePlayedClick = { onTogglePlayed(episode) },
            )
          }
        }
      }
    }

    if (showSettingsSheet) {
      PodcastSettingsBottomSheet(
        podcast = podcast,
        episodes = episodes,
        onDismiss = { showSettingsSheet = false },
        onSave = {
          filterEnabled,
          minMinutes,
          autoDownload,
          retentionMode,
          retentionMaxCount,
          retentionMaxDays,
          downloadNow ->
          showSettingsSheet = false
          onSavePodcastSettings(
            filterEnabled,
            minMinutes,
            autoDownload,
            retentionMode,
            retentionMaxCount,
            retentionMaxDays,
            downloadNow,
          )
        },
        onUnsubscribeRequested = {
          showSettingsSheet = false
          showUnsubscribeDialog = true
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

private fun buildActiveSettingsTag(podcast: PodcastEntity): String? {
  val parts = buildList {
    if (podcast.downloadFilterEnabled && podcast.minDownloadDurationMinutes > 0) {
      add("≥ ${podcast.minDownloadDurationMinutes}m")
    }
    when (podcast.retentionMode) {
      OfflineRetentionMode.BY_QUANTITY -> add("Keep ${podcast.retentionMaxCount}")
      OfflineRetentionMode.BY_DAYS_OLD -> add("Keep ${podcast.retentionMaxDays}d")
      OfflineRetentionMode.UNLIMITED -> Unit
    }
  }
  return if (parts.isEmpty()) null else parts.joinToString(" • ")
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PodcastSettingsBottomSheet(
  podcast: PodcastEntity,
  episodes: List<EpisodeEntity>,
  onDismiss: () -> Unit,
  onSave: (
    filterEnabled: Boolean,
    minDurationMinutes: Int,
    autoDownloadEnabled: Boolean,
    retentionMode: OfflineRetentionMode,
    retentionMaxCount: Int,
    retentionMaxDays: Int,
    downloadMatchingNow: Boolean,
  ) -> Unit,
  onUnsubscribeRequested: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var filterEnabled by remember(podcast.feedUrl) { mutableStateOf(podcast.downloadFilterEnabled) }
  var minMinutes by remember(podcast.feedUrl) {
    mutableIntStateOf(podcast.minDownloadDurationMinutes.coerceAtLeast(1))
  }
  var customMinutesInput by remember(podcast.feedUrl) {
    mutableStateOf(podcast.minDownloadDurationMinutes.coerceAtLeast(1).toString())
  }

  var retentionMode by remember(podcast.feedUrl) { mutableStateOf(podcast.retentionMode) }
  var retentionMaxCount by remember(podcast.feedUrl) {
    mutableIntStateOf(podcast.retentionMaxCount.coerceAtLeast(1))
  }
  var retentionCountInput by remember(podcast.feedUrl) {
    mutableStateOf(podcast.retentionMaxCount.coerceAtLeast(1).toString())
  }
  var retentionMaxDays by remember(podcast.feedUrl) {
    mutableIntStateOf(podcast.retentionMaxDays.coerceAtLeast(1))
  }
  var retentionDaysInput by remember(podcast.feedUrl) {
    mutableStateOf(podcast.retentionMaxDays.coerceAtLeast(1).toString())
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
  val hiddenCount = (episodes.size - matchingCount).coerceAtLeast(0)

  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Default.Settings,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Podcast Settings",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = podcast.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      HorizontalDivider()

      // Section 1: Episode Length Filter
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Default.FilterAlt,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
              tint = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "Episode Length Filter",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
          }
          Text(
            text = "Only show and download episodes longer than a minimum length",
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
              text = "$matchingCount of ${episodes.size} episodes shown • $hiddenCount hidden",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.secondary,
              fontWeight = FontWeight.Medium,
            )
          }
        }
      }

      HorizontalDivider()

      // Section 2: Offline Retention Limit (Quantity or Days Old)
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Default.Storage,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "Keep Offline Episodes on Device",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
        }
        Text(
          text = "Automatically remove older offline files for this podcast by quantity or age.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val retentionOptions =
          listOf(
            OfflineRetentionMode.UNLIMITED to "All",
            OfflineRetentionMode.BY_QUANTITY to "Quantity",
            OfflineRetentionMode.BY_DAYS_OLD to "Days Old",
          )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          retentionOptions.forEachIndexed { index, (mode, label) ->
            SegmentedButton(
              shape = SegmentedButtonDefaults.itemShape(index = index, count = retentionOptions.size),
              onClick = { retentionMode = mode },
              selected = retentionMode == mode,
            ) {
              Text(label, maxLines = 1)
            }
          }
        }

        when (retentionMode) {
          OfflineRetentionMode.UNLIMITED -> {
            Text(
              text = "All downloaded episodes for this podcast will stay on your device until you delete them.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          OfflineRetentionMode.BY_QUANTITY -> {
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
                    text = "Keep latest episodes offline",
                    style = MaterialTheme.typography.labelLarge,
                  )
                  Text(
                    text = "$retentionMaxCount episode${if (retentionMaxCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }

                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  listOf(1, 3, 5, 10, 20).forEach { count ->
                    FilterChip(
                      selected = retentionMaxCount == count,
                      onClick = {
                        retentionMaxCount = count
                        retentionCountInput = count.toString()
                      },
                      label = { Text("$count") },
                    )
                  }
                }

                OutlinedTextField(
                  value = retentionCountInput,
                  onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(3)
                    retentionCountInput = digits
                    digits.toIntOrNull()?.takeIf { it > 0 }?.let {
                      retentionMaxCount = it.coerceIn(1, 200)
                    }
                  },
                  label = { Text("Episodes to keep offline") },
                  suffix = { Text("episodes") },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }
          OfflineRetentionMode.BY_DAYS_OLD -> {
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
                    text = "Keep episodes published within",
                    style = MaterialTheme.typography.labelLarge,
                  )
                  Text(
                    text = "$retentionMaxDays day${if (retentionMaxDays == 1) "" else "s"}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }

                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  listOf(3, 7, 14, 30, 60, 90).forEach { days ->
                    FilterChip(
                      selected = retentionMaxDays == days,
                      onClick = {
                        retentionMaxDays = days
                        retentionDaysInput = days.toString()
                      },
                      label = { Text("${days}d") },
                    )
                  }
                }

                OutlinedTextField(
                  value = retentionDaysInput,
                  onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(3)
                    retentionDaysInput = digits
                    digits.toIntOrNull()?.takeIf { it > 0 }?.let {
                      retentionMaxDays = it.coerceIn(1, 365)
                    }
                  },
                  label = { Text("Maximum age to keep offline") },
                  suffix = { Text("days") },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }
        }
      }

      HorizontalDivider()

      // Section 3: Auto-download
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
            text = "Automatically download new matching episodes when refreshing this podcast",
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
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = {
            onSave(
              filterEnabled,
              minMinutes,
              autoDownloadEnabled,
              retentionMode,
              retentionMaxCount,
              retentionMaxDays,
              false,
            )
          },
          modifier = Modifier.weight(1f),
        ) {
          Text("Save Settings")
        }
        Button(
          onClick = {
            onSave(
              filterEnabled,
              minMinutes,
              autoDownloadEnabled,
              retentionMode,
              retentionMaxCount,
              retentionMaxDays,
              true,
            )
          },
          modifier = Modifier.weight(1f),
        ) {
          Text("Save & Download")
        }
      }

      HorizontalDivider()

      TextButton(
        onClick = onUnsubscribeRequested,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
      ) {
        Icon(
          imageVector = Icons.Default.DeleteOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text("Unsubscribe from Podcast", color = MaterialTheme.colorScheme.error)
      }
    }
  }
}
