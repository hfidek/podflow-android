# PodFlow — Android Podcast App

A native Android podcast player built with **Kotlin**, **Jetpack Compose**, **Media3 (ExoPlayer)**, **Room**, and **WorkManager**.

## Features (v1.0)
- **Podcast Discovery & RSS Feeds**: Search podcasts via the iTunes Search API, browse curated starter feeds, or subscribe directly via any RSS feed URL.
- **Background Playback & Lock-Screen Controls**: Media3 `MediaSessionService` + `ExoPlayer` with persistent mini-player, full-screen Now Playing sheet, playback speed (`0.75x`–`2.0x`), skip `-15s` / `+30s`, and automatic saved playback progress.
- **Offline Episode Downloads**: Background downloads powered by WorkManager with live progress, cancellation, storage usage tracking, and automatic offline file playback.
- **Per-Podcast Episode Length Filter**: Configure a minimum episode duration (e.g., *"Only download episodes ≥ 30 min"*) independently for each subscribed podcast.

## Tech Stack
- Kotlin & Jetpack Compose (Material 3)
- AndroidX Media3 (`media3-exoplayer`, `media3-session`)
- Room Database (KSP)
- WorkManager & OkHttp
- Coil & Kotlinx Serialization

## Building
```bash
./gradlew testDebugUnitTest assembleDebug
```
