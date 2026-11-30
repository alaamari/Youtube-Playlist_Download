"""Metadata and per-item URL resolution for the on-device Android app."""

import json
import html
import os
import re
from pathlib import Path
from urllib.parse import urlsplit
from urllib.request import Request, urlopen


def _prepare_home(home):
    Path(home).mkdir(parents=True, exist_ok=True)
    os.environ["HOME"] = str(home)
    os.environ["XDG_CACHE_HOME"] = str(Path(home) / "cache")


def _spotify_items(url, home):
    _prepare_home(home)
    path = urlsplit(url).path.strip("/").split("/")
    kind = path[-2] if len(path) >= 2 else ""
    item_id = path[-1] if path else ""
    if kind not in ("track", "playlist", "album") or not re.fullmatch(r"[A-Za-z0-9]{22}", item_id):
        raise ValueError("Use a Spotify track, album, or playlist link.")

    embed_url = f"https://open.spotify.com/embed/{kind}/{item_id}"
    request = Request(embed_url, headers={
        "User-Agent": "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36",
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": "en-US,en;q=0.9",
    })
    try:
        with urlopen(request, timeout=25) as response:
            page = response.read().decode("utf-8", "replace")
    except Exception as exc:
        raise ValueError("Spotify could not be reached. Check your connection and try again.") from exc

    match = re.search(r'<script id="__NEXT_DATA__"[^>]*>([^<]+)</script>', page)
    if not match:
        raise ValueError("Spotify did not provide playlist details for this link.")
    try:
        data = json.loads(html.unescape(match.group(1)))
    except json.JSONDecodeError as exc:
        raise ValueError("Spotify returned playlist details in an unsupported format.") from exc

    def resolve(value, keys):
        for key in keys:
            if not isinstance(value, dict):
                return None
            value = value.get(key)
        return value

    entity = None
    for keys in (("props", "pageProps", "state", "data", "entity"),
                 ("props", "pageProps", "data", "entity"),
                 ("props", "pageProps", "entity")):
        entity = resolve(data, keys)
        if isinstance(entity, dict):
            break
    if not isinstance(entity, dict):
        def find_track_list(value, depth=0):
            if depth > 8 or not isinstance(value, dict):
                return None
            if isinstance(value.get("trackList"), list):
                return value
            for child in value.values():
                found = find_track_list(child, depth + 1)
                if found is not None:
                    return found
            return None
        entity = find_track_list(data)
    if not isinstance(entity, dict):
        raise ValueError("Spotify marked this link unavailable or private.")

    tracks = entity.get("trackList") or []
    if kind == "track" and not tracks:
        tracks = [entity]
    if kind == "track":
        tracks = tracks[:1]

    items = []
    for index, track in enumerate(tracks, start=1):
        if not isinstance(track, dict):
            continue
        uri = track.get("uri") or ""
        if uri and not uri.startswith("spotify:track:"):
            continue
        artists = track.get("subtitle") or track.get("artists") or []
        if isinstance(artists, str):
            artist = artists
        else:
            artist = ", ".join(a.get("name", "") for a in artists if isinstance(a, dict))
        items.append({
            "title": track.get("title") or track.get("name") or ("Track " + str(index)),
            "artist": artist or "Unknown artist",
            "position": index,
            "url": url,
        })
    return items


def _youtube_items(url):
    from yt_dlp import YoutubeDL

    options = {
        "extract_flat": "in_playlist",
        "skip_download": True,
        "ignoreerrors": True,
        "quiet": True,
        "no_warnings": True,
        "noplaylist": False,
    }
    with YoutubeDL(options) as ydl:
        info = ydl.extract_info(url, download=False)
    if not info:
        raise ValueError("Could not read the YouTube link.")
    entries = info.get("entries")
    if entries is None:
        entries = [info]

    items = []
    for index, entry in enumerate(entries, start=1):
        if not entry:
            continue
        video_id = entry.get("id")
        video_url = entry.get("webpage_url") or entry.get("url")
        if not video_url and video_id:
            video_url = "https://www.youtube.com/watch?v=" + video_id
        if not video_url:
            continue
        items.append({
            "title": entry.get("title") or "YouTube audio",
            "artist": "YouTube",
            "position": index,
            "url": video_url,
        })
    return items


def read_items(url, home):
    host = (urlsplit(url).hostname or "").lower()
    if host == "open.spotify.com":
        items = _spotify_items(url, home)
    elif host in ("youtube.com", "www.youtube.com", "music.youtube.com", "youtu.be"):
        _prepare_home(home)
        items = _youtube_items(url)
    else:
        raise ValueError("Paste a supported YouTube or Spotify link.")
    if not items:
        raise ValueError("No tracks were found in that link.")
    return json.dumps(items, ensure_ascii=False)


def find_audio_url(title, artist):
    from yt_dlp import YoutubeDL

    query = f"{artist} - {title} official audio"
    options = {"extract_flat": "in_playlist", "skip_download": True,
               "ignoreerrors": True, "quiet": True, "no_warnings": True}
    with YoutubeDL(options) as ydl:
        info = ydl.extract_info("ytsearch1:" + query, download=False)
    entries = (info or {}).get("entries") or []
    if not entries or not entries[0]:
        raise ValueError("No matching audio source was found for " + title)
    entry = entries[0]
    return entry.get("webpage_url") or entry.get("url") or (
        "https://www.youtube.com/watch?v=" + entry["id"]
    )
