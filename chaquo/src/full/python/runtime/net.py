"""Adapters exposing the Java host tools to new-style spiders.

The Java side (catvod Net/Local/Js) does the real work: requests go
through the app OkHttp stack with shared cookies/proxy rules. These
classes only translate python dicts/options to the JSON strings the
Java bridge accepts and unwrap (metadata, content) result parts.
"""
import json
from threading import Lock

_loader_type = None
_loader_lock = Lock()
_listener_type = None
_listener_lock = Lock()
_mapper_type = None
_mapper_lock = Lock()


def _dumps(value):
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"), allow_nan=False)


def _milliseconds(value, name):
    if isinstance(value, bool) or not isinstance(value, int):
        raise TypeError(f"{name} requires integer milliseconds")
    if value < 0 or value > 9223372036854775807:
        raise ValueError(f"{name} milliseconds must be between 0 and Long.MAX_VALUE")
    return value


def _cache_options(options, name):
    _milliseconds(options.get("ttl"), name)
    for flag in ("stale", "persist"):
        if flag in options and not isinstance(options[flag], bool):
            raise TypeError(f"{name} {flag} requires a boolean")


def _loader_class():
    global _loader_type
    with _loader_lock:
        if _loader_type is None:
            from java import dynamic_proxy
            from java.lang import Throwable
            from java.util.concurrent import Callable
            from com.fongmi.chaquo import CacheException

            class Loader(dynamic_proxy(Callable)):
                def __init__(self, loader, raw_text):
                    super().__init__()
                    self._loader = loader
                    self._raw_text = raw_text

                def call(self):
                    try:
                        value = self._loader()
                        # cachedText 的 loader 返回 str 时必须原样缓存/返回：
                        # 无条件 dumps 会把清单文本变成 JSON 编码字符串
                        # ("#EXTM3U\n...")，proxy 透传后播放器解析失败。
                        # 这是与上游的刻意差异（上游 cachedText 也 dumps）。
                        # cached() 则与上游一致无条件 dumps，靠 loads 还原，
                        # loader 返回 str 时也原样拿回 str。
                        if self._raw_text and isinstance(value, str):
                            return value
                        return _dumps(value)
                    except Throwable:
                        raise
                    except BaseException as error:
                        raise CacheException(error) from None

            _loader_type = Loader
        return _loader_type


def _mapper_class():
    global _mapper_type
    with _mapper_lock:
        if _mapper_type is None:
            from java import dynamic_proxy, jclass

            class Mapper(dynamic_proxy(jclass("com.github.catvod.net.Net$Mapper"))):
                def __init__(self, items, mapper, results):
                    super().__init__()
                    self._items = items
                    self._mapper = mapper
                    self._results = results

                def apply(self, item, index):
                    self._results[index] = self._mapper(self._items[index], index)
                    return None

            _mapper_type = Mapper
        return _mapper_type


def _listener_class():
    global _listener_type
    with _listener_lock:
        if _listener_type is None:
            from java import dynamic_proxy, jclass

            class Listener(dynamic_proxy(jclass("com.github.catvod.net.NetSocket$Listener"))):
                def __init__(self, callback):
                    super().__init__()
                    self._callback = callback

                def accept(self, socket, event):
                    metadata, content = event
                    value = json.loads(metadata)
                    if value.get("type") == "message":
                        value["content"] = bytes(content) if value.get("binary") else content
                    self._callback(SocketAdapter(socket), value)

            _listener_type = Listener
        return _listener_type


class JsAdapter:
    def __init__(self, native):
        self._native = native

    def eval(self, source, options=None):
        if not isinstance(source, str) or options is not None and not isinstance(options, dict):
            raise TypeError("Script requires source and an options dict")
        if self._native is None:
            raise RuntimeError("Script bridge is unavailable")
        return json.loads(self._native.eval(source, _dumps({} if options is None else options)))


class SocketAdapter:
    def __init__(self, native):
        self._native = native

    def send(self, data):
        if not isinstance(data, (str, bytes, bytearray)):
            raise TypeError("send requires text or bytes")
        return self._native.send(bytes(data) if isinstance(data, bytearray) else data)

    def close(self):
        self._native.close()

    def cancel(self):
        self._native.cancel()

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc_value, traceback):
        self.close()


class StreamAdapter:
    def __init__(self, native):
        self._native = native
        metadata = json.loads(native.metadata())
        self.code = metadata["code"]
        self.headers = metadata["headers"]
        self.contentType = metadata["contentType"]

    def read(self, size=65536):
        if isinstance(size, bool) or not isinstance(size, int) or not 1 <= size <= 1048576:
            raise ValueError("Chunk size must be 1..1048576 bytes")
        chunk = self._native.readChunk(size)
        return None if chunk is None else bytes(chunk)

    def close(self):
        self._native.close()

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc_value, traceback):
        self.close()


class _StreamBody:
    def __init__(self, source):
        self._iterator = iter(source)
        self._chunk = None

    def pull(self, size):
        if self._chunk is None or not self._chunk:
            try:
                value = next(self._iterator)
            except StopIteration:
                return None
            if not isinstance(value, (bytes, bytearray, memoryview)):
                raise TypeError("Stream body must yield bytes")
            self._chunk = memoryview(value).cast("B")
        result = self._chunk[:size].tobytes()
        self._chunk = self._chunk[size:]
        return result

    def close(self):
        self._chunk = None
        close = getattr(self._iterator, "close", None)
        if close is not None:
            close()


