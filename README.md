# Google TV Remote

A native Android remote control app for **Google TV** and **Android TV** built with **Kotlin**, **Jetpack Compose**, and **Material 3**, implementing **Android TV Remote Protocol v2** from scratch with zero third-party protobuf codegen dependencies.

## Download APK

- **Latest Release:** [GitHub Releases](https://github.com/serhanco/GoogleTVRemote/releases/latest)
- **Direct APK Download (v1.2.1):** [GoogleTVRemote-v1.2.1.apk](https://github.com/serhanco/GoogleTVRemote/releases/latest/download/GoogleTVRemote-v1.2.1.apk)

Download the APK directly on your Android phone (Android 8.0+) and install it, or install via ADB (see [Build & Install](#build--install)).

## Features

- **Real-Time Wi-Fi Status Warning & Auto-Reconnect (v1.2.1)**:
  - Instant warning banner when Wi-Fi is turned off or disconnected, with a one-tap **Wi-Fi Aç / Wi-Fi Ayarları** panel shortcut and automatic TV reconnect / discovery restart as soon as Wi-Fi returns.

- **In-App GitHub Releases Auto-Updater (v1.2.0)**:
  - Silently checks GitHub Releases on launch and shows an in-app update banner (plus manual check in Settings) with live download progress and one-tap `FileProvider` APK install.
- **6 Curated OLED Color Palettes (v1.2.0)**:
  - Switch accent palettes dynamically in Settings (**Okyanus**, **Zümrüt**, **Gün Batımı**, **Ametist**, **Yakut**, **Gümüş**) on a pure-black OLED Material 3 base.

- **Auto-Discovery & Manual IP**: Finds nearby TVs on your Wi-Fi network via mDNS (`_androidtvremote2._tcp.`) using `NsdManager` (API 34+ `ServiceInfoCallback` + legacy fallback with `MulticastLock`), plus manual IP/port connection.
- **Native Protocol v2 Pairing & Control**:
  - 2048-bit RSA self-signed mTLS client certificate persisted locally.
  - Port `6467` TLS pairing with 6-character hex PIN and client-side SHA-256 checksum verification before transmitting to the TV.
  - Port `6466` TLS remote session with automatic ping/pong keepalive, connection watchdog, and exponential-backoff auto-reconnect.
- **Ergonomic OLED Dark Remote**:
  - Zero-scroll pure-black Material 3 layout with **D-Pad** and **Touchpad** gesture mode toggle (swipe navigation, tap OK, hold OK, 2-finger tap / left-edge swipe Back).
  - Full press-and-hold support (`SHORT`, `START_LONG`, `END_LONG`) on D-Pad, OK, Home, Power, Volume, Channel, and Media controls.
  - Live TV volume indicator, mute state, power state, and active app status pill.
- **Turkish Voice Search (v1.1.0)**:
  - Dedicated `Sesli` mic button launching Android speech recognition (`tr-TR`) to dictate search queries directly into your TV.
- **Sleep Timer (v1.1.0)**:
  - Preset countdowns (`15 / 30 / 45 / 60 / 90 / 120 dk`) with live top-bar countdown badge; automatically puts the TV to sleep (`KEYCODE_SLEEP` / IR fallback) when the timer expires.
- **TV Keyboard, Numpad & Quick-Launch Apps**:
  - IME batch-edit text input sheet with Backspace, Clear, Search, and Enter keys.
  - Channel numpad (0–9, Guide, Info).
  - Quick-launch grid for YouTube, Netflix, Prime Video, Disney+, TRT Tabii, Exxen, BluTV, TOD, Spotify, Google Play, and Settings.
- **Hardware & System Extras**:
  - Phone hardware volume keys control TV volume while the app is open.
  - Crisp haptic feedback.
  - **Compatible-TV IR Blaster Profile Selector (v1.1.0)**: Automatically shown on IR-equipped phones (e.g., Poco X6 Pro) when paired with compatible TVs (Dijitsu/Vestel/Regal/Toshiba/Telefunken/Hi-Level/Sunny, LG, TCL/Hisense), with selectable & persisted IR profiles and an instant test pulse button.
  - Android Quick Settings tile for one-tap launch.
  - Developer & contact links in Settings (`serhandemirel.com`, `info@serhandemirel.com`, Instagram, GitHub, LinkedIn).

## Architecture

```text
app/src/main/java/com/serhandemirel/googletvremote/
├── protocol/     # ProtoWire (varint + proto3 wire codec), CertificateManager, PairingSecret, PairingClient, RemoteClient, RemoteKeyCode, IrBlasterHelper
├── discovery/    # TvDiscoveryManager (NsdManager mDNS discovery)
├── data/         # TvRepository (DataStore Preferences for saved TVs & settings)
├── tile/         # RemoteTileService (Quick Settings tile)
└── ui/           # RemoteViewModel, OLED Material 3 theme, DiscoveryScreen, PairingDialog, RemoteScreen, sheets & components
```

See [docs/PROTOCOL_AND_SPEC.md](docs/PROTOCOL_AND_SPEC.md) for the complete protocol and product specification.

## Build & Install

### Requirements
- JDK 17
- Android SDK (API 35)
- Android device running Android 8.0+ (minSdk 26)

### Build Debug APK & Run Unit Tests
```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at:
```text
app/build/outputs/apk/debug/app-debug.apk
```

### Install via ADB
Connect your Android phone with **USB Debugging** enabled and run:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
