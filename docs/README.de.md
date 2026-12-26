# YT Downloader

<p align="center">
  <img src="../icon.png" width="110" alt="logo">
</p>

<p align="center">
  <a href="../README.md">🇬🇧 English</a> ·
  <a href="README.uk.md">🇺🇦 Українська</a> ·
  <a href="README.pl.md">🇵🇱 Polski</a> ·
  🇩🇪 <b>Deutsch</b> ·
  <a href="README.es.md">🇪🇸 Español</a> ·
  <a href="README.fr.md">🇫🇷 Français</a>
</p>

<p align="center">
  <b>Einfache Windows- &amp; Android-App für YouTube-Videos &amp; Audio mit einem Klick — mit integrierter Bibliothek und Player.</b><br>
  Link einfügen (oder aus YouTube teilen) → Qualität wählen → Herunterladen → direkt in der App ansehen oder anhören.
</p>

<p align="center">
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe"><img src="https://img.shields.io/badge/Windows-.exe-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows EXE"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk"><img src="https://img.shields.io/badge/Android-.apk-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android APK"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest"><img src="https://img.shields.io/github/v/release/shemeliakroman/yt-downloader?label=Release&style=for-the-badge&color=e5383b" alt="release"></a>
  <img src="https://img.shields.io/github/license/shemeliakroman/yt-downloader?style=for-the-badge" alt="license">
  <a href="https://ko-fi.com/romashka12"><img src="https://img.shields.io/badge/Ko--fi-Spenden-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi"></a>
</p>

<p align="center">
  <img src="screenshot.png" width="46%" alt="download tab">
  &nbsp;
  <img src="library.png" width="46%" alt="library tab">
</p>

## ✨ Funktionen

- 🖥️ **Windows (`.exe`) &amp; 📱 Android (`.apk`)**: einheitliches dunkles Design und voller Funktionsumfang auf PC und Smartphone
- 📲 **YouTube-Teilen auf Android**: direkt in der YouTube-App auf **Teilen → YT Downloader** tippen; `yt-dlp`, `FFmpeg` &amp; `QuickJS` sind bereits in der `.apk` enthalten, Downloads landen direkt unter `Downloads/YTDownloader`
- 🎬 **Video bis 4K / 8K**: MP4, MKV, WEBM
- 🎵 **Nur Audio**: MP3 (bis 320 kbps), M4A, OPUS, FLAC, WAV
- 📚 **Integrierte Bibliothek**: Alle Downloads erscheinen automatisch, außerdem lassen sich beliebige Ordner hinzufügen und scannen; Cover, Suche, Filter (Alle / Video / Audio), Sortierung und Löschen
- ▶️ **Integrierter Player**:
  - **Video** — echter Vollbildmodus ohne störende Leisten mit automatischem Ausblenden der Steuerung, Spulen, Tempo 0.5x–2x, Untertitel, Playlist, Bildschirmdrehung auf Android und Tastenkürzeln auf Windows (`Space`, `←/→`, `J/L`, `M`, `F`, `N/P`)
  - **Audio** — kompakter Mini-Player unten in der App (sofortiges Spulen, läuft beim Download und Tab-Wechsel weiter, pausiert beim Abziehen von Kopfhörern und startet niemals ungefragt beim Anschließen)
- ⚡ **Schneller Start**: Laden der Engine im Hintergrund, sofortige YouTube-Vorschau (oEmbed) und 4 parallele Fragmente
- ⌨️ **Tastenkürzel auf jedem Tastaturlayout (Windows)**: `Ctrl+V/C/X/A/Z`, `Space` (Play/Pause), `Ctrl+1/2` (Tabs), `Ctrl+F` (Suche)
- 🌍 **6 Sprachen** (automatisch erkannt): Deutsch, English, Українська, Polski, Español, Français
- 📋 **Einfügen aus der Zwischenablage** &amp; **mehrere Links gleichzeitig**
- 📂 **Playlists** + Einbetten von **Cover, Metadaten-Tags &amp; Untertiteln**
- 📺 **Kompatibilitätsmodus** (H.264) für ältere Fernseher und Smartphones
- 🔄 **Auto-Update** der Download-Engine (`yt-dlp`) direkt in der App

