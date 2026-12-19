import gzip
import os
import re
from urllib.parse import quote

import requests


API = "https://rest.opensubtitles.org/search/query-%s/sublanguageid-%s"
USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
FORMATS = ("ass", "ssa", "vtt", "srt")


def _text(value):
    return "" if value is None else str(value).strip()


def _number(value, fallback=0):
    try:
        return int(float(value))
    except (TypeError, ValueError):
        return fallback


def _format(value, name):
    fmt = _text(value).lower().replace(".", "")
    if fmt in FORMATS:
        return "ass" if fmt == "ssa" else fmt
    ext = os.path.splitext(_text(name))[1].lower().replace(".", "")
    return ext if ext in FORMATS else "srt"


def _season_episode(item, name):
    season = _number(item.get("SeriesSeason"), -1)
    episode = _number(item.get("SeriesEpisode"), -1)
    if season < 0 or episode < 0:
        match = re.search(r"(?i)\bS(\d{1,2})E(\d{1,3})\b", name)
        if match:
            season, episode = int(match.group(1)), int(match.group(2))
    return season, episode


def _headers():
    return {"User-Agent": USER_AGENT, "X-User-Agent": "trailers.to-UA", "Connection": "close"}


def _download(url, candidate_id, fmt):
    root = os.path.dirname(os.path.abspath(__file__))
    safe = re.sub(r"[^A-Za-z0-9_.-]", "_", _text(candidate_id))[:80] or "subtitle"
    target = os.path.join(root, "opensubtitles_%s.%s" % (safe, fmt))
    temporary = target + ".tmp"
    response = requests.get(url, headers=_headers(), timeout=20)
    response.raise_for_status()
    data = response.content
    if data[:2] == b"\x1f\x8b":
        data = gzip.decompress(data)
    try:
        with open(temporary, "wb") as output:
            output.write(data)
        os.replace(temporary, target)
    finally:
        if os.path.exists(temporary):
            os.remove(temporary)
    return target


class Spider:
    def __init__(self):
        self.config = {}

    def init(self, config=None):
        self.config = config if isinstance(config, dict) else {}
        return {"code": 0, "data": {}}

    def search(self, request):
        query = (request or {}).get("query") or {}
        text = _text(query.get("text"))
        if not text:
            return {"code": 0, "data": {"items": []}}
        items = []
        seen = set()
        for language_id, language in (("chi", "简体中文"), ("zht", "繁体中文")):
            try:
                response = requests.get(API % (quote(text, safe=""), language_id), headers=_headers(), timeout=12)
                if not response.ok:
                    continue
                rows = response.json()
            except Exception:
                continue
            if not isinstance(rows, list):
                continue
            for item in rows[:30]:
                if not isinstance(item, dict):
                    continue
                candidate_id = _text(item.get("IDSubtitleFile"))
                url = _text(item.get("SubDownloadLink"))
                if not candidate_id or not url or candidate_id in seen:
                    continue
                seen.add(candidate_id)
                name = _text(item.get("SubFileName")) or _text(item.get("MovieName"))
                fmt = _format(item.get("SubFormat"), name)
                season, episode = _season_episode(item, name)
                score = _number(item.get("SubDownloadsCnt"))
                rating = item.get("SubRating")
                try:
                    score += int(float(rating) * 10)
                except (TypeError, ValueError):
                    pass
                items.append({
                    "id": candidate_id,
                    "name": name,
                    "language": language,
                    "format": fmt,
                    "releaseInfo": _text(item.get("MovieReleaseName")) or _text(item.get("MovieName")),
                    "score": score,
                    "year": _number(item.get("MovieYear")),
                    "season": season,
                    "episode": episode,
                    "matchType": "METADATA_FUZZY",
                    "requiresResolve": True,
                    "payload": {"url": url, "name": name, "format": fmt},
                })
        return {"code": 0, "data": {"items": items}}

    def resolve(self, request):
        candidate = (request or {}).get("candidate") or {}
        payload = candidate.get("payload") or {}
        url = _text(payload.get("url"))
        if not url:
            return {"code": 1, "message": "download_url_missing", "data": {}}
        fmt = _text(payload.get("format")) or _text(candidate.get("format")) or "srt"
        path = _download(url, _text(candidate.get("id")) or url, fmt)
        return {"code": 0, "data": {"url": path, "fileName": candidate.get("name", ""), "language": candidate.get("language", ""), "format": fmt}}

    def destroy(self):
        self.config = {}
