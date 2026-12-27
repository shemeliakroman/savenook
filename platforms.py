"""Multi-platform detection, fast previews, and Spotify resolver for SaveNook."""
import html
import json
import os
import re
import subprocess
import tempfile
import urllib.parse
import urllib.request

USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)
NO_WINDOW = 0x08000000 if os.name == "nt" else 0

PLATFORMS = {
    "youtube": {"id": "youtube", "label": "YouTube", "color": "#e5383b", "prefer_audio": False},
    "ytmusic": {"id": "ytmusic", "label": "YT Music", "color": "#e5383b", "prefer_audio": True},
    "spotify": {"id": "spotify", "label": "Spotify", "color": "#1db954", "prefer_audio": True},
    "applemusic": {"id": "applemusic", "label": "Apple Music", "color": "#fa243c", "prefer_audio": True},
    "deezer": {"id": "deezer", "label": "Deezer", "color": "#a238ff", "prefer_audio": True},
    "soundcloud": {"id": "soundcloud", "label": "SoundCloud", "color": "#ff5500", "prefer_audio": True},
    "bandcamp": {"id": "bandcamp", "label": "Bandcamp", "color": "#1da0c3", "prefer_audio": True},
    "mixcloud": {"id": "mixcloud", "label": "Mixcloud", "color": "#5000ff", "prefer_audio": True},
    "audiomack": {"id": "audiomack", "label": "Audiomack", "color": "#ffa200", "prefer_audio": True},
    "tiktok": {"id": "tiktok", "label": "TikTok", "color": "#fe2c55", "prefer_audio": False},
    "instagram": {"id": "instagram", "label": "Instagram", "color": "#e1306c", "prefer_audio": False},
    "twitch": {"id": "twitch", "label": "Twitch", "color": "#9146ff", "prefer_audio": False},
    "twitter": {"id": "twitter", "label": "X / Twitter", "color": "#1d9bf0", "prefer_audio": False},
    "reddit": {"id": "reddit", "label": "Reddit", "color": "#ff4500", "prefer_audio": False},
    "facebook": {"id": "facebook", "label": "Facebook", "color": "#1877f2", "prefer_audio": False},
    "vimeo": {"id": "vimeo", "label": "Vimeo", "color": "#1ab7ea", "prefer_audio": False},
    "bilibili": {"id": "bilibili", "label": "Bilibili", "color": "#fb7299", "prefer_audio": False},
    "pinterest": {"id": "pinterest", "label": "Pinterest", "color": "#e60023", "prefer_audio": False},
    "dailymotion": {"id": "dailymotion", "label": "Dailymotion", "color": "#0066dc", "prefer_audio": False},
    "kick": {"id": "kick", "label": "Kick", "color": "#53fc18", "prefer_audio": False},
    "web": {"id": "web", "label": "Web", "color": "#5c677d", "prefer_audio": False},
}

_SHORT_HOSTS = {
    "spotify.link",
    "spoti.fi",
    "deezer.page.link",
    "link.deezer.com",
    "on.soundcloud.com",
    "snd.sc",
    "vm.tiktok.com",
    "vt.tiktok.com",
    "b23.tv",
    "pin.it",
    "dai.ly",
}

_DEEZER_RE = re.compile(r"deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(track|album|playlist)/(\d+)", re.I)
_APPLE_RE = re.compile(r"music\.apple\.com/(?:[a-z]{2}/)?(album|playlist|song)/[^/?#]+/([a-zA-Z0-9._-]+)(?:.*[?&]i=(\d+))?", re.I)
_JUNK_TITLE_RE = re.compile(
    r"\s*[\(\[](?:official\s*(?:music\s*)?(?:video|audio|mv|lyric\s*video|visualizer)|"
    r"lyrics?|hd|4k|8k|hq|remastered(?:\s*\d{4})?|audio\s*only|"
    r"music\s*video|video\s*clip|clip\s*officiel|live\s*performance|explicit|clean)[\)\]]"
    r"|\s*\[[A-Za-z0-9_-]{8,15}\]$",
    re.I,
)

