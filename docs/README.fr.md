# YT Downloader

<p align="center">
  <img src="../icon.png" width="110" alt="logo">
</p>

<p align="center">
  <a href="../README.md">🇬🇧 English</a> ·
  <a href="README.uk.md">🇺🇦 Українська</a> ·
  <a href="README.pl.md">🇵🇱 Polski</a> ·
  <a href="README.de.md">🇩🇪 Deutsch</a> ·
  <a href="README.es.md">🇪🇸 Español</a> ·
  🇫🇷 <b>Français</b>
</p>

<p align="center">
  <b>Application simple pour Windows et Android afin de télécharger vidéo et audio YouTube en un clic — avec bibliothèque et lecteur intégrés.</b><br>
  Collez un lien (ou Partagez depuis YouTube) → choisissez la qualité → Télécharger → regardez ou écoutez directement dans l'application.
</p>

<p align="center">
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe"><img src="https://img.shields.io/badge/Windows-.exe-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows EXE"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk"><img src="https://img.shields.io/badge/Android-.apk-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android APK"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest"><img src="https://img.shields.io/github/v/release/shemeliakroman/yt-downloader?label=Version&style=for-the-badge&color=e5383b" alt="release"></a>
  <img src="https://img.shields.io/github/license/shemeliakroman/yt-downloader?style=for-the-badge" alt="license">
  <a href="https://ko-fi.com/romashka12"><img src="https://img.shields.io/badge/Ko--fi-Soutenir-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi"></a>
</p>

<p align="center">
  <img src="screenshot.png" width="46%" alt="download tab">
  &nbsp;
  <img src="library.png" width="46%" alt="library tab">
</p>

## ✨ Fonctionnalités

- 🖥️ **Windows (`.exe`) &amp; 📱 Android (`.apk`)** : interface sombre native avec toutes les fonctionnalités sur PC comme sur mobile
- 📲 **Partage YouTube sur Android** : appuyez sur **Partager → YT Downloader** directement dans l'application YouTube ; `yt-dlp`, `FFmpeg` et `QuickJS` sont intégrés dans l'`.apk` et les fichiers sont enregistrés dans `Downloads/YTDownloader`
- 🎬 **Vidéo jusqu'à 4K / 8K** : MP4, MKV, WEBM
- 🎵 **Audio seul** : MP3 (jusqu'à 320 kbps), M4A, OPUS, FLAC, WAV
- 📚 **Bibliothèque intégrée** : tous vos téléchargements y apparaissent automatiquement, et vous pouvez analyser n'importe quel dossier ; pochettes, recherche, filtres (Tous / Vidéo / Audio), tri et suppression
- ▶️ **Lecteur intégré** :
  - **Vidéo** — vrai plein écran sans barres fixes avec masquage automatique des contrôles, avance, vitesse 0.5x–2x, sous-titres, playlist, rotation d'écran sur Android et raccourcis sur Windows (`Space`, `←/→`, `J/L`, `M`, `F`, `N/P`)
  - **Audio** — mini-lecteur compact en bas de l'application (avance instantanée, continue de jouer pendant les téléchargements et le changement d'onglet, se met en pause au débranchement du casque sans jamais démarrer tout seul au branchement)
- ⚡ **Démarrage rapide** : chargement du moteur en arrière-plan, aperçu YouTube instantané (oEmbed) et téléchargement sur 4 flux parallèles
- ⌨️ **Raccourcis clavier sur toute disposition (Windows)** : `Ctrl+V/C/X/A/Z`, `Space` (lecture/pause), `Ctrl+1/2` (onglets), `Ctrl+F` (recherche)
- 🌍 **6 langues d'interface** (détection automatique) : Français, English, Українська, Polski, Deutsch, Español
- 📋 **Collage rapide** et **plusieurs liens à la fois**
- 📂 **Playlists** + intégration de **la pochette, des tags et des sous-titres**
- 📺 **Mode compatibilité** (H.264) pour anciens téléviseurs et téléphones
- 🔄 **Mise à jour automatique** de `yt-dlp` directement dans l'application

## 📥 Installation

### 📱 Android (`.apk`, Android 7.0+)

1. Téléchargez **[`YT-Downloader.apk`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk)** sur votre téléphone depuis la [dernière version](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Ouvrez le fichier `.apk` (si Android le demande, autorisez *l'installation d'applications inconnues* pour votre navigateur ou gestionnaire de fichiers).
3. C'est prêt ! Tout (`yt-dlp`, `FFmpeg`, `QuickJS`) est déjà inclus dans l'APK — collez un lien ou choisissez **Partager → YT Downloader** depuis l'application YouTube.

### 🖥️ Windows 10 / 11 (`.exe`)

1. Téléchargez **[`YT-Downloader.exe`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe)** depuis la [dernière version](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Lancez-le — aucune installation requise.
3. Composants pour profiter de toutes les fonctions sur Windows :
   - **FFmpeg** — nécessaire pour la conversion audio (MP3, M4A, OPUS, FLAC, WAV), le lecteur audio intégré, la fusion vidéo/audio, les miniatures et la qualité supérieure à 720p.
   - **Deno** — requis par YouTube sur PC pour accéder à tous les formats et hautes résolutions.
   S'il en manque un, un bouton **Installer** apparaît en bas (`winget`), ou installez-les manuellement :
   ```powershell
   winget install Gyan.FFmpeg DenoLand.Deno
   ```

> [!NOTE]
> Ni le `.exe` ni l'`.apk` ne sont signés par un certificat commercial payant ; Windows SmartScreen ou Android Play Protect peuvent donc afficher un avertissement. Téléchargez uniquement depuis la page officielle [Releases](https://github.com/shemeliakroman/yt-downloader/releases/latest) ; le code source est ouvert et vous pouvez [tout compiler vous-même](#-compiler-depuis-le-code).

## ☕ Soutenir l'auteur

Si cette application vous est utile, vous pouvez offrir un café à l'auteur sur [Ko-fi](https://ko-fi.com/romashka12) ❤️

## 🛠️ Compiler depuis le code

**Windows (Python 3.10+) :**
```powershell
git clone https://github.com/shemeliakroman/yt-downloader.git
cd yt-downloader
pip install -r requirements.txt
python yt_downloader.py        # lancer sans compiler
.\build.bat                    # compiler dist\YT-Downloader.exe
```

**Android (JDK 17 + Android SDK 35) :**
```powershell
cd android
.\gradlew.bat assembleRelease  # génère android\app\build\outputs\apk\release\app-release.apk
```

## ⚖️ Avertissement

Cette application est destinée à un **usage personnel** : sauvegarder vos propres vidéos, des contenus sous licence libre (Creative Commons, etc.) ou des médias que vous êtes autorisé à télécharger. Veuillez respecter les [Conditions d'utilisation de YouTube](https://www.youtube.com/t/terms) et le droit d'auteur de votre pays. L'auteur décline toute responsabilité quant à son utilisation.

Basé sur : [yt-dlp](https://github.com/yt-dlp/yt-dlp), [CustomTkinter](https://github.com/TomSchimansky/CustomTkinter), [youtubedl-android](https://github.com/yausername/youtubedl-android), [AndroidX Media3](https://developer.android.com/media/media3), [FFmpeg](https://ffmpeg.org), [Deno](https://deno.com).

## 📄 Licence

Le code source desktop est sous licence [MIT](../LICENSE) © 2026 Shemeliak Roman. L'application Android (`android/` et `YT-Downloader.apk`) intègre `youtubedl-android` &amp; `FFmpeg` et est distribuée sous **GPL-3.0**.
