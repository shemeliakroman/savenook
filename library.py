"""Local media library manager for YT Downloader."""
import ctypes
from ctypes import wintypes
import hashlib
import io
import json
import os
import re
import shutil
import subprocess
import threading
import time
import urllib.request
from pathlib import Path

from PIL import Image

import platform as _plat_mod
import platforms as sn_platforms

VIDEO_EXTS = {".mp4", ".mkv", ".webm", ".mov", ".avi", ".m4v"}
AUDIO_EXTS = {".mp3", ".m4a", ".opus", ".flac", ".wav", ".ogg", ".aac"}
MEDIA_EXTS = VIDEO_EXTS | AUDIO_EXTS
SKIP_EXTS = {".part", ".ytdl", ".tmp"}
NO_WINDOW = 0x08000000 if os.name == "nt" else 0
THUMB_SIZE = (480, 270)
THUMB_SIZE_SQUARE = (640, 640)

_ID_SUFFIX_RE = re.compile(r"\s*\[[A-Za-z0-9_-]{8,15}\]$")
_YT_ID_RE = re.compile(r"\[([A-Za-z0-9_-]{11})\]$")
_DUP_COPY_RE = re.compile(r"(?:\s*\(\d+\)|\s*-\s*copy|_\d{4})$", re.I)
_TITLE_JUNK_RE = re.compile(
    r"\s*[\(\[]\s*(?:official\s*(?:music\s*)?video|official\s*audio|lyric\s*video|lyrics|"
    r"audio|hd|4k|mv|visualizer|music\s*video|remastered(?:\s*\d{4})?)\s*[\)\]]",
    re.I,
)


def make_id(path):
    norm = os.path.normcase(os.path.abspath(path)).encode("utf-8")
    return hashlib.sha1(norm).hexdigest()[:12]


def compute_quick_fingerprint(path):
    """Fast content fingerprint: file size + SHA-1 of first 16 KB & last 16 KB (<1 ms)."""
    try:
        size = os.path.getsize(path)
        if size <= 0:
            return ""
        h = hashlib.sha1()
        chunk = 16 * 1024
        with open(path, "rb") as f:
            h.update(f.read(chunk))
            if size > chunk:
                f.seek(max(0, size - chunk))
                h.update(f.read(chunk))
        h.update(str(size).encode("ascii"))
        return f"{size}:{h.hexdigest()[:16]}"
    except OSError:
        return ""


def normalize_filename_for_dup(name):
    low = os.path.basename(str(name or "")).strip().lower()
    stem, ext = os.path.splitext(low)
    clean_stem = _DUP_COPY_RE.sub("", stem).strip()
    return clean_stem + ext


def normalize_title_for_dup(raw):
    s = _TITLE_JUNK_RE.sub("", str(raw or "")).lower()
    s = re.sub(r"\s*\(\d+\)$", "", s)
    s = re.sub(r"[^\w]+", " ", s, flags=re.UNICODE).strip()
    return s


def find_ffprobe(ffmpeg):
    if ffmpeg:
        cand = Path(ffmpeg).with_name("ffprobe.exe" if os.name == "nt" else "ffprobe")
        if cand.exists():
            return str(cand)
    return shutil.which("ffprobe")


def format_resolution(height):
    try:
        h = int(height or 0)
    except Exception:
        return ""
    if h <= 0:
        return ""
    if h >= 4320:
        return "8K"
    if h >= 2160:
        return "4K"
    if h >= 1440:
        return "2K"
    return f"{h}p"


def clean_title(path):
    stem = Path(path).stem
    cleaned = _ID_SUFFIX_RE.sub("", stem).strip()
    return cleaned or stem


def extract_yt_id(path_or_url):
    text = str(path_or_url or "")
    m = re.search(r"(?:v=|youtu\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})", text)
    if m:
        return m.group(1)
    stem = Path(text).stem
    m = _YT_ID_RE.search(stem)
    return m.group(1) if m else None


