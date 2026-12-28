# 🩹 Файл виправлень — SaveNook `v3.3.2`

> **Статус:** заплановано (аудит підтверджено в коді)  
> **Базова версія:** `v3.3.1`  
> **Оновлено:** 2026-12-28

---

## 🔴 1. Найсерйозніші баги

- [ ] **Windows-автооновлення приймає недокачаний EXE** (`desktop_app.py`, `yt_downloader.py`, `MainViewModel.kt`): перевіряти `done == Content-Length / asset.size` та SHA-256 `digest` з GitHub Releases API замість лише `>= 1 МБ` + `MZ`.
- [ ] **Завантаження показує `✅` і збільшує лічильник без файлу на диску** (`desktop_app.py`): перевіряти `os.path.exists(fp)` і `os.path.getsize(fp) > 0` перед додаванням в `ok_paths`, бібліотеку та лічильник `downloads`.
- [ ] **Імпорт резервної копії (Windows + Android)** (`library.py`, `LibraryRepo.kt`): не залишати назавжди порожні плейлисти — при повторному імпорті дозаповнювати існуючі плейлисти, а також відновлювати `favorite` та `history`.

---

## 🟠 2. Інші підтверджені баги (Windows + Android)

- [ ] **Після скасування поточного завантаження черга зависає** (`desktop_app.py`, `yt_downloader.py`): у гілці `DownloadCancelled` викликати `_maybe_next_queue(allow_power=False)`.
- [ ] **HTTP-сервер плеєра неправильно обробляє `Range: bytes=-N`** (`desktop_app.py`): виправити порядок розбору суфіксного діапазону (за аналогією з `_parse_range` у `player.py`).
- [ ] **Міграція з `YTDownloader` пропускає бібліотеку, якщо вже існує `settings.json`** (`yt_downloader.py`): мігрувати `settings.json`, `library.json`, `yt-dlp.pyz` і `thumbs` незалежно по кожному відсутньому файлу з маркером `.migrated`.
- [ ] **Wi-Fi передача може звітувати про успіх після неповного файлу** (`WifiTransferServer.kt`, `desktop_app.py`): перевіряти `len > 0 && left == 0L` на `/api/upload` та звіряти розмір з `Content-Length` / `item.sizeBytes` при pull-завантаженні.

---

## ⚙️ 3. GitHub Actions CI

- [ ] **Оновити `.github/workflows/release.yml`:** замінити `dist/YT-Downloader.exe` → `dist/SaveNook.exe`, додати `fail_on_unmatched_files: true` і зафіксувати використання Python 3.12 із `setup-python@v5`.

---

## 🧪 4. Автотести для `v3.3.2`

- [ ] Додати регресійні тести на кожен із пунктів вище перед публікацією `v3.3.2`.