_SPOTIFY_RE = re.compile(
    r"open\.spotify\.com/(?:intl-[a-z-]+/)?(track|album|playlist)/([A-Za-z0-9]+)",
    re.I,
)
_NEXT_DATA_RE = re.compile(
    r'<script[^>]+id=["\']__NEXT_DATA__["\'][^>]*>(.*?)</script>',
    re.I | re.S,
)
_PENALTY_TOKENS = (
    "live",
    "cover",
    "karaoke",
    "8d",
    "slowed",
    "reverb",
    "nightcore",
    "instrumental",
    "remix",
    "reaction",
    "shorts",
    "sped up",
    "acoustic",
)


def _host_of(url):
    raw = (url or "").strip()
    if raw and not re.match(r"^https?://", raw, re.I):
        raw = "https://" + raw
    try:
        host = (urllib.parse.urlparse(raw).hostname or "").lower()
    except Exception:
        return ""
    if host.startswith("www."):
        host = host[4:]
    if host.startswith("m."):
        host = host[2:]
    return host


def _match_domain(host, *domains):
    return any(host == d or host.endswith("." + d) for d in domains)


def detect_platform(url):
    """Identify the media platform from a URL and return metadata dict."""
    host = _host_of(url)
    if not host:
        return dict(PLATFORMS["web"])
    if host == "music.youtube.com":
        return dict(PLATFORMS["ytmusic"])
    if _match_domain(host, "youtube.com", "youtu.be", "youtube-nocookie.com"):
        return dict(PLATFORMS["youtube"])
    if _match_domain(host, "open.spotify.com", "spotify.link", "spoti.fi"):
        return dict(PLATFORMS["spotify"])
    if _match_domain(host, "music.apple.com"):
        return dict(PLATFORMS["applemusic"])
    if _match_domain(host, "deezer.com", "deezer.page.link", "link.deezer.com"):
        return dict(PLATFORMS["deezer"])
    if _match_domain(host, "soundcloud.com", "on.soundcloud.com", "snd.sc"):
        return dict(PLATFORMS["soundcloud"])
    if _match_domain(host, "bandcamp.com"):
        return dict(PLATFORMS["bandcamp"])
    if _match_domain(host, "mixcloud.com"):
        return dict(PLATFORMS["mixcloud"])
    if _match_domain(host, "audiomack.com"):
        return dict(PLATFORMS["audiomack"])
    if _match_domain(host, "tiktok.com"):
        return dict(PLATFORMS["tiktok"])
    if _match_domain(host, "instagram.com", "instagr.am"):
        return dict(PLATFORMS["instagram"])
    if _match_domain(host, "twitch.tv"):
        return dict(PLATFORMS["twitch"])
    if _match_domain(host, "x.com", "twitter.com"):
        return dict(PLATFORMS["twitter"])
    if _match_domain(host, "reddit.com", "redd.it", "v.redd.it"):
        return dict(PLATFORMS["reddit"])
    if _match_domain(host, "facebook.com", "fb.watch", "fb.com"):
        return dict(PLATFORMS["facebook"])
    if _match_domain(host, "vimeo.com"):
        return dict(PLATFORMS["vimeo"])
    if _match_domain(host, "bilibili.com", "b23.tv"):
        return dict(PLATFORMS["bilibili"])
    if _match_domain(host, "pinterest.com", "pin.it"):
        return dict(PLATFORMS["pinterest"])
    if _match_domain(host, "dailymotion.com", "dai.ly"):
        return dict(PLATFORMS["dailymotion"])
    if _match_domain(host, "kick.com"):
        return dict(PLATFORMS["kick"])
    info = dict(PLATFORMS["web"])
    info["label"] = host.split(".")[0].capitalize()[:14] or "Web"
    return info


