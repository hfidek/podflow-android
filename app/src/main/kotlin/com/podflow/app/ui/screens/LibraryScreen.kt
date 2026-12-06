package com.podflow.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podflow.app.data.local.EpisodeEntity
import com.podflow.app.data.local.EpisodeWithPodcast
import com.podflow.app.data.local.PodcastEntity
import com.podflow.app.player.PlaybackUiState
import com.podflow.app.ui.components.EpisodeRow
import com.podflow.app.ui.components.FilterBadgePill
import com.podflow.app.ui.components.PodcastArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
  podcasts: List<PodcastEntity>,
  recentEpisodes: List<EpisodeWithPodcast>,
  playbackState: PlaybackUiState,
  isRefreshing: Boolean,
  onRefreshAll: () -> Unit,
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

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = {
        Text(
          text = "PodFlow",
          fontWeight = FontWeight.Bold,
        )
      },
      actions = {
        if (podcasts.isNotEmpty()) {
          IconButton(onClick = onRefreshAll, enabled = !isRefreshing) {
            if (isRefreshing) {
              CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
              Icon(imageVector = Icons.Default.Refresh, contentDescription = "Refresh feeds")
            }
          }
        }
      },
    )

    if (podcasts.isEmpty()) {
      EmptyLibraryState(onGoToDiscover = onGoToDiscover)
    } else {
      SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
      ) {
        val options = listOf("Shows (${podcasts.size})", "Latest Episodes")
        options.forEachIndexed { index, label ->
          SegmentedButton(
            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            onClick = { selectedSection = index },
            selected = selectedSection == index,
          ) {
            Text(label)
          }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      if (selectedSection == 0) {
        LazyVerticalGrid(
          columns = GridCells.Adaptive(minSize = 152.dp),
          contentPadding = PaddingValues(16.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          items(podcasts, key = { it.feedUrl }) { podcast ->
            PodcastGridCard(
              podcast = podcast,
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

@Composable
private fun PodcastGridCard(
  podcast: PodcastEntity,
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
      if (podcast.downloadFilterEnabled && podcast.minDownloadDurationMinutes > 0) {
        FilterBadgePill(
          minMinutes = podcast.minDownloadDurationMinutes,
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
private fun EmptyLibraryState(onGoToDiscover: () -> Unit) {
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
      text = "Your Podcast Library is Empty",
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text =
        "Search the iTunes directory or paste any RSS feed URL to subscribe. You can also set custom episode length filters for offline downloads per podcast.",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(24.dp))
    Button(onClick = onGoToDiscover) {
      Icon(imageVector = Icons.Default.Explore, contentDescription = null)
      Spacer(modifier = Modifier.size(8.dp))
      Text("Discover Podcasts")
    }
  }
}
