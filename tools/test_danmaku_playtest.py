"""Local proxy and v1 contract checks. Uses only disposable loopback servers."""
import functools
import hashlib
import http.client
import http.server
import json
import pathlib
import sys
import tempfile
import threading
import unittest
import uuid

sys.dont_write_bytecode = True
from danmaku_preview import API, Handler, PLAYTEST_OUTPUT, ROOT, load_playtest_connection


class Backend(http.server.BaseHTTPRequestHandler):
    calls = []

    def do_GET(self):
        self._respond()

    def do_POST(self):
        self._respond()

    def _respond(self):
        data = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        self.server.calls.append((self.command, self.path, self.headers.get("X-Playtest-Token"), data))
        self.server.last_viewer_role = self.headers.get("X-Playtest-Role")
        body = b'{"backend":true}'
        self.send_response(200)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *_args):
        pass


class ProxyTest(unittest.TestCase):
    def setUp(self):
        self.backend = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Backend)
        self.backend.calls = []
        self.proxy = http.server.ThreadingHTTPServer(("127.0.0.1", 0), functools.partial(Handler, directory=str(ROOT)))
        self.origin = f"http://127.0.0.1:{self.proxy.server_port}"
        self.token = str(uuid.uuid4())
        self.config = {"version": 1, "origin": self.origin, "token": self.token,
                       "url": f"http://127.0.0.1:{self.backend.server_port}"}
        self.proxy.playtest = self.config
        self.threads = []
        for server in (self.backend, self.proxy):
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            self.threads.append(thread)

    def tearDown(self):
        for server in (self.proxy, self.backend):
            server.shutdown()
            server.server_close()
        for thread in self.threads:
            thread.join(timeout=5)

    def request(self, method, path, body=None, headers=None):
        connection = http.client.HTTPConnection("127.0.0.1", self.proxy.server_port, timeout=5)
        try:
            connection.request(method, path, body=body, headers=headers or {})
            response = connection.getresponse()
            return response.status, response.read(), dict(response.getheaders())
        finally:
            connection.close()

    def test_same_origin_bootstrap_and_authenticated_forwarding(self):
        status, body, headers = self.request("GET", API + "/connection", headers={"Origin": self.origin})
        self.assertEqual(200, status)
        self.assertEqual(self.token, json.loads(body)["token"])
        self.assertEqual("no-store", headers["Cache-Control"])
        status, _, _ = self.request("POST", API + "/sessions", b"{}",
                                    {"Origin": self.origin, "Content-Type": "application/json", "X-Playtest-Token": self.token})
        self.assertEqual(200, status)
        self.assertEqual([( "POST", API + "/sessions", self.token, b"{}")], self.backend.calls)

    def test_missing_token_and_cross_origin_bootstrap_do_not_reach_backend(self):
        self.assertEqual(401, self.request("POST", API + "/sessions", b"{}")[0])
        self.assertEqual(403, self.request("GET", API + "/connection", headers={"Origin": "https://example.com"})[0])
        self.assertEqual(403, self.request("GET", API + "/connection", headers={"Sec-Fetch-Site": "cross-site"})[0])
        self.assertEqual([], self.backend.calls)

    def test_recording_reads_keep_the_explicit_diagnostic_viewer_role(self):
        status, _, _ = self.request("GET", API + "/recordings/" + str(uuid.uuid4()) + "/manifest",
                                    headers={"X-Playtest-Token": self.token, "X-Playtest-Role": "DIAGNOSTIC"})
        self.assertEqual(200, status)
        self.assertEqual("DIAGNOSTIC", self.backend.last_viewer_role)

    def test_payload_budget_and_encoded_paths_are_rejected(self):
        auth = {"X-Playtest-Token": self.token, "Content-Type": "application/json"}
        for _ in range(5):
            self.assertEqual(413, self.request("POST", API + "/sessions", b" " * 65537, auth)[0])
        self.assertEqual(400, self.request("GET", API + "/sessions/%2e%2e", headers=auth)[0])
        self.assertEqual([], self.backend.calls)

    def test_connection_descriptor_is_not_a_static_asset(self):
        status, _, _ = self.request("GET", "/build/agent-temp/danmaku-playtest/service/connection.json")
        self.assertEqual(403, status)

    def test_capture_byte_budget_is_scoped_to_the_authenticated_capture_resource(self):
        auth = {"X-Playtest-Token": self.token, "Content-Type": "application/json"}
        path = API + "/sessions/" + str(uuid.uuid4()) + "/capture"
        self.assertEqual(200, self.request("POST", path, b" " * 70000, auth)[0])
        self.assertEqual(413, self.request("POST", path.replace("/capture", "/step"), b"", {**auth, "Content-Length": "70000"})[0])
        self.assertEqual(413, self.request("POST", path, b"", {**auth, "Content-Length": str(4 * 1024 * 1024 + 1)})[0])
        self.assertEqual(1, len(self.backend.calls))

    def test_default_static_server_explicitly_reports_missing_backend(self):
        self.proxy.playtest = None
        self.assertEqual(503, self.request("GET", API + "/capabilities")[0])
        status, body, _ = self.request("GET", "/preview/index.html")
        self.assertEqual(200, status)
        self.assertIn(b"<html", body)

    def test_descriptor_only_accepts_loopback_and_the_matching_origin(self):
        path_root = PLAYTEST_OUTPUT / "proxy-tests"
        path_root.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=path_root) as directory:
            path = pathlib.Path(directory) / "connection.json"
            path.write_text(json.dumps(self.config), encoding="utf-8")
            self.assertEqual(self.config, load_playtest_connection(path, self.proxy.server_port))
            path.write_text(json.dumps({**self.config, "url": "http://example.com:8788"}), encoding="utf-8")
            with self.assertRaises(ValueError):
                load_playtest_connection(path, self.proxy.server_port)
            with self.assertRaises(ValueError):
                load_playtest_connection(ROOT / "AGENTS.md", self.proxy.server_port)


