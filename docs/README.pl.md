# YT Downloader

<p align="center">
  <img src="../icon.png" width="110" alt="logo">
</p>

<p align="center">
  <a href="../README.md">🇬🇧 English</a> ·
  <a href="README.uk.md">🇺🇦 Українська</a> ·
  🇵🇱 <b>Polski</b> ·
  <a href="README.de.md">🇩🇪 Deutsch</a> ·
  <a href="README.es.md">🇪🇸 Español</a> ·
  <a href="README.fr.md">🇫🇷 Français</a>
</p>

<p align="center">
  <b>Prosta aplikacja dla Windows i Androida: wideo i muzyka z YouTube jednym kliknięciem + wbudowana biblioteka i odtwarzacz.</b><br>
  Wklej link (lub Udostępnij z YouTube) → wybierz jakość → Pobierz → oglądaj lub słuchaj bezpośrednio w aplikacji.
</p>

<p align="center">
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe"><img src="https://img.shields.io/badge/Windows-.exe-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows EXE"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk"><img src="https://img.shields.io/badge/Android-.apk-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android APK"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest"><img src="https://img.shields.io/github/v/release/shemeliakroman/yt-downloader?label=Wydanie&style=for-the-badge&color=e5383b" alt="release"></a>
  <img src="https://img.shields.io/github/license/shemeliakroman/yt-downloader?style=for-the-badge" alt="license">
  <a href="https://ko-fi.com/romashka12"><img src="https://img.shields.io/badge/Ko--fi-Wesprzyj-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi"></a>
</p>

<p align="center">
  <img src="screenshot.png" width="46%" alt="download tab">
  &nbsp;
  <img src="library.png" width="46%" alt="library tab">
</p>

## ✨ Funkcje

- 🖥️ **Windows (`.exe`) oraz 📱 Android (`.apk`)**: spójny ciemny interfejs i pełna funkcjonalność na komputerze oraz telefonie
- 📲 **Integracja z YouTube na Androidzie**: kliknij **Udostępnij → YT Downloader** w aplikacji YouTube; `yt-dlp`, `FFmpeg` i `QuickJS` są wbudowane w plik `.apk`, a pobrane pliki trafiają do `Downloads/YTDownloader`
- 🎬 **Wideo do 4K / 8K**: MP4, MKV, WEBM
- 🎵 **Tylko audio**: MP3 (do 320 kbps), M4A, OPUS, FLAC, WAV
- 📚 **Wbudowana biblioteka**: pobrane pliki trafiają tu automatycznie, możesz też dodać i przeskanować dowolny folder; okładki, wyszukiwarka, filtry (Wszystkie / Wideo / Audio), sortowanie i usuwanie
- ▶️ **Wbudowany odtwarzacz**:
  - **Wideo** — pełny ekran bez stałych pasków z automatycznym ukrywaniem paneli, przewijanie, prędkość 0.5x–2x, napisy, playlista, obrót ekranu na Androidzie oraz skróty klawiszowe na Windows (`Space`, `←/→`, `J/L`, `M`, `F`, `N/P`)
  - **Audio** — kompaktowy mini-odtwarzacz na dole aplikacji (natychmiastowe przewijanie, działa podczas pobierania i przełączania kart, zatrzymuje się po odłączeniu słuchawek bez samoczynnego wznawiania po ich podłączeniu)
- ⚡ **Szybki start**: ładowanie silnika w tle, natychmiastowy podgląd YouTube (oEmbed) oraz pobieranie w 4 wątkach
- ⌨️ **Skróty klawiszowe w każdym układzie klawiatury (Windows)**: `Ctrl+V/C/X/A/Z`, `Space` (play/pauza), `Ctrl+1/2` (karty), `Ctrl+F` (szukaj)
- 🌍 **6 języków interfejsu** (wykrywany automatycznie): Polski, English, Українська, Deutsch, Español, Français
- 📋 **Wklejanie ze schowka** i **wiele linków naraz**
- 📂 **Playlisty** + osadzanie **okładki, tagów i napisów**
- 📺 **Tryb zgodności** (H.264) dla starszych telewizorów i telefonów
- 🔄 **Automatyczna aktualizacja** silnika `yt-dlp` bezpośrednio w aplikacji

