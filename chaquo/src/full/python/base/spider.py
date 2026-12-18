import re
import os
import json
import time
import requests
from urllib.parse import urlencode, quote
from lxml import etree
from com.github.catvod import Proxy
from com.chaquo.python import Python
from abc import abstractmethod, ABCMeta
from importlib.machinery import SourceFileLoader


class Spider(metaclass=ABCMeta):
    """Spider base class supporting both host generations.

    New-style (FongMi upstream): the host injects self.net / self.local /
    self.js / self.dialog / self.siteKey before init(); proxy(params),
    proxyUrl(params), danmaku/danmakuUrl, link, page, getActivity.

    Old-style spiders keep working unchanged: fetch/post/html,
    getCache/setCache/delCache, getProxyUrl and localProxy are all
    retained with their original semantics.
    """

    _instance = None

    def __init__(self):
        self.extend = ''
        self.siteKey = getattr(self, 'siteKey', '')

    def __new__(cls, *args, **kwargs):
        if cls.__dict__.get('_instance') is None:
            cls._instance = super().__new__(cls)
        return cls._instance

    @abstractmethod
    def init(self, extend=""):
        pass

    def homeContent(self, filter):
        return {"class": []}

    def homeVideoContent(self):
        return {"list": []}

    def categoryContent(self, tid, pg, filter, extend):
        return {"list": []}

    def detailContent(self, ids):
        return {"list": []}

    def searchContent(self, key, quick, pg="1"):
        return {"list": []}

    def playerContent(self, flag, id, vipFlags):
        return {}

    def liveContent(self, url):
        return ""

    def proxy(self, params):
        # New-style entry; old spiders override localProxy instead.
        return self.localProxy(params)

    def localProxy(self, param):
        return [404, "text/plain", ""]

    def isVideoFormat(self, url):
        return False

    def manualVideoCheck(self):
        return False

    def action(self, action):
        return {}

    def danmaku(self, id, emit):
        raise NotImplementedError("Spider does not support live danmaku")

    def destroy(self):
        pass

    def getName(self):
        return ""

    def getDependence(self):
        return []

    def getActivity(self):
        from com.github.catvod import Runtime
        return Runtime.activity()

    def loadSpider(self, name):
        spider = self.loadModule(name).Spider()
        for attr in ('net', 'local', 'js', 'dialog', 'siteKey'):
            if hasattr(self, attr):
                setattr(spider, attr, getattr(self, attr))
        return spider

    def loadModule(self, name):
        cache_dir = Python.getPlatform().getApplication().getCacheDir().getAbsolutePath()
        path = os.path.join(os.path.join(cache_dir, 'py'), f'{name}.py')
        return SourceFileLoader(name, path).load_module()

    def proxyUrl(self, params=None, local=True):
        params = {} if params is None else params
        if not isinstance(params, dict) or any(
                not isinstance(k, str) or not isinstance(v, str) for k, v in params.items()):
            raise TypeError("Proxy parameters require a dict with string keys and values")
        if "do" in params or "siteKey" in params:
            raise ValueError("Reserved proxy parameter")
        query = urlencode({"do": "py", "siteKey": getattr(self, 'siteKey', ''), **params})
        return f'{Proxy.getUrl(local)}?{query}'

    def danmakuUrl(self, id):
        from com.github.catvod.crawler import Spider as JavaSpider
        return str(JavaSpider.danmakuUrl(getattr(self, 'siteKey', ''), id))

    @staticmethod
    def link(name, target):
        if not isinstance(target, dict):
            raise TypeError("link requires a target dict")
        target = json.dumps(target, ensure_ascii=False, separators=(",", ":"), allow_nan=False)
        return f"[a=cr:{target}/]{name!s}[/a]"

    @staticmethod
    def page(items, pg, limit, total=None):
        pg = max(1, int(pg))
        if isinstance(limit, bool) or not isinstance(limit, int) or limit < 1:
            raise ValueError("page requires a positive limit")
        if total is None:
            total = len(items)
            items = items[(pg - 1) * limit: pg * limit]
        if isinstance(total, bool) or not isinstance(total, int) or total < 0:
            raise ValueError("page requires a nonnegative total")
        return {"list": items, "page": pg,
                "pagecount": max(1, (total + limit - 1) // limit),
                "limit": limit, "total": total}

    def regStr(self, reg, src, group=1):
        m = re.search(reg, src)
        return m.group(group) if m else ''

    def removeHtmlTags(self, src):
        return re.sub('<.*?>', '', src)

    def cleanText(self, src):
        return re.sub('[\U0001F600-\U0001F64F\U0001F300-\U0001F5FF\U0001F680-\U0001F6FF\U0001F1E0-\U0001F1FF]', '', src)

    # ---- old-style helpers, routed through the new host ----
    # fetch/post keep their requests-like signature and return shape,
    # but run on self.net (app OkHttp: shared cookies/UA/proxy rules)
    # when the host injected it, falling back to plain requests when
    # it did not. getCache/setCache/delCache persist via self.local.

    def _host_net(self):
        net = getattr(self, 'net', None)
        return net if net is not None and callable(getattr(net, 'req', None)) else None

    def _host_local(self):
        local = getattr(self, 'local', None)
        return local if local is not None and callable(getattr(local, 'get', None)) else None

    def fetch(self, url, params=None, cookies=None, headers=None, timeout=5, verify=True, stream=False, allow_redirects=True):
        return self._legacy_request('GET', url, params=params, cookies=cookies,
                                    headers=headers, timeout=timeout, verify=verify,
                                    stream=stream, allow_redirects=allow_redirects)

    def post(self, url, params=None, data=None, json=None, cookies=None, headers=None, timeout=5, verify=True, stream=False, allow_redirects=True):
        return self._legacy_request('POST', url, params=params, data=data, json_body=json,
                                    cookies=cookies, headers=headers, timeout=timeout,
                                    verify=verify, stream=stream, allow_redirects=allow_redirects)

    def _legacy_request(self, method, url, params=None, data=None, json_body=None,
                        cookies=None, headers=None, timeout=5, verify=True,
                        stream=False, allow_redirects=True):
        net = self._host_net()
        if net is None:
            return self._requests_request(method, url, params, data, json_body,
                                          cookies, headers, timeout, verify,
                                          stream, allow_redirects)
        if isinstance(data, (bytes, bytearray)):
            try:
                data = bytes(data).decode('utf-8')
            except UnicodeDecodeError:
                # Net body is text-only; binary payloads keep the old path.
                return self._requests_request(method, url, params, data, json_body,
                                              cookies, headers, timeout, verify,
                                              stream, allow_redirects)
        if params:
            sep = '&' if '?' in url else '?'
            url = url + sep + urlencode(params, doseq=True)
        merged = dict(headers or {})
        if cookies:
            jar = '; '.join(f'{k}={v}' for k, v in dict(cookies).items())
            existing = next((v for k, v in merged.items() if k.lower() == 'cookie'), '')
            merged['Cookie'] = f'{existing}; {jar}' if existing else jar
        options = {'method': method.lower(), 'headers': merged, 'buffer': 3,
                   'redirect': 1 if allow_redirects else 0, 'cookie': True}
        if isinstance(timeout, (tuple, list)):
            parts = [float(t) for t in timeout if t]
            if parts:
                options['timeout'] = int(max(parts) * 1000)
                options['callTimeout'] = int(sum(parts) * 1000)
        elif timeout:
            options['timeout'] = int(float(timeout) * 1000)
        if json_body is not None:
            options['data'] = json_body
            options['postType'] = 'json'
        elif isinstance(data, dict):
            options['data'] = {str(k): ('' if v is None else str(v)) for k, v in data.items()}
            options['postType'] = 'form'
        elif data is not None:
            options['body'] = data if isinstance(data, str) else str(data)
            options['postType'] = 'text'
        result = net.req(url, options)
        if not isinstance(result, dict) or result.get('error'):
            # requests raises on transport failure; old spiders rely on it.
            raise requests.exceptions.ConnectionError(
                (result or {}).get('error') or 'request failed')
        return _LegacyResponse(url, result)

    @staticmethod
    def _requests_request(method, url, params, data, json_body, cookies,
                          headers, timeout, verify, stream, allow_redirects):
        if method == 'GET':
            rsp = requests.get(url, params=params, cookies=cookies, headers=headers,
                               timeout=timeout, verify=verify, stream=stream,
                               allow_redirects=allow_redirects)
        else:
            rsp = requests.post(url, params=params, data=data, json=json_body,
                                cookies=cookies, headers=headers, timeout=timeout,
                                verify=verify, stream=stream,
                                allow_redirects=allow_redirects)
        rsp.encoding = 'utf-8'
        return rsp

    def html(self, content):
        return etree.HTML(content)

    def str2json(str):
        return json.loads(str)

    def json2str(str):
        return json.dumps(str, ensure_ascii=False)

    def getProxyUrl(self, local=True):
        return f'{Proxy.getUrl(local)}?do=py'

    def log(self, msg):
        if isinstance(msg, dict) or isinstance(msg, list):
            print(json.dumps(msg, ensure_ascii=False))
        else:
            print(f'{msg}')

    # Cache values keep the old wire shape (a string; dict/list values
    # JSON-encoded, expiresAt honoured on read) but live in self.local,
    # which the host isolates per siteKey and persists across restarts.
    # A miss falls through to the legacy /cache endpoint once and
    # migrates the value, so pre-existing entries survive the switch.

    def _cache_key(self, key):
        return f'legacy-cache:{key}'

    def _cache_value(self, value):
        if isinstance(value, str) and len(value) > 0:
            if value.startswith('{') and value.endswith('}') or value.startswith('[') and value.endswith(']'):
                try:
                    parsed = json.loads(value)
                except ValueError:
                    return value
                if type(parsed) == dict:
                    if 'expiresAt' not in parsed or parsed['expiresAt'] >= int(time.time()):
                        return parsed
                    return _EXPIRED
                return parsed
            return value
        return None

    def getCache(self, key):
        local = self._host_local()
        if local is not None:
            try:
                stored = local.get(self._cache_key(key))
            except Exception:
                stored = None
            if stored is not None:
                value = self._cache_value(stored if isinstance(stored, str) else json.dumps(stored, ensure_ascii=False))
                if value is _EXPIRED:
                    self.delCache(key)
                    return None
                return value
        try:
            raw = self.fetch(f'http://127.0.0.1:{Proxy.getPort()}/cache?do=get&key={quote(str(key), safe="")}', timeout=5).text
        except Exception:
            return None
        value = self._cache_value(raw)
        if value is _EXPIRED:
            self.delCache(key)
            return None
        if value is not None and local is not None:
            try:
                local.set(self._cache_key(key), raw)
            except Exception:
                pass
        return value

    def setCache(self, key, value):
        if type(value) in [int, float]:
            value = str(value)
        if type(value) == dict or type(value) == list:
            value = json.dumps(value, ensure_ascii=False)
        local = self._host_local()
        if local is not None:
            try:
                local.set(self._cache_key(key), value)
                return 'succeed'
            except Exception:
                return 'failed'
        r = self.post(f'http://127.0.0.1:{Proxy.getPort()}/cache?do=set&key={quote(str(key), safe="")}', data={"value": value}, timeout=5)
        return 'succeed' if r.status_code == 200 else 'failed'

    def delCache(self, key):
        local = self._host_local()
        if local is not None:
            try:
                local.delete(self._cache_key(key))
            except Exception:
                return 'failed'
            try:
                self.fetch(f'http://127.0.0.1:{Proxy.getPort()}/cache?do=del&key={quote(str(key), safe="")}', timeout=5)
            except Exception:
                pass
            return 'succeed'
        r = self.fetch(f'http://127.0.0.1:{Proxy.getPort()}/cache?do=del&key={quote(str(key), safe="")}', timeout=5)
        return 'succeed' if r.status_code == 200 else 'failed'


_EXPIRED = object()


class _LegacyHeaders(dict):
    """Case-insensitive header map like requests' CaseInsensitiveDict."""

    def __init__(self, values=None):
        super().__init__()
        for name, value in (values or {}).items():
            if isinstance(value, list):
                value = ', '.join(str(v) for v in value)
            self[name] = value

    def __setitem__(self, name, value):
        super().__setitem__(name.lower(), value)

    def __getitem__(self, name):
        return super().__getitem__(name.lower())

    def __contains__(self, name):
        return super().__contains__(name.lower())

    def get(self, name, default=None):
        return super().get(name.lower(), default)


class _LegacyResponse:
    """requests.Response shape over a net.req result dict."""

    def __init__(self, url, result):
        self.url = url
        self.status_code = int(result.get('code') or 0)
        self.headers = _LegacyHeaders(result.get('headers'))
        content = result.get('content')
        if isinstance(content, (bytes, bytearray)):
            self.content = bytes(content)
        elif isinstance(content, list):
            self.content = bytes(content)
        else:
            self.content = str(content or '').encode('utf-8')
        self.encoding = 'utf-8'
        self.cookies = {}
        first = self.headers.get('set-cookie', '').split(';')[0]
        if '=' in first:
            name, _, value = first.partition('=')
            self.cookies[name.strip()] = value.strip()

    @property
    def ok(self):
        return self.status_code < 400

    @property
    def text(self):
        return self.content.decode(self.encoding or 'utf-8', errors='replace')

    def json(self, **kwargs):
        return json.loads(self.text, **kwargs)

    def iter_content(self, chunk_size=8192):
        for start in range(0, len(self.content), chunk_size):
            yield self.content[start:start + chunk_size]

    def raise_for_status(self):
        if self.status_code >= 400:
            raise requests.exceptions.HTTPError(
                f'{self.status_code} error for url: {self.url}', response=self)

    def close(self):
        pass
