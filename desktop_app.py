"""SaveNook Desktop — Modern embedded WebView2 app (Android-matched UI + true in-app player)."""
import array
import base64
import ctypes
from ctypes import wintypes
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import io
import json
import math
import os
from pathlib import Path
import queue
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import urllib.parse
import urllib.request
import webbrowser

import i18n
from i18n import LANGS, detect_lang, get_lang, set_lang, t
from library import Library, _save_cropped_thumb, extract_yt_id, make_id
import lyrics as sn_lyrics
import platforms
from player import EQ_PRESETS, MIME_MAP, LanTransferServer, _parse_range
import qr_gen
import themes
import win_native

NO_WINDOW = 0x08000000 if os.name == "nt" else 0
IS_WIN = os.name == "nt"


class _YdlLogger:
    """Minimal yt-dlp logger capturing error lines without stdout noise."""

    def __init__(self):
        self.errors = []

    def debug(self, msg):
        pass

    def warning(self, msg):
        pass

    def error(self, msg):
        self.errors.append(str(msg))


def _find_own_hwnd(window=None, title=None):
    """Return the exact HWND for this SaveNook window (never matching unrelated windows)."""
    if not IS_WIN:
        return 0
    if window is not None:
        try:
            from webview.platforms import winforms
            form = winforms.BrowserView.instances.get(window.uid)
            if form is not None:
                return int(form.Handle.ToInt32())
        except Exception:
            pass
    try:
        user32 = ctypes.windll.user32
        own_pid = os.getpid()
        found = [0]

        @ctypes.WINFUNCTYPE(wintypes.BOOL, wintypes.HWND, wintypes.LPARAM)
        def _cb(hwnd, _lp):
            if not user32.IsWindowVisible(hwnd):
                return True
            pid = wintypes.DWORD(0)
            user32.GetWindowThreadProcessId(hwnd, ctypes.byref(pid))
            if pid.value == own_pid:
                found[0] = hwnd
                return False
            return True

        user32.EnumWindows(_cb, 0)
        if found[0]:
            return found[0]
        if title:
            return int(user32.FindWindowW(None, title) or 0)
    except Exception:
        pass
    return 0


_LAST_WIN_ICONS = []


def _set_win_titlebar_theme(title, dark=True, ico_path=None, window=None):
    """Apply native Windows 10/11 dark/light titlebar & live window/taskbar icon to the WebView2 HWND."""
    if not IS_WIN:
        return
    try:
        user32 = ctypes.windll.user32
        dwmapi = ctypes.windll.dwmapi
        user32.LoadImageW.argtypes = [wintypes.HINSTANCE, wintypes.LPCWSTR, wintypes.UINT, ctypes.c_int, ctypes.c_int, wintypes.UINT]
        user32.LoadImageW.restype = wintypes.HANDLE
        user32.SendMessageW.argtypes = [wintypes.HWND, wintypes.UINT, wintypes.WPARAM, wintypes.LPARAM]
        user32.SendMessageW.restype = ctypes.c_ssize_t
        user32.DestroyIcon.argtypes = [wintypes.HICON]
        user32.DestroyIcon.restype = wintypes.BOOL

        hwnd = _find_own_hwnd(window=window, title=title)
        if hwnd:
            val = ctypes.c_int(1 if dark else 0)
            for attr in (20, 19):
                try:
                    dwmapi.DwmSetWindowAttribute(hwnd, attr, ctypes.byref(val), ctypes.sizeof(val))
                except Exception:
                    pass

        if ico_path and os.path.exists(str(ico_path)):
            ico = os.path.abspath(str(ico_path))
            # 1) Update WinForms Form.Icon directly (updates Titlebar + Taskbar + Alt+Tab reliably on Win10/11)
            if window is not None:
                try:
                    from webview.platforms import winforms
                    form = winforms.BrowserView.instances.get(window.uid)
                    if form is not None:
                        from System.Drawing import Icon as NetIcon
                        from System import Action

                        def _apply_net_icon():
                            try:
                                new_ic = NetIcon(ico)
                                old_ic = getattr(form, "Icon", None)
                                form.Icon = new_ic
                                if old_ic is not None and old_ic is not new_ic:
                                    try:
                                        old_ic.Dispose()
                                    except Exception:
                                        pass
                            except Exception:
                                pass

                        if getattr(form, "InvokeRequired", False):
                            form.Invoke(Action(_apply_net_icon))
                        else:
                            _apply_net_icon()
                except Exception:
                    pass
            # 2) Also push WM_SETICON directly to HWND for immediate refresh
            if hwnd:
                h_sm = user32.LoadImageW(None, ico, 1, 16, 16, 0x0010)
                h_bg = user32.LoadImageW(None, ico, 1, 48, 48, 0x0010)
                if h_sm:
                    user32.SendMessageW(hwnd, 0x0080, 0, h_sm)
                if h_bg:
                    user32.SendMessageW(hwnd, 0x0080, 1, h_bg)
                old_handles = list(_LAST_WIN_ICONS)
                _LAST_WIN_ICONS.clear()
                if h_sm:
                    _LAST_WIN_ICONS.append(h_sm)
                if h_bg:
                    _LAST_WIN_ICONS.append(h_bg)
                for oh in old_handles:
                    if oh not in _LAST_WIN_ICONS:
                        try:
                            user32.DestroyIcon(oh)
                        except Exception:
                            pass
    except Exception:
        pass


def _read_clipboard_text():
    if not IS_WIN:
        return ""
    try:
        user32 = ctypes.windll.user32
        kernel32 = ctypes.windll.kernel32
        user32.OpenClipboard.argtypes = [wintypes.HWND]
        user32.OpenClipboard.restype = wintypes.BOOL
        user32.GetClipboardData.argtypes = [wintypes.UINT]
        user32.GetClipboardData.restype = wintypes.HANDLE
        user32.CloseClipboard.argtypes = []
        kernel32.GlobalLock.argtypes = [wintypes.HANDLE]
        kernel32.GlobalLock.restype = ctypes.c_void_p
        kernel32.GlobalUnlock.argtypes = [wintypes.HANDLE]
        if not user32.OpenClipboard(None):
            return ""
        try:
            h = user32.GetClipboardData(13)  # CF_UNICODETEXT
            if not h:
                return ""
            ptr = kernel32.GlobalLock(h)
            if not ptr:
                return ""
            try:
                return ctypes.wstring_at(ptr) or ""
            finally:
                kernel32.GlobalUnlock(h)
        finally:
            user32.CloseClipboard()
    except Exception:
        return ""


