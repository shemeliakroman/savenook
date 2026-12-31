# SaveNook `v3.6.1` — План виправлень і хотфіксів

> Статус: **✅ виконано у `v3.6.1`** (усі 6 пунктів реалізовано на Android + Windows).

---

## 1. Фікс помилки `Postprocessing: Error opening output files: Function not implemented` при увімкненому `Loudnorm` (Android + Windows)
**Проблема:**
- Якщо в Налаштуваннях увімкнено **«Автовирівнювання гучності (Loudnorm)»** разом із вшиванням обкладинки та тегів (`--embed-metadata` / `--embed-thumbnail`, які увімкнені за замовчуванням), завантаження аудіо падає на етапі постпроцесингу:
  - на **Android** (FFmpeg 7.1): `Postprocessing: Error opening output files: Function not implemented` (`AVERROR(ENOSYS)`);
  - на **Windows** (FFmpeg 8/9+): `Postprocessing: Error opening output files: Invalid argument` (`AVERROR(EINVAL)`).
- Причина: у [DownloadManager.kt](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/android/app/src/main/java/com/shemeliak/ytdownloader/DownloadManager.kt#L1343-L1345), [desktop_app.py](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/desktop_app.py#L900-L901) та [yt_downloader.py](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/yt_downloader.py#L3286-L3287) передається глобальний префікс `ffmpeg:-af loudnorm=I=-14:TP=-1.5:LRA=11`, через що `yt-dlp` застосовує аудіофільтр `-af` також під час `FFmpegMetadata` та `EmbedThumbnail`, які працюють у режимі `-c copy` (FFmpeg забороняє одночасно фільтрацію і streamcopy).

**Виправлення:**
- Замінити `--postprocessor-args "ffmpeg:-af loudnorm=I=-14:TP=-1.5:LRA=11"` на **`"ExtractAudio+ffmpeg:-af loudnorm=I=-14:TP=-1.5:LRA=11"`** у всіх трьох місцях (`DownloadManager.kt`, `desktop_app.py`, `yt_downloader.py`), щоб фільтр `loudnorm` застосовувався виключно на етапі `FFmpegExtractAudio` і не заважав `FFmpegMetadata` / `EmbedThumbnail`.
- Також перевірити перенесення тимчасової папки `staging/jobs` у `DownloadManager.kt` на внутрішній `cacheDir` (швидший ext4/f2fs без обмежень FUSE/sdcardfs).

---

## 2. Неперекладені ключі інтерфейсу (сирі назви `group_list`, `swipe_act_*` тощо — Android + Windows)
**Проблема (зі скрінів + аудит усіх динамічних ключів):**
- У рядку групування Бібліотеки на Android і Windows відображаються сирі ключі **`group_list`**, **`group_folders`**, **`group_artists`** (у словниках були `group_all`, `group_folder`, `group_artist`).
- У Налаштуваннях свайпів Android відображаються сирі ключі **`swipe_act_play_next`**, **`swipe_act_favorite`**, **`swipe_act_playlist`** (у словниках були `swipe_act_next`, `swipe_act_fav`, `swipe_act_pl`).
- Додатково аудит динамічних викликів знайшов ще 5 таких самих розбіжностей:
  - **`fx_8d`** (у пресетах ефектів на Android + Windows — у словниках було `fx_space8d`);
  - **`playlist_select_all`** та **`playlist_deselect_all`** (у вибірковому завантаженні плейлистів на Android + Windows);
  - **`float_perm_ok`** та **`float_perm_grant`** (у картці дозволу плаваючої кнопки Android — у словниках було `floating_perm_ok` / `floating_perm_grant`).

**Виправлення:**
- Уніфікувати всі ключі та додати відсутні переклади в усіх 6 мовах (`uk`, `en`, `pl`, `de`, `es`, `fr`) у [I18n.kt](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/android/app/src/main/java/com/shemeliak/ytdownloader/I18n.kt) та [i18n.py](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/i18n.py).
- Посилити автотест `verify` перевіркою всіх динамічних ключів (з кортежів, масивів і тернарних виразів), щоб жоден сирий ключ більше не міг потрапити в реліз.

---

## 3. Повністю вирізати «Спеціальні можливості» (`AccessibilityService`) з Android-версії
**Проблема:**
- Android 13–15 / HyperOS блокує ввімкнення `AccessibilityService` для додатків, встановлених через APK («Обмежене налаштування»), а наявність `BIND_ACCESSIBILITY_SERVICE` у маніфесті додатково тригерить Google Play Protect.

**Виправлення:**
- Повністю видалити `OneClickAccessibilityService.kt`, `res/xml/accessibility_service_config.xml`, декларацію сервісу в [AndroidManifest.xml](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/android/app/src/main/AndroidManifest.xml) та рядок `accessibility_service_desc` у [strings.xml](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/android/app/src/main/res/values/strings.xml).
- Прибрати з Налаштувань Android крок «2. Спец. можливості» та підказку про «Обмежені налаштування» (залишити лише простий дозвіл «Показ поверх інших додатків» для плаваючої кнопки, яка відкриватиме швидку шторку / миттєве скачування за скопійованим посиланням із буфера, без жодних спец. можливостей).
- Прибрати перевірки `isAccessibilityEnabled()` і `accessibilityPermGranted` із [MainViewModel.kt](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/android/app/src/main/java/com/shemeliak/ytdownloader/MainViewModel.kt), [MainActivity.kt](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/android/app/src/main/java/com/shemeliak/ytdownloader/MainActivity.kt) та [FloatingDownloadService.kt](file:///C:/Users/sheme/.gemini/antigravity/scratch/yt-downloader/android/app/src/main/java/com/shemeliak/ytdownloader/FloatingDownloadService.kt).

---

## 4. Красива швидка анімація входу (Splash Overlay) під час завантаження бібліотеки (Android + Windows)
**Ідея:**
- Замість короткого миготіння порожнього списку при запуску (особливо коли стартовий екран — «Бібліотека») показати швидку, стильну фірмову анімацію входу, за час якої бібліотека й міні-плеєр встигають повністю провантажитись у фоні.

**Реалізація:**
- **Дизайн у стилі обраної теми:** фон під збережену тему користувача (без білого/чорного спалаху), плавна поява **обраної іконки SaveNook** (з 7 варіантів) із м'яким пульсуючим акцентним сяйвом, виїзд назви **SaveNook** і компактний живий індикатор-хвиля знизу (адаптується під *Заокруглений / Квадратний* стиль і *Шрифт*).
- **Розумна синхронізація з завантаженням бібліотеки:** анімація триває мінімум `~450 мс` і завершується одразу, щойно завершиться перше завантаження бібліотеки (`initialLibraryLoaded == true` на Android / перша відповідь `/api/state` + `/api/library` на Windows), з верхнім запобіжником `~1.2 с`, після чого плавно розчиняється (`220 мс` fade + scale) прямо на вже готову заповнену бібліотеку.
- Поважає режим **«Менше анімацій»** (`reduced_motion` — швидке спокійне згасання без стрибка).

---

## 5. Інтерактивна виїзна шторка «Далі в черзі» для ВСІХ 4 стилів плеєра (з перемикачем у Налаштуваннях, Android + Windows)
**Ідея (як на скріні YT Music):**
- Додати **інтерактивну 1:1 свайп-шторку «Далі в черзі»** в **усі 4 макети плеєра** (*SaveNook Класичний, Дека, Стрім, Арт*): тягнеш пальцем угору за компактну нижню паличку з назвою наступного треку (або тапаєш по ній) — і плавно за пальцем із красивою анімацією виїжджає список інших пісень прямо на екрані плеєра.
- Додати **перемикач у Налаштуваннях плеєра / Студії** (`player_up_next_drawer`: увімк./вимк.), щоб за бажанням її можна було повністю прибрати для максимально мінімалістичного вигляду.

**Реалізація:**
- **1:1 анімація за пальцем для всіх 4 стилів (Android `Animatable` + `VelocityTracker` / Windows плавна CSS-шторка):**
  - Коли тягнеш нижню паличку вгору, верхня частина плеєра м'яко стискається догори (обкладинка акуратно згортається у компактний верхній блок, другорядні кнопки ховаються, а **назва треку, повзунок і кнопки `🔀 ⏮ ▶/❚❚ ⏭ 🔁` залишаються зверху** прямо як у YouTube Music!).
  - Акуратна інтеграція під кожен стиль (*Класичний*, кольорова нижня панель у *Деці*, нативна нижня плашка у *Стрімі*, контрастний нижній хендл над доком в *Арті*).
  - Потягнув униз за шапку шторки (або натиснув «Назад») — шторка плавно з'їжджає вниз, і повертається повний плеєр (без конфлікту зі свайпом закриття самого плеєра).
- **Зручний список треків усередині шторки (локальна бібліотека замість онлайн-рекомендацій):**
  - Швидкі фільтр-чіпи зверху: **«Черга»**, **«Усі треки»**, **«Улюблені ❤️»**, **«Цей виконавець»**, **«Перемішати»**.
  - Картки треків із мініатюрою (на поточному треку — жива іконка еквалайзера поверх обкладинки, як у YT Music), назвою, виконавцем, тривалістю, миттєвим перемиканням по кліку та можливістю перетягування порядку (`=`).
  - Адаптується під усі 17 тем, режим **Скло / Blur** та форму **Заокруглений / Квадратний**.

---

## 6. Згортання / розгортання панелі групування в Бібліотеці (Android + Windows)
**Проблема (зі скріна):**
- Другий рядок із чіпами групування (*Список / Папки / Виконавці / Нещодавні / Топ*) постійно займає місце над списком треків, навіть коли користувач ним не користується.

**Виправлення:**
- Зробити панель групування **згортаємою / розгортаємою** (плавна `AnimatedVisibility` на Android і плавне розкриття на Windows) із компактною кнопкою-перемикачем (іконка групування/папок у рядку інструментів Бібліотеки з акцентною підсвіткою, коли панель відкрита або активний режим групування).
- Запам'ятовувати стан (згорнута/розгорнута) у налаштуваннях — за замовчуванням можна тримати згорнутою (або розгортати по кліку), щоб на екрані вміщалося ще більше пісень.