def is_spotify_url(url):
    return detect_platform(url)["id"] == "spotify"


def is_music_resolver_url(url):
    return detect_platform(url)["id"] in ("spotify", "applemusic", "deezer")


def strip_title_junk(title):
    """Strip common YouTube clutter like [Official Video], (Lyrics), (4K), [video_id]."""
    s = str(title or "").strip()
    prev = None
    while s != prev:
        prev = s
        s = _JUNK_TITLE_RE.sub("", s).strip()
    return re.sub(r"\s{2,}", " ", s).strip(" -–—") or str(title or "").strip()


def _http_read(url, timeout=10, max_bytes=None):
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": USER_AGENT,
            "Accept-Language": "en-US,en;q=0.9",
        },
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read(max_bytes) if max_bytes else resp.read()


def _http_json(url, timeout=8):
    return json.loads(_http_read(url, timeout=timeout).decode("utf-8", errors="replace"))


def expand_short_url(url, timeout=8):
    """Resolve short redirect links (spotify.link, vm.tiktok.com, etc.)."""
    raw = (url or "").strip()
    if not raw:
        return raw
    host = _host_of(raw)
    if host not in _SHORT_HOSTS and not any(host.endswith("." + h) for h in _SHORT_HOSTS):
        return raw
    try:
        req = urllib.request.Request(raw, headers={"User-Agent": USER_AGENT}, method="GET")
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            final_url = resp.geturl()
            return final_url or raw
    except Exception:
        return raw


def _upgrade_spotify_cover(url):
    if not url:
        return None
    return url.replace("ab67616d00001e02", "ab67616d0000b273")


def _extract_spotify_cover(entity):
    vi = entity.get("visualIdentity") or {}
    images = vi.get("image") or (entity.get("coverArt") or {}).get("sources") or []
    best_url = None
    best_size = -1
    for img in images:
        u = img.get("url")
        if not u:
            continue
        sz = int(img.get("maxWidth") or img.get("width") or 0)
        if sz >= best_size:
            best_size = sz
            best_url = u
    if not best_url:
        return None, None
    hd = _upgrade_spotify_cover(best_url)
    return hd, best_url


def _clean_text(val):
    return (val or "").replace("\xa0", " ").strip()


