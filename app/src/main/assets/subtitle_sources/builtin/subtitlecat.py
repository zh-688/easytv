import html
import os
import re
from urllib.parse import quote_plus, unquote, urljoin

import requests


BASE = "https://www.subtitlecat.com/"
USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"


def _text(value):
    return "" if value is None else str(value).strip()


def _strip(value):
    return html.unescape(re.sub(r"<[^>]+>", " ", _text(value))).strip()


def _season_episode(name):
    match = re.search(r"(?i)\bS(\d{1,2})E(\d{1,3})\b", name)
    if match:
        return int(match.group(1)), int(match.group(2))
    return -1, -1


def _year(name):
    match = re.search(r"\b(19\d{2}|20\d{2})\b", name)
    return int(match.group(1)) if match else 0


def _headers(referer=BASE):
    return {"User-Agent": USER_AGENT, "Referer": referer, "Connection": "close"}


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
        response = requests.get(BASE + "index.php?search=" + quote_plus(text), headers=_headers(), timeout=15)
        if not response.ok:
            return {"code": 0, "data": {"items": []}}
        items = []
        seen = set()
        for match in re.finditer(r'<a href="(subs/\d+/[^"]+\.html)">(.*?)</a>', response.text, re.S):
            href, name = match.group(1), _strip(match.group(2))
            if href in seen or not name:
                continue
            seen.add(href)
            season, episode = _season_episode(name)
            items.append({
                "id": href,
                "name": name,
                "language": "简体中文",
                "format": "srt",
                "releaseInfo": name,
                "score": 0,
                "year": _year(name),
                "season": season,
                "episode": episode,
                "matchType": "METADATA_FUZZY",
                "requiresResolve": True,
                "payload": {"href": href, "name": name, "format": "srt"},
            })
            if len(items) >= 20:
                break
        return {"code": 0, "data": {"items": items}}

    def resolve(self, request):
        candidate = (request or {}).get("candidate") or {}
        payload = candidate.get("payload") or {}
        href = _text(payload.get("href")) or _text(candidate.get("id"))
        if not href:
            return {"code": 1, "message": "candidate_not_found", "data": {}}
        detail = urljoin(BASE, href)
        response = requests.get(detail, headers=_headers(), timeout=15)
        if not response.ok:
            return {"code": 1, "message": "detail_http_failed", "data": {}}
        links = re.findall(r'href="([^"]+\.srt)"', response.text)
        chosen = ""
        language = "简体中文"
        for suffix, label in (("-zh-CN.srt", "简体中文"), ("-zh-TW.srt", "繁体中文"), ("-zh.srt", "中文")):
            chosen = next((link for link in links if unquote(link).endswith(suffix)), "")
            if chosen:
                language = label
                break
        if not chosen:
            return {"code": 1, "message": "chinese_subtitle_missing", "data": {}}
        download = requests.get(urljoin(BASE, chosen), headers=_headers(detail), timeout=20)
        download.raise_for_status()
        root = os.path.dirname(os.path.abspath(__file__))
        safe = re.sub(r"[^A-Za-z0-9_.-]", "_", href)[:80] or "subtitle"
        target = os.path.join(root, "subtitlecat_%s.srt" % safe)
        temporary = target + ".tmp"
        try:
            with open(temporary, "wb") as output:
                output.write(download.content)
            os.replace(temporary, target)
        finally:
            if os.path.exists(temporary):
                os.remove(temporary)
        return {"code": 0, "data": {"url": target, "fileName": candidate.get("name", ""), "language": language, "format": "srt"}}

    def destroy(self):
        self.config = {}
