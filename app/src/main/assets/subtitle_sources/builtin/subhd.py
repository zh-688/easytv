import html
import os
import re
import zipfile
from urllib.parse import quote

import requests


BASE = "https://subhd.tv"
USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
FORMATS = ("ass", "ssa", "vtt", "srt")


def _text(value):
    return "" if value is None else str(value).strip()


def _strip(value):
    return html.unescape(re.sub(r"<[^>]+>", " ", _text(value))).strip()


def _season_episode(name):
    match = re.search(r"(?i)\bS(\d{1,2})E(\d{1,3})\b", name)
    if match:
        return int(match.group(1)), int(match.group(2))
    match = re.search(r"第\s*(\d{1,3})\s*[集话話]", name)
    if match:
        return -1, int(match.group(1))
    return -1, -1


def _year(name):
    match = re.search(r"\b(19\d{2}|20\d{2})\b", name)
    return int(match.group(1)) if match else 0


def _session(referer):
    session = requests.Session()
    session.headers.update({"User-Agent": USER_AGENT, "Referer": referer, "Accept-Encoding": "gzip, deflate"})
    return session


def _extract_archive(path, candidate_id):
    if not zipfile.is_zipfile(path):
        return path
    root = os.path.join(os.path.dirname(path), "subhd_%s" % re.sub(r"[^A-Za-z0-9_.-]", "_", candidate_id)[:80])
    os.makedirs(root, exist_ok=True)
    chosen = []
    total = 0
    with zipfile.ZipFile(path) as archive:
        for info in archive.infolist():
            name = os.path.normpath(info.filename)
            if name in (".", "") or name.startswith("../") or name.startswith("/") or ":" in name.split(os.sep)[0]:
                raise ValueError("unsafe subtitle archive path")
            if info.is_dir():
                continue
            if info.file_size > 32 * 1024 * 1024:
                raise ValueError("subtitle archive entry too large")
            total += info.file_size
            if total > 64 * 1024 * 1024:
                raise ValueError("subtitle archive too large")
            destination = os.path.join(root, name)
            if not os.path.realpath(destination).startswith(os.path.realpath(root) + os.sep):
                raise ValueError("unsafe subtitle archive path")
            os.makedirs(os.path.dirname(destination), exist_ok=True)
            with archive.open(info) as source, open(destination, "wb") as output:
                output.write(source.read())
            if destination.lower().endswith(tuple("." + fmt for fmt in FORMATS)):
                chosen.append(destination)
    if not chosen:
        return path
    chosen.sort(key=lambda value: (0 if value.lower().endswith(".ass") else 1, value.lower()))
    return chosen[0]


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
        session = _session(BASE + "/")
        response = session.get(BASE + "/search/" + quote(text, safe=""), timeout=15)
        if not response.ok:
            return {"code": 0, "data": {"items": []}}
        page = response.text
        items = []
        seen = set()
        # Each result block: title link /a/{code}, release link, language/format tags.
        pattern = re.compile(
            r"href='/a/([A-Za-z0-9]+)'[^>]*>([^<]+)</a>\s*</div>\s*"
            r"<div class=\"view-text[^\"]*\">\s*<a href='/a/\1'[^>]*>(.*?)</a>\s*</div>\s*"
            r"<div class=\"text-truncate[^\"]*\">(.*?)</div>",
            re.S,
        )
        for match in pattern.finditer(page):
            code, title, release, tags = match.group(1), _strip(match.group(2)), _strip(match.group(3)), _strip(match.group(4))
            if code in seen:
                continue
            seen.add(code)
            fmt = "ass" if re.search(r"\bASS\b", tags) else "srt"
            language = "双语" if "双语" in tags else "繁体" if "繁" in tags else "简体"
            season, episode = _season_episode(release)
            items.append({
                "id": code,
                "name": release or title,
                "language": language,
                "format": fmt,
                "releaseInfo": title,
                "score": 0,
                "year": _year(release),
                "season": season,
                "episode": episode,
                "matchType": "METADATA_FUZZY",
                "requiresResolve": True,
                "payload": {"sid": code, "name": release or title, "format": fmt},
            })
            if len(items) >= 30:
                break
        return {"code": 0, "data": {"items": items}}

    def resolve(self, request):
        candidate = (request or {}).get("candidate") or {}
        payload = candidate.get("payload") or {}
        sid = _text(payload.get("sid")) or _text(candidate.get("id"))
        if not sid:
            return {"code": 1, "message": "candidate_not_found", "data": {}}
        detail = BASE + "/a/" + sid
        session = _session(detail)
        session.get(detail, timeout=15)
        prepared = session.post(
            BASE + "/api/sub/prepare-download",
            json={"sid": sid},
            headers={"Origin": BASE, "Referer": detail},
            timeout=15,
        )
        if not prepared.ok:
            return {"code": 1, "message": "prepare_http_failed", "data": {}}
        try:
            body = prepared.json()
        except ValueError:
            return {"code": 1, "message": "prepare_bad_response", "data": {}}
        url = _text(body.get("url"))
        if not body.get("success") or not url.startswith("/down/"):
            return {"code": 1, "message": "prepare_rejected", "data": {}}
        response = session.get(BASE + url, timeout=25, stream=True)
        response.raise_for_status()
        disposition = _text(response.headers.get("Content-Disposition"))
        filename_match = re.search(r'filename\*?=(?:UTF-8\'\')?"?([^";]+)', disposition)
        filename = filename_match.group(1) if filename_match else ""
        suffix = os.path.splitext(filename)[1].lower()
        if suffix not in (".ass", ".ssa", ".srt", ".vtt", ".zip", ".rar", ".7z"):
            suffix = ".zip"
        root = os.path.dirname(os.path.abspath(__file__))
        target = os.path.join(root, "subhd_%s%s" % (re.sub(r"[^A-Za-z0-9_.-]", "_", sid)[:80], suffix))
        temporary = target + ".tmp"
        try:
            with open(temporary, "wb") as output:
                for chunk in response.iter_content(16384):
                    if chunk:
                        output.write(chunk)
            os.replace(temporary, target)
        finally:
            response.close()
            if os.path.exists(temporary):
                os.remove(temporary)
        if suffix in (".rar", ".7z"):
            return {"code": 1, "message": "unsupported_archive", "data": {}}
        path = _extract_archive(target, sid)
        fmt = os.path.splitext(path)[1].lower().replace(".", "") or _text(payload.get("format")) or "srt"
        return {"code": 0, "data": {"url": path, "fileName": candidate.get("name", ""), "language": candidate.get("language", ""), "format": fmt}}

    def destroy(self):
        self.config = {}
