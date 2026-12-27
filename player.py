"""Built-in inline AudioEngine (ffmpeg + winmm) and MediaServer (HTML5 player)."""
import array
import bisect
import ctypes
from ctypes import wintypes
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
import queue
import re
import secrets
import shutil
import socket
import subprocess
import threading
import time
from urllib.parse import parse_qs, unquote, urlparse
import webbrowser
from pathlib import Path

from i18n import t
import lyrics as sn_lyrics

EQ_FREQS = (60, 230, 910, 3600, 14000)
EQ_PRESETS = {
    "flat":  [0, 0, 0, 0, 0],
    "bass":  [6, 4, 0, 0, 1],
    "rock":  [5, 2, -2, 3, 4],
    "pop":   [-1, 2, 4, 2, -1],
    "vocal": [-2, -1, 4, 4, 1],
    "night": [-3, -1, 2, 1, -2],
}


def build_ffmpeg_eq_filter(bands_5=None, bass_boost=0):
    parts = []
    bands = list(bands_5 or [0, 0, 0, 0, 0])
    for freq, gain in zip(EQ_FREQS, bands):
        g = max(-12.0, min(12.0, float(gain or 0)))
        if abs(g) >= 0.2:
            parts.append(f"equalizer=f={freq}:width_type=o:width=1.4:g={g:.1f}")
    bb = max(0.0, min(100.0, float(bass_boost or 0)))
    if bb >= 1.0:
        parts.append(f"bass=g={bb * 0.08:.1f}:f=90")
    return ",".join(parts)

NO_WINDOW = 0x08000000 if os.name == "nt" else 0
WAVE_MAPPER = 0xFFFFFFFF
WAVE_FORMAT_PCM = 1
TIME_BYTES = 0x0004
WHDR_DONE = 0x00000001
SAMPLE_RATE = 44100
CHANNELS = 2
BYTES_PER_SAMPLE = 2
BYTES_PER_SEC = SAMPLE_RATE * CHANNELS * BYTES_PER_SAMPLE  # 176400
BUF_SIZE = 32768
NUM_SLOTS = 8
DECODE_CHUNK = 65536
MAX_RAM_PCM = 180 * 1024 * 1024  # ~17 min stereo 44.1kHz 16-bit PCM
RAM_MAX_SEC = 960
PLAYER_TITLE = "SaveNook Player"

MIME_MAP = {
    ".mp4": "video/mp4",
    ".m4v": "video/mp4",
    ".webm": "video/webm",
    ".mkv": "video/x-matroska",
    ".mov": "video/quicktime",
    ".avi": "video/x-msvideo",
    ".mp3": "audio/mpeg",
    ".m4a": "audio/mp4",
    ".aac": "audio/mp4",
    ".opus": "audio/ogg",
    ".ogg": "audio/ogg",
    ".flac": "audio/flac",
    ".wav": "audio/wav",
}


# ---------------------------------------------------------------- AudioEngine
if os.name == "nt":
    class WAVEFORMATEX(ctypes.Structure):
        _fields_ = [
            ("wFormatTag", wintypes.WORD),
            ("nChannels", wintypes.WORD),
            ("nSamplesPerSec", wintypes.DWORD),
            ("nAvgBytesPerSec", wintypes.DWORD),
            ("nBlockAlign", wintypes.WORD),
            ("wBitsPerSample", wintypes.WORD),
            ("cbSize", wintypes.WORD),
        ]

    class WAVEHDR(ctypes.Structure):
        _fields_ = [
            ("lpData", ctypes.c_void_p),
            ("dwBufferLength", wintypes.DWORD),
            ("dwBytesRecorded", wintypes.DWORD),
            ("dwUser", ctypes.c_size_t),
            ("dwFlags", wintypes.DWORD),
            ("dwLoops", wintypes.DWORD),
            ("lpNext", ctypes.c_void_p),
            ("reserved", ctypes.c_size_t),
        ]

    class MMTIME(ctypes.Structure):
        _fields_ = [
            ("wType", wintypes.UINT),
            ("cb", wintypes.DWORD),
            ("pad", ctypes.c_byte * 8),
        ]

    _winmm = ctypes.windll.winmm
    _winmm.waveOutOpen.argtypes = [
        ctypes.POINTER(wintypes.HANDLE), wintypes.UINT, ctypes.c_void_p,
        ctypes.c_size_t, ctypes.c_size_t, wintypes.DWORD,
    ]
    _winmm.waveOutOpen.restype = wintypes.UINT
    _winmm.waveOutPrepareHeader.argtypes = [wintypes.HANDLE, ctypes.c_void_p, wintypes.UINT]
    _winmm.waveOutPrepareHeader.restype = wintypes.UINT
    _winmm.waveOutWrite.argtypes = [wintypes.HANDLE, ctypes.c_void_p, wintypes.UINT]
    _winmm.waveOutWrite.restype = wintypes.UINT
    _winmm.waveOutUnprepareHeader.argtypes = [wintypes.HANDLE, ctypes.c_void_p, wintypes.UINT]
    _winmm.waveOutUnprepareHeader.restype = wintypes.UINT
    _winmm.waveOutPause.argtypes = [wintypes.HANDLE]
    _winmm.waveOutPause.restype = wintypes.UINT
    _winmm.waveOutRestart.argtypes = [wintypes.HANDLE]
    _winmm.waveOutRestart.restype = wintypes.UINT
    _winmm.waveOutReset.argtypes = [wintypes.HANDLE]
    _winmm.waveOutReset.restype = wintypes.UINT
    _winmm.waveOutClose.argtypes = [wintypes.HANDLE]
    _winmm.waveOutClose.restype = wintypes.UINT
    _winmm.waveOutGetPosition.argtypes = [wintypes.HANDLE, ctypes.c_void_p, wintypes.UINT]
    _winmm.waveOutGetPosition.restype = wintypes.UINT
    _winmm.waveOutSetVolume.argtypes = [wintypes.HANDLE, wintypes.DWORD]
    _winmm.waveOutSetVolume.restype = wintypes.UINT
else:
    _winmm = None


