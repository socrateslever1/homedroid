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
import urllib.request
import urllib.error
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

MODEL = "local/qualification-model"
KEY = "qualification-key-not-a-secret"
MARKER = "SERVERDROID_OFFLINE_PROBE_OK"
calls = []
context_length = int(os.environ.get("HERMES_PROBE_CONTEXT", "65536"))
assert context_length in (4096, 65536)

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
        if self.headers.get("Authorization") != f"Bearer {KEY}":
            self.send_json({"error": {"message": "Wrong key"}}, 401)
            return
        if self.path == "/v1/models":
            self.send_json({"object": "list", "data": [{"id": MODEL, "object": "model", "owned_by": "fixture", "context_length": context_length}]})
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

def cli_probe(label, arguments):
    before = len(calls)
    completed = subprocess.run(
        ["hermes", "chat", "--oneshot", "--max-turns", "2", "--run-budget", "90", *arguments,
         "-q", "Reply with the test marker."],
        stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        text=True, timeout=150,
    )
    print(f"{label} (context={context_length}, exit={completed.returncode})")
    print(completed.stdout[-10000:])
    return completed.returncode == 0 and len(calls) > before and MARKER in completed.stdout

def main():
    assert shutil.which("hermes"), "Hermes executable missing"
    server = ThreadingHTTPServer(("127.0.0.1", 8092), Handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        url = "http://127.0.0.1:8092/v1"
        # Match the real bridge: both endpoints require authentication.
        try:
            urllib.request.urlopen(url + "/models", timeout=5)
            raise AssertionError("Unauthenticated model listing accepted")
        except urllib.error.HTTPError as exc:
            assert exc.code == 401
        with urllib.request.urlopen(urllib.request.Request(url + "/models",
                headers={"Authorization": f"Bearer {KEY}"}), timeout=5) as response:
            assert json.load(response)["data"][0]["context_length"] == context_length
        home = pathlib.Path(os.environ["HERMES_HOME"])
        config = home / "config.yaml"
        config.write_text(json.dumps({"model": {"default": MODEL, "provider": "custom",
            "base_url": url, "api_key": KEY, "context_length": context_length},
            "approvals": {"single_query_mode": "deny"}}))
        config.chmod(0o600)
        # Safe mode deliberately ignores config.yaml: pass the fake test key explicitly.
        explicit = cli_probe("Explicit credentials", ["--safe-mode", "--provider", "custom",
            "--base-url", url, "--api-key", KEY, "--model", MODEL])
        # Validate the configuration exported by ServerDroid independently, without
        # passing credentials or provider overrides on the command line.
        configured = cli_probe("Exported config", ["--ignore-rules"])
        if context_length == 65536:
            assert explicit and configured, "Local CLI protocol or exported configuration failed"
            print("PASS: both Hermes local protocol routes with a simulated 64k model.")
        else:
            print("LOW_CONTEXT_RESULT=" + ("PASS" if explicit and configured else "NOT_QUALIFIED"))
            if not (explicit and configured):
                raise SystemExit(2)
        print("No external network; simulated inference only. Android and real model remain unqualified.")
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5)

if __name__ == "__main__":
    main()
