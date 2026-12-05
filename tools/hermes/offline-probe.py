"""Exercise actual upstream CLI against a fake local model, with Docker network disabled.
This is not a benchmark or proof that Hermes runs under Android proot.
"""
import json
import os
import pathlib
import shutil
import subprocess
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

MODEL = "local/qualification-model"
KEY = "qualification-key-not-a-secret"
MARKER = "SERVERDROID_OFFLINE_PROBE_OK"
calls = []

class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def send_json(self, payload, status=200):
        raw = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self):
        if self.path == "/v1/models":
            self.send_json({"object": "list", "data": [{"id": MODEL, "object": "model", "owned_by": "fixture", "context_length": 65536}]})
        else:
            self.send_json({"error": {"message": "Unsupported test route"}}, 404)

    def do_POST(self):
        if self.path != "/v1/chat/completions" or self.headers.get("Authorization") != f"Bearer {KEY}":
            self.send_json({"error": {"message": "Wrong endpoint or key"}}, 401)
            return
        length = int(self.headers.get("Content-Length", "0"))
        if not 0 < length <= 2_000_000:
            self.send_json({"error": {"message": "Invalid body"}}, 400)
            return
        body = json.loads(self.rfile.read(length))
        if body.get("model") != MODEL:
            self.send_json({"error": {"message": "Unexpected model"}}, 400)
            return
        calls.append(body)
        common = {"id": "probe", "created": int(time.time()), "model": MODEL}
        if body.get("stream"):
            frames = [
                dict(common, object="chat.completion.chunk", choices=[{"index": 0, "delta": {"role": "assistant", "content": MARKER}, "finish_reason": None}]),
                dict(common, object="chat.completion.chunk", choices=[{"index": 0, "delta": {}, "finish_reason": "stop"}]),
            ]
            raw = ("".join("data: " + json.dumps(x) + "\n\n" for x in frames) + "data: [DONE]\n\n").encode()
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)
        else:
            self.send_json(dict(common, object="chat.completion", choices=[{"index": 0, "message": {"role": "assistant", "content": MARKER}, "finish_reason": "stop"}], usage={"prompt_tokens": 100, "completion_tokens": 10, "total_tokens": 110}))

def main():
    assert shutil.which("hermes"), "Hermes executable missing"
    server = ThreadingHTTPServer(("127.0.0.1", 8092), Handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        home = pathlib.Path(os.environ["HERMES_HOME"])
        config = home / "config.yaml"
        config.write_text(json.dumps({"model": {"default": MODEL, "provider": "custom",
            "base_url": "http://127.0.0.1:8092/v1", "api_key": KEY, "context_length": 65536},
            "approvals": {"single_query_mode": "deny"}}))
        config.chmod(0o600)
        completed = subprocess.run(["hermes", "chat", "--safe-mode", "--oneshot", "--provider", "custom",
            "--base-url", "http://127.0.0.1:8092/v1", "--model", MODEL, "-q", "Reply with the test marker."],
            stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
            text=True, timeout=180)
        print(completed.stdout[-10000:])
        assert completed.returncode == 0, "CLI failed"
        assert calls, "No authenticated request reached the local endpoint"
        assert MARKER in completed.stdout, "No local response surfaced"
        print("Hermes CLI local protocol test passed; real model and Android still unqualified.")
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5)

if __name__ == "__main__":
    main()
