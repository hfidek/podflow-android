package com.podflow.app.data.remote

import com.podflow.app.data.model.ParsedEpisode
import com.podflow.app.data.model.ParsedPodcastFeed
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.xml.parsers.SAXParserFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

class RssFeedParser(
  private val client: OkHttpClient = NetworkClient.okHttpClient,
) {

  suspend fun fetchAndParse(feedUrl: String): Result<ParsedPodcastFeed> =
    withContext(Dispatchers.IO) {
      runCatching {
        val normalizedUrl = feedUrl.trim()
        require(normalizedUrl.startsWith("http://") || normalizedUrl.startsWith("https://")) {
          "Please enter a valid http:// or https:// RSS feed URL."
        }
        val request = Request.Builder().url(normalizedUrl).get().build()
        client.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            throw IOException("Failed to fetch RSS feed (HTTP ${response.code})")
          }
          val body = response.body ?: throw IOException("Empty RSS response")
          BufferedInputStream(body.byteStream(), 16 * 1024).use { stream ->
            parse(normalizedUrl, stream)
          }
        }
      }
    }

  fun parse(feedUrl: String, inputStream: InputStream): ParsedPodcastFeed {
    val factory =
      SAXParserFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
      }
    val handler = RssSaxHandler(feedUrl)
    factory.newSAXParser().parse(inputStream, handler)
    return handler.buildResult()
  }

  private class RssSaxHandler(private val feedUrl: String) : DefaultHandler() {
    private var inChannel = false
    private var inItem = false
    private var inImage = false

    private var channelTitle = ""
    private var channelAuthor = ""
    private var channelDescription = ""
    private var channelArtwork = ""

    private var itemGuid = ""
    private var itemTitle = ""
    private var itemDescription = ""
    private var itemContentEncoded = ""
    private var itemAudioUrl = ""
    private var itemArtwork = ""
    private var itemPubDate = ""
    private var itemDuration = ""

    private val textBuffer = StringBuilder()
    private val episodes = mutableListOf<ParsedEpisode>()

    override fun startElement(
      uri: String?,
      localName: String?,
      qName: String?,
      attributes: Attributes?,
    ) {
      textBuffer.setLength(0)
      val name = (localName?.takeIf { it.isNotBlank() } ?: qName.orEmpty()).lowercase(Locale.US)
      val fullName = qName.orEmpty().lowercase(Locale.US)

      when {
        name == "channel" -> inChannel = true
        name == "item" -> {
          inItem = true
          itemGuid = ""
          itemTitle = ""
          itemDescription = ""
          itemContentEncoded = ""
          itemAudioUrl = ""
          itemArtwork = ""
          itemPubDate = ""
          itemDuration = ""
        }
        fullName == "itunes:image" || (name == "image" && attributes?.getValue("href") != null) -> {
          val href = attributes?.getValue("href").orEmpty().trim()
          if (href.isNotEmpty()) {
            if (inItem) {
              if (itemArtwork.isEmpty()) itemArtwork = href
            } else if (inChannel) {
              if (channelArtwork.isEmpty()) channelArtwork = href
            }
          }
        }
        name == "image" && !inItem -> inImage = true
        name == "enclosure" && inItem -> {
          val url = attributes?.getValue("url").orEmpty().trim()
          val type = attributes?.getValue("type").orEmpty().lowercase(Locale.US)
          if (url.isNotEmpty() && (itemAudioUrl.isEmpty() || type.startsWith("audio/"))) {
            itemAudioUrl = url
          }
        }
      }
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
      textBuffer.append(ch, start, length)
    }

    override fun endElement(uri: String?, localName: String?, qName: String?) {
      val name = (localName?.takeIf { it.isNotBlank() } ?: qName.orEmpty()).lowercase(Locale.US)
      val fullName = qName.orEmpty().lowercase(Locale.US)
      val text = textBuffer.toString().trim()

      if (inItem) {
        when {
          name == "item" -> {
            if (itemAudioUrl.isNotBlank()) {
              val rawDesc = itemDescription.ifBlank { itemContentEncoded }
              episodes +=
                ParsedEpisode(
                  id = stableId(feedUrl, itemGuid.ifBlank { itemAudioUrl }),
                  title = itemTitle.ifBlank { "Untitled Episode" },
                  description = stripHtml(rawDesc),
                  audioUrl = itemAudioUrl,
                  artworkUrl = itemArtwork.ifBlank { channelArtwork },
                  publishedAt = parsePubDate(itemPubDate),
                  durationSeconds = parseDurationSeconds(itemDuration),
                )
            }
            inItem = false
          }
          name == "guid" -> itemGuid = text
          name == "title" -> if (itemTitle.isEmpty()) itemTitle = text
          name == "description" || fullName == "itunes:summary" -> {
            if (itemDescription.isEmpty()) itemDescription = text
          }
          fullName == "content:encoded" || name == "encoded" -> {
            if (itemContentEncoded.isEmpty()) itemContentEncoded = text
          }
          name == "pubdate" -> itemPubDate = text
          fullName == "itunes:duration" || name == "duration" -> itemDuration = text
        }
      } else if (inImage) {
        when (name) {
          "url" -> if (channelArtwork.isEmpty() && text.isNotEmpty()) channelArtwork = text
          "image" -> inImage = false
        }
      } else if (inChannel) {
        when {
          name == "title" -> if (channelTitle.isEmpty()) channelTitle = text
          fullName == "itunes:author" || name == "author" -> {
            if (channelAuthor.isEmpty()) channelAuthor = text
          }
          name == "description" || fullName == "itunes:summary" -> {
            if (channelDescription.isEmpty()) channelDescription = text
          }
          name == "channel" -> inChannel = false
        }
      }
      textBuffer.setLength(0)
    }

    fun buildResult(): ParsedPodcastFeed {
      val resolvedArtwork = channelArtwork
      val finalizedEpisodes =
        episodes
          .distinctBy { it.id }
          .map { ep ->
            if (ep.artworkUrl.isBlank()) ep.copy(artworkUrl = resolvedArtwork) else ep
          }
      return ParsedPodcastFeed(
        feedUrl = feedUrl,
        title = channelTitle.ifBlank { "Untitled Podcast" },
        author = channelAuthor.ifBlank { "Unknown Author" },
        description = stripHtml(channelDescription),
        artworkUrl = resolvedArtwork,
        episodes = finalizedEpisodes,
      )
    }
  }

  companion object {
    private val PUB_DATE_FORMATTERS: List<DateTimeFormatter> =
      listOf(
        DateTimeFormatter.RFC_1123_DATE_TIME,
        DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US),
        DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss Z", Locale.US),
        DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss z", Locale.US),
        DateTimeFormatter.ISO_OFFSET_DATE_TIME,
      )

    private val REGEX_BR = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val REGEX_CLOSE_P = Regex("</p>", RegexOption.IGNORE_CASE)
    private val REGEX_HTML_TAG = Regex("<[^>]*>")
    private val REGEX_MULTI_NEWLINE = Regex("\\n{3,}")

    fun parseDurationSeconds(raw: String?): Long {
      val value = raw?.trim().orEmpty()
      if (value.isEmpty()) return 0L
      value.toLongOrNull()?.let { return it.coerceAtLeast(0L) }
      val parts = value.split(":").mapNotNull { it.trim().toLongOrNull() }
      return when (parts.size) {
        3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
        2 -> parts[0] * 60L + parts[1]
        1 -> parts[0]
        else -> 0L
      }.coerceAtLeast(0L)
    }

    fun parsePubDate(raw: String?): Long {
      val value = raw?.trim().orEmpty()
      if (value.isEmpty()) return 0L
      for (formatter in PUB_DATE_FORMATTERS) {
        val parsed = runCatching { ZonedDateTime.parse(value, formatter).toInstant().toEpochMilli() }.getOrNull()
        if (parsed != null) return parsed
      }
      return 0L
    }

    fun stripHtml(html: String): String {
      if (html.isBlank()) return ""
      return html
        .replace(REGEX_BR, "\n")
        .replace(REGEX_CLOSE_P, "\n\n")
        .replace(REGEX_HTML_TAG, "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace(REGEX_MULTI_NEWLINE, "\n\n")
        .trim()
    }

    fun stableId(feedUrl: String, uniquePart: String): String {
      val digest = MessageDigest.getInstance("SHA-256")
      val bytes = digest.digest("$feedUrl|$uniquePart".toByteArray(Charsets.UTF_8))
      return bytes.take(16).joinToString("") { "%02x".format(it) }
    }
  }
}
