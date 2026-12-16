"""带 Range 支持的本地静态服务，只用于本地预览与探针。

`python -m http.server` 不认 Range 请求，`<audio>` 的 seekable 因此是 [0,0]——
进度条拖不动、跨页续播也只能从 0 开始，看着像播放器坏了。GitHub Pages 是支持
Range 的（206），所以本地预览必须用这个，别用 stdlib 那个。

    python tools/site/serve.py [端口] [目录]

`/link` 是跨源 hello 回退（127.0.0.1 vs localhost vs 本机主机名 vs file://）。
"""

import json
import os
import re
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "docs")
TYPES = {
    ".html": "text/html; charset=utf-8",
    ".css": "text/css; charset=utf-8",
    ".js": "text/javascript; charset=utf-8",
    ".json": "application/json; charset=utf-8",
    ".mp3": "audio/mpeg",
    ".png": "image/png",
    ".jpg": "image/jpeg",
    ".svg": "image/svg+xml",
    ".ico": "image/x-icon",
    ".txt": "text/plain; charset=utf-8",
    ".wasm": "application/wasm",
    ".data": "application/octet-stream",
    ".onnx": "application/octet-stream",
}
RANGE = re.compile(r"bytes=(\d*)-(\d*)")
LINK_STORE = {}
LINK_LOCK = threading.Lock()


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):  # 安静一点，探针跑起来不刷屏
        pass

    def _cors(self):
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.send_header("Cache-Control", "no-store")

    def _is_link(self):
        return urlparse(self.path).path.rstrip("/") == "/link"

    def _json(self, obj, status=200):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self._cors()
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self):
        self.send_response(204)
        self._cors()
        self.send_header("Content-Length", "0")
        self.end_headers()

    def _link_get(self):
        qs = parse_qs(urlparse(self.path).query)
        room = (qs.get("room") or ["hbmzz"])[0]
        frm = "tools" if (qs.get("from") or [""])[0] == "tools" else "music"
        with LINK_LOCK:
            raw = LINK_STORE.get(room + "/" + frm)
        if not raw:
            self._json(None)
            return
        body = raw.encode("utf-8")
        self.send_response(200)
        self._cors()
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        if not self._is_link():
            self.send_response(404)
            self._cors()
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        n = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(n) if n else b"{}"
        try:
            msg = json.loads(raw.decode("utf-8"))
        except Exception:
            self._json({"error": "bad json"}, 400)
            return
        if not isinstance(msg, dict) or msg.get("from") not in ("tools", "music"):
            self._json({"error": "bad from"}, 400)
            return
        qs = parse_qs(urlparse(self.path).query)
        room = (qs.get("room") or ["hbmzz"])[0]
        msg["ts"] = int(time.time() * 1000)
        msg["room"] = room
        with LINK_LOCK:
            LINK_STORE[room + "/" + msg["from"]] = json.dumps(msg, ensure_ascii=False)
        self._json({"ok": True, "ts": msg["ts"]})

    def _resolve(self):
        rel = self.path.split("?")[0].split("#")[0].lstrip("/")
        if not rel or rel.endswith("/"):
            rel += "index.html"
        path = os.path.normpath(os.path.join(ROOT, rel))
        if not path.startswith(ROOT) or not os.path.isfile(path):
            return None
        return path

    def _head(self, path):
        size = os.path.getsize(path)
        ext = os.path.splitext(path)[1].lower()
        self.send_header("Content-Type", TYPES.get(ext, "application/octet-stream"))
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Cache-Control", "no-store")   # 本地预览就是要看见最新文件
        return size

    def do_HEAD(self):
        if self._is_link():
            self.send_response(200)
            self._cors()
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        path = self._resolve()
        if not path:
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        self.send_response(200)
        size = self._head(path)
        self.send_header("Content-Length", str(size))
        self.end_headers()

    def do_GET(self):
        if self._is_link():
            self._link_get()
            return
        path = self._resolve()
        if not path:
            body = b"404"
            self.send_response(404)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return

        size = os.path.getsize(path)
        m = RANGE.match(self.headers.get("Range", "") or "")
        if not m:
            self.send_response(200)
            self._head(path)
            self.send_header("Content-Length", str(size))
            self.end_headers()
            with open(path, "rb") as f:
                while True:
                    chunk = f.read(65536)
                    if not chunk:
                        break
                    self.wfile.write(chunk)
            return

        start_s, end_s = m.group(1), m.group(2)
        start = int(start_s) if start_s else 0
        end = int(end_s) if end_s else size - 1
        if start >= size or end < start:
            self.send_response(416)
            self.send_header("Content-Range", "bytes */%d" % size)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        end = min(end, size - 1)
        length = end - start + 1

        self.send_response(206)
        self._head(path)
        self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
        self.send_header("Content-Length", str(length))
        self.end_headers()
        with open(path, "rb") as f:
            f.seek(start)
            left = length
            while left > 0:
                chunk = f.read(min(65536, left))
                if not chunk:
                    break
                self.wfile.write(chunk)
                left -= len(chunk)


def main():
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8765
    if len(sys.argv) > 2:
        global ROOT
        ROOT = os.path.abspath(sys.argv[2])
    print("serving %s on http://127.0.0.1:%d/ and http://localhost:%d/ (Range + /link)" % (ROOT, port, port))
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()


if __name__ == "__main__":
    main()