class SchemaTest(unittest.TestCase):
    def test_strategy_and_sampled_perception_contracts(self):
        try:
            import jsonschema
        except ImportError:
            self.skipTest("Optional schema validation needs jsonschema")
        schema = json.loads((ROOT / "tools/data/danmaku_playtest_strategy.schema.json").read_text(encoding="utf-8"))
        jsonschema.Draft202012Validator.check_schema(schema)
        config = jsonschema.Draft202012Validator(schema)
        for kind in ("stationary", "local_2m", "visible_reactive", "personal_only"):
            config.validate({"version": 1, "kind": kind, "holdTicks": 4})
        with self.assertRaises(jsonschema.ValidationError):
            config.validate({"version": 1, "kind": "local_2m", "feet": [0, 80, 14]})
        perception = jsonschema.Draft202012Validator({"$schema": schema["$schema"], "$defs": schema["$defs"], "$ref": "#/$defs/perception"})
        sample = {"version": 1, "visibility": "GPU_NEAREST_FRAGMENT_PROXY_V1", "current": {
            "tick": 8, "frameId": "current", "primitives": [{"token": "visible", "kind": "body", "position": [0, 80, 8], "visualHalf": .2}]}}
        perception.validate(sample)
        sample["current"]["primitives"][0]["futureTick"] = 20
        with self.assertRaises(jsonschema.ValidationError):
            perception.validate(sample)

    def test_schema_and_local_journals(self):
        try:
            import jsonschema
        except ImportError:
            self.skipTest("Optional JSON Schema check needs jsonschema; Java record/schema checks run in checkDanmakuPlaytest")
        schema = json.loads((ROOT / "tools/data/danmaku_playtest.schema.json").read_text(encoding="utf-8"))
        jsonschema.Draft202012Validator.check_schema(schema)
        evidence_schema = json.loads((ROOT / "tools/data/danmaku_playtest_evidence.schema.json").read_text(encoding="utf-8"))
        jsonschema.Draft202012Validator.check_schema(evidence_schema)
        current_hash = hashlib.sha256(json.dumps(schema, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode("utf-8")).hexdigest()
        samples = [path for path in (PLAYTEST_OUTPUT / "tests").glob("*/*/manifest.json")
                   # recording-* fixtures deliberately alter manifests and blocks to test corruption handling.
                   if not path.parent.parent.name.startswith("recording-")
                   and json.loads(path.read_text(encoding="utf-8")).get("schemaHash") == current_hash]
        self.assertTrue(samples, "Run checkDanmakuPlaytest for the current schema before the schema check")
        for path in samples:
            validator = jsonschema.Draft202012Validator({**schema, "$ref": "#/$defs/manifest"})
            validator.validate(json.loads(path.read_text(encoding="utf-8")))
            manifest = json.loads(path.read_text(encoding="utf-8"))
            if manifest.get("recordingLevel") == "M3_REPLAY":
                jsonschema.Draft202012Validator({**evidence_schema, "$ref": "#/$defs/evidence"}).validate(manifest["evidence"])
        create = jsonschema.Draft202012Validator({**schema, "$ref": "#/$defs/create"})
        create.validate({"version": 1, "owner": "rumia", "card": 1})
        peer = {"initial": {"feet": {"x": 8, "y": 80, "z": 2}}, "script": "JOINT"}
        for n in (0, 1, 4):
            create.validate({"version": 1, "owner": "rumia", "card": 1, "bossPath": "SWAY_160_V1", "companions": [peer]*n})
        with self.assertRaises(jsonschema.ValidationError):
            create.validate({"version": 1, "owner": "rumia", "card": 1, "companions": [peer]*2})
        with self.assertRaises(jsonschema.ValidationError):
            create.validate({"version": 1, "owner": "rumia", "card": 1, "output": "../../escape"})


if __name__ == "__main__":
    unittest.main()
