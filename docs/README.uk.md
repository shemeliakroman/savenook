# SaveNook

<p align="center">
  <img src="../icon.png" width="110" alt="SaveNook logo">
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
  <b>SaveNook v3.5.0 — Сучасний завантажувач і плеєр для Windows і Android із YouTube, Spotify, Apple Music, Deezer, SoundCloud, TikTok та 1000+ сервісів — з 4 стилями аудіоплеєра, 17 анімованими та базовими темами, реальною SoundCloud-хвилею, живими текстами, EQ і QR-передачею по Wi-Fi.</b>
</p>

<p align="center">
  <a href="https://shemeliakroman.github.io/savenook/"><img src="https://img.shields.io/badge/Сайт-SaveNook-e5383b?style=for-the-badge" alt="Сайт"></a>
  <a href="https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook.exe"><img src="https://img.shields.io/badge/Windows-.exe-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows EXE"></a>
  <a href="https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook-arm64.apk"><img src="https://img.shields.io/badge/Android-ARM64%20(Рекомендовано)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android ARM64 APK"></a>
  <a href="https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook.apk"><img src="https://img.shields.io/badge/Android-Універсальний%20.apk-2a9d63?style=for-the-badge&logo=android&logoColor=white" alt="Android Universal APK"></a>
  <a href="https://ko-fi.com/romashka12"><img src="https://img.shields.io/badge/Ko--fi-Підтримати-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi"></a>
</p>

<p align="center">
  <img src="screenshot.png" width="49%" alt="SaveNook завантаження">
  <img src="library.png" width="49%" alt="SaveNook бібліотека та живі переливи">
</p>
<p align="center">
  <img src="settings.png" width="49%" alt="SaveNook Студія оформлення">
  <img src="player.png" width="49%" alt="SaveNook вбудований десктоп-плеєр">
</p>
<p align="center">
  <img src="mobile-skins.png" width="98%" alt="SaveNook Android — 4 стилі аудіоплеєра">
</p>

## ✨ Основне у `v3.5.0`

- 🌐 **1000+ платформ:** YouTube (до 4K/8K), YouTube Music, **Spotify**, **Apple Music**, **Deezer**, SoundCloud, Bandcamp, TikTok, Instagram, Twitch, X/Twitter, Reddit, Facebook, Vimeo та інші.
- 🎧 **4 стилі повноекранного аудіоплеєра (Android + Windows):**
  - **SaveNook (Класичний)** — збалансована обкладинка, дворівневі кнопки з перемоткою `±10с` і Ambient Glow.
  - **Дека (AIMP-стиль)** — обкладинка в рамці, швидкі EQ/Таймер сну та фірмова кольорова нижня дека з білим кільцем `▶/❚❚`.
  - **Стрім (YT Music-стиль)** — верхній перемикач `[Обкладинка | Текст]` із **живими синхронізованими текстами прямо в плеєрі**, капсулами дій, білим кругом `▶/❚❚` та «Далі в черзі».
  - **Арт (SoundCloud-стиль)** — повноекранна заокруглена обкладинка, контрастні чорні плашки, кнопки по центру, капсула швидкого керування та чорний 5-іконковий док.
- 🎨 **Студія оформлення та 17 тем:** **5 живих анімованих GPU-тем** (*Зорепад, Полярне сяйво, Неоновий дрейф, Іскри, Глибина*) + **12 статичних тем** + **Material You** (Android 12+), **7 іконок додатку**, закріплене живе прев'ю, заливки активного треку й міні-плеєра, **живі переливи фону під обкладинку** та **4 стилі повзунка перемотки** (**справжня SoundCloud-хвиля**, Хвиляста лінія, Класичний, Мінімал) окремо для плеєра й міні-плеєра.
- 🎬 **Справжній вбудований плеєр (Android + Windows):** на Windows — сучасний WebView2 інтерфейс і вбудований відео/аудіоплеєр (без зовнішнього браузера!), Web Audio 5-смуговий EQ + Bass Boost, трей і Drag & Drop; на Android — фонове аудіо `MediaSessionService` (Bluetooth/Android Auto), **PiP**, 120 FPS 1:1 свайп-шторка, жести (`±10с`, `2x`, яскравість/гучність), вибір аудіодоріжки, субтитри; на обох — збереження останньої пісні й позиції, **офлайн-тексти LRCLIB**, **опційний Crossfade (Вимк. / 2–5 с)**, Shuffle, Repeat і таймер сну.
- 📲 **Фонове скачування й автооновлення всередині програми:** `ForegroundService` (`dataSync`) працює з вимкненим екраном, швидка шторка **Quick Share** («Поділитися → SaveNook»), режим «Тільки по Wi-Fi», швидкий теплий воркер `yt-dlp` із резервним апдейтером і автоповтором `HTTP 403`, а також **оновлення SaveNook прямо всередині програми** з перевіркою SHA-256.
- 📚 **Розумна бібліотека й інструменти:** імпорт будь-якої музики та відео з телефона й ПК, 3 макети (Компактний / Стандартний / Плитка), Drag & Drop порядок, мультивибір, колажі 2×2 у плейлистах, швидкий скролбар, надійний анти-дублікат, вбудований пошук YouTube/SoundCloud, обрізка (Trim), SponsorBlock, Loudness Normalization, Cookies, редактор тегів і обкладинок, синхронізація плейлистів, аналізатор місця й статистика, бекап JSON, **QR-передача ПК ↔ Телефон по Wi-Fi** і 6 мов з автовизначенням.

## 📥 Завантаження

- **Windows 10/11:** [`SaveNook.exe`](https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook.exe) *(за потреби: `winget install Gyan.FFmpeg DenoLand.Deno`)*
- **Android 7.0+ (сучасні телефони, менший розмір):** [`SaveNook-arm64.apk`](https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook-arm64.apk) *(рекомендовано)*
- **Android 7.0+ (усі пристрої):** [`SaveNook.apk`](https://github.com/shemeliakroman/savenook/releases/latest/download/SaveNook.apk)

## ☕ Підтримати автора

Якщо SaveNook економить тобі час — можеш пригостити автора кавою на [Ko-fi](https://ko-fi.com/romashka12) ❤️

## 📄 Ліцензія

Код для Windows: [MIT](../LICENSE) © 2026 Shemeliak Roman. Android-додаток: **GPL-3.0**.
