# SaveNook

<p align="center">
  <img src="icon.png" width="110" alt="SaveNook logo">
</p>

<p align="center">
  🇬🇧 <b>English</b> ·
  <a href="docs/README.uk.md">🇺🇦 Українська</a> ·
  <a href="docs/README.pl.md">🇵🇱 Polski</a> ·
  <a href="docs/README.de.md">🇩🇪 Deutsch</a> ·
  <a href="docs/README.es.md">🇪🇸 Español</a> ·
  <a href="docs/README.fr.md">🇫🇷 Français</a>
</p>

<p align="center">
  <b>SaveNook v3.0.0 — Clean Windows &amp; Android downloader for YouTube, Spotify, Apple Music, Deezer, SoundCloud, TikTok &amp; 1000+ platforms — with a full-featured library, player &amp; Wi-Fi QR transfer.</b>
</p>

<p align="center">
  <a href="https://shemeliakroman.github.io/savenook/"><img src="https://img.shields.io/badge/Website-SaveNook-e5383b?style=for-the-badge" alt="Website"></a>
  <a href="https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook.exe"><img src="https://img.shields.io/badge/Windows-.exe-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows EXE"></a>
  <a href="https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook-arm64.apk"><img src="https://img.shields.io/badge/Android-ARM64%20(Recommended)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android ARM64 APK"></a>
  <a href="https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook.apk"><img src="https://img.shields.io/badge/Android-Universal%20.apk-2a9d63?style=for-the-badge&logo=android&logoColor=white" alt="Android Universal APK"></a>
  <a href="https://github.com/shemeliakroman/savenook/releases/latest"><img src="https://img.shields.io/github/v/release/shemeliakroman/savenook?label=Release&style=for-the-badge&color=e5383b" alt="release"></a>
  <a href="https://ko-fi.com/romashka12"><img src="https://img.shields.io/badge/Ko--fi-Support-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi"></a>
</p>

<p align="center">
  <img src="docs/screenshot.png" width="32%" alt="SaveNook download tab">
  &nbsp;
  <img src="docs/library.png" width="32%" alt="SaveNook library tab">
  &nbsp;
  <img src="docs/settings.png" width="30%" alt="SaveNook settings">
</p>

## ✨ Highlights in v3.0.0

- 🌐 **Multi-platform downloads (1000+ services):** YouTube (up to 4K/8K), YouTube Music, **Spotify**, **Apple Music**, **Deezer**, SoundCloud, Bandcamp, Mixcloud, Audiomack, TikTok, Instagram, Twitch, X/Twitter, Reddit, Facebook, Vimeo, Bilibili, Pinterest, Dailymotion, Kick &amp; more.
- 📲 **Android background downloads &amp; speed:** `ForegroundService` (`dataSync`) with WakeLock/WifiLock, live speed/ETA notification, Wi-Fi-only guard, persistent `yt-dlp` cache &amp; prefetching.
- 🎬 **Built-in Player:**
  - **Android:** `MediaSessionService` background audio + Bluetooth/Android Auto AVRCP (headphone auto-play blocked), Picture-in-Picture (PiP), gestures (double-tap `±10s`, hold `2x`, brightness/volume swipe), audio track picker, subtitles.
  - **Windows:** edge-to-edge fullscreen player with auto-hiding controls, inline mini-player, system tray controls, Drag &amp; Drop (browser URLs via OLE `IDropTarget` + local files/`.url`), sleep/shutdown countdown after queue.
  - **Both:** resume position with thumbnail progress bar, **optional Crossfade (Off / 2–5 s in Settings)**, **5-band Equalizer + Bass Boost**, **LRCLIB synced lyrics offline**, Shuffle, Repeat (Off / All / One), and Sleep timer.
- 🎨 **Customization:** **7 themes** (`Classic Dark`, `AMOLED`, `Light`, `Ocean`, `Emerald`, `Violet`, `Sunset`) + **Material You** on Android 12+, **7 switchable app icons**, and **6 auto-detected UI languages** (English fallback).
- 📚 **Smart Library &amp; Tools:** Download Queue, in-app YouTube/SoundCloud Search, Trim (`--download-sections`), SponsorBlock, Loudness Normalization (`loudnorm`), Cookies (`cookies.txt` / browser), Audio &amp; Subtitle language selector, Duplicate Guard &amp; History, Custom Playlists &amp; Favorites, Tag &amp; Cover Editor, Playlist Sync (`--download-archive`), Storage Analyzer &amp; Statistics, lightweight JSON backup, and **QR Wi-Fi Transfer PC ↔ Phone**.

## 📥 Downloads

- **Windows 10/11:** [`SaveNook.exe`](https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook.exe) (portable — optional `winget install Gyan.FFmpeg DenoLand.Deno`)
- **Android 7.0+ (modern phones, smaller):** [`SaveNook-arm64.apk`](https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook-arm64.apk) *(recommended)*
- **Android 7.0+ (all devices):** [`SaveNook.apk`](https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook.apk)

Everything (`yt-dlp`, `FFmpeg`, `QuickJS`) is bundled inside the Android APKs. Legacy `%APPDATA%\YTDownloader` settings &amp; library migrate automatically to `%APPDATA%\SaveNook`.

## ☕ Support

If SaveNook saves you time, buy the author a coffee on [Ko-fi](https://ko-fi.com/romashka12) ❤️

## 📄 License

Desktop source code: [MIT](LICENSE) © 2026 Shemeliak Roman. Android app (`android/` &amp; APKs): **GPL-3.0**.
