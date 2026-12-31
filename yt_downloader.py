"""SaveNook — download video/audio from YouTube, Spotify, SoundCloud, TikTok & more."""
import copy
import ctypes
from ctypes import wintypes
import functools
import io
import json
import os
import queue
import random
import re
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import tkinter as tk
from tkinter import filedialog, messagebox
import urllib.parse
import urllib.request
import webbrowser
from pathlib import Path

if os.name == "nt":
    import winsound

import i18n
from i18n import LANGS, detect_lang, get_lang, set_lang, t
from library import Library, extract_yt_id, make_id, _save_cropped_thumb
import lyrics as sn_lyrics
import platforms
from player import AudioEngine, EQ_PRESETS, LanTransferServer, MediaServer
import qr_gen
import themes
import win_native

APP_NAME = "SaveNook"
APP_VERSION = "3.6.1"
REPO = "shemeliakroman/savenook"
KOFI_URL = "https://ko-fi.com/romashka12"
_APPDATA_ROOT = Path(os.environ.get("APPDATA", str(Path.home())))
LEGACY_APP_DIR = _APPDATA_ROOT / "YTDownloader"
APP_DIR = _APPDATA_ROOT / "SaveNook"


def migrate_legacy_appdata(legacy_dir, new_dir):
    """Copy missing settings, library, thumbs, and yt-dlp.pyz from legacy YTDownloader folder once."""
    legacy_dir = Path(legacy_dir)
    new_dir = Path(new_dir)
    new_dir.mkdir(parents=True, exist_ok=True)
    if not legacy_dir.exists() or legacy_dir.resolve() == new_dir.resolve():
        return False
    marker = new_dir / ".legacy_migrated"
    if marker.exists():
        return False
    copied = False
    for name in ("settings.json", "library.json", "yt-dlp.pyz"):
        src = legacy_dir / name
        dst = new_dir / name
        if src.is_file() and not dst.exists():
            try:
                shutil.copy2(src, dst)
                copied = True
            except OSError:
                pass
    src_thumbs = legacy_dir / "thumbs"
    dst_thumbs = new_dir / "thumbs"
    if src_thumbs.is_dir():
        if not dst_thumbs.exists():
            try:
                shutil.copytree(src_thumbs, dst_thumbs)
                copied = True
            except OSError:
                pass
        else:
            for tf in src_thumbs.iterdir():
                if tf.is_file() and not (dst_thumbs / tf.name).exists():
                    try:
                        shutil.copy2(tf, dst_thumbs / tf.name)
                        copied = True
                    except OSError:
                        pass
    try:
        marker.write_text("1", encoding="utf-8")
    except OSError:
        pass
    return copied


migrate_legacy_appdata(LEGACY_APP_DIR, APP_DIR)
APP_DIR.mkdir(parents=True, exist_ok=True)
PYZ = APP_DIR / "yt-dlp.pyz"
SETTINGS_FILE = APP_DIR / "settings.json"
FROZEN = getattr(sys, "frozen", False)
NO_WINDOW = 0x08000000 if os.name == "nt" else 0
LIB_PAGE_SIZE = 30
INFO_CACHE_TTL = 180
INFO_CACHE_MAX = 10

# Static hint so PyInstaller bundles yt_dlp, desktop_app, and pywebview
if False:
    import yt_dlp  # noqa: F401
    import desktop_app  # noqa: F401
    import webview  # noqa: F401

yt_dlp = None
DownloadCancelled = Exception
USING_PYZ = False
YTDLP_VERSION = "…"
_ytdlp_event = threading.Event()
_ytdlp_lock = threading.Lock()


def _load_ytdlp():
    """Lazily import yt-dlp.pyz if available, otherwise bundled yt-dlp."""
    global yt_dlp, DownloadCancelled, USING_PYZ, YTDLP_VERSION
    if _ytdlp_event.is_set():
        return yt_dlp
    with _ytdlp_lock:
        if _ytdlp_event.is_set():
            return yt_dlp
        if PYZ.exists():
            sys.path.insert(0, str(PYZ))
            try:
                import yt_dlp as _mod  # noqa: F401
                yt_dlp = sys.modules["yt_dlp"]
                USING_PYZ = True
            except Exception:
                if str(PYZ) in sys.path:
                    sys.path.remove(str(PYZ))
                for m in [m for m in sys.modules if m == "yt_dlp" or m.startswith("yt_dlp.")]:
                    del sys.modules[m]
        if yt_dlp is None:
            import yt_dlp as _mod
            yt_dlp = _mod
            USING_PYZ = False
        from yt_dlp.utils import DownloadCancelled as _dc
        DownloadCancelled = _dc
        YTDLP_VERSION = yt_dlp.version.__version__
        _ytdlp_event.set()
        return yt_dlp


def _ensure_ytdlp():
    if not _ytdlp_event.is_set():
        return _load_ytdlp()
    return yt_dlp


import customtkinter as ctk  # noqa: E402
from PIL import Image, ImageDraw, ImageFont  # noqa: E402

# ---------------------------------------------------------------- UI constants
VIDEO_FORMATS = ["MP4", "MKV", "WEBM"]
AUDIO_FORMATS = ["MP3", "M4A", "OPUS", "FLAC", "WAV"]
VIDEO_Q_IDS = ["best", 2160, 1440, 1080, 720, 480, 360]
VIDEO_Q_TEXT = {
    2160: "4K · 2160p",
    1440: "2K · 1440p",
    1080: "Full HD · 1080p",
    720: "HD · 720p",
    480: "480p",
    360: "360p",
}
AUDIO_Q_IDS = ["best", "320", "256", "192", "128"]

ACCENT, ACCENT_HOVER = "#e5383b", "#b81d24"
KOFI_COLOR, KOFI_HOVER = "#FF5E5B", "#e04946"
BG, CARD, CARD2, HOVER, BORDER, TEXT, MUTED, OK_COL, WARN_COL, ERR_COL = (
    "#141418", "#1e1e24", "#2a2a32", "#3a3a44", "#32323e", "#f1f1f5", "#8b8b99", "#5cd67a", "#f4a261", "#ff6b6b"
)
FONT = "Segoe UI"


def _apply_palette(theme_id):
    global ACCENT, ACCENT_HOVER, KOFI_COLOR, KOFI_HOVER
    global BG, CARD, CARD2, HOVER, BORDER, TEXT, MUTED, OK_COL, WARN_COL, ERR_COL
    pal = themes.get_theme(theme_id)
    ACCENT, ACCENT_HOVER = pal["accent"], pal["accent_hover"]
    KOFI_COLOR, KOFI_HOVER = pal["kofi"], pal["kofi_hover"]
    BG, CARD, CARD2, HOVER = pal["bg"], pal["card"], pal["card2"], pal["hover"]
    BORDER, TEXT, MUTED = pal["border"], pal["text"], pal["muted"]
    OK_COL, WARN_COL, ERR_COL = pal["ok"], pal["warn"], pal["err"]
    return pal


DEFAULTS = {
    "folder": str(Path.home() / "Downloads"),
    "mode": "video",
    "vformat": "MP4",
    "aformat": "MP3",
    "vquality": "best",
    "aquality": "best",
    "thumb": True,
    "subs": False,
    "playlist": False,
    "compat": False,
    "sponsorblock": False,
    "resume_pos": True,
    "autonext": True,
    "tray_minimize": False,
    "after_queue": "none",
    "theme": "dark",
    "icon": "classic",
    "crossfade_sec": 0,
    "eq_preset": "flat",
    "eq_bands": [0, 0, 0, 0, 0],
    "bass_boost": 0,
    "loudnorm": False,
    "auto_lyrics": True,
    "cookies_browser": "none",
    "cookies_file": "",
    "audio_lang": "auto",
    "sub_lang": "auto",
    "dup_warn": True,
    "shuffle": False,
    "repeat_mode": "off",
    "last_update_check": 0,
    "lang": "auto",
    "downloads": 0,
    "volume": 0.85,
    "lib_layout": "normal",
    "lib_sort": "newest",
    "start_tab": "download",
    "last_audio_id": "",
    "last_audio_pos": 0.0,
    "active_track_style": "border",
    "mini_player_style": "default",
    "player_bg_style": "flow",
    "player_layout": "classic",
    "ui_shape": "rounded",
    "cover_style": "standard",
    "glass_mode": False,
    "ui_font": "system",
    "ui_density": "normal",
    "flow_motion": "playing",
    "seekbar_style": "sleek",
    "mini_seekbar_style": "sleek",
    "reduced_motion": False,
    "audio_fx_enabled": True,
    "audio_fx_preset": "normal",
    "pitch": 1.0,
    "reverb_pct": 0,
    "sleep_fade_out": True,
    "turbo_fragments": 1,
    "swipe_actions_enabled": True,
    "swipe_left_action": "play_next",
    "swipe_right_action": "favorite",
    "up_next_drawer": True,
    "lib_group_bar_open": False,
}


# ---------------------------------------------------------------- helpers
def resource(name):
    return Path(getattr(sys, "_MEIPASS", Path(__file__).parent)) / name


def exe_dir():
    return Path(sys.executable).parent if FROZEN else Path(__file__).parent


def find_tool(name, winget_glob):
    local = exe_dir() / "tools" / f"{name}.exe"
    if local.exists():
        return str(local)
    p = shutil.which(name)
    if p:
        return p
    wg = Path(os.environ.get("LOCALAPPDATA", "")) / "Microsoft" / "WinGet"
    cands = [wg / "Links" / f"{name}.exe"]
    if (wg / "Packages").exists():
        cands += list((wg / "Packages").glob(winget_glob))
    cands += [Path.home() / ".deno" / "bin" / f"{name}.exe"]
    for c in cands:
        if c.exists():
            return str(c)
    return None


def find_ffmpeg():
    if os.environ.get("YTD_NO_FFMPEG") == "1":
        return None
    return find_tool("ffmpeg", "*FFmpeg*/**/bin/ffmpeg.exe")


def find_deno():
    return find_tool("deno", "DenoLand.Deno*/**/deno.exe")


def load_settings():
    s = dict(DEFAULTS)
    try:
        raw = json.loads(SETTINGS_FILE.read_text("utf-8"))
        if isinstance(raw, dict):
            s.update(raw)
    except Exception:
        pass
    if s.get("mode") not in ("video", "audio"):
        s["mode"] = "audio" if s.get("mode") == "Аудіо" else "video"
    vq = s.get("vquality")
    if isinstance(vq, str) and vq.isdigit() and int(vq) in VIDEO_Q_IDS:
        s["vquality"] = int(vq)
    elif vq not in VIDEO_Q_IDS:
        s["vquality"] = "best"
    aq = str(s.get("aquality"))
    s["aquality"] = aq if aq in AUDIO_Q_IDS else "best"
    if s.get("vformat") not in VIDEO_FORMATS:
        s["vformat"] = "MP4"
    if s.get("aformat") not in AUDIO_FORMATS:
        s["aformat"] = "MP3"
    if s.get("lang") != "auto" and s.get("lang") not in LANGS:
        s["lang"] = "auto"
    try:
        s["downloads"] = int(s.get("downloads") or 0)
    except Exception:
        s["downloads"] = 0
    try:
        v = float(s.get("volume", 0.85))
        s["volume"] = max(0.0, min(1.0, v))
    except Exception:
        s["volume"] = 0.85
    return s


def save_settings(s):
    try:
        SETTINGS_FILE.write_text(json.dumps(s, ensure_ascii=False, indent=2), "utf-8")
    except Exception:
        pass


def fmt_bytes(n):
    if not n:
        return "?"
    units = t("units").split(",")
    for unit in units[:-1]:
        if n < 1024:
            return f"{n:.0f} {unit}" if unit in units[:2] else f"{n:.1f} {unit}"
        n /= 1024
    return f"{n:.2f} {units[-1]}"


def fmt_time(sec):
    if sec is None:
        return "—"
    sec = max(0, int(sec))
    h, m, s = sec // 3600, sec % 3600 // 60, sec % 60
    return f"{h}:{m:02d}:{s:02d}" if h else f"{m}:{s:02d}"


def ver_tuple(v):
    return tuple(int(x) for x in re.findall(r"\d+", v or "0"))


def http_get(url, timeout=15):
    req = urllib.request.Request(url, headers={"User-Agent": f"{APP_NAME}/{APP_VERSION}"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


def looks_like_url(text):
    return bool(re.match(r"^\s*(https?://)?([\w-]+\.)+[\w-]+/\S+", text or ""))


def parse_urls(text):
    text = (text or "").strip()
    urls = re.findall(r"https?://\S+", text)
    if urls:
        return urls
    return [text] if looks_like_url(text) else []


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, img.size[0] - 1, img.size[1] - 1], radius=radius, fill=255)
    img = img.convert("RGBA")
    img.putalpha(mask)
    return img