def probe_media(path, ffprobe):
    if not ffprobe or not os.path.exists(path):
        return {}
    try:
        r = subprocess.run(
            [ffprobe, "-v", "error", "-show_format", "-show_streams", "-of", "json", path],
            capture_output=True,
            timeout=12,
            creationflags=NO_WINDOW,
        )
        if r.returncode != 0 or not r.stdout:
            return {}
        data = json.loads(r.stdout.decode("utf-8", errors="replace"))
    except Exception:
        return {}

    fmt = data.get("format") or {}
    streams = data.get("streams") or []
    tags = {str(k).lower(): str(v) for k, v in (fmt.get("tags") or {}).items()}

    duration = None
    try:
        d = float(fmt.get("duration") or 0)
        if d > 0:
            duration = int(round(d))
    except Exception:
        pass

    has_video = False
    resolution = ""
    for st in streams:
        ctype = st.get("codec_type")
        disp = st.get("disposition") or {}
        if ctype == "video" and not disp.get("attached_pic"):
            has_video = True
            h = st.get("height")
            if h and not resolution:
                resolution = format_resolution(h)
            if duration is None:
                try:
                    sd = float(st.get("duration") or 0)
                    if sd > 0:
                        duration = int(round(sd))
                except Exception:
                    pass

    if not has_video:
        br = fmt.get("bit_rate")
        if not br:
            for st in streams:
                if st.get("codec_type") == "audio" and st.get("bit_rate"):
                    br = st.get("bit_rate")
                    break
        try:
            kbps = int(float(br) // 1000) if br else 0
            if kbps > 0:
                resolution = f"{kbps} kbps"
        except Exception:
            pass

    title = tags.get("title", "").strip()
    artist = (tags.get("artist") or tags.get("album_artist") or "").strip()
    url = ""
    for key in ("purl", "comment"):
        val = tags.get(key, "").strip()
        if val.startswith("http://") or val.startswith("https://"):
            m = re.search(r"https?://\S+", val)
            if m:
                url = m.group(0)
                break

    return {
        "duration": duration,
        "resolution": resolution,
        "title": title,
        "artist": artist,
        "url": url or None,
        "has_video": has_video,
    }


def _save_cropped_thumb(raw_bytes, out_jpg, square=False):
    if not raw_bytes:
        return False
    img = Image.open(io.BytesIO(raw_bytes))
    img.load()
    img = img.convert("RGB")
    tw, th = THUMB_SIZE_SQUARE if square else THUMB_SIZE
    r = max(tw / img.width, th / img.height)
    nw, nh = max(tw, int(img.width * r + 0.5)), max(th, int(img.height * r + 0.5))
    img = img.resize((nw, nh), Image.LANCZOS)
    left = (nw - tw) // 2
    top = (nh - th) // 2
    cropped = img.crop((left, top, left + tw, top + th))
    out_jpg.parent.mkdir(parents=True, exist_ok=True)
    cropped.save(out_jpg, "JPEG", quality=87 if square else 84, optimize=True)
    return True


def _run_ffmpeg_frame(ffmpeg, args):
    try:
        r = subprocess.run(
            [ffmpeg, "-y", "-v", "error"] + args,
            capture_output=True,
            timeout=12,
            creationflags=NO_WINDOW,
        )
        if r.returncode == 0 and r.stdout:
            return r.stdout
    except Exception:
        pass
    return b""


def generate_thumb(path, kind, out_jpg, ffmpeg, duration=None):
    out_jpg = Path(out_jpg)
    if not ffmpeg or not os.path.exists(path):
        return None
    raw = b""
    if kind == "audio":
        raw = _run_ffmpeg_frame(
            ffmpeg,
            ["-i", path, "-an", "-map", "0:v:0", "-frames:v", "1",
             "-f", "image2pipe", "-vcodec", "mjpeg", "pipe:1"],
        )
    else:
        seek = min(5, int((duration or 10) * 0.15))
        if seek > 0:
            raw = _run_ffmpeg_frame(
                ffmpeg,
                ["-ss", str(seek), "-i", path, "-map", "0:v:0", "-frames:v", "1",
                 "-f", "image2pipe", "-vcodec", "mjpeg", "pipe:1"],
            )
        if not raw:
            raw = _run_ffmpeg_frame(
                ffmpeg,
                ["-i", path, "-map", "0:v:0", "-frames:v", "1",
                 "-f", "image2pipe", "-vcodec", "mjpeg", "pipe:1"],
            )
    if raw:
        try:
            if _save_cropped_thumb(raw, out_jpg, square=(kind == "audio")):
                return out_jpg.name
        except Exception:
            pass
    return None


def _download_yt_thumb(url_or_path, out_jpg, square=False):
    vid = extract_yt_id(url_or_path)
    if not vid:
        return None
    try:
        req = urllib.request.Request(
            f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg",
            headers={"User-Agent": "SaveNook/3.3"},
        )
        with urllib.request.urlopen(req, timeout=8) as resp:
            blob = resp.read()
        if _save_cropped_thumb(blob, Path(out_jpg), square=square):
            return Path(out_jpg).name
    except Exception:
        pass
    return None


def send_to_recycle_bin(path):
    if not path or not os.path.exists(path):
        return True
    norm = os.path.normpath(os.path.abspath(path))
    if os.name == "nt":
        try:
            class SHFILEOPSTRUCTW(ctypes.Structure):
                _fields_ = [
                    ("hwnd", wintypes.HWND),
                    ("wFunc", wintypes.UINT),
                    ("pFrom", wintypes.LPCWSTR),
                    ("pTo", wintypes.LPCWSTR),
                    ("fFlags", wintypes.WORD),
                    ("fAnyOperationsAborted", wintypes.BOOL),
                    ("hNameMappings", ctypes.c_void_p),
                    ("lpszProgressTitle", wintypes.LPCWSTR),
                ]

            FO_DELETE = 3
            FOF_SILENT = 0x0004
            FOF_NOCONFIRMATION = 0x0010
            FOF_ALLOWUNDO = 0x0040
            FOF_NOERRORUI = 0x0400

            buf = ctypes.create_unicode_buffer(norm + "\0\0")
            op = SHFILEOPSTRUCTW()
            op.hwnd = None
            op.wFunc = FO_DELETE
            op.pFrom = ctypes.cast(buf, wintypes.LPCWSTR)
            op.pTo = None
            op.fFlags = FOF_ALLOWUNDO | FOF_NOCONFIRMATION | FOF_NOERRORUI | FOF_SILENT
            op.fAnyOperationsAborted = False
            op.hNameMappings = None
            op.lpszProgressTitle = None

            rc = ctypes.windll.shell32.SHFileOperationW(ctypes.byref(op))
            if rc == 0 and not op.fAnyOperationsAborted:
                return True
        except Exception:
            pass
    try:
        os.remove(norm)
        return True
    except OSError:
        return False


def _norm_folder(folder):
    return os.path.normpath(os.path.abspath(folder))


class Library:
    def __init__(self, app_dir):
        self.app_dir = Path(app_dir)
        self.db_path = self.app_dir / "library.json"
        self.thumbs_dir = self.app_dir / "thumbs"
        self.thumbs_dir.mkdir(parents=True, exist_ok=True)
        self._lock = threading.Lock()
        self.folders = []
        self.items = []
        self._by_id = {}
        self.playlists = []
        self.synced_playlists = []
        self.history = []
        self.custom_order = []
        self.last_import_skipped = 0
        self.stats = {"downloads_total": 0, "listen_seconds": 0, "channel_plays": {}}

    def load(self):
        with self._lock:
            self.folders = []
            self.items = []
            self._by_id = {}
            self.playlists = []
            self.synced_playlists = []
            self.history = []
            self.custom_order = []
            self.stats = {"downloads_total": 0, "listen_seconds": 0, "channel_plays": {}}
            if not self.db_path.exists():
                return
            try:
                data = json.loads(self.db_path.read_text("utf-8"))
                if not isinstance(data, dict):
                    return
                seen_f = set()
                for f in data.get("folders") or []:
                    if isinstance(f, str) and f.strip():
                        nf = _norm_folder(f)
                        key = os.path.normcase(nf)
                        if key not in seen_f:
                            seen_f.add(key)
                            self.folders.append(nf)
                for it in data.get("items") or []:
                    if isinstance(it, dict) and it.get("id") and it.get("path"):
                        it.setdefault("last_pos", 0.0)
                        it.setdefault("favorite", False)
                        it.setdefault("platform", "")
                        it.setdefault("fingerprint", "")
                        it.setdefault("play_count", 0)
                        it.setdefault("last_played_at", 0.0)
                        self.items.append(it)
                        self._by_id[it["id"]] = it
                for pl in data.get("playlists") or []:
                    if isinstance(pl, dict) and pl.get("id") and pl.get("name"):
                        pl.setdefault("item_ids", [])
                        self.playlists.append(pl)
                for sp in data.get("synced_playlists") or []:
                    if isinstance(sp, dict) and sp.get("id") and sp.get("url"):
                        self.synced_playlists.append(sp)
                for h in data.get("history") or []:
                    if isinstance(h, dict) and h.get("url"):
                        self.history.append(h)
                for cid in data.get("custom_order") or []:
                    if isinstance(cid, str) and cid:
                        self.custom_order.append(cid)
                st = data.get("stats")
                if isinstance(st, dict):
                    self.stats = {
                        "downloads_total": int(st.get("downloads_total") or 0),
                        "listen_seconds": int(st.get("listen_seconds") or 0),
                        "channel_plays": dict(st.get("channel_plays") or {}),
                    }
            except Exception:
                pass

    def save(self):
        with self._lock:
            self._save_locked()

    def _save_locked(self):
        try:
            self.app_dir.mkdir(parents=True, exist_ok=True)
            payload = {
                "version": 3,
                "folders": list(self.folders),
                "items": list(self.items),
                "playlists": list(self.playlists),
                "synced_playlists": list(self.synced_playlists),
                "history": list(self.history[:200]),
                "custom_order": list(self.custom_order),
                "stats": dict(self.stats),
            }
            tmp = self.db_path.with_suffix(".tmp")
            tmp.write_text(json.dumps(payload, ensure_ascii=False, indent=2), "utf-8")
            os.replace(tmp, self.db_path)
        except Exception:
            pass

    def _add_folder_locked(self, folder):
        if not folder:
            return
        nf = _norm_folder(folder)
        key = os.path.normcase(nf)
        if all(os.path.normcase(f) != key for f in self.folders):
            self.folders.append(nf)

    def add_folder(self, folder):
        with self._lock:
            self._add_folder_locked(folder)
            self._save_locked()

    def _upsert_locked(self, item):
        iid = item["id"]
        if iid in self._by_id:
            self._by_id[iid].update(item)
            return self._by_id[iid]
        self.items.append(item)
        self._by_id[iid] = item
        return item

    def add_from_download(self, filepath, info_dict, mode, ffmpeg):
        if not filepath or not os.path.exists(filepath):
            return None
        path = os.path.normpath(os.path.abspath(filepath))
        iid = make_id(path)
        ext = Path(path).suffix.lstrip(".").upper()
        ext_low = Path(path).suffix.lower()
        kind = "audio" if (mode == "audio" or ext_low in AUDIO_EXTS) else "video"
        info = info_dict or {}

        try:
            size = os.path.getsize(path)
        except OSError:
            size = 0

        title = (info.get("title") or "").strip() or clean_title(path)
        channel = (info.get("uploader") or info.get("channel") or info.get("artist") or "").strip()
        duration = None
        try:
            if info.get("duration"):
                duration = int(round(float(info["duration"])))
        except Exception:
            pass

        resolution = ""
        if kind == "video":
            resolution = format_resolution(info.get("height"))
        else:
            abr = info.get("abr") or info.get("tbr")
            try:
                if abr and float(abr) > 0:
                    resolution = f"{int(round(float(abr)))} kbps"
            except Exception:
                pass

        url = info.get("webpage_url") or info.get("original_url") or None
        if isinstance(url, str) and not url.startswith(("http://", "https://")):
            url = None

        if duration is None or not resolution:
            probed = probe_media(path, find_ffprobe(ffmpeg))
            if duration is None:
                duration = probed.get("duration")
            if not resolution:
                resolution = probed.get("resolution") or ""
            if not channel and probed.get("artist"):
                channel = probed["artist"]
            if not url and probed.get("url"):
                url = probed["url"]

        item = {
            "id": iid,
            "path": path,
            "kind": kind,
            "title": title,
            "channel": channel,
            "duration": duration,
            "ext": ext,
            "resolution": resolution,
            "size": size,
            "url": url,
            "thumb": None,
            "added_at": time.time(),
            "favorite": False,
            "platform": info.get("platform") or (sn_platforms.detect_platform(url)["id"] if url else ""),
            "fingerprint": compute_quick_fingerprint(path),
        }

        with self._lock:
            existing = self._by_id.get(iid)
            if existing:
                if existing.get("thumb"):
                    item["thumb"] = existing["thumb"]
                item["favorite"] = bool(existing.get("favorite", False))
            stored = self._upsert_locked(item)
            self._save_locked()

        out_jpg = self.thumbs_dir / f"{iid}.jpg"
        thumb_name = None
        if not out_jpg.exists():
            thumb_name = generate_thumb(path, kind, out_jpg, ffmpeg, duration=duration)
            if not thumb_name:
                thumb_name = _download_yt_thumb(url or path, out_jpg, square=(kind == "audio"))
        else:
            thumb_name = out_jpg.name

        if thumb_name:
            with self._lock:
                stored["thumb"] = thumb_name
                self._save_locked()
        return dict(stored)

    def _iter_media_files(self, folder, max_depth=2):
        root = _norm_folder(folder)
        if not os.path.isdir(root):
            return
        base_depth = root.rstrip(os.sep).count(os.sep)
        for dirpath, dirnames, filenames in os.walk(root):
            cur_depth = dirpath.rstrip(os.sep).count(os.sep) - base_depth
            dirnames[:] = [d for d in dirnames if not d.startswith(".")]
            if cur_depth >= max_depth:
                dirnames[:] = []
            for fn in filenames:
                low = fn.lower()
                ext = os.path.splitext(low)[1]
                if ext in SKIP_EXTS or ext not in MEDIA_EXTS:
                    continue
                if low.endswith(".part") or ".part." in low:
                    continue
                yield os.path.join(dirpath, fn)

    def _is_duplicate_file(self, norm_path, size, kind, title, duration, url, fp):
        iid = make_id(norm_path)
        norm_name = normalize_filename_for_dup(norm_path)
        norm_title = normalize_title_for_dup(title)
        url_key = self._canonical_media_key(url) if url else ""
        yt_id = extract_yt_id(url or norm_path)
        with self._lock:
            snap = list(self.items)
        for ex in snap:
            ex_path = ex.get("path") or ""
            if ex.get("id") == iid or os.path.normcase(ex_path) == os.path.normcase(norm_path):
                return True
            if not ex_path or not os.path.exists(ex_path):
                continue
            ex_fp = ex.get("fingerprint") or ""
            if fp and ex_fp and ex_fp == fp:
                return True
            if size > 0 and int(ex.get("size") or 0) == size:
                if normalize_filename_for_dup(ex_path) == norm_name:
                    return True
                if fp and not ex_fp:
                    ex_fp = compute_quick_fingerprint(ex_path)
                    if ex_fp:
                        with self._lock:
                            if ex["id"] in self._by_id:
                                self._by_id[ex["id"]]["fingerprint"] = ex_fp
                        if ex_fp == fp:
                            return True
            if ex.get("kind") == kind:
                if url_key and ex.get("url") and self._canonical_media_key(ex["url"]) == url_key:
                    return True
                if yt_id and (extract_yt_id(ex.get("url") or "") == yt_id or extract_yt_id(ex_path) == yt_id):
                    return True
                if len(norm_title) >= 4 and normalize_title_for_dup(ex.get("title")) == norm_title:
                    ex_dur = ex.get("duration") or 0
                    if not duration or not ex_dur or abs(int(ex_dur) - int(duration)) <= 2:
                        return True
        return False

    def scan_folder(self, folder, ffmpeg, on_progress=None, cancel_event=None, mark_local=True):
        if not folder or not os.path.isdir(folder):
            self.last_import_skipped = 0
            return 0
        self.add_folder(folder)
        ffprobe = find_ffprobe(ffmpeg)
        added = 0
        skipped_dup = 0
        scanned = 0

        for path in self._iter_media_files(folder, max_depth=2):
            if cancel_event and cancel_event.is_set():
                break
            scanned += 1
            norm_path = os.path.normpath(os.path.abspath(path))
            iid = make_id(norm_path)

            with self._lock:
                existing = self._by_id.get(iid)
                needs_meta = existing is None
                needs_thumb = (
                    existing is None
                    or not existing.get("thumb")
                    or not (self.thumbs_dir / existing["thumb"]).exists()
                )

            if not needs_meta and not needs_thumb:
                try:
                    sz = os.path.getsize(norm_path)
                    with self._lock:
                        if existing["size"] != sz:
                            existing["size"] = sz
                except OSError:
                    pass
                continue

            ext_low = Path(norm_path).suffix.lower()
            ext = ext_low.lstrip(".").upper()
            kind = "video" if ext_low in VIDEO_EXTS else "audio"

            if needs_meta:
                try:
                    st = os.stat(norm_path)
                    size = st.st_size
                    mtime = st.st_mtime
                except OSError:
                    continue
                if size <= 0:
                    continue
                fp = compute_quick_fingerprint(norm_path)
                quick_title = clean_title(norm_path)
                vid = extract_yt_id(norm_path)
                quick_url = f"https://www.youtube.com/watch?v={vid}" if (vid and _YT_ID_RE.search(Path(norm_path).stem)) else None
                if self._is_duplicate_file(norm_path, size, kind, quick_title, 0, quick_url, fp):
                    skipped_dup += 1
                    continue

                probed = probe_media(norm_path, ffprobe)
                title = probed.get("title") or quick_title
                channel = probed.get("artist") or ""
                duration = probed.get("duration")
                resolution = probed.get("resolution") or ""
                url = probed.get("url") or quick_url
                if self._is_duplicate_file(norm_path, size, kind, title, duration or 0, url, fp):
                    skipped_dup += 1
                    continue

                out_jpg = self.thumbs_dir / f"{iid}.jpg"
                thumb_name = out_jpg.name if out_jpg.exists() else generate_thumb(
                    norm_path, kind, out_jpg, ffmpeg, duration=duration
                )
                item = {
                    "id": iid,
                    "path": norm_path,
                    "kind": kind,
                    "title": title,
                    "channel": channel,
                    "duration": duration,
                    "ext": ext,
                    "resolution": resolution,
                    "size": size,
                    "url": url,
                    "thumb": thumb_name,
                    "added_at": mtime,
                    "favorite": False,
                    "platform": "device" if (mark_local and not url) else (sn_platforms.detect_platform(url)["id"] if url else ""),
                    "fingerprint": fp,
                }
                with self._lock:
                    self._upsert_locked(item)
                added += 1
            else:
                out_jpg = self.thumbs_dir / f"{iid}.jpg"
                thumb_name = generate_thumb(
                    norm_path, existing["kind"], out_jpg, ffmpeg, duration=existing.get("duration")
                )
                if thumb_name:
                    with self._lock:
                        existing["thumb"] = thumb_name

            if on_progress:
                on_progress(added, scanned)
            if added > 0 and added % 15 == 0:
                self.save()

        self.last_import_skipped = skipped_dup
        self.save()
        return added

    def import_files(self, paths, ffmpeg, on_progress=None, cancel_event=None):
        ffprobe = find_ffprobe(ffmpeg)
        added = 0
        skipped_dup = 0
        scanned = 0
        for path in (paths or []):
            if cancel_event and cancel_event.is_set():
                break
            if not path or not os.path.isfile(path):
                continue
            ext_low = Path(path).suffix.lower()
            if ext_low not in VIDEO_EXTS and ext_low not in AUDIO_EXTS:
                continue
            if path.lower().endswith(".part"):
                continue
            scanned += 1
            norm_path = os.path.normpath(os.path.abspath(path))
            iid = make_id(norm_path)
            with self._lock:
                existing = self._by_id.get(iid)
                needs_meta = existing is None
                needs_thumb = (
                    existing is None
                    or not existing.get("thumb")
                    or not (self.thumbs_dir / existing["thumb"]).exists()
                )
            if not needs_meta and not needs_thumb:
                skipped_dup += 1
                continue
            kind = "video" if ext_low in VIDEO_EXTS else "audio"
            ext = ext_low.lstrip(".").upper()
            if needs_meta:
                try:
                    st = os.stat(norm_path)
                    size = st.st_size
                    mtime = st.st_mtime
                except OSError:
                    continue
                if size <= 0:
                    continue
                fp = compute_quick_fingerprint(norm_path)
                quick_title = clean_title(norm_path)
                vid = extract_yt_id(norm_path)
                quick_url = f"https://www.youtube.com/watch?v={vid}" if (vid and _YT_ID_RE.search(Path(norm_path).stem)) else None
                if self._is_duplicate_file(norm_path, size, kind, quick_title, 0, quick_url, fp):
                    skipped_dup += 1
                    continue
                probed = probe_media(norm_path, ffprobe)
                title = probed.get("title") or quick_title
                channel = probed.get("artist") or ""
                duration = probed.get("duration")
                resolution = probed.get("resolution") or ""
                url = probed.get("url") or quick_url
                if self._is_duplicate_file(norm_path, size, kind, title, duration or 0, url, fp):
                    skipped_dup += 1
                    continue
                out_jpg = self.thumbs_dir / f"{iid}.jpg"
                thumb_name = out_jpg.name if out_jpg.exists() else generate_thumb(
                    norm_path, kind, out_jpg, ffmpeg, duration=duration
                )
                item = {
                    "id": iid,
                    "path": norm_path,
                    "kind": kind,
                    "title": title,
                    "channel": channel,
                    "duration": duration,
                    "ext": ext,
                    "resolution": resolution,
                    "size": size,
                    "url": url,
                    "thumb": thumb_name,
                    "added_at": mtime,
                    "favorite": False,
                    "platform": "device",
                    "fingerprint": fp,
                }
                with self._lock:
                    self._upsert_locked(item)
                added += 1
            else:
                out_jpg = self.thumbs_dir / f"{iid}.jpg"
                thumb_name = generate_thumb(
                    norm_path, existing["kind"], out_jpg, ffmpeg, duration=existing.get("duration")
                )
                if thumb_name:
                    with self._lock:
                        existing["thumb"] = thumb_name
            if on_progress:
                on_progress(added, scanned)
            if added > 0 and added % 15 == 0:
                self.save()
        self.last_import_skipped = skipped_dup
        self.save()
        return added

    def refresh_all(self, ffmpeg, on_progress=None, cancel_event=None):
        missing = 0
        with self._lock:
            folders = list(self.folders)
            for it in self.items:
                p = it["path"]
                if os.path.exists(p):
                    try:
                        it["size"] = os.path.getsize(p)
                    except OSError:
                        pass
                else:
                    missing += 1
        self.save()

        added = 0
        for folder in folders:
            if cancel_event and cancel_event.is_set():
                break
            added += self.scan_folder(folder, ffmpeg, on_progress=on_progress, cancel_event=cancel_event)
        return added, missing

    def remove(self, item_id, delete_file=False):
        with self._lock:
            it = self._by_id.pop(item_id, None)
            if not it:
                return False
            self.items = [x for x in self.items if x.get("id") != item_id]
            thumb = it.get("thumb")
            path = it.get("path")
            self._save_locked()

        if thumb:
            try:
                tpath = self.thumbs_dir / thumb
                if tpath.exists():
                    tpath.unlink()
            except OSError:
                pass
        if delete_file and path and os.path.exists(path):
            send_to_recycle_bin(path)
        return True

    def get(self, item_id):
        with self._lock:
            it = self._by_id.get(item_id)
            return dict(it) if it else None

    def record_track_played(self, item_id):
        with self._lock:
            it = self._by_id.get(item_id)
            if not it:
                return
            it["play_count"] = int(it.get("play_count") or 0) + 1
            it["last_played_at"] = time.time()
            self._save_locked()

    def list_items(self, kind="all", query="", sort="newest", playlist_id=None, source="all", group_by="none"):
        q = (query or "").strip().lower()
        with self._lock:
            pl_set = None
            if playlist_id:
                pl = next((p for p in self.playlists if p.get("id") == playlist_id), None)
                pl_set = set(pl.get("item_ids") or []) if pl else set()
            order_map = {cid: idx for idx, cid in enumerate(self.custom_order)}
            snapshot = [dict(it) for it in self.items]

        out = []
        for it in snapshot:
            if pl_set is not None and it.get("id") not in pl_set:
                continue
            if kind in ("video", "audio") and it.get("kind") != kind:
                continue
            if kind == "favorites" and not it.get("favorite"):
                continue
            if source == "downloaded" and it.get("platform") == "device":
                continue
            if source == "device" and it.get("platform") != "device":
                continue
            if q:
                hay = f"{it.get('title', '')} {it.get('channel', '')} {it.get('ext', '')} {os.path.basename(it.get('path', ''))}".lower()
                if q not in hay:
                    continue
            it["exists"] = os.path.exists(it["path"])
            out.append(it)

        if group_by == "recent":
            rec = [x for x in out if float(x.get("last_played_at") or 0) > 0]
            if rec:
                rec.sort(key=lambda x: float(x.get("last_played_at") or 0), reverse=True)
                return rec
        elif group_by == "top":
            top = [x for x in out if int(x.get("play_count") or 0) > 0]
            if top:
                top.sort(key=lambda x: int(x.get("play_count") or 0), reverse=True)
                return top

        if sort == "oldest":
            out.sort(key=lambda x: x.get("added_at") or 0)
        elif sort == "name":
            out.sort(key=lambda x: (x.get("title") or "").lower())
        elif sort == "size":
            out.sort(key=lambda x: x.get("size") or 0, reverse=True)
        elif sort == "custom":
            out.sort(key=lambda x: (order_map.get(x["id"], 10**9), -(x.get("added_at") or 0)))
        else:
            out.sort(key=lambda x: x.get("added_at") or 0, reverse=True)
        return out

    def has_device_items(self):
        with self._lock:
            return any(it.get("platform") == "device" for it in self.items)

    def reorder_items(self, from_id, to_id, visible_ids):
        if from_id == to_id:
            return
        with self._lock:
            known = set(self.custom_order)
            for vid in visible_ids:
                if vid not in known:
                    self.custom_order.append(vid)
                    known.add(vid)
            for it in self.items:
                if it["id"] not in known:
                    self.custom_order.append(it["id"])
                    known.add(it["id"])
            vis_set = set(visible_ids)
            vis_positions = [idx for idx, cid in enumerate(self.custom_order) if cid in vis_set]
            reordered = list(visible_ids)
            if from_id not in reordered or to_id not in reordered:
                return
            fi = reordered.index(from_id)
            ti = reordered.index(to_id)
            moved = reordered.pop(fi)
            reordered.insert(ti, moved)
            if len(vis_positions) == len(reordered):
                for pos_i, cid in zip(vis_positions, reordered):
                    self.custom_order[pos_i] = cid
            self._save_locked()

    def set_favorite_batch(self, ids, fav=True):
        id_set = set(ids or [])
        if not id_set:
            return
        with self._lock:
            for it in self.items:
                if it["id"] in id_set:
                    it["favorite"] = bool(fav)
            self._save_locked()

    def add_items_to_playlist(self, pl_id, ids):
        with self._lock:
            pl = next((p for p in self.playlists if p.get("id") == pl_id), None)
            if not pl:
                return False
            cur = pl.setdefault("item_ids", [])
            for iid in (ids or []):
                if iid in self._by_id and iid not in cur:
                    cur.append(iid)
            self._save_locked()
            return True

    def rename_playlist(self, pl_id, new_name):
        clean = str(new_name or "").strip()[:60]
        if not clean:
            return False
        with self._lock:
            pl = next((p for p in self.playlists if p.get("id") == pl_id), None)
            if not pl:
                return False
            pl["name"] = clean
            self._save_locked()
            return True

    def remove_items_batch(self, ids, delete_file=False):
        for iid in list(ids or []):
            self.remove(iid, delete_file=delete_file)

    # ------------------------------------------------------------ favorites & playlists
    def toggle_favorite(self, item_id):
        with self._lock:
            it = self._by_id.get(item_id)
            if not it:
                return False
            it["favorite"] = not bool(it.get("favorite", False))
            val = it["favorite"]
            self._save_locked()
            return val

    def list_playlists(self):
        with self._lock:
            return [dict(p, item_ids=list(p.get("item_ids") or [])) for p in self.playlists]

    def create_playlist(self, name):
        clean = str(name or "").strip()[:60]
        if not clean:
            return None
        pid = hashlib.sha1(f"{clean}:{time.time()}".encode("utf-8")).hexdigest()[:10]
        pl = {"id": pid, "name": clean, "item_ids": []}
        with self._lock:
            self.playlists.append(pl)
            self._save_locked()
        return dict(pl)

    def delete_playlist(self, pl_id):
        with self._lock:
            before = len(self.playlists)
            self.playlists = [p for p in self.playlists if p.get("id") != pl_id]
            if len(self.playlists) != before:
                self._save_locked()
                return True
        return False

    def add_to_playlist(self, pl_id, item_id):
        with self._lock:
            pl = next((p for p in self.playlists if p.get("id") == pl_id), None)
            if not pl or item_id not in self._by_id:
                return False
            ids = pl.setdefault("item_ids", [])
            if item_id not in ids:
                ids.append(item_id)
                self._save_locked()
            return True

    def remove_from_playlist(self, pl_id, item_id):
        with self._lock:
            pl = next((p for p in self.playlists if p.get("id") == pl_id), None)
            if not pl:
                return False
            ids = pl.setdefault("item_ids", [])
            if item_id in ids:
                ids.remove(item_id)
                self._save_locked()
                return True
        return False

    # ------------------------------------------------------------ synced playlists & archive
    def list_synced_playlists(self):
        with self._lock:
            return [dict(sp) for sp in self.synced_playlists]

    def add_synced_playlist(self, title, url, folder, mode="audio", fmt="MP3", quality="best"):
        u = str(url or "").strip()
        if not u:
            return None
        sp_id = hashlib.sha1(u.encode("utf-8")).hexdigest()[:10]
        with self._lock:
            ex = next((x for x in self.synced_playlists if x.get("id") == sp_id), None)
            if ex:
                ex.update(title=title or ex.get("title") or u, folder=folder, mode=mode, format=fmt, quality=quality)
                self._save_locked()
                return dict(ex)
            sp = {
                "id": sp_id,
                "title": (title or u)[:80],
                "url": u,
                "folder": folder,
                "mode": mode,
                "format": fmt,
                "quality": str(quality),
                "last_sync": 0,
            }
            self.synced_playlists.append(sp)
            self._save_locked()
            return dict(sp)

    def remove_synced_playlist(self, sp_id):
        with self._lock:
            before = len(self.synced_playlists)
            self.synced_playlists = [x for x in self.synced_playlists if x.get("id") != sp_id]
            if len(self.synced_playlists) != before:
                self._save_locked()
                return True
        return False

    def mark_synced(self, sp_id):
        with self._lock:
            sp = next((x for x in self.synced_playlists if x.get("id") == sp_id), None)
            if sp:
                sp["last_sync"] = time.time()
                self._save_locked()

    def archive_path(self, sp_id):
        d = self.app_dir / "archives"
        d.mkdir(parents=True, exist_ok=True)
        return d / f"{sp_id}.txt"

    # ------------------------------------------------------------ history, duplicate guard & stats
    @staticmethod
    def _canonical_media_key(url):
        u = str(url or "").strip()
        if not u:
            return ""
        yt = extract_yt_id(u)
        if yt:
            return f"yt:{yt}"
        m = re.search(r"open\.spotify\.com/(?:intl-[a-z-]+/)?(track|album|playlist)/([A-Za-z0-9]+)", u, re.I)
        if m:
            return f"sp:{m.group(1).lower()}:{m.group(2)}"
        m = re.search(r"deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(track|album|playlist)/(\d+)", u, re.I)
        if m:
            return f"dz:{m.group(1).lower()}:{m.group(2)}"
        return re.sub(r"[?#].*$", "", u).rstrip("/").lower()

    def find_duplicate(self, url, hint_title="", mode=""):
        key = self._canonical_media_key(url)
        yt_id = key[3:] if key.startswith("yt:") else extract_yt_id(url)
        norm_hint = normalize_title_for_dup(hint_title)
        with self._lock:
            snap = list(self.items)
        if key:
            for it in snap:
                if not os.path.exists(it.get("path", "")):
                    continue
                if mode and it.get("kind") != mode:
                    continue
                if it.get("url") and self._canonical_media_key(it["url"]) == key:
                    return dict(it)
                if yt_id and (extract_yt_id(it.get("url") or "") == yt_id or extract_yt_id(it.get("path", "")) == yt_id):
                    return dict(it)
        if len(norm_hint) >= 4:
            for it in snap:
                if not os.path.exists(it.get("path", "")):
                    continue
                if mode and it.get("kind") != mode:
                    continue
                if normalize_title_for_dup(it.get("title")) == norm_hint:
                    return dict(it)
        return None

    def record_history(self, url, title, platform="", mode="video", fmt="MP4"):
        u = str(url or "").strip()
        if not u:
            return
        entry = {
            "url": u,
            "title": (title or u)[:120],
            "platform": platform or sn_platforms.detect_platform(u)["id"],
            "ts": time.time(),
            "mode": mode,
            "format": fmt,
        }
        with self._lock:
            self.history.insert(0, entry)
            del self.history[200:]
            self._save_locked()

    def list_history(self):
        with self._lock:
            return [dict(h) for h in self.history]

    def clear_history(self):
        with self._lock:
            self.history.clear()
            self._save_locked()

    def record_download_stat(self, count=1):
        with self._lock:
            self.stats["downloads_total"] = int(self.stats.get("downloads_total") or 0) + max(0, int(count))
            self._save_locked()

    def record_play_stats(self, channel, seconds):
        sec = int(max(0, round(float(seconds or 0))))
        if sec <= 0:
            return
        with self._lock:
            self.stats["listen_seconds"] = int(self.stats.get("listen_seconds") or 0) + sec
            ch = (channel or "").strip()
            if ch:
                cp = self.stats.setdefault("channel_plays", {})
                cp[ch] = int(cp.get(ch) or 0) + sec
            self._save_locked()

    def get_stats(self):
        with self._lock:
            cp = self.stats.get("channel_plays") or {}
            top = sorted(cp.items(), key=lambda kv: kv[1], reverse=True)[:5]
            return {
                "downloads_total": max(int(self.stats.get("downloads_total") or 0), len(self.items)),
                "listen_seconds": int(self.stats.get("listen_seconds") or 0),
                "top_artists": top,
            }

    def storage_breakdown(self):
        v_bytes = v_count = a_bytes = a_count = 0
        largest = []
        with self._lock:
            snap = list(self.items)
        for it in snap:
            p = it.get("path", "")
            if not p or not os.path.exists(p):
                continue
            try:
                sz = os.path.getsize(p)
            except OSError:
                sz = int(it.get("size") or 0)
            if it.get("kind") == "audio":
                a_bytes += sz
                a_count += 1
            else:
                v_bytes += sz
                v_count += 1
            largest.append({"id": it["id"], "title": it.get("title") or os.path.basename(p), "size": sz, "kind": it.get("kind", "video")})
        largest.sort(key=lambda x: x["size"], reverse=True)
        return {
            "video_bytes": v_bytes,
            "video_count": v_count,
            "audio_bytes": a_bytes,
            "audio_count": a_count,
            "cache_bytes": self.cache_size_bytes(),
            "largest": largest[:8],
        }

    # ------------------------------------------------------------ tag & cover editor
    def edit_item_tags(self, item_id, title, channel, cover_path=None, ffmpeg=None):
        with self._lock:
            it = self._by_id.get(item_id)
            if not it:
                return False
            path = it["path"]
            kind = it.get("kind", "video")
            it["title"] = (title or "").strip() or it["title"]
            it["channel"] = (channel or "").strip()
            new_title = it["title"]
            new_channel = it["channel"]
            self._save_locked()

        cover_bytes = None
        if cover_path and os.path.exists(cover_path):
            try:
                cover_bytes = Path(cover_path).read_bytes()
                out_jpg = self.thumbs_dir / f"{item_id}.jpg"
                if _save_cropped_thumb(cover_bytes, out_jpg, square=(kind == "audio")):
                    with self._lock:
                        if item_id in self._by_id:
                            self._by_id[item_id]["thumb"] = out_jpg.name
                            self._save_locked()
            except Exception:
                cover_bytes = None

        if ffmpeg and path and os.path.exists(path):
            ext = Path(path).suffix.lower()
            if ext in (".mp3", ".m4a", ".flac", ".mp4", ".mkv", ".opus", ".ogg"):
                out_tmp = path + ".tagtmp" + ext
                cov_tmp = None
                try:
                    cmd = [ffmpeg, "-y", "-v", "error", "-i", path]
                    can_cov = bool(cover_bytes) and kind == "audio" and ext in (".mp3", ".m4a", ".flac")
                    if can_cov:
                        import tempfile
                        fd, cov_tmp = tempfile.mkstemp(suffix=".jpg", prefix="sn_ed_")
                        with os.fdopen(fd, "wb") as f:
                            f.write(cover_bytes)
                        cmd += ["-i", cov_tmp, "-map", "0:a", "-map", "1:v", "-c:a", "copy", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic"]
                        if ext == ".mp3":
                            cmd += ["-id3v2_version", "3"]
                    else:
                        cmd += ["-c", "copy"]
                    cmd += ["-metadata", f"title={new_title}", "-metadata", f"artist={new_channel}", out_tmp]
                    r = subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=30, creationflags=NO_WINDOW)
                    if r.returncode == 0 and os.path.exists(out_tmp) and os.path.getsize(out_tmp) > 0:
                        os.replace(out_tmp, path)
                        with self._lock:
                            if item_id in self._by_id:
                                self._by_id[item_id]["size"] = os.path.getsize(path)
                                self._save_locked()
                except Exception:
                    pass
                finally:
                    for fp in (cov_tmp, out_tmp):
                        if fp and os.path.exists(fp):
                            try:
                                os.remove(fp)
                            except OSError:
                                pass
        return True

    # ------------------------------------------------------------ lightweight backup
    def export_backup(self, out_path):
        with self._lock:
            payload = {
                "app": "SaveNook",
                "version": 3,
                "exported_at": time.time(),
                "items": [
                    {
                        "title": it.get("title", ""),
                        "channel": it.get("channel", ""),
                        "kind": it.get("kind", "video"),
                        "url": it.get("url") or "",
                        "favorite": bool(it.get("favorite", False)),
                    }
                    for it in self.items
                    if it.get("url")
                ],
                "playlists": [
                    {
                        "name": pl.get("name", ""),
                        "urls": [
                            self._by_id[iid]["url"]
                            for iid in (pl.get("item_ids") or [])
                            if iid in self._by_id and self._by_id[iid].get("url")
                        ],
                    }
                    for pl in self.playlists
                ],
                "synced_playlists": list(self.synced_playlists),
                "history": list(self.history[:100]),
            }
        Path(out_path).write_text(json.dumps(payload, ensure_ascii=False, indent=2), "utf-8")
        return len(payload["items"])

    def import_backup(self, in_path):
        data = json.loads(Path(in_path).read_text("utf-8"))
        if not isinstance(data, dict):
            raise ValueError("Invalid backup file")
        existing_keys = set()
        with self._lock:
            for it in self.items:
                if it.get("url"):
                    existing_keys.add(self._canonical_media_key(it["url"]))
        missing_urls = []
        fav_keys = set()
        for entry in data.get("items") or []:
            u = (entry.get("url") or "").strip()
            if not u:
                continue
            ck = self._canonical_media_key(u)
            if entry.get("favorite"):
                fav_keys.add(ck)
            if ck not in existing_keys:
                missing_urls.append(u)

        pl_added = 0
        sp_added = 0
        fav_restored = 0
        hist_added = 0
        with self._lock:
            url_to_id = {}
            for it in self.items:
                if it.get("url"):
                    ck = self._canonical_media_key(it["url"])
                    url_to_id[ck] = it["id"]
                    if ck in fav_keys and not it.get("favorite"):
                        it["favorite"] = True
                        fav_restored += 1

            pl_by_name = {p.get("name", "").lower(): p for p in self.playlists}
            for pl in data.get("playlists") or []:
                nm = (pl.get("name") or "").strip()
                if not nm:
                    continue
                matched_ids = []
                for u in (pl.get("urls") or []):
                    ck = self._canonical_media_key(u)
                    iid = url_to_id.get(ck)
                    if iid and iid not in matched_ids:
                        matched_ids.append(iid)
                existing_pl = pl_by_name.get(nm.lower())
                if existing_pl is not None:
                    cur_ids = list(existing_pl.get("item_ids") or [])
                    added_here = False
                    for iid in matched_ids:
                        if iid not in cur_ids:
                            cur_ids.append(iid)
                            added_here = True
                    if added_here:
                        existing_pl["item_ids"] = cur_ids
                        pl_added += 1
                elif matched_ids:
                    pid = hashlib.sha1(f"{nm}:{time.time()}:{pl_added}".encode("utf-8")).hexdigest()[:10]
                    new_pl = {"id": pid, "name": nm[:60], "item_ids": matched_ids}
                    self.playlists.append(new_pl)
                    pl_by_name[nm.lower()] = new_pl
                    pl_added += 1

            have_sp_ids = {s.get("id") for s in self.synced_playlists}
            for sp in data.get("synced_playlists") or []:
                u = (sp.get("url") or "").strip()
                if not u:
                    continue
                sp_id = hashlib.sha1(u.encode("utf-8")).hexdigest()[:10]
                if sp_id in have_sp_ids:
                    continue
                self.synced_playlists.append({
                    "id": sp_id,
                    "title": (sp.get("title") or u)[:80],
                    "url": u,
                    "folder": sp.get("folder") or str(Path.home() / "Downloads"),
                    "mode": sp.get("mode") or "audio",
                    "format": sp.get("format") or "MP3",
                    "quality": str(sp.get("quality") or "best"),
                    "last_sync": 0,
                })
                have_sp_ids.add(sp_id)
                sp_added += 1

            have_hist = {(self._canonical_media_key(h.get("url") or ""), str(h.get("title") or "")) for h in self.history}
            for h in (data.get("history") or [])[:100]:
                if not isinstance(h, dict):
                    continue
                hu = (h.get("url") or "").strip()
                if not hu:
                    continue
                ht = (h.get("title") or hu)[:160]
                hkey = (self._canonical_media_key(hu), ht)
                if hkey in have_hist:
                    continue
                self.history.append({
                    "url": hu,
                    "title": ht,
                    "platform": h.get("platform") or "",
                    "mode": h.get("mode") or "video",
                    "format": h.get("format") or "",
                    "ts": float(h.get("ts") or time.time()),
                })
                have_hist.add(hkey)
                hist_added += 1
            if hist_added:
                self.history.sort(key=lambda x: float(x.get("ts") or 0), reverse=True)
                self.history = self.history[:200]
            self._save_locked()
        return {
            "missing_urls": missing_urls,
            "playlists_added": pl_added,
            "synced_added": sp_added,
            "favorites_restored": fav_restored,
            "history_added": hist_added,
        }

    def count(self):
        with self._lock:
            return len(self.items)

    def set_position(self, item_id, pos_sec, duration=None, save_now=True):
        """Persist playback resume point for items >= 60s; reset near start or end."""
        with self._lock:
            it = self._by_id.get(item_id)
            if not it:
                return False
            dur = float(duration if duration else (it.get("duration") or 0))
            pos = max(0.0, float(pos_sec or 0.0))
            if dur < 60.0 or pos < 5.0 or pos >= dur * 0.95 or (dur - pos) <= 10.0:
                new_val = 0.0
            else:
                new_val = round(pos, 1)
            if abs(float(it.get("last_pos") or 0.0) - new_val) < 0.5:
                return False
            it["last_pos"] = new_val
            if save_now:
                self._save_locked()
            return True

    def cache_size_bytes(self):
        total = 0
        for d in (self.thumbs_dir, self.app_dir / "remux_cache", self.app_dir / "lyrics", self.app_dir / "waveforms"):
            if d.exists():
                for p in d.rglob("*"):
                    if p.is_file():
                        try:
                            total += p.stat().st_size
                        except OSError:
                            pass
        return total

    def clear_cache(self):
        removed = 0
        for d in (self.thumbs_dir, self.app_dir / "remux_cache", self.app_dir / "lyrics", self.app_dir / "waveforms"):
            if d.exists():
                for p in d.rglob("*"):
                    if p.is_file():
                        try:
                            removed += p.stat().st_size
                            p.unlink()
                        except OSError:
                            pass
        with self._lock:
            for it in self.items:
                it["thumb"] = None
            self._save_locked()
        return removed

    def thumb_path(self, item):
        if not item:
            return None
        name = item.get("thumb")
        if not name:
            return None
        p = self.thumbs_dir / name
        return p if p.exists() else None