class DesktopController:
    """Backend controller serving REST + SSE + Range Media streaming for SaveNook Desktop."""

    def __init__(self, core):
        self.core = core  # yt_downloader module reference
        self.s = core.load_settings()
        self.s.setdefault("lib_layout", "normal")
        self.s.setdefault("start_tab", "download")
        self.s.setdefault("last_audio_id", "")
        self.s.setdefault("last_audio_pos", 0.0)
        self.s.setdefault("volume", 0.85)
        self.s.setdefault("repeat_mode", "off")
        self.s.setdefault("shuffle", False)
        self.s.setdefault("autonext", True)
        self.s.setdefault("active_track_style", "border")
        self.s.setdefault("mini_player_style", "default")
        self.s.setdefault("player_bg_style", "flow")
        self.s.setdefault("flow_motion", "playing")
        self.s.setdefault("seekbar_style", "sleek")
        self.s.setdefault("mini_seekbar_style", "sleek")
        self.s.setdefault("reduced_motion", False)
        self.s.setdefault("cover_style", "standard")
        self.s.setdefault("glass_mode", False)
        self.s.setdefault("ui_font", "system")
        self.s.setdefault("ui_density", "normal")
        self.s.setdefault("audio_fx_enabled", True)
        self.s.setdefault("audio_fx_preset", "normal")
        self.s.setdefault("pitch", 1.0)
        self.s.setdefault("reverb_pct", 0)
        self.s.setdefault("sleep_fade_out", True)
        self.s.setdefault("turbo_fragments", 4)
        self.s.setdefault("lib_group_by", "none")
        self.s.setdefault("swipe_actions_enabled", True)
        self.s.setdefault("swipe_left_action", "play_next")
        self.s.setdefault("swipe_right_action", "playlist")

        lang_pref = self.s.get("lang", "auto")
        if lang_pref == "auto" or lang_pref not in LANGS:
            set_lang(detect_lang())
        else:
            set_lang(lang_pref)

        self.ffmpeg = core.find_ffmpeg()
        self.deno = core.find_deno()
        self.library = Library(core.APP_DIR)
        self.library.load()
        self.library.add_folder(self.s.get("folder") or core.DEFAULTS["folder"])

        self.window = None
        self._tray = None
        self._closing = False
        self._fullscreen = False
        self._remux_dir = core.APP_DIR / "remux_cache"
        self._remux_dir.mkdir(parents=True, exist_ok=True)
        self._remux_lock = threading.Lock()
        self._wave_dir = core.APP_DIR / "waveforms"
        self._wave_dir.mkdir(parents=True, exist_ok=True)
        self._wave_mem = {}
        self._wave_lock = threading.Lock()
        self._subs_cache = {}
        self._ytdlp_lock = threading.Lock()

        # Download state
        self.busy = False
        self.cancel_flag = threading.Event()
        self.part_files = set()
        self.dl_progress = 0.0
        self.dl_status = t("ready")
        self.dl_status_kind = "muted"  # muted | ok | warn | err
        self.last_item_id = None
        self.last_file = None
        self.last_folder = self.s.get("folder") or core.DEFAULTS["folder"]
        self.url_prefix = ""
        self.dl_queue = []
        self._queue_seq = 0
        self._queue_lock = threading.Lock()

        # Preview & Search state
        self.preview_token = 0
        self.preview = None
        self.search_loading = False
        self.search_results = []
        self.search_source = "yt"
        self._spotify_cache = {}

        # Scanning state
        self.lib_scanning = False
        self.lib_scan_count = 0
        self.lib_scan_cancel = threading.Event()

        # Engine & App Update state
        self.ytdlp_version = core.YTDLP_VERSION
        self.upd_state = ("loading", core.YTDLP_VERSION)
        self.app_update = None
        self.app_upd_dl = {
            "downloading": False,
            "progress": 0.0,
            "done": 0,
            "total": 0,
            "error": "",
            "restarting": False,
        }
        self._app_upd_cancel = threading.Event()

        # LAN Wi-Fi transfer server
        self.lan_server = LanTransferServer(
            self.library,
            lambda: self.s.get("folder") or core.DEFAULTS["folder"],
            on_received=self._on_wifi_received,
        )

        # SSE subscribers
        self._sse_lock = threading.Lock()
        self._sse_clients = []

        # Local HTTP server
        self.token = secrets.token_urlsafe(12)
        self.httpd = None
        self.port = 0

        # Background initializers
        threading.Thread(target=self._init_ytdlp_bg, daemon=True).start()
        threading.Thread(target=self._check_app_update_bg, args=(False,), daemon=True).start()
        threading.Thread(target=self._initial_scan_bg, daemon=True).start()

    # ------------------------------------------------------------ SSE broadcast
    def emit(self, event_name, payload=None):
        msg = f"event: {event_name}\ndata: {json.dumps(payload if payload is not None else {}, ensure_ascii=False)}\n\n"
        raw = msg.encode("utf-8")
        with self._sse_lock:
            dead = []
            for q in self._sse_clients:
                try:
                    q.put_nowait(raw)
                except Exception:
                    dead.append(q)
            for q in dead:
                try:
                    self._sse_clients.remove(q)
                except ValueError:
                    pass

    def toast(self, text, kind="info"):
        self.emit("toast", {"text": str(text), "kind": kind})

    # ------------------------------------------------------------ Background init
    def _init_ytdlp_bg(self):
        try:
            self.core._ensure_ytdlp()
            self.ytdlp_version = self.core.YTDLP_VERSION
            self.upd_state = ("idle", self.ytdlp_version)
            self.emit("engine", self._engine_snapshot())
            if time.time() - float(self.s.get("last_update_check", 0) or 0) > 24 * 3600:
                self.update_ytdlp(manual=False)
        except Exception:
            self.upd_state = ("error", self.ytdlp_version)
            self.emit("engine", self._engine_snapshot())

    def _initial_scan_bg(self):
        try:
            self.library.refresh_all(self.ffmpeg)
            self.emit("library", {"count": self.library.count()})
        except Exception:
            pass

    def _on_wifi_received(self, fp):
        if fp and os.path.exists(fp):
            ext = Path(fp).suffix.lower()
            kind = "audio" if ext in (".mp3", ".m4a", ".opus", ".flac", ".wav", ".ogg", ".aac") else "video"
            self.library.add_from_download(fp, {"title": Path(fp).stem}, kind, self.ffmpeg)
            self.emit("library", {"count": self.library.count()})
            self.toast(t("wifi_received", n=self.lan_server.received_count), "ok")

    def _engine_snapshot(self):
        return {
            "ffmpeg": bool(self.ffmpeg),
            "deno": bool(self.deno),
            "ytdlp_version": self.ytdlp_version,
            "upd_state": self.upd_state[0],
            "upd_val": self.upd_state[1],
            "app_version": self.core.APP_VERSION,
            "app_update": self.app_update,
            "app_upd_dl": dict(self.app_upd_dl),
        }

    # ------------------------------------------------------------ State snapshot
    def full_state(self):
        lang_code = get_lang()
        strings = dict(i18n.STRINGS.get("en", {}))
        strings.update(i18n.STRINGS.get(lang_code, {}))
        theme_id = self.s.get("theme", "dark")
        pal = themes.get_theme(theme_id)
        last_audio = None
        lid = self.s.get("last_audio_id") or ""
        if lid:
            it = self.library.get(lid)
            if it and it.get("kind") == "audio" and os.path.exists(it.get("path") or ""):
                last_audio = {
                    "item": self._ser_item(it),
                    "pos": float(self.s.get("last_audio_pos") or 0.0),
                }
        with self._queue_lock:
            q_snap = [{"id": j["id"], "label": j["label"], "count": len(j["urls"])} for j in self.dl_queue]

        return {
            "settings": dict(self.s),
            "lang": lang_code,
            "langs": [{"code": k, "name": v} for k, v in LANGS.items()],
            "strings": strings,
            "theme": pal,
            "themes": list(themes.THEMES.values()),
            "icons": list(themes.ICON_VARIANTS),
            "eq_presets": EQ_PRESETS,
            "engine": self._engine_snapshot(),
            "download": {
                "busy": self.busy,
                "progress": self.dl_progress,
                "status": self.dl_status,
                "status_kind": self.dl_status_kind,
                "last_item": self._ser_item(self.library.get(self.last_item_id)) if self.last_item_id else None,
                "queue": q_snap,
            },
            "preview": self.preview,
            "search": {
                "loading": self.search_loading,
                "source": self.search_source,
                "results": self.search_results,
            },
            "library_count": self.library.count(),
            "has_device_items": self.library.has_device_items(),
            "playlists": self.library.list_playlists(),
            "synced_playlists": self.library.list_synced_playlists(),
            "history": self.library.list_history()[:60],
            "stats": self.library.get_stats(),
            "storage": self.library.storage_breakdown(),
            "cache_bytes": self.library.cache_size_bytes(),
            "wifi": {
                "running": bool(self.lan_server.running),
                "url": self.lan_server.url if self.lan_server.running else "",
                "received": self.lan_server.received_count,
            },
            "last_audio": last_audio,
            "kofi_url": self.core.KOFI_URL,
        }

    def _ser_item(self, it):
        if not it:
            return None
        d = dict(it)
        p = d.get("path") or ""
        d["exists"] = os.path.exists(p)
        d["has_thumb"] = bool(self.library.thumb_path(d))
        d["folder"] = os.path.basename(os.path.dirname(p)) if p else "SaveNook"
        return d

    def list_library(self, kind="all", query="", sort="newest", playlist_id=None, source="all", group_by="none"):
        if kind == "playlists":
            kind = "all"
            group_by = "none"
        else:
            playlist_id = None
        items = self.library.list_items(kind=kind, query=query, sort=sort, playlist_id=playlist_id, source=source, group_by=group_by)
        out = [self._ser_item(it) for it in items]
        total_bytes = sum(int(x.get("size") or 0) for x in out if x.get("exists"))
        return {
            "items": out,
            "total_count": self.library.count(),
            "visible_bytes": total_bytes,
            "has_device_items": self.library.has_device_items(),
            "playlists": self.library.list_playlists(),
            "scanning": self.lib_scanning,
            "scan_count": self.lib_scan_count,
        }

    # ------------------------------------------------------------ Settings & Native actions
    def update_settings(self, patch):
        old_lang = self.s.get("lang", "auto")
        old_icon = self.s.get("icon", "classic")
        old_theme = self.s.get("theme", "dark")
        old_tray = bool(self.s.get("tray_minimize", False))
        for k, v in (patch or {}).items():
            self.s[k] = v
        if "folder" in patch and patch["folder"]:
            self.library.add_folder(patch["folder"])
        if self.s.get("lang", "auto") != old_lang:
            lp = self.s.get("lang", "auto")
            set_lang(detect_lang() if (lp == "auto" or lp not in LANGS) else lp)
            if not self.busy:
                self.dl_status = t("ready")
        self.core.save_settings(self.s)
        if self.s.get("theme", "dark") != old_theme or self.s.get("icon", "classic") != old_icon:
            pal = themes.get_theme(self.s.get("theme", "dark"))
            ico = self._resolve_icon_path()
            _set_win_titlebar_theme(self.core.APP_NAME, dark=(pal["mode"] == "dark"), ico_path=ico, window=self.window)
            if self.s.get("theme", "dark") != old_theme and self.window is not None:
                try:
                    from webview.platforms import winforms
                    from System.Drawing import ColorTranslator
                    form = winforms.BrowserView.instances.get(self.window.uid)
                    if form is not None and getattr(form, "browser", None) is not None:
                        wv = getattr(form.browser, "webview", None)
                        if wv is not None:
                            wv.DefaultBackgroundColor = ColorTranslator.FromHtml(pal["bg"])
                except Exception:
                    pass
            if self._tray:
                self._tray.update_icon(ico)
        if bool(self.s.get("tray_minimize", False)) != old_tray or self.s.get("lang", "auto") != old_lang:
            self._sync_tray()
        return self.full_state()

    def _res(self, name):
        return str(self.core.resource(name))

    def _resolve_icon_path(self):
        v = self.s.get("icon", "classic")
        for rel in (f"icons/{v}.ico", f"icons/icon_{v}.ico"):
            cand = self._res(rel)
            if os.path.exists(cand):
                return cand
        return self._res("icon.ico")

    def _sync_tray(self):
        want = bool(self.s.get("tray_minimize", False))
        labels = {
            "open": t("tray_open"),
            "play_pause": t("tray_play_pause"),
            "next": t("tray_next"),
            "exit": t("tray_exit"),
        }
        if want:
            if self._tray is None:
                self._tray = win_native.WinTray(
                    self._resolve_icon_path(),
                    tooltip=self.core.APP_NAME,
                    labels=labels,
                    on_open=lambda: self._restore_window(),
                    on_play_pause=lambda: self.emit("tray_cmd", {"cmd": "play_pause"}),
                    on_next=lambda: self.emit("tray_cmd", {"cmd": "next"}),
                    on_exit=lambda: self.shutdown_app(force=True),
                )
                self._tray.start()
            else:
                self._tray.update_labels(labels)
        else:
            if self._tray is not None:
                self._tray.stop()
                self._tray = None

    def _restore_window(self):
        if self.window is not None:
            try:
                self.window.show()
                self.window.restore()
            except Exception:
                pass

    # ------------------------------------------------------------ Preview & Search
    def fetch_preview(self, raw_text):
        urls = self.core.parse_urls(raw_text or "")
        self.preview_token += 1
        tok = self.preview_token
        if not urls:
            self.preview = None
            self.emit("preview", {"token": tok, "preview": None})
            return {"urls": [], "token": tok}

        if len(urls) > 1:
            self.preview = {
                "loading": False,
                "multi": len(urls),
                "title": t("n_links", n=len(urls)),
                "meta": t("one_by_one"),
                "thumb": "",
                "platform": None,
            }
            self.emit("preview", {"token": tok, "preview": self.preview})
            return {"urls": urls, "token": tok, "preview": self.preview}

        url = urls[0]
        plat = platforms.detect_platform(url)
        self.preview = {
            "loading": True,
            "url": url,
            "title": t("searching"),
            "meta": plat["label"],
            "thumb": "",
            "platform": plat,
            "prefer_audio": bool(plat.get("prefer_audio")),
        }
        self.emit("preview", {"token": tok, "preview": self.preview})

        def work():
            try:
                if platforms.is_music_resolver_url(url):
                    sp = platforms.resolve_music_url(url)
                    if sp and sp.get("tracks"):
                        self._spotify_cache[url] = (sp, time.time())
                        tr0 = sp["tracks"][0]
                        title = sp.get("title") or tr0.get("title") or url
                        artist = sp.get("artist") or tr0.get("artist") or plat["label"]
                        cnt = len(sp["tracks"])
                        meta = f"{artist} · {t('spotify_tracks', n=cnt)}" if cnt > 1 else artist
                        cov = sp.get("cover_url") or tr0.get("cover_url") or ""
                        if tok == self.preview_token:
                            self.preview = {
                                "loading": False,
                                "url": url,
                                "title": title,
                                "meta": meta,
                                "thumb": cov,
                                "platform": plat,
                                "prefer_audio": True,
                            }
                            self.emit("preview", {"token": tok, "preview": self.preview})
                        return

                # Fast oEmbed / yt-dlp preview
                title = ""
                channel = ""
                thumb = ""
                dur = 0
                yt_id = extract_yt_id(url)
                if yt_id:
                    try:
                        oe_url = f"https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v={yt_id}&format=json"
                        oe = json.loads(self.core.http_get(oe_url, 6).decode("utf-8", errors="replace"))
                        title = (oe.get("title") or "").strip()
                        channel = (oe.get("author_name") or "").strip()
                        thumb = oe.get("thumbnail_url") or f"https://i.ytimg.com/vi/{yt_id}/hqdefault.jpg"
                    except Exception:
                        thumb = f"https://i.ytimg.com/vi/{yt_id}/hqdefault.jpg"

                if not title:
                    self.core._ensure_ytdlp()
                    ydl_mod = self.core.yt_dlp
                    opts = {
                        "quiet": True, "no_warnings": True, "skip_download": True,
                        "extract_flat": "in_playlist", "socket_timeout": 10,
                    }
                    with ydl_mod.YoutubeDL(opts) as ydl:
                        info = ydl.extract_info(url, download=False)
                    if info:
                        title = (info.get("title") or "").strip()
                        channel = (info.get("uploader") or info.get("channel") or "").strip()
                        thumb = info.get("thumbnail") or thumb
                        dur = int(info.get("duration") or 0)

                if tok == self.preview_token:
                    meta_parts = [x for x in (channel, self.core.fmt_time(dur) if dur else "") if x]
                    self.preview = {
                        "loading": False,
                        "url": url,
                        "title": title or url,
                        "meta": " · ".join(meta_parts) or plat["label"],
                        "thumb": thumb,
                        "platform": plat,
                        "prefer_audio": bool(plat.get("prefer_audio")),
                    }
                    self.emit("preview", {"token": tok, "preview": self.preview})
            except Exception as e:
                if tok == self.preview_token:
                    self.preview = {
                        "loading": False,
                        "url": url,
                        "title": t("preview_err"),
                        "meta": str(e)[:90],
                        "thumb": "",
                        "platform": plat,
                        "error": True,
                    }
                    self.emit("preview", {"token": tok, "preview": self.preview})

        threading.Thread(target=work, daemon=True).start()
        return {"urls": urls, "token": tok, "preview": self.preview}

    def run_search(self, query, source="yt"):
        q = (query or "").strip()
        if not q:
            return {"ok": False}
        self.search_source = source if source in ("yt", "sc") else "yt"
        self.search_loading = True
        self.search_results = []
        self.emit("search", {"loading": True, "source": self.search_source, "results": []})

        def work():
            res = []
            try:
                self.core._ensure_ytdlp()
                prefix = "scsearch8:" if self.search_source == "sc" else "ytsearch8:"
                opts = {"quiet": True, "no_warnings": True, "skip_download": True, "extract_flat": True, "socket_timeout": 10}
                with self.core.yt_dlp.YoutubeDL(opts) as ydl:
                    info = ydl.extract_info(f"{prefix}{q}", download=False)
                for e in (info or {}).get("entries") or []:
                    if not e:
                        continue
                    u = e.get("url") or e.get("webpage_url") or ""
                    eid = e.get("id") or ""
                    if self.search_source == "yt" and u and not u.startswith("http") and len(eid) == 11:
                        u = f"https://www.youtube.com/watch?v={eid}"
                    if not u:
                        continue
                    res.append({
                        "title": (e.get("title") or "Untitled").strip(),
                        "channel": (e.get("channel") or e.get("uploader") or "").strip(),
                        "duration": int(e.get("duration") or 0),
                        "url": u,
                        "source": self.search_source,
                    })
            except Exception:
                pass
            self.search_loading = False
            self.search_results = res
            self.emit("search", {"loading": False, "source": self.search_source, "results": res})

        threading.Thread(target=work, daemon=True).start()
        return {"ok": True}

    # ------------------------------------------------------------ Downloading
    def start_download(self, payload):
        raw_text = (payload.get("url") or "").strip()
        urls = self.core.parse_urls(raw_text)
        if not urls:
            if raw_text:
                self.run_search(raw_text, self.search_source)
                return {"action": "search"}
            self.dl_status = t("bad_url")
            self.dl_status_kind = "warn"
            self.emit("download", self._dl_snap())
            return {"error": t("bad_url")}

        mode = payload.get("mode") or self.s.get("mode", "video")
        fmt = (payload.get("format") or (self.s.get("aformat", "MP3") if mode == "audio" else self.s.get("vformat", "MP4"))).upper()
        quality = str(payload.get("quality") or (self.s.get("aquality", "best") if mode == "audio" else self.s.get("vquality", "best")))
        ignore_dup = bool(payload.get("ignore_duplicate", False))

        has_sp = any(platforms.is_music_resolver_url(u) for u in urls)
        if (mode == "audio" or has_sp) and not self.ffmpeg:
            msg = t("need_ffmpeg_audio")
            self.dl_status = f"❌ {msg}"
            self.dl_status_kind = "err"
            self.emit("download", self._dl_snap())
            return {"error": msg}

        if not ignore_dup and len(urls) == 1 and self.s.get("dup_warn", True):
            hint_title = (self.preview or {}).get("title") or ""
            if hint_title in (t("searching"), t("preview_err"), t("preview_title")):
                hint_title = ""
            dup = self.library.find_duplicate(urls[0], hint_title=hint_title, mode=mode)
            if dup:
                return {"duplicate": self._ser_item(dup)}

        folder = (payload.get("folder") or self.s.get("folder") or self.core.DEFAULTS["folder"]).strip()
        try:
            os.makedirs(folder, exist_ok=True)
            probe = os.path.join(folder, ".sn_write_test")
            with open(probe, "w", encoding="utf-8") as f:
                f.write("ok")
            os.remove(probe)
        except OSError as e:
            msg = t("cant_create_folder", err=e)
            self.dl_status = f"❌ {msg}"
            self.dl_status_kind = "err"
            self.emit("download", self._dl_snap())
            return {"error": msg}

        self.s["folder"] = folder
        self.s["mode"] = mode
        if mode == "video":
            self.s["vformat"] = fmt
            self.s["vquality"] = int(quality) if str(quality).isdigit() else "best"
        else:
            self.s["aformat"] = fmt
            self.s["aquality"] = str(quality)
        self.core.save_settings(self.s)

        opts = {
            "mode": mode,
            "format": fmt,
            "quality": quality,
            "thumb": bool(payload.get("thumb", self.s.get("thumb", True))),
            "subs": bool(payload.get("subs", self.s.get("subs", False))),
            "playlist": bool(payload.get("playlist", self.s.get("playlist", False))),
            "compat": bool(payload.get("compat", self.s.get("compat", True))),
            "sponsorblock": bool(payload.get("sponsorblock", self.s.get("sponsorblock", False))),
            "trim_from": (payload.get("trim_from") or "").strip(),
            "trim_to": (payload.get("trim_to") or "").strip(),
            "archive_path": (payload.get("archive_path") or "").strip(),
            "create_playlist_name": (payload.get("create_playlist_name") or "").strip(),
        }

        if self.busy:
            self._queue_seq += 1
            lbl = ((self.preview or {}).get("title") or urls[0]) if len(urls) == 1 else f"{len(urls)} links"
            with self._queue_lock:
                self.dl_queue.append({"id": self._queue_seq, "urls": urls, "folder": folder, "s": opts, "label": lbl})
            self.emit("download", self._dl_snap())
            return {"queued": True}

        self._launch_job(urls, folder, opts)
        return {"started": True}

    def _dl_snap(self):
        with self._queue_lock:
            q_snap = [{"id": j["id"], "label": j["label"], "count": len(j["urls"])} for j in self.dl_queue]
        return {
            "busy": self.busy,
            "progress": self.dl_progress,
            "status": self.dl_status,
            "status_kind": self.dl_status_kind,
            "last_item": self._ser_item(self.library.get(self.last_item_id)) if self.last_item_id else None,
            "queue": q_snap,
        }

    def _launch_job(self, urls, folder, opts):
        self.cancel_flag.clear()
        self.last_file = None
        self.last_item_id = None
        self.last_folder = folder
        self.part_files.clear()
        self.busy = True
        self.dl_progress = 0.0
        self.dl_status = t("no_ffmpeg_video") if (opts["mode"] == "video" and not self.ffmpeg) else t("getting_info")
        self.dl_status_kind = "warn" if (opts["mode"] == "video" and not self.ffmpeg) else "muted"
        self.emit("download", self._dl_snap())
        threading.Thread(target=self._download_worker, args=(urls, folder, opts), daemon=True).start()

    def cancel_download(self):
        self.cancel_flag.set()
        self.dl_status = t("stopping")
        self.dl_status_kind = "warn"
        self.emit("download", self._dl_snap())

    def queue_action(self, action, qid=None, delta=0):
        with self._queue_lock:
            if action == "clear":
                self.dl_queue.clear()
            elif action == "remove":
                self.dl_queue = [j for j in self.dl_queue if j["id"] != qid]
            elif action == "move":
                idx = next((i for i, j in enumerate(self.dl_queue) if j["id"] == qid), -1)
                nxt = idx + int(delta)
                if idx >= 0 and 0 <= nxt < len(self.dl_queue):
                    self.dl_queue[idx], self.dl_queue[nxt] = self.dl_queue[nxt], self.dl_queue[idx]
        self.emit("download", self._dl_snap())

    def _build_args(self, s, folder, outtmpl=None):
        a = [
            "-P", folder,
            "-o", outtmpl or "%(title).180B [%(id)s].%(ext)s",
            "--no-mtime",
            "--windows-filenames",
            "--retries", "3",
            "--fragment-retries", "3",
        ]
        turbo = int(self.s.get("turbo_fragments", 4) or 1)
        if turbo > 1:
            a += ["--concurrent-fragments", str(max(2, min(8, turbo)))]
        if self.ffmpeg:
            a += ["--ffmpeg-location", self.ffmpeg]
        if self.deno:
            a += ["--js-runtimes", f"deno:{self.deno}"]
        if not s["playlist"]:
            a += ["--no-playlist"]

        fmt = s["format"].upper()
        if s["mode"] == "video":
            h = "" if s["quality"] == "best" else s["quality"]
            if not self.ffmpeg:
                a += ["-f", f"b[ext=mp4][height<={h}]/b[ext=mp4]/b" if h else "b[ext=mp4]/b"]
            else:
                a += ["-f", "bv*[ext=webm]+ba[ext=webm]/b[ext=webm]/bv*+ba/b" if fmt == "WEBM" else "bv*+ba/b"]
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
                    sub_langs = "all" if sub_pref == "all" else (sub_pref if (sub_pref and sub_pref != "auto") else ("en" if lang == "en" else f"{lang},en"))
                    a += ["--write-auto-subs", "--sub-langs", sub_langs, "--embed-subs"]
                if s["thumb"] and fmt != "WEBM":
                    a += ["--embed-thumbnail", "--embed-metadata"]
        else:
            aq = "0" if s["quality"] == "best" else f"{s['quality']}K"
            a_lang = self.s.get("audio_lang", "auto")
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

    def _dl_hook(self, d):
        if self.cancel_flag.is_set():
            raise self.core.DownloadCancelled()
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
            frac = (done / total) if total else 0.0
            kind_key = "kind_audio" if info.get("vcodec") == "none" else ("kind_video" if info.get("acodec") == "none" else "kind_file")
            speed = d.get("speed")
            speed_txt = f"{self.core.fmt_bytes(speed)}{t('per_sec')}" if speed else "…"
            txt = t(
                "dl_progress",
                prefix=prefix,
                kind=t(kind_key),
                pct=f"{frac * 100:.1f}",
                done=self.core.fmt_bytes(done),
                total=self.core.fmt_bytes(total),
                speed=speed_txt,
                eta=self.core.fmt_time(d.get("eta")),
            )
            self.dl_progress = frac
            self.dl_status = txt
            self.dl_status_kind = "muted"
            self.emit("download", self._dl_snap())
        elif d["status"] == "finished":
            self.dl_progress = 1.0
            self.dl_status = t("processing", prefix=prefix)
            self.dl_status_kind = "muted"
            self.emit("download", self._dl_snap())

    def _pp_hook(self, d):
        if d["status"] == "started":
            pp = d.get("postprocessor")
            key = f"pp_{pp}"
            if key in i18n.STRINGS["en"]:
                self.dl_progress = 1.0
                self.dl_status = f"{self.url_prefix}{t(key)}…"
                self.emit("download", self._dl_snap())

    def _download_worker(self, urls, folder, s):
        logger = _YdlLogger()
        try:
            self.core._ensure_ytdlp()
            ydl_mod = self.core.yt_dlp
            ok_paths = []
            ok_ids = []
            failed = 0
            errors = []
            last_item_id = None
            has_sp = False

            for idx, u in enumerate(urls, 1):
                if self.cancel_flag.is_set():
                    raise self.core.DownloadCancelled()
                self.url_prefix = f"[{idx}/{len(urls)}]  " if len(urls) > 1 else ""
                if platforms.is_music_resolver_url(u):
                    has_sp = True
                    sp_ok, sp_fail, sp_errs, sp_last = self._download_spotify_url(ydl_mod, u, folder, s, logger)
                    ok_paths.extend(sp_ok)
                    for fp_sp in sp_ok:
                        ok_ids.append(make_id(os.path.normpath(os.path.abspath(fp_sp))))
                    failed += sp_fail
                    errors.extend(sp_errs)
                    if sp_last:
                        last_item_id = sp_last
                    continue

                is_yt = platforms.is_youtube_url(u)
                u_s = dict(s, allow_sb=is_yt)
                dl_opts = ydl_mod.parse_options(self._build_args(u_s, folder)).ydl_opts
                dl_opts.update(
                    quiet=True, no_warnings=True, noprogress=True, logger=logger,
                    progress_hooks=[self._dl_hook],
                    postprocessor_hooks=[self._pp_hook],
                )
                try:
                    with ydl_mod.YoutubeDL(dl_opts) as ydl:
                        info = ydl.extract_info(u, download=True)
                    if self.cancel_flag.is_set():
                        raise self.core.DownloadCancelled()
                    dl_entries, ep_failed = self.core._collect_entries(info)
                    failed += ep_failed
                    existing_here = 0
                    for fp, entry_info in dl_entries:
                        if not fp or not os.path.isfile(fp) or os.path.getsize(fp) <= 0:
                            failed += 1
                            continue
                        existing_here += 1
                        ok_paths.append(fp)
                        item = self.library.add_from_download(fp, entry_info, s["mode"], self.ffmpeg)
                        if item:
                            last_item_id = item["id"]
                            ok_ids.append(item["id"])
                            self.library.record_history(
                                entry_info.get("webpage_url") or u,
                                item.get("title") or os.path.basename(fp),
                                platforms.detect_platform(u)["id"],
                                s["mode"],
                                s["format"],
                            )
                            self.library.record_download_stat(1)
                    if (not dl_entries or existing_here == 0) and ep_failed == 0:
                        if existing_here == 0 and not dl_entries:
                            failed += 1
                        errors.append(f"{u}: no files saved")
                except self.core.DownloadCancelled:
                    raise
                except Exception as e:
                    failed += 1
                    errors.append(f"{u}: {str(e)[:150]}")

            self.last_file = ok_paths[-1] if ok_paths else None
            self.last_item_id = last_item_id
            pl_auto = (s.get("create_playlist_name") or "").strip()
            if pl_auto and ok_ids:
                existing_pl = next((p for p in self.library.list_playlists() if p["name"].lower() == pl_auto.lower()), None)
                pl_obj = existing_pl or self.library.create_playlist(pl_auto)
                if pl_obj:
                    self.library.add_items_to_playlist(pl_obj["id"], ok_ids)
            if not ok_paths:
                raise RuntimeError(errors[0] if errors else (logger.errors[-1] if logger.errors else "No files downloaded"))

            actual_ext = Path(self.last_file).suffix.lstrip(".").upper() if self.last_file else ""
            self.busy = False
            self.dl_progress = 1.0
            self.s["downloads"] = int(self.s.get("downloads", 0) or 0) + len(ok_paths)
            self.core.save_settings(self.s)
            fmt_note = ""
            if s["mode"] == "video" and not has_sp and actual_ext and actual_ext != s["format"].upper():
                fmt_note = t("format_differs", ext=actual_ext)
            if failed > 0:
                self.dl_status = f"⚠ {t('partial', ok=len(ok_paths), total=len(ok_paths) + failed)}{fmt_note}"
                self.dl_status_kind = "warn"
            else:
                name = os.path.basename(self.last_file) if len(ok_paths) == 1 and self.last_file else t("done_n_files", n=len(ok_paths))
                self.dl_status = f"✅ {name}{fmt_note}"
                self.dl_status_kind = "ok"
            self.emit("library", {"count": self.library.count()})
            self.emit("download", self._dl_snap())
            if IS_WIN:
                try:
                    import winsound
                    winsound.MessageBeep(winsound.MB_OK)
                except Exception:
                    pass
            self._maybe_next_queue(allow_power=True)
        except self.core.DownloadCancelled:
            self._cleanup_parts()
            self.busy = False
            self.dl_progress = 0.0
            self.dl_status = t("cancelled")
            self.dl_status_kind = "muted"
            self.emit("download", self._dl_snap())
            self._maybe_next_queue(allow_power=False)
        except Exception as e:
            self._cleanup_parts()
            self.busy = False
            self.dl_progress = 0.0
            msg = self.core.friendly_error(str(e))
            self.dl_status = f"❌ {msg.splitlines()[0][:110]}"
            self.dl_status_kind = "err"
            self.emit("download", self._dl_snap())
            self.toast(msg, "err")
            self._maybe_next_queue(allow_power=False)

    def _download_spotify_url(self, ydl_mod, url, folder, s, logger):
        ok_paths = []
        failed = 0
        errors = []
        last_item_id = None
        self.dl_status = t("spotify_resolving", prefix=self.url_prefix)
        self.emit("download", self._dl_snap())

        cached = self._spotify_cache.get(url)
        if cached and time.time() - cached[1] < 300:
            col = cached[0]
        else:
            col = platforms.resolve_music_url(url)
        if not col or not col.get("tracks"):
            return [], 1, [f"{url}: could not resolve tracks"], None

        tracks = col["tracks"]
        is_col = col.get("kind") in ("album", "playlist") or len(tracks) > 1
        target_folder = folder
        if is_col and col.get("title"):
            sub = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", col["title"]).strip(" .")[:80]
            if sub:
                target_folder = os.path.join(folder, sub)
                os.makedirs(target_folder, exist_ok=True)
                self.library.add_folder(target_folder)

        sp_s = dict(s, mode="audio", format=(s["format"] if s["format"] in ("MP3", "M4A", "OPUS", "FLAC", "WAV") else "MP3"), playlist=False, allow_sb=False)
        for idx, track in enumerate(tracks, 1):
            if self.cancel_flag.is_set():
                raise self.core.DownloadCancelled()
            label = f"{track.get('artist', '')} - {track.get('title', '')}".strip(" -") or f"Track {idx}"
            self.url_prefix = f"[{idx}/{len(tracks)}]  " if is_col else self.url_prefix
            self.dl_status = t("spotify_matching", prefix=self.url_prefix, name=label[:50])
            self.emit("download", self._dl_snap())
            try:
                match_url = platforms.find_best_youtube_match(ydl_mod, track, self.deno)
                if not match_url:
                    failed += 1
                    errors.append(f"{label}: no match")
                    continue
                cover_bytes = platforms.download_cover_bytes(track.get("cover_url") or col.get("cover_url"))
                stem = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", label).strip(" .")[:140] or f"track_{idx}"
                outtmpl = f"{idx:03d} - {stem}.%(ext)s" if is_col else f"{stem}.%(ext)s"
                dl_opts = ydl_mod.parse_options(self._build_args(sp_s, target_folder, outtmpl)).ydl_opts
                dl_opts.update(quiet=True, no_warnings=True, noprogress=True, logger=logger, progress_hooks=[self._dl_hook], postprocessor_hooks=[self._pp_hook])
                with ydl_mod.YoutubeDL(dl_opts) as ydl:
                    info = ydl.extract_info(match_url, download=True)
                dl_entries, _ = self.core._collect_entries(info)
                fp = dl_entries[-1][0] if dl_entries else None
                if not fp or not os.path.exists(fp):
                    failed += 1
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
                        _save_cropped_thumb(cover_bytes, self.library.thumbs_dir / f"{make_id(fp)}.jpg", square=True)
                    except Exception:
                        pass
                item = self.library.add_from_download(fp, meta_info, "audio", self.ffmpeg)
                if item:
                    last_item_id = item["id"]
                    self.library.record_history(track.get("source_url") or url, item.get("title") or label, platforms.detect_platform(url)["id"], "audio", sp_s["format"])
                    self.library.record_download_stat(1)
                ok_paths.append(fp)
            except self.core.DownloadCancelled:
                raise
            except Exception as e:
                failed += 1
                errors.append(f"{label}: {str(e)[:120]}")
        return ok_paths, failed, errors, last_item_id

    def _cleanup_parts(self):
        time.sleep(0.25)
        for p in list(self.part_files):
            if p.lower().endswith(".part"):
                for f in (p, p + ".ytdl", p[:-5] + ".ytdl"):
                    try:
                        os.remove(f)
                    except OSError:
                        pass

    def _maybe_next_queue(self, allow_power=True):
        nxt = None
        with self._queue_lock:
            if self.dl_queue:
                nxt = self.dl_queue.pop(0)
        if nxt:
            self._launch_job(nxt["urls"], nxt["folder"], nxt["s"])
            return
        if allow_power:
            act = self.s.get("after_queue", "none")
            if act in ("sleep", "shutdown"):
                self.emit("power_countdown", {"action": act})

    # ------------------------------------------------------------ yt-dlp & In-App Self-Updater
    def update_ytdlp(self, manual=True):
        self.upd_state = ("checking", self.ytdlp_version)
        self.emit("engine", self._engine_snapshot())

        def work():
            try:
                self.core._ensure_ytdlp()
                data = json.loads(self.core.http_get("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"))
                latest = data["tag_name"]
                self.s["last_update_check"] = time.time()
                self.core.save_settings(self.s)
                if self.core.ver_tuple(latest) <= self.core.ver_tuple(self.core.YTDLP_VERSION):
                    self.upd_state = ("latest", self.core.YTDLP_VERSION)
                    self.emit("engine", self._engine_snapshot())
                    if manual:
                        self.toast(t("upd_latest_msg", v=self.core.YTDLP_VERSION), "ok")
                    return
                asset = next(a["browser_download_url"] for a in data["assets"] if a["name"] == "yt-dlp")
                blob = self.core.http_get(asset, 120)
                tmp = self.core.PYZ.with_suffix(".tmp")
                tmp.write_bytes(blob)
                os.replace(tmp, self.core.PYZ)
                self.upd_state = ("updated", latest)
                self.emit("engine", self._engine_snapshot())
                if manual:
                    self.toast(t("upd_ready_msg", v=latest), "ok")
            except Exception as e:
                self.upd_state = ("error", None)
                self.emit("engine", self._engine_snapshot())
                if manual:
                    self.toast(t("upd_fail", err=str(e)[:120]), "err")

        threading.Thread(target=work, daemon=True).start()

    def _check_app_update_bg(self, manual=False):
        try:
            data = json.loads(self.core.http_get(f"https://api.github.com/repos/{self.core.REPO}/releases/latest", 10))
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
            if tag and self.core.ver_tuple(tag) > self.core.ver_tuple(self.core.APP_VERSION):
                self.app_update = {
                    "tag": tag, "html_url": html_url, "exe_url": exe_url,
                    "exe_size": exe_size, "exe_sha256": exe_sha256, "notes": notes,
                }
                self.emit("engine", self._engine_snapshot())
                if manual:
                    self.emit("open_update_modal", self.app_update)
            elif manual:
                self.toast(t("app_upd_latest", v=self.core.APP_VERSION), "ok")
        except Exception:
            if manual:
                self.toast(t("app_upd_check_err"), "err")

    def start_app_update(self):
        if not self.app_update or self.app_upd_dl["downloading"]:
            return {"ok": False}
        exe_url = self.app_update.get("exe_url") or ""
        exe_size = int(self.app_update.get("exe_size") or 0)
        tag = self.app_update.get("tag") or "new"
        if not exe_url:
            self.app_upd_dl["error"] = t("app_upd_no_asset")
            self.emit("engine", self._engine_snapshot())
            return {"ok": False}

        self._app_upd_cancel.clear()
        self.app_upd_dl = {"downloading": True, "progress": 0.0, "done": 0, "total": exe_size, "error": "", "restarting": False}
        self.emit("engine", self._engine_snapshot())

        def work():
            safe_tag = re.sub(r"[^a-zA-Z0-9._-]", "_", tag)
            tmp_exe = os.path.join(tempfile.gettempdir(), f"SaveNook_update_{safe_tag}.exe")
            try:
                req = urllib.request.Request(exe_url, headers={"User-Agent": f"{self.core.APP_NAME}/{self.core.APP_VERSION}", "Accept": "application/octet-stream"})
                expected_sha = (self.app_update.get("exe_sha256") or "").strip().lower()
                hasher = hashlib.sha256()
                with urllib.request.urlopen(req, timeout=30) as resp:
                    hl = resp.headers.get("Content-Length")
                    hdr_tot = int(hl) if hl and hl.isdigit() else 0
                    tot = hdr_tot or exe_size
                    done = 0
                    last_t = 0.0
                    with open(tmp_exe, "wb") as out:
                        while True:
                            if self._app_upd_cancel.is_set():
                                raise InterruptedError("cancelled")
                            chunk = resp.read(65536)
                            if not chunk:
                                break
                            out.write(chunk)
                            hasher.update(chunk)
                            done += len(chunk)
                            now_t = time.monotonic()
                            if now_t - last_t >= 0.12:
                                last_t = now_t
                                self.app_upd_dl.update(progress=(min(1.0, done / tot) if tot else 0.0), done=done, total=tot)
                                self.emit("engine", self._engine_snapshot())
                actual_sz = os.path.getsize(tmp_exe)
                if actual_sz < 1_000_000:
                    raise ValueError(f"Incomplete download ({actual_sz} B)")
                if hdr_tot > 0 and actual_sz != hdr_tot:
                    raise ValueError(f"Incomplete download ({actual_sz} / {hdr_tot} B)")
                if exe_size > 0 and actual_sz != exe_size:
                    raise ValueError(f"Size mismatch ({actual_sz} / {exe_size} B)")
                if expected_sha and hasher.hexdigest().lower() != expected_sha:
                    raise ValueError("SHA-256 verification failed")
                with open(tmp_exe, "rb") as f:
                    if f.read(2) != b"MZ":
                        raise ValueError("Invalid executable")
                self.app_upd_dl.update(downloading=False, progress=1.0, restarting=True)
                self.emit("engine", self._engine_snapshot())

                if getattr(sys, "frozen", False) and IS_WIN:
                    cur_exe = os.path.abspath(sys.executable)
                    bat_path = os.path.join(tempfile.gettempdir(), "savenook_apply_update.bat")
                    bat_code = (
                        "@echo off\r\nchcp 65001 >nul\r\n"
                        f'set "SRC={tmp_exe}"\r\n'
                        f'set "DST={cur_exe}"\r\n'
                        "set /a tries=0\r\n:retry\r\ntimeout /t 1 /nobreak >nul\r\n"
                        'copy /Y "%SRC%" "%DST%" >nul 2>&1\r\n'
                        "if errorlevel 1 (\r\n  set /a tries+=1\r\n  if %tries% LSS 30 goto retry\r\n"
                        '  start "" "%SRC%"\r\n  del "%~f0"\r\n  exit /b\r\n)\r\n'
                        'del /F /Q "%SRC%" >nul 2>&1\r\n'
                        'set "_MEIPASS="\r\nset "_MEIPASS2="\r\n'
                        'set "_PYI_APPLICATION_HOME_DIR="\r\nset "_PYI_ARCHIVE_FILE="\r\n'
                        'set "_PYI_PARENT_PROCESS_LEVEL="\r\nset "_PYI_SPLASH_IPC="\r\n'
                        'start "" "%DST%"\r\n'
                        'del "%~f0"\r\n'
                    )
                    with open(bat_path, "w", encoding="utf-8", newline="") as f:
                        f.write(bat_code)
                    flags = NO_WINDOW | getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0)
                    subprocess.Popen(["cmd.exe", "/c", bat_path], creationflags=flags, close_fds=True)
                    time.sleep(0.3)
                    self.shutdown_app(force=True)
                else:
                    out_dir = self.s.get("folder") or self.core.DEFAULTS["folder"]
                    os.makedirs(out_dir, exist_ok=True)
                    dst = os.path.join(out_dir, f"SaveNook-{tag}.exe")
                    shutil.move(tmp_exe, dst)
                    self.app_upd_dl.update(downloading=False, restarting=False)
                    self.emit("engine", self._engine_snapshot())
                    self.toast(t("app_upd_saved_dev", path=dst), "ok")
                    try:
                        subprocess.Popen(["explorer", "/select,", dst])
                    except Exception:
                        pass
            except InterruptedError:
                try:
                    os.remove(tmp_exe)
                except OSError:
                    pass
                self.app_upd_dl.update(downloading=False, progress=0.0, error="")
                self.emit("engine", self._engine_snapshot())
            except Exception as exc:
                try:
                    os.remove(tmp_exe)
                except OSError:
                    pass
                self.app_upd_dl.update(downloading=False, progress=0.0, error=t("app_upd_dl_err", err=str(exc)[:130]))
                self.emit("engine", self._engine_snapshot())

        threading.Thread(target=work, daemon=True).start()
        return {"ok": True}

    # ------------------------------------------------------------ Media Streaming (MKV remux + Subs)
    def prepare_playable_path(self, item):
        path = item.get("path") or ""
        if not path or not os.path.exists(path):
            return None, None
        ext = Path(path).suffix.lower()
        if ext in (".mkv", ".avi", ".mov") and self.ffmpeg:
            cached = self._remux_dir / f"{item['id']}.mp4"
            with self._remux_lock:
                if not cached.exists() or cached.stat().st_size < 1024:
                    tmp = self._remux_dir / f"{item['id']}.tmp.mp4"
                    cmd = [
                        self.ffmpeg, "-y", "-v", "error", "-i", path,
                        "-map", "0:v:0?", "-map", "0:a:0?",
                        "-c:v", "copy", "-c:a", "aac", "-b:a", "192k",
                        "-movflags", "+faststart", str(tmp),
                    ]
                    r = subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=180, creationflags=NO_WINDOW)
                    if r.returncode == 0 and tmp.exists() and tmp.stat().st_size > 1024:
                        os.replace(tmp, cached)
                    elif tmp.exists():
                        try:
                            tmp.unlink()
                        except OSError:
                            pass
            if cached.exists() and cached.stat().st_size > 1024:
                return str(cached), "video/mp4"
        return path, MIME_MAP.get(ext, "application/octet-stream")

    def extract_subtitles_vtt(self, item):
        iid = item["id"]
        if iid in self._subs_cache:
            return self._subs_cache[iid]
        path = item.get("path") or ""
        if not self.ffmpeg or not path or not os.path.exists(path):
            self._subs_cache[iid] = b""
            return b""
        try:
            r = subprocess.run(
                [self.ffmpeg, "-v", "error", "-i", path, "-map", "0:s:0", "-f", "webvtt", "pipe:1"],
                capture_output=True, timeout=12, creationflags=NO_WINDOW,
            )
            data = r.stdout if (r.returncode == 0 and r.stdout.startswith(b"WEBVTT")) else b""
        except Exception:
            data = b""
        self._subs_cache[iid] = data
        return data

    def get_waveform(self, item, bins=56):
        """Return 56 normalized audio amplitude bars (SoundCloud waveform) with disk cache."""
        iid = item["id"]
        with self._wave_lock:
            if iid in self._wave_mem:
                return self._wave_mem[iid]
        cache_file = self._wave_dir / f"{iid}.json"
        if cache_file.exists() and cache_file.stat().st_size > 16:
            try:
                arr = json.loads(cache_file.read_text("utf-8"))
                if isinstance(arr, list) and len(arr) >= 16:
                    with self._wave_lock:
                        self._wave_mem[iid] = arr
                    return arr
            except Exception:
                pass

        path = item.get("path") or ""
        bars = None
        real_extracted = False
        if self.ffmpeg and path and os.path.exists(path):
            try:
                # Sample full track up to 1 hour at 2 kHz mono (fast <1s, covers full mixes/podcasts!)
                cmd = [
                    self.ffmpeg, "-v", "error", "-i", path, "-vn",
                    "-t", "3600", "-ac", "1", "-ar", "2000", "-f", "s16le", "pipe:1",
                ]
                r = subprocess.run(cmd, capture_output=True, timeout=20, creationflags=NO_WINDOW)
                raw = r.stdout
                if r.returncode == 0 and len(raw) >= bins * 4:
                    samples = array.array("h")
                    samples.frombytes(raw[: len(raw) & ~1])
                    total = len(samples)
                    step = max(1, total // bins)
                    peaks = []
                    for i in range(bins):
                        s0 = i * step
                        s1 = min(total, s0 + step)
                        if s1 <= s0:
                            peaks.append(0.05)
                            continue
                        stride = max(1, (s1 - s0) // 160)
                        acc = 0.0
                        cnt = 0
                        for k in range(s0, s1, stride):
                            v = samples[k] / 32768.0
                            acc += v * v
                            cnt += 1
                        peaks.append(math.sqrt(acc / max(1, cnt)))
                    mx = max(peaks) if peaks else 1.0
                    mx = max(mx, 0.02)
                    bars = [round(max(0.14, min(1.0, 0.14 + (min(1.0, p / mx) ** 0.68) * 0.86)), 3) for p in peaks]
                    real_extracted = True
            except Exception:
                bars = None

        if not bars:
            # Deterministic smooth musical-envelope fallback (kept in RAM only, never locked on disk!)
            h = int(hashlib.sha1(iid.encode("utf-8")).hexdigest()[:8], 16) or 1337
            bars = []
            for i in range(bins):
                h = (h * 1664525 + 1013904223) & 0xFFFFFFFF
                rnd = (h & 0xFFFF) / 65535.0
                env = max(0.28, math.sin((i / float(bins)) * math.pi))
                bars.append(round(max(0.16, min(0.96, 0.22 + rnd * 0.68 * env)), 3))

        with self._wave_lock:
            self._wave_mem[iid] = bars
        if real_extracted:
            try:
                cache_file.write_text(json.dumps(bars), "utf-8")
            except OSError:
                pass
        return bars

    def inspect_playlist(self, url):
        """Return {'title': str, 'entries': [{id, title, channel, duration, url}]} for selective playlist picker (#5)."""
        u = (url or "").strip()
        if not u:
            return {"title": "", "entries": []}
        try:
            if platforms.is_music_resolver_url(u):
                col = platforms.resolve_music_url(u)
                if col and col.get("tracks"):
                    self._spotify_cache[u] = (col, time.time())
                    entries = []
                    for idx, tr in enumerate(col["tracks"]):
                        entries.append({
                            "id": f"sp_{idx}",
                            "title": (tr.get("title") or f"Track {idx + 1}").strip(),
                            "channel": (tr.get("artist") or "").strip(),
                            "duration": int(tr.get("duration_sec") or 0),
                            "url": tr.get("source_url") or u,
                        })
                    return {"title": col.get("title") or "Playlist", "entries": entries}
            self.core._ensure_ytdlp()
            opts = {"quiet": True, "no_warnings": True, "skip_download": True, "extract_flat": True, "yes_playlist": True, "socket_timeout": 15}
            with self.core.yt_dlp.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(u, download=False)
            title = (info.get("title") or "Playlist").strip() if isinstance(info, dict) else "Playlist"
            is_yt = platforms.is_youtube_url(u)
            entries = []
            for idx, e in enumerate((info or {}).get("entries") or []):
                if not e:
                    continue
                eid = str(e.get("id") or f"e_{idx}")
                eu = e.get("webpage_url") or e.get("url") or ""
                if is_yt and not eu.startswith("http") and len(eid) == 11:
                    eu = f"https://www.youtube.com/watch?v={eid}"
                if not eu.startswith("http"):
                    continue
                et = (e.get("title") or f"Track {idx + 1}").strip()
                if et.lower() in ("[deleted video]", "[private video]"):
                    continue
                entries.append({
                    "id": eid,
                    "title": et,
                    "channel": (e.get("channel") or e.get("uploader") or "").strip(),
                    "duration": int(e.get("duration") or 0),
                    "url": eu,
                })
            return {"title": title, "entries": entries}
        except Exception as e:
            return {"title": "", "entries": [], "error": str(e)[:120]}

    def trim_library_item(self, item_id, start_sec, end_sec):
        """Cut an already-saved media file visually using FFmpeg without re-downloading (#3)."""
        it = self.library.get(item_id)
        if not it or not self.ffmpeg:
            return {"ok": False, "error": t("cutter_err")}
        src = it.get("path") or ""
        if not src or not os.path.exists(src):
            return {"ok": False, "error": t("cutter_err")}
        start_s = max(0.0, float(start_sec or 0.0))
        dur_s = max(1.0, float(end_sec or 10.0) - start_s)
        ext = Path(src).suffix.lower() or (".mp3" if it.get("kind") == "audio" else ".mp4")
        parent = os.path.dirname(src) or (self.s.get("folder") or self.core.DEFAULTS["folder"])
        clean_stem = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", it.get("title") or Path(src).stem).strip(" .")[:90] or "clip"
        out_path = os.path.join(parent, f"{clean_stem}_cut_{int(time.time()) % 10000}{ext}")

        def _run_cut(reencode):
            if os.path.exists(out_path):
                try:
                    os.remove(out_path)
                except OSError:
                    pass
            cmd = [self.ffmpeg, "-y", "-v", "error", "-ss", f"{start_s:.2f}", "-i", src, "-t", f"{dur_s:.2f}"]
            if not reencode:
                cmd += ["-c", "copy", "-avoid_negative_ts", "make_zero"]
            elif it.get("kind") == "audio":
                cmd += ["-vn", "-c:a", "libmp3lame" if ext == ".mp3" else "aac", "-q:a", "2"]
            else:
                cmd += ["-c:v", "copy", "-c:a", "aac", "-b:a", "192k"]
            cmd.append(out_path)
            r = subprocess.run(cmd, capture_output=True, timeout=180, creationflags=NO_WINDOW)
            return r.returncode == 0 and os.path.exists(out_path) and os.path.getsize(out_path) > 1024

        ok = _run_cut(False) or _run_cut(True)
        if not ok:
            return {"ok": False, "error": t("cutter_err")}
        info = {
            "title": f"{it.get('title') or clean_stem} (Cut)",
            "uploader": it.get("channel") or "",
            "webpage_url": it.get("url"),
            "platform": it.get("platform") or "device",
        }
        new_item = self.library.add_from_download(out_path, info, it.get("kind") or "audio", self.ffmpeg)
        # Preserve original cover art thumbnail if newly trimmed clip didn't embed one
        old_th = self.library.thumb_path(it)
        if new_item and old_th and old_th.exists() and not self.library.thumb_path(new_item):
            try:
                dst_th = self.library.thumbs_dir / f"{new_item['id']}.jpg"
                shutil.copy2(old_th, dst_th)
                with self.library._lock:
                    if new_item["id"] in self.library._by_id:
                        self.library._by_id[new_item["id"]]["thumb"] = dst_th.name
                        self.library._save_locked()
            except OSError:
                pass
        self.emit("library", {"count": self.library.count()})
        self.toast(t("cutter_saved"), "ok")
        return {"ok": True, "item": self._ser_item(self.library.get(new_item["id"])) if new_item else None}

    # ------------------------------------------------------------ Library import helpers
    def _finish_import_report(self, added, skipped):
        self.lib_scanning = False
        self.lib_scan_count = 0
        self.emit("library", {"count": self.library.count(), "scanning": False})
        if added > 0 and skipped > 0:
            self.toast(t("lib_import_mixed", a=added, d=skipped), "ok")
        elif added == 0 and skipped > 0:
            self.toast(t("lib_import_all_dup", d=skipped), "warn")
        elif added > 0:
            self.toast(t("lib_scan_done", n=added), "ok")

    def import_files_async(self, paths):
        if not paths:
            return
        self.lib_scanning = True
        self.lib_scan_count = 0
        self.lib_scan_cancel.clear()
        self.emit("library", {"count": self.library.count(), "scanning": True, "scan_count": 0})

        def work():
            added = self.library.import_files(
                paths, self.ffmpeg,
                on_progress=lambda a, _s: self._emit_scan_prog(a),
                cancel_event=self.lib_scan_cancel,
            )
            self._finish_import_report(added, self.library.last_import_skipped)

        threading.Thread(target=work, daemon=True).start()

    def scan_folders_async(self, folders):
        valid = [f for f in (folders or []) if f and os.path.isdir(f)]
        if not valid:
            return
        self.lib_scanning = True
        self.lib_scan_count = 0
        self.lib_scan_cancel.clear()
        self.emit("library", {"count": self.library.count(), "scanning": True, "scan_count": 0})

        def work():
            tot_added = 0
            tot_skipped = 0
            for f in valid:
                tot_added += self.library.scan_folder(
                    f, self.ffmpeg,
                    on_progress=lambda a, _s: self._emit_scan_prog(tot_added + a),
                    cancel_event=self.lib_scan_cancel,
                )
                tot_skipped += self.library.last_import_skipped
            self._finish_import_report(tot_added, tot_skipped)

        threading.Thread(target=work, daemon=True).start()

    def _emit_scan_prog(self, n):
        self.lib_scan_count = n
        self.emit("library", {"count": self.library.count(), "scanning": True, "scan_count": n})

    # ------------------------------------------------------------ HTTP Server
    def start_server(self):
        ctrl = self
        ui_html_path = self._res("desktop_ui.html")
        icons_js_path = self._res("desktop_icons.js")
        fx_js_path = self._res("desktop_fx.js")

        class Handler(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def log_message(self, fmt, *args):
                pass

            def _send_json(self, obj, code=200):
                body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
                self.send_response(code)
                self.send_header("Content-Type", "application/json; charset=utf-8")
                self.send_header("Content-Length", str(len(body)))
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                self.wfile.write(body)

            def _read_json(self):
                try:
                    n = int(self.headers.get("Content-Length") or 0)
                    raw = self.rfile.read(n) if n > 0 else b"{}"
                    return json.loads(raw.decode("utf-8"))
                except Exception:
                    return {}

            def _stream_file(self, path, mime):
                size = os.path.getsize(path)
                rng = self.headers.get("Range")
                start, end = 0, max(0, size - 1)
                code = 200
                if rng:
                    parsed = _parse_range(rng, size)
                    if parsed == "invalid":
                        self.send_response(416)
                        self.send_header("Content-Range", f"bytes */{size}")
                        self.send_header("Content-Length", "0")
                        self.end_headers()
                        return
                    if isinstance(parsed, tuple):
                        start, end = parsed
                        code = 206
                length = (end - start + 1) if size > 0 else 0
                self.send_response(code)
                self.send_header("Content-Type", mime)
                self.send_header("Accept-Ranges", "bytes")
                self.send_header("Content-Length", str(length))
                if code == 206:
                    self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
                self.end_headers()
                try:
                    with open(path, "rb") as f:
                        f.seek(start)
                        rem = length
                        while rem > 0:
                            chunk = f.read(min(131072, rem))
                            if not chunk:
                                break
                            self.wfile.write(chunk)
                            rem -= len(chunk)
                except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError, OSError):
                    pass

            def do_GET(self):
                p = urllib.parse.urlparse(self.path)
                path = p.path
                qs = urllib.parse.parse_qs(p.query)

                if path == "/" or path == "/index.html":
                    raw = Path(ui_html_path).read_bytes()
                    self.send_response(200)
                    self.send_header("Content-Type", "text/html; charset=utf-8")
                    self.send_header("Content-Length", str(len(raw)))
                    self.send_header("Cache-Control", "no-store")
                    self.end_headers()
                    self.wfile.write(raw)
                    return

                if path == "/icons.js":
                    raw = Path(icons_js_path).read_bytes()
                    self.send_response(200)
                    self.send_header("Content-Type", "application/javascript; charset=utf-8")
                    self.send_header("Content-Length", str(len(raw)))
                    self.send_header("Cache-Control", "no-store")
                    self.end_headers()
                    self.wfile.write(raw)
                    return

                if path == "/fx.js":
                    raw = Path(fx_js_path).read_bytes()
                    self.send_response(200)
                    self.send_header("Content-Type", "application/javascript; charset=utf-8")
                    self.send_header("Content-Length", str(len(raw)))
                    self.send_header("Cache-Control", "no-store")
                    self.end_headers()
                    self.wfile.write(raw)
                    return

                if path == "/api/state":
                    self._send_json(ctrl.full_state())
                    return

                if path == "/api/events":
                    self.send_response(200)
                    self.send_header("Content-Type", "text/event-stream; charset=utf-8")
                    self.send_header("Cache-Control", "no-cache")
                    self.send_header("Connection", "keep-alive")
                    self.end_headers()
                    q = queue.Queue(maxsize=128)
                    with ctrl._sse_lock:
                        ctrl._sse_clients.append(q)
                    try:
                        self.wfile.write(b": ok\n\n")
                        self.wfile.flush()
                        while not ctrl._closing:
                            try:
                                chunk = q.get(timeout=15.0)
                                self.wfile.write(chunk)
                                self.wfile.flush()
                            except queue.Empty:
                                self.wfile.write(b": ping\n\n")
                                self.wfile.flush()
                    except Exception:
                        pass
                    finally:
                        with ctrl._sse_lock:
                            try:
                                ctrl._sse_clients.remove(q)
                            except ValueError:
                                pass
                    return

                if path == "/api/library":
                    kind = (qs.get("kind") or ["all"])[0]
                    query = (qs.get("q") or [""])[0]
                    sort = (qs.get("sort") or ["newest"])[0]
                    pl_id = (qs.get("pl") or [None])[0]
                    src = (qs.get("source") or ["all"])[0]
                    grp = (qs.get("group_by") or ["none"])[0]
                    self._send_json(ctrl.list_library(kind, query, sort, pl_id, src, grp))
                    return

                if path == "/api/lyrics":
                    iid = (qs.get("id") or [""])[0]
                    force = (qs.get("force") or ["0"])[0] == "1"
                    it = ctrl.library.get(iid)
                    if not it:
                        self._send_json({"lines": [], "plain": ""})
                        return
                    res = sn_lyrics.get_lyrics(ctrl.core.APP_DIR, it, fetch_online=(force or bool(ctrl.s.get("auto_lyrics", True))))
                    self._send_json(res)
                    return

                if path.startswith("/api/waveform/"):
                    iid = path[len("/api/waveform/"):]
                    it = ctrl.library.get(iid)
                    if not it:
                        self._send_json({"bars": []})
                        return
                    self._send_json({"bars": ctrl.get_waveform(it)})
                    return

                if path.startswith("/media/"):
                    iid = path[len("/media/"):]
                    it = ctrl.library.get(iid)
                    if not it:
                        self.send_error(404)
                        return
                    fp, mime = ctrl.prepare_playable_path(it)
                    if not fp or not os.path.exists(fp):
                        self.send_error(404)
                        return
                    self._stream_file(fp, mime)
                    return

                if path.startswith("/thumb/"):
                    iid = path[len("/thumb/"):]
                    it = ctrl.library.get(iid)
                    tp = ctrl.library.thumb_path(it) if it else None
                    if not tp or not tp.exists():
                        self.send_error(404)
                        return
                    raw = tp.read_bytes()
                    self.send_response(200)
                    self.send_header("Content-Type", "image/jpeg")
                    self.send_header("Content-Length", str(len(raw)))
                    self.send_header("Cache-Control", "public, max-age=3600")
                    self.end_headers()
                    self.wfile.write(raw)
                    return

                if path.startswith("/subs/"):
                    iid = path[len("/subs/"):]
                    it = ctrl.library.get(iid)
                    vtt = ctrl.extract_subtitles_vtt(it) if it else b""
                    if not vtt:
                        self.send_error(404)
                        return
                    self.send_response(200)
                    self.send_header("Content-Type", "text/vtt; charset=utf-8")
                    self.send_header("Content-Length", str(len(vtt)))
                    self.end_headers()
                    self.wfile.write(vtt)
                    return

                if path.startswith("/appicon/"):
                    name = re.sub(r"[^a-z0-9_]", "", path[len("/appicon/"):].replace(".png", ""))
                    cand = ctrl._res(f"icons/{name}.png")
                    if not os.path.exists(cand):
                        cand = ctrl._res(f"icons/icon_{name}.png")
                    if not os.path.exists(cand):
                        cand = ctrl._res("icon.png")
                    raw = Path(cand).read_bytes()
                    self.send_response(200)
                    self.send_header("Content-Type", "image/png")
                    self.send_header("Content-Length", str(len(raw)))
                    self.send_header("Cache-Control", "public, max-age=3600")
                    self.end_headers()
                    self.wfile.write(raw)
                    return

                if path == "/qr":
                    url = ctrl.lan_server.url if ctrl.lan_server.running else ""
                    if not url:
                        self.send_error(404)
                        return
                    img = qr_gen.make_qr_image(url, box_size=6, border=2)
                    buf = io.BytesIO()
                    img.save(buf, format="PNG")
                    raw = buf.getvalue()
                    self.send_response(200)
                    self.send_header("Content-Type", "image/png")
                    self.send_header("Content-Length", str(len(raw)))
                    self.end_headers()
                    self.wfile.write(raw)
                    return

                self.send_error(404)

            def do_POST(self):
                p = urllib.parse.urlparse(self.path)
                path = p.path
                body = self._read_json()

                try:
                    if path == "/api/settings":
                        self._send_json(ctrl.update_settings(body))
                        return
                    if path == "/api/preview":
                        self._send_json(ctrl.fetch_preview(body.get("url", "")))
                        return
                    if path == "/api/search":
                        self._send_json(ctrl.run_search(body.get("q", ""), body.get("source", "yt")))
                        return
                    if path == "/api/download/start":
                        self._send_json(ctrl.start_download(body))
                        return
                    if path == "/api/playlist/inspect":
                        self._send_json(ctrl.inspect_playlist(body.get("url", "")))
                        return
                    if path == "/api/download/playlist_batch":
                        urls_b = [u for u in (body.get("urls") or []) if isinstance(u, str) and u.startswith("http")]
                        if not urls_b:
                            self._send_json({"error": t("playlist_pick_empty")})
                            return
                        p_b = dict(body)
                        p_b["url"] = "\n".join(urls_b)
                        p_b["playlist"] = False
                        p_b["ignore_duplicate"] = True
                        self._send_json(ctrl.start_download(p_b))
                        return
                    if path == "/api/library/trim":
                        self._send_json(ctrl.trim_library_item(body.get("id"), body.get("start_sec", 0), body.get("end_sec", 15)))
                        return
                    if path == "/api/lyrics/offset":
                        off = sn_lyrics.save_offset_ms(ctrl.core.APP_DIR, body.get("id", ""), body.get("offset_ms", 0))
                        self._send_json({"offset_ms": off})
                        return
                    if path == "/api/lyrics/save":
                        res_l = sn_lyrics.save_manual_lyrics(ctrl.core.APP_DIR, body.get("id", ""), body.get("text", ""))
                        self._send_json(res_l)
                        return
                    if path == "/api/download/cancel":
                        ctrl.cancel_download()
                        self._send_json({"ok": True})
                        return
                    if path == "/api/download/queue":
                        ctrl.queue_action(body.get("action"), body.get("id"), body.get("delta", 0))
                        self._send_json({"ok": True})
                        return
                    if path == "/api/clipboard":
                        self._send_json({"text": _read_clipboard_text()})
                        return
                    if path == "/api/folder/pick":
                        picked = ctrl._dialog_folder()
                        if picked:
                            ctrl.s["folder"] = picked
                            ctrl.library.add_folder(picked)
                            ctrl.core.save_settings(ctrl.s)
                        self._send_json({"folder": picked or ctrl.s.get("folder")})
                        return
                    if path == "/api/folder/open":
                        fld = body.get("folder") or ctrl.s.get("folder") or ctrl.core.DEFAULTS["folder"]
                        os.makedirs(fld, exist_ok=True)
                        if IS_WIN:
                            os.startfile(fld)
                        self._send_json({"ok": True})
                        return
                    if path == "/api/open_url":
                        u = (body.get("url") or "").strip()
                        if u.startswith(("http://", "https://")):
                            webbrowser.open(u)
                        self._send_json({"ok": True})
                        return
                    if path == "/api/window/fullscreen":
                        ctrl.toggle_fullscreen(body.get("value"))
                        self._send_json({"fullscreen": ctrl._fullscreen})
                        return
                    if path == "/api/library/pick_files":
                        files = ctrl._dialog_files()
                        if files:
                            ctrl.import_files_async(files)
                        self._send_json({"count": len(files or [])})
                        return
                    if path == "/api/library/pick_folder":
                        fld = ctrl._dialog_folder()
                        if fld:
                            ctrl.scan_folders_async([fld])
                        self._send_json({"folder": fld or ""})
                        return
                    if path == "/api/library/scan_pc":
                        home = Path.home()
                        cands = [str(home / name) for name in ("Music", "Videos", "Downloads") if (home / name).is_dir()]
                        ctrl.scan_folders_async(cands)
                        self._send_json({"folders": cands})
                        return
                    if path == "/api/library/refresh":
                        if not ctrl.lib_scanning:
                            ctrl.lib_scanning = True
                            ctrl.emit("library", {"count": ctrl.library.count(), "scanning": True})
                            def _ref():
                                added, _ = ctrl.library.refresh_all(ctrl.ffmpeg)
                                ctrl._finish_import_report(added, ctrl.library.last_import_skipped)
                            threading.Thread(target=_ref, daemon=True).start()
                        self._send_json({"ok": True})
                        return
                    if path == "/api/library/reorder":
                        ctrl.library.reorder_items(body.get("from_id"), body.get("to_id"), body.get("visible_ids") or [])
                        self._send_json({"ok": True})
                        return
                    if path == "/api/library/favorite":
                        val = ctrl.library.toggle_favorite(body.get("id"))
                        self._send_json({"favorite": val})
                        return
                    if path == "/api/library/delete":
                        ctrl.library.remove(body.get("id"), delete_file=bool(body.get("delete_file")))
                        self._send_json({"ok": True, "count": ctrl.library.count()})
                        return
                    if path == "/api/library/batch":
                        act = body.get("action")
                        ids = body.get("ids") or []
                        if act == "favorite":
                            ctrl.library.set_favorite_batch(ids, True)
                        elif act == "playlist":
                            ctrl.library.add_items_to_playlist(body.get("playlist_id"), ids)
                        elif act == "delete":
                            ctrl.library.remove_items_batch(ids, delete_file=bool(body.get("delete_file")))
                        self._send_json({"ok": True, "count": ctrl.library.count()})
                        return
                    if path == "/api/library/edit_tags":
                        iid = body.get("id")
                        cov = body.get("cover_path")
                        ctrl.library.edit_item_tags(iid, body.get("title", ""), body.get("channel", ""), cover_path=cov, ffmpeg=ctrl.ffmpeg)
                        self._send_json({"item": ctrl._ser_item(ctrl.library.get(iid))})
                        return
                    if path == "/api/library/pick_cover":
                        p_cov = ctrl._dialog_image()
                        self._send_json({"path": p_cov or ""})
                        return
                    if path == "/api/library/reveal":
                        it = ctrl.library.get(body.get("id"))
                        fp = it.get("path") if it else ""
                        if fp and os.path.exists(fp) and IS_WIN:
                            subprocess.Popen(["explorer", "/select,", os.path.normpath(fp)])
                        self._send_json({"ok": True})
                        return
                    if path == "/api/library/open_ext":
                        it = ctrl.library.get(body.get("id"))
                        fp = it.get("path") if it else ""
                        if fp and os.path.exists(fp) and IS_WIN:
                            os.startfile(fp)
                        self._send_json({"ok": True})
                        return
                    if path == "/api/playlists":
                        act = body.get("action")
                        if act == "create":
                            pl = ctrl.library.create_playlist(body.get("name", ""))
                            if pl and body.get("item_id"):
                                ctrl.library.add_to_playlist(pl["id"], body["item_id"])
                        elif act == "rename":
                            ctrl.library.rename_playlist(body.get("id"), body.get("name", ""))
                        elif act == "delete":
                            ctrl.library.delete_playlist(body.get("id"))
                        elif act == "toggle":
                            pl = next((x for x in ctrl.library.list_playlists() if x["id"] == body.get("id")), None)
                            if pl:
                                if body.get("item_id") in (pl.get("item_ids") or []):
                                    ctrl.library.remove_from_playlist(body.get("id"), body.get("item_id"))
                                else:
                                    ctrl.library.add_to_playlist(body.get("id"), body.get("item_id"))
                        self._send_json({"playlists": ctrl.library.list_playlists()})
                        return
                    if path == "/api/playback/save_pos":
                        iid = body.get("id") or ""
                        pos = float(body.get("pos") or 0.0)
                        dur = float(body.get("dur") or 0.0)
                        kind = body.get("kind") or "audio"
                        listen_sec = float(body.get("listen_sec") or 0.0)
                        if body.get("clear"):
                            ctrl.s["last_audio_id"] = ""
                            ctrl.s["last_audio_pos"] = 0.0
                            ctrl.core.save_settings(ctrl.s)
                        elif iid:
                            if kind == "audio":
                                ctrl.s["last_audio_id"] = iid
                                ctrl.s["last_audio_pos"] = pos
                                ctrl.core.save_settings(ctrl.s)
                            if ctrl.s.get("resume_pos", True):
                                ctrl.library.set_position(iid, pos, dur)
                            if listen_sec > 0:
                                it = ctrl.library.get(iid)
                                ctrl.library.record_play_stats(it.get("channel") if it else "", listen_sec)
                            if body.get("played"):
                                ctrl.library.record_track_played(iid)
                        self._send_json({"ok": True})
                        return
                    if path == "/api/wifi/toggle":
                        if ctrl.lan_server.running:
                            ctrl.lan_server.stop()
                        else:
                            ctrl.lan_server.start()
                        self._send_json({
                            "running": bool(ctrl.lan_server.running),
                            "url": ctrl.lan_server.url if ctrl.lan_server.running else "",
                            "received": ctrl.lan_server.received_count,
                        })
                        return
                    if path == "/api/wifi/pull":
                        raw_u = (body.get("url") or "").strip()
                        def _pull():
                            try:
                                base = raw_u.rstrip("/")
                                q = ""
                                if "?" in base:
                                    base, q = base.split("?", 1)
                                    q = "?" + q
                                data = json.loads(ctrl.core.http_get(f"{base}/api/items{q}", 12).decode("utf-8"))
                                items_r = data if isinstance(data, list) else (data.get("items") or [])
                                got = 0
                                out_dir = ctrl.s.get("folder") or ctrl.core.DEFAULTS["folder"]
                                os.makedirs(out_dir, exist_ok=True)
                                for r in items_r[:30]:
                                    fname = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", r.get("name") or f"{r.get('id')}.mp3")
                                    dst = os.path.join(out_dir, fname)
                                    tmp_dst = dst + ".snpart"
                                    expected_sz = int(r.get("size") or 0)
                                    ok_dl = False
                                    for ep in ("dl", "file"):
                                        try:
                                            req_w = urllib.request.Request(f"{base}/{ep}/{r['id']}{q}", headers={"User-Agent": f"{ctrl.core.APP_NAME}/{ctrl.core.APP_VERSION}"})
                                            with urllib.request.urlopen(req_w, timeout=90) as resp_w:
                                                hl_w = resp_w.headers.get("Content-Length")
                                                hdr_sz = int(hl_w) if hl_w and hl_w.isdigit() else 0
                                                written = 0
                                                with open(tmp_dst, "wb") as f_out:
                                                    while True:
                                                        ch = resp_w.read(65536)
                                                        if not ch:
                                                            break
                                                        f_out.write(ch)
                                                        written += len(ch)
                                                want = hdr_sz or expected_sz
                                                if written > 0 and (want <= 0 or written == want):
                                                    os.replace(tmp_dst, dst)
                                                    ok_dl = True
                                                    break
                                        except Exception:
                                            pass
                                        finally:
                                            if os.path.exists(tmp_dst):
                                                try:
                                                    os.remove(tmp_dst)
                                                except OSError:
                                                    pass
                                    if not ok_dl:
                                        continue
                                    kind_r = "audio" if Path(dst).suffix.lower() in (".mp3", ".m4a", ".opus", ".flac", ".wav", ".ogg", ".aac") else "video"
                                    ctrl.library.add_from_download(dst, {"title": r.get("title") or Path(dst).stem}, kind_r, ctrl.ffmpeg)
                                    got += 1
                                ctrl.emit("library", {"count": ctrl.library.count()})
                                ctrl.toast(f"Wi-Fi OK ({got}/{len(items_r)})", "ok")
                            except Exception as e:
                                ctrl.toast(f"Wi-Fi error: {str(e)[:90]}", "err")
                        if raw_u.startswith("http"):
                            threading.Thread(target=_pull, daemon=True).start()
                        self._send_json({"ok": True})
                        return
                    if path == "/api/backup/export":
                        out_p = ctrl._dialog_save_json()
                        if out_p:
                            n = ctrl.library.export_backup(out_p)
                            ctrl.toast(t("backup_exported", n=n), "ok")
                        self._send_json({"ok": bool(out_p)})
                        return
                    if path == "/api/backup/import":
                        in_p = ctrl._dialog_open_json()
                        if in_p:
                            res = ctrl.library.import_backup(in_p)
                            ctrl.emit("library", {"count": ctrl.library.count()})
                            ctrl.toast(t("backup_imported", p=res["playlists_added"], s=res["synced_added"], m=len(res["missing_urls"])), "ok")
                        self._send_json({"ok": bool(in_p)})
                        return
                    if path == "/api/sync":
                        act = body.get("action")
                        if act == "add":
                            u = (body.get("url") or "").strip()
                            if u.startswith("http"):
                                ctrl.library.add_synced_playlist(body.get("title") or u, u, ctrl.s.get("folder") or ctrl.core.DEFAULTS["folder"], ctrl.s.get("mode", "audio"), ctrl.s.get("aformat", "MP3"), str(ctrl.s.get("aquality", "best")))
                        elif act == "remove":
                            ctrl.library.remove_synced_playlist(body.get("id"))
                        elif act in ("sync_now", "sync_all"):
                            targets = ctrl.library.list_synced_playlists() if act == "sync_all" else [x for x in ctrl.library.list_synced_playlists() if x["id"] == body.get("id")]
                            for sp in targets:
                                ctrl.library.mark_synced(sp["id"])
                                ctrl.start_download({
                                    "url": sp["url"], "folder": sp.get("folder") or ctrl.s.get("folder"),
                                    "mode": sp.get("mode", "audio"), "format": sp.get("format", "MP3"),
                                    "quality": sp.get("quality", "best"), "playlist": True,
                                    "ignore_duplicate": True, "archive_path": str(ctrl.library.archive_path(sp["id"])),
                                })
                            ctrl.toast(t("sync_done"), "ok")
                        self._send_json({"synced_playlists": ctrl.library.list_synced_playlists()})
                        return
                    if path == "/api/history/clear":
                        ctrl.library.clear_history()
                        self._send_json({"ok": True})
                        return
                    if path == "/api/cache/clear":
                        ctrl.library.clear_cache()
                        ctrl.toast(t("cache_cleared"), "ok")
                        self._send_json({"cache_bytes": ctrl.library.cache_size_bytes()})
                        return
                    if path == "/api/cookies/pick":
                        p_ck = ctrl._dialog_open_txt()
                        if p_ck:
                            ctrl.s["cookies_file"] = p_ck
                            ctrl.core.save_settings(ctrl.s)
                        self._send_json({"cookies_file": ctrl.s.get("cookies_file", "")})
                        return
                    if path == "/api/cookies/clear":
                        ctrl.s["cookies_file"] = ""
                        ctrl.core.save_settings(ctrl.s)
                        self._send_json({"ok": True})
                        return
                    if path == "/api/ytdlp/update":
                        ctrl.update_ytdlp(manual=True)
                        self._send_json({"ok": True})
                        return
                    if path == "/api/tools/install":
                        def _inst():
                            if not shutil.which("winget"):
                                ctrl.toast(t("no_winget"), "warn")
                                return
                            ids = ([] if ctrl.ffmpeg else ["Gyan.FFmpeg"]) + ([] if ctrl.deno else ["DenoLand.Deno"])
                            for pkg in ids:
                                subprocess.run(
                                    ["winget", "install", "-e", "--id", pkg, "--silent", "--accept-source-agreements", "--accept-package-agreements"],
                                    creationflags=NO_WINDOW, capture_output=True,
                                )
                            ctrl.ffmpeg = ctrl.core.find_ffmpeg()
                            ctrl.deno = ctrl.core.find_deno()
                            ctrl.emit("engine", ctrl._engine_snapshot())
                            ctrl.toast("Tools updated ✓", "ok")
                        threading.Thread(target=_inst, daemon=True).start()
                        self._send_json({"ok": True})
                        return
                    if path == "/api/app/check_update":
                        threading.Thread(target=ctrl._check_app_update_bg, args=(True,), daemon=True).start()
                        self._send_json({"ok": True})
                        return
                    if path == "/api/app/start_update":
                        self._send_json(ctrl.start_app_update())
                        return
                    if path == "/api/app/cancel_update":
                        ctrl._app_upd_cancel.set()
                        self._send_json({"ok": True})
                        return
                    if path == "/api/power":
                        win_native.trigger_power_action(body.get("action"))
                        self._send_json({"ok": True})
                        return
                except Exception as exc:
                    self._send_json({"error": str(exc)}, code=500)
                    return

                self.send_error(404)

        self.httpd = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.httpd.daemon_threads = True
        self.port = self.httpd.server_address[1]
        threading.Thread(target=self.httpd.serve_forever, daemon=True).start()
        return self.port

    # ------------------------------------------------------------ Native File Dialogs (STA-safe)
    def _invoke_ui(self, fn):
        """Run a WinForms dialog safely on pywebview's STA UI thread."""
        if not self.window:
            return None
        try:
            from webview.platforms import winforms
            form = winforms.BrowserView.instances.get(self.window.uid)
            if form is not None and getattr(form, "InvokeRequired", False):
                from System import Func, Type
                box = [None]

                def _run():
                    box[0] = fn()

                form.Invoke(Func[Type](_run))
                return box[0]
        except Exception:
            pass
        return fn()

    def _dialog_folder(self):
        import webview
        if not self.window:
            return ""
        start_dir = self.s.get("folder") or str(Path.home())
        if not os.path.isdir(start_dir):
            start_dir = str(Path.home())
        res = self._invoke_ui(lambda: self.window.create_file_dialog(webview.FileDialog.FOLDER, directory=start_dir))
        return res[0] if res else ""

    def _dialog_files(self):
        import webview
        if not self.window:
            return []
        start_dir = self.s.get("folder") or str(Path.home())
        if not os.path.isdir(start_dir):
            start_dir = str(Path.home())
        res = self._invoke_ui(
            lambda: self.window.create_file_dialog(
                webview.FileDialog.OPEN,
                directory=start_dir,
                allow_multiple=True,
                file_types=("Media (*.mp3;*.m4a;*.opus;*.flac;*.wav;*.ogg;*.aac;*.mp4;*.mkv;*.webm;*.mov;*.avi)", "All (*.*)"),
            )
        )
        return list(res) if res else []

    def _dialog_image(self):
        import webview
        if not self.window:
            return ""
        res = self._invoke_ui(
            lambda: self.window.create_file_dialog(
                webview.FileDialog.OPEN,
                directory=str(Path.home()),
                file_types=("Images (*.jpg;*.jpeg;*.png;*.webp)", "All (*.*)"),
            )
        )
        return res[0] if res else ""

    def _dialog_save_json(self):
        import webview
        if not self.window:
            return ""
        res = self._invoke_ui(
            lambda: self.window.create_file_dialog(
                webview.FileDialog.SAVE,
                directory=str(Path.home()),
                save_filename="savenook-backup.json",
                file_types=("JSON (*.json)",),
            )
        )
        if isinstance(res, (list, tuple)):
            return res[0] if res else ""
        return res or ""

    def _dialog_open_json(self):
        import webview
        if not self.window:
            return ""
        res = self._invoke_ui(
            lambda: self.window.create_file_dialog(
                webview.FileDialog.OPEN,
                directory=str(Path.home()),
                file_types=("JSON (*.json)", "All (*.*)"),
            )
        )
        return res[0] if res else ""

    def _dialog_open_txt(self):
        import webview
        if not self.window:
            return ""
        res = self._invoke_ui(
            lambda: self.window.create_file_dialog(
                webview.FileDialog.OPEN,
                directory=str(Path.home()),
                file_types=("Cookies (*.txt)", "All (*.*)"),
            )
        )
        return res[0] if res else ""

    def handle_dropped_paths(self, paths):
        """Handle local files, folders, or .url shortcuts dragged from Windows Explorer."""
        valid = [p for p in (paths or []) if p and os.path.exists(p)]
        if not valid:
            return
        url_hits = []
        media_files = []
        folders = []
        for p in valid:
            if os.path.isdir(p):
                folders.append(p)
            elif p.lower().endswith(".url"):
                try:
                    txt = Path(p).read_text("utf-8", errors="ignore")
                    m = re.search(r"(?im)^URL=(https?://\S+)", txt)
                    if m:
                        url_hits.append(m.group(1).strip())
                except OSError:
                    pass
            else:
                media_files.append(p)
        if url_hits:
            self.emit("fill_url", {"url": "\n".join(url_hits)})
        if media_files:
            self.import_files_async(media_files)
        if folders:
            self.scan_folders_async(folders)

    def toggle_fullscreen(self, value=None):
        if not self.window:
            return
        if value is None or bool(value) != self._fullscreen:
            try:
                self.window.toggle_fullscreen()
                self._fullscreen = not self._fullscreen
            except Exception:
                pass

    def shutdown_app(self, force=False):
        if not force and self.s.get("tray_minimize", False) and self._tray is not None and self.window is not None:
            try:
                self.window.hide()
                return False
            except Exception:
                pass
        self._closing = True
        self.cancel_flag.set()
        self.lib_scan_cancel.set()
        try:
            self.core.save_settings(self.s)
        except Exception:
            pass
        try:
            self.library.save()
        except Exception:
            pass
        try:
            self.lan_server.stop()
        except Exception:
            pass
        try:
            if self._tray:
                self._tray.stop()
                self._tray = None
        except Exception:
            pass
        try:
            if self.httpd:
                self.httpd.shutdown()
        except Exception:
            pass
        if force and self.window is not None:
            try:
                self.window.destroy()
            except Exception:
                pass
        return True


def run_desktop_app(core_module):
    """Launch the native embedded WebView2 SaveNook desktop app."""
    import webview

    ctrl = DesktopController(core_module)
    port = ctrl.start_server()
    pal = themes.get_theme(ctrl.s.get("theme", "dark"))

    win = webview.create_window(
        title=core_module.APP_NAME,
        url=f"http://127.0.0.1:{port}/",
        width=980,
        height=760,
        min_size=(720, 620),
        background_color=pal["bg"],
        text_select=True,
        hidden=True,
    )
    ctrl.window = win
    shown_once = {"v": False}

    def _reveal_cleanly():
        if shown_once["v"]:
            return
        shown_once["v"] = True
        try:
            ico = ctrl._resolve_icon_path()
            _set_win_titlebar_theme(core_module.APP_NAME, dark=(pal["mode"] == "dark"), ico_path=ico, window=win)
            win.show()
            _set_win_titlebar_theme(core_module.APP_NAME, dark=(pal["mode"] == "dark"), ico_path=ico, window=win)
        except Exception:
            try:
                win.show()
            except Exception:
                pass
        ctrl._sync_tray()

    def on_shown():
        ico = ctrl._resolve_icon_path()
        _set_win_titlebar_theme(core_module.APP_NAME, dark=(pal["mode"] == "dark"), ico_path=ico, window=win)
        ctrl._sync_tray()

    def on_loaded():
        # Set WebView2 DefaultBackgroundColor to match theme & reveal window cleanly without white flash
        try:
            from webview.platforms import winforms
            from System.Drawing import ColorTranslator
            form = winforms.BrowserView.instances.get(win.uid)
            if form is not None and getattr(form, "browser", None) is not None:
                wv = getattr(form.browser, "webview", None)
                if wv is not None:
                    wv.DefaultBackgroundColor = ColorTranslator.FromHtml(pal["bg"])
        except Exception:
            pass
        threading.Timer(0.06, _reveal_cleanly).start()
        try:
            from webview.dom import DOMEventHandler

            def _on_drop(e):
                files = (e.get("dataTransfer") or {}).get("files") or []
                paths = [f.get("pywebviewFullPath") for f in files if f.get("pywebviewFullPath")]
                if paths:
                    ctrl.handle_dropped_paths(paths)

            win.dom.document.events.drop += DOMEventHandler(_on_drop, prevent_default=False, stop_propagation=False)
        except Exception:
            pass

    # Fallback reveal timer in case loaded takes too long
    threading.Timer(1.5, _reveal_cleanly).start()

    def on_closing():
        if not ctrl._closing and ctrl.s.get("tray_minimize", False) and ctrl._tray is not None:
            win.hide()
            return False
        ctrl.shutdown_app(force=False)
        return True

    win.events.shown += on_shown
    win.events.loaded += on_loaded
    win.events.closing += on_closing

    storage_dir = str(core_module.APP_DIR / "webview_data")
    os.makedirs(storage_dir, exist_ok=True)
    webview.start(
        gui="edgechromium",
        private_mode=False,
        storage_path=storage_dir,
        icon=ctrl._resolve_icon_path(),
    )
