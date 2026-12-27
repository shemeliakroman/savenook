"""Keyless LRCLIB synced lyrics client with offline .lrc caching."""
import json
import re
import urllib.parse
import urllib.request
from pathlib import Path

_LRC_TIME_RE = re.compile(r"\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]")
_CLEAN_RE = re.compile(
    r"\s*[\(\[](?:official\s*(?:music\s*)?(?:video|audio|mv|lyric\s*video|visualizer)|"
    r"lyrics?|hd|4k|8k|remastered(?:\s*\d{4})?|full\s*album|audio\s*only|"
    r"mv|clip\s*officiel|explicit|clean)[\)\]]",
    re.I,
)
USER_AGENT = "SaveNook/3.0.0 (https://github.com/shemeliakroman/savenook)"


def _clean_query_part(text):
    s = str(text or "").strip()
    s = re.sub(r"\s*\[[A-Za-z0-9_-]{8,15}\]$", "", s)
    s = _CLEAN_RE.sub("", s)
    return re.sub(r"\s+", " ", s).strip(" -–—")


def parse_lrc(text):
    """Parse LRC text into sorted list of {'time': float_sec, 'text': str}."""
    lines = []
    for raw in str(text or "").splitlines():
        matches = list(_LRC_TIME_RE.finditer(raw))
        if not matches:
            continue
        lyric = _LRC_TIME_RE.sub("", raw).strip()
        for m in matches:
            mm = int(m.group(1))
            ss = int(m.group(2))
            frac_s = m.group(3) or "0"
            if len(frac_s) == 1:
                frac = int(frac_s) / 10.0
            elif len(frac_s) == 2:
                frac = int(frac_s) / 100.0
            else:
                frac = int(frac_s[:3]) / 1000.0
            lines.append({"time": round(mm * 60 + ss + frac, 3), "text": lyric})
    lines.sort(key=lambda x: x["time"])
    return lines


def _split_artist_title(item):
    title = _clean_query_part(item.get("title") or "")
    artist = _clean_query_part(item.get("channel") or "")
    artist = re.sub(r"\s*(?:-|–|—)?\s*topic$", "", artist, flags=re.I).strip()
    artist = re.sub(r"\s*vevo$", "", artist, flags=re.I).strip()
    if " - " in title and (not artist or artist.lower() in ("youtube", "unknown", "various artists")):
        parts = title.split(" - ", 1)
        artist = re.sub(r"\s*(?:-|–|—)?\s*topic$", "", parts[0], flags=re.I).strip()
        title = parts[1].strip()
    return artist, title


def _http_json(url, timeout=8):
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8", errors="replace"))


def _cache_file(app_dir, item_id):
    d = Path(app_dir) / "lyrics"
    d.mkdir(parents=True, exist_ok=True)
    return d / f"{item_id}.lrc"


def _plain_cache_file(app_dir, item_id):
    d = Path(app_dir) / "lyrics"
    d.mkdir(parents=True, exist_ok=True)
    return d / f"{item_id}.txt"


def get_lyrics(app_dir, item, fetch_online=True, timeout=8):
    """Return {'synced': str, 'plain': str, 'lines': [...], 'cached': bool}."""
    if not item or not item.get("id"):
        return {"synced": "", "plain": "", "lines": [], "cached": False}
    iid = item["id"]
    lrc_path = _cache_file(app_dir, iid)
    txt_path = _plain_cache_file(app_dir, iid)

    if lrc_path.exists():
        try:
            synced = lrc_path.read_text("utf-8", errors="replace")
            if synced.strip():
                return {"synced": synced, "plain": "", "lines": parse_lrc(synced), "cached": True}
        except OSError:
            pass
    if txt_path.exists():
        try:
            plain = txt_path.read_text("utf-8", errors="replace")
            if plain.strip():
                return {"synced": "", "plain": plain, "lines": [], "cached": True}
        except OSError:
            pass

    if not fetch_online:
        return {"synced": "", "plain": "", "lines": [], "cached": False}

    artist, title = _split_artist_title(item)
    dur = item.get("duration")
    if not title:
        return {"synced": "", "plain": "", "lines": [], "cached": False}

    data = None
    # 1) Exact /api/get when artist is known
    if artist:
        params = {"track_name": title, "artist_name": artist}
        if dur and int(dur) > 0:
            params["duration"] = str(int(dur))
        try:
            data = _http_json("https://lrclib.net/api/get?" + urllib.parse.urlencode(params), timeout=timeout)
        except Exception:
            data = None

    # 2) Fallback /api/search
    if not data or not (data.get("syncedLyrics") or data.get("plainLyrics")):
        q = f"{artist} {title}".strip() if artist else title
        try:
            results = _http_json(
                "https://lrclib.net/api/search?" + urllib.parse.urlencode({"q": q}),
                timeout=timeout,
            )
            if isinstance(results, list) and results:
                # Prefer synced lyrics matching duration closely
                def _score(entry):
                    has_sync = 1 if entry.get("syncedLyrics") else 0
                    ddiff = 999
                    if dur and entry.get("duration"):
                        ddiff = abs(float(dur) - float(entry["duration"]))
                    return (-has_sync, ddiff)

                results.sort(key=_score)
                data = results[0]
        except Exception:
            data = None

    if not isinstance(data, dict):
        return {"synced": "", "plain": "", "lines": [], "cached": False}

    synced = (data.get("syncedLyrics") or "").strip()
    plain = (data.get("plainLyrics") or "").strip()
    if synced:
        try:
            lrc_path.write_text(synced, "utf-8")
        except OSError:
            pass
        return {"synced": synced, "plain": plain, "lines": parse_lrc(synced), "cached": False}
    if plain:
        try:
            txt_path.write_text(plain, "utf-8")
        except OSError:
            pass
        return {"synced": "", "plain": plain, "lines": [], "cached": False}
    return {"synced": "", "plain": "", "lines": [], "cached": False}