def resolve_spotify(url, timeout=12):
    """Resolve Spotify track/album/playlist without API keys via embed JSON."""
    expanded = expand_short_url(url, timeout=min(timeout, 8))
    m = _SPOTIFY_RE.search(expanded)
    if not m:
        raise ValueError("Unsupported Spotify link")
    kind = m.group(1).lower()
    sid = m.group(2)
    embed_url = f"https://open.spotify.com/embed/{kind}/{sid}"
    canonical = f"https://open.spotify.com/{kind}/{sid}"

    try:
        page_html = _http_read(embed_url, timeout=timeout).decode("utf-8", errors="replace")
        nd = _NEXT_DATA_RE.search(page_html)
        if not nd:
            raise ValueError("Spotify embed metadata not found")
        data = json.loads(nd.group(1))
        ent = (
            data.get("props", {})
            .get("pageProps", {})
            .get("state", {})
            .get("data", {})
            .get("entity", {})
        )
        if not ent:
            raise ValueError("Empty Spotify entity")

        name = _clean_text(ent.get("name") or ent.get("title") or "Spotify")
        subtitle = _clean_text(ent.get("subtitle") or "")
        rd = ent.get("releaseDate") or {}
        iso = str(rd.get("isoString") or "")
        year = iso[:4] if len(iso) >= 4 and iso[:4].isdigit() else ""
        cover_hd, cover_fallback = _extract_spotify_cover(ent)

        tracks = []
        if kind == "track":
            artists = [_clean_text(a.get("name")) for a in (ent.get("artists") or []) if a.get("name")]
            artist = ", ".join(artists) or subtitle
            dur_ms = int(ent.get("duration") or 0)
            tracks.append({
                "title": name,
                "artist": artist,
                "album": "",
                "duration_sec": int(round(dur_ms / 1000.0)) if dur_ms > 0 else 0,
                "year": year,
                "track_num": 1,
                "cover_url": cover_hd,
                "cover_fallback": cover_fallback,
                "source_url": canonical,
            })
        else:
            raw_list = ent.get("trackList") or []
            for idx, item in enumerate(raw_list, 1):
                t_title = _clean_text(item.get("title") or item.get("name"))
                if not t_title:
                    continue
                t_artist = _clean_text(item.get("subtitle") or "")
                dur_ms = int(item.get("duration") or 0)
                t_uri = str(item.get("uri") or "")
                t_id = t_uri.split(":")[-1] if ":" in t_uri else ""
                t_url = f"https://open.spotify.com/track/{t_id}" if t_id else canonical
                tracks.append({
                    "title": t_title,
                    "artist": t_artist,
                    "album": name if kind == "album" else "",
                    "duration_sec": int(round(dur_ms / 1000.0)) if dur_ms > 0 else 0,
                    "year": year,
                    "track_num": idx,
                    "cover_url": cover_hd,
                    "cover_fallback": cover_fallback,
                    "source_url": t_url,
                })

        if not tracks:
            raise ValueError("No tracks found in Spotify link")

        return {
            "kind": kind,
            "id": sid,
            "title": name,
            "subtitle": subtitle or (tracks[0]["artist"] if tracks else ""),
            "cover_url": cover_hd,
            "cover_fallback": cover_fallback,
            "source_url": canonical,
            "tracks": tracks,
        }
    except Exception:
        if kind != "track":
            raise
        oe = _http_json(
            "https://open.spotify.com/oembed?url=" + urllib.parse.quote(canonical, safe=""),
            timeout=min(timeout, 8),
        )
        t_title = _clean_text(oe.get("title") or "Spotify Track")
        thumb = oe.get("thumbnail_url")
        cover_hd = _upgrade_spotify_cover(thumb) if thumb else None
        return {
            "kind": "track",
            "id": sid,
            "title": t_title,
            "subtitle": "Spotify",
            "cover_url": cover_hd,
            "cover_fallback": thumb,
            "source_url": canonical,
            "tracks": [{
                "title": t_title,
                "artist": "",
                "album": "",
                "duration_sec": 0,
                "year": "",
                "track_num": 1,
                "cover_url": cover_hd,
                "cover_fallback": thumb,
                "source_url": canonical,
            }],
        }


