package com.podflow.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podflow.app.data.model.GlobalListeningStats
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.data.model.OfflineRetentionMode
import com.podflow.app.ui.Formatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PodcastSettingsForm(
  filterEnabled: Boolean,
  onFilterEnabledChange: (Boolean) -> Unit,
  minMinutes: Int,
  customMinutesInput: String,
  onMinMinutesChange: (Int, String) -> Unit,
  filterSummaryLine: String?,
  retentionMode: OfflineRetentionMode,
  onRetentionModeChange: (OfflineRetentionMode) -> Unit,
  retentionMaxCount: Int,
  retentionCountInput: String,
  onRetentionCountChange: (Int, String) -> Unit,
  retentionMaxDays: Int,
  retentionDaysInput: String,
  onRetentionDaysChange: (Int, String) -> Unit,
  autoDownloadEnabled: Boolean,
  onAutoDownloadEnabledChange: (Boolean) -> Unit,
  autoDownloadSubtitle: String,
) {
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
      onCheckedChange = onFilterEnabledChange,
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
            onMinMinutesChange(rounded, rounded.toString())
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
              onClick = { onMinMinutesChange(preset, preset.toString()) },
              label = { Text("${preset}m") },
            )
          }
        }

        OutlinedTextField(
          value = customMinutesInput,
          onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(3)
            val parsed = digits.toIntOrNull()?.takeIf { it > 0 }?.coerceIn(1, 600) ?: minMinutes
            onMinMinutesChange(parsed, digits)
          },
          label = { Text("Custom minimum (minutes)") },
          suffix = { Text("min") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth(),
        )

        if (!filterSummaryLine.isNullOrBlank()) {
          Text(
            text = filterSummaryLine,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary,
            fontWeight = FontWeight.Medium,
          )
        }
      }
    }
  }

  HorizontalDivider()

  // Section 2: Keep Offline Episodes on Device (Quantity or Days Old)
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
      text = "Automatically remove older offline files by quantity or age.",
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
          onClick = { onRetentionModeChange(mode) },
          selected = retentionMode == mode,
        ) {
          Text(label, maxLines = 1)
        }
      }
    }

    when (retentionMode) {
      OfflineRetentionMode.UNLIMITED -> {
        Text(
          text = "All downloaded episodes stay on your device until you delete them.",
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
                  onClick = { onRetentionCountChange(count, count.toString()) },
                  label = { Text("$count") },
                )
              }
            }

            OutlinedTextField(
              value = retentionCountInput,
              onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(3)
                val parsed = digits.toIntOrNull()?.takeIf { it > 0 }?.coerceIn(1, 200) ?: retentionMaxCount
                onRetentionCountChange(parsed, digits)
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
                  onClick = { onRetentionDaysChange(days, days.toString()) },
                  label = { Text("${days}d") },
                )
              }
            }

            OutlinedTextField(
              value = retentionDaysInput,
              onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(3)
                val parsed = digits.toIntOrNull()?.takeIf { it > 0 }?.coerceIn(1, 365) ?: retentionMaxDays
                onRetentionDaysChange(parsed, digits)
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
        text = autoDownloadSubtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(
      checked = autoDownloadEnabled,
      onCheckedChange = onAutoDownloadEnabledChange,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSettingsBottomSheet(
  currentSettings: GlobalPodcastSettings,
  totalPodcastCount: Int,
  customOverrideCount: Int,
  hasLinkedBackup: Boolean,
  autoBackupEnabled: Boolean,
  lastBackupTimeMs: Long,
  lastBackupError: String?,
  isBackupBusy: Boolean,
  onDismiss: () -> Unit,
  onSave: (settings: GlobalPodcastSettings, downloadMatchingNow: Boolean) -> Unit,
  onAutoBackupEnabledChange: (Boolean) -> Unit,
  onOpenStats: () -> Unit,
  onBackupToCloudNewFile: () -> Unit,
  onQuickSyncLinkedBackup: () -> Unit,
  onRestoreFromCloud: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var filterEnabled by remember(currentSettings) { mutableStateOf(currentSettings.downloadFilterEnabled) }
  var minMinutes by remember(currentSettings) {
    mutableIntStateOf(currentSettings.minDownloadDurationMinutes.coerceAtLeast(1))
  }
  var customMinutesInput by remember(currentSettings) {
    mutableStateOf(currentSettings.minDownloadDurationMinutes.coerceAtLeast(1).toString())
  }
  var retentionMode by remember(currentSettings) { mutableStateOf(currentSettings.retentionMode) }
  var retentionMaxCount by remember(currentSettings) {
    mutableIntStateOf(currentSettings.retentionMaxCount.coerceAtLeast(1))
  }
  var retentionCountInput by remember(currentSettings) {
    mutableStateOf(currentSettings.retentionMaxCount.coerceAtLeast(1).toString())
  }
  var retentionMaxDays by remember(currentSettings) {
    mutableIntStateOf(currentSettings.retentionMaxDays.coerceAtLeast(1))
  }
  var retentionDaysInput by remember(currentSettings) {
    mutableStateOf(currentSettings.retentionMaxDays.coerceAtLeast(1).toString())
  }
  var autoDownloadEnabled by remember(currentSettings) { mutableStateOf(currentSettings.autoDownloadEnabled) }

  val inheritedCount = (totalPodcastCount - customOverrideCount).coerceAtLeast(0)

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
            text = "Global Settings",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "Applies to all podcasts unless overridden on a podcast's settings page.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (totalPodcastCount > 0) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          val coverageText =
            if (customOverrideCount > 0) {
              "Applies to $inheritedCount of $totalPodcastCount podcasts ($customOverrideCount using custom per-podcast settings)"
            } else {
              "Applies to all $totalPodcastCount subscribed podcast${if (totalPodcastCount == 1) "" else "s"}"
            }
          Text(
            text = coverageText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      }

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
        filterSummaryLine = null,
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
        autoDownloadSubtitle = "Automatically download new matching episodes when refreshing podcasts",
      )

      val buildUpdated = {
        GlobalPodcastSettings(
          downloadFilterEnabled = filterEnabled,
          minDownloadDurationMinutes = minMinutes,
          autoDownloadEnabled = autoDownloadEnabled,
          retentionMode = retentionMode,
          retentionMaxCount = retentionMaxCount,
          retentionMaxDays = retentionMaxDays,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = { onSave(buildUpdated(), false) },
          modifier = Modifier.weight(1f),
        ) {
          Text("Save Global")
        }
        Button(
          onClick = { onSave(buildUpdated(), true) },
          modifier = Modifier.weight(1f),
        ) {
          Text("Save & Download")
        }
      }

      HorizontalDivider()

      // Cloud Backup & Restore (Google Drive / Cloud Storage)
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Default.CloudDone,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.secondary,
            )
            Text(
              text = "Cloud Backup & Restore (Google Drive)",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
          }
          Text(
            text =
              "Save global & per-podcast settings, subscriptions, stats, queue, and playback progress to Google Drive (or any cloud drive) so you can restore on a new phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (lastBackupTimeMs > 0L) {
            Text(
              text = "Last backed up: ${Formatters.formatDateTime(lastBackupTimeMs)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.secondary,
              fontWeight = FontWeight.Medium,
            )
          }

          if (!lastBackupError.isNullOrBlank()) {
            Text(
              text = lastBackupError,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.error,
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
              Text(
                text = "Auto-sync backup on changes",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text =
                  if (hasLinkedBackup) {
                    "Automatically updates your linked Drive file when you subscribe, change settings, or pause playback"
                  } else {
                    "Save a Drive backup once to enable automatic syncing on every change"
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = autoBackupEnabled,
              onCheckedChange = onAutoBackupEnabledChange,
            )
          }

          if (isBackupBusy) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
              Text(
                text = "Syncing backup...",
                style = MaterialTheme.typography.bodySmall,
              )
            }
          } else {
            if (hasLinkedBackup) {
              Button(
                onClick = onQuickSyncLinkedBackup,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Update Saved Cloud Backup Now")
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilledTonalButton(
                onClick = onBackupToCloudNewFile,
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (hasLinkedBackup) "Save New File" else "Save to Drive")
              }
              OutlinedButton(
                onClick = onRestoreFromCloud,
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Restore")
              }
            }
          }
        }
      }

      // Quick link to Listening Stats
      OutlinedButton(
        onClick = onOpenStats,
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
      ) {
        Icon(Icons.Default.BarChart, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("View Listening Statistics")
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListeningStatsBottomSheet(
  stats: GlobalListeningStats,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val maxPodcastMs = stats.perPodcast.maxOfOrNull { it.listeningTimeMs }?.coerceAtLeast(1L) ?: 1L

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
          imageVector = Icons.Default.BarChart,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column {
          Text(
            text = "Listening Statistics",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "Global totals and per-podcast breakdown",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // 2x2 Hero Stats Grid
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        StatSummaryCard(
          icon = Icons.Default.Headphones,
          label = "Total Played",
          value = Formatters.formatHoursDecimal(stats.totalListeningTimeMs),
          subtitle = Formatters.formatListeningDurationMs(stats.totalListeningTimeMs),
          modifier = Modifier.weight(1f),
        )
        StatSummaryCard(
          icon = Icons.Default.FastForward,
          label = "Saved Skipping",
          value = Formatters.formatListeningDurationMs(stats.totalTimeSavedSkippingMs),
          subtitle = "Forward skips",
          modifier = Modifier.weight(1f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        StatSummaryCard(
          icon = Icons.Default.Speed,
          label = "Saved by Speed",
          value = Formatters.formatListeningDurationMs(stats.totalTimeSavedSpeedMs),
          subtitle = "Above 1.0x speed",
          modifier = Modifier.weight(1f),
        )
        StatSummaryCard(
          icon = Icons.Default.TaskAlt,
          label = "Completed",
          value = "${stats.completedEpisodesCount}",
          subtitle = "Episodes finished",
          modifier = Modifier.weight(1f),
        )
      }

      HorizontalDivider()

      Text(
        text = "By Podcast",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
      )

      if (stats.perPodcast.isEmpty()) {
        Text(
          text = "Subscribe and listen to podcasts to see your per-podcast hours and skip savings here.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(bottom = 16.dp),
        )
      } else {
        Column(
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.padding(bottom = 16.dp),
        ) {
          stats.perPodcast.forEach { pod ->
            val fraction = (pod.listeningTimeMs.toFloat() / maxPodcastMs.toFloat()).coerceIn(0f, 1f)
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                PodcastArtwork(
                  imageUrl = pod.artworkUrl,
                  contentDescription = pod.title,
                  modifier = Modifier.size(48.dp),
                  cornerRadius = 10.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = pod.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  val details = buildList {
                    add("Played: ${Formatters.formatListeningDurationMs(pod.listeningTimeMs)}")
                    if (pod.timeSavedSkippingMs > 0L) {
                      add("Skipped: ${Formatters.formatListeningDurationMs(pod.timeSavedSkippingMs)}")
                    }
                  }
                  Text(
                    text = details.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (pod.listeningTimeMs > 0L) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                      progress = { fraction },
                      modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StatSummaryCard(
  icon: ImageVector,
  label: String,
  value: String,
  subtitle: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
          tint = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}

fun formatSettingsSummary(
  filterEnabled: Boolean,
  minMinutes: Int,
  retentionMode: OfflineRetentionMode,
  retentionMaxCount: Int,
  retentionMaxDays: Int,
  autoDownloadEnabled: Boolean,
): String {
  val parts = buildList {
    if (filterEnabled && minMinutes > 0) add("Length ≥ ${minMinutes}m") else add("All lengths")
    when (retentionMode) {
      OfflineRetentionMode.UNLIMITED -> add("Keep all offline")
      OfflineRetentionMode.BY_QUANTITY -> add("Keep $retentionMaxCount offline")
      OfflineRetentionMode.BY_DAYS_OLD -> add("Keep ${retentionMaxDays}d offline")
    }
    if (autoDownloadEnabled) add("Auto-download ON")
  }
  return parts.joinToString(" • ")
}
