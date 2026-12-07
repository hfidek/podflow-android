package com.podflow.app.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podflow.app.R
import com.podflow.app.data.model.PodcastSearchResult
import com.podflow.app.ui.DiscoverPreviewState
import com.podflow.app.ui.DiscoverUiState
import com.podflow.app.ui.Formatters
import com.podflow.app.ui.components.PodcastArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
  state: DiscoverUiState,
  subscribedFeedUrls: Set<String>,
  onQueryChange: (String) -> Unit,
  onSearchSubmit: () -> Unit,
  onPodcastCardClick: (PodcastSearchResult) -> Unit,
  onDismissPreview: () -> Unit,
  onSubscribe: (PodcastSearchResult) -> Unit,
  onSubscribeRssUrl: (String) -> Unit,
  onOpenPodcast: (String) -> Unit,
) {
  var showRssDialog by remember { mutableStateOf(false) }

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text(stringResource(R.string.discover_title), fontWeight = FontWeight.Bold) },
      actions = {
        TextButton(onClick = { showRssDialog = true }) {
          Icon(imageVector = Icons.Default.RssFeed, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.discover_add_rss))
        }
      },
    )

    OutlinedTextField(
      value = state.query,
      onValueChange = onQueryChange,
      placeholder = { Text(stringResource(R.string.discover_search_placeholder)) },
      leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
      trailingIcon = {
        if (state.query.isNotEmpty()) {
          IconButton(onClick = { onQueryChange("") }) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear_search))
          }
        }
      },
      singleLine = true,
      shape = RoundedCornerShape(16.dp),
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )

    if (state.query.isNotBlank()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.End,
      ) {
        FilledTonalButton(onClick = onSearchSubmit, enabled = !state.isSearching) {
          if (state.isSearching) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(8.dp))
          }
          Text(stringResource(R.string.discover_search_button))
        }
      }
    } else {
      Spacer(modifier = Modifier.height(10.dp))
    }

    state.errorMessage?.let { error ->
      Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
      ) {
        Text(
          text = error,
          color = MaterialTheme.colorScheme.onErrorContainer,
          style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.padding(12.dp),
        )
      }
    }

    val displayedItems = if (state.query.isBlank() && state.results.isEmpty()) state.featured else state.results
    val sectionTitle =
      if (state.query.isBlank() && state.results.isEmpty()) stringResource(R.string.discover_popular_feeds)
      else stringResource(R.string.discover_search_results, state.results.size)

    LazyColumn(
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      item {
        Text(
          text = sectionTitle,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      itemsIndexed(displayedItems, key = { index, item -> "${item.feedUrl}#$index" }) { _, podcast ->
        val isSubscribed = podcast.feedUrl in subscribedFeedUrls
        val isSubscribing = podcast.feedUrl in state.subscribingFeedUrls
        DiscoverPodcastRow(
          podcast = podcast,
          isSubscribed = isSubscribed,
          isSubscribing = isSubscribing,
          onCardClick = { onPodcastCardClick(podcast) },
          onSubscribeClick = { onSubscribe(podcast) },
          onOpenClick = { onOpenPodcast(podcast.feedUrl) },
        )
      }
    }
  }

  state.preview?.let { previewState ->
    val isSubscribed = previewState.podcast.feedUrl in subscribedFeedUrls
    val isSubscribing = previewState.podcast.feedUrl in state.subscribingFeedUrls
    DiscoverPodcastPreviewSheet(
      previewState = previewState,
      isSubscribed = isSubscribed,
      isSubscribing = isSubscribing,
      onDismiss = onDismissPreview,
      onFollowClick = { onSubscribe(previewState.podcast) },
      onOpenClick = {
        onDismissPreview()
        onOpenPodcast(previewState.podcast.feedUrl)
      },
    )
  }

  if (showRssDialog) {
    AddRssFeedDialog(
      onDismiss = { showRssDialog = false },
      onAdd = { url ->
        showRssDialog = false
        onSubscribeRssUrl(url)
      },
    )
  }
}