def resolve_deezer(url, timeout=12):
    """Resolve Deezer track/album/playlist via public Deezer JSON API (no keys)."""
    expanded = expand_short_url(url, timeout=min(timeout, 8))
    m = _DEEZER_RE.search(expanded)
    if not m:
        raise ValueError("Unsupported Deezer link")
    kind = m.group(1).lower()
    did = m.group(2)
    api_url = f"https://api.deezer.com/{kind}/{did}"
    canonical = f"https://www.deezer.com/{kind}/{did}"
    data = _http_json(api_url, timeout=timeout)
    if not isinstance(data, dict) or data.get("error"):
        raise ValueError("Deezer metadata unavailable")

    tracks = []
    if kind == "track":
        title = _clean_text(data.get("title") or "Deezer Track")
        artist = _clean_text((data.get("artist") or {}).get("name") or "")
        alb = data.get("album") or {}
        cover = alb.get("cover_xl") or alb.get("cover_big") or alb.get("cover_medium")
        cover_fb = alb.get("cover_big") or alb.get("cover_medium")
        rd = str(data.get("release_date") or "")
        year = rd[:4] if len(rd) >= 4 and rd[:4].isdigit() else ""
        tracks.append({
            "title": title,
            "artist": artist,
            "album": _clean_text(alb.get("title") or ""),
            "duration_sec": int(data.get("duration") or 0),
            "year": year,
            "track_num": 1,
            "cover_url": cover,
            "cover_fallback": cover_fb,
            "source_url": canonical,
        })
        return {
            "kind": "track", "id": did, "title": title, "subtitle": artist or "Deezer",
            "cover_url": cover, "cover_fallback": cover_fb, "source_url": canonical, "tracks": tracks,
        }

    name = _clean_text(data.get("title") or "Deezer")
    artist = _clean_text(((data.get("artist") or {}).get("name")) or ((data.get("creator") or {}).get("name")) or "")
    cover = data.get("cover_xl") or data.get("picture_xl") or data.get("cover_big") or data.get("picture_big")
    cover_fb = data.get("cover_medium") or data.get("picture_medium")
    rd = str(data.get("release_date") or "")
    year = rd[:4] if len(rd) >= 4 and rd[:4].isdigit() else ""
    raw_tracks = ((data.get("tracks") or {}).get("data")) or []
    for idx, t_item in enumerate(raw_tracks, 1):
        t_title = _clean_text(t_item.get("title") or "")
        if not t_title:
            continue
        t_artist = _clean_text((t_item.get("artist") or {}).get("name") or artist)
        t_alb = t_item.get("album") or {}
        t_cov = t_alb.get("cover_big") or cover
        tracks.append({
            "title": t_title,
            "artist": t_artist,
            "album": name if kind == "album" else _clean_text(t_alb.get("title") or ""),
            "duration_sec": int(t_item.get("duration") or 0),
            "year": year,
            "track_num": idx,
            "cover_url": t_cov,
            "cover_fallback": cover_fb,
            "source_url": f"https://www.deezer.com/track/{t_item.get('id')}" if t_item.get("id") else canonical,
        })
    if not tracks:
        raise ValueError("No tracks found in Deezer link")
    return {
        "kind": kind, "id": did, "title": name, "subtitle": artist or "Deezer",
        "cover_url": cover, "cover_fallback": cover_fb, "source_url": canonical, "tracks": tracks,
    }


def resolve_apple_music(url, timeout=12):
    """Resolve Apple Music song/album/playlist via keyless iTunes Lookup + OpenGraph fallback."""
    expanded = expand_short_url(url, timeout=min(timeout, 8))
    m = _APPLE_RE.search(expanded)
    if not m:
        raise ValueError("Unsupported Apple Music link")
    raw_kind = m.group(1).lower()
    obj_id = m.group(3) or m.group(2)
    kind = "track" if (raw_kind == "song" or m.group(3)) else raw_kind
    tracks = []
    title = ""
    subtitle = "Apple Music"
    cover = None
    cover_fb = None

    if obj_id.isdigit() and kind in ("track", "album"):
        try:
            entity = "&entity=song" if kind == "album" else ""
            data = _http_json(f"https://itunes.apple.com/lookup?id={obj_id}{entity}", timeout=timeout)
            results = data.get("results") or []
            if results:
                first = results[0]
                raw_cov = first.get("artworkUrl100") or ""
                cover = raw_cov.replace("100x100bb", "600x600bb") if raw_cov else None
                cover_fb = raw_cov.replace("100x100bb", "300x300bb") if raw_cov else None
                subtitle = _clean_text(first.get("artistName") or "Apple Music")
                title = _clean_text(first.get("trackName") if kind == "track" else (first.get("collectionName") or first.get("trackName") or "Apple Music"))
                rd = str(first.get("releaseDate") or "")
                year = rd[:4] if len(rd) >= 4 and rd[:4].isdigit() else ""
                song_rows = [r for r in results if r.get("wrapperType") == "track" or r.get("kind") == "song"]
                if not song_rows:
                    song_rows = [first]
                for idx, row in enumerate(song_rows, 1):
                    t_title = _clean_text(row.get("trackName") or "")
                    if not t_title:
                        continue
                    dur_ms = int(row.get("trackTimeMillis") or 0)
                    r_rd = str(row.get("releaseDate") or rd)
                    tracks.append({
                        "title": t_title,
                        "artist": _clean_text(row.get("artistName") or subtitle),
                        "album": _clean_text(row.get("collectionName") or (title if kind == "album" else "")),
                        "duration_sec": int(round(dur_ms / 1000.0)) if dur_ms > 0 else 0,
                        "year": r_rd[:4] if len(r_rd) >= 4 and r_rd[:4].isdigit() else year,
                        "track_num": int(row.get("trackNumber") or idx),
                        "cover_url": cover,
                        "cover_fallback": cover_fb,
                        "source_url": row.get("trackViewUrl") or expanded,
                    })
        except Exception:
            pass

    if not tracks:
        og = _fetch_opengraph_preview(expanded, timeout=timeout)
        if og:
            og_title, og_site, og_img = og
            title = re.sub(r"\s+on Apple Music$", "", og_title or "", flags=re.I).strip() or "Apple Music"
            subtitle = og_site or "Apple Music"
            cover = og_img
            cover_fb = og_img
            parts = title.split(" by ", 1) if " by " in title else [title, ""]
            tracks.append({
                "title": parts[0].strip(),
                "artist": parts[1].strip() if len(parts) > 1 else "",
                "album": "",
                "duration_sec": 0,
                "year": "",
                "track_num": 1,
                "cover_url": cover,
                "cover_fallback": cover_fb,
                "source_url": expanded,
            })

    if not tracks:
        raise ValueError("No tracks found in Apple Music link")
    return {
        "kind": kind if len(tracks) == 1 else ("playlist" if raw_kind == "playlist" else "album"),
        "id": obj_id,
        "title": title or tracks[0]["title"],
        "subtitle": subtitle,
        "cover_url": cover,
        "cover_fallback": cover_fb,
        "source_url": expanded,
        "tracks": tracks,
    }


