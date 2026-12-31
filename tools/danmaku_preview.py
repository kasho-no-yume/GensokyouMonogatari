#!/usr/bin/env python3
"""Serve the spellcard preview site from the repository root.

Why a server and not `file://`: the site uses native ES modules and fetches the baked
projections plus the real textures from `src/main/resources/assets`, which browsers
refuse to load from the filesystem.

Usage (repository root):
    python tools/danmaku_preview.py            # serve on 127.0.0.1:8787 and open a browser
    python tools/danmaku_preview.py --no-open --port 9000

Data comes from `preview/data/`. If it is missing or stale:
    tools\\gradle_task.ps1 exportDanmakuPreview
    tools\\gradle_task.ps1 checkDanmakuPreview     # compare only, never writes
"""
import argparse
import functools
import http.client
import http.server
import json
import pathlib
import re
import urllib.parse
import webbrowser

ROOT = pathlib.Path(__file__).resolve().parent.parent
PAGE = "/preview/index.html"
API = "/api/playtest/v1"
PLAYTEST_OUTPUT = ROOT / "build/agent-temp/danmaku-playtest"


class Handler(http.server.SimpleHTTPRequestHandler):
    """No caching: a fresh bake must show up on reload."""

    def do_GET(self):
        if self.path.startswith(API):
            self._playtest_request()
            return
        if self.path.split("?", 1)[0] in ("/preview/index", "/"):
            query = "?" + self.path.split("?", 1)[1] if "?" in self.path else ""
            self.send_response(302)
            self.send_header("Location", PAGE + query)
            self.end_headers()
            return
        super().do_GET()

    def do_POST(self):
        if not self.path.startswith(API):
            self.send_error(405, "POST is only supported by the playtest API")
            return
        self._playtest_request()

    def do_DELETE(self):
        if not self.path.startswith(API):
            self.send_error(405, "DELETE is only supported by the playtest API")
            return
        self._playtest_request()

    def send_head(self):
        # The capability descriptor and raw diagnostic journals are never static assets.
        target = pathlib.Path(self.translate_path(self.path)).resolve()
        protected = PLAYTEST_OUTPUT.resolve()
        if target == protected or protected in target.parents:
            self.send_error(403, "Playtest records require the authenticated API")
            return None
        return super().send_head()

    def _json(self, status, value):
        if "error" in value and "message" not in value["error"]:
            value["error"]["message"] = value["error"]["code"].lower().replace("_", " ")
        data = json.dumps(value, ensure_ascii=True, separators=(",", ":")).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        self.wfile.write(data)

    def _playtest_request(self):
        # Read a bounded body before policy rejection so Windows can deliver the HTTP error
        # instead of resetting a socket that still contains the sender's small JSON body.
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            self._json(400, {"error": {"code": "INVALID_LENGTH"}})
            return
        budget = 4 * 1024 * 1024 if re.fullmatch(r"/api/playtest/v1/sessions/[a-f0-9-]{36}/capture", self.path) else 65536
        if length < 0 or length > budget:
            # Windows may reset a socket closed with an unread body before the 413 reaches
            # the client. Drain at most the operation budget plus its first overflow byte;
            # a forged Content-Length with no body must still receive a prompt rejection.
            self.close_connection = True
            self.connection.settimeout(0.25)
            remaining = min(max(length, 0), budget + 1)
            try:
                while remaining:
                    chunk = self.rfile.read1(min(remaining, 65536))
                    if not chunk:
                        break
                    remaining -= len(chunk)
            except OSError:
                pass
            self._json(413, {"error": {"code": "REQUEST_TOO_LARGE"}})
            return
        if self.headers.get("Transfer-Encoding") is not None:
            self._json(400, {"error": {"code": "INVALID_TRANSFER_ENCODING"}})
            return
        self.connection.settimeout(20)
        try:
            data = self.rfile.read(length) if length else None
        except OSError:
            self._json(408, {"error": {"code": "REQUEST_TIMEOUT"}})
            return
        if data is not None and len(data) != length:
            self._json(400, {"error": {"code": "INVALID_LENGTH"}})
            return
        config = getattr(self.server, "playtest", None)
        if not config:
            self._json(503, {"error": {"code": "PLAYTEST_UNAVAILABLE"}})
            return
        port = self.server.server_address[1]
        if self.headers.get("Host") not in (f"127.0.0.1:{port}", f"localhost:{port}"):
            self._json(403, {"error": {"code": "HOST_REJECTED"}})
            return
        origin = self.headers.get("Origin")
        if (origin is not None and origin != config["origin"]
                or self.headers.get("Sec-Fetch-Site") == "cross-site"):
            self._json(403, {"error": {"code": "ORIGIN_REJECTED"}})
            return
        if self.path == API + "/connection" and self.command == "GET":
            self._json(200, {"version": 1, "token": config["token"]})
            return
        if not re.fullmatch(r"/api/playtest/v1(?:/[A-Za-z0-9-]+)*", self.path):
            self._json(400, {"error": {"code": "INVALID_PATH"}})
            return
        if self.headers.get("X-Playtest-Token") != config["token"]:
            self._json(401, {"error": {"code": "UNAUTHORIZED"}})
            return
        headers = {"X-Playtest-Token": config["token"], "Origin": config["origin"]}
        if self.headers.get("X-Playtest-Role") == "DIAGNOSTIC":
            headers["X-Playtest-Role"] = "DIAGNOSTIC"
        if self.headers.get("Content-Type"):
            headers["Content-Type"] = self.headers["Content-Type"]
        backend = urllib.parse.urlsplit(config["url"])
        connection = http.client.HTTPConnection("127.0.0.1", backend.port, timeout=20)
        try:
            connection.request(self.command, self.path, body=data, headers=headers)
            response = connection.getresponse()
            payload = response.read(16 * 1024 * 1024 + 1)
            if len(payload) > 16 * 1024 * 1024:
                self._json(502, {"error": {"code": "BACKEND_RESPONSE_BUDGET"}})
                return
            self.send_response(response.status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(payload)))
            self.send_header("X-Content-Type-Options", "nosniff")
            self.end_headers()
            self.wfile.write(payload)
        except (OSError, http.client.HTTPException):
            self._json(502, {"error": {"code": "PLAYTEST_DISCONNECTED"}})
        finally:
            connection.close()

    def end_headers(self):
        self.send_header("Cache-Control", "no-store")
        super().end_headers()

    def log_message(self, fmt, *args):
        message = fmt % args
        # Keep the console quiet unless something is actually broken.
        if " 404 " in message or " 500 " in message:
            super().log_message(fmt, *args)


