package com.podflow.app.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podflow.app.R
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.data.model.EffectivePodcastSettings
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.data.model.OfflineRetentionMode
import com.podflow.app.data.model.PodcastSettingsResolver
import com.podflow.app.player.PlaybackUiState
import com.podflow.app.ui.Formatters
import com.podflow.app.ui.components.EpisodeRow
import com.podflow.app.ui.components.PodcastArtwork
import com.podflow.app.ui.components.PodcastSettingsForm
import com.podflow.app.ui.components.formatSettingsSummary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastDetailScreen(
  podcast: PodcastEntity?,
  episodes: List<EpisodeEntity>,
  globalSettings: GlobalPodcastSettings,
  playbackState: PlaybackUiState,
  isRefreshing: Boolean,
  onBackClick: () -> Unit,
  onRefreshClick: () -> Unit,
  onUnsubscribeClick: () -> Unit,
  onSavePodcastSettings: (
    useCustomSettings: Boolean,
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
  val context = LocalContext.current

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = {
        Text(
          text = podcast?.title ?: stringResource(R.string.podcast_default_title),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      },
      navigationIcon = {
        IconButton(onClick = onBackClick) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
        }
      },
      actions = {
        IconButton(onClick = { showSettingsSheet = true }) {
          Icon(
            imageVector = Icons.Default.Settings,
            contentDescription = stringResource(R.string.cd_podcast_settings),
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

    val effective =
      remember(podcast, globalSettings) {
        PodcastSettingsResolver.resolve(podcast, globalSettings)
      }

    // Hide any episodes that do not pass the effective (custom or global) length filter
    val visibleEpisodes =
      remember(episodes, effective) {
        if (effective.downloadFilterEnabled && effective.minDownloadDurationMinutes > 0) {
          episodes.filter {
            DownloadFilterPolicy.isEligible(
              episodeDurationSeconds = it.durationSeconds,
              filterEnabled = true,
              minDurationMinutes = effective.minDownloadDurationMinutes,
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
              text = stringResource(R.string.podcast_episodes_count, visibleEpisodes.size),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            val activeSummary = buildActiveSettingsTag(context, effective)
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

        if (visibleEpisodes.isEmpty() && episodes.isNotEmpty() && effective.downloadFilterEnabled) {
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
                  text = stringResource(R.string.podcast_all_filtered_title, effective.minDownloadDurationMinutes),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  textAlign = TextAlign.Center,
                )
                Text(
                  text =
                    if (effective.isCustomOverride) {
                      stringResource(R.string.podcast_all_filtered_custom)
                    } else {
                      stringResource(R.string.podcast_all_filtered_global)
                    },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
                FilledTonalButton(onClick = { showSettingsSheet = true }) {
                  Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(stringResource(R.string.podcast_open_settings))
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
              globalSettings = globalSettings,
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
        globalSettings = globalSettings,
        episodes = episodes,
        onDismiss = { showSettingsSheet = false },
        onSave = {
          useCustom,
          filterEnabled,
          minMinutes,
          autoDownload,
          retentionMode,
          retentionMaxCount,
          retentionMaxDays,
          downloadNow ->
          showSettingsSheet = false
          onSavePodcastSettings(
            useCustom,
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
        title = { Text(stringResource(R.string.podcast_unsubscribe_title)) },
        text = {
          Text(stringResource(R.string.podcast_unsubscribe_message, podcast.title))
        },
        confirmButton = {
          TextButton(
            onClick = {
              showUnsubscribeDialog = false
              onUnsubscribeClick()
            }
          ) {
            Text(stringResource(R.string.podcast_unsubscribe_action), color = MaterialTheme.colorScheme.error)
          }
        },
        dismissButton = {
          TextButton(onClick = { showUnsubscribeDialog = false }) { Text(stringResource(R.string.common_cancel)) }
        },
      )
    }
  }
}

private fun buildActiveSettingsTag(context: Context, effective: EffectivePodcastSettings): String? {
  val parts = buildList {
    if (effective.downloadFilterEnabled && effective.minDownloadDurationMinutes > 0) {
      add("≥ ${effective.minDownloadDurationMinutes}m")
    }
    when (effective.retentionMode) {
      OfflineRetentionMode.BY_QUANTITY -> add(context.getString(R.string.podcast_tag_keep_count, effective.retentionMaxCount))
      OfflineRetentionMode.BY_DAYS_OLD -> add(context.getString(R.string.podcast_tag_keep_days, effective.retentionMaxDays))
      OfflineRetentionMode.UNLIMITED -> Unit
    }
  }
  val prefix =
    if (effective.isCustomOverride) context.getString(R.string.podcast_tag_custom)
    else context.getString(R.string.podcast_tag_global)
  if (parts.isEmpty()) return if (effective.isCustomOverride) prefix else null
  return "$prefix • ${parts.joinToString(" • ")}"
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
        if (podcast.listeningTimeMs > 0L || podcast.timeSavedSkippingMs > 0L) {
          Spacer(modifier = Modifier.height(4.dp))
          val playedStat =
            if (podcast.listeningTimeMs > 0L) {
              stringResource(R.string.podcast_stat_played, Formatters.formatListeningDurationMs(podcast.listeningTimeMs))
            } else {
              null
            }
          val skippedStat =
            if (podcast.timeSavedSkippingMs > 0L) {
              stringResource(R.string.podcast_stat_skipped, Formatters.formatListeningDurationMs(podcast.timeSavedSkippingMs))
            } else {
              null
            }
          val statParts = listOfNotNull(playedStat, skippedStat)
          Text(
            text = statParts.joinToString(" • "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
            fontWeight = FontWeight.Medium,
          )
        }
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
          Text(
            if (expandDescription) stringResource(R.string.podcast_show_less)
            else stringResource(R.string.podcast_read_more)
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PodcastSettingsBottomSheet(
  podcast: PodcastEntity,
  globalSettings: GlobalPodcastSettings,
  episodes: List<EpisodeEntity>,
  onDismiss: () -> Unit,
  onSave: (
    useCustomSettings: Boolean,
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
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val initial = PodcastSettingsResolver.resolve(podcast, globalSettings)

  var useCustomSettings by remember(podcast.feedUrl) { mutableStateOf(podcast.useCustomSettings) }
  var filterEnabled by remember(podcast.feedUrl) { mutableStateOf(initial.downloadFilterEnabled) }
  var minMinutes by remember(podcast.feedUrl) {
    mutableIntStateOf(initial.minDownloadDurationMinutes.coerceAtLeast(1))
  }
  var customMinutesInput by remember(podcast.feedUrl) {
    mutableStateOf(initial.minDownloadDurationMinutes.coerceAtLeast(1).toString())
  }
  var retentionMode by remember(podcast.feedUrl) { mutableStateOf(initial.retentionMode) }
  var retentionMaxCount by remember(podcast.feedUrl) {
    mutableIntStateOf(initial.retentionMaxCount.coerceAtLeast(1))
  }
  var retentionCountInput by remember(podcast.feedUrl) {
    mutableStateOf(initial.retentionMaxCount.coerceAtLeast(1).toString())
  }
  var retentionMaxDays by remember(podcast.feedUrl) {
    mutableIntStateOf(initial.retentionMaxDays.coerceAtLeast(1))
  }
  var retentionDaysInput by remember(podcast.feedUrl) {
    mutableStateOf(initial.retentionMaxDays.coerceAtLeast(1).toString())
  }
  var autoDownloadEnabled by remember(podcast.feedUrl) { mutableStateOf(initial.autoDownloadEnabled) }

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
            text = stringResource(R.string.podcast_settings_title),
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

      // Per-podcast override switch
      Surface(
        shape = RoundedCornerShape(14.dp),
        color =
          if (useCustomSettings) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
          else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
              text = stringResource(R.string.podcast_custom_switch_title),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text =
                if (useCustomSettings) {
                  stringResource(R.string.podcast_custom_switch_on)
                } else {
                  stringResource(
                    R.string.podcast_custom_switch_off,
                    formatSettingsSummary(
                      context = context,
                      filterEnabled = globalSettings.downloadFilterEnabled,
                      minMinutes = globalSettings.minDownloadDurationMinutes,
                      retentionMode = globalSettings.retentionMode,
                      retentionMaxCount = globalSettings.retentionMaxCount,
                      retentionMaxDays = globalSettings.retentionMaxDays,
                      autoDownloadEnabled = globalSettings.autoDownloadEnabled,
                    ),
                  )
                },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = useCustomSettings,
            onCheckedChange = { enabled ->
              useCustomSettings = enabled
              if (enabled && !podcast.useCustomSettings) {
                // Seed custom editor from current global values so user can tweak easily
                filterEnabled = globalSettings.downloadFilterEnabled
                minMinutes = globalSettings.minDownloadDurationMinutes.coerceAtLeast(1)
                customMinutesInput = minMinutes.toString()
                retentionMode = globalSettings.retentionMode
                retentionMaxCount = globalSettings.retentionMaxCount.coerceAtLeast(1)
                retentionCountInput = retentionMaxCount.toString()
                retentionMaxDays = globalSettings.retentionMaxDays.coerceAtLeast(1)
                retentionDaysInput = retentionMaxDays.toString()
                autoDownloadEnabled = globalSettings.autoDownloadEnabled
              }
            },
          )
        }
      }

      if (useCustomSettings) {
        HorizontalDivider()
        PodcastSettingsForm(
          filterEnabled = filterEnabled,
          onFilterEnabledChange = { filterEnabled = it },
          minMinutes = minMinutes,
          customMinutesInput = customMinutesInput,
          onMinMinutesChange = { value, text ->
            minMinutes = value
            customMinutesInput = text
          },
          filterSummaryLine = stringResource(R.string.podcast_filter_summary, matchingCount, episodes.size, hiddenCount),
          retentionMode = retentionMode,
          onRetentionModeChange = { retentionMode = it },
          retentionMaxCount = retentionMaxCount,
          retentionCountInput = retentionCountInput,
          onRetentionCountChange = { value, text ->
            retentionMaxCount = value
            retentionCountInput = text
          },
          retentionMaxDays = retentionMaxDays,
          retentionDaysInput = retentionDaysInput,
          onRetentionDaysChange = { value, text ->
            retentionMaxDays = value
            retentionDaysInput = text
          },
          autoDownloadEnabled = autoDownloadEnabled,
          onAutoDownloadEnabledChange = { autoDownloadEnabled = it },
          autoDownloadSubtitle = stringResource(R.string.podcast_autodownload_subtitle),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = {
            onSave(
              useCustomSettings,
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
          Text(
            text =
              if (useCustomSettings) stringResource(R.string.podcast_save_custom)
              else stringResource(R.string.podcast_use_global),
            maxLines = 1,
          )
        }
        Button(
          onClick = {
            onSave(
              useCustomSettings,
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
          Text(
            text = stringResource(R.string.podcast_save_and_download),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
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
        Text(stringResource(R.string.podcast_unsubscribe_button), color = MaterialTheme.colorScheme.error)
      }
    }
  }
}
