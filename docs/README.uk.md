# YT Downloader

<p align="center">
  <img src="../icon.png" width="110" alt="logo">
</p>

<p align="center">
  <a href="../README.md">🇬🇧 English</a> ·
  🇺🇦 <b>Українська</b> ·
  <a href="README.pl.md">🇵🇱 Polski</a> ·
  <a href="README.de.md">🇩🇪 Deutsch</a> ·
  <a href="README.es.md">🇪🇸 Español</a> ·
  <a href="README.fr.md">🇫🇷 Français</a>
</p>

<p align="center">
  <b>Проста програма для Windows та Android: відео й музика з YouTube в один клік + вбудована бібліотека і плеєр.</b><br>
  Встав посилання (або «Поділитися» з YouTube) → обери якість → «Скачати» → дивись чи слухай прямо в додатку.
</p>

<p align="center">
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe"><img src="https://img.shields.io/badge/Windows-.exe-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows EXE"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk"><img src="https://img.shields.io/badge/Android-.apk-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android APK"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest"><img src="https://img.shields.io/github/v/release/shemeliakroman/yt-downloader?label=%D0%A0%D0%B5%D0%BB%D1%96%D0%B7&style=for-the-badge&color=e5383b" alt="release"></a>
  <img src="https://img.shields.io/github/license/shemeliakroman/yt-downloader?style=for-the-badge" alt="license">
  <a href="https://ko-fi.com/romashka12"><img src="https://img.shields.io/badge/Ko--fi-%D0%9F%D1%96%D0%B4%D1%82%D1%80%D0%B8%D0%BC%D0%B0%D1%82%D0%B8-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi"></a>
</p>

<p align="center">
  <img src="screenshot.png" width="46%" alt="download tab">
  &nbsp;
  <img src="library.png" width="46%" alt="library tab">
</p>

## ✨ Можливості

- 🖥️ **Windows (`.exe`) та 📱 Android (`.apk`)**: єдиний темний стиль і повний функціонал як на ПК, так і на телефоні
- 📲 **Інтеграція з YouTube на Android**: натисни **«Поділитися» → YT Downloader** прямо в додатку YouTube; `yt-dlp`, `FFmpeg` і `QuickJS` уже вшиті всередину `.apk` (нічого додатково ставити не треба), а файли зберігаються у `Downloads/YTDownloader`
- 🎬 **Відео до 4K / 8K**: MP4, MKV, WEBM
- 🎵 **Тільки аудіо**: MP3 (до 320 kbps), M4A, OPUS, FLAC, WAV
- 📚 **Вбудована бібліотека**: усе завантажене потрапляє туди автоматично, можна додати й просканувати будь-яку папку; обкладинки, пошук, фільтри (Усі / Відео / Аудіо), сортування та видалення
- ▶️ **Вбудований плеєр**:
  - **Відео** — справжній повний екран без постійних панелей (автоприховування керування, перемотка, швидкість 0.5x–2x, субтитри, плейлист, поворот екрана на Android, гарячі клавіші на Windows `Space`, `←/→`, `J/L`, `M`, `F`, `N/P`)
  - **Аудіо** — компактний міні-плеєр унизу програми (миттєва перемотка, грає під час завантажень і перемикання вкладок, коректно ставиться на паузу при відключенні навушників і ніколи не вмикається сам при їх підключенні)
- ⚡ **Швидкий старт**: фонове завантаження рушія, миттєве YouTube-прев'ю та скачування у 4 потоки
- ⌨️ **Гарячі клавіші на будь-якій розкладці (Windows)**: `Ctrl+V/C/X/A/Z`, `Space` (play/pause), `Ctrl+1/2` (вкладки), `Ctrl+F` (пошук)
- 🌍 **6 мов інтерфейсу** (визначається автоматично): Українська, English, Polski, Deutsch, Español, Français
- 📋 **Вставка з буфера** та **кілька посилань одразу**
- 📂 **Плейлисти** + вшивання **обкладинки, тегів і субтитрів**
- 📺 **Режим сумісності** (H.264) для будь-яких телевізорів і телефонів
- 🔄 **Автооновлення** рушія `yt-dlp` прямо в додатку

## 📥 Встановлення

### 📱 Android (`.apk`, Android 7.0+)

1. Завантаж **[`YT-Downloader.apk`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk)** на телефон зі сторінки [останнього релізу](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Відкрий скачаний `.apk` (якщо Android запитає — дозволь *Встановлення з невідомих джерел* для браузера чи файлового менеджера).
3. Готово! Усе потрібне (`yt-dlp`, `FFmpeg`, `QuickJS`) вже всередині додатка — вставляй посилання або тисни **«Поділитися» → YT Downloader** прямо в YouTube.

### 🖥️ Windows 10 / 11 (`.exe`)

1. Завантаж **[`YT-Downloader.exe`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe)** з [останнього релізу](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Запусти його — встановлювати нічого не треба.
3. Залежності для повної роботи на Windows:
   - **FFmpeg** — потрібен для конвертації аудіо (MP3, M4A, OPUS, FLAC, WAV), вбудованого аудіоплеєра, зшивання відео й аудіо, генерації обкладинок та якості понад 720p.
   - **Deno** — потрібен YouTube на ПК, щоб віддавати всі формати й високу якість.
   Якщо чогось немає, внизу вікна з'явиться кнопка **«Встановити»** (через `winget`), або постав вручну:
   ```powershell
   winget install Gyan.FFmpeg DenoLand.Deno
   ```

> [!NOTE]
> Файли `.exe` та `.apk` не підписані платним комерційним сертифікатом, тому Windows SmartScreen або Android Play Protect можуть показати попередження. Завантажуй програму лише з офіційної сторінки [Releases](https://github.com/shemeliakroman/yt-downloader/releases/latest); вихідний код відкритий, і ти можеш [зібрати все самостійно](#-збірка-з-коду).

## ☕ Підтримати автора

Якщо програма стала в пригоді — можна пригостити автора кавою на [Ko-fi](https://ko-fi.com/romashka12) ❤️

## 🛠️ Збірка з коду

**Windows (Python 3.10+):**
```powershell
git clone https://github.com/shemeliakroman/yt-downloader.git
cd yt-downloader
pip install -r requirements.txt
python yt_downloader.py        # запустити без збірки
.\build.bat                    # зібрати dist\YT-Downloader.exe
```

**Android (JDK 17 + Android SDK 35):**
```powershell
cd android
.\gradlew.bat assembleRelease  # результат у android\app\build\outputs\apk\release\app-release.apk
```

## ⚖️ Відмова від відповідальності

Програма призначена для **особистого використання**: збереження власних відео, контенту з вільними ліцензіями (Creative Commons тощо) або матеріалів, на які у тебе є дозвіл. Дотримуйся [Умов використання YouTube](https://www.youtube.com/t/terms) і законів про авторське право своєї країни. Автор не несе відповідальності за те, як використовується програма.

Під капотом: [yt-dlp](https://github.com/yt-dlp/yt-dlp), [CustomTkinter](https://github.com/TomSchimansky/CustomTkinter), [youtubedl-android](https://github.com/yausername/youtubedl-android), [AndroidX Media3](https://developer.android.com/media/media3), [FFmpeg](https://ffmpeg.org), [Deno](https://deno.com).

## 📄 Ліцензія

Код десктопної версії поширюється за ліцензією [MIT](../LICENSE) © 2026 Shemeliak Roman. Мобільна Android-версія (`android/` та `YT-Downloader.apk`) включає `youtubedl-android` і `FFmpeg` та поширюється на умовах **GPL-3.0**.
