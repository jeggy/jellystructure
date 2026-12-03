#!/usr/bin/env bash
# DEB-7142 (DEB-7042 FR-4) — a SIGTERM stops the backend inside Docker's grace, and the log file says so.
#
# Runs the built image on a throwaway config with no network, waits for /api/health, then `docker stop`s it and checks:
#   - it exited 0, not 137 (SIGKILL after the grace: the signal handler never got the flag set),
#   - it took well under the 10 s grace,
#   - `jellystructure.log` holds "Shutdown signal received" and ends on "jellystructure <version> stopped".
# The deploy that found this (DEB-7086) read as a start with no stop before it, which FR-4 says is a crash.
#
# Usage: scripts/check-graceful-stop.sh <image>
set -euo pipefail

image="${1:?usage: check-graceful-stop.sh <image>}"
name="graceful-stop-$$"
dir="$(mktemp -d)"
cleanup() {
  docker rm -f "$name" >/dev/null 2>&1 || true
  rm -rf "$dir" 2>/dev/null || true
}
trap cleanup EXIT

mkdir -p "$dir/config/logs" "$dir/media"
cat > "$dir/config/config.toml" <<'EOF'
public_url = ""
scan_schedule = ""

[api_keys]
    tmdb_v3_key = "x"
    jellyfin_token = "x"
    jellyfin_url = "http://jellyfin-mock:8096"

[language_rules]
    fallback_language = "en"

[behavior]
    scan_interval_hours = 0
EOF
chmod -R 777 "$dir"

docker run -d --name "$name" --user 1000:1000 --network none \
  -v "$dir/config:/config" -v "$dir/media:/media" "$image" >/dev/null

up=0
for _ in $(seq 1 60); do
  if docker exec "$name" wget -qO- http://127.0.0.1:9505/api/health >/dev/null 2>&1; then up=1; break; fi
  sleep 1
done
if [ "$up" != 1 ]; then
  echo "FAIL  the backend never answered /api/health"
  docker logs "$name" 2>&1 | tail -20
  exit 1
fi
# A few seconds past health, so the minute loops and the scheduled run are in flight when the signal lands.
sleep 5

start=$(date +%s)
docker stop -t 10 "$name" >/dev/null
took=$(( $(date +%s) - start ))
code=$(docker inspect "$name" --format '{{.State.ExitCode}}')
log="$dir/config/logs/jellystructure.log"

fail=0
if [ "$code" != 0 ]; then echo "FAIL  exit code $code (137 = SIGKILLed after the 10 s grace)"; fail=1; fi
if [ "$took" -ge 8 ]; then echo "FAIL  docker stop took ${took}s"; fail=1; fi
if ! grep -q ' Shutdown signal received' "$log"; then echo "FAIL  no 'Shutdown signal received' line in the log file"; fail=1; fi
if ! tail -n 1 "$log" | grep -Eq ' jellystructure .* stopped$'; then
  echo "FAIL  the log file does not end on the stop line; its last line is:"
  tail -n 1 "$log" | cut -c1-200
  fail=1
fi
[ "$fail" = 0 ] || { echo "---- container output (tail) ----"; docker logs "$name" 2>&1 | tail -15; exit 1; }
echo "OK    stopped in ${took}s, exit 0, the log ends on the stop line"
