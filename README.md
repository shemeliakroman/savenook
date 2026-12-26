# YT Downloader

<p align="center">
  <img src="icon.png" width="110" alt="logo">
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
  <b>Simple Windows &amp; Android app for downloading YouTube video &amp; audio in one click — with a built-in library &amp; player.</b><br>
  Paste a link (or Share from YouTube) → pick quality → Download → watch or listen right inside the app.
</p>

<p align="center">
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe"><img src="https://img.shields.io/badge/Windows-.exe-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows EXE"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk"><img src="https://img.shields.io/badge/Android-.apk-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android APK"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest"><img src="https://img.shields.io/github/v/release/shemeliakroman/yt-downloader?label=Release&style=for-the-badge&color=e5383b" alt="release"></a>
  <img src="https://img.shields.io/github/license/shemeliakroman/yt-downloader?style=for-the-badge" alt="license">
  <a href="https://ko-fi.com/romashka12"><img src="https://img.shields.io/badge/Ko--fi-Support-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi"></a>
</p>

<p align="center">
  <img src="docs/screenshot.png" width="46%" alt="download tab">
  &nbsp;
  <img src="docs/library.png" width="46%" alt="library tab">
</p>

## ✨ Features

- 🖥️ **Windows (`.exe`) &amp; 📱 Android (`.apk`)**: native dark UI with full feature parity across PC and phone
- 📲 **Android Share integration**: tap **Share → YT Downloader** right inside the YouTube app; bundles `yt-dlp`, `FFmpeg` &amp; `QuickJS` out of the box (no extra tools required) and saves directly to `Downloads/YTDownloader`
- 🎬 **Video up to 4K / 8K**: MP4, MKV, WEBM
- 🎵 **Audio only**: MP3 (up to 320 kbps), M4A, OPUS, FLAC, WAV
- 📚 **Built-in Library**: everything downloaded appears automatically, plus you can add &amp; scan any folder; thumbnails, search, filters (All / Video / Audio), sorting, and safe removal
- ▶️ **Built-in Player**:
  - **Video** — true edge-to-edge fullscreen player with auto-hiding controls, seek, speed 0.5x–2x, embedded subtitles, playlist drawer, screen rotation on Android, and keyboard shortcuts on Windows (`Space`, `←/→`, `J/L`, `M`, `F`, `N/P`)
  - **Audio** — compact inline mini-player docked at the bottom of the app (instant seeking, keeps playing while downloading and switching tabs, pauses cleanly when headphones unplug without unwanted auto-play on plug-in)
- ⚡ **Fast &amp; Responsive**: background engine loading, instant YouTube oEmbed previews, and 4-thread fragment downloads
- ⌨️ **Keyboard shortcuts on any layout (Windows)**: `Ctrl+V/C/X/A/Z`, `Space` (play/pause), `Ctrl+1/2` (tabs), `Ctrl+F` (search library)
- 🌍 **6 UI languages** (auto-detected): English, Українська, Polski, Deutsch, Español, Français
- 📋 **Clipboard paste** &amp; **multiple links at once**
- 📂 **Playlists** &amp; **cover art, metadata tags &amp; subtitles** embedding
- 📺 **Compatibility mode** (H.264) for older TVs and phones
- 🔄 **Auto-updating** download engine (`yt-dlp`) right inside the app

## 📥 Installation

### 📱 Android (`.apk`, Android 7.0+)

1. Download **[`YT-Downloader.apk`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk)** on your phone from the [latest release](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Open the downloaded `.apk` file (if Android asks, allow *Install unknown apps* for your browser or file manager).
3. Done! Everything (`yt-dlp`, `FFmpeg`, `QuickJS`) is built right into the APK — paste a link or use **Share → YT Downloader** from the YouTube app.

### 🖥️ Windows 10 / 11 (`.exe`)

1. Download **[`YT-Downloader.exe`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe)** from the [latest release](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Run it — no installer required.
3. Optional components for full functionality on Windows:
   - **FFmpeg** — needed for audio conversion (MP3, M4A, OPUS, FLAC, WAV), inline audio playback, merging video &amp; audio, generating thumbnails, and quality above 720p.
   - **Deno** — required by YouTube on desktop to unlock all formats and high resolutions.
   If either is missing, an **Install** button appears at the bottom (`winget`), or install manually:
   ```powershell
   winget install Gyan.FFmpeg DenoLand.Deno
   ```

> [!NOTE]
> Neither `.exe` nor `.apk` is signed with a paid commercial certificate, so Windows SmartScreen or Android Play Protect may show an "unknown publisher" prompt. Download only from the official [Releases](https://github.com/shemeliakroman/yt-downloader/releases/latest) page; the full source code is open, so you can also [build everything yourself](#-build-from-source).

## ☕ Support the author

If you find this app useful, you can buy the author a coffee on [Ko-fi](https://ko-fi.com/romashka12) ❤️

## 🛠️ Build from source

**Windows (Python 3.10+):**
```powershell
git clone https://github.com/shemeliakroman/yt-downloader.git
cd yt-downloader
pip install -r requirements.txt
python yt_downloader.py        # run without building
.\build.bat                    # build dist\YT-Downloader.exe
```

**Android (JDK 17 + Android SDK 35):**
```powershell
cd android
.\gradlew.bat assembleRelease  # outputs android\app\build\outputs\apk\release\app-release.apk
```

## ⚖️ Disclaimer

This app is intended for **personal use**: saving your own videos, freely licensed content (Creative Commons, etc.), or materials you have permission to download. Please respect [YouTube's Terms of Service](https://www.youtube.com/t/terms) and the copyright laws of your country. The author is not responsible for how the app is used.

Powered by: [yt-dlp](https://github.com/yt-dlp/yt-dlp), [CustomTkinter](https://github.com/TomSchimansky/CustomTkinter), [youtubedl-android](https://github.com/yausername/youtubedl-android), [AndroidX Media3](https://developer.android.com/media/media3), [FFmpeg](https://ffmpeg.org), [Deno](https://deno.com).

## 📄 License

Desktop source code is licensed under [MIT](LICENSE) © 2026 Shemeliak Roman. The Android app (`android/` and `YT-Downloader.apk`) bundles `youtubedl-android` &amp; `FFmpeg` and is distributed under **GPL-3.0**.
