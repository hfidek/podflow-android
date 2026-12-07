package com.podflow.app.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.podflow.app.R
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.EpisodeWithPodcast
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.data.model.DownloadStatus
import com.podflow.app.data.model.GlobalPodcastSettings
import com.podflow.app.player.PlaybackUiState
import com.podflow.app.ui.Formatters
import com.podflow.app.ui.components.EpisodeRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
  downloads: List<EpisodeWithPodcast>,
  globalSettings: GlobalPodcastSettings,
  playbackState: PlaybackUiState,
  onPlayEpisode: (EpisodeEntity, String) -> Unit,
  onPlayNextEpisode: (EpisodeEntity) -> Unit,
  onDownloadEpisode: (EpisodeEntity, PodcastEntity) -> Unit,
  onCancelDownload: (String) -> Unit,
  onDeleteDownload: (String) -> Unit,
  onTogglePlayed: (EpisodeEntity) -> Unit,
) {
  val completed = downloads.filter { it.episode.downloadStatus == DownloadStatus.DOWNLOADED }
  val totalBytes = completed.sumOf { it.episode.fileSizeBytes }

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text(stringResource(R.string.downloads_title), fontWeight = FontWeight.Bold) },
    )

    if (downloads.isEmpty()) {
      Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
          modifier = Modifier.size(76.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Default.DownloadForOffline,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.size(38.dp),
            )
          }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
          text = stringResource(R.string.downloads_empty_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = stringResource(R.string.downloads_empty_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
    } else {
      Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Default.CloudDone,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
          )
          Column {
            Text(
              text =
                if (completed.size == 1) stringResource(R.string.downloads_ready_single)
                else stringResource(R.string.downloads_ready_plural, completed.size),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (totalBytes > 0L) {
              Text(
                text = stringResource(R.string.downloads_storage_used, Formatters.formatFileSize(totalBytes)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
              )
            }
          }
        }
      }

      LazyColumn(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
      ) {
        items(downloads, key = { it.episode.id }) { item ->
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