class NetAdapter:
    def __init__(self, native, user_agent=None, streams=None):
        self._native = native
        self._user_agent = user_agent
        self._streams = streams

    def session(self):
        return NetAdapter(self._native.session(), self._user_agent, self._streams)

    def getUserAgent(self):
        return "" if self._user_agent is None else self._user_agent.getUserAgent()

    def sleep(self, ms):
        self._native.sleep(_milliseconds(ms, "sleep"))

    def req(self, url, options=None):
        return self._request(self._native.reqParts, url, options)

    def ws(self, url, options=None):
        return self._request(self._native.wsParts, url, options)

    def json(self, url, options=None):
        options = {} if options is None else options
        return json.loads(self._native.jsonText(url, _dumps(options)))

    def batch(self, requests, limit=4):
        if not isinstance(requests, list) or isinstance(limit, bool) or not isinstance(limit, int) or limit < 1:
            raise ValueError("batch requires a request list and positive limit")
        for item in requests:
            if not isinstance(item, dict) or not isinstance(item.get("url"), str) \
                    or item.get("options") is not None and not isinstance(item["options"], dict):
                raise ValueError("Invalid batch request")
        values = self._native.batchParts(_dumps(requests), limit)
        return [self._parts(value, item.get("options") or {}) for value, item in zip(values, requests)]

    def map(self, items, mapper, limit=4):
        if not isinstance(items, list) or not callable(mapper) or type(limit) is not int or limit < 1:
            raise ValueError("map requires a list, callable mapper and positive limit")
        from java.util import Collections

        items = list(items)
        results = [None] * len(items)
        self._native.map(Collections.nCopies(len(items), None), _mapper_class()(items, mapper, results), limit)
        return results

    # Cache contract (FongMi upstream): options requires integer
    # ttl in milliseconds (0 bypasses the cache), stale defaults to
    # true (expired value served immediately, reload in background),
    # persist defaults to false. refresh() only reloads when the
    # entry is expired/missing for the given ttl; peek() returns the
    # stored value regardless of freshness and never loads.
    def cached(self, key, options, loader):
        return json.loads(self._cached(key, options, loader, raw_text=False))

    def cachedText(self, key, options, loader):
        return self._cached(key, options, loader, raw_text=True)

    def _cached(self, key, options, loader, raw_text):
        if not isinstance(key, str) or not key:
            raise ValueError("cached requires a nonempty string key")
        if not isinstance(options, dict):
            raise TypeError("cached requires an options dict")
        _cache_options(options, "cached")
        if not callable(loader):
            raise TypeError("cached requires a callable loader")
        from com.fongmi.chaquo import CacheException

        try:
            return self._native.cached(key, _dumps(options), _loader_class()(loader, raw_text))
        except CacheException as failure:
            error = failure.error()
        raise error

    def peek(self, key):
        value = self._native.peek(key)
        if value is None:
            return None
        try:
            return json.loads(value)
        except (TypeError, ValueError):
            # cachedText entries are raw text, not JSON.
            return value

    def refresh(self, key, options, loader):
        if not isinstance(key, str) or not key or not isinstance(options, dict) or not callable(loader):
            raise ValueError("refresh requires a key, options and callable loader")
        _cache_options(options, "refresh")
        # raw_text=True keeps a str loader result as raw text so
        # refresh() can warm a cachedText key; dict/list results are
        # still JSON-encoded for cached() keys.
        self._native.refresh(key, _dumps(options), _loader_class()(loader, True))

    def clearCache(self, key=None):
        self._native.clearCache(key)

    def getCookie(self, url):
        return self._native.getCookie(url)

    def setCookie(self, url, cookie):
        return self._native.setCookie(url, cookie)

    def download(self, url, path, options=None):
        from java.io import File

        self._native.download(url, _dumps({} if options is None else options), File(str(path)))

    def connect(self, url, options, callback):
        if not callable(callback):
            raise TypeError("connect requires a callable listener")
        options = {} if options is None else options
        return SocketAdapter(self._native.connect(url, _dumps(options), _listener_class()(callback)))

    def openStream(self, url, options=None):
        return StreamAdapter(self._open_stream(url, options))

    def stream(self, source, options=None):
        if isinstance(source, str):
            body = self._open_stream(source, options)
            result = json.loads(body.metadata())
        else:
            if options is not None and (not isinstance(options, dict) or options):
                raise TypeError("Stream body does not accept request options")
            if isinstance(source, (bytes, bytearray, memoryview, dict)):
                raise TypeError("Stream body requires a byte iterable")
            if self._streams is None:
                raise RuntimeError("Stream bridge is unavailable")
            body = self._streams.body(_StreamBody(source))
            result = {"code": 200, "headers": {}, "contentType": "application/octet-stream"}
        result["stream"] = body
        return result

    def _open_stream(self, url, options):
        if not isinstance(url, str) or options is not None and not isinstance(options, dict):
            raise TypeError("Stream requires a URL and options dict")
        if self._streams is None:
            raise RuntimeError("Stream bridge is unavailable")
        return self._streams.open(self._native, url, _dumps({} if options is None else options))

    def close(self):
        self._native.close()

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc_value, traceback):
        self.close()

    @staticmethod
    def _request(method, url, options):
        options = {} if options is None else options
        return NetAdapter._parts(method(url, _dumps(options)), options)

    @staticmethod
    def _parts(parts, options):
        metadata, content = parts
        result = json.loads(metadata)
        if "error" not in result:
            if options.get("buffer") == 3:
                content = bytes(content)
            elif not isinstance(content, str):
                content = list(content)
        result["content"] = content
        return result


class LocalAdapter:
    def __init__(self, native):
        self._native = native

    def get(self, key, default=None):
        if self._native is None:
            return default
        value = self._native.get(key)
        return default if value is None else json.loads(value)

    def set(self, key, value):
        if self._native is None:
            raise RuntimeError("Local bridge is unavailable")
        self._native.set(key, _dumps(value))

    def delete(self, key):
        if self._native is not None:
            self._native.delete(key)
