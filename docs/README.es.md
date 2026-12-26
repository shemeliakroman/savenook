# YT Downloader

<p align="center">
  <img src="../icon.png" width="110" alt="logo">
</p>

<p align="center">
  <a href="../README.md">🇬🇧 English</a> ·
  <a href="README.uk.md">🇺🇦 Українська</a> ·
  <a href="README.pl.md">🇵🇱 Polski</a> ·
  <a href="README.de.md">🇩🇪 Deutsch</a> ·
  🇪🇸 <b>Español</b> ·
  <a href="README.fr.md">🇫🇷 Français</a>
</p>

<p align="center">
  <b>Aplicación sencilla para Windows y Android: video y audio de YouTube en un clic + biblioteca y reproductor integrados.</b><br>
  Pega un enlace (o Comparte desde YouTube) → elige la calidad → Descargar → mira o escucha directamente en la app.
</p>

<p align="center">
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe"><img src="https://img.shields.io/badge/Windows-.exe-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows EXE"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk"><img src="https://img.shields.io/badge/Android-.apk-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android APK"></a>
  <a href="https://github.com/shemeliakroman/yt-downloader/releases/latest"><img src="https://img.shields.io/github/v/release/shemeliakroman/yt-downloader?label=Versi%C3%B3n&style=for-the-badge&color=e5383b" alt="release"></a>
  <img src="https://img.shields.io/github/license/shemeliakroman/yt-downloader?style=for-the-badge" alt="license">
  <a href="https://ko-fi.com/romashka12"><img src="https://img.shields.io/badge/Ko--fi-Apoyar-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Ko-fi"></a>
</p>

<p align="center">
  <img src="screenshot.png" width="46%" alt="download tab">
  &nbsp;
  <img src="library.png" width="46%" alt="library tab">
</p>

## ✨ Características

- 🖥️ **Windows (`.exe`) y 📱 Android (`.apk`)**: interfaz oscura nativa con las mismas funciones en PC y móvil
- 📲 **Compartir desde YouTube en Android**: pulsa **Compartir → YT Downloader** directamente en la app de YouTube; incluye `yt-dlp`, `FFmpeg` y `QuickJS` dentro del `.apk` y guarda en `Downloads/YTDownloader`
- 🎬 **Video hasta 4K / 8K**: MP4, MKV, WEBM
- 🎵 **Solo audio**: MP3 (hasta 320 kbps), M4A, OPUS, FLAC, WAV
- 📚 **Biblioteca integrada**: todo lo descargado se añade automáticamente, y también puedes agregar y escanear cualquier carpeta; portadas, búsqueda, filtros (Todos / Video / Audio), ordenación y eliminación
- ▶️ **Reproductor integrado**:
  - **Video** — pantalla completa real sin barras fijas con ocultamiento automático de controles, avance, velocidad 0.5x–2x, subtítulos, lista de reproducción, giro de pantalla en Android y atajos en Windows (`Space`, `←/→`, `J/L`, `M`, `F`, `N/P`)
  - **Audio** — mini-reproductor compacto en la parte inferior (avance instantáneo, sigue sonando al descargar o cambiar de pestaña, se pausa al desconectar auriculares y nunca se inicia solo al conectarlos)
- ⚡ **Inicio rápido**: carga del motor en segundo plano, vista previa instantánea de YouTube (oEmbed) y 4 fragmentos en paralelo
- ⌨️ **Atajos de teclado en cualquier distribución (Windows)**: `Ctrl+V/C/X/A/Z`, `Space` (play/pausa), `Ctrl+1/2` (pestañas), `Ctrl+F` (buscar)
- 🌍 **6 idiomas de interfaz** (detección automática): Español, English, Українська, Polski, Deutsch, Français
- 📋 **Pegado desde el portapapeles** y **varios enlaces a la vez**
- 📂 **Listas de reproducción** + incrustación de **portada, etiquetas y subtítulos**
- 📺 **Modo de compatibilidad** (H.264) para televisores y teléfonos antiguos
- 🔄 **Actualización automática** de `yt-dlp` directamente desde la app

## 📥 Instalación

### 📱 Android (`.apk`, Android 7.0+)

1. Descarga **[`YT-Downloader.apk`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.apk)** en tu teléfono desde el [último lanzamiento](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Abre el archivo `.apk` (si Android lo solicita, permite *Instalar aplicaciones desconocidas* para tu navegador o gestor de archivos).
3. ¡Listo! Todo (`yt-dlp`, `FFmpeg`, `QuickJS`) ya viene integrado en el APK — pega un enlace o usa **Compartir → YT Downloader** desde la app de YouTube.

### 🖥️ Windows 10 / 11 (`.exe`)

1. Descarga **[`YT-Downloader.exe`](https://github.com/shemeliakroman/yt-downloader/releases/latest/download/YT-Downloader.exe)** desde el [último lanzamiento](https://github.com/shemeliakroman/yt-downloader/releases/latest).
2. Ejecútalo — no requiere instalación.
3. Componentes para todas las funciones en Windows:
   - **FFmpeg** — necesario para convertir audio (MP3, M4A, OPUS, FLAC, WAV), el reproductor de audio integrado, unir video y audio, miniaturas y calidad superior a 720p.
   - **Deno** — requerido por YouTube en PC para ofrecer todos los formatos y alta resolución.
   Si falta alguno, aparecerá el botón **Instalar** abajo (`winget`), o instálalo manualmente:
   ```powershell
   winget install Gyan.FFmpeg DenoLand.Deno
   ```

> [!NOTE]
> Ni el `.exe` ni el `.apk` están firmados con un certificado comercial de pago, por lo que Windows SmartScreen o Android Play Protect pueden mostrar un aviso. Descárgalos solo desde la página oficial de [Releases](https://github.com/shemeliakroman/yt-downloader/releases/latest); el código fuente es abierto y puedes [compilarlo tú mismo](#-compilar-desde-el-código).

## ☕ Apoyar al autor

Si la aplicación te resulta útil, puedes invitarle un café al autor en [Ko-fi](https://ko-fi.com/romashka12) ❤️

## 🛠️ Compilar desde el código

**Windows (Python 3.10+):**
```powershell
git clone https://github.com/shemeliakroman/yt-downloader.git
cd yt-downloader
pip install -r requirements.txt
python yt_downloader.py        # ejecutar sin compilar
.\build.bat                    # compilar dist\YT-Downloader.exe
```

**Android (JDK 17 + Android SDK 35):**
```powershell
cd android
.\gradlew.bat assembleRelease  # genera android\app\build\outputs\apk\release\app-release.apk
```

## ⚖️ Aviso legal

Esta aplicación está pensada para **uso personal**: guardar tus propios videos, contenido con licencias libres (Creative Commons, etc.) o material para el que tengas permiso. Respeta los [Términos de servicio de YouTube](https://www.youtube.com/t/terms) y las leyes de derechos de autor de tu país. El autor no se responsabiliza del uso que se le dé.

Tecnologías utilizadas: [yt-dlp](https://github.com/yt-dlp/yt-dlp), [CustomTkinter](https://github.com/TomSchimansky/CustomTkinter), [youtubedl-android](https://github.com/yausername/youtubedl-android), [AndroidX Media3](https://developer.android.com/media/media3), [FFmpeg](https://ffmpeg.org), [Deno](https://deno.com).

## 📄 Licencia

El código de escritorio se distribuye bajo licencia [MIT](../LICENSE) © 2026 Shemeliak Roman. La aplicación Android (`android/` y `YT-Downloader.apk`) incluye `youtubedl-android` y `FFmpeg` y se distribuye bajo **GPL-3.0**.
