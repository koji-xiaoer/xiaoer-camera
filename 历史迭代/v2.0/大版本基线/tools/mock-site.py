#!/usr/bin/env python3
"""Tiny local stand-in for the parts of the site API used by the mod.

This is only a development fixture. It accepts the test-only credentials
tester/secret and stores nothing on disk.
"""

import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

SESSION = "mock-session"
PORT = 18080
uploads = 0


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_args):
        pass

    def _send(self, code, payload, headers=None):
        body = json.dumps(payload, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        for name, value in (headers or {}).items():
            self.send_header(name, value)
        self.end_headers()
        self.wfile.write(body)

    def _has_session(self):
        return f"session={SESSION}" in self.headers.get("Cookie", "")

    def do_GET(self):
        if self.path.split("?", 1)[0] == "/api/session_check":
            if self._has_session():
                self._send(200, {"status": "OK", "player": "tester"})
            else:
                self._send(200, {"status": "EXPIRED"})
        else:
            self._send(404, {"status": "ERROR", "msg": "not found"})

    def do_POST(self):
        global uploads
        path = self.path.split("?", 1)[0]
        body = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        if path == "/api/player_login":
            try:
                data = json.loads(body)
            except Exception:
                data = {}
            if data.get("username") == "tester" and data.get("password") == "secret":
                self._send(200, {"status": "SUCCESS", "username": "tester"},
                           {"Set-Cookie": f"session={SESSION}; Path=/; HttpOnly"})
            else:
                self._send(200, {"status": "ERROR", "msg": "账号或密码错误"})
        elif path == "/api/player_logout":
            self._send(200, {"status": "SUCCESS"}, {"Set-Cookie": "session=; Path=/; Max-Age=0"})
        elif path == "/api/isles/upload_media":
            if not self._has_session():
                self._send(401, {"status": "LOGIN_REQUIRED", "msg": "login required"})
            elif b'name="image"' not in body:
                self._send(400, {"status": "ERROR", "msg": "missing image"})
            else:
                uploads += 1
                self._send(200, {"status": "SUCCESS", "filename": f"site-{uploads}.jpg"})
        elif path == "/api/isles/upload_media_chunk":
            if not self._has_session():
                self._send(401, {"status": "LOGIN_REQUIRED", "msg": "login required"})
            else:
                self._send(200, {"status": "SUCCESS", "filename": "chunk.jpg"})
        elif path == "/api/isles/post":
            if not self._has_session():
                self._send(401, {"status": "LOGIN_REQUIRED", "msg": "login required"})
            else:
                self._send(200, {"status": "SUCCESS"})
        else:
            self._send(404, {"status": "ERROR", "msg": "not found"})


if __name__ == "__main__":
    print(f"Mock site listening on http://127.0.0.1:{PORT} (test credentials only)")
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
