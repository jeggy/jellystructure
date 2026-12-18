#!/usr/bin/env python3
"""DEB-8874 (DEB-8850, FR-17.1, FR-17.2) -- the sandbox's exec daemon.

The backend has no Docker socket and the sandbox has no network, so the two talk over one unix socket in a shared directory: the backend sends
`POST /exec`, `/write` and `/clean` as JSON, one request per connection. Standard library only.

The daemon enforces the workspace rules itself as well, because the backend is not the only thing that could write to that socket: a workspace is a
plain name under /work, a path never leaves it, a command stops at its time limit with its whole process group, and a workspace over its disk cap takes
no more commands.
"""
import json
import os
import re
import shutil
import signal
import socketserver
import subprocess
import sys
import threading
import time

SOCKET = os.environ.get("SANDBOX_EXEC_SOCKET", "/run/sandbox/exec.sock")
WORK = os.environ.get("SANDBOX_WORK", "/work")
CA = os.environ.get("SANDBOX_CA", "/opt/sandbox/ca/ca.pem")
PROXY = os.environ.get("SANDBOX_PROXY", "http://127.0.0.1:3128")
OUTPUT_BYTES = 30_000
MAX_TIMEOUT = 1800
MAX_FILE = 200_000
WORKSPACE_CAP = int(os.environ.get("SANDBOX_WORKSPACE_BYTES", str(2 * 1024 ** 3)))
TOTAL_CAP = int(os.environ.get("SANDBOX_TOTAL_BYTES", str(10 * 1024 ** 3)))
SESSION_DIR = os.environ.get("SANDBOX_SESSION_DIR", "/tmp/session")
SESSION_FILE = os.path.join(SESSION_DIR, "cookies.txt")
NAME = re.compile(r"^[A-Za-z0-9_-]{1,70}$")
LOCK = threading.Lock()  # one command at a time: the investigation is one conversation


def du(path):
    total = 0
    for root, _dirs, files in os.walk(path):
        for f in files:
            try:
                total += os.lstat(os.path.join(root, f)).st_size
            except OSError:
                pass
    return total


def workspace_path(name):
    if not isinstance(name, str) or not NAME.match(name):
        raise ValueError("a workspace is a plain name")
    return os.path.join(WORK, name)


def prepare(ws):
    """Creates the workspace and its home, with the sandbox's own certificate authority in the browser's store."""
    home = os.path.join(ws, ".home")
    os.makedirs(home, exist_ok=True)
    nss = os.path.join(home, ".pki", "nssdb")
    if not os.path.isdir(nss) and os.path.exists(CA):
        os.makedirs(nss, exist_ok=True)
        db = "sql:" + nss
        subprocess.run(["certutil", "-d", db, "-N", "--empty-password"], check=False, capture_output=True)
        subprocess.run(["certutil", "-d", db, "-A", "-t", "C,,", "-n", "sandbox", "-i", CA], check=False, capture_output=True)
    return home


