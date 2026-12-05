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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.podflow.app.data.model.PodcastSearchResult
import com.podflow.app.ui.DiscoverUiState
import com.podflow.app.ui.components.PodcastArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
  state: DiscoverUiState,
  subscribedFeedUrls: Set<String>,
  onQueryChange: (String) -> Unit,
  onSearchSubmit: () -> Unit,
  onSubscribe: (PodcastSearchResult) -> Unit,
  onSubscribeRssUrl: (String) -> Unit,
  onOpenPodcast: (String) -> Unit,
) {
  var showRssDialog by remember { mutableStateOf(false) }

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text("Discover", fontWeight = FontWeight.Bold) },
      actions = {
        TextButton(onClick = { showRssDialog = true }) {
          Icon(imageVector = Icons.Default.RssFeed, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Add RSS")
        }
      },
    )

    OutlinedTextField(
      value = state.query,
      onValueChange = onQueryChange,
      placeholder = { Text("Search podcasts on iTunes...") },
      leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
      trailingIcon = {
        if (state.query.isNotEmpty()) {
          IconButton(onClick = { onQueryChange("") }) {
            Icon(Icons.Default.Close, contentDescription = "Clear search")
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
          Text("Search")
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
      if (state.query.isBlank() && state.results.isEmpty()) "Popular Starter Feeds"
      else "Search Results (${state.results.size})"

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
      items(displayedItems, key = { it.feedUrl }) { podcast ->
        val isSubscribed = podcast.feedUrl in subscribedFeedUrls
        val isSubscribing = podcast.feedUrl in state.subscribingFeedUrls
        DiscoverPodcastRow(
          podcast = podcast,
          isSubscribed = isSubscribed,
          isSubscribing = isSubscribing,
          onSubscribeClick = { onSubscribe(podcast) },
          onOpenClick = { onOpenPodcast(podcast.feedUrl) },
        )
      }
    }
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
  onSubscribeClick: () -> Unit,
  onOpenClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    modifier = Modifier.fillMaxWidth().clickable(enabled = isSubscribed, onClick = onOpenClick),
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
            Text("Open")
          }
        }
        else -> {
          FilledTonalButton(
            onClick = onSubscribeClick,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Follow")
          }
        }
      }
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
    title = { Text("Add Podcast by RSS URL") },
    text = {
      Column {
        Text(
          text = "Paste a direct podcast RSS feed URL to subscribe and fetch its episodes.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = feedUrl,
          onValueChange = { feedUrl = it },
          label = { Text("RSS Feed URL") },
          placeholder = { Text("https://example.com/feed.xml") },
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
        Text("Subscribe")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