def resolve_music_url(url, timeout=12):
    """Unified keyless resolver for Spotify, Apple Music, and Deezer."""
    pid = detect_platform(url)["id"]
    if pid == "spotify":
        return resolve_spotify(url, timeout=timeout)
    if pid == "applemusic":
        return resolve_apple_music(url, timeout=timeout)
    if pid == "deezer":
        return resolve_deezer(url, timeout=timeout)
    raise ValueError(f"Unsupported music resolver platform: {pid}")


def _extract_yt_id(url):
    m = re.search(r"(?:v=|youtu\.be/|shorts/|live/)([A-Za-z0-9_-]{11})", url or "")
    return m.group(1) if m else None


def _meta_content(page_html, prop_or_name):
    patterns = (
        rf'<meta[^>]+(?:property|name)=["\']{re.escape(prop_or_name)}["\'][^>]+content=["\']([^"\']+)["\']',
        rf'<meta[^>]+content=["\']([^"\']+)["\'][^>]+(?:property|name)=["\']{re.escape(prop_or_name)}["\']',
    )
    for pat in patterns:
        m = re.search(pat, page_html, re.I)
        if m:
            return html.unescape(m.group(1)).strip()
    return None


def _fetch_opengraph_preview(url, timeout=6):
    try:
        raw = _http_read(url, timeout=timeout, max_bytes=131072)
        text = raw.decode("utf-8", errors="replace")
        title = _meta_content(text, "og:title") or _meta_content(text, "twitter:title")
        if not title:
            tm = re.search(r"<title[^>]*>(.*?)</title>", text, re.I | re.S)
            if tm:
                title = html.unescape(re.sub(r"\s+", " ", tm.group(1))).strip()
        image = _meta_content(text, "og:image") or _meta_content(text, "twitter:image")
        site = _meta_content(text, "og:site_name") or ""
        if not title and not image:
            return None
        return title or "", site, image
    except Exception:
        return None


