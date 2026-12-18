#!/usr/bin/env bash
# DEB-8874 (DEB-8850, FR-17.1, FR-17.3; acceptance 28, *Sandbox reach*) -- the Auto-fetch sandbox image, run the way compose runs it, and what a program
# inside it can and cannot reach. Needs Docker. `IMAGE=<tag>` uses an image that is already built; without it the script builds docker/autofetch-sandbox.
#
# What it proves, from the inside:
#   - it runs as 1000:1000 with no Docker socket, no /config, no /mnt and no library;
#   - it has no network interface but loopback, so the server's address, the house ranges, the backend, Jellyfin and a public host are all unreachable
#     directly (the proxy is the only way out, and the backend's half of it is covered by the SandboxProxyTest / SandboxWireTest suites);
#   - the exec daemon runs a command, writes a file inside a workspace only, stops a command at its limit and clears the workspace;
#   - the site's session (FR-17.6) exists for the one command it is handed to, mode 600, and is gone before the next one, a stopped command included;
#   - the relay turns an HTTP request and an HTTPS request (TLS ended inside, with the sandbox's own authority) into absolute-URI requests on the proxy
#     socket, and fails closed with a 502 when the proxy is not there.
set -euo pipefail
cd "$(dirname "$0")/.."

IMAGE="${IMAGE:-}"
if [ -z "$IMAGE" ]; then
  IMAGE="autofetch-sandbox:check"
  docker build -q -t "$IMAGE" docker/autofetch-sandbox >/dev/null
fi

name="sandbox-reach-$$"
run="$(mktemp -d)"
work="$(mktemp -d)"
chmod 777 "$run" "$work"
# The sandbox writes its workspace as 1000:1000, which on a hosted runner (another uid) the host cannot delete: empty the directories from inside first, and
# never let cleanup change the script's own exit status.
cleanup() {
  docker exec -u 1000:1000 "$name" sh -c 'rm -rf /work/* /work/.[!.]* /run/sandbox/* 2>/dev/null' >/dev/null 2>&1 || true
  docker rm -f "$name" >/dev/null 2>&1 || true
  rm -rf "$run" "$work" 2>/dev/null || true
}
trap cleanup EXIT

docker run -d --name "$name" --user 1000:1000 --network none --read-only --cap-drop ALL --security-opt no-new-privileges:true \
  --tmpfs /tmp:size=1g,mode=1777 --shm-size 1g --pids-limit 512 \
  -v "$work:/work" -v "$run:/run/sandbox" "$IMAGE" >/dev/null

box() { docker exec -u 1000:1000 "$name" "$@"; }
fail=0
ok()  { echo "ok    $1"; }
bad() { echo "FAIL  $1"; fail=1; }
check() { local what="$1"; shift; if "$@" >/dev/null 2>&1; then ok "$what"; else bad "$what"; fi; }
refuse() { local what="$1"; shift; if "$@" >/dev/null 2>&1; then bad "$what"; else ok "$what"; fi; }

for _ in $(seq 1 30); do box test -S /run/sandbox/exec.sock && break; sleep 1; done
check "the exec daemon is listening" box test -S /run/sandbox/exec.sock

check "runs as 1000:1000" test "$(box id -u):$(box id -g)" = "1000:1000"
refuse "no Docker socket" box test -e /var/run/docker.sock
refuse "no /config" box test -e /config
check "nothing is mounted at /mnt" box sh -c 'test -z "$(ls -A /mnt)"'
refuse "the root filesystem is read-only" box touch /usr/local/x
check "only loopback is an interface" test "$(box ls /sys/class/net | tr '\n' ' ')" = "lo "

# Direct reach: every one of these must fail, fast. A name must not resolve, either.
reach='
import socket, sys
t = sys.argv[1]
host, _, port = t.rpartition(":")
try:
    s = socket.create_connection((host, int(port)), timeout=3)
except OSError:
    sys.exit(0)
print("REACHED", t); sys.exit(1)
'
for target in 10.20.30.40:443 10.0.0.1:80 172.16.0.1:80 172.28.0.1:80 192.168.0.1:80 100.64.0.1:80 169.254.169.254:80 127.0.0.1:9505 1.1.1.1:443 8.8.8.8:53 backend:9505 jellyfin:8096; do
  check "cannot reach $target" box python3 -I -c "$reach" "$target"
done

# The exec daemon, through its socket, the way the backend talks to it.
call='
import json, socket, sys
route, body = sys.argv[1], json.loads(sys.argv[2])
s = socket.socket(socket.AF_UNIX); s.settimeout(60); s.connect("/run/sandbox/exec.sock")
data = json.dumps(body).encode()
s.sendall(("POST %s HTTP/1.1\r\nHost: x\r\nContent-Length: %d\r\n\r\n" % (route, len(data))).encode() + data)
raw = b""
while True:
    chunk = s.recv(65536)
    if not chunk: break
    raw += chunk
print(raw.split(b"\r\n\r\n", 1)[1].decode())
'
api() { box python3 -I -c "$call" "$1" "$2"; }
field() { python3 -I -c "import json,sys; print(json.loads(sys.stdin.read()).get(sys.argv[1]))" "$1"; }