class AudioEngine:
    """Instant non-blocking audio player: persistent winmm handle + RAM PCM cache."""

    def __init__(self, ffmpeg_getter, on_ended=None):
        self._ffmpeg_getter = ffmpeg_getter
        self._on_ended = on_ended
        self._lock = threading.Lock()
        self._cond = threading.Condition(self._lock)
        self._closed = False
        self._play_gen = 0
        self._pcm_gen = 0
        self._cmd_pending = False
        self._handle = None
        self._feeder = None
        self._dec_thread = None
        self._dec_proc = None
        self._str_proc = None
        self._mode = None
        self.path = None
        self.duration = None
        self.volume = 0.85
        self._base_pos = 0.0
        self._last_pos = 0.0
        self._seek_byte = 0
        self._start_paused = False
        self._playing = False
        self._paused = False
        self._pcm_path = None
        self._pcm_chunks = []
        self._pcm_cum = [0]
        self._pcm_len = 0
        self._pcm_done = False
        self._pcm_overflow = False
        self._pcm_error = False
        self._eq_filter = ""
        self._crossfade_sec = 0
        self._fade_in_pcm = b""
        self._fade_in_off = 0
        self._fade_in_total = 0

    def set_eq(self, bands_5=None, bass_boost=0):
        af = build_ffmpeg_eq_filter(bands_5, bass_boost)
        with self._lock:
            changed = (af != self._eq_filter)
            self._eq_filter = af
            path = self.path
            dur = self.duration
            was_playing = self._playing
            was_paused = self._paused
            pos = self._snapshot_pos_locked() if was_playing else 0.0
        if changed and path and was_playing:
            with self._lock:
                self._clear_cache_locked()
            self.play(path, duration=dur, start_sec=pos, start_paused=was_paused)

    def set_crossfade(self, seconds):
        try:
            s = int(seconds or 0)
        except Exception:
            s = 0
        with self._lock:
            self._crossfade_sec = s if s in (0, 2, 3, 4, 5) else 0

    def crossfade_to(self, next_path, next_dur=None, fade_sec=None):
        """Smoothly blend outgoing audio into next_path over fade_sec seconds."""
        ffmpeg = self._ffmpeg_getter()
        if not ffmpeg or not next_path or not os.path.exists(next_path):
            return self.play(next_path, duration=next_dur)
        with self._lock:
            fs = int(fade_sec if fade_sec is not None else self._crossfade_sec)
            playing = self._playing and not self._paused
            cur_pos = self._snapshot_pos_locked() if playing else 0.0
            cur_path = self.path
        if fs <= 0 or not playing or not cur_path or not os.path.exists(cur_path):
            return self.play(next_path, duration=next_dur)

        # Decode tail of outgoing track and head of incoming track in background, then stream mixed PCM seamlessly
        target_bytes = fs * BYTES_PER_SEC
        with self._lock:
            af = self._eq_filter
        tail_cmd = [ffmpeg, "-v", "error", "-ss", f"{cur_pos:.3f}", "-t", f"{fs:.2f}", "-i", cur_path, "-vn"]
        head_cmd = [ffmpeg, "-v", "error", "-t", f"{fs:.2f}", "-i", next_path, "-vn"]
        if af:
            tail_cmd += ["-af", af]
            head_cmd += ["-af", af]
        tail_cmd += ["-f", "s16le", "-ac", str(CHANNELS), "-ar", str(SAMPLE_RATE), "pipe:1"]
        head_cmd += ["-f", "s16le", "-ac", str(CHANNELS), "-ar", str(SAMPLE_RATE), "pipe:1"]

        def _mix_worker():
            try:
                t_raw = subprocess.run(tail_cmd, capture_output=True, timeout=8, creationflags=NO_WINDOW).stdout or b""
                h_raw = subprocess.run(head_cmd, capture_output=True, timeout=8, creationflags=NO_WINDOW).stdout or b""
                t_arr = array.array("h")
                h_arr = array.array("h")
                t_arr.frombytes(t_raw[: len(t_raw) & ~3])
                h_arr.frombytes(h_raw[: len(h_raw) & ~3])
                n = min(len(t_arr), len(h_arr), target_bytes // 2)
                if n < SAMPLE_RATE:
                    self.play(next_path, duration=next_dur)
                    return
                out = array.array("h", [0]) * n
                denom = float(n)
                for i in range(n):
                    w = i / denom
                    v = int(t_arr[i] * (1.0 - w) + h_arr[i] * w)
                    out[i] = 32767 if v > 32767 else (-32768 if v < -32768 else v)
                mixed = out.tobytes()
                # Push mixed transition and start incoming track at fade_sec offset
                with self._cond:
                    self._fade_in_pcm = mixed
                    self._fade_in_off = 0
                    self._fade_in_total = len(mixed)
                self.play(next_path, duration=next_dur, start_sec=float(n) / (SAMPLE_RATE * CHANNELS), start_paused=False)
            except Exception:
                self.play(next_path, duration=next_dur)

        threading.Thread(target=_mix_worker, daemon=True).start()
        return True

    def available(self):
        return os.name == "nt" and _winmm is not None and bool(self._ffmpeg_getter())

    def is_playing(self):
        with self._lock:
            return self._playing

    def is_paused(self):
        with self._lock:
            return self._paused

    def _apply_volume_locked(self):
        if _winmm and self._handle:
            v16 = max(0, min(0xFFFF, int(round(self.volume * 0xFFFF))))
            _winmm.waveOutSetVolume(self._handle, (v16 << 16) | v16)

    def set_volume(self, vol):
        v = max(0.0, min(1.0, float(vol)))
        with self._lock:
            self.volume = v
            self._apply_volume_locked()

    @staticmethod
    def _kill_proc_async(proc):
        if not proc:
            return
        try:
            proc.kill()
        except Exception:
            pass

    @staticmethod
    def _cleanup_proc(proc):
        if not proc:
            return
        try:
            if proc.poll() is None:
                proc.kill()
            proc.wait(timeout=1.5)
        except Exception:
            pass
        try:
            if proc.stdout:
                proc.stdout.close()
        except Exception:
            pass

    def _clear_cache_locked(self):
        self._pcm_gen += 1
        old_dec = self._dec_proc
        self._dec_proc = None
        self._pcm_path = None
        self._pcm_chunks = []
        self._pcm_cum = [0]
        self._pcm_len = 0
        self._pcm_done = False
        self._pcm_overflow = False
        self._pcm_error = False
        return old_dec

    def _ensure_feeder_locked(self):
        if self._feeder is None or not self._feeder.is_alive():
            self._feeder = threading.Thread(target=self._feeder_loop, daemon=True)
            self._feeder.start()

    def _start_decoder_locked(self, path, ffmpeg):
        self._pcm_gen += 1
        pgen = self._pcm_gen
        old_dec = self._dec_proc
        self._dec_proc = None
        self._pcm_path = path
        self._pcm_chunks = []
        self._pcm_cum = [0]
        self._pcm_len = 0
        self._pcm_done = False
        self._pcm_overflow = False
        self._pcm_error = False
        th = threading.Thread(target=self._decoder_loop, args=(pgen, ffmpeg, path), daemon=True)
        self._dec_thread = th
        th.start()
        return old_dec

    def _decoder_loop(self, pgen, ffmpeg, path):
        proc = None
        try:
            with self._lock:
                af = self._eq_filter
            cmd = [ffmpeg, "-v", "error", "-i", path, "-vn"]
            if af:
                cmd += ["-af", af]
            cmd += ["-f", "s16le", "-ac", str(CHANNELS), "-ar", str(SAMPLE_RATE), "pipe:1"]
            proc = subprocess.Popen(
                cmd,
                stdout=subprocess.PIPE,
                stderr=subprocess.DEVNULL,
                bufsize=DECODE_CHUNK * 2,
                creationflags=NO_WINDOW,
            )
            with self._lock:
                if self._closed or pgen != self._pcm_gen:
                    self._kill_proc_async(proc)
                    return
                self._dec_proc = proc

            while True:
                chunk = proc.stdout.read(DECODE_CHUNK)
                if not chunk:
                    with self._cond:
                        if pgen == self._pcm_gen:
                            self._pcm_done = True
                            self._cond.notify_all()
                    break
                with self._cond:
                    if self._closed or pgen != self._pcm_gen:
                        break
                    # Align chunk length down? Keep exact bytes; feeder handles alignment
                    new_len = self._pcm_len + len(chunk)
                    if new_len > MAX_RAM_PCM:
                        self._pcm_overflow = True
                        self._pcm_chunks = []
                        self._pcm_cum = [0]
                        self._pcm_len = 0
                        self._cond.notify_all()
                        break
                    self._pcm_chunks.append(chunk)
                    self._pcm_len = new_len
                    self._pcm_cum.append(new_len)
                    self._cond.notify_all()
        except Exception:
            with self._cond:
                if pgen == self._pcm_gen:
                    self._pcm_error = True
                    self._cond.notify_all()
        finally:
            self._cleanup_proc(proc)
            with self._lock:
                if self._dec_proc is proc:
                    self._dec_proc = None

    def _open_handle_locked(self):
        if self._handle:
            return True
        if not _winmm:
            return False
        h = wintypes.HANDLE()
        wf = WAVEFORMATEX(
            WAVE_FORMAT_PCM,
            CHANNELS,
            SAMPLE_RATE,
            BYTES_PER_SEC,
            CHANNELS * BYTES_PER_SAMPLE,
            BYTES_PER_SAMPLE * 8,
            0,
        )
        if _winmm.waveOutOpen(ctypes.byref(h), WAVE_MAPPER, ctypes.byref(wf), 0, 0, 0) != 0:
            return False
        self._handle = h
        self._apply_volume_locked()
        return True

    def _drain_slots(self, h, slots):
        for slot in slots:
            if slot[2]:
                try:
                    _winmm.waveOutUnprepareHeader(h, ctypes.byref(slot[1]), ctypes.sizeof(slot[1]))
                except Exception:
                    pass
                slot[2] = False

    def _submit_pcm(self, h, slots, idx, gen, data):
        n = len(data) & ~3
        if n <= 0:
            return idx, True
        slot = slots[idx]
        buf, hdr, in_use = slot
        if in_use:
            while not (hdr.dwFlags & WHDR_DONE):
                with self._lock:
                    if self._closed or gen != self._play_gen:
                        return idx, False
                time.sleep(0.005)
            _winmm.waveOutUnprepareHeader(h, ctypes.byref(hdr), ctypes.sizeof(hdr))
            slot[2] = False

        ctypes.memmove(buf, data, n)
        hdr.lpData = ctypes.cast(buf, ctypes.c_void_p)
        hdr.dwBufferLength = n
        hdr.dwFlags = 0
        hdr.dwLoops = 0
        if _winmm.waveOutPrepareHeader(h, ctypes.byref(hdr), ctypes.sizeof(hdr)) != 0:
            return idx, False
        if _winmm.waveOutWrite(h, ctypes.byref(hdr), ctypes.sizeof(hdr)) != 0:
            _winmm.waveOutUnprepareHeader(h, ctypes.byref(hdr), ctypes.sizeof(hdr))
            return idx, False
        slot[2] = True
        return (idx + 1) % NUM_SLOTS, True

    def _wait_slots_done(self, slots, gen):
        while True:
            with self._lock:
                if self._closed or gen != self._play_gen:
                    return False
            if not any(s[2] and not (s[1].dwFlags & WHDR_DONE) for s in slots):
                return True
            time.sleep(0.015)

    def _read_ram_slice(self, gen, pgen, byte_off):
        """Read up to BUF_SIZE aligned bytes from RAM cache, waiting if decoder is behind."""
        while True:
            with self._cond:
                if self._closed or gen != self._play_gen:
                    return b"", "cancel"
                if pgen != self._pcm_gen or self._pcm_overflow or self._pcm_error:
                    return b"", "overflow"
                if byte_off < self._pcm_len:
                    ci = bisect.bisect_right(self._pcm_cum, byte_off) - 1
                    inner = byte_off - self._pcm_cum[ci]
                    pieces = []
                    need = BUF_SIZE
                    while ci < len(self._pcm_chunks) and need > 0:
                        chunk = self._pcm_chunks[ci]
                        avail = chunk[inner:inner + need] if inner else chunk[:need]
                        if avail:
                            pieces.append(avail)
                            need -= len(avail)
                        ci += 1
                        inner = 0
                    data = b"".join(pieces)
                    return data, "ok"
                if self._pcm_done:
                    return b"", "eof"
                self._cond.wait(timeout=0.05)

    def _feeder_loop(self):
        slots = []
        for _ in range(NUM_SLOTS):
            buf = ctypes.create_string_buffer(BUF_SIZE)
            hdr = WAVEHDR(ctypes.cast(buf, ctypes.c_void_p), 0, 0, 0, 0, 0, None, 0)
            slots.append([buf, hdr, False])

        try:
            while True:
                with self._cond:
                    while not self._closed and not self._cmd_pending:
                        self._cond.wait(timeout=0.2)
                    if self._closed:
                        break
                    self._cmd_pending = False
                    gen = self._play_gen
                    mode = self._mode
                    path = self.path
                    pgen = self._pcm_gen
                    byte_off = self._seek_byte
                    start_sec = self._base_pos
                    start_paused = self._start_paused
                    if not mode or not path or start_paused:
                        h_close = self._handle
                        self._handle = None
                    else:
                        h_close = None
                        if not self._open_handle_locked():
                            self._playing = False
                            self._paused = False
                            continue
                        h = self._handle
                        self._apply_volume_locked()

                if not mode or not path or start_paused:
                    if h_close:
                        try:
                            _winmm.waveOutReset(h_close)
                        except Exception:
                            pass
                        self._drain_slots(h_close, slots)
                        try:
                            _winmm.waveOutClose(h_close)
                        except Exception:
                            pass
                    continue

                try:
                    _winmm.waveOutReset(h)
                except Exception:
                    pass
                self._drain_slots(h, slots)
                _winmm.waveOutRestart(h)

                idx = 0
                ended_naturally = False
                # Play optional pre-mixed crossfade bridge before new track PCM
                with self._lock:
                    bridge = self._fade_in_pcm
                    self._fade_in_pcm = b""
                if bridge:
                    pos_b = 0
                    while pos_b < len(bridge):
                        chunk_b = bridge[pos_b:pos_b + BUF_SIZE]
                        idx, ok = self._submit_pcm(h, slots, idx, gen, chunk_b)
                        if not ok:
                            break
                        pos_b += len(chunk_b)
                if mode == "ram":
                    while True:
                        data, status = self._read_ram_slice(gen, pgen, byte_off)
                        if status == "ok":
                            if len(data) < 4:
                                byte_off += len(data)
                                continue
                            usable = len(data) & ~3
                            idx, ok = self._submit_pcm(h, slots, idx, gen, data[:usable])
                            if not ok:
                                break
                            byte_off += usable
                        elif status == "overflow":
                            # Seamless fallback to streaming from current position
                            with self._lock:
                                if gen == self._play_gen and not self._closed:
                                    self._mode = "stream"
                                    self._base_pos = byte_off / BYTES_PER_SEC
                                    self._last_pos = self._base_pos
                                    self._seek_byte = byte_off
                                    self._start_paused = self._paused
                                    self._cmd_pending = True
                            break
                        elif status == "eof":
                            if self._wait_slots_done(slots, gen):
                                ended_naturally = True
                            break
                        else:
                            break
                else:
                    ffmpeg = self._ffmpeg_getter()
                    if not ffmpeg:
                        with self._lock:
                            if gen == self._play_gen:
                                self._playing = False
                                self._paused = False
                        continue
                    proc = None
                    try:
                        with self._lock:
                            af = self._eq_filter
                        cmd = [ffmpeg, "-v", "error"]
                        if start_sec > 0.01:
                            cmd += ["-ss", f"{start_sec:.3f}"]
                        cmd += ["-i", path, "-vn"]
                        if af:
                            cmd += ["-af", af]
                        cmd += ["-f", "s16le", "-ac", str(CHANNELS), "-ar", str(SAMPLE_RATE), "pipe:1"]
                        proc = subprocess.Popen(
                            cmd,
                            stdout=subprocess.PIPE,
                            stderr=subprocess.DEVNULL,
                            bufsize=BUF_SIZE * 2,
                            creationflags=NO_WINDOW,
                        )
                        with self._lock:
                            if self._closed or gen != self._play_gen:
                                self._kill_proc_async(proc)
                                proc = None
                            else:
                                self._str_proc = proc
                        if proc:
                            while True:
                                with self._lock:
                                    if self._closed or gen != self._play_gen:
                                        break
                                chunk = proc.stdout.read(BUF_SIZE)
                                if not chunk:
                                    if self._wait_slots_done(slots, gen):
                                        ended_naturally = True
                                    break
                                idx, ok = self._submit_pcm(h, slots, idx, gen, chunk)
                                if not ok:
                                    break
                    except Exception:
                        pass
                    finally:
                        self._cleanup_proc(proc)
                        with self._lock:
                            if self._str_proc is proc:
                                self._str_proc = None

                if ended_naturally:
                    try:
                        _winmm.waveOutReset(h)
                    except Exception:
                        pass
                    self._drain_slots(h, slots)
                    fire = False
                    with self._lock:
                        if gen == self._play_gen and not self._closed:
                            self._playing = False
                            self._paused = False
                            if self.duration:
                                self._last_pos = self.duration
                            fire = True
                    if fire and self._on_ended:
                        try:
                            self._on_ended()
                        except Exception:
                            pass
        finally:
            with self._lock:
                h = self._handle
                self._handle = None
            if h:
                try:
                    _winmm.waveOutReset(h)
                except Exception:
                    pass
                self._drain_slots(h, slots)
                try:
                    _winmm.waveOutClose(h)
                except Exception:
                    pass

    def play(self, path, duration=None, start_sec=0.0, start_paused=False):
        ffmpeg = self._ffmpeg_getter()
        if not ffmpeg or not _winmm or not path or not os.path.exists(path):
            return False
        start_sec = max(0.0, float(start_sec or 0.0))
        if duration and duration > 0:
            start_sec = min(start_sec, max(0.0, float(duration) - 0.1))

        old_dec = None
        old_str = None
        h = None
        with self._cond:
            self._play_gen += 1
            old_str = self._str_proc
            self._str_proc = None
            self.path = path
            self.duration = float(duration) if duration else None
            self._base_pos = start_sec
            self._last_pos = start_sec
            self._seek_byte = int(start_sec * BYTES_PER_SEC) & ~3
            self._start_paused = bool(start_paused)
            self._playing = True
            self._paused = bool(start_paused)
            self._cmd_pending = True

            can_reuse_ram = (
                path == self._pcm_path
                and not self._pcm_overflow
                and not self._pcm_error
            )
            if can_reuse_ram:
                self._mode = "ram"
            elif duration is None or float(duration) <= RAM_MAX_SEC:
                self._mode = "ram"
                old_dec = self._start_decoder_locked(path, ffmpeg)
            else:
                self._mode = "stream"
                old_dec = self._clear_cache_locked()

            h = self._handle
            self._ensure_feeder_locked()
            self._cond.notify_all()

        self._kill_proc_async(old_str)
        self._kill_proc_async(old_dec)
        if _winmm and h:
            try:
                _winmm.waveOutReset(h)
            except Exception:
                pass
        return True

    def stop(self):
        with self._cond:
            self._play_gen += 1
            old_str = self._str_proc
            self._str_proc = None
            old_dec = self._clear_cache_locked()
            self._mode = None
            self._playing = False
            self._paused = False
            self._base_pos = 0.0
            self._last_pos = 0.0
            self._seek_byte = 0
            self._cmd_pending = True
            h = self._handle
            self._cond.notify_all()

        self._kill_proc_async(old_str)
        self._kill_proc_async(old_dec)
        if _winmm and h:
            try:
                _winmm.waveOutReset(h)
            except Exception:
                pass

    def close(self):
        self.stop()
        with self._cond:
            self._closed = True
            feeder = self._feeder
            dec_th = self._dec_thread
            self._cond.notify_all()
        if feeder and feeder.is_alive() and feeder is not threading.current_thread():
            feeder.join(timeout=2.0)
        if dec_th and dec_th.is_alive() and dec_th is not threading.current_thread():
            dec_th.join(timeout=2.0)

    def _snapshot_pos_locked(self):
        if self._playing and not self._paused and not self._cmd_pending and _winmm and self._handle:
            mm = MMTIME(TIME_BYTES, 0)
            rc = _winmm.waveOutGetPosition(self._handle, ctypes.byref(mm), ctypes.sizeof(mm))
            if rc == 0 and mm.wType == TIME_BYTES:
                pos = self._base_pos + mm.cb / BYTES_PER_SEC
                if self.duration and pos > self.duration:
                    pos = self.duration
                self._last_pos = pos
        return self._last_pos

    def pause(self):
        h = None
        old_str = None
        with self._cond:
            if not self._playing or self._paused:
                return
            pos = self._snapshot_pos_locked()
            self._paused = True
            self._start_paused = True
            self._base_pos = pos
            self._last_pos = pos
            self._seek_byte = int(pos * BYTES_PER_SEC) & ~3
            self._play_gen += 1
            old_str = self._str_proc
            self._str_proc = None
            self._cmd_pending = True
            h = self._handle
            self._cond.notify_all()
        self._kill_proc_async(old_str)
        if _winmm and h:
            try:
                _winmm.waveOutReset(h)
            except Exception:
                pass

    def resume(self):
        with self._cond:
            if not self._playing or not self._paused:
                return
            pos = self._last_pos
            self._paused = False
            self._start_paused = False
            self._base_pos = pos
            self._seek_byte = int(pos * BYTES_PER_SEC) & ~3
            self._play_gen += 1
            self._cmd_pending = True
            self._ensure_feeder_locked()
            self._cond.notify_all()

    def toggle_pause(self):
        with self._lock:
            if not self._playing:
                return self._paused
            currently_paused = self._paused
        if currently_paused:
            self.resume()
            return False
        self.pause()
        return True

    def seek(self, sec):
        with self._lock:
            if not self.path:
                return
            path = self.path
            dur = self.duration
            was_paused = self._paused
        target = max(0.0, float(sec))
        if dur:
            target = min(target, max(0.0, dur - 0.1))
        self.play(path, duration=dur, start_sec=target, start_paused=was_paused)

    def get_position(self):
        with self._lock:
            if not self._playing or self._paused:
                return self._last_pos
            if self._cmd_pending or not _winmm or not self._handle:
                return self._base_pos
            return self._snapshot_pos_locked()


# ---------------------------------------------------------------- MediaServer
def _find_chromium_app_browser():
    cands = [
        r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
        shutil.which("msedge"),
        r"C:\Program Files\Google\Chrome\Application\chrome.exe",
        r"C:\Program Files (x86)\Google\Chrome\Application\chrome.exe",
        shutil.which("chrome"),
        r"C:\Program Files\BraveSoftware\Brave-Browser\Application\brave.exe",
        shutil.which("brave"),
    ]
    for c in cands:
        if c and os.path.exists(c):
            return c
    return None


def _focus_player_window():
    if os.name != "nt":
        return
    try:
        user32 = ctypes.windll.user32
        found = []

        @ctypes.WINFUNCTYPE(wintypes.BOOL, wintypes.HWND, wintypes.LPARAM)
        def cb(h, _):
            buf = ctypes.create_unicode_buffer(256)
            user32.GetWindowTextW(h, buf, 256)
            if PLAYER_TITLE in buf.value and user32.IsWindowVisible(h):
                found.append(h)
            return True

        user32.EnumWindows(cb, 0)
        if found:
            user32.ShowWindow(found[0], 9)
            user32.SetForegroundWindow(found[0])
    except Exception:
        pass


def _parse_range(range_header, total):
    if not range_header or not range_header.startswith("bytes="):
        return None
    spec = range_header[6:].split(",", 1)[0].strip()
    m = re.match(r"^(\d*)-(\d*)$", spec)
    if not m:
        return "invalid"
    start_s, end_s = m.groups()
    if not start_s and not end_s:
        return "invalid"
    if not start_s:
        suffix = int(end_s)
        if suffix <= 0 or total == 0:
            return "invalid"
        start = max(0, total - suffix)
        end = total - 1
    else:
        start = int(start_s)
        end = int(end_s) if end_s else total - 1
        if start >= total or start < 0:
            return "invalid"
        end = min(end, total - 1)
        if end < start:
            return "invalid"
    return start, end


def _build_player_html(token, initial_id, theme=None, resume_enabled=True):
    pal = theme or {}
    bg = pal.get("bg", "#141418")
    card = pal.get("card", "#1e1e24")
    card2 = pal.get("card2", "#2a2a32")
    hover = pal.get("hover", "#3a3a44")
    accent = pal.get("accent", "#e5383b")
    accent_h = pal.get("accent_hover", "#b81d24")
    text_c = pal.get("text", "#f1f1f5")
    muted = pal.get("muted", "#8b8b99")
    border = pal.get("border", "#2e2e38")
    is_light = pal.get("mode") == "light"
    main_bg = bg if is_light else "#0d0d10"
    topbar_bg = "rgba(255,255,255,0.92)" if is_light else "rgba(20,20,24,0.92)"
    audio_bg = f"radial-gradient(circle at 50% 40%, {card2} 0%, {bg} 70%)"
    audio_bg_filter = "blur(42px) opacity(0.22)" if is_light else "blur(42px) brightness(0.32)"
    audio_meta = muted if is_light else "#b9b9c7"
    err_bg = "rgba(243,244,248,0.94)" if is_light else "rgba(16,16,20,0.92)"
    err_p = text_c if is_light else "#d8d8e4"
    pl_active = card2 if is_light else "#2c1d22"
    scroll_thumb = border if is_light else "#383844"
    strings = {
        "playlist": t("player_playlist"),
        "autonext": t("player_autonext"),
        "speed": t("player_speed"),
        "subs": t("player_subs"),
        "ext": t("player_ext"),
        "folder": t("player_folder"),
        "err": t("player_err"),
        "search": t("player_search"),
        "prev": t("player_prev"),
        "next": t("player_next"),
        "video": t("lib_video"),
        "audio": t("lib_audio"),
        "lyrics": t("lyrics_btn"),
        "lyricsLoading": t("lyrics_loading"),
        "lyricsNone": t("lyrics_not_found"),
        "eq": t("eq_title"),
        "sleep": t("sleep_timer"),
        "sleepOff": t("sleep_off"),
        "shuffle": t("shuffle_tip"),
    }
    cfg = json.dumps({"token": token, "initialId": initial_id, "resume": bool(resume_enabled), "s": strings}, ensure_ascii=False)
    return f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>{PLAYER_TITLE}</title>
<link rel="icon" href="/icon.png?token={token}">
<style>
:root {{
  --bg:{bg}; --card:{card}; --card2:{card2}; --hover:{hover}; --accent:{accent};
  --accent-hover:{accent_h}; --text:{text_c}; --muted:{muted}; --border:{border};
}}
* {{ box-sizing:border-box; margin:0; padding:0; }}
html, body {{ height:100%; background:var(--bg); color:var(--text); font-family:"Segoe UI",system-ui,sans-serif; overflow:hidden; }}
#app {{ display:flex; height:100vh; width:100vw; }}
#main {{ flex:1; min-width:0; display:flex; flex-direction:column; position:relative; background:{main_bg}; }}
#topbar {{
  display:flex; align-items:center; justify-content:space-between; gap:12px;
  padding:10px 16px; background:{topbar_bg}; border-bottom:1px solid var(--border);
  z-index:5;
}}
#nowTitle {{ font-size:14px; font-weight:600; white-space:nowrap; overflow:hidden; text-overflow:ellipsis; }}
#nowMeta {{ font-size:12px; color:var(--muted); white-space:nowrap; overflow:hidden; text-overflow:ellipsis; }}
.top-actions {{ display:flex; gap:8px; flex-shrink:0; }}
.btn {{
  background:var(--card2); color:var(--text); border:0; border-radius:8px;
  padding:6px 10px; font-size:12px; cursor:pointer; display:inline-flex; align-items:center; gap:6px;
  transition:background .15s;
}}
.btn:hover {{ background:var(--hover); }}
.btn.active {{ background:var(--accent); color:#fff; }}
.btn.icon {{ padding:6px 9px; font-size:14px; }}
#stage {{ flex:1; min-height:0; position:relative; display:flex; align-items:center; justify-content:center; overflow:hidden; background:#000; }}
video {{ width:100%; height:100%; object-fit:contain; outline:none; background:#000; }}
video.hidden {{ display:none; }}
#audioStage {{
  position:absolute; inset:0; display:none; align-items:center; justify-content:center;
  flex-direction:column; gap:18px; padding:28px; text-align:center; overflow:hidden;
  background:{audio_bg};
}}
#audioStage.show {{ display:flex; }}
#audioBg {{
  position:absolute; inset:-40px; background-size:cover; background-position:center;
  filter:{audio_bg_filter}; transform:scale(1.1); z-index:0;
}}
#audioCard {{ position:relative; z-index:1; display:flex; flex-direction:column; align-items:center; gap:14px; max-width:520px; }}
#audioCover {{
  width:250px; height:250px; border-radius:18px; object-fit:cover;
  background:var(--card2); box-shadow:0 18px 50px rgba(0,0,0,0.6);
  display:flex; align-items:center; justify-content:center; font-size:74px; color:var(--muted);
}}
#audioCover img {{ width:100%; height:100%; object-fit:cover; border-radius:18px; }}
#audioTitle {{ font-size:22px; font-weight:700; line-height:1.25; }}
#audioMeta {{ font-size:14px; color:{audio_meta}; }}
#errBox {{
  position:absolute; inset:0; display:none; align-items:center; justify-content:center;
  flex-direction:column; gap:14px; padding:24px; background:{err_bg}; z-index:6; text-align:center;
}}
#errBox.show {{ display:flex; }}
#errBox p {{ max-width:440px; color:{err_p}; font-size:14px; line-height:1.45; }}
#controls {{
  background:var(--card); border-top:1px solid var(--border); padding:8px 14px 10px;
  display:flex; flex-direction:column; gap:8px; z-index:5;
}}
#seekRow {{ display:flex; align-items:center; gap:10px; }}
.time {{ font-size:11px; color:var(--muted); min-width:42px; text-align:center; font-variant-numeric:tabular-nums; }}
input[type=range] {{
  -webkit-appearance:none; appearance:none; background:var(--card2); height:5px; border-radius:4px; cursor:pointer;
}}
input[type=range]::-webkit-slider-thumb {{
  -webkit-appearance:none; width:13px; height:13px; border-radius:50%; background:var(--accent); border:0;
}}
#seek {{ flex:1; }}
#vol {{ width:86px; }}
#ctrlRow {{ display:flex; align-items:center; justify-content:space-between; gap:10px; flex-wrap:wrap; }}
.group {{ display:flex; align-items:center; gap:6px; }}
select.btn {{ padding:5px 8px; outline:none; }}
#sidebar {{
  width:310px; flex-shrink:0; background:var(--card); border-left:1px solid var(--border);
  display:flex; flex-direction:column; transition:width .18s;
}}
#sidebar.hidden {{ display:none; }}
#sideHead {{ padding:12px; border-bottom:1px solid var(--border); display:flex; flex-direction:column; gap:8px; }}
#sideTitle {{ font-size:13px; font-weight:700; display:flex; justify-content:space-between; color:var(--text); }}
#sideSearch {{
  width:100%; background:var(--card2); border:0; border-radius:8px; padding:7px 10px;
  color:var(--text); font-size:12px; outline:none;
}}
#list {{ flex:1; overflow-y:auto; padding:8px; display:flex; flex-direction:column; gap:6px; }}
.pl-item {{
  display:flex; gap:9px; padding:7px; border-radius:10px; cursor:pointer; align-items:center;
  border:1px solid transparent; transition:background .12s;
}}
.pl-item:hover {{ background:var(--card2); }}
.pl-item.active {{ background:{pl_active}; border-color:var(--accent); }}
.pl-thumb {{
  width:72px; height:40px; border-radius:6px; background:var(--card2); flex-shrink:0;
  overflow:hidden; display:flex; align-items:center; justify-content:center; color:var(--muted); font-size:16px;
}}
.pl-thumb img {{ width:100%; height:100%; object-fit:cover; }}
.pl-info {{ min-width:0; flex:1; }}
.pl-name {{ font-size:12px; font-weight:600; white-space:nowrap; overflow:hidden; text-overflow:ellipsis; }}
.pl-sub {{ font-size:11px; color:var(--muted); margin-top:2px; white-space:nowrap; overflow:hidden; text-overflow:ellipsis; }}
::-webkit-scrollbar {{ width:8px; }}
::-webkit-scrollbar-track {{ background:transparent; }}
::-webkit-scrollbar-thumb {{ background:{scroll_thumb}; border-radius:4px; }}
#main:fullscreen #stage, #main:-webkit-full-screen #stage {{ position:absolute; inset:0; }}
#main:fullscreen #topbar, #main:-webkit-full-screen #topbar {{
  position:absolute; top:0; left:0; right:0;
  background:linear-gradient(to bottom, rgba(12,12,16,0.88) 0%, rgba(12,12,16,0.45) 70%, transparent 100%);
  border-bottom:0; padding:14px 20px 26px; transition:opacity .25s ease;
}}
#main:fullscreen #controls, #main:-webkit-full-screen #controls {{
  position:absolute; bottom:0; left:0; right:0;
  background:linear-gradient(to top, rgba(12,12,16,0.92) 0%, rgba(12,12,16,0.55) 72%, transparent 100%);
  border-top:0; padding:24px 20px 14px; transition:opacity .25s ease;
}}
#main:fullscreen #btnSide, #main:-webkit-full-screen #btnSide {{ display:none; }}
#lyricsPanel {{
  position:absolute; inset:16px 24px; display:none; flex-direction:column; gap:8px;
  overflow-y:auto; text-align:center; padding:32px 16px; border-radius:14px;
  background:rgba(12,12,18,0.82); backdrop-filter:blur(10px); z-index:4; color:#f1f1f5;
}}
#lyricsPanel.show {{ display:flex; }}
.lyr-line {{ font-size:16px; color:#9a9aae; transition:all .2s; padding:3px 6px; }}
.lyr-line.active {{ font-size:21px; font-weight:700; color:#fff; }}
#eqPop {{
  position:absolute; right:16px; bottom:72px; width:270px; display:none; flex-direction:column;
  gap:8px; padding:12px 14px; border-radius:12px; background:var(--card); border:1px solid var(--border);
  box-shadow:0 12px 32px rgba(0,0,0,0.45); z-index:8;
}}
#eqPop.show {{ display:flex; }}
.eq-row {{ display:flex; align-items:center; justify-content:space-between; gap:8px; font-size:11px; color:var(--muted); }}
.eq-row input[type=range] {{ flex:1; }}
#main.fs-idle #topbar, #main.fs-idle #controls {{ opacity:0; pointer-events:none; }}
#main.fs-idle, #main.fs-idle video {{ cursor:none; }}
</style>
</head>
<body>
<div id="app">
  <div id="main">
    <div id="topbar">
      <div style="min-width:0">
        <div id="nowTitle">{PLAYER_TITLE}</div>
        <div id="nowMeta"></div>
      </div>
      <div class="top-actions">
        <button class="btn" id="btnFolder"></button>
        <button class="btn" id="btnExt"></button>
        <button class="btn active" id="btnSide"></button>
      </div>
    </div>
    <div id="stage">
      <video id="v" playsinline crossorigin="anonymous"></video>
      <div id="audioStage">
        <div id="audioBg"></div>
        <div id="audioCard">
          <div id="audioCover">♪</div>
          <div id="audioTitle"></div>
          <div id="audioMeta"></div>
        </div>
      </div>
      <div id="lyricsPanel"></div>
      <div id="eqPop">
        <div style="font-size:12px;font-weight:700;display:flex;justify-content:space-between">
          <span id="eqTitle">EQ</span>
          <button class="btn" id="eqReset" style="padding:2px 7px;font-size:10px">Flat</button>
        </div>
        <div class="eq-row"><span>60Hz</span><input type="range" min="-12" max="12" step="1" value="0" data-eq="0"></div>
        <div class="eq-row"><span>230Hz</span><input type="range" min="-12" max="12" step="1" value="0" data-eq="1"></div>
        <div class="eq-row"><span>910Hz</span><input type="range" min="-12" max="12" step="1" value="0" data-eq="2"></div>
        <div class="eq-row"><span>3.6kHz</span><input type="range" min="-12" max="12" step="1" value="0" data-eq="3"></div>
        <div class="eq-row"><span>14kHz</span><input type="range" min="-12" max="12" step="1" value="0" data-eq="4"></div>
      </div>
      <div id="errBox">
        <p id="errText"></p>
        <button class="btn active" id="errExt"></button>
      </div>
    </div>
    <div id="controls">
      <div id="seekRow">
        <span class="time" id="tCur">0:00</span>
        <input id="seek" type="range" min="0" max="1000" value="0">
        <span class="time" id="tDur">0:00</span>
      </div>
      <div id="ctrlRow">
        <div class="group">
          <button class="btn icon" id="btnPrev">⏮</button>
          <button class="btn active icon" id="btnPlay" style="min-width:38px">▶</button>
          <button class="btn icon" id="btnNext">⏭</button>
          <button class="btn icon" id="btnShuf" title="Shuffle">🔀</button>
          <button class="btn icon" id="btnRep" title="Repeat">🔁</button>
          <button class="btn icon" id="btnMute">🔊</button>
          <input id="vol" type="range" min="0" max="1" step="0.02" value="0.9">
        </div>
        <div class="group">
          <select class="btn" id="selSleep" title="Sleep">
            <option value="0">🌙 Off</option>
            <option value="15">🌙 15m</option>
            <option value="30">🌙 30m</option>
            <option value="60">🌙 60m</option>
          </select>
          <button class="btn icon" id="btnLyr" title="Lyrics">🎤</button>
          <button class="btn icon" id="btnEq" title="EQ">🎛</button>
          <select class="btn" id="selSpeed">
            <option value="0.5">0.5x</option>
            <option value="0.75">0.75x</option>
            <option value="1" selected>1x</option>
            <option value="1.25">1.25x</option>
            <option value="1.5">1.5x</option>
            <option value="2">2x</option>
          </select>
          <button class="btn" id="btnSubs" style="display:none">CC</button>
          <button class="btn" id="btnAuto"></button>
          <button class="btn icon" id="btnPip" title="PiP">⧉</button>
          <button class="btn icon" id="btnFs" title="Fullscreen">⛶</button>
        </div>
      </div>
    </div>
  </div>
  <aside id="sidebar">
    <div id="sideHead">
      <div id="sideTitle"><span id="sideLabel"></span><span id="sideCount" style="color:var(--muted)">0</span></div>
      <input id="sideSearch" type="text">
    </div>
    <div id="list"></div>
  </aside>
</div>
<script>
const CFG = {cfg};
const T = encodeURIComponent(CFG.token);
const S = CFG.s;
const mainEl = document.getElementById('main');
const topbar = document.getElementById('topbar');
const controls = document.getElementById('controls');
const v = document.getElementById('v');
const seek = document.getElementById('seek');
const vol = document.getElementById('vol');
const tCur = document.getElementById('tCur');
const tDur = document.getElementById('tDur');
const btnPlay = document.getElementById('btnPlay');
const btnMute = document.getElementById('btnMute');
const btnSubs = document.getElementById('btnSubs');
const btnAuto = document.getElementById('btnAuto');
const btnSide = document.getElementById('btnSide');
const btnPip = document.getElementById('btnPip');
const sidebar = document.getElementById('sidebar');
const listEl = document.getElementById('list');
const sideSearch = document.getElementById('sideSearch');
const audioStage = document.getElementById('audioStage');
const audioBg = document.getElementById('audioBg');
const audioCover = document.getElementById('audioCover');
const errBox = document.getElementById('errBox');
const errText = document.getElementById('errText');

document.getElementById('btnFolder').textContent = '📂 ' + S.folder;
document.getElementById('btnExt').textContent = '↗ ' + S.ext;
document.getElementById('btnSide').textContent = '☰ ' + S.playlist;
document.getElementById('btnAuto').textContent = S.autonext;
document.getElementById('errText').textContent = S.err;
document.getElementById('errExt').textContent = '↗ ' + S.ext;
document.getElementById('sideLabel').textContent = S.playlist;
document.getElementById('sideSearch').placeholder = S.search;
document.getElementById('btnPrev').title = S.prev;
document.getElementById('btnNext').title = S.next;
document.getElementById('selSpeed').title = S.speed;
document.getElementById('btnSubs').title = S.subs;

let items = [];
let curId = null;
let remuxTried = false;
let autoNext = true;
let subsOn = false;
let seeking = false;
let shuffleOn = false;
let repeatMode = 'off';
let sleepEndMs = 0;
let lyricLines = [];
let lyrOpen = false;
let audioCtx = null;
let eqFilters = [];
const lyricsPanel = document.getElementById('lyricsPanel');
const eqPop = document.getElementById('eqPop');
const btnLyr = document.getElementById('btnLyr');
const btnEq = document.getElementById('btnEq');
const btnShuf = document.getElementById('btnShuf');
const btnRep = document.getElementById('btnRep');
document.getElementById('eqTitle').textContent = S.eq || 'EQ';
btnShuf.title = S.shuffle || 'Shuffle';
btnLyr.title = S.lyrics || 'Lyrics';
btnEq.title = S.eq || 'EQ';

function ensureWebEq() {{
  if (audioCtx) return;
  try {{
    const AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return;
    audioCtx = new AC();
    const src = audioCtx.createMediaElementSource(v);
    const freqs = [60, 230, 910, 3600, 14000];
    let prev = src;
    eqFilters = freqs.map(f => {{
      const flt = audioCtx.createBiquadFilter();
      flt.type = 'peaking';
      flt.frequency.value = f;
      flt.Q.value = 1.2;
      flt.gain.value = 0;
      prev.connect(flt);
      prev = flt;
      return flt;
    }});
    prev.connect(audioCtx.destination);
  }} catch {{}}
}}

async function loadLyricsFor(id) {{
  lyricLines = [];
  if (!lyrOpen || !id) return;
  lyricsPanel.innerHTML = `<div class="lyr-line">${{esc(S.lyricsLoading || '…')}}</div>`;
  try {{
    const r = await fetch(`/api/lyrics/${{id}}?token=${{T}}`);
    if (!r.ok) throw new Error();
    const d = await r.json();
    if (d.lines && d.lines.length) {{
      lyricLines = d.lines;
      lyricsPanel.innerHTML = d.lines.map((l, i) => `<div class="lyr-line" data-li="${{i}}">${{esc(l.text || '♪')}}</div>`).join('');
    }} else if (d.plain) {{
      lyricsPanel.innerHTML = d.plain.split('\\n').map(l => `<div class="lyr-line">${{esc(l)}}</div>`).join('');
    }} else {{
      lyricsPanel.innerHTML = `<div class="lyr-line">${{esc(S.lyricsNone || 'No lyrics')}}</div>`;
    }}
  }} catch {{
    lyricsPanel.innerHTML = `<div class="lyr-line">${{esc(S.lyricsNone || 'No lyrics')}}</div>`;
  }}
}}

function syncLyrics(curSec) {{
  if (!lyrOpen || !lyricLines.length) return;
  let activeIdx = -1;
  for (let i = 0; i < lyricLines.length; i++) {{
    if (lyricLines[i].time <= curSec + 0.15) activeIdx = i;
    else break;
  }}
  const els = lyricsPanel.querySelectorAll('.lyr-line');
  els.forEach((el, idx) => {{
    const on = idx === activeIdx;
    if (el.classList.contains('active') !== on) {{
      el.classList.toggle('active', on);
      if (on) el.scrollIntoView({{ block: 'center', behavior: 'smooth' }});
    }}
  }});
}}
let lastKnownDur = 0;
let fsTimer = null;
let overUi = false;
let lastMX = -1, lastMY = -1;
let clickTimer = null;

function wakeFs() {{
  mainEl.classList.remove('fs-idle');
  if (fsTimer) {{ clearTimeout(fsTimer); fsTimer = null; }}
  if (document.fullscreenElement && !v.paused && !overUi) {{
    fsTimer = setTimeout(() => mainEl.classList.add('fs-idle'), 2200);
  }}
}}
topbar.addEventListener('mouseenter', () => {{ overUi = true; wakeFs(); }});
topbar.addEventListener('mouseleave', () => {{ overUi = false; wakeFs(); }});
controls.addEventListener('mouseenter', () => {{ overUi = true; wakeFs(); }});
controls.addEventListener('mouseleave', () => {{ overUi = false; wakeFs(); }});
mainEl.addEventListener('mousemove', e => {{
  if (e.clientX !== lastMX || e.clientY !== lastMY) {{
    lastMX = e.clientX; lastMY = e.clientY;
    wakeFs();
  }}
}});
['mousedown', 'keydown', 'touchstart'].forEach(ev => mainEl.addEventListener(ev, wakeFs, {{ passive: true }}));
document.addEventListener('fullscreenchange', () => {{
  if (fsTimer) {{ clearTimeout(fsTimer); fsTimer = null; }}
  mainEl.classList.remove('fs-idle');
  if (document.fullscreenElement) wakeFs();
}});

btnAuto.classList.toggle('active', autoNext);

function esc(s) {{
  return String(s || '').replace(/[&<>"']/g, c => ({{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}}[c]));
}}
function fmtTime(sec) {{
  if (!isFinite(sec) || sec < 0) return '0:00';
  sec = Math.floor(sec);
  const h = Math.floor(sec / 3600), m = Math.floor((sec % 3600) / 60), s = sec % 60;
  return h ? `${{h}}:${{String(m).padStart(2,'0')}}:${{String(s).padStart(2,'0')}}` : `${{m}}:${{String(s).padStart(2,'0')}}`;
}}
function fmtSize(n) {{
  if (!n) return '';
  const u = ['B','KB','MB','GB'];
  let i = 0;
  while (n >= 1024 && i < u.length - 1) {{ n /= 1024; i++; }}
  return (i < 2 ? n.toFixed(0) : n.toFixed(1)) + ' ' + u[i];
}}
function curItem() {{ return items.find(x => x.id === curId) || null; }}
function curIndex() {{ return items.findIndex(x => x.id === curId); }}

async function loadItems() {{
  try {{
    const r = await fetch(`/api/items?token=${{T}}`);
    if (r.ok) items = await r.json();
  }} catch {{}}
  renderList();
}}

function renderList() {{
  const q = sideSearch.value.trim().toLowerCase();
  const filtered = q ? items.filter(x => `${{x.title}} ${{x.channel}} ${{x.ext}}`.toLowerCase().includes(q)) : items;
  document.getElementById('sideCount').textContent = filtered.length;
  listEl.innerHTML = filtered.map(it => {{
    const active = it.id === curId ? ' active' : '';
    const icon = it.kind === 'audio' ? '♪' : '▶';
    const thumb = it.has_thumb ? `<img src="/thumb/${{it.id}}?token=${{T}}" alt="">` : icon;
    const parts = [it.ext, it.duration ? fmtTime(it.duration) : '', it.resolution || ''].filter(Boolean);
    return `<div class="pl-item${{active}}" data-id="${{esc(it.id)}}">
      <div class="pl-thumb">${{thumb}}</div>
      <div class="pl-info">
        <div class="pl-name">${{esc(it.title)}}</div>
        <div class="pl-sub">${{esc(parts.join(' · '))}}</div>
      </div>
    </div>`;
  }}).join('');
  listEl.querySelectorAll('.pl-item').forEach(el => {{
    el.addEventListener('click', () => playId(el.dataset.id));
  }});
}}

function updateMediaSession(it) {{
  if (!('mediaSession' in navigator) || !it) return;
  try {{
    navigator.mediaSession.metadata = new MediaMetadata({{
      title: it.title || '',
      artist: it.channel || '',
      artwork: it.has_thumb ? [{{ src: `/thumb/${{it.id}}?token=${{T}}`, sizes: '224x126', type: 'image/jpeg' }}] : []
    }});
    navigator.mediaSession.setActionHandler('pause', () => v.pause());
    navigator.mediaSession.setActionHandler('previoustrack', () => step(-1));
    navigator.mediaSession.setActionHandler('nexttrack', () => step(1));
  }} catch {{}}
}}

function clearTracks() {{
  v.querySelectorAll('track').forEach(tr => tr.remove());
  btnSubs.style.display = 'none';
  btnSubs.classList.remove('active');
  subsOn = false;
}}

async function checkSubs(id) {{
  try {{
    const r = await fetch(`/subs/${{id}}?token=${{T}}`);
    if (r.ok && curId === id) {{
      const tr = document.createElement('track');
      tr.kind = 'subtitles';
      tr.label = S.subs;
      tr.src = `/subs/${{id}}?token=${{T}}`;
      tr.default = false;
      v.appendChild(tr);
      btnSubs.style.display = '';
    }}
  }} catch {{}}
}}

function playId(id, useRemux = false) {{
  const it = items.find(x => x.id === id);
  if (!it) return;
  curId = id;
  remuxTried = useRemux;
  lastKnownDur = it.duration || 0;
  errBox.classList.remove('show');
  clearTracks();

  const metaParts = [it.channel, it.ext, it.resolution, fmtSize(it.size)].filter(Boolean);
  document.getElementById('nowTitle').textContent = it.title || '{PLAYER_TITLE}';
  document.getElementById('nowMeta').textContent = metaParts.join(' · ');
  tDur.textContent = fmtTime(lastKnownDur);
  tCur.textContent = '0:00';
  seek.value = 0;

  if (it.kind === 'audio') {{
    v.classList.add('hidden');
    audioStage.classList.add('show');
    btnPip.style.display = 'none';
    document.getElementById('audioTitle').textContent = it.title || '';
    document.getElementById('audioMeta').textContent = metaParts.join(' · ');
    if (it.has_thumb) {{
      const src = `/thumb/${{it.id}}?token=${{T}}`;
      audioCover.innerHTML = `<img src="${{src}}" alt="">`;
      audioBg.style.backgroundImage = `url('${{src}}')`;
    }} else {{
      audioCover.textContent = '♪';
      audioBg.style.backgroundImage = 'none';
    }}
  }} else {{
    v.classList.remove('hidden');
    audioStage.classList.remove('show');
    btnPip.style.display = '';
    checkSubs(id);
  }}

  const src = useRemux ? `/stream/${{id}}?token=${{T}}&remux=1` : `/media/${{id}}?token=${{T}}`;
  const resumePos = (CFG.resume && !useRemux && it.last_pos && it.last_pos > 5) ? Number(it.last_pos) : 0;
  v.src = src;
  if (resumePos > 0) {{
    const applyResume = () => {{
      const d = isFinite(v.duration) && v.duration > 0 ? v.duration : lastKnownDur;
      if (d >= 60 && resumePos < d - 10) {{
        try {{ v.currentTime = resumePos; }} catch {{}}
      }}
      v.removeEventListener('loadedmetadata', applyResume);
    }};
    v.addEventListener('loadedmetadata', applyResume);
  }}
  v.playbackRate = parseFloat(document.getElementById('selSpeed').value) || 1;
  v.play().catch(() => {{}});
  fetch(`/api/playing?token=${{T}}`, {{ method: 'POST' }}).catch(() => {{}});
  updateMediaSession(it);
  loadLyricsFor(id);
  renderList();
  const active = listEl.querySelector('.pl-item.active');
  if (active) active.scrollIntoView({{ block: 'nearest' }});
}}

let lastReportTs = 0;
function reportProgress(pos, dur, force = false) {{
  if (!curId) return;
  const now = Date.now();
  if (!force && now - lastReportTs < 5000) return;
  lastReportTs = now;
  fetch(`/api/progress?token=${{T}}`, {{
    method: 'POST',
    headers: {{ 'Content-Type': 'application/json' }},
    body: JSON.stringify({{ id: curId, pos: pos || 0, dur: dur || lastKnownDur || 0 }})
  }}).catch(() => {{}});
}}

function step(delta) {{
  if (!items.length) return;
  const i = curIndex();
  if (shuffleOn && items.length > 1) {{
    let next = i;
    while (next === i) next = Math.floor(Math.random() * items.length);
    playId(items[next].id);
    return;
  }}
  const next = i < 0 ? 0 : (i + delta + items.length) % items.length;
  playId(items[next].id);
}}

v.addEventListener('play', () => {{ btnPlay.textContent = '⏸'; if (audioCtx && audioCtx.state === 'suspended') audioCtx.resume().catch(() => {{}}); fetch(`/api/playing?token=${{T}}`, {{ method: 'POST' }}).catch(() => {{}}); wakeFs(); }});
v.addEventListener('pause', () => {{ btnPlay.textContent = '▶'; reportProgress(v.currentTime, v.duration, true); if (fsTimer) {{ clearTimeout(fsTimer); fsTimer = null; }} mainEl.classList.remove('fs-idle'); }});
v.addEventListener('ended', () => {{
  reportProgress(0, v.duration, true);
  if (repeatMode === 'one') {{ v.currentTime = 0; v.play().catch(() => {{}}); return; }}
  if (autoNext && (items.length > 1 || repeatMode === 'all')) step(1);
}});
v.addEventListener('timeupdate', () => {{
  const dur = isFinite(v.duration) && v.duration > 0 ? v.duration : lastKnownDur;
  tCur.textContent = fmtTime(v.currentTime);
  if (sleepEndMs && Date.now() >= sleepEndMs) {{
    sleepEndMs = 0;
    document.getElementById('selSleep').value = '0';
    v.pause();
  }}
  if (dur > 0) {{
    tDur.textContent = fmtTime(dur);
    if (!seeking) seek.value = Math.min(1000, Math.round((v.currentTime / dur) * 1000));
    if (!v.paused) reportProgress(v.currentTime, dur, false);
  }}
  syncLyrics(v.currentTime);
}});
v.addEventListener('error', () => {{
  if (!curId) return;
  const it = curItem();
  if (it && it.kind === 'video' && !remuxTried) {{
    playId(curId, true);
  }} else {{
    errBox.classList.add('show');
  }}
}});

btnPlay.addEventListener('click', () => v.paused ? v.play() : v.pause());
document.getElementById('btnPrev').addEventListener('click', () => step(-1));
document.getElementById('btnNext').addEventListener('click', () => step(1));
btnMute.addEventListener('click', () => {{
  v.muted = !v.muted;
  btnMute.textContent = v.muted || v.volume === 0 ? '🔇' : '🔊';
}});
vol.addEventListener('input', () => {{
  v.volume = parseFloat(vol.value);
  v.muted = v.volume === 0;
  btnMute.textContent = v.muted ? '🔇' : '🔊';
}});
seek.addEventListener('input', () => {{
  seeking = true;
  const dur = isFinite(v.duration) && v.duration > 0 ? v.duration : lastKnownDur;
  if (dur > 0) tCur.textContent = fmtTime((seek.value / 1000) * dur);
}});
seek.addEventListener('change', () => {{
  const dur = isFinite(v.duration) && v.duration > 0 ? v.duration : lastKnownDur;
  if (dur > 0) v.currentTime = (seek.value / 1000) * dur;
  seeking = false;
}});
document.getElementById('selSpeed').addEventListener('change', e => {{ v.playbackRate = parseFloat(e.target.value) || 1; }});
btnSubs.addEventListener('click', () => {{
  subsOn = !subsOn;
  for (let i = 0; i < v.textTracks.length; i++) v.textTracks[i].mode = subsOn ? 'showing' : 'hidden';
  btnSubs.classList.toggle('active', subsOn);
}});
btnAuto.addEventListener('click', () => {{ autoNext = !autoNext; btnAuto.classList.toggle('active', autoNext); }});
btnShuf.addEventListener('click', () => {{ shuffleOn = !shuffleOn; btnShuf.classList.toggle('active', shuffleOn); }});
btnRep.addEventListener('click', () => {{
  repeatMode = repeatMode === 'off' ? 'all' : (repeatMode === 'all' ? 'one' : 'off');
  btnRep.textContent = repeatMode === 'one' ? '🔂' : '🔁';
  btnRep.classList.toggle('active', repeatMode !== 'off');
}});
document.getElementById('selSleep').addEventListener('change', e => {{
  const m = parseInt(e.target.value, 10) || 0;
  sleepEndMs = m > 0 ? Date.now() + m * 60000 : 0;
}});
btnLyr.addEventListener('click', () => {{
  lyrOpen = !lyrOpen;
  btnLyr.classList.toggle('active', lyrOpen);
  lyricsPanel.classList.toggle('show', lyrOpen);
  if (lyrOpen && curId) loadLyricsFor(curId);
}});
btnEq.addEventListener('click', () => {{
  ensureWebEq();
  eqPop.classList.toggle('show');
  btnEq.classList.toggle('active', eqPop.classList.contains('show'));
}});
eqPop.querySelectorAll('input[data-eq]').forEach(inp => {{
  inp.addEventListener('input', () => {{
    ensureWebEq();
    const idx = parseInt(inp.dataset.eq, 10);
    if (eqFilters[idx]) eqFilters[idx].gain.value = parseFloat(inp.value) || 0;
  }});
}});
document.getElementById('eqReset').addEventListener('click', () => {{
  eqPop.querySelectorAll('input[data-eq]').forEach((inp, i) => {{
    inp.value = '0';
    if (eqFilters[i]) eqFilters[i].gain.value = 0;
  }});
}});
btnSide.addEventListener('click', () => {{
  sidebar.classList.toggle('hidden');
  btnSide.classList.toggle('active', !sidebar.classList.contains('hidden'));
}});
btnPip.addEventListener('click', () => {{
  if (document.pictureInPictureElement) document.exitPictureInPicture().catch(() => {{}});
  else if (v.requestPictureInPicture) v.requestPictureInPicture().catch(() => {{}});
}});
function toggleFs() {{
  if (document.fullscreenElement) document.exitFullscreen().catch(() => {{}});
  else document.getElementById('main').requestFullscreen().catch(() => {{}});
}}
document.getElementById('btnFs').addEventListener('click', toggleFs);
v.addEventListener('click', () => {{
  if (clickTimer) return;
  clickTimer = setTimeout(() => {{ clickTimer = null; v.paused ? v.play() : v.pause(); }}, 200);
}});
v.addEventListener('dblclick', () => {{
  if (clickTimer) {{ clearTimeout(clickTimer); clickTimer = null; }}
  toggleFs();
}});
document.getElementById('btnFolder').addEventListener('click', () => curId && fetch(`/api/show_folder/${{curId}}?token=${{T}}`, {{ method: 'POST' }}));
document.getElementById('btnExt').addEventListener('click', () => curId && fetch(`/api/open_external/${{curId}}?token=${{T}}`, {{ method: 'POST' }}));
document.getElementById('errExt').addEventListener('click', () => curId && fetch(`/api/open_external/${{curId}}?token=${{T}}`, {{ method: 'POST' }}));
sideSearch.addEventListener('input', renderList);

document.addEventListener('keydown', e => {{
  if (document.activeElement === sideSearch) return;
  const k = e.key.toLowerCase();
  if (k === ' ' || k === 'k') {{ e.preventDefault(); v.paused ? v.play() : v.pause(); }}
  else if (k === 'arrowleft') {{ e.preventDefault(); v.currentTime = Math.max(0, v.currentTime - 5); }}
  else if (k === 'arrowright') {{ e.preventDefault(); v.currentTime = v.currentTime + 5; }}
  else if (k === 'j') {{ v.currentTime = Math.max(0, v.currentTime - 10); }}
  else if (k === 'l') {{ v.currentTime = v.currentTime + 10; }}
  else if (k === 'arrowup') {{ e.preventDefault(); v.volume = Math.min(1, v.volume + 0.05); vol.value = v.volume; }}
  else if (k === 'arrowdown') {{ e.preventDefault(); v.volume = Math.max(0, v.volume - 0.05); vol.value = v.volume; }}
  else if (k === 'm') {{ btnMute.click(); }}
  else if (k === 'f') {{ toggleFs(); }}
  else if (k === 'n') {{ step(1); }}
  else if (k === 'p') {{ step(-1); }}
}});

function connectEvents() {{
  const es = new EventSource(`/api/events?token=${{T}}`);
  es.onmessage = async e => {{
    try {{
      const msg = JSON.parse(e.data);
      if (msg.cmd === 'play') {{ await loadItems(); playId(msg.id); }}
      else if (msg.cmd === 'pause') {{ v.pause(); }}
      else if (msg.cmd === 'refresh') {{ await loadItems(); }}
      else if (msg.cmd === 'close') {{ window.close(); }}
    }} catch {{}}
  }};
}}

(async () => {{
  await loadItems();
  connectEvents();
  if (CFG.initialId) playId(CFG.initialId);
  else if (items.length) playId(items[0].id);
}})();
</script>
</body>
</html>
"""


class MediaServer:
    """Localhost HTTP streaming server + Chromium app-mode player window."""

    def __init__(self, library, app_dir, icon_path, ffmpeg_getter, on_player_playing=None, theme_getter=None, resume_getter=None):
        self.library = library
        self.profile_dir = Path(app_dir) / "player_profile"
        self.icon_path = Path(icon_path)
        self._ffmpeg_getter = ffmpeg_getter
        self._on_player_playing = on_player_playing
        self._theme_getter = theme_getter
        self._resume_getter = resume_getter
        self.token = secrets.token_urlsafe(16)
        self._lock = threading.Lock()
        self._server = None
        self._thread = None
        self.port = None
        self.queue_items = []
        self._sse_clients = []
        self._subs_cache = {}
        self._browser_proc = None

    def _sanitize_item(self, it):
        return {
            "id": it["id"],
            "kind": it["kind"],
            "title": it.get("title") or "",
            "channel": it.get("channel") or "",
            "duration": it.get("duration"),
            "ext": it.get("ext") or "",
            "resolution": it.get("resolution") or "",
            "size": it.get("size") or 0,
            "last_pos": float(it.get("last_pos") or 0.0),
            "has_thumb": bool(self.library.thumb_path(it)),
        }

    def start(self):
        with self._lock:
            if self._server:
                return self.port
            srv = self

            class Handler(BaseHTTPRequestHandler):
                protocol_version = "HTTP/1.1"

                def log_message(self, fmt, *args):
                    pass

                def _send_bytes(self, code, data, ctype, extra_headers=None):
                    self.send_response(code)
                    self.send_header("Content-Type", ctype)
                    self.send_header("Content-Length", str(len(data)))
                    self.send_header("Cache-Control", "no-store")
                    if extra_headers:
                        for k, v in extra_headers.items():
                            self.send_header(k, v)
                    self.end_headers()
                    if self.command != "HEAD":
                        self.wfile.write(data)

                def _auth(self, qs):
                    tok = (qs.get("token") or [""])[0]
                    return secrets.compare_digest(tok, srv.token)

                def do_HEAD(self):
                    self.do_GET()

                def do_GET(self):
                    try:
                        parsed = urlparse(self.path)
                        qs = parse_qs(parsed.query)
                        if not self._auth(qs):
                            self._send_bytes(403, b"Forbidden", "text/plain")
                            return
                        path = parsed.path
                        if path == "/player":
                            iid = (qs.get("id") or [""])[0]
                            th = srv._theme_getter() if srv._theme_getter else None
                            re_en = srv._resume_getter() if srv._resume_getter else True
                            html = _build_player_html(srv.token, iid, theme=th, resume_enabled=re_en).encode("utf-8")
                            self._send_bytes(200, html, "text/html; charset=utf-8")
                        elif path == "/icon.png":
                            if srv.icon_path.exists():
                                self._send_bytes(200, srv.icon_path.read_bytes(), "image/png")
                            else:
                                self._send_bytes(404, b"", "text/plain")
                        elif path == "/api/items":
                            with srv._lock:
                                data = [srv._sanitize_item(it) for it in srv.queue_items]
                            self._send_bytes(
                                200,
                                json.dumps(data, ensure_ascii=False).encode("utf-8"),
                                "application/json; charset=utf-8",
                            )
                        elif path == "/api/events":
                            self._handle_sse()
                        elif path.startswith("/thumb/"):
                            iid = path[len("/thumb/"):]
                            it = srv.library.get(iid)
                            tp = srv.library.thumb_path(it)
                            if tp and tp.exists():
                                self._send_bytes(200, tp.read_bytes(), "image/jpeg")
                            else:
                                self._send_bytes(404, b"", "text/plain")
                        elif path.startswith("/media/"):
                            self._handle_media(path[len("/media/"):])
                        elif path.startswith("/stream/"):
                            self._handle_remux(path[len("/stream/"):])
                        elif path.startswith("/subs/"):
                            self._handle_subs(path[len("/subs/"):])
                        elif path.startswith("/api/lyrics/"):
                            iid = path[len("/api/lyrics/"):]
                            it = srv.library.get(iid)
                            data = sn_lyrics.get_lyrics(srv.profile_dir.parent, it, fetch_online=True) if it else {"synced": "", "plain": "", "lines": []}
                            self._send_bytes(
                                200,
                                json.dumps(data, ensure_ascii=False).encode("utf-8"),
                                "application/json; charset=utf-8",
                            )
                        else:
                            self._send_bytes(404, b"Not found", "text/plain")
                    except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
                        pass
                    except Exception:
                        try:
                            self._send_bytes(500, b"Error", "text/plain")
                        except Exception:
                            pass

                def do_POST(self):
                    try:
                        parsed = urlparse(self.path)
                        qs = parse_qs(parsed.query)
                        if not self._auth(qs):
                            self._send_bytes(403, b"Forbidden", "text/plain")
                            return
                        path = parsed.path
                        if path == "/api/playing":
                            if srv._on_player_playing:
                                srv._on_player_playing()
                            self._send_bytes(200, b"ok", "text/plain")
                        elif path == "/api/progress":
                            try:
                                clen = int(self.headers.get("Content-Length") or "0")
                                raw_body = self.rfile.read(min(clen, 4096)) if clen > 0 else b"{}"
                                data = json.loads(raw_body.decode("utf-8", "replace"))
                                iid = str(data.get("id") or "")
                                pos = float(data.get("pos") or 0.0)
                                dur = float(data.get("dur") or 0.0)
                                if iid:
                                    srv.library.set_position(iid, pos, dur)
                            except Exception:
                                pass
                            self._send_bytes(200, b"ok", "text/plain")
                        elif path.startswith("/api/open_external/"):
                            it = srv.library.get(path[len("/api/open_external/"):])
                            if it and os.path.exists(it["path"]):
                                os.startfile(it["path"])
                                self._send_bytes(200, b"ok", "text/plain")
                            else:
                                self._send_bytes(404, b"", "text/plain")
                        elif path.startswith("/api/show_folder/"):
                            it = srv.library.get(path[len("/api/show_folder/"):])
                            if it and os.path.exists(it["path"]):
                                subprocess.Popen(["explorer", "/select,", os.path.normpath(it["path"])])
                                self._send_bytes(200, b"ok", "text/plain")
                            else:
                                self._send_bytes(404, b"", "text/plain")
                        else:
                            self._send_bytes(404, b"", "text/plain")
                    except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
                        pass

                def _handle_media(self, iid):
                    it = srv.library.get(iid)
                    if not it or not os.path.exists(it["path"]):
                        self._send_bytes(404, b"Not found", "text/plain")
                        return
                    fpath = it["path"]
                    total = os.path.getsize(fpath)
                    ctype = MIME_MAP.get(Path(fpath).suffix.lower(), "application/octet-stream")
                    rng = _parse_range(self.headers.get("Range"), total)
                    if rng == "invalid":
                        self.send_response(416)
                        self.send_header("Content-Range", f"bytes */{total}")
                        self.send_header("Content-Length", "0")
                        self.end_headers()
                        return
                    if rng is None:
                        start, end, status = 0, max(0, total - 1), 200
                        length = total
                    else:
                        start, end = rng
                        status = 206
                        length = end - start + 1

                    self.send_response(status)
                    self.send_header("Content-Type", ctype)
                    self.send_header("Accept-Ranges", "bytes")
                    self.send_header("Content-Length", str(length))
                    if status == 206:
                        self.send_header("Content-Range", f"bytes {start}-{end}/{total}")
                    self.end_headers()
                    if self.command == "HEAD" or length == 0:
                        return
                    with open(fpath, "rb") as f:
                        f.seek(start)
                        left = length
                        while left > 0:
                            chunk = f.read(min(65536, left))
                            if not chunk:
                                break
                            self.wfile.write(chunk)
                            left -= len(chunk)

                def _handle_remux(self, iid):
                    it = srv.library.get(iid)
                    ffmpeg = srv._ffmpeg_getter()
                    if not it or not os.path.exists(it["path"]) or not ffmpeg:
                        self._send_bytes(404, b"Not found", "text/plain")
                        return
                    self.send_response(200)
                    self.send_header("Content-Type", "video/mp4")
                    self.send_header("Cache-Control", "no-store")
                    self.send_header("Connection", "close")
                    self.end_headers()
                    if self.command == "HEAD":
                        return
                    proc = subprocess.Popen(
                        [
                            ffmpeg, "-v", "error", "-i", it["path"],
                            "-c:v", "copy", "-c:a", "aac", "-b:a", "192k",
                            "-movflags", "frag_keyframe+empty_moov+default_base_moof",
                            "-f", "mp4", "pipe:1",
                        ],
                        stdout=subprocess.PIPE,
                        stderr=subprocess.DEVNULL,
                        creationflags=NO_WINDOW,
                    )
                    try:
                        while True:
                            chunk = proc.stdout.read(65536)
                            if not chunk:
                                break
                            self.wfile.write(chunk)
                    except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
                        pass
                    finally:
                        try:
                            if proc.poll() is None:
                                proc.kill()
                            proc.wait(timeout=1.5)
                        except Exception:
                            pass
                        try:
                            if proc.stdout:
                                proc.stdout.close()
                        except Exception:
                            pass

                def _handle_subs(self, iid):
                    with srv._lock:
                        if iid in srv._subs_cache:
                            cached = srv._subs_cache[iid]
                            if cached:
                                self._send_bytes(200, cached, "text/vtt; charset=utf-8")
                            else:
                                self._send_bytes(404, b"", "text/plain")
                            return
                    it = srv.library.get(iid)
                    ffmpeg = srv._ffmpeg_getter()
                    if not it or not os.path.exists(it["path"]) or not ffmpeg:
                        self._send_bytes(404, b"", "text/plain")
                        return
                    data = b""
                    try:
                        r = subprocess.run(
                            [ffmpeg, "-v", "error", "-i", it["path"], "-map", "0:s:0", "-f", "webvtt", "pipe:1"],
                            capture_output=True,
                            timeout=10,
                            creationflags=NO_WINDOW,
                        )
                        if r.returncode == 0 and r.stdout.strip().startswith(b"WEBVTT"):
                            data = r.stdout
                    except Exception:
                        pass
                    with srv._lock:
                        srv._subs_cache[iid] = data
                    if data:
                        self._send_bytes(200, data, "text/vtt; charset=utf-8")
                    else:
                        self._send_bytes(404, b"", "text/plain")

                def _handle_sse(self):
                    q = queue.Queue()
                    with srv._lock:
                        srv._sse_clients.append(q)
                    self.send_response(200)
                    self.send_header("Content-Type", "text/event-stream")
                    self.send_header("Cache-Control", "no-cache")
                    self.send_header("Connection", "keep-alive")
                    self.end_headers()
                    try:
                        self.wfile.write(b": connected\n\n")
                        self.wfile.flush()
                        while True:
                            try:
                                msg = q.get(timeout=15)
                            except queue.Empty:
                                self.wfile.write(b": keepalive\n\n")
                                self.wfile.flush()
                                continue
                            if msg is None:
                                break
                            payload = f"data: {json.dumps(msg, ensure_ascii=False)}\n\n".encode("utf-8")
                            self.wfile.write(payload)
                            self.wfile.flush()
                    except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
                        pass
                    finally:
                        with srv._lock:
                            if q in srv._sse_clients:
                                srv._sse_clients.remove(q)

            httpd = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            httpd.daemon_threads = True
            self._server = httpd
            self.port = httpd.server_address[1]
            self._thread = threading.Thread(target=httpd.serve_forever, daemon=True)
            self._thread.start()
            return self.port

    def _broadcast(self, msg):
        with self._lock:
            clients = list(self._sse_clients)
        for q in clients:
            try:
                q.put_nowait(msg)
            except Exception:
                pass
        return bool(clients)

    def open_item(self, item_id, queue_items):
        with self._lock:
            self.queue_items = list(queue_items or [])
        port = self.start()
        if self._broadcast({"cmd": "play", "id": item_id}):
            _focus_player_window()
            return
        url = f"http://127.0.0.1:{port}/player?token={self.token}&id={item_id}"
        browser = _find_chromium_app_browser()
        if browser:
            try:
                self.profile_dir.mkdir(parents=True, exist_ok=True)
                self._browser_proc = subprocess.Popen(
                    [
                        browser,
                        f"--app={url}",
                        "--window-size=1120,680",
                        f"--user-data-dir={self.profile_dir}",
                        "--no-first-run",
                        "--no-default-browser-check",
                        "--force-dark-mode",
                        "--disable-features=HardwareMediaKeyHandling,MediaSessionService",
                    ],
                    creationflags=NO_WINDOW,
                )
                return
            except Exception:
                pass
        webbrowser.open(url)

    def pause_external(self):
        self._broadcast({"cmd": "pause"})

    def notify_refresh(self, queue_items):
        with self._lock:
            self.queue_items = list(queue_items or [])
        self._broadcast({"cmd": "refresh"})

    def shutdown(self):
        self._broadcast({"cmd": "close"})
        with self._lock:
            clients = list(self._sse_clients)
            self._sse_clients.clear()
            srv = self._server
            self._server = None
        for q in clients:
            try:
                q.put_nowait(None)
            except Exception:
                pass
        if srv:
            try:
                srv.shutdown()
                srv.server_close()
            except Exception:
                pass


def get_lan_ip():
    """Best-effort local LAN IPv4 address for Wi-Fi QR transfer."""
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("8.8.8.8", 80))
        return s.getsockname()[0]
    except Exception:
        try:
            return socket.gethostbyname(socket.gethostname())
        except Exception:
            return "127.0.0.1"
    finally:
        try:
            s.close()
        except Exception:
            pass


class LanTransferServer:
    """On-demand LAN HTTP server for PC <-> Phone QR Wi-Fi transfer."""

    def __init__(self, library, folder_getter, on_received=None):
        self.library = library
        self._folder_getter = folder_getter
        self._on_received = on_received
        self.token = secrets.token_hex(4)
        self._server = None
        self._thread = None
        self.port = None
        self.ip = "127.0.0.1"
        self.received_count = 0

    @property
    def running(self):
        return self._server is not None

    @property
    def url(self):
        if not self._server or not self.port:
            return ""
        return f"http://{self.ip}:{self.port}/?t={self.token}"

    def start(self):
        if self._server:
            return self.url
        self.ip = get_lan_ip()
        self.token = secrets.token_hex(4)
        self.received_count = 0
        srv = self

        class LanHandler(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def log_message(self, fmt, *args):
                pass

            def _send(self, code, data, ctype, extra=None):
                self.send_response(code)
                self.send_header("Content-Type", ctype)
                self.send_header("Content-Length", str(len(data)))
                self.send_header("Cache-Control", "no-store")
                if extra:
                    for k, v in extra.items():
                        self.send_header(k, v)
                self.end_headers()
                if self.command != "HEAD":
                    self.wfile.write(data)

            def _ok_tok(self, qs):
                return secrets.compare_digest((qs.get("t") or [""])[0], srv.token)

            def do_GET(self):
                try:
                    parsed = urlparse(self.path)
                    qs = parse_qs(parsed.query)
                    if not self._ok_tok(qs):
                        self._send(403, b"Forbidden", "text/plain")
                        return
                    if parsed.path == "/":
                        items = [it for it in srv.library.list_items() if it.get("exists")]
                        rows = []
                        for it in items:
                            fn = os.path.basename(it["path"])
                            sz = f"{(it.get('size') or 0) / (1024 * 1024):.1f} MB"
                            safe_t = (it.get("title") or fn).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                            rows.append(
                                f'<a class="row" href="/dl/{it["id"]}?t={srv.token}">'
                                f'<div><b>{safe_t}</b><small>{it.get("ext","")} · {sz}</small></div>'
                                f'<span>↓</span></a>'
                            )
                        body = f"""<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>SaveNook Wi-Fi Transfer</title>
<style>
body{{margin:0;padding:18px;background:#141418;color:#f1f1f5;font-family:system-ui,sans-serif}}
h1{{font-size:20px;margin:0 0 6px}}p{{color:#8b8b99;font-size:13px;margin:0 0 14px}}
.card{{background:#1e1e24;border-radius:14px;padding:14px;margin-bottom:14px}}
.row{{display:flex;justify-content:space-between;align-items:center;gap:12px;padding:11px 12px;
background:#2a2a32;border-radius:10px;margin-top:8px;color:#f1f1f5;text-decoration:none}}
.row small{{display:block;color:#8b8b99;font-size:11px;margin-top:2px}}
.row span{{background:#e5383b;color:#fff;border-radius:8px;padding:6px 10px;font-weight:700}}
button{{background:#e5383b;color:#fff;border:0;border-radius:9px;padding:10px 14px;font-weight:700;cursor:pointer}}
</style></head><body>
<h1>SaveNook Wi-Fi</h1>
<p>Direct local transfer · no cloud · full quality</p>
<div class="card"><b>Send file to PC</b><br>
<input id="fi" type="file" style="margin:10px 0;max-width:100%"><br>
<button onclick="up()">Upload to PC</button> <span id="st" style="font-size:12px;color:#8b8b99"></span></div>
<div class="card"><b>Library ({len(items)})</b>{''.join(rows) or '<p style="margin-top:10px">Empty</p>'}</div>
<script>
async function up(){{
 const f=document.getElementById('fi').files[0]; if(!f)return;
 document.getElementById('st').textContent='Uploading...';
 const r=await fetch('/api/upload?t={srv.token}&name='+encodeURIComponent(f.name),{{method:'POST',body:f}});
 document.getElementById('st').textContent=r.ok?'Done!':'Error';
}}
</script></body></html>""".encode("utf-8")
                        self._send(200, body, "text/html; charset=utf-8")
                    elif parsed.path == "/api/items":
                        items = [
                            {
                                "id": it["id"],
                                "title": it.get("title") or "",
                                "channel": it.get("channel") or "",
                                "kind": it.get("kind") or "video",
                                "ext": it.get("ext") or "",
                                "size": it.get("size") or 0,
                                "name": os.path.basename(it["path"]),
                            }
                            for it in srv.library.list_items()
                            if it.get("exists")
                        ]
                        self._send(200, json.dumps(items, ensure_ascii=False).encode("utf-8"), "application/json; charset=utf-8")
                    elif parsed.path.startswith("/dl/"):
                        iid = parsed.path[4:]
                        it = srv.library.get(iid)
                        if not it or not os.path.exists(it["path"]):
                            self._send(404, b"Not found", "text/plain")
                            return
                        fp = it["path"]
                        total = os.path.getsize(fp)
                        fn = os.path.basename(fp).replace('"', "_")
                        self.send_response(200)
                        self.send_header("Content-Type", MIME_MAP.get(Path(fp).suffix.lower(), "application/octet-stream"))
                        self.send_header("Content-Length", str(total))
                        self.send_header("Content-Disposition", f'attachment; filename="{fn}"')
                        self.end_headers()
                        with open(fp, "rb") as f:
                            while True:
                                chunk = f.read(65536)
                                if not chunk:
                                    break
                                self.wfile.write(chunk)
                    else:
                        self._send(404, b"Not found", "text/plain")
                except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
                    pass
                except Exception:
                    try:
                        self._send(500, b"Error", "text/plain")
                    except Exception:
                        pass

            def do_POST(self):
                try:
                    parsed = urlparse(self.path)
                    qs = parse_qs(parsed.query)
                    if not self._ok_tok(qs) or parsed.path != "/api/upload":
                        self._send(403, b"Forbidden", "text/plain")
                        return
                    raw_name = unquote((qs.get("name") or ["upload.bin"])[0])
                    safe_name = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", os.path.basename(raw_name)).strip(" .") or "upload.bin"
                    folder = srv._folder_getter() or str(Path.home() / "Downloads")
                    os.makedirs(folder, exist_ok=True)
                    dst = os.path.join(folder, safe_name)
                    if os.path.exists(dst):
                        stem, ext = os.path.splitext(safe_name)
                        dst = os.path.join(folder, f"{stem}_{int(time.time())}{ext}")
                    clen = int(self.headers.get("Content-Length") or "0")
                    left = clen
                    with open(dst, "wb") as f:
                        while left > 0:
                            chunk = self.rfile.read(min(65536, left))
                            if not chunk:
                                break
                            f.write(chunk)
                            left -= len(chunk)
                    srv.received_count += 1
                    if srv._on_received:
                        srv._on_received(dst)
                    self._send(200, b'{"ok":true}', "application/json")
                except Exception:
                    try:
                        self._send(500, b"Error", "text/plain")
                    except Exception:
                        pass

        httpd = ThreadingHTTPServer(("0.0.0.0", 0), LanHandler)
        httpd.daemon_threads = True
        self._server = httpd
        self.port = httpd.server_address[1]
        self._thread = threading.Thread(target=httpd.serve_forever, daemon=True)
        self._thread.start()
        return self.url

    def stop(self):
        srv = self._server
        self._server = None
        self.port = None
        if srv:
            try:
                srv.shutdown()
                srv.server_close()
            except Exception:
                pass
