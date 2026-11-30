"""Metadata and per-item URL resolution for the on-device Android app."""

import json
import os
from pathlib import Path
from urllib.parse import urlsplit


def _prepare_home(home):
    Path(home).mkdir(parents=True, exist_ok=True)
    os.environ["HOME"] = str(home)
    os.environ["XDG_CACHE_HOME"] = str(Path(home) / "cache")


def _spotify_items(url, home):
    _prepare_home(home)
    from spotipyfree import Spotify

    spotify = Spotify()
    path = urlsplit(url).path.strip("/").split("/")
    kind = path[-2] if len(path) >= 2 else ""
    if kind == "track":
        track = spotify.track(url)
        tracks = [track] if track else []
    elif kind == "playlist":
        response = spotify.playlist_items(url)
        tracks = []
        while response:
            for item in response.get("items", []):
                track = item.get("track") or item.get("item")
                if track and track.get("type", "track") == "track" and not track.get("is_local"):
                    tracks.append(track)
            if not response.get("next"):
                break
            response = spotify.next(response)
    elif kind == "album":
        response = spotify.album_tracks(url)
        tracks = []
        while response:
            tracks.extend(track for track in response.get("items", [])
                          if track and not track.get("is_local"))
            if not response.get("next"):
                break
            response = spotify.next(response)
    else:
        raise ValueError("Use a Spotify track, album, or playlist link.")

    items = []
    for index, track in enumerate(tracks, start=1):
        artists = track.get("artists") or []
        items.append({
            "title": track.get("name") or ("Track " + str(index)),
            "artist": artists[0].get("name", "Unknown artist") if artists else "Unknown artist",
            "position": index,
            "url": (track.get("external_urls") or {}).get("spotify", url),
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