def environment(home):
    bundle = "/etc/ssl/certs/ca-certificates.crt"
    env = {
        "HOME": home,
        "USER": "sandbox",
        "LANG": "C.UTF-8",
        "TMPDIR": "/tmp",
        "PATH": f"{home}/.local/bin:{home}/.npm-global/bin:{home}/node_modules/.bin:/opt/venv/bin:/usr/local/bin:/usr/bin:/bin",
        "NODE_USE_ENV_PROXY": "1",
        "NODE_NO_WARNINGS": "1",
        "PYTHONUSERBASE": f"{home}/.local",
        "PIP_DISABLE_PIP_VERSION_CHECK": "1",
        "npm_config_prefix": f"{home}/.npm-global",
        "npm_config_cache": f"{home}/.npm",
        "PLAYWRIGHT_BROWSERS_PATH": "/opt/pw",
        "SSL_CERT_FILE": bundle,
        "REQUESTS_CA_BUNDLE": bundle,
        "CURL_CA_BUNDLE": bundle,
        "NODE_EXTRA_CA_CERTS": CA,
        "NO_PROXY": "",
        "no_proxy": "",
    }
    for k in ("HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "http_proxy", "https_proxy", "all_proxy"):
        env[k] = PROXY
    return env


def run(body):
    ws = workspace_path(body.get("workspace"))
    command = body.get("command")
    if not isinstance(command, str) or not command.strip():
        return {"error": "no command"}
    timeout = max(1, min(int(body.get("timeout") or 300), MAX_TIMEOUT))
    session = body.get("session")
    if session is not None and not isinstance(session, str):
        return {"error": "session is a text"}
    home = prepare(ws)
    if du(ws) > WORKSPACE_CAP:
        return {"exit": 1, "output": "the workspace is over its disk limit (%d MB); delete files before running anything else\n" % (WORKSPACE_CAP // 1024 ** 2)}
    if du(WORK) > TOTAL_CAP:
        return {"exit": 1, "output": "the sandbox's disk limit is reached; delete files before running anything else\n"}
    with LOCK:
        # DEB-8876 (FR-17.6) -- the site's session exists for this one command: written under the lock, removed under the lock, so no other command can read it.
        if session is not None:
            place_session(session)
        try:
            return run_locked(ws, home, command, timeout)
        finally:
            if session is not None:
                remove_session()


def place_session(text):
    os.makedirs(SESSION_DIR, mode=0o700, exist_ok=True)
    fd = os.open(SESSION_FILE, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as f:
        f.write(text)


def remove_session():
    shutil.rmtree(SESSION_DIR, ignore_errors=True)


def run_locked(ws, home, command, timeout):
    proc = subprocess.Popen(
        ["bash", "-c", command], cwd=ws, env=environment(home), stdin=subprocess.DEVNULL,
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, start_new_session=True,
    )
    fired = []

    def stop():
        fired.append(True)
        kill(proc)

    timer = threading.Timer(timeout, stop)
    timer.start()
    chunks = []
    kept = 0
    try:
        while True:
            data = proc.stdout.read1(65536)
            if not data:
                break
            chunks.append(data)
            kept += len(data)
            while kept - len(chunks[0]) >= OUTPUT_BYTES and len(chunks) > 1:
                kept -= len(chunks.pop(0))
    finally:
        timer.cancel()
    proc.wait()
    timed_out = bool(fired)
    kill(proc)  # a command that left a child behind does not leave it running
    out = b"".join(chunks)[-OUTPUT_BYTES:].decode("utf-8", "replace")
    over = du(ws) > WORKSPACE_CAP
    if over:
        out += "\n[the workspace is now over its disk limit]\n"
    return {"exit": None if timed_out else proc.returncode, "output": out, "timed_out": timed_out}


def kill(proc):
    try:
        os.killpg(proc.pid, signal.SIGKILL)
    except (ProcessLookupError, PermissionError):
        pass


def write(body):
    ws = workspace_path(body.get("workspace"))
    path = body.get("path")
    text = body.get("text")
    if not isinstance(path, str) or not isinstance(text, str):
        return {"error": "write_file needs a path and a text"}
    data = text.encode("utf-8")
    if len(data) > MAX_FILE:
        return {"error": "A file is at most 200 kB."}
    if path.startswith("/") or "\0" in path or any(p in ("", "..") for p in path.split("/")):
        return {"error": "write_file writes inside the workspace only: give a relative path, such as script.py"}
    prepare(ws)
    target = os.path.realpath(os.path.join(ws, path))
    if os.path.commonpath([os.path.realpath(ws), target]) != os.path.realpath(ws):
        return {"error": "write_file writes inside the workspace only: give a relative path, such as script.py"}
    if du(ws) + len(data) > WORKSPACE_CAP:
        return {"error": "the workspace is over its disk limit"}
    os.makedirs(os.path.dirname(target), exist_ok=True)
    with open(target, "wb") as f:
        f.write(data)
    return {"ok": True}


def clean(body):
    ws = workspace_path(body.get("workspace"))
    shutil.rmtree(ws, ignore_errors=True)
    return {"ok": True}


ROUTES = {"/exec": run, "/write": write, "/clean": clean}

PULL_CAP = int(os.environ.get("SANDBOX_PULL_BYTES", str(2 * 1024 ** 3)))


def pull_target(body):
    """The regular file a script left in the workspace (FR-17.4), or an error: never a link out of it, never anything that is not a plain file."""
    ws = workspace_path(body.get("workspace"))
    path = body.get("path")
    if not isinstance(path, str) or path.startswith("/") or "\0" in path or any(p in ("", "..") for p in path.split("/")):
        return None, "a file is named by a path inside the workspace"
    target = os.path.realpath(os.path.join(ws, path))
    if os.path.commonpath([os.path.realpath(ws), target]) != os.path.realpath(ws):
        return None, "a file is named by a path inside the workspace"
    if not os.path.isfile(target):
        return None, "the script left no file at the staging path"
    if os.path.getsize(target) > PULL_CAP:
        return None, "the file is over the %d MB that may leave the sandbox" % (PULL_CAP // 1024 ** 2)
    return target, None


class Handler(socketserver.StreamRequestHandler):
    def handle(self):
        try:
            line = self.rfile.readline(16384).decode("latin-1").strip()
            method, route, _ = line.split(" ", 2)
            length = 0
            while True:
                h = self.rfile.readline(16384).decode("latin-1").strip()
                if not h:
                    break
                if h.lower().startswith("content-length:"):
                    length = int(h.split(":", 1)[1])
            if method == "GET" and route == "/health":
                return self.reply(200, {"ok": True})
            if method == "POST" and route == "/pull":
                return self.pull(json.loads(self.rfile.read(min(length, 1_000_000)) or b"{}"))
            fn = ROUTES.get(route) if method == "POST" else None
            if fn is None:
                return self.reply(404, {"error": "not found"})
            body = json.loads(self.rfile.read(min(length, 1_000_000)) or b"{}")
            self.reply(200, fn(body))
        except (ValueError, KeyError) as e:
            self.reply(400, {"error": str(e)})
        except Exception as e:  # the daemon outlives any one request
            self.reply(500, {"error": "%s: %s" % (type(e).__name__, e)})

    def pull(self, body):
        target, why = pull_target(body)
        if target is None:
            return self.reply(404, {"error": why})
        size = os.path.getsize(target)
        self.wfile.write(b"HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % size)
        sent = 0
        with open(target, "rb") as f:
            while sent < size:
                chunk = f.read(min(1 << 20, size - sent))
                if not chunk:
                    break
                self.wfile.write(chunk)
                sent += len(chunk)

    def reply(self, status, obj):
        data = json.dumps(obj).encode()
        self.wfile.write(b"HTTP/1.1 %d X\r\nContent-Type: application/json\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % (status, len(data)) + data)


class Server(socketserver.ThreadingMixIn, socketserver.UnixStreamServer):
    daemon_threads = True


def main():
    os.makedirs(os.path.dirname(SOCKET), exist_ok=True)
    os.makedirs(WORK, exist_ok=True)
    try:
        os.unlink(SOCKET)
    except FileNotFoundError:
        pass
    server = Server(SOCKET, Handler)
    os.chmod(SOCKET, 0o660)
    print("sandboxd: listening on", SOCKET, flush=True)
    server.serve_forever()


if __name__ == "__main__":
    sys.exit(main())