def main():
    parser = argparse.ArgumentParser(description="Serve the danmaku preview site.")
    parser.add_argument("--port", type=int, default=8787)
    parser.add_argument("--no-open", action="store_true")
    parser.add_argument("--playtest", action="store_true", help="enable the authenticated local playtest proxy")
    parser.add_argument("--playtest-connection", type=pathlib.Path,
                        help="connection descriptor under build/agent-temp/danmaku-playtest")
    args = parser.parse_args()

    config = None
    if args.playtest or args.playtest_connection:
        descriptor = args.playtest_connection or PLAYTEST_OUTPUT / "service/connection.json"
        try:
            config = load_playtest_connection(descriptor, args.port)
        except (OSError, ValueError) as error:
            parser.error(str(error))

    handler = functools.partial(Handler, directory=str(ROOT))
    with http.server.ThreadingHTTPServer(("127.0.0.1", args.port), handler) as server:
        server.playtest = config
        url = "http://127.0.0.1:%d%s" % (args.port, PAGE)
        print("danmaku preview : %s" % url)
        print("baked data      : preview/data/  (missing or stale -> exportDanmakuPreview)")
        if config:
            print("playtest proxy  : /api/playtest/v1 (M4 synthetic; open ?mode=playtest&card=rumia:1)")
        if not args.no_open:
            webbrowser.open(url)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            print("\nstopped")


def load_playtest_connection(path, port):
    path = path.resolve()
    root = PLAYTEST_OUTPUT.resolve()
    if not path.is_relative_to(root):
        raise ValueError("playtest connection descriptor must be under build/agent-temp/danmaku-playtest")
    config = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(config, dict):
        raise ValueError("playtest connection descriptor must be an object")
    if config.get("version") != 1:
        raise ValueError("unsupported playtest connection version")
    if not re.fullmatch(r"http://127\.0\.0\.1:[0-9]{1,5}", config.get("url", "")):
        raise ValueError("playtest backend must be an explicit 127.0.0.1 HTTP endpoint")
    backend = urllib.parse.urlsplit(config["url"])
    if not backend.port or backend.port > 65535:
        raise ValueError("invalid playtest backend port")
    if config.get("origin") != f"http://127.0.0.1:{port}":
        raise ValueError("playtest proxy port differs from the authority's allowed origin")
    if not re.fullmatch(r"[a-f0-9-]{36}", config.get("token", "")):
        raise ValueError("invalid local capability descriptor")
    return config


if __name__ == "__main__":
    main()
