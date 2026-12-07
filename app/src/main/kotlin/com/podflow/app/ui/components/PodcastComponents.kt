package com.podflow.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.podflow.app.R
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.local.QueueItemWithEpisode
import com.podflow.app.data.model.DownloadFilterPolicy
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.data.model.PodcastSettingsResolver
import com.podflow.app.player.PlaybackController
import com.podflow.app.player.PlaybackPositionState
import com.podflow.app.player.PlaybackUiState
import com.podflow.app.ui.Formatters
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Composable
fun PodcastArtwork(
  imageUrl: String,
  contentDescription: String,
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 12.dp,
) {
  val shape = RoundedCornerShape(cornerRadius)
  Box(
    modifier =
      modifier
        .clip(shape)
        .background(
          Brush.linearGradient(
            listOf(
              MaterialTheme.colorScheme.primaryContainer,
              MaterialTheme.colorScheme.secondaryContainer,
            )
          )
        ),
    contentAlignment = Alignment.Center,
  ) {
    if (imageUrl.isNotBlank()) {
      var showFallbackIcon by remember(imageUrl) { mutableStateOf(true) }
      if (showFallbackIcon) {
        Icon(
          imageVector = Icons.Default.Podcasts,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f),
          modifier = Modifier.size(28.dp),
        )
      }
      AsyncImage(
        model = imageUrl,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
        onSuccess = { showFallbackIcon = false },
        onError = { showFallbackIcon = true },
      )
    } else {
      Icon(
        imageVector = Icons.Default.Podcasts,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
        modifier = Modifier.size(32.dp),
      )
    }
  }
}

@Composable
fun EpisodeRow(
  episode: EpisodeEntity,
  podcast: PodcastEntity,
  globalSettings: GlobalPodcastSettings? = null,
  isCurrentlyPlaying: Boolean,
  isCurrentEpisode: Boolean,
  showPodcastName: Boolean = false,
  onPlayClick: () -> Unit,
  onPlayNextClick: (() -> Unit)? = null,
  onDownloadClick: () -> Unit,
  onCancelDownloadClick: () -> Unit,
  onDeleteDownloadClick: () -> Unit,
  onTogglePlayedClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (onPlayNextClick != null && !isCurrentEpisode) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val offsetX = remember(episode.id) { Animatable(0f) }
    var rowWidthPx by remember(episode.id) { mutableFloatStateOf(0f) }
    var crossedThresholdInDrag by remember(episode.id) { mutableStateOf(false) }

    val thresholdPx = rowWidthPx * 0.50f
    val isReadyToQueue = thresholdPx > 0f && offsetX.value >= thresholdPx

    Box(
      modifier =
        modifier
          .fillMaxWidth()
          .onSizeChanged { rowWidthPx = it.width.toFloat() }
          .clip(RoundedCornerShape(14.dp)),
    ) {
      // Background revealed as the user pulls the episode row to the right
      if (offsetX.value > 1f) {
        Surface(
          color =
            if (isReadyToQueue) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.matchParentSize(),
        ) {
          Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.QueueMusic,
              contentDescription = stringResource(R.string.episode_play_next),
              tint =
                if (isReadyToQueue) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text =
                if (isReadyToQueue) stringResource(R.string.episode_release_play_next)
                else stringResource(R.string.episode_slide_play_next),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = if (isReadyToQueue) FontWeight.Bold else FontWeight.Medium,
              color =
                if (isReadyToQueue) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
            .pointerInput(episode.id, onPlayNextClick) {
              detectHorizontalDragGestures(
                onDragStart = { crossedThresholdInDrag = false },
                onHorizontalDrag = { change, dragAmount ->
                  val maxDrag = (rowWidthPx * 0.68f).coerceAtLeast(1f)
                  val current = offsetX.value
                  val target = (current + dragAmount).coerceIn(0f, maxDrag)
                  if (current > 0f || dragAmount > 0f) {
                    change.consume()
                    val threshold = rowWidthPx * 0.50f
                    if (threshold > 0f && !crossedThresholdInDrag && target >= threshold) {
                      crossedThresholdInDrag = true
                      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    } else if (threshold > 0f && crossedThresholdInDrag && target < threshold) {
                      crossedThresholdInDrag = false
                    }
                    scope.launch { offsetX.snapTo(target) }
                  }
                },
                onDragEnd = {
                  val threshold = rowWidthPx * 0.50f
                  val shouldQueue = threshold > 0f && offsetX.value >= threshold
                  crossedThresholdInDrag = false
                  if (shouldQueue) {
                    onPlayNextClick()
                  }
                  scope.launch {
                    offsetX.animateTo(
                      targetValue = 0f,
                      animationSpec =
                        spring(
                          dampingRatio = Spring.DampingRatioMediumBouncy,
                          stiffness = Spring.StiffnessMedium,
                        ),
                    )
                  }
                },
                onDragCancel = {
                  crossedThresholdInDrag = false
                  scope.launch {
                    offsetX.animateTo(
                      targetValue = 0f,
                      animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    )
                  }
                },
              )
            },
      ) {
        EpisodeRowContent(
          episode = episode,
          podcast = podcast,
          globalSettings = globalSettings,
          isCurrentlyPlaying = isCurrentlyPlaying,
          isCurrentEpisode = isCurrentEpisode,
          showPodcastName = showPodcastName,
          onPlayClick = onPlayClick,
          onPlayNextClick = onPlayNextClick,
          onDownloadClick = onDownloadClick,
          onCancelDownloadClick = onCancelDownloadClick,
          onDeleteDownloadClick = onDeleteDownloadClick,
          onTogglePlayedClick = onTogglePlayedClick,
        )
      }
    }
  } else {
    EpisodeRowContent(
      episode = episode,
      podcast = podcast,
      globalSettings = globalSettings,
      isCurrentlyPlaying = isCurrentlyPlaying,
      isCurrentEpisode = isCurrentEpisode,
      showPodcastName = showPodcastName,
      onPlayClick = onPlayClick,
      onPlayNextClick = onPlayNextClick,
      onDownloadClick = onDownloadClick,
      onCancelDownloadClick = onCancelDownloadClick,
      onDeleteDownloadClick = onDeleteDownloadClick,
      onTogglePlayedClick = onTogglePlayedClick,
      modifier = modifier,
    )
  }
}

