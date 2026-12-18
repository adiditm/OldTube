# OldTube

A lightweight YouTube and Spotify client optimized for **Android 4.4 KitKat (API 19+)** tablets and legacy devices (tested on a Lenovo B8000-H, Android 4.4.2, `armeabi-v7a`, 1280×800).

## Features

- **Modern TLS on Android 4.4 KitKat**: Bundles `org.conscrypt:conscrypt-android` (TLS 1.2 / 1.3 via BoringSSL) alongside up-to-date Root CA certificates (`GTS Root R1–R4`, `ISRG Root X1`, `DigiCert Global Root G2`, `DigiCert TLS ECC P384 Root G5`, `Certainly Root R1`, `GlobalSign Root R46`) so HTTPS requests succeed on 2014-era KitKat devices.
- **YouTube Search & Feed (Quota-Free)**: Powered by `NewPipeExtractor` with personalized *For You* & *Subscriptions* feeds, search history chips, pagination, and upload date display on video cards and the player screen.
- **KitKat-Optimized ExoPlayer**: Uses `ExoPlayer 2.19.1` (`OkHttpDataSource` on `OkHttp 3.12.13`) preferring H.264 (`avc1`) + AAC (`mp4a`), conservative RAM buffer limits, quality selector (`360p` / `480p` / `720p` / `Audio Only`), multi-audio language track selector (prioritizing original audio over auto-dubbed tracks), playback speed (`0.75x`–`2.0x`), fullscreen mode, and automatic stream fallback.
- **7-Band Graphic Equalizer & Master Volume**: Custom real-time PCM `AudioProcessor` (`60Hz`, `150Hz`, `400Hz`, `1kHz`, `2.4kHz`, `6kHz`, `15kHz`) with presets (*Normal*, *Bass Boost*, *Vocal / Speech*, *Pop*, *Rock*, *Jazz*, *Treble*, *Custom*), accessible from the main top bar, main bottom navigation (next to Account), the pinned player controls bar, and the player overlay `EQ` button.
- **Screen-Off / Sleep Playback Setting**: Configurable checkbox in the **Account** tab (*Keep playing YouTube when screen is off / sleeping*, disabled by default so YouTube pauses on screen off/sleep unless enabled, while Spotify continues playing in the background).
- **Google Account Login (OAuth 2.0 Device Flow)**: Sign in via `oauth2.googleapis.com/device/code` with QR code display (no Google Play Services or modern WebView required) to view and manage your YouTube playlists.
- **Playlists & Watch History**: Supports both synced Google YouTube playlists and offline local SQLite playlists (*Watch Later*, *Play All* queue), plus watch history with resume position tracking and search history.
- **Spotify Integration (No-Login & OAuth PKCE)**:
  - **No-Login Mode**: Load featured public Spotify playlists (*Top 50 - Indonesia*, *Today's Top Hits*, *Top 50 - Global*), paste any public `open.spotify.com` playlist/album/track link, search songs without login, play 30s Spotify MP3 previews, or stream full audio directly in OldTube.
  - **Spotify Account (OAuth PKCE)**: Optional login (`oldtube://spotify-callback` or QR + callback paste) for personal playlists, liked songs, saving tracks directly to Spotify playlists, and Spotify Connect remote playback control, with clear `SPOTIFY` / `YOUTUBE` source indicators and queue display.
- **Multi-Language Support**: Defaults to English and automatically switches to Indonesian when the Android system language is set to Indonesian.

## Tech Stack

- **Min SDK**: 19 (Android 4.4 KitKat) | **Target SDK**: 35 | **Compile SDK**: 36
- **Language**: Java 8 (with Core Library Desugaring `desugar_jdk_libs_nio` & MultiDex)
- **Networking / TLS**: `OkHttp 3.12.13` + `Conscrypt 2.5.3`
- **Media**: `ExoPlayer 2.19.1` (`core`, `ui`, `hls`, `extension-okhttp`)
- **Extraction**: `NewPipeExtractor v0.27.1`
- **Images**: `Glide 4.16.0` (`RGB_565` decode format for 1 GB RAM tablets)

## Building

```bash
./gradlew assembleDebug
./gradlew assembleRelease
```

Configure `sdk.dir` in `local.properties` before building.

## OAuth Setup (Optional)

- **Google Login**: Create an OAuth Client ID of type **TVs and Limited Input devices** in Google Cloud Console with **YouTube Data API v3** enabled, then enter or import the JSON in the **Account** tab.
- **Spotify Account Login**: Create an app in the Spotify Developer Dashboard with redirect URI `oldtube://spotify-callback`, then paste the **Client ID** in the **Spotify** tab (not required for No-Login public playlists and playback).
