package com.podflow.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.podflow.app.R
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.QueueItemWithEpisode
import com.podflow.app.player.PlaybackPositionState
import com.podflow.app.player.PlaybackUiState
import com.podflow.app.ui.Formatters
import com.podflow.app.ui.components.PodcastArtwork
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
  playbackState: PlaybackUiState,
  positionFlow: StateFlow<PlaybackPositionState>,
  queueItems: List<QueueItemWithEpisode>,
  onPlayPauseCurrent: () -> Unit,
  onSkipToNext: () -> Unit,
  onPlayQueuedEpisode: (EpisodeEntity, String) -> Unit,
  onMoveUp: (Int) -> Unit,
  onMoveDown: (Int) -> Unit,
  onRemoveFromQueue: (String) -> Unit,
  onClearQueue: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text(stringResource(R.string.queue_title), fontWeight = FontWeight.Bold) },
      actions = {
        if (queueItems.isNotEmpty()) {
          TextButton(onClick = onClearQueue) {
            Text(stringResource(R.string.queue_clear))
          }
        }
      },
    )

    if (playbackState.currentEpisode == null && queueItems.isEmpty()) {
      Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.size(76.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.QueueMusic,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(38.dp),
            )
          }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
          text = stringResource(R.string.queue_empty_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = stringResource(R.string.queue_empty_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
      return
    }

    LazyColumn(
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      playbackState.currentEpisode?.let { current ->
        item(key = "now_playing_header") {
          Text(
            text = stringResource(R.string.queue_now_playing),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        item(key = "now_playing_card") {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              PodcastArtwork(
                imageUrl = current.artworkUrl,
                contentDescription = current.title,
                modifier = Modifier.size(56.dp),
                cornerRadius = 10.dp,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = current.title,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                val position by positionFlow.collectAsStateWithLifecycle()
                Text(
                  text =
                    "${playbackState.currentPodcastTitle} • ${Formatters.formatTimestampMs(position.positionMs)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (queueItems.isNotEmpty()) {
                IconButton(onClick = onSkipToNext) {
                  Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.cd_skip_next_queue))
                }
              }
              FilledIconButton(onClick = onPlayPauseCurrent, modifier = Modifier.size(40.dp)) {
                Icon(
                  imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                  contentDescription =
                    if (playbackState.isPlaying) stringResource(R.string.cd_pause)
                    else stringResource(R.string.cd_play),
                )
              }
            }
          }
        }
      }

      item(key = "up_next_header") {
        Text(
          text = stringResource(R.string.queue_up_next_count, queueItems.size),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 6.dp),
        )
      }

      if (queueItems.isEmpty()) {
        item(key = "up_next_empty") {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = stringResource(R.string.queue_up_next_empty),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(14.dp),
            )
          }
        }
      } else {
        itemsIndexed(queueItems, key = { _, item -> item.queueItem.episodeId }) { index, item ->
          val episode = item.episodeWithPodcast.episode
          val podcast = item.episodeWithPodcast.podcast
          QueueItemRow(
            episode = episode,
            podcastTitle = podcast.title,
            podcastArtwork = podcast.artworkUrl,
            canMoveUp = index > 0,
            canMoveDown = index < queueItems.lastIndex,
            onPlayClick = { onPlayQueuedEpisode(episode, podcast.title) },
            onMoveUp = { onMoveUp(index) },
            onMoveDown = { onMoveDown(index) },
            onRemove = { onRemoveFromQueue(episode.id) },
          )
        }
      }
    }
  }
}

@Composable
private fun QueueItemRow(
  episode: EpisodeEntity,
  podcastTitle: String,
  podcastArtwork: String,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  onPlayClick: () -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onRemove: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    modifier = Modifier.fillMaxWidth().clickable(onClick = onPlayClick),
  ) {
    Row(
      modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      PodcastArtwork(
        imageUrl = episode.artworkUrl.ifBlank { podcastArtwork },
        contentDescription = episode.title,
        modifier = Modifier.size(50.dp),
        cornerRadius = 10.dp,
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = podcastTitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = episode.title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = Formatters.formatDurationSeconds(episode.durationSeconds),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (episode.playbackPositionMs > 0L && !episode.isPlayed) {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = stringResource(R.string.queue_resume_at, Formatters.formatTimestampMs(episode.playbackPositionMs)),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }
        }
      }
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (canMoveUp) {
          IconButton(onClick = onMoveUp, modifier = Modifier.size(30.dp)) {
            Icon(
              imageVector = Icons.Default.ArrowUpward,
              contentDescription = stringResource(R.string.cd_move_up),
              modifier = Modifier.size(16.dp),
            )
          }
        }
        if (canMoveDown) {
          IconButton(onClick = onMoveDown, modifier = Modifier.size(30.dp)) {
            Icon(
              imageVector = Icons.Default.ArrowDownward,
              contentDescription = stringResource(R.string.cd_move_down),
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }
      IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
        Icon(
          imageVector = Icons.Default.Close,
          contentDescription = stringResource(R.string.cd_remove_from_queue),
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}