## 📥 Installation

### 📱 Android (`.apk`, Android 7.0+)

1. Lade **[`YT-Downloader.apk`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk)** auf dein Smartphone aus dem [neuesten Release](https://github.com/shemeliakroman/yt-downloader/releases/latest) herunter.
2. Öffne die `.apk`-Datei (erlaube bei Bedarf *Unbekannte Apps installieren* für Browser oder Dateimanager).
3. Fertig! Alles (`yt-dlp`, `FFmpeg`, `QuickJS`) ist bereits in der APK integriert — Link einfügen oder in der YouTube-App **Teilen → YT Downloader** wählen.

### 🖥️ Windows 10 / 11 (`.exe`)

1. Lade **[`YT-Downloader.exe`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe)** aus dem [neuesten Release](https://github.com/shemeliakroman/yt-downloader/releases/latest) herunter.
2. Starte die Datei — keine Installation nötig.
3. Komponenten für den vollen Funktionsumfang unter Windows:
   - **FFmpeg** — für Audiokonvertierung (MP3, M4A, OPUS, FLAC, WAV), den internen Audio-Player, das Zusammenführen von Video &amp; Audio, Thumbnails und Qualität über 720p.
   - **Deno** — wird unter Windows von YouTube für alle Formate und hohe Auflösungen benötigt.
   Falls etwas fehlt, erscheint unten der Button **Installieren** (`winget`), oder manuell:
   ```powershell
   winget install Gyan.FFmpeg DenoLand.Deno
   ```

> [!NOTE]
> Weder `.exe` noch `.apk` besitzen ein kostenpflichtiges kommerzielles Zertifikat, daher können Windows SmartScreen oder Android Play Protect einen Hinweis anzeigen. Lade die App nur von der offiziellen [Releases](https://github.com/shemeliakroman/yt-downloader/releases/latest)-Seite herunter; der Quellcode ist offen und du kannst alles [selbst kompilieren](#-aus-dem-quellcode-bauen).

## ☕ Autor unterstützen

Wenn dir die App gefällt, kannst du dem Autor auf [Ko-fi](https://ko-fi.com/romashka12) einen Kaffee spendieren ❤️

## 🛠️ Aus dem Quellcode bauen

**Windows (Python 3.10+):**
```powershell
git clone https://github.com/shemeliakroman/yt-downloader.git
cd yt-downloader
pip install -r requirements.txt
python yt_downloader.py        # ohne Build starten
.\build.bat                    # dist\YT-Downloader.exe bauen
```

**Android (JDK 17 + Android SDK 35):**
```powershell
cd android
.\gradlew.bat assembleRelease  # erzeugt android\app\build\outputs\apk\release\app-release.apk
```

## ⚖️ Haftungsausschluss

Diese App ist für den **privaten Gebrauch** gedacht: zum Speichern eigener Videos, frei lizenzierter Inhalte (Creative Commons usw.) oder Materialien, für die du eine Erlaubnis hast. Beachte die [Nutzungsbedingungen von YouTube](https://www.youtube.com/t/terms) und das Urheberrecht deines Landes. Der Autor übernimmt keine Haftung für die Nutzung der App.

Basiert auf: [yt-dlp](https://github.com/yt-dlp/yt-dlp), [CustomTkinter](https://github.com/TomSchimansky/CustomTkinter), [youtubedl-android](https://github.com/yausername/youtubedl-android), [AndroidX Media3](https://developer.android.com/media/media3), [FFmpeg](https://ffmpeg.org), [Deno](https://deno.com).

## 📄 Lizenz

Der Desktop-Quellcode steht unter der [MIT](../LICENSE)-Lizenz © 2026 Shemeliak Roman. Die Android-App (`android/` und `YT-Downloader.apk`) bündelt `youtubedl-android` &amp; `FFmpeg` und wird unter **GPL-3.0** bereitgestellt.