def fetch_fast_preview(url, timeout=6):
    """Fetch quick metadata preview using oEmbed or OpenGraph for any platform."""
    platform = detect_platform(url)
    pid = platform["id"]
    target = expand_short_url(url, timeout=min(timeout, 5)) if pid in ("tiktok", "soundcloud", "spotify", "deezer") else url
    if target != url:
        platform = detect_platform(target)
        pid = platform["id"]

    if pid in ("spotify", "applemusic", "deezer"):
        try:
            sp = resolve_music_url(target, timeout=max(timeout, 10))
            t_count = len(sp["tracks"])
            dur = sp["tracks"][0]["duration_sec"] if sp["kind"] == "track" and t_count == 1 else None
            return {
                "platform": platform,
                "title": sp["title"],
                "channel": sp["subtitle"],
                "thumb_url": sp["cover_url"] or sp["cover_fallback"],
                "thumb_fallback": sp["cover_fallback"],
                "track_count": t_count,
                "duration": dur,
                "spotify": sp,
            }
        except Exception:
            return None

    enc = urllib.parse.quote(target, safe="")
    if pid in ("youtube", "ytmusic"):
        vid = _extract_yt_id(target)
        thumb = f"https://i.ytimg.com/vi/{vid}/mqdefault.jpg" if vid else None
        try:
            d = _http_json(f"https://www.youtube.com/oembed?format=json&url={enc}", timeout=timeout)
            return {
                "platform": platform,
                "title": _clean_text(d.get("title") or ""),
                "channel": _clean_text(d.get("author_name") or ""),
                "thumb_url": thumb or d.get("thumbnail_url"),
                "thumb_fallback": d.get("thumbnail_url"),
                "track_count": 0,
                "duration": None,
                "spotify": None,
            }
        except Exception:
            return None

    oembed_endpoints = {
        "soundcloud": f"https://soundcloud.com/oembed?format=json&url={enc}",
        "tiktok": f"https://www.tiktok.com/oembed?url={enc}",
        "vimeo": f"https://vimeo.com/api/oembed.json?url={enc}",
    }
    if pid in oembed_endpoints:
        try:
            d = _http_json(oembed_endpoints[pid], timeout=timeout)
            title = _clean_text(d.get("title") or "")
            channel = _clean_text(d.get("author_name") or "")
            thumb = d.get("thumbnail_url")
            if title or thumb:
                return {
                    "platform": platform,
                    "title": title,
                    "channel": channel,
                    "thumb_url": thumb,
                    "thumb_fallback": thumb,
                    "track_count": 0,
                    "duration": None,
                    "spotify": None,
                }
        except Exception:
            pass

    og = _fetch_opengraph_preview(target, timeout=timeout)
    if og:
        title, site, image = og
        return {
            "platform": platform,
            "title": title,
            "channel": site or platform["label"],
            "thumb_url": image,
            "thumb_fallback": image,
            "track_count": 0,
            "duration": None,
            "spotify": None,
        }
    return None


def pick_best_yt_match(track, entries):
    """Score ytsearch flat entries to pick the closest studio audio match for a Spotify track."""
    if not entries:
        return None
    target_title = (track.get("title") or "").lower()
    target_artist = (track.get("artist") or "").lower()
    artist_parts = [p.strip() for p in re.split(r"[,&/]|feat\.|ft\.", target_artist) if len(p.strip()) >= 2]
    target_dur = int(track.get("duration_sec") or 0)

    best_entry = None
    best_score = -10**9
    for idx, cand in enumerate(entries):
        if not isinstance(cand, dict):
            continue
        cid = cand.get("id") or cand.get("url")
        if not cid:
            continue
        c_title = (cand.get("title") or "").lower()
        c_chan = (cand.get("channel") or cand.get("uploader") or "").lower()
        c_dur = cand.get("duration")

        score = max(0, 12 - idx * 2)

        for tok in _PENALTY_TOKENS:
            if tok in c_title and tok not in target_title:
                score -= 22

        if "official audio" in c_title or "audio" in c_title:
            score += 8
        if " - topic" in c_chan or c_chan.endswith("topic"):
            score += 24
        if "vevo" in c_chan:
            score += 12

        title_words = [w for w in re.findall(r"[a-z0-9а-яіїєґ]+", target_title) if len(w) >= 2]
        if title_words:
            matched_w = sum(1 for w in title_words if w in c_title)
            score += int(20 * matched_w / len(title_words))

        if any(a in c_chan or a in c_title for a in artist_parts):
            score += 18

        if target_dur > 0 and c_dur:
            diff = abs(float(c_dur) - target_dur)
            if diff <= 3:
                score += 40
            elif diff <= 10:
                score += 28
            elif diff <= 25:
                score += 10
            elif diff > 900:
                score -= 100
            elif diff > 60:
                score -= 35

        if score > best_score:
            best_score = score
            best_entry = cand

    return best_entry