@Composable
private fun DiscoverPodcastRow(
  podcast: PodcastSearchResult,
  isSubscribed: Boolean,
  isSubscribing: Boolean,
  onCardClick: () -> Unit,
  onSubscribeClick: () -> Unit,
  onOpenClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    modifier = Modifier.fillMaxWidth().clickable(onClick = onCardClick),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      PodcastArtwork(
        imageUrl = podcast.artworkUrl,
        contentDescription = podcast.title,
        modifier = Modifier.size(60.dp),
        cornerRadius = 12.dp,
      )
      Column(modifier = Modifier.weight(1f)) {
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
        if (podcast.genre.isNotBlank()) {
          Text(
            text = podcast.genre,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
      when {
        isSubscribing -> {
          CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
        }
        isSubscribed -> {
          OutlinedButton(onClick = onOpenClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.discover_open))
          }
        }
        else -> {
          FilledTonalButton(
            onClick = onSubscribeClick,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.discover_follow))
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscoverPodcastPreviewSheet(
  previewState: DiscoverPreviewState,
  isSubscribed: Boolean,
  isSubscribing: Boolean,
  onDismiss: () -> Unit,
  onFollowClick: () -> Unit,
  onOpenClick: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val podcast = previewState.podcast
  val feed = previewState.parsedFeed
  val artworkUrl = feed?.artworkUrl?.takeIf { it.isNotBlank() } ?: podcast.artworkUrl

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PodcastArtwork(
          imageUrl = artworkUrl,
          contentDescription = podcast.title,
          modifier = Modifier.size(88.dp),
          cornerRadius = 16.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = feed?.title?.takeIf { it.isNotBlank() } ?: podcast.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = feed?.author?.takeIf { it.isNotBlank() } ?: podcast.author,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val episodeCount = feed?.episodes?.size ?: podcast.episodeCount
          val episodesMeta =
            if (episodeCount > 0) stringResource(R.string.discover_episodes_count, episodeCount) else null
          val metaParts = buildList {
            if (podcast.genre.isNotBlank()) add(podcast.genre)
            if (episodesMeta != null) add(episodesMeta)
          }
          if (metaParts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = metaParts.joinToString(" • "),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (isSubscribed) {
        Button(onClick = onOpenClick, modifier = Modifier.fillMaxWidth()) {
          Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(stringResource(R.string.discover_open_in_library))
        }
      } else {
        Button(
          onClick = onFollowClick,
          enabled = !isSubscribing,
          modifier = Modifier.fillMaxWidth(),
        ) {
          if (isSubscribing) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.discover_subscribing))
          } else {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.discover_follow_podcast))
          }
        }
      }

      HorizontalDivider()

      Text(
        text = stringResource(R.string.discover_about_podcast),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
      )

      when {
        previewState.isLoading -> {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(vertical = 8.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
              text = stringResource(R.string.discover_loading_details),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        previewState.errorMessage != null -> {
          Text(
            text = previewState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
        feed != null && feed.description.isNotBlank() -> {
          Text(
            text = feed.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        else -> {
          Text(
            text = stringResource(R.string.discover_no_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (feed != null && feed.episodes.isNotEmpty()) {
        HorizontalDivider()
        Text(
          text = stringResource(R.string.discover_recent_episodes),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          feed.episodes.take(5).forEach { ep ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(10.dp)) {
                Text(
                  text = ep.title,
                  style = MaterialTheme.typography.bodySmall,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val info = buildList {
                  val date = Formatters.formatDate(ep.publishedAt)
                  if (date.isNotEmpty()) add(date)
                  if (ep.durationSeconds > 0L) add(Formatters.formatDurationSeconds(ep.durationSeconds))
                }
                if (info.isNotEmpty()) {
                  Text(
                    text = info.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }
}

@Composable
private fun AddRssFeedDialog(
  onDismiss: () -> Unit,
  onAdd: (String) -> Unit,
) {
  var feedUrl by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Default.RssFeed, contentDescription = null) },
    title = { Text(stringResource(R.string.rss_dialog_title)) },
    text = {
      Column {
        Text(
          text = stringResource(R.string.rss_dialog_message),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = feedUrl,
          onValueChange = { feedUrl = it },
          label = { Text(stringResource(R.string.rss_dialog_label)) },
          placeholder = { Text(stringResource(R.string.rss_dialog_placeholder)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onAdd(feedUrl.trim()) },
        enabled = feedUrl.trim().startsWith("http://") || feedUrl.trim().startsWith("https://"),
      ) {
        Text(stringResource(R.string.rss_dialog_subscribe))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
    },
  )
}