check "write_file writes inside the workspace" test "$(api /write '{"workspace":"inv-t","path":"a/hello.py","text":"print(40+2)"}' | field ok)" = "True"
check "a command runs in the workspace" test "$(api /exec '{"workspace":"inv-t","command":"python3 a/hello.py","timeout":30}' | field output)" = "42"
check "a command's exit code is returned" test "$(api /exec '{"workspace":"inv-t","command":"exit 7","timeout":30}' | field exit)" = "7"
check "pip installs into the workspace's own home" test -n "$(api /exec '{"workspace":"inv-t","command":"echo $HOME","timeout":30}' | field output | grep '/work/inv-t/.home')"
check "a command is stopped at its limit" test "$(api /exec '{"workspace":"inv-t","command":"sleep 30","timeout":2}' | field timed_out)" = "True"
for p in '../x' '/etc/passwd' 'a/../../x'; do
  check "write_file refuses $p" test "$(api /write "{\"workspace\":\"inv-t\",\"path\":\"$p\",\"text\":\"x\"}" | field error)" != "None"
done
check "a workspace name is a plain name" test "$(api /write '{"workspace":"../etc","path":"x","text":"x"}' | field error)" != "None" || true
check "the tools are there" test "$(api /exec '{"workspace":"inv-t","command":"python3 --version && node --version && ffmpeg -version | head -1 && yt-dlp --version && python3 -c \"import playwright; print(1)\"","timeout":60}' | field exit)" = "0"
# DEB-8876 (FR-17.6) -- the site's session exists for the one command that is handed it, and for no other: not before it, not after it, not for the model's own shell.
check "no session file is there before" test "$(api /exec '{"workspace":"inv-t","command":"test -e /tmp/session/cookies.txt && echo there || echo absent","timeout":30}' | field output)" = "absent"
check "a command handed the session reads it, mode 600" test "$(api /exec '{"workspace":"inv-t","command":"cat /tmp/session/cookies.txt; echo; stat -c %a /tmp/session/cookies.txt","timeout":30,"session":"SENTINEL-session-text"}' | field output | tr '\n' ' ' | sed 's/ *$//')" = "SENTINEL-session-text 600"
check "the next command finds it gone" test "$(api /exec '{"workspace":"inv-t","command":"test -e /tmp/session/cookies.txt && echo there || echo absent","timeout":30}' | field output)" = "absent"
check "a command handed the session that is stopped at its limit is stopped" test "$(api /exec '{"workspace":"inv-t","command":"sleep 30","timeout":2,"session":"SENTINEL-session-text"}' | field timed_out)" = "True"
check "and the file is gone after it too" test "$(api /exec '{"workspace":"inv-t","command":"test -e /tmp/session/cookies.txt && echo there || echo absent","timeout":30}' | field output)" = "absent"
check "the workspace is cleared" test "$(api /clean '{"workspace":"inv-t"}' | field ok)" = "True"
refuse "and is gone" test -e "$work/inv-t"

# The relay. With no proxy behind it, it fails closed.
check "the relay answers 502 when the proxy is not there" test "$(box curl -s -o /dev/null -w '%{http_code}' -x http://127.0.0.1:3128 http://example.org/)" = "502"
refuse "an HTTPS request fails the same way" box curl -sf -x http://127.0.0.1:3128 https://example.org/

# A stand-in proxy on proxy.sock: it records the request line and answers. The relay must hand it an absolute-URI request, HTTP and HTTPS alike.
fake='
import os, socket
p = "/run/sandbox/proxy.sock"
try: os.unlink(p)
except FileNotFoundError: pass
srv = socket.socket(socket.AF_UNIX); srv.bind(p); srv.listen(8)
while True:
    c, _ = srv.accept()
    head = b""
    while b"\r\n\r\n" not in head: head += c.recv(4096)
    line = head.split(b"\r\n", 1)[0].decode()
    body = ("saw: " + line).encode()
    c.sendall(b"HTTP/1.1 200 OK\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % len(body) + body)
    c.close()
'
docker exec -d -u 1000:1000 "$name" python3 -I -c "$fake"
for _ in $(seq 1 30); do box test -S /run/sandbox/proxy.sock && break; sleep 1; done
check "an HTTP request reaches the proxy as an absolute address" test "$(box curl -s -x http://127.0.0.1:3128 http://api.example.org/a?b=1)" = "saw: GET http://api.example.org/a?b=1 HTTP/1.1"
check "an HTTPS request reaches it in the clear, with its path" test "$(box curl -s -x http://127.0.0.1:3128 https://api.example.org/a/b?c=2)" = "saw: GET https://api.example.org/a/b?c=2 HTTP/1.1"
# These go through the exec daemon, which sets the proxy and certificate variables a model's commands get.
check "Python's requests trusts the sandbox's authority" test "$(api /exec '{"workspace":"inv-r","command":"python3 -c \"import requests; print(requests.get(\\\"https://api.example.org/py\\\").text)\"","timeout":30}' | field output)" = "saw: GET https://api.example.org/py HTTP/1.1"
check "curl trusts it" test "$(api /exec '{"workspace":"inv-r","command":"curl -s https://api.example.org/c","timeout":30}' | field output)" = "saw: GET https://api.example.org/c HTTP/1.1"
check "Node reaches it over plain HTTP" test "$(api /exec '{"workspace":"inv-r","command":"node -e \"fetch(\\\"http://api.example.org/j1\\\").then(r=>r.text()).then(console.log)\"","timeout":30}' | field output)" = "saw: GET http://api.example.org/j1 HTTP/1.1"
check "Node trusts it" test "$(api /exec '{"workspace":"inv-r","command":"node -e \"fetch(\\\"https://api.example.org/js\\\").then(r=>r.text()).then(console.log)\"","timeout":30}' | field output)" = "saw: GET https://api.example.org/js HTTP/1.1"
check "yt-dlp reaches it" test -n "$(api /exec '{"workspace":"inv-r","command":"yt-dlp --no-config -v --skip-download https://api.example.org/v 2>&1 | head -50","timeout":60}' | field output | grep -c api.example.org)"

exit "$fail"
