# PodFlow — Android Podcast App

A native Android podcast player built with **Kotlin**, **Jetpack Compose**, **Media3 (ExoPlayer)**, **Room**, and **WorkManager**.

## Features
- **Podcast Discovery & RSS Feeds**: Search podcasts via the iTunes Search API, browse curated starter feeds, or subscribe directly via any RSS feed URL.
- **Background Playback & Lock-Screen Controls**: Media3 `MediaSessionService` + `ExoPlayer` with persistent mini-player, full-screen Now Playing sheet, playback speed (`0.75x`–`2.0x`), skip `-15s` / `+30s`, and automatic saved playback progress.
- **Offline Episode Downloads**: Background downloads powered by WorkManager with live progress, cancellation, storage usage tracking, and automatic offline file playback.
- **Per-Podcast Settings Sub-Menu (v2.0)**:
  - Accessed via the top-right **cog wheel** icon on any podcast detail screen.
  - **Episode Length Filter**: Only show and download episodes longer than a custom minimum duration (`XXX min`); filtered-out episodes are automatically hidden from the episode list and Latest Episodes feed.
  - **Offline Retention Policy**: Choose how many episodes to keep offline per podcast — **All**, **By Quantity** (keep latest `N` episodes), or **By Days Old** (keep episodes published within `N` days) — with automatic cleanup of older offline files.

## Releases / Git Tags
- `v1.0` — Initial PodFlow Android podcast app with iTunes search, RSS feeds, Media3 player, offline downloads, and inline per-podcast length filter.
- `v2.0` — Top-right cog Settings sub-menu, hidden filtered-out episodes, per-podcast offline retention (by quantity or days old), and Room v1→v2 database migration.

## Tech Stack
- Kotlin & Jetpack Compose (Material 3)
- AndroidX Media3 (`media3-exoplayer`, `media3-session`)
- Room Database (KSP, v1→v2 migration)
- WorkManager & OkHttp
- Coil & Kotlinx Serialization

## Building
```bash
./gradlew testDebugUnitTest assembleDebug
```
