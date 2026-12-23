# FreeTunes

An Android app for streaming and downloading openly licensed music, plus playing direct audio links you paste in.

## Features

- **Discover** — search public-domain and Creative Commons audio on the Internet Archive; stream or download results.
- **Direct URL** — paste a direct link to an MP3, OGG, M4A, WAV or Opus file and play it online or save it offline.
- **Offline library** — downloaded tracks are stored in the app's own external music folder and play without internet.
- **Player** — foreground playback service with notification controls (play/pause, next, stop), seek bar, queue auto-advance, and Android MediaSession integration.

Downloaded files live in `Android/data/com.antigem.freetunes/files/Music`, so no storage permission is required.

## Build

Built on-device with the Android SDK and native aarch64 `aapt2`, `d8`, `zipalign` and `apksigner`; no Gradle download needed.

```bash
bash build.sh
```

This produces `FreeTunes.apk` (signed with a local `freetunes.jks` keystore, which is intentionally not committed). Minimum SDK 26, target SDK 35.

## License

Source released as-is. Audio content remains under its respective licenses from the Internet Archive / source URLs.