@functools.lru_cache(maxsize=32)
def make_placeholder_thumb(kind, ext, size=(224, 126), radius=16):
    w, h = size
    bg = (42, 34, 46) if kind == "audio" else (34, 38, 48)
    img = Image.new("RGB", (w, h), bg)
    draw = ImageDraw.Draw(img)
    cx, cy = w // 2, h // 2 - 8
    if kind == "audio":
        accent = (229, 56, 59)
        draw.ellipse((cx - 22, cy - 22, cx + 22, cy + 22), fill=accent)
        # simple music note shape
        draw.ellipse((cx - 9, cy + 4, cx - 1, cy + 12), fill=(255, 255, 255))
        draw.rectangle((cx - 2, cy - 11, cx + 1, cy + 8), fill=(255, 255, 255))
        draw.polygon([(cx + 1, cy - 11), (cx + 11, cy - 7), (cx + 11, cy - 2), (cx + 1, cy - 6)], fill=(255, 255, 255))
    else:
        draw.ellipse((cx - 22, cy - 22, cx + 22, cy + 22), fill=(229, 56, 59))
        draw.polygon([(cx - 6, cy - 10), (cx - 6, cy + 10), (cx + 11, cy)], fill=(255, 255, 255))
    label = (ext or ("AUDIO" if kind == "audio" else "VIDEO")).upper()[:6]
    try:
        font = ImageFont.truetype("segoeui.ttf", 18)
    except Exception:
        font = ImageFont.load_default()
    bbox = draw.textbbox((0, 0), label, font=font)
    tw = bbox[2] - bbox[0]
    draw.text(((w - tw) // 2, h - 32), label, fill=(185, 185, 200), font=font)
    return rounded(img, radius)


def draw_icon(kind, size=14, color=(255, 255, 255, 255)):
    """Draw crisp supersampled RGBA icons (play, pause, prev, next) with Pillow."""
    scale = 4
    S = size * scale
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    if kind == "play":
        d.polygon([(S * 0.24, S * 0.14), (S * 0.24, S * 0.86), (S * 0.86, S * 0.50)], fill=color)
    elif kind == "pause":
        d.rounded_rectangle([S * 0.20, S * 0.15, S * 0.42, S * 0.85], radius=S * 0.06, fill=color)
        d.rounded_rectangle([S * 0.58, S * 0.15, S * 0.80, S * 0.85], radius=S * 0.06, fill=color)
    elif kind == "prev":
        d.rounded_rectangle([S * 0.14, S * 0.18, S * 0.27, S * 0.82], radius=S * 0.04, fill=color)
        d.polygon([(S * 0.84, S * 0.18), (S * 0.84, S * 0.82), (S * 0.30, S * 0.50)], fill=color)
    elif kind == "next":
        d.rounded_rectangle([S * 0.73, S * 0.18, S * 0.86, S * 0.82], radius=S * 0.04, fill=color)
        d.polygon([(S * 0.16, S * 0.18), (S * 0.16, S * 0.82), (S * 0.70, S * 0.50)], fill=color)
    return img.resize((size, size), Image.LANCZOS)


def friendly_error(msg):
    raw = str(msg or "")
    low = raw.lower()
    rules = (
        (("private video",), "err_private"),
        (("confirm your age", "age-restricted"), "err_age"),
        (("not a bot",), "err_bot"),
        (("not available in your country", "geo"), "err_geo"),
        (("video unavailable", "video is unavailable"), "err_unavailable"),
        (("unsupported url", "is not a valid url"), "err_url"),
        (("http error 403",), "err_403"),
        (("getaddrinfo", "timed out", "connection", "network is unreachable"), "err_network"),
        (("live event will begin", "premieres in"), "err_upcoming"),
    )
    for needles, key in rules:
        if any(n in low for n in needles):
            return f"{t(key)}\n\n{t('details')}: {raw[:800]}"
    return raw[:1500]


def _flash_window(hwnd):
    if os.name != "nt":
        return
    try:
        class FLASHWINFO(ctypes.Structure):
            _fields_ = [
                ("cbSize", wintypes.UINT),
                ("hwnd", wintypes.HWND),
                ("dwFlags", wintypes.DWORD),
                ("uCount", wintypes.UINT),
                ("dwTimeout", wintypes.DWORD),
            ]

        info = FLASHWINFO(ctypes.sizeof(FLASHWINFO), hwnd, 0x03 | 0x0C, 5, 0)
        ctypes.windll.user32.FlashWindowEx(ctypes.byref(info))
    except Exception:
        pass


def _collect_entries(info):
    """Collect (filepath, info_dict) pairs and failure count from yt-dlp result."""
    entries = []
    failed = 0
    if not info:
        return entries, 1
    if info.get("_type") in ("playlist", "multi_video"):
        for entry in info.get("entries") or []:
            if entry is None:
                failed += 1
                continue
            if entry.get("_type") in ("playlist", "multi_video"):
                ep, ef = _collect_entries(entry)
                entries.extend(ep)
                failed += ef
                continue
            reqs = entry.get("requested_downloads") or []
            fp = reqs[-1].get("filepath") if reqs else entry.get("filepath")
            if fp:
                entries.append((fp, entry))
            else:
                failed += 1
    else:
        reqs = info.get("requested_downloads") or []
        for d in reqs:
            if d.get("filepath"):
                entries.append((d["filepath"], info))
        if not entries and info.get("filepath"):
            entries.append((info["filepath"], info))
    return entries, failed


class Logger:
    """Captures yt-dlp errors to show to the user."""

    def __init__(self):
        self.errors = []

    def debug(self, msg):
        pass

    def info(self, msg):
        pass

    def warning(self, msg):
        pass

    def error(self, msg):
        self.errors.append(re.sub(r"^ERROR:\s*", "", str(msg)))


# ---------------------------------------------------------------- app
class App(ctk.CTk):
    def __init__(self):
        super().__init__(fg_color=BG)
        self._autotest = os.environ.get("YTD_AUTOTEST")
        self._autotest_done = False

        self.s = load_settings()
        lang_pref = self.s.get("lang", "auto")
        if lang_pref not in LANGS and lang_pref != "auto":
            lang_pref = "auto"
            self.s["lang"] = "auto"
        eff_lang = detect_lang() if lang_pref == "auto" else lang_pref
        set_lang(eff_lang)
        if self.s.get("theme") not in themes.THEMES:
            self.s["theme"] = "dark"
        if self.s.get("icon") not in themes.ICON_VARIANTS:
            self.s["icon"] = "classic"
        pal = _apply_palette(self.s["theme"])
        ctk.set_appearance_mode(pal["mode"])
        self.configure(fg_color=BG)

        self.ffmpeg, self.deno = find_ffmpeg(), find_deno()
        self.library = Library(APP_DIR)
        self.library.load()

        self.msgs = queue.Queue()
        self.audio_engine = AudioEngine(
            lambda: self.ffmpeg,
            on_ended=lambda: self.msgs.put(("audio_ended", None)),
        )
        self.audio_engine.set_volume(self.s.get("volume", 0.85))
        self.audio_engine.set_crossfade(int(self.s.get("crossfade_sec", 0) or 0))
        self.audio_engine.set_eq(self.s.get("eq_bands", [0, 0, 0, 0, 0]), self.s.get("bass_boost", 0))
        self.lan_server = LanTransferServer(
            self.library,
            lambda: self.folder_var.get().strip() or self.s.get("folder", DEFAULTS["folder"]),
            on_received=lambda fp: self.msgs.put(("wifi_received", fp)),
        )
        self.media_server = MediaServer(
            self.library,
            APP_DIR,
            self._icon_path("png"),
            lambda: self.ffmpeg,
            on_player_playing=lambda: self.msgs.put(("ext_playing", None)),
            theme_getter=lambda: themes.get_theme(self.s.get("theme", "dark")),
            resume_getter=lambda: bool(self.s.get("resume_pos", True)),
        )

        self.busy = False
        self.cancel_flag = threading.Event()
        self.preview_token = 0
        self.preview_after = None
        self.last_file = None
        self.last_item_id = None
        self.last_folder = self.s["folder"]
        self.part_files = set()
        self.thumb_img = None
        self.url_prefix = ""
        self.upd_state = ("loading", YTDLP_VERSION)
        self.app_update = None  # dict: tag, html_url, exe_url, exe_size, notes
        self._app_upd_dlg = None
        self.show_btn_visible = False

        # Queue, search, trim, tray & DnD state
        self.dl_queue = []
        self._queue_seq = 0
        self._queue_lock = threading.Lock()
        self.search_source = "yt"
        self.search_results = []
        self.search_loading = False
        self.trim_from_val = ""
        self.trim_to_val = ""
        self._tray = None
        self._dnd_ref = None
        self._settings_dlg = None
        self._power_dlg = None
        self._last_pos_save = 0.0
        self.lib_playlist_id = None
        self.sleep_end_ts = 0.0
        self.sleep_end_track = False
        self._crossfade_fired_for = None
        self._last_stats_tick = time.monotonic()
        self._listen_accum = 0.0
        self._wifi_dlg_lbl = None
        self._wifi_qr_img = None
        self._cur_ctx_menu = None

        # Prefetch info cache for instant download start
        self._info_cache = {}
        self._prefetch_inflight = {}
        self._spotify_cache = {}
        self._cache_lock = threading.Lock()
        self._seek_after = None
        self._vol_save_after = None
        self.adv_open = False
        self._auto_mode_url = None
        self._cur_platform = None

        # Library & inline player state (preserved across theme/language rebuilds)
        _st = self.s.get("start_tab", "download")
        self.active_tab = _st if _st in ("download", "library") else "download"
        self.lib_filter = "all"
        self.lib_sort = "newest"
        self.lib_query = ""
        self.lib_limit = LIB_PAGE_SIZE
        self.lib_scanning = False
        self.lib_scan_msg = ""
        self.lib_scan_cancel = threading.Event()
        self._lib_search_after = None
        self._lib_thumbs = {}
        self._lib_cards = {}
        self._lib_play_btns = {}
        self.cur_audio_id = None
        self._restored_audio_pos = 0.0
        self.audio_seeking = False
        self._ab_cover_img = None
        self._last_audio_tick = 0.0

        self.title(APP_NAME)
        self.geometry("690x740")
        self.minsize(640, 710)
        self._apply_window_icon()

        self._build()
        self._apply_mode(save=False)
        self._refresh_tools()
        self._restore_last_audio()
        self._switch_tab(self.active_tab)
        self._render_queue_card()
        self.protocol("WM_DELETE_WINDOW", self._on_close)
        self.bind_all("<Control-KeyPress>", self._on_ctrl_key, add="+")
        self.bind_all("<KeyPress-space>", self._on_space_key, add="+")
        if not self._autotest:
            self._dnd_ref = win_native.install_file_and_url_drop(self, self._on_drop_urls, self._on_drop_files)
            self._sync_tray_state()
        self.after(100, self._poll)
        threading.Thread(target=self._init_ytdlp_bg, daemon=True).start()

        if self._autotest:
            self._save = lambda *a: None
            self._finished_actions = lambda *a: None
            parts = self._autotest.split("|")
            url, folder = parts[0], parts[1]
            if len(parts) >= 5:
                self.mode_var.set(self.mode_id_to_lbl[parts[3]])
                self._apply_mode(save=False)
                self.fmt_var.set(parts[4])
                self._on_fmt(save=False)
            self.folder_var.set(folder)
            self.url_var.set(url)
            self.after(900, self.start)
        else:
            self.after(1200, self._check_app_update)

    def _init_ytdlp_bg(self):
        try:
            _load_ytdlp()
            self.msgs.put(("ytdlp_loaded", YTDLP_VERSION))
        except Exception:
            self.msgs.put(("ytdlp_loaded", YTDLP_VERSION))

    # ------------------------------------------------------------ shortcuts
    def _on_ctrl_key(self, event):
        # Leave AltGr European characters untouched
        if (event.state & 0x20000) and event.char and ord(event.char) >= 32:
            return
        kc = event.keycode
        w = event.widget
        if isinstance(w, tk.Entry):
            if kc == 65:  # Ctrl+A
                w.select_range(0, "end")
                w.icursor("end")
                return "break"
            if kc == 67:  # Ctrl+C
                w.event_generate("<<Copy>>")
                return "break"
            if kc == 86:  # Ctrl+V
                w.event_generate("<<Paste>>")
                return "break"
            if kc == 88:  # Ctrl+X
                w.event_generate("<<Cut>>")
                return "break"
            if kc == 90:  # Ctrl+Z
                w.event_generate("<<Undo>>")
                return "break"
        else:
            if kc == 86 and self.active_tab == "download":  # Ctrl+V anywhere on Download tab
                self.paste()
                self.url_entry.focus()
                return "break"
        if kc == 49:  # Ctrl+1
            self._switch_tab("download")
            return "break"
        if kc == 50:  # Ctrl+2
            self._switch_tab("library")
            return "break"
        if kc == 70:  # Ctrl+F
            self._switch_tab("library")
            self.lib_search_entry.focus()
            return "break"

    def _on_space_key(self, event):
        if isinstance(event.widget, tk.Entry):
            return
        if self.cur_audio_id:
            self._toggle_inline_audio()
            return "break"

    # ------------------------------------------------------------ UI helpers
    def _font(self, size=13, weight="normal"):
        return ctk.CTkFont(FONT, size, weight)

    def _card(self, parent, row, pady=(0, 8), padx=18):
        f = ctk.CTkFrame(parent, fg_color=CARD, corner_radius=14)
        f.grid(row=row, column=0, sticky="ew", padx=padx, pady=pady)
        return f

    def _q_maps(self, video):
        if video:
            ids = VIDEO_Q_IDS
            labels = [t("best") if i == "best" else VIDEO_Q_TEXT[i] for i in ids]
        else:
            ids = AUDIO_Q_IDS
            labels = [t("best") if i == "best" else f"{i} kbps" for i in ids]
        return dict(zip(ids, labels)), dict(zip(labels, ids)), labels

    def _lib_tab_label(self):
        n = self.library.count()
        return t("tab_library_n", n=n) if n > 0 else t("tab_library")

    def _update_tab_labels(self):
        dl_lbl = t("tab_download")
        lib_lbl = self._lib_tab_label()
        self.tab_lbl_dl = dl_lbl
        self.tab_lbl_lib = lib_lbl
        self.tab_id_to_lbl = {"download": dl_lbl, "library": lib_lbl}
        self.tab_lbl_to_id = {dl_lbl: "download", lib_lbl: "library"}
        self.tab_seg.configure(values=[dl_lbl, lib_lbl])
        self.tab_var.set(self.tab_id_to_lbl.get(self.active_tab, dl_lbl))

    def _init_icons(self):
        self._ico_play = ctk.CTkImage(draw_icon("play", 13), size=(13, 13))
        self._ico_pause = ctk.CTkImage(draw_icon("pause", 13), size=(13, 13))
        self._ico_prev = ctk.CTkImage(draw_icon("prev", 13), size=(13, 13))
        self._ico_next = ctk.CTkImage(draw_icon("next", 13), size=(13, 13))

    def _icon_path(self, ext="ico", icon_id=None):
        vid = icon_id or self.s.get("icon", "classic")
        cand = resource(os.path.join("icons", f"{vid}.{ext}"))
        if cand.exists():
            return cand
        return resource(f"icon.{ext}")

    def _apply_window_icon(self):
        ico = self._icon_path("ico")
        win_native.set_window_icon(self, ico)
        if self._tray:
            self._tray.update_icon(ico)

    def _sync_tray_state(self):
        want = bool(self.s.get("tray_minimize", False))
        if want and self._tray is None:
            self._tray = win_native.WinTray(
                self._icon_path("ico"),
                tooltip=APP_NAME,
                labels={
                    "open": t("tray_open"),
                    "play_pause": t("tray_play_pause"),
                    "next": t("tray_next"),
                    "exit": t("tray_exit"),
                },
                on_open=lambda: self.msgs.put(("tray_open", None)),
                on_play_pause=lambda: self.msgs.put(("tray_play_pause", None)),
                on_next=lambda: self.msgs.put(("tray_next", None)),
                on_exit=lambda: self.msgs.put(("tray_exit", None)),
            )
            self._tray.start()
        elif want and self._tray is not None:
            self._tray.update_labels({
                "open": t("tray_open"),
                "play_pause": t("tray_play_pause"),
                "next": t("tray_next"),
                "exit": t("tray_exit"),
            })
        elif not want and self._tray is not None:
            self._tray.stop()
            self._tray = None

    def _on_drop_urls(self, urls):
        if urls:
            self._switch_tab("download")
            self.url_var.set("\n".join(urls))

    def _on_drop_files(self, files):
        if not files:
            return
        folders = set()
        for f in files:
            if os.path.isdir(f):
                folders.add(f)
            elif os.path.isfile(f):
                folders.add(os.path.dirname(f))
        if folders:
            self._switch_tab("library")
            self._lib_start_scan(next(iter(folders)))

    def _build(self):
        self._init_icons()
        self.grid_columnconfigure(0, weight=1)
        self.grid_rowconfigure(2, weight=1)

        self.mode_id_to_lbl = {"video": t("mode_video"), "audio": t("mode_audio")}
        self.mode_lbl_to_id = {v: k for k, v in self.mode_id_to_lbl.items()}

        # --- row 0: clean header (Logo + title + Settings + Support)
        head = ctk.CTkFrame(self, fg_color="transparent")
        head.grid(row=0, column=0, sticky="ew", padx=18, pady=(12, 8))
        head.grid_columnconfigure(1, weight=1)
        try:
            self._logo = ctk.CTkImage(Image.open(self._icon_path("png")), size=(38, 38))
            ctk.CTkLabel(head, image=self._logo, text="").grid(row=0, column=0, padx=(0, 10))
        except Exception:
            pass
        tbox = ctk.CTkFrame(head, fg_color="transparent")
        tbox.grid(row=0, column=1, sticky="w")
        ctk.CTkLabel(tbox, text=APP_NAME, font=self._font(20, "bold"), text_color=TEXT).pack(anchor="w")
        ctk.CTkLabel(tbox, text=t("subtitle"), font=self._font(11), text_color=MUTED).pack(anchor="w")

        rbox = ctk.CTkFrame(head, fg_color="transparent")
        rbox.grid(row=0, column=2, sticky="e")
        ctk.CTkButton(
            rbox, text="⚙", width=36, height=30, corner_radius=8,
            fg_color=CARD, hover_color=HOVER, text_color=TEXT,
            font=self._font(15), command=self._open_settings,
        ).pack(side="left", padx=(0, 6))
        ctk.CTkButton(
            rbox, text=t("support"), width=108, height=30, corner_radius=8,
            fg_color=KOFI_COLOR, hover_color=KOFI_HOVER, text_color="#ffffff",
            font=self._font(12, "bold"), command=lambda: webbrowser.open(KOFI_URL),
        ).pack(side="left")

        # --- row 1: tabs
        self.tab_lbl_dl = t("tab_download")
        self.tab_lbl_lib = self._lib_tab_label()
        self.tab_id_to_lbl = {"download": self.tab_lbl_dl, "library": self.tab_lbl_lib}
        self.tab_lbl_to_id = {self.tab_lbl_dl: "download", self.tab_lbl_lib: "library"}
        self.tab_var = ctk.StringVar(value=self.tab_id_to_lbl.get(self.active_tab, self.tab_lbl_dl))
        self.tab_seg = ctk.CTkSegmentedButton(
            self, values=[self.tab_lbl_dl, self.tab_lbl_lib], variable=self.tab_var, height=34,
            font=self._font(13, "bold"), selected_color=ACCENT, selected_hover_color=ACCENT_HOVER,
            unselected_color=CARD, unselected_hover_color=CARD2, fg_color=CARD,
            command=self._on_tab_click,
        )
        self.tab_seg.grid(row=1, column=0, sticky="ew", padx=18, pady=(0, 8))

        # --- row 2: content container
        self.content = ctk.CTkFrame(self, fg_color="transparent")
        self.content.grid(row=2, column=0, sticky="nsew")
        self.content.grid_columnconfigure(0, weight=1)
        self.content.grid_rowconfigure(0, weight=1)

        self._build_download_view()
        self._build_library_view()

        # --- row 3: inline audio mini-player bar
        self._build_audio_bar()
        if self.cur_audio_id and self.library.get(self.cur_audio_id):
            self._update_audio_bar_info(self.library.get(self.cur_audio_id))
            self.audio_bar.grid(row=3, column=0, sticky="ew", padx=18, pady=(0, 6))

        # --- row 4: footer
        foot = ctk.CTkFrame(self, fg_color="transparent")
        foot.grid(row=4, column=0, sticky="ew", padx=18, pady=(4, 10))
        foot.grid_columnconfigure(0, weight=1)
        self.tools_lbl = ctk.CTkLabel(foot, text="", anchor="w", font=self._font(11), text_color=MUTED)
        self.tools_lbl.grid(row=0, column=0, sticky="w")
        self.install_btn = ctk.CTkButton(
            foot, text=t("install"), width=90, height=24, corner_radius=6,
            fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", font=self._font(11),
            command=self.install_tools,
        )
        self.app_upd_btn = ctk.CTkButton(
            foot, text="", height=24, width=10, corner_radius=6,
            fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff",
            font=self._font(11, "bold"),
            command=self._open_app_update_dlg,
        )
        self.upd_btn = ctk.CTkButton(
            foot, text=t("upd_btn", v=YTDLP_VERSION), height=24, width=10,
            corner_radius=6, fg_color="transparent", hover_color=CARD2,
            text_color=MUTED, font=self._font(11),
            command=lambda: self.update_ytdlp(manual=True),
        )
        self.upd_btn.grid(row=0, column=3, sticky="e")

        self.hints_lbl = ctk.CTkLabel(
            foot, text="", anchor="w", justify="left", wraplength=620,
            font=self._font(11), text_color=WARN_COL,
        )
        self._render_upd_btn()
        self._render_app_update()

    def _build_download_view(self):
        v = ctk.CTkFrame(self.content, fg_color="transparent")
        v.grid_columnconfigure(0, weight=1)
        self.dl_view = v

        # --- url / search input
        c = self._card(v, 0)
        c.grid_columnconfigure(0, weight=1)
        self.url_var = ctk.StringVar()
        self.url_entry = ctk.CTkEntry(
            c, textvariable=self.url_var, height=40, corner_radius=10,
            placeholder_text=t("url_placeholder"), font=self._font(13),
            fg_color=CARD2, border_width=0, text_color=TEXT,
        )
        self.url_entry.grid(row=0, column=0, sticky="ew", padx=(12, 6), pady=10)
        self.url_entry.bind("<Return>", lambda e: self._on_entry_enter())
        self.search_btn = ctk.CTkButton(
            c, text="🔍", width=40, height=40, corner_radius=10, fg_color=CARD2,
            hover_color=HOVER, text_color=TEXT, command=self._run_search,
        )
        self.search_btn.grid(row=0, column=1, padx=(0, 6))
        ctk.CTkButton(
            c, text=t("paste"), width=86, height=40, corner_radius=10, fg_color=CARD2,
            hover_color=HOVER, text_color=TEXT, font=self._font(13), command=self.paste,
        ).grid(row=0, column=2, padx=(0, 6))
        ctk.CTkButton(
            c, text="✕", width=38, height=40, corner_radius=10, fg_color=CARD2,
            hover_color=HOVER, text_color=TEXT, command=self.clear_url,
        ).grid(row=0, column=3, padx=(0, 12))
        self.url_var.trace_add("write", lambda *a: self._schedule_preview())

        # --- preview (compact right frame eliminates empty row gap when badge hidden)
        self.prev = self._card(v, 1)
        self.prev.grid_columnconfigure(1, weight=1)
        self.thumb_lbl = ctk.CTkLabel(
            self.prev, text="", width=160, height=90, fg_color=CARD2, corner_radius=10,
        )
        self.thumb_lbl.grid(row=0, column=0, padx=12, pady=10)
        self.p_info = ctk.CTkFrame(self.prev, fg_color="transparent")
        self.p_info.grid(row=0, column=1, sticky="ew", padx=(0, 12), pady=10)
        self.p_badge = ctk.CTkLabel(
            self.p_info, text="", corner_radius=6, fg_color=ACCENT, text_color="#ffffff",
            font=self._font(10, "bold"), height=18, padx=7,
        )
        self.p_title = ctk.CTkLabel(
            self.p_info, text=t("preview_title"), anchor="w", justify="left",
            wraplength=420, font=self._font(14, "bold"), text_color=TEXT,
        )
        self.p_title.pack(anchor="w")
        self.p_meta = ctk.CTkLabel(
            self.p_info, text=t("preview_meta"), anchor="w", justify="left",
            wraplength=420, font=self._font(12), text_color=MUTED,
        )
        self.p_meta.pack(anchor="w", pady=(2, 0))

        # --- search results card (hidden unless searching by title)
        self.search_card = ctk.CTkFrame(v, fg_color=CARD, corner_radius=14)
        self.search_card.grid_columnconfigure(0, weight=1)

        # --- options
        o = self._card(v, 3)
        o.grid_columnconfigure(1, weight=1)
        lbl = dict(font=self._font(13), text_color=MUTED, anchor="w")
        menu = dict(
            height=34, corner_radius=8, fg_color=CARD2, button_color=CARD2,
            button_hover_color=HOVER, dropdown_fg_color=CARD2, dropdown_hover_color=HOVER,
            text_color=TEXT, dropdown_text_color=TEXT,
            font=self._font(13), dropdown_font=self._font(13), dynamic_resizing=False,
        )

        ctk.CTkLabel(o, text=t("what"), **lbl).grid(row=0, column=0, sticky="w", padx=14, pady=(10, 5))
        self.mode_var = ctk.StringVar(value=self.mode_id_to_lbl[self.s["mode"]])
        ctk.CTkSegmentedButton(
            o, values=list(self.mode_id_to_lbl.values()), variable=self.mode_var, height=34,
            font=self._font(13, "bold"), selected_color=ACCENT, selected_hover_color=ACCENT_HOVER,
            unselected_color=CARD2, unselected_hover_color=HOVER, fg_color=CARD2,
            command=lambda val: self._apply_mode(),
        ).grid(row=0, column=1, sticky="ew", padx=(0, 14), pady=(10, 5))

        ctk.CTkLabel(o, text=t("format"), **lbl).grid(row=1, column=0, sticky="w", padx=14, pady=5)
        self.fmt_var = ctk.StringVar()
        self.fmt_menu = ctk.CTkOptionMenu(o, variable=self.fmt_var, command=lambda val: self._on_fmt(), **menu)
        self.fmt_menu.grid(row=1, column=1, sticky="ew", padx=(0, 14), pady=5)

        ctk.CTkLabel(o, text=t("quality"), **lbl).grid(row=2, column=0, sticky="w", padx=14, pady=5)
        self.q_var = ctk.StringVar()
        self.q_menu = ctk.CTkOptionMenu(o, variable=self.q_var, command=lambda val: self._save(), **menu)
        self.q_menu.grid(row=2, column=1, sticky="ew", padx=(0, 14), pady=5)

        ctk.CTkLabel(o, text=t("folder"), **lbl).grid(row=3, column=0, sticky="w", padx=14, pady=5)
        fbox = ctk.CTkFrame(o, fg_color="transparent")
        fbox.grid(row=3, column=1, sticky="ew", padx=(0, 14), pady=5)
        fbox.grid_columnconfigure(0, weight=1)
        self.folder_var = ctk.StringVar(value=self.s["folder"])
        ctk.CTkEntry(
            fbox, textvariable=self.folder_var, height=34, corner_radius=8,
            fg_color=CARD2, border_width=0, font=self._font(12),
        ).grid(row=0, column=0, sticky="ew")
        ctk.CTkButton(
            fbox, text=t("change"), width=82, height=34, corner_radius=8, fg_color=CARD2,
            hover_color=HOVER, text_color=TEXT, font=self._font(12), command=self.pick_folder,
        ).grid(row=0, column=1, padx=(6, 0))
        ctk.CTkButton(
            fbox, text="📂", width=38, height=34, corner_radius=8, fg_color=CARD2,
            hover_color=HOVER, text_color=TEXT, command=self.open_folder,
        ).grid(row=0, column=2, padx=(6, 0))

        adv_arrow = "▾" if self.adv_open else "▸"
        self.adv_btn = ctk.CTkButton(
            o, text=f"{adv_arrow}  {t('more_options')}", height=28, corner_radius=8,
            fg_color="transparent", hover_color=CARD2, text_color=MUTED,
            anchor="w", font=self._font(12, "bold"), command=self._toggle_adv,
        )
        self.adv_btn.grid(row=4, column=0, columnspan=2, sticky="ew", padx=12, pady=(4, 6))

        chk = ctk.CTkFrame(o, fg_color="transparent")
        chk.grid_columnconfigure((0, 1), weight=1)
        self.adv_frame = chk
        cb = dict(
            font=self._font(12), fg_color=ACCENT, hover_color=ACCENT_HOVER, corner_radius=6,
            border_width=2, checkbox_width=20, checkbox_height=20, command=self._save,
        )
        self.thumb_var = ctk.BooleanVar(value=self.s["thumb"])
        self.subs_var = ctk.BooleanVar(value=self.s["subs"])
        self.pl_var = ctk.BooleanVar(value=self.s["playlist"])
        self.compat_var = ctk.BooleanVar(value=self.s["compat"])
        self.sb_var = ctk.BooleanVar(value=self.s.get("sponsorblock", False))
        self.cb_thumb = ctk.CTkCheckBox(chk, text=t("thumb_tags"), variable=self.thumb_var, text_color=TEXT, **cb)
        self.cb_thumb.grid(row=0, column=0, sticky="w", pady=4)
        self.cb_subs = ctk.CTkCheckBox(chk, text=t("subs"), variable=self.subs_var, text_color=TEXT, **cb)
        self.cb_subs.grid(row=0, column=1, sticky="w", pady=4)
        ctk.CTkCheckBox(
            chk, text=t("playlist"), variable=self.pl_var, text_color=TEXT,
            **{**cb, "command": self._on_playlist_toggle},
        ).grid(row=1, column=0, sticky="w", pady=4)
        self.cb_compat = ctk.CTkCheckBox(chk, text=t("compat"), variable=self.compat_var, text_color=TEXT, **cb)
        self.cb_compat.grid(row=1, column=1, sticky="w", pady=4)
        self.cb_sb = ctk.CTkCheckBox(chk, text=t("sponsorblock"), variable=self.sb_var, text_color=TEXT, **cb)
        self.cb_sb.grid(row=2, column=0, columnspan=2, sticky="w", pady=4)

        trim_row = ctk.CTkFrame(chk, fg_color="transparent")
        trim_row.grid(row=3, column=0, columnspan=2, sticky="ew", pady=(4, 2))
        ctk.CTkLabel(trim_row, text=t("trim_label"), font=self._font(12), text_color=MUTED).pack(side="left", padx=(0, 8))
        self.trim_from_var = ctk.StringVar(value=self.trim_from_val)
        self.trim_to_var = ctk.StringVar(value=self.trim_to_val)
        ctk.CTkEntry(
            trim_row, textvariable=self.trim_from_var, width=96, height=28, corner_radius=7,
            placeholder_text=t("trim_from"), fg_color=CARD2, border_width=0, font=self._font(11), text_color=TEXT,
        ).pack(side="left", padx=(0, 6))
        ctk.CTkLabel(trim_row, text="–", font=self._font(12), text_color=MUTED).pack(side="left")
        ctk.CTkEntry(
            trim_row, textvariable=self.trim_to_var, width=96, height=28, corner_radius=7,
            placeholder_text=t("trim_to"), fg_color=CARD2, border_width=0, font=self._font(11), text_color=TEXT,
        ).pack(side="left", padx=(6, 0))

        lang_row = ctk.CTkFrame(chk, fg_color="transparent")
        lang_row.grid(row=4, column=0, columnspan=2, sticky="ew", pady=(6, 2))
        self._av_lang_opts = [("auto", t("lang_auto_short")), ("uk", "UK"), ("en", "EN"), ("pl", "PL"), ("de", "DE"), ("es", "ES"), ("fr", "FR"), ("ja", "JA")]
        self._sub_lang_opts = [("auto", t("lang_auto_short")), ("all", t("sub_all")), ("uk", "UK"), ("en", "EN"), ("pl", "PL"), ("de", "DE"), ("es", "ES"), ("fr", "FR")]
        al_map = dict(self._av_lang_opts)
        al_rev = {v: k for k, v in self._av_lang_opts}
        sl_map = dict(self._sub_lang_opts)
        sl_rev = {v: k for k, v in self._sub_lang_opts}
        ctk.CTkLabel(lang_row, text=t("audio_lang_label"), font=self._font(11), text_color=MUTED).pack(side="left", padx=(0, 4))
        self.alang_var = ctk.StringVar(value=al_map.get(self.s.get("audio_lang", "auto"), t("lang_auto_short")))
        ctk.CTkOptionMenu(
            lang_row, variable=self.alang_var, values=[v for _, v in self._av_lang_opts],
            width=74, height=26, corner_radius=7, fg_color=CARD2, button_color=CARD2,
            button_hover_color=HOVER, dropdown_fg_color=CARD2, dropdown_hover_color=HOVER,
            text_color=TEXT, dropdown_text_color=TEXT, font=self._font(11),
            command=lambda lbl: (self.s.__setitem__("audio_lang", al_rev.get(lbl, "auto")), save_settings(self.s)),
        ).pack(side="left", padx=(0, 12))
        ctk.CTkLabel(lang_row, text=t("sub_lang_label"), font=self._font(11), text_color=MUTED).pack(side="left", padx=(0, 4))
        self.slang_var = ctk.StringVar(value=sl_map.get(self.s.get("sub_lang", "auto"), t("lang_auto_short")))
        ctk.CTkOptionMenu(
            lang_row, variable=self.slang_var, values=[v for _, v in self._sub_lang_opts],
            width=74, height=26, corner_radius=7, fg_color=CARD2, button_color=CARD2,
            button_hover_color=HOVER, dropdown_fg_color=CARD2, dropdown_hover_color=HOVER,
            text_color=TEXT, dropdown_text_color=TEXT, font=self._font(11),
            command=lambda lbl: (self.s.__setitem__("sub_lang", sl_rev.get(lbl, "auto")), save_settings(self.s)),
        ).pack(side="left")

        if self.adv_open:
            self.adv_frame.grid(row=5, column=0, columnspan=2, sticky="ew", padx=14, pady=(0, 10))

        # --- action + progress
        act = ctk.CTkFrame(v, fg_color="transparent")
        act.grid(row=4, column=0, sticky="ew", padx=18, pady=(2, 0))
        act.grid_columnconfigure(0, weight=1)
        self.dl_btn = ctk.CTkButton(
            act, text=t("download"), height=46, corner_radius=12, fg_color=ACCENT,
            hover_color=ACCENT_HOVER, text_color="#ffffff", font=self._font(16, "bold"), command=self.start,
        )
        self.dl_btn.grid(row=0, column=0, sticky="ew")
        self.cancel_btn = ctk.CTkButton(
            act, text=t("stop"), width=96, height=46, corner_radius=12,
            fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(14), command=self.cancel,
        )

        self.bar = ctk.CTkProgressBar(v, height=8, corner_radius=4, progress_color=ACCENT, fg_color=CARD2)
        self.bar.grid(row=5, column=0, sticky="ew", padx=18, pady=(10, 4))
        self._bar(0)

        srow = ctk.CTkFrame(v, fg_color="transparent")
        srow.grid(row=6, column=0, sticky="ew", padx=20, pady=(4, 4))
        srow.grid_columnconfigure(0, weight=1)
        self.status = ctk.CTkLabel(
            srow, text=t("ready"), anchor="w", justify="left", wraplength=380,
            font=self._font(12), text_color=MUTED,
        )
        self.status.grid(row=0, column=0, sticky="w")
        self.play_last_btn = ctk.CTkButton(
            srow, text=t("play_now"), image=self._ico_play, compound="left",
            height=26, corner_radius=7, width=10,
            fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff",
            font=self._font(11, "bold"),
            command=lambda: self.last_item_id and self._play_item(self.last_item_id),
        )
        self.show_file_btn = ctk.CTkButton(
            srow, text=t("show_file"), height=26, corner_radius=7, width=10,
            fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11),
            command=self._show_in_folder,
        )

        self.queue_card = ctk.CTkFrame(v, fg_color=CARD, corner_radius=12)
        self.queue_card.grid_columnconfigure(0, weight=1)
        if self.show_btn_visible:
            if self.last_item_id and self.library.get(self.last_item_id):
                self.play_last_btn.grid(row=0, column=1, sticky="e", padx=(8, 0))
            self.show_file_btn.grid(row=0, column=2, sticky="e", padx=(6, 0))

    def _build_library_view(self):
        v = ctk.CTkFrame(self.content, fg_color="transparent")
        v.grid_columnconfigure(0, weight=1)
        v.grid_rowconfigure(2, weight=1)
        self.lib_view = v

        # --- row 0: search + filter + sort
        tb1 = ctk.CTkFrame(v, fg_color="transparent")
        tb1.grid(row=0, column=0, sticky="ew", padx=18, pady=(0, 6))
        tb1.grid_columnconfigure(0, weight=1)

        self.lib_search_entry = ctk.CTkEntry(
            tb1, height=34, corner_radius=9, placeholder_text=t("lib_search"),
            fg_color=CARD, border_width=0, font=self._font(12),
        )
        self.lib_search_entry.grid(row=0, column=0, sticky="ew", padx=(0, 6))
        if self.lib_query:
            self.lib_search_entry.insert(0, self.lib_query)
        self.lib_search_entry.bind("<KeyRelease>", self._on_lib_search)

        self.lib_flt_id_to_lbl = {
            "all": t("lib_all"),
            "video": t("lib_video"),
            "audio": t("lib_audio"),
            "favorites": "❤️",
            "playlists": t("lib_playlists"),
        }
        self.lib_flt_lbl_to_id = {val: k for k, val in self.lib_flt_id_to_lbl.items()}
        self.lib_flt_var = ctk.StringVar(value=self.lib_flt_id_to_lbl.get(self.lib_filter, t("lib_all")))
        ctk.CTkSegmentedButton(
            tb1, values=list(self.lib_flt_id_to_lbl.values()), variable=self.lib_flt_var,
            height=34, width=300, dynamic_resizing=False, font=self._font(11, "bold"),
            selected_color=ACCENT, selected_hover_color=ACCENT_HOVER,
            unselected_color=CARD, unselected_hover_color=CARD2, fg_color=CARD,
            command=self._on_lib_filter,
        ).grid(row=0, column=1, padx=(0, 6))

        self.lib_sort_id_to_lbl = {
            "newest": t("sort_newest"),
            "oldest": t("sort_oldest"),
            "name": t("sort_name"),
            "size": t("sort_size"),
        }
        self.lib_sort_lbl_to_id = {val: k for k, val in self.lib_sort_id_to_lbl.items()}
        self.lib_sort_var = ctk.StringVar(value=self.lib_sort_id_to_lbl.get(self.lib_sort, t("sort_newest")))
        ctk.CTkOptionMenu(
            tb1, variable=self.lib_sort_var, values=list(self.lib_sort_id_to_lbl.values()),
            width=128, height=34, corner_radius=9,
            fg_color=CARD, button_color=CARD2, button_hover_color=HOVER,
            dropdown_fg_color=CARD2, dropdown_hover_color=HOVER,
            text_color=TEXT, dropdown_text_color=TEXT,
            font=self._font(12), dropdown_font=self._font(12),
            dynamic_resizing=False, command=self._on_lib_sort,
        ).grid(row=0, column=2)

        # --- row 1: stats + add folder / refresh
        tb2 = ctk.CTkFrame(v, fg_color="transparent")
        tb2.grid(row=1, column=0, sticky="ew", padx=18, pady=(0, 6))
        tb2.grid_columnconfigure(0, weight=1)
        self.lib_stats_lbl = ctk.CTkLabel(
            tb2, text="", anchor="w", font=self._font(12), text_color=MUTED,
        )
        self.lib_stats_lbl.grid(row=0, column=0, sticky="w")
        self.lib_pl_box = ctk.CTkFrame(tb2, fg_color="transparent")
        self.lib_add_btn = ctk.CTkButton(
            tb2, text=f"{t('lib_add_menu')} ▾", width=106, height=28, corner_radius=8,
            fg_color=CARD, hover_color=CARD2, text_color=TEXT, font=self._font(12),
            command=self._show_lib_add_menu,
        )
        self.lib_add_btn.grid(row=0, column=2, padx=(6, 0))
        self.lib_ref_btn = ctk.CTkButton(
            tb2, text=t("lib_refresh"), width=90, height=28, corner_radius=8,
            fg_color=CARD, hover_color=CARD2, text_color=TEXT, font=self._font(12),
            command=self._lib_refresh_all,
        )
        self.lib_ref_btn.grid(row=0, column=3, padx=(6, 0))
        ctk.CTkButton(
            tb2, text="⋮", width=30, height=28, corner_radius=8,
            fg_color=CARD, hover_color=CARD2, text_color=TEXT, font=self._font(14, "bold"),
            command=self._show_lib_toolbar_menu,
        ).grid(row=0, column=4, padx=(6, 0))

        # --- row 2: scrollable cards
        self.lib_scroll = ctk.CTkScrollableFrame(
            v, fg_color="transparent", corner_radius=0,
            scrollbar_button_color=CARD2, scrollbar_button_hover_color=HOVER,
        )
        self.lib_scroll.grid(row=2, column=0, sticky="nsew", padx=12, pady=(0, 6))
        self.lib_scroll.grid_columnconfigure(0, weight=1)

    def _build_audio_bar(self):
        bar = ctk.CTkFrame(
            self, fg_color=CARD, corner_radius=12,
            border_width=1, border_color=BORDER,
        )
        bar.grid_columnconfigure(0, weight=1)
        self.audio_bar = bar

        top = ctk.CTkFrame(bar, fg_color="transparent")
        top.grid(row=0, column=0, sticky="ew", padx=10, pady=(7, 2))
        top.grid_columnconfigure(1, weight=1)

        self.ab_cover = ctk.CTkLabel(top, text="", width=40, height=40, fg_color=CARD2, corner_radius=8)
        self.ab_cover.grid(row=0, column=0, rowspan=2, padx=(0, 10))
        self.ab_title = ctk.CTkLabel(top, text="", anchor="w", font=self._font(12, "bold"))
        self.ab_title.grid(row=0, column=1, sticky="ew")
        self.ab_meta = ctk.CTkLabel(top, text="", anchor="w", font=self._font(11), text_color=MUTED)
        self.ab_meta.grid(row=1, column=1, sticky="ew")

        ctrls = ctk.CTkFrame(top, fg_color="transparent")
        ctrls.grid(row=0, column=2, rowspan=2, sticky="e", padx=(8, 0))
        ib = dict(width=28, height=28, corner_radius=7, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11))
        ctk.CTkButton(ctrls, text="", image=self._ico_prev, command=lambda: self._step_audio(-1), **ib).pack(side="left", padx=1)
        self.ab_play_btn = ctk.CTkButton(
            ctrls, text="",
            image=self._ico_pause if (self.audio_engine.is_playing() and not self.audio_engine.is_paused()) else self._ico_play,
            width=34, height=28, corner_radius=7, fg_color=ACCENT, hover_color=ACCENT_HOVER,
            command=self._toggle_inline_audio,
        )
        self.ab_play_btn.pack(side="left", padx=2)
        ctk.CTkButton(ctrls, text="", image=self._ico_next, command=lambda: self._step_audio(1), **ib).pack(side="left", padx=1)
        self.ab_shuf_btn = ctk.CTkButton(
            ctrls, text="🔀", width=26, height=28, corner_radius=7,
            fg_color=ACCENT if self.s.get("shuffle") else CARD2, hover_color=HOVER,
            text_color="#ffffff" if self.s.get("shuffle") else TEXT, font=self._font(11),
            command=self._toggle_shuffle,
        )
        self.ab_shuf_btn.pack(side="left", padx=(4, 1))
        rm = self.s.get("repeat_mode", "off")
        self.ab_rep_btn = ctk.CTkButton(
            ctrls, text="🔂" if rm == "one" else "🔁", width=26, height=28, corner_radius=7,
            fg_color=ACCENT if rm != "off" else CARD2, hover_color=HOVER,
            text_color="#ffffff" if rm != "off" else TEXT, font=self._font(11),
            command=self._cycle_repeat,
        )
        self.ab_rep_btn.pack(side="left", padx=1)
        ctk.CTkButton(ctrls, text="🎤", command=self._open_lyrics_dlg, **ib).pack(side="left", padx=1)
        ctk.CTkButton(ctrls, text="🎛", command=self._open_eq_dlg, **ib).pack(side="left", padx=1)
        self.ab_sleep_btn = ctk.CTkButton(
            ctrls, text="🌙", width=26, height=28, corner_radius=7,
            fg_color=ACCENT if (self.sleep_end_ts > 0 or self.sleep_end_track) else CARD2,
            hover_color=HOVER, text_color="#ffffff" if (self.sleep_end_ts > 0 or self.sleep_end_track) else TEXT,
            font=self._font(11), command=self._show_sleep_menu,
        )
        self.ab_sleep_btn.pack(side="left", padx=1)

        self.ab_vol = ctk.CTkSlider(
            ctrls, from_=0, to=1, width=62, height=14,
            progress_color=ACCENT, button_color=ACCENT, button_hover_color=ACCENT_HOVER,
            command=self._on_audio_vol,
        )
        self.ab_vol.set(self.s.get("volume", 0.85))
        self.ab_vol.pack(side="left", padx=(5, 4))

        ctk.CTkButton(ctrls, text="↗", command=self._expand_audio_to_player, **ib).pack(side="left", padx=1)
        ctk.CTkButton(ctrls, text="✕", command=self._stop_inline_audio, **ib).pack(side="left", padx=(1, 0))

        bot = ctk.CTkFrame(bar, fg_color="transparent")
        bot.grid(row=1, column=0, sticky="ew", padx=12, pady=(0, 7))
        bot.grid_columnconfigure(1, weight=1)
        self.ab_cur = ctk.CTkLabel(bot, text="0:00", width=40, font=self._font(10), text_color=MUTED)
        self.ab_cur.grid(row=0, column=0)
        self.ab_seek = ctk.CTkSlider(
            bot, from_=0, to=1000, height=14,
            progress_color=ACCENT, button_color=ACCENT, button_hover_color=ACCENT_HOVER,
            command=self._on_seek_drag,
        )
        self.ab_seek.set(0)
        self.ab_seek.grid(row=0, column=1, sticky="ew", padx=8)
        self.ab_seek.bind("<ButtonPress-1>", self._on_seek_press, add="+")
        self.ab_seek.bind("<ButtonRelease-1>", self._on_seek_release, add="+")
        self.ab_dur = ctk.CTkLabel(bot, text="0:00", width=40, font=self._font(10), text_color=MUTED)
        self.ab_dur.grid(row=0, column=2)

    # ------------------------------------------------------------ tab & library UI
    def _on_tab_click(self, label):
        tid = self.tab_lbl_to_id.get(label, "download")
        self._switch_tab(tid)

    def _switch_tab(self, tid):
        self.active_tab = tid if tid in ("download", "library") else "download"
        self.tab_var.set(self.tab_id_to_lbl[self.active_tab])
        if self.active_tab == "library":
            self.dl_view.grid_remove()
            self.lib_view.grid(row=0, column=0, sticky="nsew")
            self._render_library()
        else:
            self.lib_view.grid_remove()
            self.dl_view.grid(row=0, column=0, sticky="nsew")

    def _on_lib_search(self, _event=None):
        q = self.lib_search_entry.get().strip()
        if q == self.lib_query:
            return
        self.lib_query = q
        self.lib_limit = LIB_PAGE_SIZE
        if self._lib_search_after:
            try:
                self.after_cancel(self._lib_search_after)
            except Exception:
                pass
        self._lib_search_after = self.after(200, self._render_library)

    def _on_lib_filter(self, label):
        self.lib_filter = self.lib_flt_lbl_to_id.get(label, "all")
        self.lib_limit = LIB_PAGE_SIZE
        self._render_library()

    def _on_lib_sort(self, label):
        self.lib_sort = self.lib_sort_lbl_to_id.get(label, "newest")
        self._render_library()

    def _lib_load_more(self):
        self.lib_limit += LIB_PAGE_SIZE
        self._render_library()

    def _get_lib_thumb(self, item, size=(112, 63), radius=14):
        tp = self.library.thumb_path(item)
        mtime = tp.stat().st_mtime if tp else 0
        key = (item["id"], mtime, size[0], size[1], int(item.get("last_pos") or 0), ACCENT)
        cached = self._lib_thumbs.get(key)
        if cached:
            return cached
        img = None
        if tp:
            try:
                raw = Image.open(tp).convert("RGB")
                tw, th = size[0] * 2, size[1] * 2
                r = max(tw / raw.width, th / raw.height)
                nw, nh = max(tw, int(raw.width * r + 0.5)), max(th, int(raw.height * r + 0.5))
                raw = raw.resize((nw, nh), Image.LANCZOS)
                l, top = (nw - tw) // 2, (nh - th) // 2
                img = rounded(raw.crop((l, top, l + tw, top + th)), radius)
            except Exception:
                img = None
        if img is None:
            img = make_placeholder_thumb(item.get("kind", "video"), item.get("ext", ""), (size[0] * 2, size[1] * 2), radius)
        # Overlay subtle watch/listen progress bar for resumable items
        lpos = float(item.get("last_pos") or 0.0)
        dur = float(item.get("duration") or 0.0)
        if size[0] >= 80 and lpos > 5.0 and dur >= 60.0:
            frac = max(0.03, min(1.0, lpos / dur))
            img = img.copy()
            d = ImageDraw.Draw(img)
            w, h = img.size
            bh = 8
            d.rectangle([0, h - bh, w, h], fill=(0, 0, 0, 170))
            hx = ACCENT.lstrip("#")
            rgb = (int(hx[0:2], 16), int(hx[2:4], 16), int(hx[4:6], 16), 255)
            d.rectangle([0, h - bh, int(w * frac), h], fill=rgb)
        ctk_img = ctk.CTkImage(img, size=size)
        self._lib_thumbs[key] = ctk_img
        return ctk_img

    def _render_library(self):
        self._lib_search_after = None
        self._update_tab_labels()
        for w in self.lib_scroll.winfo_children():
            w.destroy()
        self._lib_cards.clear()
        self._lib_play_btns.clear()

        items = self.library.list_items(
            "all" if self.lib_filter == "playlists" else self.lib_filter,
            self.lib_query,
            self.lib_sort,
            playlist_id=self.lib_playlist_id if self.lib_filter == "playlists" else None,
        )
        self._render_lib_playlist_bar()
        total_size = sum(it.get("size") or 0 for it in items)
        if self.lib_scanning and self.lib_scan_msg:
            self.lib_stats_lbl.configure(text=self.lib_scan_msg, text_color=WARN_COL)
        else:
            self.lib_stats_lbl.configure(
                text=t("lib_stats", n=len(items), size=fmt_bytes(total_size) if total_size else f"0 {t('units').split(',')[0]}"),
                text_color=MUTED,
            )

        if not items:
            if self.library.count() == 0:
                ec = ctk.CTkFrame(self.lib_scroll, fg_color=CARD, corner_radius=14)
                ec.grid(row=0, column=0, sticky="ew", padx=6, pady=24)
                ctk.CTkLabel(ec, text=t("lib_empty_title"), font=self._font(16, "bold")).pack(pady=(28, 6))
                ctk.CTkLabel(
                    ec, text=t("lib_empty_sub"), font=self._font(12), text_color=MUTED,
                    wraplength=460, justify="center",
                ).pack(padx=24, pady=(0, 18))
                brow = ctk.CTkFrame(ec, fg_color="transparent")
                brow.pack(pady=(0, 28))
                ctk.CTkButton(
                    brow, text=t("lib_scan_dl"), height=36, corner_radius=10,
                    fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", font=self._font(13, "bold"),
                    command=lambda: self._lib_start_scan(self.folder_var.get().strip() or DEFAULTS["folder"]),
                ).pack(side="left", padx=6)
                ctk.CTkButton(
                    brow, text=t("lib_pick_folder"), height=36, corner_radius=10,
                    fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(13),
                    command=self._lib_pick_and_scan,
                ).pack(side="left", padx=6)
            else:
                ctk.CTkLabel(
                    self.lib_scroll, text=t("lib_no_match"),
                    font=self._font(13), text_color=MUTED,
                ).grid(row=0, column=0, pady=40)
            return

        shown = items[:self.lib_limit]
        is_audio_playing = self.audio_engine.is_playing() and not self.audio_engine.is_paused()

        for row, it in enumerate(shown):
            iid = it["id"]
            exists = it.get("exists", True)
            is_active = iid == self.cur_audio_id

            card = ctk.CTkFrame(
                self.lib_scroll, fg_color=CARD if exists else CARD2, corner_radius=12,
                border_width=2 if is_active else 0,
                border_color=ACCENT if is_active else CARD,
            )
            card.grid(row=row, column=0, sticky="ew", padx=6, pady=(0, 7))
            card.grid_columnconfigure(1, weight=1)
            self._lib_cards[iid] = card

            thumb_img = self._get_lib_thumb(it, size=(112, 63), radius=14)
            t_lbl = ctk.CTkLabel(card, image=thumb_img, text="", cursor="hand2" if exists else "arrow")
            t_lbl.grid(row=0, column=0, rowspan=2, padx=10, pady=9)

            title = it.get("title") or ""
            if len(title) > 58:
                title = title[:55] + "…"
            name_lbl = ctk.CTkLabel(
                card, text=title, anchor="w", justify="left",
                font=self._font(13, "bold"),
                text_color=TEXT if exists else MUTED,
                cursor="hand2" if exists else "arrow",
            )
            name_lbl.grid(row=0, column=1, sticky="sw", padx=(0, 8), pady=(11, 0))

            if exists:
                parts = [it.get("channel")]
                if it.get("duration"):
                    parts.append(fmt_time(it["duration"]))
                if it.get("ext"):
                    parts.append(it["ext"])
                if it.get("resolution"):
                    parts.append(it["resolution"])
                if it.get("size"):
                    parts.append(fmt_bytes(it["size"]))
                meta = " · ".join(p for p in parts if p)
                meta_color = MUTED
            else:
                meta = f"⚠ {t('lib_missing')} · {it.get('ext', '')}"
                meta_color = WARN_COL

            meta_lbl = ctk.CTkLabel(
                card, text=meta, anchor="w", justify="left",
                font=self._font(11), text_color=meta_color,
                cursor="hand2" if exists else "arrow",
            )
            meta_lbl.grid(row=1, column=1, sticky="nw", padx=(0, 8), pady=(2, 11))

            if exists:
                for w in (t_lbl, name_lbl, meta_lbl):
                    w.bind("<Button-1>", lambda e, _id=iid: self._play_item(_id))

            btns = ctk.CTkFrame(card, fg_color="transparent")
            btns.grid(row=0, column=2, rowspan=2, padx=(4, 10), sticky="e")

            if exists:
                p_icon = self._ico_pause if (is_active and is_audio_playing) else self._ico_play
                p_btn = ctk.CTkButton(
                    btns, text="", image=p_icon, width=32, height=30, corner_radius=8,
                    fg_color=ACCENT if is_active else CARD2,
                    hover_color=ACCENT_HOVER if is_active else HOVER,
                    command=lambda _id=iid: self._play_item(_id),
                )
                p_btn.pack(side="left", padx=2)
                self._lib_play_btns[iid] = p_btn

                if it.get("favorite"):
                    ctk.CTkLabel(btns, text="❤️", font=self._font(12)).pack(side="left", padx=2)

                ctk.CTkButton(
                    btns, text="⋮", width=30, height=30, corner_radius=8,
                    fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(14, "bold"),
                    command=lambda _it=it: self._show_card_menu(_it),
                ).pack(side="left", padx=2)
            else:
                if it.get("url"):
                    ctk.CTkButton(
                        btns, text="↻", width=32, height=30, corner_radius=8,
                        fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", font=self._font(13, "bold"),
                        command=lambda _u=it["url"]: self._redownload_url(_u),
                    ).pack(side="left", padx=2)
                ctk.CTkButton(
                    btns, text="✕", width=30, height=30, corner_radius=8,
                    fg_color=CARD2, hover_color=HOVER, text_color=ERR_COL, font=self._font(12),
                    command=lambda _id=iid: self._remove_item(_id, False),
                ).pack(side="left", padx=2)

        rem = len(items) - len(shown)
        if rem > 0:
            ctk.CTkButton(
                self.lib_scroll, text=t("lib_load_more", n=rem), height=34, corner_radius=10,
                fg_color=CARD, hover_color=CARD2, font=self._font(12, "bold"),
                command=self._lib_load_more,
            ).grid(row=len(shown), column=0, pady=(4, 10))

    def _update_active_card_styles(self):
        is_audio_playing = self.audio_engine.is_playing() and not self.audio_engine.is_paused()
        for iid, card in self._lib_cards.items():
            is_active = iid == self.cur_audio_id
            card.configure(
                border_width=2 if is_active else 0,
                border_color=ACCENT if is_active else CARD,
            )
            btn = self._lib_play_btns.get(iid)
            if btn:
                btn.configure(
                    image=self._ico_pause if (is_active and is_audio_playing) else self._ico_play,
                    fg_color=ACCENT if is_active else CARD2,
                    hover_color=ACCENT_HOVER if is_active else HOVER,
                )

    def _reveal_path(self, path):
        if path and os.path.exists(path):
            subprocess.Popen(["explorer", "/select,", os.path.normpath(path)])

    def _redownload_url(self, url):
        self.url_var.set(url)
        self._switch_tab("download")

    def _remove_item(self, item_id, delete_file):
        if item_id == self.cur_audio_id:
            self._stop_inline_audio()
        self.library.remove(item_id, delete_file=delete_file)
        self.media_server.notify_refresh(self._current_queue())
        self._render_library()

    def _confirm_delete(self, item):
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("del_title"))
        dlg.geometry("420x180")
        dlg.resizable(False, False)
        dlg.transient(self)
        dlg.grab_set()
        try:
            dlg.iconbitmap(str(resource("icon.ico")))
        except Exception:
            pass
        dlg.update_idletasks()
        x = self.winfo_rootx() + (self.winfo_width() - 420) // 2
        y = self.winfo_rooty() + (self.winfo_height() - 180) // 2
        dlg.geometry(f"420x180+{max(0, x)}+{max(0, y)}")

        name = item.get("title") or ""
        if len(name) > 52:
            name = name[:49] + "…"
        ctk.CTkLabel(
            dlg, text=t("del_title"), font=self._font(15, "bold"),
        ).pack(pady=(20, 6), padx=20)
        ctk.CTkLabel(
            dlg, text=t("del_msg", name=name), font=self._font(12),
            text_color=MUTED, wraplength=380, justify="center",
        ).pack(pady=(0, 20), padx=20)

        brow = ctk.CTkFrame(dlg, fg_color="transparent")
        brow.pack(pady=(0, 16))
        ctk.CTkButton(
            brow, text=t("del_from_list"), height=34, corner_radius=9,
            fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(12, "bold"),
            command=lambda: (dlg.destroy(), self._remove_item(item["id"], False)),
        ).pack(side="left", padx=5)
        ctk.CTkButton(
            brow, text=t("del_from_disk"), height=34, corner_radius=9,
            fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", font=self._font(12, "bold"),
            command=lambda: (dlg.destroy(), self._remove_item(item["id"], True)),
        ).pack(side="left", padx=5)
        ctk.CTkButton(
            brow, text=t("del_cancel"), width=80, height=34, corner_radius=9,
            fg_color="transparent", hover_color=CARD2, text_color=MUTED, font=self._font(12),
            command=dlg.destroy,
        ).pack(side="left", padx=5)

    def _show_lib_add_menu(self):
        m = tk.Menu(self, tearoff=0, bg=CARD, fg=TEXT, activebackground=ACCENT, activeforeground="#ffffff")
        m.add_command(label=t("lib_add_files"), command=self._lib_pick_files)
        m.add_command(label=t("lib_add_folder"), command=self._lib_pick_and_scan)
        m.add_command(label=t("lib_scan_device"), command=self._lib_scan_device)
        self._popup_menu(m)

    def _lib_pick_files(self):
        if self.lib_scanning:
            return
        files = filedialog.askopenfilenames(
            initialdir=self.folder_var.get() or str(Path.home()),
            filetypes=[
                ("Media files", "*.mp3 *.m4a *.opus *.flac *.wav *.ogg *.aac *.mp4 *.mkv *.webm *.mov *.avi *.m4v"),
                ("All files", "*.*"),
            ],
        )
        if not files:
            return
        self.lib_scanning = True
        self.lib_scan_cancel.clear()
        self.lib_add_btn.configure(state="disabled")
        self.lib_ref_btn.configure(state="disabled")
        self.lib_scan_msg = t("lib_scanning", n=0)
        self.lib_stats_lbl.configure(text=self.lib_scan_msg, text_color=WARN_COL)

        def work():
            def prog(added, _scanned):
                self.msgs.put(("lib_scan_prog", added))
            added = self.library.import_files(list(files), self.ffmpeg, on_progress=prog, cancel_event=self.lib_scan_cancel)
            self.msgs.put(("lib_scan_done", added))

        threading.Thread(target=work, daemon=True).start()

    def _lib_scan_device(self):
        if self.lib_scanning:
            return
        home = Path.home()
        targets = [str(p) for p in (home / "Music", home / "Videos", home / "Downloads") if p.is_dir()]
        if not targets:
            return
        self.lib_scanning = True
        self.lib_scan_cancel.clear()
        self.lib_add_btn.configure(state="disabled")
        self.lib_ref_btn.configure(state="disabled")
        self.lib_scan_msg = t("lib_scanning", n=0)
        self.lib_stats_lbl.configure(text=self.lib_scan_msg, text_color=WARN_COL)

        def work():
            total = 0
            def prog(added, _scanned):
                self.msgs.put(("lib_scan_prog", total + added))
            for folder in targets:
                if self.lib_scan_cancel.is_set():
                    break
                total += self.library.scan_folder(folder, self.ffmpeg, on_progress=prog, cancel_event=self.lib_scan_cancel)
            self.msgs.put(("lib_scan_done", total))

        threading.Thread(target=work, daemon=True).start()

    def _lib_pick_and_scan(self):
        if self.lib_scanning:
            return
        d = filedialog.askdirectory(initialdir=self.folder_var.get() or str(Path.home()))
        if d:
            self._lib_start_scan(os.path.normpath(d))

    def _lib_start_scan(self, folder):
        if self.lib_scanning or not folder:
            return
        self.lib_scanning = True
        self.lib_scan_cancel.clear()
        self.lib_add_btn.configure(state="disabled")
        self.lib_ref_btn.configure(state="disabled")
        self.lib_scan_msg = t("lib_scanning", n=0)
        self.lib_stats_lbl.configure(text=self.lib_scan_msg, text_color=WARN_COL)

        def work():
            def prog(added, _scanned):
                self.msgs.put(("lib_scan_prog", added))
            added = self.library.scan_folder(folder, self.ffmpeg, on_progress=prog, cancel_event=self.lib_scan_cancel)
            self.msgs.put(("lib_scan_done", added))

        threading.Thread(target=work, daemon=True).start()

    def _lib_refresh_all(self):
        if self.lib_scanning:
            return
        self.lib_scanning = True
        self.lib_scan_cancel.clear()
        self.lib_add_btn.configure(state="disabled")
        self.lib_ref_btn.configure(state="disabled")
        self.lib_scan_msg = t("lib_scanning", n=0)
        self.lib_stats_lbl.configure(text=self.lib_scan_msg, text_color=WARN_COL)

        def work():
            def prog(added, _scanned):
                self.msgs.put(("lib_scan_prog", added))
            added, _missing = self.library.refresh_all(self.ffmpeg, on_progress=prog, cancel_event=self.lib_scan_cancel)
            self.msgs.put(("lib_scan_done", added))

        threading.Thread(target=work, daemon=True).start()

    # ------------------------------------------------------------ playback
    def _current_queue(self):
        items = self.library.list_items(
            "all" if self.lib_filter == "playlists" else self.lib_filter,
            self.lib_query,
            self.lib_sort,
            playlist_id=self.lib_playlist_id if self.lib_filter == "playlists" else None,
        )
        return [it for it in items if it.get("exists")]

    def _render_lib_playlist_bar(self):
        for w in self.lib_pl_box.winfo_children():
            w.destroy()
        if self.lib_filter != "playlists":
            self.lib_pl_box.grid_forget()
            return
        pls = self.library.list_playlists()
        if pls and (not self.lib_playlist_id or all(p["id"] != self.lib_playlist_id for p in pls)):
            self.lib_playlist_id = pls[0]["id"]
        if pls:
            names = [p["name"] for p in pls]
            nmap = {p["name"]: p["id"] for p in pls}
            cur_name = next((p["name"] for p in pls if p["id"] == self.lib_playlist_id), names[0])
            pvar = ctk.StringVar(value=cur_name)
            ctk.CTkOptionMenu(
                self.lib_pl_box, variable=pvar, values=names, width=140, height=26, corner_radius=7,
                fg_color=CARD2, button_color=CARD2, button_hover_color=HOVER,
                dropdown_fg_color=CARD2, dropdown_hover_color=HOVER, text_color=TEXT,
                dropdown_text_color=TEXT, font=self._font(11),
                command=lambda n: (setattr(self, "lib_playlist_id", nmap.get(n)), self._render_library()),
            ).pack(side="left", padx=(0, 4))
        ctk.CTkButton(
            self.lib_pl_box, text=t("pl_new"), width=62, height=26, corner_radius=7,
            fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", font=self._font(11, "bold"),
            command=self._prompt_new_playlist,
        ).pack(side="left")
        self.lib_pl_box.grid(row=0, column=1, padx=(8, 0))

    def _prompt_new_playlist(self, attach_item_id=None):
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("lib_playlists"))
        dlg.geometry("340x140")
        dlg.resizable(False, False)
        dlg.transient(self)
        dlg.grab_set()
        ctk.CTkLabel(dlg, text=t("lib_playlists"), font=self._font(14, "bold"), text_color=TEXT).pack(pady=(16, 6))
        ev = ctk.StringVar()
        ent = ctk.CTkEntry(dlg, textvariable=ev, width=280, height=32, fg_color=CARD2, border_width=0, text_color=TEXT)
        ent.pack(pady=(0, 12))
        ent.focus()

        def _ok():
            pl = self.library.create_playlist(ev.get())
            if pl:
                self.lib_playlist_id = pl["id"]
                if attach_item_id:
                    self.library.add_to_playlist(pl["id"], attach_item_id)
            dlg.destroy()
            self._render_library()

        ctk.CTkButton(dlg, text="OK", width=100, height=30, fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", command=_ok).pack()

    def _show_lib_toolbar_menu(self):
        m = tk.Menu(self, tearoff=0, bg=CARD, fg=TEXT, activebackground=ACCENT, activeforeground="#ffffff")
        m.add_command(label=t("lib_add_files"), command=self._lib_pick_files)
        m.add_command(label=t("lib_add_folder"), command=self._lib_pick_and_scan)
        m.add_command(label=t("lib_scan_device"), command=self._lib_scan_device)
        m.add_command(label=t("lib_refresh"), command=self._lib_refresh_all)
        m.add_separator()
        m.add_command(label=t("sync_playlists"), command=self._open_sync_playlists_dlg)
        m.add_command(label=t("wifi_transfer"), command=self._open_wifi_transfer_dlg)
        self._popup_menu(m)

    def _show_card_menu(self, item):
        iid = item["id"]
        m = tk.Menu(self, tearoff=0, bg=CARD, fg=TEXT, activebackground=ACCENT, activeforeground="#ffffff")
        fav_lbl = f"{'💔' if item.get('favorite') else '❤️'}  {t('fav_toggle')}"
        m.add_command(label=fav_lbl, command=lambda: (self.library.toggle_favorite(iid), self._render_library()))
        pls = self.library.list_playlists()
        pl_menu = tk.Menu(m, tearoff=0, bg=CARD, fg=TEXT, activebackground=ACCENT, activeforeground="#ffffff")
        for pl in pls:
            if iid in (pl.get("item_ids") or []):
                pl_menu.add_command(label=f"✓ {pl['name']}", command=lambda _pid=pl["id"]: (self.library.remove_from_playlist(_pid, iid), self._render_library()))
            else:
                pl_menu.add_command(label=pl["name"], command=lambda _pid=pl["id"]: (self.library.add_to_playlist(_pid, iid), self._render_library()))
        pl_menu.add_separator()
        pl_menu.add_command(label=t("pl_new"), command=lambda: self._prompt_new_playlist(attach_item_id=iid))
        m.add_cascade(label=t("pl_add_to"), menu=pl_menu)
        m.add_command(label=f"✎  {t('edit_tags')}", command=lambda: self._open_tag_editor(item))
        m.add_command(label=f"📂  {t('show_file')}", command=lambda: self._reveal_path(item["path"]))
        m.add_separator()
        m.add_command(label=f"✕  {t('del_from_disk')}", command=lambda: self._confirm_delete(item))
        self._popup_menu(m)

    def _popup_menu(self, menu):
        self._cur_ctx_menu = menu
        try:
            menu.tk_popup(self.winfo_pointerx(), self.winfo_pointery())
        finally:
            menu.grab_release()

    def _toggle_shuffle(self):
        self.s["shuffle"] = not bool(self.s.get("shuffle"))
        save_settings(self.s)
        on = self.s["shuffle"]
        self.ab_shuf_btn.configure(fg_color=ACCENT if on else CARD2, text_color="#ffffff" if on else TEXT)

    def _cycle_repeat(self):
        cur = self.s.get("repeat_mode", "off")
        nxt = "all" if cur == "off" else ("one" if cur == "all" else "off")
        self.s["repeat_mode"] = nxt
        save_settings(self.s)
        self.ab_rep_btn.configure(
            text="🔂" if nxt == "one" else "🔁",
            fg_color=ACCENT if nxt != "off" else CARD2,
            text_color="#ffffff" if nxt != "off" else TEXT,
        )

    def _show_sleep_menu(self):
        m = tk.Menu(self, tearoff=0, bg=CARD, fg=TEXT, activebackground=ACCENT, activeforeground="#ffffff")
        m.add_command(label=t("sleep_off"), command=lambda: self._set_sleep(0, False))
        m.add_command(label=t("sleep_end_track"), command=lambda: self._set_sleep(0, True))
        for mins in (15, 30, 45, 60):
            m.add_command(label=t("sleep_min", n=mins), command=lambda _m=mins: self._set_sleep(_m, False))
        self._popup_menu(m)

    def _set_sleep(self, mins, end_of_track):
        self.sleep_end_track = bool(end_of_track)
        self.sleep_end_ts = (time.time() + mins * 60) if mins > 0 else 0.0
        active = self.sleep_end_ts > 0 or self.sleep_end_track
        self.ab_sleep_btn.configure(fg_color=ACCENT if active else CARD2, text_color="#ffffff" if active else TEXT)

    def _update_audio_bar_info(self, item):
        if not item:
            return
        cover = self._get_lib_thumb(item, size=(40, 40), radius=10)
        self._ab_cover_img = cover
        self.ab_cover.configure(image=cover)
        title = item.get("title") or ""
        if len(title) > 46:
            title = title[:43] + "…"
        self.ab_title.configure(text=title)
        meta = " · ".join(p for p in (item.get("channel"), item.get("ext")) if p)
        self.ab_meta.configure(text=meta)
        dur = item.get("duration") or 0
        self.ab_dur.configure(text=fmt_time(dur))
        playing = self.audio_engine.is_playing() and not self.audio_engine.is_paused()
        self.ab_play_btn.configure(image=self._ico_pause if playing else self._ico_play)

    def _play_item(self, item_id):
        it = self.library.get(item_id)
        if not it or not os.path.exists(it["path"]):
            self._render_library()
            return
        queue_items = self._current_queue()
        if all(x["id"] != item_id for x in queue_items):
            queue_items = [x for x in self.library.list_items("all", "", self.lib_sort) if x.get("exists")]

        if it.get("kind") == "audio" and self.audio_engine.available():
            if self.cur_audio_id == item_id and self.audio_engine.is_playing():
                paused = self.audio_engine.toggle_pause()
                self.ab_play_btn.configure(image=self._ico_play if paused else self._ico_pause)
                self._update_active_card_styles()
                return
            self.media_server.pause_external()
            start_pos = 0.0
            if self.s.get("resume_pos", True) and (it.get("duration") or 0) >= 60:
                lp = float(it.get("last_pos") or 0.0)
                if 5.0 < lp < float(it["duration"]) - 10.0:
                    start_pos = lp
            if self.audio_engine.play(it["path"], it.get("duration"), start_sec=start_pos):
                self.cur_audio_id = item_id
                self._restored_audio_pos = 0.0
                self.s["last_audio_id"] = item_id
                self.s["last_audio_pos"] = float(start_pos)
                self._update_audio_bar_info(it)
                self.ab_cur.configure(text=fmt_time(start_pos))
                dur = float(it.get("duration") or 0.0)
                self.ab_seek.set((start_pos / dur) * 1000.0 if dur > 0 else 0)
                self.audio_bar.grid(row=3, column=0, sticky="ew", padx=18, pady=(0, 6))
                self._update_active_card_styles()
                return

        if self.cur_audio_id:
            self._save_audio_pos()
        self.audio_engine.pause()
        if self.cur_audio_id:
            self.ab_play_btn.configure(image=self._ico_play)
        self._update_active_card_styles()
        self.media_server.open_item(item_id, queue_items)

    def _restore_last_audio(self):
        if self._autotest or not self.audio_engine.available():
            return
        lid = self.s.get("last_audio_id")
        if not lid:
            return
        it = self.library.get(lid)
        if not it or it.get("kind") != "audio" or not os.path.exists(it.get("path") or ""):
            return
        dur = float(it.get("duration") or 0.0)
        pos = float(self.s.get("last_audio_pos") or 0.0)
        if pos < 0 or (dur > 5.0 and pos >= dur - 2.0):
            pos = 0.0
        self.cur_audio_id = lid
        self._restored_audio_pos = pos
        self._update_audio_bar_info(it)
        self.ab_play_btn.configure(image=self._ico_play)
        self.ab_cur.configure(text=fmt_time(pos))
        self.ab_dur.configure(text=fmt_time(dur))
        self.ab_seek.set((pos / dur) * 1000.0 if dur > 0 else 0)
        self.audio_bar.grid(row=3, column=0, sticky="ew", padx=18, pady=(0, 6))

    def _save_audio_pos(self):
        if not self.cur_audio_id:
            return
        pos = float(self.audio_engine.get_position()) if self.audio_engine.is_playing() else float(self._restored_audio_pos)
        self.s["last_audio_id"] = self.cur_audio_id
        self.s["last_audio_pos"] = pos
        if self.s.get("resume_pos", True):
            try:
                self.library.set_position(
                    self.cur_audio_id,
                    pos,
                    self.audio_engine.duration,
                )
            except Exception:
                pass

    def _toggle_inline_audio(self):
        if not self.cur_audio_id:
            return
        if self.audio_engine.is_playing():
            paused = self.audio_engine.toggle_pause()
            if paused:
                self._save_audio_pos()
            else:
                self.media_server.pause_external()
            self.ab_play_btn.configure(image=self._ico_play if paused else self._ico_pause)
            self._update_active_card_styles()
        else:
            it = self.library.get(self.cur_audio_id)
            if it and os.path.exists(it["path"]):
                self.media_server.pause_external()
                start_s = float(self._restored_audio_pos or 0.0)
                self._restored_audio_pos = 0.0
                self.audio_engine.play(it["path"], it.get("duration"), start_sec=start_s)
                self.ab_play_btn.configure(image=self._ico_pause)
                self._update_active_card_styles()

    def _stop_inline_audio(self):
        self.audio_engine.stop()
        self.cur_audio_id = None
        self._restored_audio_pos = 0.0
        self.s["last_audio_id"] = ""
        self.s["last_audio_pos"] = 0.0
        self.audio_bar.grid_remove()
        self._update_active_card_styles()

    def _step_audio(self, delta, stop_if_single=False, use_crossfade=False):
        if stop_if_single and self.sleep_end_track:
            self.sleep_end_track = False
            self.ab_sleep_btn.configure(fg_color=CARD2, text_color=TEXT)
            self.ab_play_btn.configure(image=self._ico_play)
            self._update_active_card_styles()
            return
        rm = self.s.get("repeat_mode", "off")
        if stop_if_single and rm == "one" and self.cur_audio_id:
            self._play_item(self.cur_audio_id)
            return
        q = [it for it in self._current_queue() if it.get("kind") == "audio"]
        if not q:
            q = [it for it in self.library.list_items("audio", "", self.lib_sort) if it.get("exists")]
        if not q:
            return
        if stop_if_single and len(q) <= 1 and rm != "all":
            self.ab_play_btn.configure(image=self._ico_play)
            self._update_active_card_styles()
            return
        ids = [it["id"] for it in q]
        idx = ids.index(self.cur_audio_id) if self.cur_audio_id in ids else -1
        if self.s.get("shuffle") and len(q) > 1:
            choices = [x for x in q if x["id"] != self.cur_audio_id]
            nxt_it = random.choice(choices)
        else:
            nxt_it = q[(idx + delta) % len(q)]
        cf = int(self.s.get("crossfade_sec", 0) or 0)
        if use_crossfade and cf > 0 and nxt_it["id"] != self.cur_audio_id and os.path.exists(nxt_it["path"]):
            self._crossfade_fired_for = nxt_it["id"]
            if self.audio_engine.crossfade_to(nxt_it["path"], nxt_it.get("duration"), fade_sec=cf):
                self.cur_audio_id = nxt_it["id"]
                self._update_audio_bar_info(nxt_it)
                self._update_active_card_styles()
                return
        self._crossfade_fired_for = None
        self._play_item(nxt_it["id"])

    def _expand_audio_to_player(self):
        if not self.cur_audio_id:
            return
        self.audio_engine.pause()
        self.ab_play_btn.configure(image=self._ico_play)
        self._update_active_card_styles()
        q = self._current_queue()
        if all(x["id"] != self.cur_audio_id for x in q):
            q = [x for x in self.library.list_items("all", "", self.lib_sort) if x.get("exists")]
        self.media_server.open_item(self.cur_audio_id, q)

    def _toggle_adv(self):
        self.adv_open = not self.adv_open
        arrow = "▾" if self.adv_open else "▸"
        self.adv_btn.configure(text=f"{arrow}  {t('more_options')}")
        if self.adv_open:
            self.adv_frame.grid(row=5, column=0, columnspan=2, sticky="ew", padx=14, pady=(0, 10))
        else:
            self.adv_frame.grid_forget()

    def _on_audio_vol(self, val):
        v = max(0.0, min(1.0, float(val)))
        self.audio_engine.set_volume(v)
        self.s["volume"] = round(v, 3)
        if not self._autotest:
            if self._vol_save_after:
                try:
                    self.after_cancel(self._vol_save_after)
                except Exception:
                    pass
            self._vol_save_after = self.after(300, self._flush_vol_save)

    def _flush_vol_save(self):
        self._vol_save_after = None
        if not self._autotest:
            save_settings(self.s)

    def _on_seek_drag(self, val):
        if not self.cur_audio_id:
            return
        dur = self.audio_engine.duration or 0
        if dur > 0:
            self.ab_cur.configure(text=fmt_time((float(val) / 1000.0) * dur))

    def _on_seek_press(self, _event=None):
        self.audio_seeking = True

    def _on_seek_release(self, _event=None):
        self.audio_seeking = False
        if not self.cur_audio_id:
            return
        dur = self.audio_engine.duration or 0
        if dur <= 0:
            return
        sec = (self.ab_seek.get() / 1000.0) * dur
        self.ab_cur.configure(text=fmt_time(sec))
        if self._seek_after:
            try:
                self.after_cancel(self._seek_after)
            except Exception:
                pass
        self._seek_after = self.after(40, lambda _s=sec: self._commit_seek(_s))

    def _commit_seek(self, sec):
        self._seek_after = None
        if self.cur_audio_id:
            self.audio_engine.seek(sec)

    # ------------------------------------------------------------ UI state
    def _mode_id(self):
        return self.mode_lbl_to_id.get(self.mode_var.get(), "video")

    def _apply_mode(self, save=True):
        video = self._mode_id() == "video"
        fmts = VIDEO_FORMATS if video else AUDIO_FORMATS
        self._q_id_to_lbl, self._q_lbl_to_id, qs = self._q_maps(video)
        self.fmt_menu.configure(values=fmts)
        self.q_menu.configure(values=qs)
        f = self.s["vformat" if video else "aformat"]
        q = self.s["vquality" if video else "aquality"]
        self.fmt_var.set(f if f in fmts else fmts[0])
        self.q_var.set(self._q_id_to_lbl.get(q, qs[0]))
        self._on_fmt(save=save)

    def _on_fmt(self, save=True):
        video = self._mode_id() == "video"
        f = self.fmt_var.get()
        lossless = f in ("FLAC", "WAV")
        self.q_menu.configure(state="disabled" if lossless else "normal")
        if lossless:
            self.q_var.set(t("best"))
        self.cb_subs.configure(state="normal" if video else "disabled")
        self.cb_compat.configure(state="normal" if video and f != "WEBM" else "disabled")
        self.cb_thumb.configure(state="disabled" if f in ("WEBM", "WAV") else "normal")
        if save:
            self._save()

    def _save(self):
        mode = self._mode_id()
        video = mode == "video"
        self.s.update(
            mode=mode,
            folder=self.folder_var.get(),
            thumb=self.thumb_var.get(),
            subs=self.subs_var.get(),
            playlist=self.pl_var.get(),
            compat=self.compat_var.get(),
            sponsorblock=self.sb_var.get(),
        )
        self.s["vformat" if video else "aformat"] = self.fmt_var.get()
        if self.q_menu.cget("state") != "disabled":
            qid = self._q_lbl_to_id.get(self.q_var.get(), "best")
            self.s["vquality" if video else "aquality"] = qid
        save_settings(self.s)

    def _open_settings(self):
        if self._settings_dlg and self._settings_dlg.winfo_exists():
            self._settings_dlg.lift()
            return
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        self._settings_dlg = dlg
        dlg.title(t("settings"))
        dlg.geometry("620x560")
        dlg.resizable(False, False)
        dlg.transient(self)
        dlg.grab_set()
        try:
            win_native.set_window_icon(dlg, self._icon_path("ico"))
        except Exception:
            pass
        dlg.update_idletasks()
        x = self.winfo_rootx() + (self.winfo_width() - 620) // 2
        y = self.winfo_rooty() + (self.winfo_height() - 560) // 2
        dlg.geometry(f"620x560+{max(0, x)}+{max(0, y)}")

        ctk.CTkLabel(dlg, text=f"⚙  {t('settings')}", font=self._font(18, "bold"), text_color=TEXT).pack(anchor="w", padx=20, pady=(14, 8))
        tabs = ctk.CTkTabview(
            dlg, fg_color=CARD,
            segmented_button_selected_color=ACCENT,
            segmented_button_selected_hover_color=ACCENT_HOVER,
            segmented_button_unselected_color=CARD2,
            segmented_button_unselected_hover_color=HOVER,
        )
        tabs.pack(fill="both", expand=True, padx=18, pady=(0, 14))
        t_app_tab = tabs.add(t("set_appearance"))
        t_dl_tab = tabs.add(t("set_downloads"))
        t_pl_tab = tabs.add(t("set_player"))
        t_data_tab = tabs.add(t("set_data"))
        t_app = ctk.CTkScrollableFrame(t_app_tab, fg_color="transparent")
        t_app.pack(fill="both", expand=True)
        t_dl = ctk.CTkScrollableFrame(t_dl_tab, fg_color="transparent")
        t_dl.pack(fill="both", expand=True)
        t_pl = ctk.CTkScrollableFrame(t_pl_tab, fg_color="transparent")
        t_pl.pack(fill="both", expand=True)
        t_data = ctk.CTkScrollableFrame(t_data_tab, fg_color="transparent")
        t_data.pack(fill="both", expand=True)

        # --- Appearance tab
        ctk.CTkLabel(t_app, text=t("theme_label"), font=self._font(13, "bold"), text_color=TEXT).pack(anchor="w", padx=12, pady=(10, 6))
        th_grid = ctk.CTkFrame(t_app, fg_color="transparent")
        th_grid.pack(fill="x", padx=12)
        cur_th = self.s.get("theme", "dark")
        for idx, tid in enumerate(themes.THEMES):
            pal = themes.THEMES[tid]
            sel = tid == cur_th
            btn = ctk.CTkButton(
                th_grid, text=t(f"theme_{tid}"), width=116, height=34, corner_radius=9,
                fg_color=pal["card"], hover_color=pal["hover"], text_color=pal["text"],
                border_width=2 if sel else 1, border_color=ACCENT if sel else pal["border"],
                font=self._font(11, "bold" if sel else "normal"),
                command=lambda _t=tid: (dlg.destroy(), self._set_theme(_t)),
            )
            btn.grid(row=idx // 4, column=idx % 4, padx=4, pady=4, sticky="ew")

        ctk.CTkLabel(t_app, text=t("icon_label"), font=self._font(13, "bold"), text_color=TEXT).pack(anchor="w", padx=12, pady=(14, 6))
        ic_grid = ctk.CTkFrame(t_app, fg_color="transparent")
        ic_grid.pack(fill="x", padx=12)
        cur_ic = self.s.get("icon", "classic")
        self._dlg_icon_imgs = []
        for idx, iid in enumerate(themes.ICON_VARIANTS):
            sel = iid == cur_ic
            img = None
            p = self._icon_path("png", iid)
            if p.exists():
                try:
                    img = ctk.CTkImage(Image.open(p), size=(26, 26))
                    self._dlg_icon_imgs.append(img)
                except Exception:
                    img = None
            btn = ctk.CTkButton(
                ic_grid, text=t(f"icon_{iid}"), image=img, compound="top",
                width=116, height=62, corner_radius=10,
                fg_color=CARD2, hover_color=HOVER, text_color=TEXT,
                border_width=2 if sel else 1, border_color=ACCENT if sel else BORDER,
                font=self._font(10, "bold" if sel else "normal"),
                command=lambda _i=iid: (dlg.destroy(), self._set_icon(_i)),
            )
            btn.grid(row=idx // 4, column=idx % 4, padx=4, pady=4, sticky="ew")

        ctk.CTkLabel(t_app, text=t("language_label"), font=self._font(13, "bold"), text_color=TEXT).pack(anchor="w", padx=12, pady=(14, 6))
        auto_lbl = t("lang_auto")
        lmap = {auto_lbl: "auto", **{v: k for k, v in LANGS.items()}}
        cur_lp = self.s.get("lang", "auto")
        cur_ll = auto_lbl if cur_lp == "auto" else LANGS.get(get_lang(), LANGS["en"])
        lvar = ctk.StringVar(value=cur_ll)
        ctk.CTkOptionMenu(
            t_app, variable=lvar, values=[auto_lbl] + list(LANGS.values()),
            height=34, corner_radius=8, fg_color=CARD2, button_color=CARD2,
            button_hover_color=HOVER, dropdown_fg_color=CARD2, dropdown_hover_color=HOVER,
            text_color=TEXT, dropdown_text_color=TEXT,
            font=self._font(12), command=lambda name: (dlg.destroy(), self._rebuild_lang(lmap.get(name, "auto"))),
        ).pack(fill="x", padx=12)

        ctk.CTkLabel(t_app, text=t("start_tab_label"), font=self._font(13, "bold"), text_color=TEXT).pack(anchor="w", padx=12, pady=(14, 6))
        st_row = ctk.CTkFrame(t_app, fg_color="transparent")
        st_row.pack(fill="x", padx=12, pady=(0, 8))
        cur_st = self.s.get("start_tab", "download")
        def _set_start_tab(_tab):
            self.s["start_tab"] = _tab
            save_settings(self.s)
            dlg.destroy()
            self._open_settings()
        for _tid, _tk in (("download", "tab_download"), ("library", "tab_library")):
            _sel = cur_st == _tid
            ctk.CTkButton(
                st_row, text=t(_tk), width=140, height=32, corner_radius=8,
                fg_color=ACCENT if _sel else CARD2, hover_color=ACCENT_HOVER if _sel else HOVER,
                text_color="#ffffff" if _sel else TEXT, font=self._font(12, "bold" if _sel else "normal"),
                command=lambda _v=_tid: _set_start_tab(_v),
            ).pack(side="left", padx=(0, 8))

        # --- Downloads tab
        sb_sw = ctk.CTkSwitch(
            t_dl, text=t("sponsorblock"), variable=self.sb_var, progress_color=ACCENT,
            text_color=TEXT, font=self._font(12), command=self._save,
        )
        sb_sw.pack(anchor="w", padx=12, pady=(10, 8))
        ln_var = ctk.BooleanVar(value=bool(self.s.get("loudnorm", False)))
        ctk.CTkSwitch(
            t_dl, text=t("loudnorm_opt"), variable=ln_var, progress_color=ACCENT,
            text_color=TEXT, font=self._font(12),
            command=lambda: (self.s.__setitem__("loudnorm", bool(ln_var.get())), save_settings(self.s)),
        ).pack(anchor="w", padx=12, pady=8)
        dw_var = ctk.BooleanVar(value=bool(self.s.get("dup_warn", True)))
        ctk.CTkSwitch(
            t_dl, text=t("dup_warn_opt"), variable=dw_var, progress_color=ACCENT,
            text_color=TEXT, font=self._font(12),
            command=lambda: (self.s.__setitem__("dup_warn", bool(dw_var.get())), save_settings(self.s)),
        ).pack(anchor="w", padx=12, pady=8)
        tray_var = ctk.BooleanVar(value=self.s.get("tray_minimize", False))
        ctk.CTkSwitch(
            t_dl, text=t("tray_opt"), variable=tray_var, progress_color=ACCENT,
            text_color=TEXT, font=self._font(12),
            command=lambda: (self.s.__setitem__("tray_minimize", bool(tray_var.get())), save_settings(self.s), self._sync_tray_state()),
        ).pack(anchor="w", padx=12, pady=8)

        ctk.CTkLabel(t_dl, text=t("cookies_browser"), font=self._font(12, "bold"), text_color=TEXT).pack(anchor="w", padx=12, pady=(12, 4))
        cb_opts = {"none": t("cookies_none"), "chrome": "Chrome", "edge": "Edge", "firefox": "Firefox", "brave": "Brave", "opera": "Opera"}
        cb_rev = {v: k for k, v in cb_opts.items()}
        cb_var = ctk.StringVar(value=cb_opts.get(self.s.get("cookies_browser", "none"), t("cookies_none")))
        ctk.CTkOptionMenu(
            t_dl, variable=cb_var, values=list(cb_opts.values()),
            height=32, corner_radius=8, fg_color=CARD2, button_color=CARD2,
            button_hover_color=HOVER, dropdown_fg_color=CARD2, dropdown_hover_color=HOVER,
            text_color=TEXT, dropdown_text_color=TEXT,
            command=lambda lbl: (self.s.__setitem__("cookies_browser", cb_rev.get(lbl, "none")), save_settings(self.s)),
        ).pack(fill="x", padx=12)
        ck_row = ctk.CTkFrame(t_dl, fg_color="transparent")
        ck_row.pack(fill="x", padx=12, pady=(6, 4))
        ck_lbl = ctk.CTkLabel(ck_row, text=os.path.basename(self.s.get("cookies_file") or "") or "cookies.txt", font=self._font(11), text_color=MUTED)
        ck_lbl.pack(side="left", expand=True, anchor="w")

        def _pick_ck():
            p = filedialog.askopenfilename(filetypes=[("Cookies", "*.txt"), ("All", "*.*")])
            if p:
                self.s["cookies_file"] = p
                save_settings(self.s)
                ck_lbl.configure(text=os.path.basename(p))

        ctk.CTkButton(ck_row, text=t("cookies_file"), height=28, corner_radius=7, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11), command=_pick_ck).pack(side="left", padx=4)
        ctk.CTkButton(ck_row, text=t("cookies_clear"), width=68, height=28, corner_radius=7, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11), command=lambda: (self.s.__setitem__("cookies_file", ""), save_settings(self.s), ck_lbl.configure(text="cookies.txt"))).pack(side="left")

        ctk.CTkLabel(t_dl, text=t("after_queue"), font=self._font(12, "bold"), text_color=TEXT).pack(anchor="w", padx=12, pady=(12, 4))
        aq_map = {"none": t("after_none"), "sleep": t("after_sleep"), "shutdown": t("after_shutdown")}
        aq_rev = {v: k for k, v in aq_map.items()}
        aq_var = ctk.StringVar(value=aq_map.get(self.s.get("after_queue", "none"), t("after_none")))
        ctk.CTkOptionMenu(
            t_dl, variable=aq_var, values=list(aq_map.values()),
            height=32, corner_radius=8, fg_color=CARD2, button_color=CARD2,
            button_hover_color=HOVER, dropdown_fg_color=CARD2, dropdown_hover_color=HOVER,
            text_color=TEXT, dropdown_text_color=TEXT,
            command=lambda lbl: (self.s.__setitem__("after_queue", aq_rev.get(lbl, "none")), save_settings(self.s)),
        ).pack(fill="x", padx=12)
        ctk.CTkLabel(t_dl, text=t("dnd_hint"), font=self._font(11), text_color=MUTED, wraplength=440, justify="left").pack(anchor="w", padx=12, pady=(12, 6))

        # --- Player tab
        rp_var = ctk.BooleanVar(value=self.s.get("resume_pos", True))
        ctk.CTkSwitch(
            t_pl, text=t("resume_pos"), variable=rp_var, progress_color=ACCENT,
            text_color=TEXT, font=self._font(12),
            command=lambda: (self.s.__setitem__("resume_pos", bool(rp_var.get())), save_settings(self.s)),
        ).pack(anchor="w", padx=12, pady=(10, 8))
        an_var = ctk.BooleanVar(value=self.s.get("autonext", True))
        ctk.CTkSwitch(
            t_pl, text=t("autonext_opt"), variable=an_var, progress_color=ACCENT,
            text_color=TEXT, font=self._font(12),
            command=lambda: (self.s.__setitem__("autonext", bool(an_var.get())), save_settings(self.s)),
        ).pack(anchor="w", padx=12, pady=8)
        al_sw_var = ctk.BooleanVar(value=bool(self.s.get("auto_lyrics", True)))
        ctk.CTkSwitch(
            t_pl, text=t("lyrics_auto"), variable=al_sw_var, progress_color=ACCENT,
            text_color=TEXT, font=self._font(12),
            command=lambda: (self.s.__setitem__("auto_lyrics", bool(al_sw_var.get())), save_settings(self.s)),
        ).pack(anchor="w", padx=12, pady=8)

        # Crossfade selector (Off / 2s / 3s / 4s / 5s)
        ctk.CTkLabel(t_pl, text=t("crossfade_label"), font=self._font(12, "bold"), text_color=TEXT).pack(anchor="w", padx=12, pady=(14, 6))
        cf_map = {0: t("crossfade_off"), 2: t("crossfade_sec", n=2), 3: t("crossfade_sec", n=3), 4: t("crossfade_sec", n=4), 5: t("crossfade_sec", n=5)}
        cf_rev = {v: k for k, v in cf_map.items()}
        cf_var = ctk.StringVar(value=cf_map.get(int(self.s.get("crossfade_sec", 0) or 0), t("crossfade_off")))
        ctk.CTkSegmentedButton(
            t_pl, values=list(cf_map.values()), variable=cf_var, height=32,
            selected_color=ACCENT, selected_hover_color=ACCENT_HOVER,
            unselected_color=CARD2, unselected_hover_color=HOVER, fg_color=CARD2,
            command=lambda lbl: (
                self.s.__setitem__("crossfade_sec", cf_rev.get(lbl, 0)),
                save_settings(self.s),
                self.audio_engine.set_crossfade(cf_rev.get(lbl, 0)),
            ),
        ).pack(fill="x", padx=12, pady=(0, 12))

        ctk.CTkButton(
            t_pl, text=f"🎛  {t('eq_title')} & {t('eq_bass_boost')}", height=34, corner_radius=9,
            fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(12, "bold"),
            command=self._open_eq_dlg,
        ).pack(fill="x", padx=12, pady=(4, 10))

        # --- Data & About tab
        ctk.CTkButton(
            t_data, text=f"📡  {t('wifi_transfer')}", height=36, corner_radius=9,
            fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", font=self._font(12, "bold"),
            command=self._open_wifi_transfer_dlg,
        ).pack(fill="x", padx=12, pady=(10, 6))
        d_row1 = ctk.CTkFrame(t_data, fg_color="transparent")
        d_row1.pack(fill="x", padx=12, pady=4)
        ctk.CTkButton(d_row1, text=f"💽  {t('storage_title')}", height=32, corner_radius=8, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11), command=self._open_storage_dlg).pack(side="left", expand=True, fill="x", padx=(0, 4))
        ctk.CTkButton(d_row1, text=f"📊  {t('stats_title')}", height=32, corner_radius=8, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11), command=self._open_stats_dlg).pack(side="left", expand=True, fill="x", padx=(4, 0))
        d_row2 = ctk.CTkFrame(t_data, fg_color="transparent")
        d_row2.pack(fill="x", padx=12, pady=4)
        ctk.CTkButton(d_row2, text=f"↻  {t('sync_playlists')}", height=32, corner_radius=8, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11), command=self._open_sync_playlists_dlg).pack(side="left", expand=True, fill="x", padx=(0, 4))
        ctk.CTkButton(d_row2, text=f"🕘  {t('history_title')}", height=32, corner_radius=8, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11), command=self._open_history_dlg).pack(side="left", expand=True, fill="x", padx=(4, 0))
        d_row3 = ctk.CTkFrame(t_data, fg_color="transparent")
        d_row3.pack(fill="x", padx=12, pady=4)

        def _do_export():
            p = filedialog.asksaveasfilename(defaultextension=".json", initialfile="savenook-backup.json", filetypes=[("JSON", "*.json")])
            if p:
                n = self.library.export_backup(p)
                messagebox.showinfo(APP_NAME, t("backup_exported", n=n))

        def _do_import():
            p = filedialog.askopenfilename(filetypes=[("JSON", "*.json")])
            if p:
                try:
                    res = self.library.import_backup(p)
                    messagebox.showinfo(APP_NAME, t("backup_imported", p=res["playlists_added"], s=res["synced_added"], m=len(res["missing_urls"])))
                    self._render_library()
                except Exception as e:
                    messagebox.showerror(APP_NAME, str(e))

        ctk.CTkButton(d_row3, text=t("backup_export"), height=32, corner_radius=8, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11), command=_do_export).pack(side="left", expand=True, fill="x", padx=(0, 4))
        ctk.CTkButton(d_row3, text=t("backup_import"), height=32, corner_radius=8, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11), command=_do_import).pack(side="left", expand=True, fill="x", padx=(4, 0))

        cache_lbl = ctk.CTkLabel(
            t_data, text=t("cache_label", size=fmt_bytes(self.library.cache_size_bytes())),
            font=self._font(12), text_color=TEXT,
        )
        cache_lbl.pack(anchor="w", padx=12, pady=(12, 6))

        def _do_clear_cache():
            self.library.clear_cache()
            self._lib_thumbs.clear()
            cache_lbl.configure(text=t("cache_cleared"))
            if self.active_tab == "library":
                self._render_library()

        ctk.CTkButton(
            t_data, text=t("clear_cache"), height=32, corner_radius=8,
            fg_color=CARD2, hover_color=HOVER, text_color=TEXT, command=_do_clear_cache,
        ).pack(anchor="w", padx=12, pady=(0, 12))
        about_row = ctk.CTkFrame(t_data, fg_color="transparent")
        about_row.pack(fill="x", padx=12, pady=(2, 8))
        ctk.CTkLabel(about_row, text=t("about_label", v=APP_VERSION), font=self._font(12, "bold"), text_color=TEXT).pack(side="left")

        def _on_check_or_upd():
            if self.app_update:
                self._open_app_update_dlg()
            else:
                upd_app_btn.configure(state="disabled", text=t("app_upd_checking"))
                self._check_app_update(manual=True, on_done_widget=upd_app_btn)

        upd_app_btn = ctk.CTkButton(
            about_row,
            text=(t("app_upd_install_btn", v=self.app_update["tag"]) if self.app_update else t("app_upd_check_btn")),
            height=28, corner_radius=8,
            fg_color=(ACCENT if self.app_update else CARD2),
            hover_color=(ACCENT_HOVER if self.app_update else HOVER),
            text_color=("#ffffff" if self.app_update else TEXT),
            font=self._font(11, "bold" if self.app_update else "normal"),
            command=_on_check_or_upd,
        )
        upd_app_btn.pack(side="right")

        ctk.CTkButton(
            t_data, text=t("support"), height=34, corner_radius=9,
            fg_color=KOFI_COLOR, hover_color=KOFI_HOVER, text_color="#ffffff",
            font=self._font(12, "bold"), command=lambda: webbrowser.open(KOFI_URL),
        ).pack(anchor="w", padx=12, pady=(0, 10))

    # ------------------------------------------------------------ v3.0.0 feature dialogs
    def _open_eq_dlg(self):
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("eq_title"))
        dlg.geometry("420x380")
        dlg.resizable(False, False)
        dlg.transient(self)
        dlg.grab_set()
        ctk.CTkLabel(dlg, text=f"🎛  {t('eq_title')}", font=self._font(16, "bold"), text_color=TEXT).pack(anchor="w", padx=18, pady=(14, 8))
        p_map = {k: t(f"eq_{k}") for k in ("flat", "bass", "rock", "pop", "vocal", "night")}
        p_rev = {v: k for k, v in p_map.items()}
        bands = list(self.s.get("eq_bands", [0, 0, 0, 0, 0]))
        while len(bands) < 5:
            bands.append(0)
        sliders = []
        bb_var = ctk.DoubleVar(value=float(self.s.get("bass_boost", 0)))

        def _apply(preset_name="custom"):
            vals = [round(sl.get(), 1) for sl in sliders]
            bb = int(round(bb_var.get()))
            self.s["eq_preset"] = preset_name
            self.s["eq_bands"] = vals
            self.s["bass_boost"] = bb
            save_settings(self.s)
            self.audio_engine.set_eq(vals, bb)

        p_var = ctk.StringVar(value=p_map.get(self.s.get("eq_preset", "flat"), t("eq_flat")))

        def _pick_preset(lbl):
            pid = p_rev.get(lbl, "flat")
            vals = EQ_PRESETS.get(pid, [0, 0, 0, 0, 0])
            for sl, val in zip(sliders, vals):
                sl.set(val)
            _apply(pid)

        ctk.CTkOptionMenu(
            dlg, variable=p_var, values=list(p_map.values()), height=32,
            fg_color=CARD2, button_color=CARD2, button_hover_color=HOVER,
            dropdown_fg_color=CARD2, dropdown_hover_color=HOVER, text_color=TEXT, dropdown_text_color=TEXT,
            command=_pick_preset,
        ).pack(fill="x", padx=18, pady=(0, 12))

        for freq, cur_v in zip(("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz"), bands):
            row = ctk.CTkFrame(dlg, fg_color="transparent")
            row.pack(fill="x", padx=18, pady=4)
            ctk.CTkLabel(row, text=freq, width=58, anchor="w", font=self._font(11), text_color=MUTED).pack(side="left")
            sl = ctk.CTkSlider(row, from_=-12, to=12, number_of_steps=24, progress_color=ACCENT, button_color=ACCENT, button_hover_color=ACCENT_HOVER, command=lambda _v: _apply("custom"))
            sl.set(cur_v)
            sl.pack(side="left", fill="x", expand=True, padx=8)
            sliders.append(sl)

        bb_row = ctk.CTkFrame(dlg, fg_color="transparent")
        bb_row.pack(fill="x", padx=18, pady=(12, 8))
        ctk.CTkLabel(bb_row, text=t("eq_bass_boost"), width=90, anchor="w", font=self._font(12, "bold"), text_color=TEXT).pack(side="left")
        bb_sl = ctk.CTkSlider(bb_row, from_=0, to=100, variable=bb_var, progress_color=ACCENT, button_color=ACCENT, button_hover_color=ACCENT_HOVER, command=lambda _v: _apply(self.s.get("eq_preset", "custom")))
        bb_sl.pack(side="left", fill="x", expand=True, padx=8)

    def _open_lyrics_dlg(self):
        if not self.cur_audio_id:
            return
        it = self.library.get(self.cur_audio_id)
        if not it:
            return
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("lyrics_btn"))
        dlg.geometry("460x500")
        dlg.transient(self)
        ctk.CTkLabel(dlg, text=it.get("title") or t("lyrics_btn"), font=self._font(14, "bold"), text_color=TEXT, wraplength=420).pack(anchor="w", padx=16, pady=(14, 2))
        st_lbl = ctk.CTkLabel(dlg, text=t("lyrics_loading"), font=self._font(11), text_color=MUTED)
        st_lbl.pack(anchor="w", padx=16, pady=(0, 8))
        box = ctk.CTkTextbox(dlg, fg_color=CARD, text_color=TEXT, font=self._font(13), wrap="word")
        box.pack(fill="both", expand=True, padx=16, pady=(0, 14))

        def _fetch():
            res = sn_lyrics.get_lyrics(APP_DIR, it, fetch_online=bool(self.s.get("auto_lyrics", True)))

            def _ui():
                if not dlg.winfo_exists():
                    return
                box.delete("1.0", "end")
                if res.get("lines"):
                    box.insert("1.0", "\n".join(l["text"] or "♪" for l in res["lines"]))
                    st_lbl.configure(text=t("lyrics_offline") if res.get("cached") else "LRCLIB")
                elif res.get("plain"):
                    box.insert("1.0", res["plain"])
                    st_lbl.configure(text=t("lyrics_offline") if res.get("cached") else "LRCLIB")
                else:
                    st_lbl.configure(text=t("lyrics_not_found"))

            dlg.after(0, _ui)

        threading.Thread(target=_fetch, daemon=True).start()

    def _open_tag_editor(self, item):
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("edit_tags"))
        dlg.geometry("420x270")
        dlg.resizable(False, False)
        dlg.transient(self)
        dlg.grab_set()
        ctk.CTkLabel(dlg, text=t("tag_title"), font=self._font(12, "bold"), text_color=TEXT).pack(anchor="w", padx=18, pady=(14, 4))
        tv = ctk.StringVar(value=item.get("title") or "")
        tr = ctk.CTkFrame(dlg, fg_color="transparent")
        tr.pack(fill="x", padx=18)
        ctk.CTkEntry(tr, textvariable=tv, fg_color=CARD2, border_width=0, text_color=TEXT).pack(side="left", fill="x", expand=True, padx=(0, 6))
        ctk.CTkButton(tr, text=t("tag_clean"), width=96, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11), command=lambda: tv.set(platforms.strip_title_junk(tv.get()))).pack(side="left")

        ctk.CTkLabel(dlg, text=t("tag_artist"), font=self._font(12, "bold"), text_color=TEXT).pack(anchor="w", padx=18, pady=(12, 4))
        av = ctk.StringVar(value=item.get("channel") or "")
        ctk.CTkEntry(dlg, textvariable=av, fg_color=CARD2, border_width=0, text_color=TEXT).pack(fill="x", padx=18)
        cov = {"path": None}
        cov_lbl = ctk.CTkLabel(dlg, text="", font=self._font(11), text_color=MUTED)
        cov_lbl.pack(anchor="w", padx=18, pady=(6, 0))

        def _pick_cov():
            p = filedialog.askopenfilename(filetypes=[("Images", "*.jpg *.jpeg *.png *.webp")])
            if p:
                cov["path"] = p
                cov_lbl.configure(text=os.path.basename(p))

        brow = ctk.CTkFrame(dlg, fg_color="transparent")
        brow.pack(fill="x", padx=18, pady=(16, 12))
        ctk.CTkButton(brow, text=t("tag_cover"), fg_color=CARD2, hover_color=HOVER, text_color=TEXT, command=_pick_cov).pack(side="left")

        def _save_tags():
            self.library.edit_item_tags(item["id"], tv.get(), av.get(), cover_path=cov["path"], ffmpeg=self.ffmpeg)
            self._lib_thumbs.clear()
            self._render_library()
            dlg.destroy()

        ctk.CTkButton(brow, text="OK", width=90, fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", command=_save_tags).pack(side="right")

    def _open_sync_playlists_dlg(self):
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("sync_playlists"))
        dlg.geometry("500x400")
        dlg.transient(self)
        ctk.CTkLabel(dlg, text=f"↻  {t('sync_playlists')}", font=self._font(16, "bold"), text_color=TEXT).pack(anchor="w", padx=16, pady=(14, 6))
        lst = ctk.CTkScrollableFrame(dlg, fg_color=CARD)
        lst.pack(fill="both", expand=True, padx=16, pady=(0, 8))

        def _run_sync(sp):
            s_job = dict(
                mode=sp.get("mode", "audio"),
                format=sp.get("format", "MP3"),
                quality=sp.get("quality", "best"),
                thumb=True,
                subs=False,
                playlist=True,
                compat=False,
                sponsorblock=bool(self.s.get("sponsorblock", False)),
                archive_path=str(self.library.archive_path(sp["id"])),
                sync_id=sp["id"],
            )
            folder = sp.get("folder") or self.folder_var.get().strip() or DEFAULTS["folder"]
            if self.busy:
                self._queue_seq += 1
                with self._queue_lock:
                    self.dl_queue.append({"id": self._queue_seq, "urls": [sp["url"]], "folder": folder, "s": s_job, "label": f"↻ {sp['title']}"})
                self._render_queue_card()
            else:
                self._launch_job([sp["url"]], folder, s_job)
            self.library.mark_synced(sp["id"])

        def _refresh_list():
            for w in lst.winfo_children():
                w.destroy()
            sps = self.library.list_synced_playlists()
            if not sps:
                ctk.CTkLabel(lst, text=t("sync_empty"), text_color=MUTED).pack(pady=24)
                return
            for sp in sps:
                row = ctk.CTkFrame(lst, fg_color=CARD2, corner_radius=9)
                row.pack(fill="x", padx=6, pady=4)
                ctk.CTkLabel(row, text=sp["title"][:42], font=self._font(12, "bold"), text_color=TEXT, anchor="w").pack(side="left", padx=10, pady=8, expand=True, fill="x")
                ctk.CTkButton(row, text=t("sync_now"), width=74, height=26, fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", font=self._font(11), command=lambda _s=sp: _run_sync(_s)).pack(side="left", padx=4)
                ctk.CTkButton(row, text="✕", width=28, height=26, fg_color="transparent", hover_color=HOVER, text_color=ERR_COL, command=lambda _id=sp["id"]: (self.library.remove_synced_playlist(_id), _refresh_list())).pack(side="left", padx=(0, 6))

        _refresh_list()
        add_f = ctk.CTkFrame(dlg, fg_color="transparent")
        add_f.pack(fill="x", padx=16, pady=(0, 12))
        uv = ctk.StringVar(value=self.url_var.get().strip())
        ctk.CTkEntry(add_f, textvariable=uv, placeholder_text="https://...", fg_color=CARD2, border_width=0, text_color=TEXT).pack(side="left", fill="x", expand=True, padx=(0, 6))

        def _add():
            u = uv.get().strip()
            if not u.startswith(("http://", "https://")):
                return
            ttl = self.p_title.cget("text").strip()
            if ttl in (t("preview_title"), t("preview_err"), t("getting_info")):
                ttl = u
            self.library.add_synced_playlist(ttl, u, self.folder_var.get().strip() or DEFAULTS["folder"], self._mode_id(), self.fmt_var.get(), self._q_lbl_to_id.get(self.q_var.get(), "best"))
            _refresh_list()

        ctk.CTkButton(add_f, text="+ Add", width=72, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, command=_add).pack(side="left", padx=(0, 4))
        ctk.CTkButton(add_f, text=t("sync_all"), width=90, fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", command=lambda: [_run_sync(sp) for sp in self.library.list_synced_playlists()]).pack(side="left")

    def _open_wifi_transfer_dlg(self):
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("wifi_transfer"))
        dlg.geometry("420x470")
        dlg.resizable(False, False)
        dlg.transient(self)
        ctk.CTkLabel(dlg, text=f"📡  {t('wifi_transfer')}", font=self._font(16, "bold"), text_color=TEXT).pack(pady=(14, 4))
        ctk.CTkLabel(dlg, text=t("wifi_hint"), font=self._font(11), text_color=MUTED, wraplength=370, justify="center").pack(padx=16, pady=(0, 10))
        qr_lbl = ctk.CTkLabel(dlg, text="", width=220, height=220, fg_color=CARD, corner_radius=12)
        qr_lbl.pack(pady=4)
        url_lbl = ctk.CTkLabel(dlg, text="", font=self._font(11), text_color=TEXT)
        url_lbl.pack(pady=(8, 4))
        rec_lbl = ctk.CTkLabel(dlg, text=t("wifi_received", n=self.lan_server.received_count), font=self._font(11), text_color=OK_COL)
        rec_lbl.pack(pady=(0, 8))
        self._wifi_dlg_lbl = rec_lbl

        def _render_state():
            if self.lan_server.running:
                u = self.lan_server.url
                img = qr_gen.make_qr_image(u, box_size=6, border=2)
                self._wifi_qr_img = ctk.CTkImage(img, size=(210, 210))
                qr_lbl.configure(image=self._wifi_qr_img, text="")
                url_lbl.configure(text=u)
                tog_btn.configure(text=t("wifi_stop"))
            else:
                qr_lbl.configure(image=None, text="QR")
                url_lbl.configure(text="")
                tog_btn.configure(text=t("wifi_start"))

        def _toggle():
            if self.lan_server.running:
                self.lan_server.stop()
            else:
                self.lan_server.start()
            _render_state()

        brow = ctk.CTkFrame(dlg, fg_color="transparent")
        brow.pack(pady=6)
        tog_btn = ctk.CTkButton(brow, text=t("wifi_start"), fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", command=_toggle)
        tog_btn.pack(side="left", padx=4)
        ctk.CTkButton(brow, text=t("wifi_open_url"), fg_color=CARD2, hover_color=HOVER, text_color=TEXT, command=lambda: self.lan_server.url and (self.clipboard_clear(), self.clipboard_append(self.lan_server.url))).pack(side="left", padx=4)
        if not self.lan_server.running:
            self.lan_server.start()
        _render_state()

    def _open_storage_dlg(self):
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("storage_title"))
        dlg.geometry("460x420")
        dlg.transient(self)
        data = self.library.storage_breakdown()
        ctk.CTkLabel(dlg, text=f"💽  {t('storage_title')}", font=self._font(16, "bold"), text_color=TEXT).pack(anchor="w", padx=16, pady=(14, 8))
        ctk.CTkLabel(dlg, text=t("storage_video", size=fmt_bytes(data["video_bytes"]), n=data["video_count"]), font=self._font(13), text_color=TEXT).pack(anchor="w", padx=16, pady=2)
        ctk.CTkLabel(dlg, text=t("storage_audio", size=fmt_bytes(data["audio_bytes"]), n=data["audio_count"]), font=self._font(13), text_color=TEXT).pack(anchor="w", padx=16, pady=2)
        ctk.CTkLabel(dlg, text=t("storage_cache", size=fmt_bytes(data["cache_bytes"])), font=self._font(13), text_color=MUTED).pack(anchor="w", padx=16, pady=(2, 10))
        ctk.CTkLabel(dlg, text=t("storage_largest"), font=self._font(13, "bold"), text_color=TEXT).pack(anchor="w", padx=16, pady=(4, 4))
        lst = ctk.CTkScrollableFrame(dlg, fg_color=CARD)
        lst.pack(fill="both", expand=True, padx=16, pady=(0, 14))
        for item in data["largest"]:
            row = ctk.CTkFrame(lst, fg_color=CARD2, corner_radius=8)
            row.pack(fill="x", padx=4, pady=3)
            ctk.CTkLabel(row, text=f"{item['title'][:38]}  ·  {fmt_bytes(item['size'])}", font=self._font(11), text_color=TEXT, anchor="w").pack(side="left", padx=8, pady=6, expand=True, fill="x")
            ctk.CTkButton(row, text="✕", width=26, height=24, fg_color="transparent", hover_color=HOVER, text_color=ERR_COL, command=lambda _id=item["id"]: (self._remove_item(_id, True), dlg.destroy(), self._open_storage_dlg())).pack(side="left", padx=4)

    def _open_stats_dlg(self):
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("stats_title"))
        dlg.geometry("380x320")
        dlg.transient(self)
        st = self.library.get_stats()
        ctk.CTkLabel(dlg, text=f"📊  {t('stats_title')}", font=self._font(16, "bold"), text_color=TEXT).pack(anchor="w", padx=18, pady=(16, 10))
        ctk.CTkLabel(dlg, text=t("stats_downloads", n=st["downloads_total"]), font=self._font(14), text_color=TEXT).pack(anchor="w", padx=18, pady=3)
        ctk.CTkLabel(dlg, text=t("stats_listen_time", t=fmt_time(st["listen_seconds"])), font=self._font(14), text_color=TEXT).pack(anchor="w", padx=18, pady=3)
        ctk.CTkLabel(dlg, text=t("stats_top_artists"), font=self._font(13, "bold"), text_color=TEXT).pack(anchor="w", padx=18, pady=(14, 4))
        for name, secs in st["top_artists"]:
            ctk.CTkLabel(dlg, text=f"• {name[:32]} — {fmt_time(secs)}", font=self._font(12), text_color=MUTED).pack(anchor="w", padx=22, pady=2)

    def _open_history_dlg(self):
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        dlg.title(t("history_title"))
        dlg.geometry("500x400")
        dlg.transient(self)
        hdr = ctk.CTkFrame(dlg, fg_color="transparent")
        hdr.pack(fill="x", padx=16, pady=(14, 6))
        ctk.CTkLabel(hdr, text=f"🕘  {t('history_title')}", font=self._font(16, "bold"), text_color=TEXT).pack(side="left")
        lst = ctk.CTkScrollableFrame(dlg, fg_color=CARD)
        lst.pack(fill="both", expand=True, padx=16, pady=(0, 14))

        def _render():
            for w in lst.winfo_children():
                w.destroy()
            rows = self.library.list_history()
            if not rows:
                ctk.CTkLabel(lst, text=t("history_empty"), text_color=MUTED).pack(pady=24)
                return
            for h in rows[:60]:
                ctk.CTkButton(
                    lst, text=f"{h.get('title','')[:48]}  ·  {h.get('format','')}", anchor="w",
                    fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11),
                    command=lambda _u=h["url"]: (dlg.destroy(), self._redownload_url(_u)),
                ).pack(fill="x", padx=4, pady=3)

        ctk.CTkButton(hdr, text=t("history_clear"), width=80, height=26, fg_color=CARD2, hover_color=HOVER, text_color=TEXT, command=lambda: (self.library.clear_history(), _render())).pack(side="right")
        _render()

    def _set_theme(self, theme_id):
        if theme_id not in themes.THEMES or theme_id == self.s.get("theme"):
            return
        self.s["theme"] = theme_id
        save_settings(self.s)
        pal = _apply_palette(theme_id)
        ctk.set_appearance_mode(pal["mode"])
        self.configure(fg_color=BG)
        self._rebuild_ui()

    def _set_icon(self, icon_id):
        if icon_id not in themes.ICON_VARIANTS or icon_id == self.s.get("icon"):
            return
        self.s["icon"] = icon_id
        save_settings(self.s)
        self.media_server.icon_path = self._icon_path("png")
        self._apply_window_icon()
        self._rebuild_ui()

    def _rebuild_ui(self):
        for attr in ("preview_after", "_lib_search_after"):
            aid = getattr(self, attr, None)
            if aid:
                try:
                    self.after_cancel(aid)
                except Exception:
                    pass
                setattr(self, attr, None)
        url = self.url_var.get()
        self.trim_from_val = self.trim_from_var.get() if hasattr(self, "trim_from_var") else ""
        self.trim_to_val = self.trim_to_var.get() if hasattr(self, "trim_to_var") else ""
        self.preview_token += 1
        for w in self.winfo_children():
            w.destroy()
        self.thumb_img = None
        self._ab_cover_img = None
        self._lib_thumbs.clear()
        self._lib_cards.clear()
        self._lib_play_btns.clear()
        self._build()
        self._apply_mode(save=False)
        self._refresh_tools()
        self._switch_tab(self.active_tab)
        self._render_queue_card()
        if url.strip():
            self.url_var.set(url)

    def _rebuild_lang(self, code):
        if self.busy:
            self._status(t("lang_busy"), WARN_COL)
            return
        self.s["lang"] = code
        eff = detect_lang() if code == "auto" else code
        set_lang(eff)
        if not self._autotest:
            save_settings(self.s)
        self._sync_tray_state()
        self._rebuild_ui()

    def _on_playlist_toggle(self):
        self._save()
        self._schedule_preview()

    def _refresh_tools(self):
        ok = lambda v: "✓" if v else "✕"  # noqa: E731
        self.tools_lbl.configure(text=f"FFmpeg {ok(self.ffmpeg)}   ·   Deno {ok(self.deno)}")
        hints = []
        if not self.ffmpeg:
            hints.append(t("hint_ffmpeg"))
        if not self.deno:
            hints.append(t("hint_deno"))
        if hints:
            self.hints_lbl.configure(text=" · ".join(hints))
            self.hints_lbl.grid(row=1, column=0, columnspan=4, sticky="w", pady=(3, 0))
            self.install_btn.grid(row=0, column=1, padx=(8, 4))
        else:
            self.hints_lbl.grid_forget()
            self.install_btn.grid_forget()

    def _render_upd_btn(self):
        state, val = self.upd_state
        if state == "loading":
            self.upd_btn.configure(text="yt-dlp …", state="disabled")
        elif state == "checking":
            self.upd_btn.configure(text=t("upd_checking"), state="disabled")
        elif state == "latest":
            self.upd_btn.configure(text=t("upd_latest", v=val or YTDLP_VERSION), state="normal")
        elif state == "updated":
            self.upd_btn.configure(text=t("upd_ready", v=val), state="normal")
        else:
            self.upd_btn.configure(text=t("upd_btn", v=YTDLP_VERSION), state="normal")

    def _render_app_update(self):
        if self.app_update:
            tag = self.app_update["tag"]
            self.app_upd_btn.configure(text=t("app_update", v=tag))
            self.app_upd_btn.grid(row=0, column=2, padx=(4, 6))
        else:
            self.app_upd_btn.grid_forget()

    def _set_busy(self, busy):
        self.busy = busy
        if busy:
            self.dl_btn.configure(state="normal", text=t("add_to_queue"))
            self.cancel_btn.grid(row=0, column=1, padx=(8, 0))
        else:
            self.dl_btn.configure(state="normal", text=t("download"))
            self.cancel_btn.grid_forget()

    def _bar(self, v):
        self.bar.configure(progress_color=ACCENT if v > 0.005 else CARD2)
        self.bar.set(v)

    def _status(self, text, color=MUTED):
        self.status.configure(text=text, text_color=color)
        if self._autotest and not self.busy and not self._autotest_done and text[:1] in ("✅", "⚠", "❌"):
            self._autotest_done = True
            out = self._autotest.split("|")[2]
            Path(out).write_text(f"{text}\n{self.last_file or ''}", "utf-8")
            self.after(400, self.destroy)

    # ------------------------------------------------------------ actions
    def paste(self):
        try:
            self.url_var.set(self.clipboard_get().strip())
        except Exception:
            pass

    def clear_url(self):
        self.url_var.set("")
        self._auto_mode_url = None
        self.url_entry.focus()

    def pick_folder(self):
        d = filedialog.askdirectory(initialdir=self.folder_var.get() or str(Path.home()))
        if d:
            self.folder_var.set(os.path.normpath(d))
            self._save()

    def open_folder(self):
        folder = self.folder_var.get()
        try:
            os.makedirs(folder, exist_ok=True)
            os.startfile(folder)
        except OSError as e:
            if not self._autotest:
                messagebox.showerror(APP_NAME, t("cant_create_folder", err=e))

    def _show_in_folder(self):
        if self.last_file and os.path.exists(self.last_file):
            subprocess.Popen(["explorer", "/select,", os.path.normpath(self.last_file)])
        elif self.last_folder and os.path.exists(self.last_folder):
            os.startfile(self.last_folder)

    def _on_close(self, force_exit=False):
        self._save_audio_pos()
        if not self._autotest:
            self._save()
        if not force_exit and self.s.get("tray_minimize", False) and self._tray is not None:
            self.withdraw()
            return
        if self.busy and not force_exit and not messagebox.askyesno(APP_NAME, t("close_confirm")):
            return
        self._save_audio_pos()
        if not self._autotest:
            save_settings(self.s)
        self.cancel_flag.set()
        self.lib_scan_cancel.set()
        if self._tray:
            self._tray.stop()
            self._tray = None
        try:
            self.audio_engine.close()
        except Exception:
            pass
        try:
            self.lan_server.stop()
        except Exception:
            pass
        try:
            self.media_server.shutdown()
        except Exception:
            pass
        try:
            self.library.save()
        except Exception:
            pass
        self.destroy()

    # ------------------------------------------------------------ preview
    def _schedule_preview(self):
        if self.preview_after:
            try:
                self.after_cancel(self.preview_after)
            except Exception:
                pass
        self.preview_after = self.after(120, self._start_preview)

    def _base_opts(self):
        o = {"quiet": True, "no_warnings": True, "noprogress": True, "logger": Logger()}
        if self.deno:
            o["js_runtimes"] = {"deno": {"path": self.deno}}
        return o

    def _start_preview(self):
        self.preview_after = None
        urls = parse_urls(self.url_var.get())
        self.preview_token += 1
        token = self.preview_token
        if not urls:
            self.thumb_lbl.configure(image=None)
            self.thumb_img = None
            self.p_badge.pack_forget()
            self._cur_platform = None
            self._auto_mode_url = None
            self.p_title.configure(text=t("preview_title"))
            self.p_meta.configure(text=t("preview_meta"))
            return
        self.search_card.grid_forget()
        if len(urls) > 1:
            self.thumb_lbl.configure(image=None)
            self.thumb_img = None
            self.p_badge.pack_forget()
            self._cur_platform = None
            self.p_title.configure(text=t("n_links", n=len(urls)))
            self.p_meta.configure(text=t("one_by_one"))
            return
        url = urls[0]
        plat = platforms.detect_platform(url)
        self._cur_platform = plat
        self._set_platform_badge(plat)
        if plat.get("prefer_audio") and self._auto_mode_url != url and not self.busy:
            self._auto_mode_url = url
            if self._mode_id() != "audio":
                self.mode_var.set(self.mode_id_to_lbl["audio"])
                self._apply_mode(save=False)
        self.p_title.configure(text=t("searching"))
        self.p_meta.configure(text=url[:70])
        threading.Thread(target=self._preview_worker, args=(url, token, self.pl_var.get()), daemon=True).start()

    def _set_platform_badge(self, plat):
        if not plat:
            self.p_badge.pack_forget()
            return
        self.p_badge.configure(text=plat["label"], fg_color=plat.get("color") or ACCENT)
        self.p_badge.pack(anchor="w", pady=(0, 3), before=self.p_title)

    # ------------------------------------------------------------ search
    def _on_entry_enter(self):
        raw = self.url_var.get().strip()
        if raw and not parse_urls(raw):
            self._run_search()
        else:
            self.start()

    def _run_search(self, source=None):
        query = self.url_var.get().strip()
        if not query:
            return
        if parse_urls(query):
            self._schedule_preview()
            return
        if source in ("yt", "sc"):
            self.search_source = source
        self.search_loading = True
        self.search_results = []
        self._render_search_card()
        prefix = "scsearch8:" if self.search_source == "sc" else "ytsearch8:"
        src_here = self.search_source

        def work():
            results = []
            try:
                ydl_mod = _ensure_ytdlp()
                opts = self._base_opts()
                opts.update(extract_flat=True, skip_download=True, quiet=True, no_warnings=True)
                with ydl_mod.YoutubeDL(opts) as ydl:
                    sr = ydl.extract_info(f"{prefix}{query}", download=False)
                for e in (sr or {}).get("entries") or []:
                    if not isinstance(e, dict):
                        continue
                    vid = e.get("id")
                    u = e.get("url") or (f"https://www.youtube.com/watch?v={vid}" if vid and len(str(vid)) == 11 else "")
                    if not u:
                        continue
                    if src_here == "yt" and not u.startswith("http") and vid:
                        u = f"https://www.youtube.com/watch?v={vid}"
                    results.append({
                        "title": (e.get("title") or "").strip(),
                        "channel": (e.get("channel") or e.get("uploader") or "").strip(),
                        "duration": e.get("duration"),
                        "url": u,
                    })
            except Exception:
                pass
            self.msgs.put(("search_done", results))

        threading.Thread(target=work, daemon=True).start()

    def _render_search_card(self):
        for w in self.search_card.winfo_children():
            w.destroy()
        hdr = ctk.CTkFrame(self.search_card, fg_color="transparent")
        hdr.grid(row=0, column=0, sticky="ew", padx=12, pady=(8, 4))
        hdr.grid_columnconfigure(2, weight=1)
        ctk.CTkButton(
            hdr, text="YouTube", width=78, height=24, corner_radius=6,
            fg_color=ACCENT if self.search_source == "yt" else CARD2,
            hover_color=ACCENT_HOVER if self.search_source == "yt" else HOVER,
            text_color="#ffffff" if self.search_source == "yt" else TEXT,
            font=self._font(11, "bold"), command=lambda: self._run_search("yt"),
        ).grid(row=0, column=0, padx=(0, 4))
        ctk.CTkButton(
            hdr, text="SoundCloud", width=88, height=24, corner_radius=6,
            fg_color=ACCENT if self.search_source == "sc" else CARD2,
            hover_color=ACCENT_HOVER if self.search_source == "sc" else HOVER,
            text_color="#ffffff" if self.search_source == "sc" else TEXT,
            font=self._font(11, "bold"), command=lambda: self._run_search("sc"),
        ).grid(row=0, column=1)
        ctk.CTkButton(
            hdr, text="✕", width=26, height=24, corner_radius=6,
            fg_color="transparent", hover_color=HOVER, text_color=MUTED,
            command=lambda: self.search_card.grid_forget(),
        ).grid(row=0, column=3, sticky="e")

        if self.search_loading:
            ctk.CTkLabel(self.search_card, text=t("searching_results"), font=self._font(12), text_color=MUTED).grid(row=1, column=0, pady=12)
        elif not self.search_results:
            ctk.CTkLabel(self.search_card, text=t("search_no_results"), font=self._font(12), text_color=MUTED).grid(row=1, column=0, pady=12)
        else:
            for i, r in enumerate(self.search_results[:6], 1):
                dur = fmt_time(r["duration"]) if r.get("duration") else ""
                sub = " · ".join(p for p in (r.get("channel"), dur) if p)
                label = f"{r['title'][:58]}   ({sub})" if sub else r["title"][:64]
                ctk.CTkButton(
                    self.search_card, text=label, anchor="w", height=30, corner_radius=7,
                    fg_color=CARD2, hover_color=HOVER, text_color=TEXT, font=self._font(11),
                    command=lambda _u=r["url"]: (self.search_card.grid_forget(), self.url_var.set(_u)),
                ).grid(row=i, column=0, sticky="ew", padx=12, pady=(0, 4))
        self.search_card.grid(row=2, column=0, sticky="ew", padx=18, pady=(0, 8))

    def _preview_worker(self, url, token, playlist):
        fast_img = None
        fast_shown = False
        plat = platforms.detect_platform(url)

        # 1) Fast multi-platform preview via oEmbed / OpenGraph / Spotify embed
        try:
            fp = platforms.fetch_fast_preview(url, timeout=6)
        except Exception:
            fp = None
        if fp:
            plat = fp.get("platform") or plat
            t_url = fp.get("thumb_url")
            t_fb = fp.get("thumb_fallback")
            if t_url or t_fb:
                blob = platforms.fetch_cover_bytes(t_url, t_fb, timeout=6)
                if blob:
                    try:
                        img = Image.open(io.BytesIO(blob))
                        img.load()
                        fast_img = img
                    except Exception:
                        pass
            meta = fp.get("channel") or plat["label"]
            if fp.get("track_count", 0) > 1:
                meta = f"{t('spotify_tracks', n=fp['track_count'])}" + (f" · {meta}" if meta else "")
            elif fp.get("duration"):
                meta = f"{meta} · {fmt_time(fp['duration'])}" if meta else fmt_time(fp["duration"])
            if fp.get("spotify"):
                with self._cache_lock:
                    self._spotify_cache[url] = {"data": fp["spotify"], "ts": time.time()}
            fast_shown = True
            self.msgs.put(("preview", (token, fp.get("title") or plat["label"], meta, fast_img, plat)))
            if plat["id"] == "spotify":
                return

        if plat["id"] == "spotify":
            if not fast_shown:
                self.msgs.put(("preview_err", (token, t("err_url"))))
            return

        # 2) Full extraction + prefetch cache for instant download start
        inflight = None
        try:
            ydl_mod = _ensure_ytdlp()
            if not playlist:
                with self._cache_lock:
                    old = self._prefetch_inflight.get(url)
                    if old is None:
                        inflight = threading.Event()
                        self._prefetch_inflight[url] = inflight
            opts = self._base_opts()
            opts.update(skip_download=True, extract_flat="in_playlist", noplaylist=not playlist)
            with ydl_mod.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(url, download=False, process=False)
                cookies = list(ydl.cookiejar)

            if info and not playlist and info.get("_type") in (None, "video"):
                with self._cache_lock:
                    self._info_cache[url] = {"info": info, "cookies": cookies, "ts": time.time()}
                    if len(self._info_cache) > INFO_CACHE_MAX:
                        oldest_k = min(self._info_cache, key=lambda k: self._info_cache[k]["ts"])
                        self._info_cache.pop(oldest_k, None)

            if info.get("_type") in ("playlist", "multi_video"):
                entries = info.get("entries") or []
                try:
                    entries = list(entries)
                except Exception:
                    entries = []
                n = info.get("playlist_count") or len(entries)
                title = info.get("title") or "Playlist"
                meta = t("playlist_meta", n=n) + (f" · {info['uploader']}" if info.get("uploader") else "")
                p_vid = entries[0].get("id") if entries else None
                thumbs = info.get("thumbnails") or (entries[0].get("thumbnails") if entries else None) or []
            else:
                title = info.get("title") or "Untitled"
                parts = [info.get("uploader") or info.get("channel")]
                if info.get("duration"):
                    parts.append(fmt_time(info["duration"]))
                heights = [f.get("height") for f in info.get("formats") or [] if f.get("height")]
                if heights:
                    h = max(heights)
                    res = {2160: "4K", 4320: "8K", 1440: "2K"}.get(h, f"{h}p")
                    parts.append(t("up_to", res=res))
                if info.get("live_status") == "is_live":
                    parts.append(t("live"))
                meta = " · ".join(p for p in parts if p)
                p_vid = info.get("id")
                thumbs = info.get("thumbnails") or []

            img = fast_img
            if img is None:
                t_urls = []
                if p_vid and "youtube" in (info.get("extractor_key") or info.get("ie_key") or "Youtube").lower():
                    t_urls.append(f"https://i.ytimg.com/vi/{p_vid}/mqdefault.jpg")
                t_urls += [th["url"] for th in reversed(thumbs) if th.get("url")][:2]
                for u in t_urls:
                    try:
                        img = Image.open(io.BytesIO(http_get(u, 10)))
                        img.load()
                        break
                    except Exception:
                        continue
            self.msgs.put(("preview", (token, title, meta, img, plat)))
        except Exception as e:
            if not fast_shown:
                msg = re.sub(r"^ERROR:\s*", "", str(e))
                self.msgs.put(("preview_err", (token, msg)))
        finally:
            if inflight is not None:
                with self._cache_lock:
                    if self._prefetch_inflight.get(url) is inflight:
                        self._prefetch_inflight.pop(url, None)
                inflight.set()

    def _show_preview(self, token, title, meta, img, platform=None):
        if token != self.preview_token:
            return
        if platform:
            self._set_platform_badge(platform)
        self.p_title.configure(text=title if len(title) < 110 else title[:107] + "…")
        self.p_meta.configure(text=meta)
        if img is not None:
            tw, th = 320, 180
            r = max(tw / img.width, th / img.height)
            img = img.convert("RGB").resize((int(img.width * r) + 1, int(img.height * r) + 1), Image.LANCZOS)
            l, top = (img.width - tw) // 2, (img.height - th) // 2
            img = rounded(img.crop((l, top, l + tw, top + th)), 20)
            self.thumb_img = ctk.CTkImage(img, size=(160, 90))
            self.thumb_lbl.configure(image=self.thumb_img)
        else:
            self.thumb_lbl.configure(image=None)

    # ------------------------------------------------------------ download
    def _build_args(self, s, folder, outtmpl):
        a = [
            "--ignore-config", "--no-mtime", "--windows-filenames",
            "--concurrent-fragments", "4",
            "-P", folder, "-o", outtmpl,
            "--yes-playlist" if s["playlist"] else "--no-playlist",
        ]
        if self.ffmpeg:
            a += ["--ffmpeg-location", self.ffmpeg]
        if self.deno:
            a += ["--js-runtimes", f"deno:{self.deno}"]
        fmt = s["format"]
        if s["mode"] == "video":
            q = s["quality"]
            h = None if q == "best" else int(q)
            if not self.ffmpeg:
                ext = fmt.lower()
                if h:
                    a += ["-f", f"b[ext={ext}][height<={h}]/b[ext={ext}]/b[height<={h}]/b"]
                else:
                    a += ["-f", f"b[ext={ext}]/b"]
            else:
                if fmt == "WEBM":
                    a += ["-f", "bv*[ext=webm]+ba[ext=webm]/b[ext=webm]/bv*+ba/b"]
                else:
                    a += ["-f", "bv*+ba/b"]
                sort = []
                if s["compat"] and fmt != "WEBM":
                    sort += ["vcodec:h264"]
                sort += [f"res:{h}"] if h else ["res"]
                if fmt == "MP4" or (s["compat"] and fmt != "WEBM"):
                    sort += ["acodec:aac"]
                a += ["-S", ",".join(sort), "--merge-output-format", fmt.lower()]
                if fmt != "WEBM":
                    a += ["--remux-video", fmt.lower()]
                if s["subs"]:
                    sub_pref = self.s.get("sub_lang", "auto")
                    lang = get_lang()
                    if sub_pref == "all":
                        sub_langs = "all"
                    elif sub_pref and sub_pref != "auto":
                        sub_langs = sub_pref
                    else:
                        sub_langs = "en" if lang == "en" else f"{lang},en"
                    a += ["--write-auto-subs", "--sub-langs", sub_langs, "--embed-subs"]
                if s["thumb"] and fmt != "WEBM":
                    a += ["--embed-thumbnail", "--embed-metadata"]
        else:
            aq = "0" if s["quality"] == "best" else f"{s['quality']}K"
            a_lang = s.get("audio_lang") or self.s.get("audio_lang", "auto")
            a += ["-f", f"ba[language^={a_lang}]/ba/b" if a_lang and a_lang != "auto" else "ba/b"]
            a += ["-x", "--audio-format", fmt.lower(), "--audio-quality", aq]
            if self.s.get("loudnorm"):
                a += ["--postprocessor-args", "ExtractAudio+ffmpeg:-af loudnorm=I=-14:TP=-1.5:LRA=11"]
            if s["thumb"] and fmt != "WAV":
                a += ["--embed-thumbnail", "--embed-metadata"]
            elif s["thumb"]:
                a += ["--embed-metadata"]
        ck_browser = self.s.get("cookies_browser", "none")
        ck_file = (self.s.get("cookies_file") or "").strip()
        if ck_file and os.path.exists(ck_file):
            a += ["--cookies", ck_file]
        elif ck_browser and ck_browser != "none":
            a += ["--cookies-from-browser", ck_browser]
        arch = (s.get("archive_path") or "").strip()
        if arch:
            a += ["--download-archive", arch]
        tf = (s.get("trim_from") or "").strip()
        tt = (s.get("trim_to") or "").strip()
        if tf or tt:
            a += ["--download-sections", f"*{tf}-{tt}", "--force-keyframes-at-cuts"]
        if s.get("sponsorblock") and s.get("allow_sb", True):
            a += ["--sponsorblock-remove", "sponsor,selfpromo,interaction"]
        return a

    def _render_queue_card(self):
        for w in self.queue_card.winfo_children():
            w.destroy()
        with self._queue_lock:
            snap = list(self.dl_queue)
        if not snap:
            self.queue_card.grid_forget()
            return
        hdr = ctk.CTkFrame(self.queue_card, fg_color="transparent")
        hdr.grid(row=0, column=0, sticky="ew", padx=12, pady=(7, 4))
        hdr.grid_columnconfigure(0, weight=1)
        ctk.CTkLabel(hdr, text=t("queue_title", n=len(snap)), font=self._font(12, "bold"), text_color=TEXT).grid(row=0, column=0, sticky="w")
        ctk.CTkButton(
            hdr, text=t("queue_clear"), width=68, height=22, corner_radius=6,
            fg_color=CARD2, hover_color=HOVER, text_color=MUTED, font=self._font(11),
            command=self._clear_queue,
        ).grid(row=0, column=1, sticky="e")
        for idx, job in enumerate(snap[:5], 1):
            row_f = ctk.CTkFrame(self.queue_card, fg_color=CARD2, corner_radius=8)
            row_f.grid(row=idx, column=0, sticky="ew", padx=12, pady=(0, 4))
            row_f.grid_columnconfigure(0, weight=1)
            ctk.CTkLabel(row_f, text=job["label"][:52], anchor="w", font=self._font(11), text_color=TEXT).grid(row=0, column=0, sticky="ew", padx=8, pady=4)
            ctk.CTkButton(row_f, text="↑", width=24, height=22, corner_radius=5, fg_color="transparent", hover_color=HOVER, text_color=TEXT, command=lambda _id=job["id"]: self._move_queue(_id, -1)).grid(row=0, column=1, padx=1)
            ctk.CTkButton(row_f, text="↓", width=24, height=22, corner_radius=5, fg_color="transparent", hover_color=HOVER, text_color=TEXT, command=lambda _id=job["id"]: self._move_queue(_id, 1)).grid(row=0, column=2, padx=1)
            ctk.CTkButton(row_f, text="✕", width=24, height=22, corner_radius=5, fg_color="transparent", hover_color=HOVER, text_color=ERR_COL, command=lambda _id=job["id"]: self._remove_queue(_id)).grid(row=0, column=3, padx=(1, 4))
        self.queue_card.grid(row=7, column=0, sticky="ew", padx=18, pady=(4, 6))

    def _move_queue(self, qid, delta):
        with self._queue_lock:
            idx = next((i for i, j in enumerate(self.dl_queue) if j["id"] == qid), -1)
            nxt = idx + delta
            if idx >= 0 and 0 <= nxt < len(self.dl_queue):
                self.dl_queue[idx], self.dl_queue[nxt] = self.dl_queue[nxt], self.dl_queue[idx]
        self._render_queue_card()

    def _remove_queue(self, qid):
        with self._queue_lock:
            self.dl_queue = [j for j in self.dl_queue if j["id"] != qid]
        self._render_queue_card()

    def _clear_queue(self):
        with self._queue_lock:
            self.dl_queue.clear()
        self._render_queue_card()

    def start(self):
        urls = parse_urls(self.url_var.get())
        if not urls:
            self._status(t("bad_url"), WARN_COL)
            self.url_entry.focus()
            return

        mode = self._mode_id()
        has_spotify = any(platforms.is_music_resolver_url(u) for u in urls)
        if (mode == "audio" or has_spotify) and not self.ffmpeg:
            msg = t("need_ffmpeg_audio")
            self._status("❌ " + msg, ERR_COL)
            if not self._autotest:
                messagebox.showwarning(APP_NAME, msg)
            return

        if not self._autotest and len(urls) == 1 and self.s.get("dup_warn", True):
            hint_title = ""
            try:
                cur_t = (self.pv_title.cget("text") or "").strip()
                if cur_t not in (t("preview_title"), t("searching"), t("preview_err")):
                    hint_title = cur_t
            except Exception:
                pass
            dup = self.library.find_duplicate(urls[0], hint_title=hint_title, mode=mode)
            if dup:
                res = messagebox.askyesnocancel(
                    t("dup_title"),
                    t("dup_msg", name=dup.get("title") or urls[0]),
                )
                if res is None:
                    return
                if res is True:
                    self._switch_tab("library")
                    self._play_item(dup["id"])
                    return

        folder = self.folder_var.get().strip() or DEFAULTS["folder"]
        try:
            os.makedirs(folder, exist_ok=True)
        except OSError as e:
            msg = t("cant_create_folder", err=e)
            self._status("❌ " + msg.replace("\n", " "), ERR_COL)
            if not self._autotest:
                messagebox.showerror(APP_NAME, msg)
            return

        probe = os.path.join(folder, ".ytd_write_test")
        try:
            with open(probe, "w", encoding="utf-8") as f:
                f.write("ok")
            os.remove(probe)
        except OSError:
            msg = t("folder_not_writable")
            self._status("❌ " + msg, ERR_COL)
            if not self._autotest:
                messagebox.showerror(APP_NAME, msg)
            return

        if not self._autotest:
            self._save()

        qid = self._q_lbl_to_id.get(self.q_var.get(), "best")
        if self.q_menu.cget("state") == "disabled":
            qid = "best"
        s = dict(
            mode=mode,
            format=self.fmt_var.get(),
            quality=qid,
            thumb=self.thumb_var.get(),
            subs=self.subs_var.get(),
            playlist=self.pl_var.get(),
            compat=self.compat_var.get(),
            sponsorblock=self.sb_var.get(),
            trim_from=self.trim_from_var.get().strip() if hasattr(self, "trim_from_var") else "",
            trim_to=self.trim_to_var.get().strip() if hasattr(self, "trim_to_var") else "",
        )
        if self.busy:
            self._queue_seq += 1
            pt = self.p_title.cget("text").strip()
            placeholders = {t("preview_title"), t("preview_err"), t("getting_info")}
            lbl = (pt if pt and pt not in placeholders else urls[0]) if len(urls) == 1 else f"{len(urls)} links"
            with self._queue_lock:
                self.dl_queue.append({"id": self._queue_seq, "urls": urls, "folder": folder, "s": s, "label": lbl})
            self._render_queue_card()
            self.url_var.set("")
            return

        self._launch_job(urls, folder, s)

    def _launch_job(self, urls, folder, s):
        self.cancel_flag.clear()
        self.last_file = None
        self.last_item_id = None
        self.last_folder = folder
        self.part_files.clear()
        self.show_btn_visible = False
        self.play_last_btn.grid_forget()
        self.show_file_btn.grid_forget()
        self._set_busy(True)
        self._bar(0)
        if s["mode"] == "video" and not self.ffmpeg:
            self._status(t("no_ffmpeg_video"), WARN_COL)
        else:
            self._status(t("getting_info"))
        threading.Thread(target=self._download_worker, args=(urls, folder, s), daemon=True).start()

    def cancel(self):
        self.cancel_flag.set()
        self._status(t("stopping"))

    def _download_worker(self, urls, folder, s):
        ydl_mod = _ensure_ytdlp()
        ok_paths = []
        seen = set()
        failed = 0
        errors = []
        last_item_id = None
        added_any = False
        multi = len(urls) > 1
        try:
            for idx, url in enumerate(urls, 1):
                if self.cancel_flag.is_set():
                    raise DownloadCancelled()
                self.url_prefix = f"[{idx}/{len(urls)}]  " if multi else ""
                logger = Logger()
                target_folder = folder
                outtmpl = "%(title).150B [%(id)s].%(ext)s"
                try:
                    if platforms.is_music_resolver_url(url):
                        sp_paths, sp_failed, sp_errs, sp_last_id = self._download_spotify(
                            url, folder, s, ydl_mod, logger
                        )
                        failed += sp_failed
                        errors.extend(sp_errs)
                        for p in sp_paths:
                            if p not in seen:
                                seen.add(p)
                                ok_paths.append(p)
                        if sp_last_id:
                            last_item_id = sp_last_id
                            added_any = True
                        continue

                    is_playlist = False
                    if s["playlist"]:
                        o = self._base_opts()
                        o.update(extract_flat="in_playlist", noplaylist=False, skip_download=True)
                        with ydl_mod.YoutubeDL(o) as ydl:
                            pinfo = ydl.extract_info(url, download=False, process=False)
                        if pinfo and pinfo.get("_type") in ("playlist", "multi_video"):
                            is_playlist = True
                            name = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", pinfo.get("title") or "Playlist").strip(" .")
                            target_folder = os.path.join(folder, name[:120] or "Playlist")
                            outtmpl = "%(playlist_index)03d - %(title).150B.%(ext)s"
                    if self.cancel_flag.is_set():
                        raise DownloadCancelled()

                    cached = None
                    use_sb = bool(s.get("sponsorblock")) and platforms.detect_platform(url)["id"] in ("youtube", "ytmusic")
                    has_extra = bool(s.get("archive_path") or self.s.get("loudnorm") or self.s.get("cookies_file") or self.s.get("cookies_browser", "none") != "none" or self.s.get("audio_lang", "auto") != "auto")
                    if not is_playlist and not use_sb and not has_extra and not s.get("trim_from") and not s.get("trim_to"):
                        with self._cache_lock:
                            inflight = self._prefetch_inflight.get(url)
                        if inflight is not None:
                            while not inflight.wait(timeout=0.1):
                                if self.cancel_flag.is_set():
                                    raise DownloadCancelled()
                        with self._cache_lock:
                            entry = self._info_cache.get(url)
                            if entry and time.time() - entry["ts"] < INFO_CACHE_TTL:
                                cached = entry

                    run_s = dict(s, allow_sb=use_sb)
                    opts = ydl_mod.parse_options(self._build_args(run_s, target_folder, outtmpl)).ydl_opts
                    opts.update(
                        quiet=True, no_warnings=True, noprogress=True, logger=logger,
                        ignoreerrors=is_playlist,
                        progress_hooks=[self._hook],
                        postprocessor_hooks=[self._pp_hook],
                    )
                    with ydl_mod.YoutubeDL(opts) as ydl:
                        info = None
                        if cached is not None:
                            try:
                                for ck in cached["cookies"]:
                                    ydl.cookiejar.set_cookie(ck)
                                info = ydl.process_ie_result(copy.deepcopy(cached["info"]), download=True)
                            except DownloadCancelled:
                                raise
                            except Exception:
                                if self.cancel_flag.is_set():
                                    raise DownloadCancelled()
                                with self._cache_lock:
                                    self._info_cache.pop(url, None)
                                info = ydl.extract_info(url, download=True)
                        else:
                            info = ydl.extract_info(url, download=True)
                    if self.cancel_flag.is_set():
                        raise DownloadCancelled()

                    entries, e_failed = _collect_entries(info)
                    failed += e_failed
                    existing_here = 0
                    for p, entry_info in entries:
                        if p and os.path.exists(p):
                            existing_here += 1
                            if p not in seen:
                                seen.add(p)
                                ok_paths.append(p)
                            item = self.library.add_from_download(p, entry_info, s["mode"], self.ffmpeg)
                            if item:
                                last_item_id = item["id"]
                                added_any = True
                                self.library.record_history(url, item.get("title") or url, item.get("platform", ""), s["mode"], s["format"])
                                self.library.record_download_stat(1)
                        else:
                            failed += 1
                    if not entries and e_failed == 0:
                        failed += 1
                        errors.append(logger.errors[-1] if logger.errors else t("no_files"))
                    if existing_here == 0 and logger.errors:
                        errors.append(logger.errors[-1])
                    elif e_failed > 0 and logger.errors:
                        errors.extend(logger.errors)
                except DownloadCancelled:
                    raise
                except SystemExit:
                    failed += 1
                    errors.append(t("bad_params"))
                except Exception as e:
                    if self.cancel_flag.is_set():
                        raise DownloadCancelled()
                    failed += 1
                    errors.append(logger.errors[-1] if logger.errors else re.sub(r"^ERROR:\s*", "", str(e)))

            if self.cancel_flag.is_set():
                raise DownloadCancelled()

            if added_any:
                self.msgs.put(("lib_updated", None))

            ok = len(ok_paths)
            total = ok + failed
            if ok == 0:
                self.msgs.put(("error", errors[-1] if errors else t("no_files")))
            else:
                self.last_file = ok_paths[-1]
                self.last_item_id = last_item_id
                self.last_folder = os.path.dirname(self.last_file) or folder
                actual_ext = Path(self.last_file).suffix.lstrip(".").upper()
                has_sp = any(platforms.is_music_resolver_url(u) for u in urls)
                self.msgs.put(("done", (ok, total, failed, errors, actual_ext, s["mode"], s["format"], has_sp)))
        except DownloadCancelled:
            self._cleanup_parts()
            self.msgs.put(("cancelled", None))

    def _download_spotify(self, url, folder, s, ydl_mod, logger):
        """Resolve Spotify link -> match on YouTube -> download audio & tag with Spotify metadata."""
        self.msgs.put(("progress", (0, t("spotify_resolving", prefix=self.url_prefix))))
        with self._cache_lock:
            cached_sp = self._spotify_cache.get(url)
            sp = cached_sp["data"] if (cached_sp and time.time() - cached_sp["ts"] < INFO_CACHE_TTL) else None
        if not sp:
            sp = platforms.resolve_music_url(url, timeout=12)

        tracks = sp.get("tracks") or []
        is_collection = sp.get("kind") in ("album", "playlist") and len(tracks) > 1
        target_folder = folder
        if is_collection:
            clean_col = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", sp.get("title") or "Spotify").strip(" .")
            target_folder = os.path.join(folder, clean_col[:100] or "Spotify")
            os.makedirs(target_folder, exist_ok=True)

        cover_bytes = platforms.fetch_cover_bytes(sp.get("cover_url"), sp.get("cover_fallback"), timeout=10)
        audio_fmt = s["format"] if s["mode"] == "audio" else (self.s.get("aformat") or "MP3")
        audio_q = s["quality"] if s["mode"] == "audio" else (self.s.get("aquality") or "best")
        sp_s = dict(s, mode="audio", format=audio_fmt, quality=audio_q, playlist=False, thumb=False)

        ok_paths = []
        failed = 0
        errors = []
        last_item_id = None

        for idx, track in enumerate(tracks, 1):
            if self.cancel_flag.is_set():
                raise DownloadCancelled()
            label = f"{track['artist']} - {track['title']}" if track.get("artist") else track["title"]
            t_prefix = f"[{idx}/{len(tracks)}]  " if is_collection else self.url_prefix
            self.msgs.put(("progress", (0, t("spotify_matching", prefix=t_prefix, name=label[:48]))))

            try:
                search_opts = self._base_opts()
                search_opts.update(extract_flat=True, skip_download=True, quiet=True, no_warnings=True)
                with ydl_mod.YoutubeDL(search_opts) as ydl:
                    sr = ydl.extract_info(f"ytsearch5:{label} audio", download=False)
                entries = (sr or {}).get("entries") or []
                best = platforms.pick_best_yt_match(track, entries)
                if not best:
                    failed += 1
                    errors.append(f"{label}: not found")
                    continue
                vid_id = best.get("id")
                match_url = f"https://www.youtube.com/watch?v={vid_id}" if (vid_id and len(str(vid_id)) == 11) else best.get("url")
                if not match_url:
                    failed += 1
                    errors.append(f"{label}: invalid match")
                    continue

                stem = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", label).strip(" .")[:140] or f"track_{idx}"
                outtmpl = (f"{idx:03d} - {stem}.%(ext)s" if is_collection else f"{stem}.%(ext)s")
                dl_opts = ydl_mod.parse_options(self._build_args(sp_s, target_folder, outtmpl)).ydl_opts
                dl_opts.update(
                    quiet=True, no_warnings=True, noprogress=True, logger=logger,
                    progress_hooks=[self._hook],
                    postprocessor_hooks=[self._pp_hook],
                )
                with ydl_mod.YoutubeDL(dl_opts) as ydl:
                    info = ydl.extract_info(match_url, download=True)
                if self.cancel_flag.is_set():
                    raise DownloadCancelled()
                dl_entries, _ = _collect_entries(info)
                fp = dl_entries[-1][0] if dl_entries else None
                if not fp or not os.path.exists(fp):
                    failed += 1
                    errors.append(f"{label}: file not saved")
                    continue

                if s.get("thumb", True):
                    platforms.tag_audio_with_spotify(fp, track, cover_bytes, self.ffmpeg)

                meta_info = {
                    "title": track.get("title") or label,
                    "uploader": track.get("artist") or "Spotify",
                    "duration": track.get("duration_sec") or None,
                    "webpage_url": track.get("source_url") or url,
                }
                if cover_bytes:
                    try:
                        iid = make_id(fp)
                        _save_cropped_thumb(cover_bytes, self.library.thumbs_dir / f"{iid}.jpg")
                    except Exception:
                        pass
                item = self.library.add_from_download(fp, meta_info, "audio", self.ffmpeg)
                if item:
                    last_item_id = item["id"]
                    self.library.record_history(track.get("source_url") or url, item.get("title") or label, platforms.detect_platform(url)["id"], "audio", sp_s["format"])
                    self.library.record_download_stat(1)
                ok_paths.append(fp)
            except DownloadCancelled:
                raise
            except Exception as e:
                failed += 1
                errors.append(f"{label}: {str(e)[:120]}")

        return ok_paths, failed, errors, last_item_id

    def _cleanup_parts(self):
        time.sleep(0.3)
        for p in list(self.part_files):
            if not p.lower().endswith(".part"):
                continue
            candidates = (p, p + ".ytdl", p[:-5] + ".ytdl")
            for f in candidates:
                try:
                    os.remove(f)
                except OSError:
                    pass

    def _hook(self, d):
        if self.cancel_flag.is_set():
            raise DownloadCancelled()
        info = d.get("info_dict") or {}
        pl_prefix = ""
        if info.get("playlist_index") and (info.get("n_entries") or info.get("playlist_count")):
            pl_prefix = f"[{info['playlist_index']}/{info.get('n_entries') or info.get('playlist_count')}]  "
        prefix = self.url_prefix + pl_prefix
        if d["status"] == "downloading":
            tmp = d.get("tmpfilename")
            if tmp and tmp.lower().endswith(".part"):
                self.part_files.add(tmp)
            total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
            done = d.get("downloaded_bytes") or 0
            frac = done / total if total else 0
            kind_key = (
                "kind_audio" if info.get("vcodec") == "none"
                else ("kind_video" if info.get("acodec") == "none" else "kind_file")
            )
            speed = d.get("speed")
            speed_txt = f"{fmt_bytes(speed)}{t('per_sec')}" if speed else "…"
            txt = t(
                "dl_progress",
                prefix=prefix,
                kind=t(kind_key),
                pct=f"{frac * 100:.1f}",
                done=fmt_bytes(done),
                total=fmt_bytes(total),
                speed=speed_txt,
                eta=fmt_time(d.get("eta")),
            )
            self.msgs.put(("progress", (frac, txt)))
        elif d["status"] == "finished":
            self.msgs.put(("progress", (1, t("processing", prefix=prefix))))

    def _pp_hook(self, d):
        if d["status"] == "started":
            pp = d.get("postprocessor")
            key = f"pp_{pp}"
            if key in i18n.STRINGS["en"]:
                self.msgs.put(("progress", (1, f"{self.url_prefix}{t(key)}…")))

    # ------------------------------------------------------------ tools / updates
    def install_tools(self):
        if not shutil.which("winget"):
            messagebox.showinfo(APP_NAME, t("no_winget"))
            return
        self.install_btn.configure(state="disabled", text=t("installing"))

        def work():
            ids = ([] if self.ffmpeg else ["Gyan.FFmpeg"]) + ([] if self.deno else ["DenoLand.Deno"])
            for pkg in ids:
                subprocess.run(
                    ["winget", "install", "-e", "--id", pkg, "--silent",
                     "--accept-source-agreements", "--accept-package-agreements"],
                    creationflags=NO_WINDOW, capture_output=True,
                )
            self.msgs.put(("tools", None))

        threading.Thread(target=work, daemon=True).start()

    def _auto_update_check(self):
        if time.time() - self.s.get("last_update_check", 0) > 24 * 3600:
            self.update_ytdlp(manual=False)

    def update_ytdlp(self, manual):
        self.upd_state = ("checking", None)
        self._render_upd_btn()

        def work():
            try:
                _ensure_ytdlp()
                data = json.loads(http_get("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"))
                latest = data["tag_name"]
                self.s["last_update_check"] = time.time()
                if ver_tuple(latest) <= ver_tuple(YTDLP_VERSION):
                    self.msgs.put(("upd", ("latest", latest, manual)))
                    return
                asset = next(a["browser_download_url"] for a in data["assets"] if a["name"] == "yt-dlp")
                blob = http_get(asset, 120)
                tmp = PYZ.with_suffix(".tmp")
                tmp.write_bytes(blob)
                os.replace(tmp, PYZ)
                self.msgs.put(("upd", ("updated", latest, manual)))
            except Exception as e:
                self.msgs.put(("upd", ("error", str(e), manual)))

        threading.Thread(target=work, daemon=True).start()

    def _check_app_update(self, manual=False, on_done_widget=None):
        def work():
            try:
                data = json.loads(http_get(f"https://api.github.com/repos/{REPO}/releases/latest", 10))
                tag = (data.get("tag_name") or "").strip()
                html_url = (data.get("html_url") or "").strip()
                notes = (data.get("body") or "").strip()
                exe_url = ""
                exe_size = 0
                exe_sha256 = ""
                for a in data.get("assets") or []:
                    name = (a.get("name") or "").lower()
                    dl = (a.get("browser_download_url") or "").strip()
                    if name.endswith(".exe") and dl:
                        exe_url = dl
                        exe_size = int(a.get("size") or 0)
                        dig = (a.get("digest") or "").strip().lower()
                        exe_sha256 = dig[7:] if dig.startswith("sha256:") else ""
                        if name == "savenook.exe":
                            break
                if tag and ver_tuple(tag) > ver_tuple(APP_VERSION):
                    info = {
                        "tag": tag,
                        "html_url": html_url,
                        "exe_url": exe_url,
                        "exe_size": exe_size,
                        "exe_sha256": exe_sha256,
                        "notes": notes,
                    }
                    self.msgs.put(("app_update", (info, manual, on_done_widget)))
                elif manual:
                    self.msgs.put(("app_update_none", (None, on_done_widget)))
            except Exception as e:
                if manual:
                    self.msgs.put(("app_update_none", (str(e), on_done_widget)))

        threading.Thread(target=work, daemon=True).start()

    def _open_app_update_dlg(self):
        info = self.app_update
        if not info:
            return
        if self._app_upd_dlg and self._app_upd_dlg.winfo_exists():
            self._app_upd_dlg.lift()
            self._app_upd_dlg.focus_force()
            return

        dlg = ctk.CTkToplevel(self, fg_color=BG)
        self._app_upd_dlg = dlg
        dlg.title(t("app_upd_title", v=info["tag"]))
        dlg.geometry("460x310")
        dlg.resizable(False, False)
        dlg.transient(self)
        dlg.grab_set()

        tag = info["tag"]
        exe_url = info.get("exe_url") or ""
        exe_size = int(info.get("exe_size") or 0)
        size_txt = f" · {fmt_bytes(exe_size)}" if exe_size > 0 else ""

        ctk.CTkLabel(
            dlg, text=f"⬇  {t('app_upd_title', v=tag)}",
            font=self._font(16, "bold"), text_color=TEXT,
        ).pack(anchor="w", padx=18, pady=(16, 4))
        ctk.CTkLabel(
            dlg, text=t("app_upd_current", cur=APP_VERSION, new=tag) + size_txt,
            font=self._font(12.5), text_color=MUTED,
        ).pack(anchor="w", padx=18, pady=(0, 8))

        raw_lines = [
            ln.strip().lstrip("#").strip()
            for ln in (info.get("notes") or "").splitlines()
            if ln.strip() and not ln.strip().startswith("|") and not ln.strip().startswith("---")
        ]
        notes_preview = "\n".join(raw_lines[:6])
        if notes_preview:
            box = ctk.CTkTextbox(
                dlg, height=96, corner_radius=10, fg_color=CARD2,
                text_color=TEXT, font=self._font(11.5), wrap="word",
            )
            box.pack(fill="x", padx=18, pady=(0, 10))
            box.insert("1.0", notes_preview)
            box.configure(state="disabled")

        prog = ctk.CTkProgressBar(dlg, height=10, corner_radius=5, fg_color=CARD2, progress_color=ACCENT)
        prog.pack(fill="x", padx=18, pady=(4, 4))
        prog.set(0)

        status_lbl = ctk.CTkLabel(dlg, text="", font=self._font(11.5), text_color=MUTED, anchor="w")
        status_lbl.pack(fill="x", padx=18, pady=(0, 10))

        btn_row = ctk.CTkFrame(dlg, fg_color="transparent")
        btn_row.pack(fill="x", padx=18, pady=(0, 14))

        cancel_evt = threading.Event()
        upd_q = queue.Queue()
        downloading = {"v": False}

        def _on_close_dlg():
            cancel_evt.set()
            if dlg.winfo_exists():
                dlg.destroy()

        dlg.protocol("WM_DELETE_WINDOW", _on_close_dlg)

        def _apply_downloaded_exe(tmp_exe):
            if getattr(sys, "frozen", False) and os.name == "nt":
                cur_exe = os.path.abspath(sys.executable)
                bat_path = os.path.join(tempfile.gettempdir(), "savenook_apply_update.bat")
                bat_code = (
                    "@echo off\r\n"
                    "chcp 65001 >nul\r\n"
                    f'set "SRC={tmp_exe}"\r\n'
                    f'set "DST={cur_exe}"\r\n'
                    "set /a tries=0\r\n"
                    ":retry\r\n"
                    "timeout /t 1 /nobreak >nul\r\n"
                    'copy /Y "%SRC%" "%DST%" >nul 2>&1\r\n'
                    "if errorlevel 1 (\r\n"
                    "  set /a tries+=1\r\n"
                    "  if %tries% LSS 30 goto retry\r\n"
                    '  start "" "%SRC%"\r\n'
                    '  del "%~f0"\r\n'
                    "  exit /b\r\n"
                    ")\r\n"
                    'del /F /Q "%SRC%" >nul 2>&1\r\n'
                    'set "_MEIPASS="\r\n'
                    'set "_MEIPASS2="\r\n'
                    'set "_PYI_APPLICATION_HOME_DIR="\r\n'
                    'set "_PYI_ARCHIVE_FILE="\r\n'
                    'set "_PYI_PARENT_PROCESS_LEVEL="\r\n'
                    'set "_PYI_SPLASH_IPC="\r\n'
                    'start "" "%DST%"\r\n'
                    'del "%~f0"\r\n'
                )
                with open(bat_path, "w", encoding="utf-8", newline="") as f:
                    f.write(bat_code)
                flags = NO_WINDOW | getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0)
                subprocess.Popen(["cmd.exe", "/c", bat_path], creationflags=flags, close_fds=True)
                if dlg.winfo_exists():
                    dlg.destroy()
                self.after(120, lambda: self._on_close(force_exit=True))
            else:
                out_dir = self.folder_var.get().strip() or DEFAULTS["folder"]
                os.makedirs(out_dir, exist_ok=True)
                dst = os.path.join(out_dir, f"SaveNook-{tag}.exe")
                shutil.move(tmp_exe, dst)
                if dlg.winfo_exists():
                    dlg.destroy()
                messagebox.showinfo(APP_NAME, t("app_upd_saved_dev", path=dst))
                try:
                    subprocess.Popen(["explorer", "/select,", dst])
                except Exception:
                    pass

        def _poll_upd():
            if not dlg.winfo_exists():
                return
            try:
                while True:
                    ev, payload = upd_q.get_nowait()
                    if ev == "prog":
                        frac, done_b, tot_b = payload
                        prog.set(frac)
                        pct = int(frac * 100)
                        tot_s = f" / {fmt_bytes(tot_b)}" if tot_b > 0 else ""
                        status_lbl.configure(text=f"{t('app_upd_downloading')}  {pct}% · {fmt_bytes(done_b)}{tot_s}", text_color=TEXT)
                    elif ev == "done":
                        prog.set(1.0)
                        status_lbl.configure(text=t("app_upd_restarting"), text_color=OK_COL)
                        dlg.after(350, lambda p=payload: _apply_downloaded_exe(p))
                        return
                    elif ev == "err":
                        downloading["v"] = False
                        upd_btn.configure(state="normal")
                        later_btn.configure(text=t("app_upd_later"))
                        status_lbl.configure(text=t("app_upd_dl_err", err=payload), text_color=ERR_COL)
                        return
                    elif ev == "cancelled":
                        downloading["v"] = False
                        return
            except queue.Empty:
                pass
            if downloading["v"]:
                dlg.after(80, _poll_upd)

        def _start_dl():
            if downloading["v"]:
                return
            if not exe_url:
                status_lbl.configure(text=t("app_upd_no_asset"), text_color=WARN_COL)
                return
            downloading["v"] = True
            cancel_evt.clear()
            upd_btn.configure(state="disabled")
            later_btn.configure(text=t("del_cancel"))
            status_lbl.configure(text=t("app_upd_downloading"), text_color=TEXT)

            def _worker():
                safe_tag = re.sub(r"[^a-zA-Z0-9._-]", "_", tag)
                tmp_exe = os.path.join(tempfile.gettempdir(), f"SaveNook_update_{safe_tag}.exe")
                try:
                    req = urllib.request.Request(
                        exe_url,
                        headers={"User-Agent": f"{APP_NAME}/{APP_VERSION}", "Accept": "application/octet-stream"},
                    )
                    with urllib.request.urlopen(req, timeout=30) as resp:
                        hdr_len = resp.headers.get("Content-Length")
                        tot = int(hdr_len) if hdr_len and hdr_len.isdigit() else exe_size
                        done = 0
                        last_t = 0.0
                        import hashlib
                        hasher = hashlib.sha256()
                        with open(tmp_exe, "wb") as out:
                            while True:
                                if cancel_evt.is_set():
                                    raise InterruptedError("cancelled")
                                chunk = resp.read(65536)
                                if not chunk:
                                    break
                                out.write(chunk)
                                hasher.update(chunk)
                                done += len(chunk)
                                now_t = time.monotonic()
                                if now_t - last_t >= 0.1:
                                    last_t = now_t
                                    frac = min(1.0, done / tot) if tot > 0 else 0.0
                                    upd_q.put(("prog", (frac, done, tot)))
                    actual_sz = os.path.getsize(tmp_exe)
                    if actual_sz < 1_000_000:
                        raise ValueError("Incomplete download")
                    if tot > 0 and actual_sz != tot:
                        raise ValueError(f"Incomplete download ({actual_sz}/{tot} B)")
                    if exe_size > 0 and actual_sz != exe_size:
                        raise ValueError(f"Size mismatch ({actual_sz}/{exe_size} B)")
                    exp_sha = (info.get("exe_sha256") or "").strip().lower()
                    if exp_sha and hasher.hexdigest().lower() != exp_sha:
                        raise ValueError("SHA-256 verification failed")
                    with open(tmp_exe, "rb") as f:
                        if f.read(2) != b"MZ":
                            raise ValueError("Invalid executable file")
                    upd_q.put(("done", tmp_exe))
                except InterruptedError:
                    try:
                        os.remove(tmp_exe)
                    except OSError:
                        pass
                    upd_q.put(("cancelled", None))
                except Exception as exc:
                    try:
                        os.remove(tmp_exe)
                    except OSError:
                        pass
                    upd_q.put(("err", str(exc)[:140]))

            threading.Thread(target=_worker, daemon=True).start()
            dlg.after(80, _poll_upd)

        upd_btn = ctk.CTkButton(
            btn_row, text=t("app_upd_now"), height=36, corner_radius=9,
            fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff",
            font=self._font(12.5, "bold"), command=_start_dl,
        )
        upd_btn.pack(side="right")

        later_btn = ctk.CTkButton(
            btn_row, text=t("app_upd_later"), height=36, width=100, corner_radius=9,
            fg_color=CARD2, hover_color=HOVER, text_color=TEXT,
            font=self._font(12), command=_on_close_dlg,
        )
        later_btn.pack(side="right", padx=(0, 8))

    # ------------------------------------------------------------ message loop
    def _poll(self):
        try:
            while True:
                kind, data = self.msgs.get_nowait()
                if kind == "ytdlp_loaded":
                    self.upd_state = ("idle", data)
                    self._render_upd_btn()
                    if not self._autotest:
                        self.after(300, self._auto_update_check)
                elif kind == "progress":
                    if self.busy:
                        self._bar(data[0])
                        self._status(data[1])
                elif kind == "preview":
                    self._show_preview(*data)
                elif kind == "preview_err":
                    token, msg = data
                    if token == self.preview_token:
                        self.thumb_lbl.configure(image=None)
                        self.p_title.configure(text=t("preview_err"))
                        self.p_meta.configure(text=msg[:90])
                elif kind == "lib_updated":
                    self._update_tab_labels()
                    if self.active_tab == "library":
                        self._render_library()
                    self.media_server.notify_refresh(self._current_queue())
                elif kind == "lib_scan_prog":
                    self.lib_scan_msg = t("lib_scanning", n=data)
                    self.lib_stats_lbl.configure(text=self.lib_scan_msg, text_color=WARN_COL)
                elif kind == "lib_scan_done":
                    self.lib_scanning = False
                    self.lib_scan_msg = ""
                    self.lib_add_btn.configure(state="normal")
                    self.lib_ref_btn.configure(state="normal")
                    self._render_library()
                    if data > 0:
                        self.lib_stats_lbl.configure(text=t("lib_scan_done", n=data), text_color=OK_COL)
                    self.media_server.notify_refresh(self._current_queue())
                elif kind == "wifi_received":
                    fp = data
                    if fp and os.path.exists(fp):
                        self.library.add_from_download(fp, {"title": os.path.splitext(os.path.basename(fp))[0]}, "audio" if Path(fp).suffix.lower() in (".mp3", ".m4a", ".opus", ".flac", ".wav", ".ogg", ".aac") else "video", self.ffmpeg)
                        self._update_tab_labels()
                        if self.active_tab == "library":
                            self._render_library()
                    if self._wifi_dlg_lbl and self._wifi_dlg_lbl.winfo_exists():
                        self._wifi_dlg_lbl.configure(text=t("wifi_received", n=self.lan_server.received_count))
                elif kind == "audio_ended":
                    self._step_audio(1, stop_if_single=True)
                elif kind == "ext_playing":
                    if self.audio_engine.is_playing():
                        self.audio_engine.pause()
                        self.ab_play_btn.configure(image=self._ico_play)
                        self._update_active_card_styles()
                elif kind == "search_done":
                    self.search_loading = False
                    self.search_results = data
                    self._render_search_card()
                elif kind == "tray_open":
                    self.deiconify()
                    self.lift()
                    self.focus_force()
                elif kind == "tray_play_pause":
                    self._toggle_inline_audio()
                elif kind == "tray_next":
                    self._step_audio(1)
                elif kind == "tray_exit":
                    self._on_close(force_exit=True)
                elif kind == "done":
                    ok, total, failed, errors, actual_ext, mode, chosen_fmt, has_sp = data
                    self._set_busy(False)
                    self._bar(1)
                    self.s["downloads"] = self.s.get("downloads", 0) + ok
                    if not self._autotest:
                        save_settings(self.s)
                    self.show_btn_visible = True
                    if self.last_item_id and self.library.get(self.last_item_id):
                        self.play_last_btn.grid(row=0, column=1, sticky="e", padx=(8, 0))
                    self.show_file_btn.grid(row=0, column=2, sticky="e", padx=(6, 0))
                    fmt_note = ""
                    if mode == "video" and not has_sp and actual_ext and actual_ext != chosen_fmt.upper():
                        fmt_note = t("format_differs", ext=actual_ext)
                    if failed > 0:
                        self._status(f"⚠ {t('partial', ok=ok, total=total)}{fmt_note}", WARN_COL)
                        self._finished_actions()
                        if not self._autotest and errors:
                            err_txt = "\n".join(f"• {e[:200]}" for e in errors[:5])
                            messagebox.showwarning(APP_NAME, t("partial_msg", ok=ok, total=total, errors=err_txt))
                    else:
                        name = os.path.basename(self.last_file) if ok == 1 and self.last_file else t("done_n_files", n=ok)
                        self._status(f"✅ {name}{fmt_note}", OK_COL)
                        self._finished_actions()
                    self._maybe_next_queue_or_power()
                elif kind == "error":
                    self._set_busy(False)
                    self._bar(0)
                    msg = friendly_error(data)
                    first = msg.split("\n", 1)[0][:90]
                    self._status(f"❌ {first or t('error_status')}", ERR_COL)
                    if not self._autotest:
                        messagebox.showerror(APP_NAME, msg)
                    self._maybe_next_queue_or_power(allow_power=False)
                elif kind == "cancelled":
                    self._set_busy(False)
                    self._bar(0)
                    self._status(t("cancelled"))
                    self._maybe_next_queue_or_power(allow_power=False)
                elif kind == "tools":
                    self.ffmpeg, self.deno = find_ffmpeg(), find_deno()
                    self.install_btn.configure(state="normal", text=t("install"))
                    self._refresh_tools()
                elif kind == "app_update":
                    info, manual, btn_w = data
                    self.app_update = info
                    self._render_app_update()
                    if btn_w is not None and btn_w.winfo_exists():
                        btn_w.configure(
                            state="normal",
                            text=t("app_upd_install_btn", v=info["tag"]),
                            fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff",
                        )
                    if manual and not self._autotest:
                        self._open_app_update_dlg()
                elif kind == "app_update_none":
                    err, btn_w = data
                    if btn_w is not None and btn_w.winfo_exists():
                        btn_w.configure(state="normal", text=t("app_upd_check_btn"))
                    if not self._autotest:
                        if err:
                            messagebox.showwarning(APP_NAME, t("app_upd_check_err"))
                        else:
                            messagebox.showinfo(APP_NAME, t("app_upd_latest", v=APP_VERSION))
                elif kind == "upd":
                    state, val, manual = data
                    if not self._autotest:
                        save_settings(self.s)
                    if state == "latest":
                        self.upd_state = ("latest", YTDLP_VERSION)
                        self._render_upd_btn()
                        if manual and not self._autotest:
                            messagebox.showinfo(APP_NAME, t("upd_latest_msg", v=YTDLP_VERSION))
                    elif state == "updated":
                        self.upd_state = ("updated", val)
                        self._render_upd_btn()
                        if manual and not self._autotest:
                            messagebox.showinfo(APP_NAME, t("upd_ready_msg", v=val))
                    else:
                        self.upd_state = ("error", None)
                        self._render_upd_btn()
                        if manual and not self._autotest:
                            messagebox.showwarning(APP_NAME, t("upd_fail", err=val))
        except queue.Empty:
            pass

        # Update inline audio seek bar ~every 250ms
        now = time.monotonic()
        if self.cur_audio_id and now - self._last_audio_tick >= 0.25:
            self._last_audio_tick = now
            if self.audio_engine.is_playing():
                pos = self.audio_engine.get_position()
                dur = self.audio_engine.duration or 0
                if not self.audio_seeking:
                    self.ab_cur.configure(text=fmt_time(pos))
                    if dur > 0:
                        self.ab_dur.configure(text=fmt_time(dur))
                        self.ab_seek.set(min(1000, (pos / dur) * 1000.0))
            else:
                pos = self._restored_audio_pos
                dur = 0
            if self.sleep_end_ts and time.time() >= self.sleep_end_ts:
                self.sleep_end_ts = 0.0
                self.ab_sleep_btn.configure(fg_color=CARD2, text_color=TEXT)
                if self.audio_engine.is_playing() and not self.audio_engine.is_paused():
                    self._toggle_inline_audio()
            if self.audio_engine.is_playing() and not self.audio_engine.is_paused():
                dt = now - self._last_stats_tick
                if 0 < dt < 5.0:
                    self._listen_accum += dt
                if self._listen_accum >= 15.0:
                    it_cur = self.library.get(self.cur_audio_id)
                    self.library.record_play_stats(it_cur.get("channel") if it_cur else "", self._listen_accum)
                    self._listen_accum = 0.0
                cf = int(self.s.get("crossfade_sec", 0) or 0)
                if cf > 0 and dur >= 20 and pos >= dur - cf and self._crossfade_fired_for != self.cur_audio_id:
                    self._step_audio(1, stop_if_single=False, use_crossfade=True)
            self._last_stats_tick = now
            if (
                self.s.get("resume_pos", True)
                and self.audio_engine.is_playing()
                and not self.audio_engine.is_paused()
                and now - self._last_pos_save >= 5.0
            ):
                self._last_pos_save = now
                self._save_audio_pos()

        self.after(100, self._poll)

    def _maybe_next_queue_or_power(self, allow_power=True):
        next_job = None
        with self._queue_lock:
            if self.dl_queue:
                next_job = self.dl_queue.pop(0)
        if next_job:
            self._render_queue_card()
            self._launch_job(next_job["urls"], next_job["folder"], next_job["s"])
            return
        if not allow_power:
            return
        act = self.s.get("after_queue", "none")
        if act in ("sleep", "shutdown") and not self._autotest:
            self._show_power_countdown(act)

    def _show_power_countdown(self, action):
        if self._power_dlg and self._power_dlg.winfo_exists():
            return
        dlg = ctk.CTkToplevel(self, fg_color=BG)
        self._power_dlg = dlg
        dlg.title(t("power_title"))
        dlg.geometry("360x160")
        dlg.resizable(False, False)
        dlg.attributes("-topmost", True)
        act_lbl = t("after_sleep") if action == "sleep" else t("after_shutdown")
        msg_lbl = ctk.CTkLabel(dlg, text=t("power_msg", action=act_lbl, sec=30), font=self._font(14, "bold"), text_color=TEXT)
        msg_lbl.pack(pady=(30, 16))
        cancelled = {"v": False}

        def _cancel():
            cancelled["v"] = True
            dlg.destroy()

        ctk.CTkButton(dlg, text=t("power_cancel"), fg_color=ACCENT, hover_color=ACCENT_HOVER, text_color="#ffffff", command=_cancel).pack()

        def _tick(sec):
            if cancelled["v"] or not dlg.winfo_exists():
                return
            if sec <= 0:
                dlg.destroy()
                win_native.trigger_power_action(action)
                return
            msg_lbl.configure(text=t("power_msg", action=act_lbl, sec=sec))
            dlg.after(1000, lambda: _tick(sec - 1))

        dlg.after(1000, lambda: _tick(29))

    def _finished_actions(self):
        if os.name == "nt":
            try:
                winsound.MessageBeep(winsound.MB_OK)
            except Exception:
                pass
            if self.focus_displayof() is None:
                try:
                    _flash_window(int(self.wm_frame(), 16))
                except Exception:
                    pass


def main():
    if os.name == "nt":
        try:
            ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("sheme.savenook")
        except Exception:
            pass
    use_legacy = ("--legacy-tk" in sys.argv) or ("--autotest" in sys.argv) or (os.environ.get("SAVENOOK_LEGACY_TK") == "1")
    if not use_legacy:
        try:
            import desktop_app
            desktop_app.run_desktop_app(sys.modules[__name__])
            return
        except Exception as _exc:
            try:
                import traceback
                (APP_DIR / "desktop_fallback.log").write_text(traceback.format_exc(), encoding="utf-8")
            except Exception:
                pass
    ctk.set_appearance_mode("dark")
    app = App()
    app.mainloop()


if __name__ == "__main__":
    main()
