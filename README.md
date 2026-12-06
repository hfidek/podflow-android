# PodFlow — Android Podcast App

A native Android podcast player built with **Kotlin**, **Jetpack Compose**, **Media3 (ExoPlayer)**, **Room**, and **WorkManager**.

## Features
- **Podcast Discovery & RSS Feeds**: Search podcasts via the iTunes Search API, browse curated starter feeds with live artwork, tap any podcast to preview its full description & recent episodes, or subscribe directly via any RSS feed URL.
- **Background Playback & Lock-Screen Controls**: Media3 `MediaSessionService` + `ExoPlayer` with persistent mini-player, full-screen Now Playing sheet, playback speed (`0.75x`–`2.0x`), skip `-15s` / `+30s`, and automatic saved playback progress.
- **Offline Episode Downloads & Pull-to-Refresh**: Background WorkManager downloads with live progress, cancellation, storage tracking, automatic offline file playback, and pull-down-to-refresh gestures on both Library (all podcasts) and Podcast Detail (single podcast).
- **Global & Per-Podcast Settings (v2.0 / v4.0)**:
  - Top-right **cog wheel** on the main Library screen configures **Global Settings** (episode length filter, offline retention by quantity or days old, and auto-download on refresh) applied to every podcast by default.
  - Top-right **cog wheel** on any podcast detail screen lets you toggle **"Custom settings for this podcast"** to override global settings for that specific show.
- **Up Next Queue & 50% Slide-Right Play Next (v3.0 / v3.1)**:
  - Switching episodes automatically saves your exact timestamp and queues your interrupted episode at the front of **Up Next** so playback returns right where you left off when the new episode finishes.
  - Pull right at least 50% and release on any episode (with haptic confirmation) to add it to **Play Next**.
- **Multi-Size Home Screen Widgets (v4.0)**:
  - **PodFlow Mini (Compact `2×1`)** and **PodFlow Player (`4×2`)** widgets — both freely resizable across Compact, Medium (`4×1`), and Large (`4×2+`) layouts with live rounded artwork, Play/Pause, `-15s`/`+30s`, Skip Next, and playback progress bar.
- **Listening Statistics (v4.0)**:
  - Tracks total hours played globally and per podcast, time saved by forward skipping, time saved by playback speed, and completed episode count (preserving lifetime totals even after unsubscribing).
- **Cloud Backup & Restore (v4.0)**:
  - Save and restore a complete JSON backup (Global Settings, per-podcast custom overrides, subscriptions, listening stats, playback progress, and Up Next queue) directly to **Google Drive** or any Android cloud storage provider, with one-tap re-sync and Android Auto Backup rules.

## Releases / Git Tags
- `v1.0` — Initial PodFlow Android podcast app with iTunes search, RSS feeds, Media3 player, offline downloads, and inline per-podcast length filter.
- `v2.0` — Top-right cog Settings sub-menu, hidden filtered-out episodes, per-podcast offline retention (by quantity or days old), and Room v1→v2 database migration.
- `v3.0` — Persistent Up Next queue with automatic resume on episode switch, slide-right Play Next gesture, Queue tab, Now Playing Up Next preview, and Room v2→v3 database migration.
- `v3.1` — Discover starter cover art + clickable podcast description preview sheet, pull-down-to-refresh gestures, Room `@Upsert` fix preventing refresh re-downloads/cascade wipes, and 50% drag-and-release Play Next gesture with haptic feedback.
- `v4.0` — Multi-size resizable Home Screen Widgets (`Compact`, `Medium`, `Large`) with artwork & playback controls, Global Settings menu with per-podcast override precedence (Room v3→v4), Listening Statistics (Room v4→v5), Google Drive / Cloud JSON Backup & Restore + Auto Backup rules, and edge-to-edge top bar inset fix.
- `v4.1` — Automatic debounced Cloud Backup sync (`CloudAutoBackupManager`) that updates the linked Google Drive backup file automatically on subscribe/unsubscribe, global or per-podcast settings changes, queue edits, and playback pauses/completions, with an **Auto-sync backup on changes** toggle and auto-linking on restore.

## Tech Stack
- Kotlin & Jetpack Compose (Material 3)
- AndroidX Media3 (`media3-exoplayer`, `media3-session`)
- Room Database (KSP, v1→v2→v3→v4→v5 migrations)
- AppWidget (`RemoteViews` responsive `SizeF` layouts)
- WorkManager, OkHttp, Coil & Kotlinx Serialization

## Building
```bash
./gradlew testDebugUnitTest assembleDebug
```