## 📥 Instalacja

### 📱 Android (`.apk`, Android 7.0+)

1. Pobierz **[`YT-Downloader.apk`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk)** na telefon z [najnowszego wydania](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Otwórz plik `.apk` (w razie pytania zezwól na *Instalowanie nieznanych aplikacji* dla przeglądarki lub menedżera plików).
3. Gotowe! Cały silnik (`yt-dlp`, `FFmpeg`, `QuickJS`) jest już wbudowany w APK — wklej link lub wybierz **Udostępnij → YT Downloader** w aplikacji YouTube.

### 🖥️ Windows 10 / 11 (`.exe`)

1. Pobierz **[`YT-Downloader.exe`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe)** z [najnowszego wydania](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Uruchom — instalator nie jest potrzebny.
3. Składniki do pełnej funkcjonalności na Windows:
   - **FFmpeg** — potrzebny do konwersji audio (MP3, M4A, OPUS, FLAC, WAV), odtwarzacza audio, łączenia obrazu z dźwiękiem, miniaturek i jakości powyżej 720p.
   - **Deno** — wymagane przez YouTube na PC do udostępnienia wszystkich formatów i wysokiej jakości.
   Jeśli czegoś brakuje, na dole okna pojawi się przycisk **Zainstaluj** (`winget`), albo zainstaluj ręcznie:
   ```powershell
   winget install Gyan.FFmpeg DenoLand.Deno
   ```

> [!NOTE]
> Pliki `.exe` i `.apk` nie posiadają płatnego certyfikatu komercyjnego, więc Windows SmartScreen lub Android Play Protect mogą wyświetlić ostrzeżenie. Pobieraj program wyłącznie z oficjalnej strony [Releases](https://github.com/shemeliakroman/yt-downloader/releases/latest); kod źródłowy jest otwarty i możesz [skompilować wszystko samodzielnie](#-kompilacja-ze-źródła).

## ☕ Wesprzyj autora

Jeśli aplikacja okazała się przydatna — możesz postawić autorowi kawę na [Ko-fi](https://ko-fi.com/romashka12) ❤️

## 🛠️ Kompilacja ze źródła

**Windows (Python 3.10+):**
```powershell
git clone https://github.com/shemeliakroman/yt-downloader.git
cd yt-downloader
pip install -r requirements.txt
python yt_downloader.py        # uruchom bez kompilacji
.\build.bat                    # zbuduj dist\YT-Downloader.exe
```

**Android (JDK 17 + Android SDK 35):**
```powershell
cd android
.\gradlew.bat assembleRelease  # wynik w android\app\build\outputs\apk\release\app-release.apk
```

## ⚖️ Zastrzeżenie prawne

Program przeznaczony jest wyłącznie do **użytku osobistego**: zapisywania własnych filmów, treści na wolnych licencjach (Creative Commons itp.) lub materiałów, do których masz uprawnienia. Przestrzegaj [Warunków korzystania z YouTube](https://www.youtube.com/t/terms) oraz prawa autorskiego swojego kraju. Autor nie ponosi odpowiedzialności za sposób użycia aplikacji.

Napędzane przez: [yt-dlp](https://github.com/yt-dlp/yt-dlp), [CustomTkinter](https://github.com/TomSchimansky/CustomTkinter), [youtubedl-android](https://github.com/yausername/youtubedl-android), [AndroidX Media3](https://developer.android.com/media/media3), [FFmpeg](https://ffmpeg.org), [Deno](https://deno.com).

## 📄 Licencja

Kod wersji desktopowej jest udostępniany na licencji [MIT](../LICENSE) © 2026 Shemeliak Roman. Aplikacja na Androida (`android/` oraz `YT-Downloader.apk`) zawiera `youtubedl-android` i `FFmpeg` i jest udostępniana na licencji **GPL-3.0**.