@Composable
private fun EpisodeRowContent(
  episode: EpisodeEntity,
  podcast: PodcastEntity,
  globalSettings: GlobalPodcastSettings?,
  isCurrentlyPlaying: Boolean,
  isCurrentEpisode: Boolean,
  showPodcastName: Boolean,
  onPlayClick: () -> Unit,
  onPlayNextClick: (() -> Unit)?,
  onDownloadClick: () -> Unit,
  onCancelDownloadClick: () -> Unit,
  onDeleteDownloadClick: () -> Unit,
  onTogglePlayedClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var expanded by remember(episode.id) { mutableStateOf(false) }
  val filterEligibility =
    if (globalSettings != null) {
      val effective = PodcastSettingsResolver.resolve(podcast, globalSettings)
      DownloadFilterPolicy.evaluate(
        episodeDurationSeconds = episode.durationSeconds,
        filterEnabled = effective.downloadFilterEnabled,
        minDurationMinutes = effective.minDownloadDurationMinutes,
      )
    } else {
      DownloadFilterPolicy.evaluate(
        episodeDurationSeconds = episode.durationSeconds,
        filterEnabled = podcast.downloadFilterEnabled,
        minDurationMinutes = podcast.minDownloadDurationMinutes,
      )
    }
  val durationMs = episode.durationSeconds * 1000L
  val progressFraction =
    if (durationMs > 0L && episode.playbackPositionMs > 0L) {
      (episode.playbackPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

  Surface(
    modifier = modifier.fillMaxWidth().clickable { expanded = !expanded },
    color =
      if (isCurrentEpisode) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
      } else {
        MaterialTheme.colorScheme.surface
      },
    shape = RoundedCornerShape(14.dp),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (showPodcastName) {
          PodcastArtwork(
            imageUrl = episode.artworkUrl.ifBlank { podcast.artworkUrl },
            contentDescription = episode.title,
            modifier = Modifier.size(54.dp),
            cornerRadius = 10.dp,
          )
        }

        Column(modifier = Modifier.weight(1f)) {
          if (showPodcastName) {
            Text(
              text = podcast.title,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text = episode.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = if (expanded) 4 else 2,
            overflow = TextOverflow.Ellipsis,
            color =
              if (episode.isPlayed) {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
              } else {
                MaterialTheme.colorScheme.onSurface
              },
          )
          Spacer(modifier = Modifier.height(4.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val dateText = Formatters.formatDate(episode.publishedAt)
            if (dateText.isNotEmpty()) {
              Text(
                text = dateText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = Formatters.formatDurationSeconds(episode.durationSeconds),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (episode.isPlayed) {
              Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = stringResource(R.string.cd_played),
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(14.dp),
              )
            }
          }
        }

        // Download action button
        EpisodeDownloadAction(
          episode = episode,
          isFilteredOut = filterEligibility != DownloadFilterPolicy.Eligibility.ELIGIBLE,
          onDownloadClick = onDownloadClick,
          onCancelDownloadClick = onCancelDownloadClick,
          onDeleteDownloadClick = onDeleteDownloadClick,
        )

        // Play / Pause button
        FilledIconButton(
          onClick = onPlayClick,
          modifier = Modifier.size(40.dp),
          colors =
            IconButtonDefaults.filledIconButtonColors(
              containerColor =
                if (isCurrentEpisode) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.primaryContainer,
              contentColor =
                if (isCurrentEpisode) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        ) {
          Icon(
            imageVector = if (isCurrentlyPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription =
              if (isCurrentlyPlaying) stringResource(R.string.cd_pause)
              else stringResource(R.string.cd_play),
          )
        }
      }

      if (progressFraction > 0.01f && !episode.isPlayed) {
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
          progress = { progressFraction },
          modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
        )
      }

      if (episode.downloadStatus == DownloadStatus.DOWNLOADING) {
        Spacer(modifier = Modifier.height(6.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          LinearProgressIndicator(
            progress = { (episode.downloadProgress / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)),
            color = MaterialTheme.colorScheme.secondary,
          )
          Text(
            text = "${episode.downloadProgress}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
          )
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(modifier = Modifier.padding(top = 10.dp)) {
          if (episode.description.isNotBlank()) {
            Text(
              text = episode.description,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 8,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(8.dp))
          }
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (onPlayNextClick != null && !isCurrentEpisode) {
              TextButton(onClick = onPlayNextClick) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.episode_play_next))
              }
            }
            TextButton(onClick = onTogglePlayedClick) {
              Text(
                if (episode.isPlayed) stringResource(R.string.episode_mark_unplayed)
                else stringResource(R.string.episode_mark_played)
              )
            }
            if (episode.downloadStatus == DownloadStatus.DOWNLOADED) {
              TextButton(onClick = onDeleteDownloadClick) {
                Icon(
                  imageVector = Icons.Default.DeleteOutline,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.episode_remove_size, Formatters.formatFileSize(episode.fileSizeBytes)))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EpisodeDownloadAction(
  episode: EpisodeEntity,
  isFilteredOut: Boolean,
  onDownloadClick: () -> Unit,
  onCancelDownloadClick: () -> Unit,
  onDeleteDownloadClick: () -> Unit,
) {
  when (episode.downloadStatus) {
    DownloadStatus.DOWNLOADED -> {
      IconButton(onClick = onDeleteDownloadClick) {
        Icon(
          imageVector = Icons.Default.DownloadDone,
          contentDescription = stringResource(R.string.cd_downloaded_offline),
          tint = MaterialTheme.colorScheme.secondary,
        )
      }
    }
    DownloadStatus.DOWNLOADING,
    DownloadStatus.QUEUED -> {
      Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp)) {
        CircularProgressIndicator(
          modifier = Modifier.size(28.dp),
          strokeWidth = 2.5.dp,
        )
        IconButton(onClick = onCancelDownloadClick, modifier = Modifier.size(28.dp)) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = stringResource(R.string.cd_cancel_download),
            modifier = Modifier.size(14.dp),
          )
        }
      }
    }
    DownloadStatus.FAILED -> {
      IconButton(onClick = onDownloadClick) {
        Icon(
          imageVector = Icons.Default.ErrorOutline,
          contentDescription = stringResource(R.string.cd_retry_download),
          tint = MaterialTheme.colorScheme.error,
        )
      }
    }
    DownloadStatus.NOT_DOWNLOADED -> {
      IconButton(onClick = onDownloadClick) {
        Icon(
          imageVector = Icons.Default.Download,
          contentDescription = stringResource(R.string.cd_download_episode),
          tint =
            if (isFilteredOut) {
              MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
      }
    }
  }
}

@Composable
fun MiniPlayerBar(
  state: PlaybackUiState,
  positionFlow: StateFlow<PlaybackPositionState>,
  onExpandClick: () -> Unit,
  onPlayPauseClick: () -> Unit,
  onSkipForwardClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val episode = state.currentEpisode ?: return
  val position by positionFlow.collectAsStateWithLifecycle()
  val progress =
    if (position.durationMs > 0L) {
      (position.positionMs.toFloat() / position.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

  Surface(
    modifier = modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    tonalElevation = 6.dp,
    shadowElevation = 4.dp,
  ) {
    Column(modifier = Modifier.clickable(onClick = onExpandClick)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        PodcastArtwork(
          imageUrl = episode.artworkUrl,
          contentDescription = episode.title,
          modifier = Modifier.size(44.dp),
          cornerRadius = 8.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = episode.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = state.currentPodcastTitle,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (state.isPlayingOffline) {
              Icon(
                imageVector = Icons.Default.CloudDone,
                contentDescription = stringResource(R.string.cd_playing_offline),
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(13.dp),
              )
            }
          }
        }
        IconButton(onClick = onSkipForwardClick) {
          Icon(imageVector = Icons.Default.Forward30, contentDescription = stringResource(R.string.cd_skip_forward_30))
        }
        FilledIconButton(onClick = onPlayPauseClick, modifier = Modifier.size(40.dp)) {
          if (state.isBuffering) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          } else {
            Icon(
              imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
              contentDescription =
                if (state.isPlaying) stringResource(R.string.cd_pause)
                else stringResource(R.string.cd_play),
            )
          }
        }
      }
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(3.dp),
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NowPlayingSheet(
  state: PlaybackUiState,
  positionFlow: StateFlow<PlaybackPositionState>,
  upNextItems: List<QueueItemWithEpisode>,
  onDismiss: () -> Unit,
  onPlayPauseClick: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSkipBackward: () -> Unit,
  onSkipForward: () -> Unit,
  onSkipToNext: () -> Unit,
  onPlayQueuedEpisode: (EpisodeEntity, String) -> Unit,
  onSpeedSelected: (Float) -> Unit,
) {
  val episode = state.currentEpisode ?: return
  val position by positionFlow.collectAsStateWithLifecycle()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var isDragging by remember { mutableStateOf(false) }
  var dragPositionMs by remember { mutableFloatStateOf(position.positionMs.toFloat()) }

  val displayPositionMs = if (isDragging) dragPositionMs.toLong() else position.positionMs
  val safeDurationMs = position.durationMs.coerceAtLeast(1L)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .navigationBarsPadding()
          .padding(horizontal = 24.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // Source badge
      Surface(
        color =
          if (state.isPlayingOffline) MaterialTheme.colorScheme.secondaryContainer
          else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = if (state.isPlayingOffline) Icons.Default.CloudDone else Icons.Default.Wifi,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint =
              if (state.isPlayingOffline) MaterialTheme.colorScheme.onSecondaryContainer
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text =
              if (state.isPlayingOffline) stringResource(R.string.player_source_offline)
              else stringResource(R.string.player_source_streaming),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
          )
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      PodcastArtwork(
        imageUrl = episode.artworkUrl,
        contentDescription = episode.title,
        modifier = Modifier.fillMaxWidth(0.68f).aspectRatio(1f),
        cornerRadius = 22.dp,
      )

      Spacer(modifier = Modifier.height(20.dp))

      Text(
        text = episode.title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = state.currentPodcastTitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      state.errorMessage?.let { err ->
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = err,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }

      Spacer(modifier = Modifier.height(20.dp))

      Slider(
        value = displayPositionMs.toFloat().coerceIn(0f, safeDurationMs.toFloat()),
        onValueChange = {
          isDragging = true
          dragPositionMs = it
        },
        onValueChangeFinished = {
          isDragging = false
          onSeekTo(dragPositionMs.toLong())
        },
        valueRange = 0f..safeDurationMs.toFloat(),
        modifier = Modifier.fillMaxWidth(),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = Formatters.formatTimestampMs(displayPositionMs),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val remaining = (position.durationMs - displayPositionMs).coerceAtLeast(0L)
        Text(
          text = "-${Formatters.formatTimestampMs(remaining)}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Spacer(modifier = Modifier.height(16.dp))

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        IconButton(onClick = onSkipBackward, modifier = Modifier.size(52.dp)) {
          Icon(
            imageVector = Icons.Default.Replay10,
            contentDescription = stringResource(R.string.cd_skip_back_15),
            modifier = Modifier.size(34.dp),
          )
        }

        FilledIconButton(
          onClick = onPlayPauseClick,
          modifier = Modifier.size(72.dp),
          shape = CircleShape,
        ) {
          if (state.isBuffering) {
            CircularProgressIndicator(
              modifier = Modifier.size(30.dp),
              color = MaterialTheme.colorScheme.onPrimary,
              strokeWidth = 3.dp,
            )
          } else {
            Icon(
              imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
              contentDescription =
                if (state.isPlaying) stringResource(R.string.cd_pause)
                else stringResource(R.string.cd_play),
              modifier = Modifier.size(38.dp),
            )
          }
        }

        IconButton(onClick = onSkipForward, modifier = Modifier.size(52.dp)) {
          Icon(
            imageVector = Icons.Default.Forward30,
            contentDescription = stringResource(R.string.cd_skip_forward_30),
            modifier = Modifier.size(34.dp),
          )
        }

        if (upNextItems.isNotEmpty()) {
          IconButton(onClick = onSkipToNext, modifier = Modifier.size(48.dp)) {
            Icon(
              imageVector = Icons.Default.SkipNext,
              contentDescription = stringResource(R.string.cd_skip_next_queue),
              modifier = Modifier.size(30.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(20.dp))

      Text(
        text = stringResource(R.string.player_playback_speed),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(8.dp))
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        PlaybackController.SUPPORTED_SPEEDS.forEach { speed ->
          val selected = kotlin.math.abs(state.playbackSpeed - speed) < 0.05f
          FilterChip(
            selected = selected,
            onClick = { onSpeedSelected(speed) },
            label = { Text(Formatters.formatSpeed(speed)) },
          )
        }
      }

      if (upNextItems.isNotEmpty()) {
        Spacer(modifier = Modifier.height(18.dp))
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                  tint = MaterialTheme.colorScheme.secondary,
                )
                Text(
                  text = stringResource(R.string.queue_up_next_count, upNextItems.size),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              TextButton(onClick = onSkipToNext) {
                Text(stringResource(R.string.player_play_next_now))
              }
            }

            upNextItems.take(3).forEach { queued ->
              val ep = queued.episodeWithPodcast.episode
              val pod = queued.episodeWithPodcast.podcast
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onPlayQueuedEpisode(ep, pod.title) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                PodcastArtwork(
                  imageUrl = ep.artworkUrl.ifBlank { pod.artworkUrl },
                  contentDescription = ep.title,
                  modifier = Modifier.size(38.dp),
                  cornerRadius = 8.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = ep.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  val subtitle =
                    if (ep.playbackPositionMs > 0L && !ep.isPlayed) {
                      stringResource(
                        R.string.player_resumes_at,
                        pod.title,
                        Formatters.formatTimestampMs(ep.playbackPositionMs),
                      )
                    } else {
                      pod.title
                    }
                  Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }

      if (episode.description.isNotBlank()) {
        Spacer(modifier = Modifier.height(18.dp))
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Text(
              text = stringResource(R.string.player_show_notes),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = episode.description,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}

@Composable
fun FilterBadgePill(minMinutes: Int, modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier,
    color = MaterialTheme.colorScheme.secondaryContainer,
    shape = RoundedCornerShape(8.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Icon(
        imageVector = Icons.Default.FilterAlt,
        contentDescription = null,
        modifier = Modifier.size(12.dp),
        tint = MaterialTheme.colorScheme.onSecondaryContainer,
      )
      Text(
        text = "≥ ${minMinutes}m",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
      )
    }
  }
}