def fetch_cover_bytes(cover_url, fallback_url=None, timeout=10):
    for u in (cover_url, fallback_url):
        if not u:
            continue
        try:
            blob = _http_read(u, timeout=timeout)
            if blob and len(blob) > 512:
                return blob
        except Exception:
            continue
    return None


def tag_audio_with_spotify(filepath, track, cover_bytes, ffmpeg):
    """Embed Spotify metadata tags and optional square cover art via ffmpeg stream copy."""
    if not ffmpeg or not filepath or not os.path.exists(filepath):
        return False
    ext = os.path.splitext(filepath)[1].lower()
    if ext not in (".mp3", ".m4a", ".flac", ".opus", ".ogg", ".wav"):
        return False

    meta_args = []
    if track.get("title"):
        meta_args += ["-metadata", f"title={track['title']}"]
    if track.get("artist"):
        meta_args += ["-metadata", f"artist={track['artist']}"]
    if track.get("album"):
        meta_args += ["-metadata", f"album={track['album']}"]
    if track.get("year"):
        meta_args += ["-metadata", f"date={track['year']}"]
    if track.get("track_num"):
        meta_args += ["-metadata", f"track={track['track_num']}"]
    if track.get("source_url"):
        meta_args += ["-metadata", f"comment={track['source_url']}"]

    can_attach_cover = bool(cover_bytes) and ext in (".mp3", ".m4a", ".flac")
    cover_tmp = None
    out_tmp = filepath + ".sntmp" + ext

    def _run_ffmpeg(with_cover):
        cmd = [ffmpeg, "-y", "-v", "error", "-i", filepath]
        if with_cover and cover_tmp:
            cmd += [
                "-i", cover_tmp,
                "-map", "0:a",
                "-map", "1:v",
                "-c:a", "copy",
                "-c:v", "mjpeg",
                "-disposition:v:0", "attached_pic",
            ]
            if ext == ".mp3":
                cmd += ["-id3v2_version", "3"]
        else:
            cmd += ["-c", "copy"]
        cmd += meta_args + [out_tmp]
        r = subprocess.run(
            cmd,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            timeout=25,
            creationflags=NO_WINDOW,
        )
        return r.returncode == 0 and os.path.exists(out_tmp) and os.path.getsize(out_tmp) > 0

    try:
        if can_attach_cover:
            fd, cover_tmp = tempfile.mkstemp(suffix=".jpg", prefix="sn_cov_")
            with os.fdopen(fd, "wb") as f:
                f.write(cover_bytes)
        ok = _run_ffmpeg(with_cover=can_attach_cover)
        if not ok and can_attach_cover:
            if os.path.exists(out_tmp):
                os.remove(out_tmp)
            ok = _run_ffmpeg(with_cover=False)
        if ok:
            os.replace(out_tmp, filepath)
            return True
        return False
    except Exception:
        return False
    finally:
        if cover_tmp and os.path.exists(cover_tmp):
            try:
                os.remove(cover_tmp)
            except OSError:
                pass
        if os.path.exists(out_tmp):
            try:
                os.remove(out_tmp)
            except OSError:
                pass
